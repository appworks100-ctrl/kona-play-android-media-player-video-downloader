"""
Builds the KONA Play country station libraries: one JSON file per country with its free TV
channels (iptv-org) and radio stations (radio-browser), plus index.json.

Output layout matches what the app downloads from https://nilex.work/kona/lib/v1/<cc>.json:
    <out>/kona/lib/v1/<cc>.json
    <out>/kona/lib/v1/index.json

Usage:  python build_country_libraries.py [out_dir] [--only AE,SA,EG]
        python build_country_libraries.py [out_dir] --refilter   (re-applies the content filter, no download)

The content filter (religious channels of other faiths and Shia religious channels are left out) uses the
same keyword lists as the app: they are read from playback/ContentFilter.kt, so there is one source.
"""
import json
import re
import sys
import time
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from datetime import date
from pathlib import Path
from urllib.parse import urlparse

UA = {"User-Agent": "KonaMedia/1.0 (library builder)"}
RADIO_HOSTS = ["de1.api.radio-browser.info", "de2.api.radio-browser.info", "fi1.api.radio-browser.info", "all.api.radio-browser.info"]
RADIO_LIMIT = 500

FILTER_SRC = Path(__file__).resolve().parent.parent / "app/src/main/java/com/kona/mediadownloader/playback/ContentFilter.kt"


def _kotlin_list(src, name):
    body = re.search(r"private val " + name + r" = listOf\((.*?)\n    \)", src, re.S).group(1)
    return re.findall(r'"((?:[^"\\]|\\.)*)"', body)


_src = FILTER_SRC.read_text(encoding="utf-8")
SUBSTRINGS = _kotlin_list(_src, "substrings")
WORDS = _kotlin_list(_src, "words")
WORD_RE = re.compile(r"(?<![^\W_])(" + "|".join(re.escape(w) for w in WORDS) + r")(?![^\W_])")


def blocked(name, tags=None):
    text = " ".join(x for x in (name, tags) if x).lower()
    if not text.strip():
        return False
    return any(k in text for k in SUBSTRINGS) or bool(WORD_RE.search(text))


def keep(entries):
    return [e for e in entries if not blocked(e.get("name"), e.get("tags"))]


def get(url, tries=3):
    last = None
    for i in range(tries):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=40) as r:
                return r.read().decode("utf-8", "replace")
        except Exception as e:  # network hiccup: retry with backoff
            last = e
            time.sleep(1.5 * (i + 1))
    raise last


def radio_json(path):
    last = None
    for h in RADIO_HOSTS:
        try:
            return json.loads(get(f"https://{h}{path}", tries=1))
        except Exception as e:
            last = e
    raise last


ATTR = re.compile(r'([a-zA-Z-]+)="([^"]*)"')


def parse_m3u(text):
    out, info = [], None
    for raw in text.splitlines():
        line = raw.strip()
        if line.startswith("#EXTINF"):
            attrs = dict(ATTR.findall(line))
            name = line.rsplit(",", 1)[-1].strip() if "," in line else ""
            info = (name, attrs.get("tvg-logo") or None, attrs.get("group-title") or None)
        elif line and not line.startswith("#") and info:
            name, logo, group = info
            info = None
            p = urlparse(line)
            if p.scheme not in ("http", "https") or not p.hostname:
                continue
            if re.fullmatch(r"[0-9.]+", p.hostname) or ":" in p.hostname:
                continue  # bare IP restreams are usually not official
            name = re.sub(r"\s*\[(Not 24/7|Geo-blocked)\]", "", name).strip() or p.hostname
            out.append({"name": name, "url": line, "logo": logo, "tags": group})
    seen, uniq = set(), []
    for e in out:
        if e["url"] not in seen:
            seen.add(e["url"]); uniq.append(e)
    return uniq


def tv_for(cc):
    for u in (f"https://iptv-org.github.io/iptv/countries/{cc.lower()}.m3u",
              f"https://raw.githubusercontent.com/iptv-org/iptv/master/streams/{cc.lower()}.m3u"):
        try:
            return parse_m3u(get(u, tries=2))
        except Exception:
            pass
    return []


def radio_for(cc):
    try:
        rows = radio_json(f"/json/stations/search?countrycode={cc}&limit={RADIO_LIMIT}&hidebroken=true&order=clickcount&reverse=true")
    except Exception:
        return []
    seen, out = set(), []
    for r in rows:
        url = (r.get("url_resolved") or r.get("url") or "").strip()
        if not url.startswith(("http://", "https://")) or url in seen:
            continue
        seen.add(url)
        out.append({"name": (r.get("name") or "").strip() or urlparse(url).hostname, "url": url,
                    "logo": (r.get("favicon") or "").strip() or None, "tags": (r.get("tags") or "").strip() or None})
    return out


def countries():
    codes = set()
    try:
        codes |= {c["iso_3166_1"].upper() for c in radio_json("/json/countries") if len(c.get("iso_3166_1", "")) == 2}
    except Exception:
        pass
    try:
        codes |= {c["code"].upper() for c in json.loads(get("https://iptv-org.github.io/api/countries.json")) if len(c.get("code", "")) == 2}
    except Exception:
        pass
    return sorted(codes)


def refilter(out):
    removed = 0
    for f in sorted(out.glob("*.json")):
        if f.name == "index.json":
            continue
        lib = json.loads(f.read_text(encoding="utf-8"))
        before = len(lib["tv"]) + len(lib["radio"])
        lib["tv"], lib["radio"] = keep(lib["tv"]), keep(lib["radio"])
        removed += before - len(lib["tv"]) - len(lib["radio"])
        f.write_text(json.dumps(lib, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print(f"refilter: removed {removed} entries")


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    out = Path(args[0] if args else "country_libraries") / "kona" / "lib" / "v1"
    if "--refilter" in sys.argv:
        refilter(out)
        return
    out.mkdir(parents=True, exist_ok=True)
    only = None
    if "--only" in sys.argv:
        only = [c.strip().upper() for c in sys.argv[sys.argv.index("--only") + 1].split(",") if c.strip()]
    codes = only or countries()
    today = date.today().isoformat()
    print(f"{len(codes)} countries -> {out}")

    def build(cc):
        tv, radio = keep(tv_for(cc)), keep(radio_for(cc))
        if not tv and not radio:
            return cc, 0, 0
        lib = {"v": 1, "country": cc, "updated": today, "tv": tv, "radio": radio}
        (out / f"{cc.lower()}.json").write_text(json.dumps(lib, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
        return cc, len(tv), len(radio)

    index = []
    with ThreadPoolExecutor(max_workers=6) as pool:
        for cc, ntv, nradio in pool.map(build, codes):
            if ntv or nradio:
                index.append({"country": cc, "tv": ntv, "radio": nradio})
                print(f"{cc}: {ntv} TV, {nradio} radio")
    (out / "index.json").write_text(json.dumps({"v": 1, "updated": today, "countries": index}, separators=(",", ":")), encoding="utf-8")
    print(f"done: {len(index)} country files, {sum(i['tv'] for i in index)} TV, {sum(i['radio'] for i in index)} radio")


if __name__ == "__main__":
    main()
