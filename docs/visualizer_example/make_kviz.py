# Packs a style folder into a .kviz file:  python make_kviz.py neon-rings
import sys, os, json, zipfile
folder = sys.argv[1].rstrip('/\\')
out = folder + '.kviz'
m = json.load(open(os.path.join(folder, 'manifest.json'), encoding='utf-8-sig'))
amb = m.get('ambience') or {}
# Picture and sounds of format version 2, as named in the manifest.
media = [(m.get('background') or {}).get('file'), (amb.get('rain') or {}).get('file')] + ((amb.get('thunder') or {}).get('files') or [])
with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as z:
    for f in ('manifest.json', 'shader.frag', 'preview.webp', 'preview.png', 'preview.jpg', *filter(None, media)):
        if os.path.exists(os.path.join(folder, f)): z.write(os.path.join(folder, f), f)
print(out, os.path.getsize(out), 'bytes')
