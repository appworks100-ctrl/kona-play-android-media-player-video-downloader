# Changelog

## 1.0.1 — fixes for YouTube audio and SoundCloud (versionCode 2)

### YouTube audio: "Unsupported MIME type audio/webm"
Pipeline traced: NewPipe extracts itag 251 as WebM/Opus (`audio/webm`, `.webm`) → validator accepts → planner selects it
as the highest-bitrate audio (no processing) → chunked Range download → rename to `final.webm` → verification → **export**.
The text "Unsupported MIME type …" exists nowhere in app code; it is raised by Android's MediaStore when a file with an
unsupported MIME type is inserted into the **Audio** collection, which only accepts a fixed list (mpeg, mp4, aac, ogg, wav,
flac). The export step used that collection for every audio file when no destination folder was chosen.
- `core/MediaStoreTarget.kt` (new): chooses the collection by MIME. WebM/Opus audio is saved unchanged (`audio/webm`,
  `.webm`) in **Downloads › KONA MD**; M4A/MP3/AAC/Ogg still go to Music › KONA MD; video unchanged.
- `download/Storage.kt`: uses the target above and, if a collection still rejects the insert, retries once in Downloads;
  otherwise raises a clear STORAGE error. (Chosen-folder/SAF export is unchanged.)
- No relabelling: file name, MIME type and label stay WebM/Opus.

### SoundCloud: "no downloadable stream found"
NewPipe's recorded SoundCloud API responses show current tracks offer **only HLS** transcodings: `aac_160k` and `aac_96k`
(`audio/mp4; codecs=mp4a.40.2`, protocol `hls`) plus an adaptive master `abr_sq` (ignored by NewPipe). No progressive MP3.
NewPipe returned the two AAC streams, but `StreamValidator` accepted HLS only for MP3 and dropped both.
- `core/StreamValidator.kt`: HLS audio is accepted for MP3 and AAC (`audio/mp4`, `audio/aac`); Opus/other HLS is still rejected.
- `core/DownloadPlanner.kt`: HLS AAC → `PostProcess.EXTRACT_AUDIO`, output `.m4a` (`audio/mp4`); HLS/progressive MP3 unchanged.
- `download/HlsDownloader.kt`: also downloads the `#EXT-X-MAP` init segment (fMP4) first; MPEG-TS/ADTS segments are
  concatenated; rejects encrypted and byte-range playlists with a clear error; resume logic kept.
- `download/DownloadEngine.kt`: EXTRACT_AUDIO reads the single downloaded part (audio part for HLS).
- `download/MediaProcessor.kt`: `extractAudio` rebases timestamps to 0 (TS sources start at a non-zero PTS).
- `extract/NewPipeBacked.kt`: stream conversion moved to testable top-level functions; audio stream ids now use the
  stream's own id (`aac_160k`) instead of the YouTube-only itag.
- `extract/MediaExtractor.kt`: the "no supported stream" error now lists what was rejected and why.

### Tests added (`RegressionWebmAndSoundCloudTest.kt`)
YouTube WebM/Opus mapping, planning, naming, MediaStore target; SoundCloud recorded-preset selection (AAC 160/96 HLS),
MP3 unchanged, Opus HLS still rejected; HLS downloader against a mock server (ordering, init segment, master playlist,
resume, encrypted/byte-range failures).

### Not changed
TikTok, Facebook, X, YouTube video, Instagram (login-gated, no bypass), UI, architecture.
