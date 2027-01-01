# Providers: implementation status and limits

Legend: **Implemented** = real parsing/download code exists. **Live-tested: No** = never executed against the real
site (no network access to these sites was available when this was written). Sites change; treat each provider as
"likely works, unverified" until `LiveIntegrationTest` passes for it.

| Provider | How it works | Known limits |
|---|---|---|
| YouTube | `NewPipeExtractor` (signature/throttle handling). Muxed + DASH video-only + audio-only; chunked Range download for googlevideo | YouTube increasingly demands PO tokens; some videos/clients may return HTTP 403 on download. The engine re-extracts and retries twice, then reports "link expired". A `PoTokenProvider` (WebView BotGuard) is **not** implemented. Age-restricted/members/private → typed errors, no login |
| SoundCloud | `NewPipeExtractor`; progressive MP3, MP3-HLS, and AAC-HLS (segments concatenated, AAC copied into .m4a) | Go+/geo-restricted tracks fail; Opus HLS and encrypted HLS unsupported |
| X (Twitter) | `cdn.syndication.twimg.com/tweet-result` JSON, MP4 variants | Public posts only; first video of a post; endpoint token is computed approximately and may need adjusting if X changes validation |
| Facebook | Parses `application/json` script blocks for `browser_native_hd/sd_url`, falls back to `og:video` | Often login-walled; HD/SD only (real height unknown → labelled "HD"/"SD") |
| TikTok | `__UNIVERSAL_DATA_FOR_REHYDRATION__` JSON, H.264 renditions; cookies from the page reused for the media request | Photo posts unsupported; anti-bot pages may return no data block |
| Instagram | `og:video` via crawler UA, then `/embed/captioned/` | Public posts/reels only; login wall → "authentication required" |
| Reddit | `<post>/.json` → `reddit_video.fallback_url`; probes `DASH_/CMAF_<h>.mp4` + audio file; video and audio muxed on device | Reddit blocks some networks (403); external-host videos unsupported |
| Vimeo | `player.vimeo.com/video/<id>/config` progressive renditions | HLS/DASH-only videos unsupported; private/domain-locked → authentication error |
| Direct/other | Range probe for type/size; `og:video`, `<video>`, `<audio>` | `.m3u8`/DASH manifests and DRM media unsupported |

No provider bypasses DRM, paywalls, or logins.
