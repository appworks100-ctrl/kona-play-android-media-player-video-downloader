# KONA Play visualizer style format (`.kviz`), version 2

> In the app since KONA Play 1.0.13 (2026-12-31). Older versions read version 1 only and refuse a version 2 file with the
> message "This style needs a newer version of the app". Parts marked **[v2]** are new; everything else is version 1, unchanged.
>
> Version 1 files keep working as they are. Use `"formatVersion": 2` only for a style that needs a **[v2]** part,
> so that other styles still open in older versions of the app.

A `.kviz` file is an ordinary **zip** with these files at the top (or inside one folder):

| File | Needed | Content |
|---|---|---|
| `manifest.json` | yes | Name, id and settings of the style (UTF-8, up to 256 KB) |
| `shader.frag` | yes | One GLSL ES 3.00 fragment shader (UTF-8, up to 256 KB) |
| the background picture | no | **[v2]** WebP or JPEG, any plain file name, named in the manifest |
| the rain and thunder sounds | no | **[v2]** One rain file and 1 to 3 thunder files, any plain file names, named in the manifest |
| `preview.webp` / `.png` / `.jpg` | no | Card picture, best 360 x 300. Without it the app takes a picture of the style itself |

The whole file may be 4 MB at most. Other files are ignored. Nothing in the package is run as program
code: a shader only computes pixel colours on the graphics chip and cannot reach files, network or the app.
**[v2]** Pictures and sounds are read from inside the package only. A name with a folder, a drive, `..` or a link
is refused. The app stores the files in its private folder under names of its own.

Users add it in *Visualizer style → Add a style from a file*. A file with an `id` that is already there
replaces the older one. Before it is stored, the app compiles and draws the shader once; a style that does
not work on the device is refused, with the compiler message. **[v2]** Pictures and sounds are checked at the same time against
the limits below; the message names the file and what is wrong with it.

## manifest.json

```json
{
  "format": "kona-visualizer",
  "formatVersion": 1,
  "id": "neon-rings",
  "name": "Neon Rings",
  "nameAr": "حلقات النيون",
  "author": "KONA Play",
  "version": "1.0",
  "baseHue": 195,
  "heavy": false,
  "params": [
    { "id": "glow", "name": "Glow", "nameAr": "التوهج", "min": 0.2, "max": 2, "default": 1 }
  ]
}
```

- `format`, `formatVersion`, `id`, `name` are required. `id`: 3-40 of `a-z 0-9 - _`, never change it later.
- `baseHue` (0-360): main colour of the design; the app theme tints the style from it. Leave it out to keep the colours exactly as drawn.
- `heavy`: `true` shows the battery warning and starts at a lower resolution.
- `params`: up to 12 sliders. `id`: a letter `a-z`, then letters and digits (24 at most). Each one reaches the shader as `uniform float p_<id>`, declared by the app. Audio reactivity and brightness sliders are always added by the app.

### Background picture [v2]

```json
"background": { "file": "city.webp" }
```

| | Accepted | Recommended |
|---|---|---|
| Format | WebP (lossy or lossless) or JPEG; still picture, 8 bit, sRGB; transparency is ignored | WebP, quality about 80 |
| Size | 64 to 2048 pixels on each side | 1536 x 1536, the important part in the middle |
| File | up to 1.5 MB | 300-600 KB |

One picture serves upright and wide screens, so the shader crops it (see the example below). The scene itself is
drawn with a short side of 720 pixels at most, so a larger picture brings no visible gain.
Leave `baseHue` out to keep the picture's own colours: the theme tint works on the finished scene, picture included.

### Ambience: rain and thunder [v2]

```json
"ambience": {
  "rain":    { "file": "rain.ogg",    "level": 0.5 },
  "thunder": { "files": ["thunder1.ogg", "thunder2.ogg", "thunder3.ogg"], "level": 0.4, "minGap": 60, "maxGap": 180 }
}
```

Either one may be left out. `rain.file` is one name; `thunder.files` is always a list of 1 to 3 different names, also for a single file.

| | Rain | Each thunder file |
|---|---|---|
| Format | Ogg Vorbis, Ogg Opus, or AAC-LC in `.m4a` | same |
| Channels, rate | mono or stereo, 44.1 or 48 kHz | same |
| Length | 10 to 60 s, best 30-45 s | 2 to 20 s, one clap with its natural fade |
| File | up to 1.5 MB (about 100 kbit/s is enough) | up to 1 MB; no separate limit for the three together, the 4 MB of the whole package applies |
| Peak (not checked by the app) | -3 dBFS at most | -3 dBFS at most |

- `level` (0-1, default 0.5): starting position of the user's slider. The volume follows the square of it: 1 = as in the file, 0.5 = 12 dB lower. One level for all thunder files, so give them a similar loudness.
- **Several thunders:** the app picks one at random each time, never the same one twice in a row when there are two or more.
- `minGap`, `maxGap` (seconds, 20-900, defaults 60 and 180, `minGap` < `maxGap`): silence between two thunders. The app picks a
  random length each time, and changes the loudness a little. The first thunder comes 8 to 20 seconds after the rain starts, so the
  user hears that it works.
- **Loop:** the app blends the last 2 seconds of the rain into its first 2, so no special editing is needed. Supply steady
  rain, without a fade at either end and without single sounds that stand out (they would be noticed on each round).

How the app plays it:

- Off until the user turns it on. The app adds the controls itself: on/off, rain level, thunder level, and "lower the rain
  during speech" (on by default). Do not add them to `params`. The choices are stored for each style.
- It plays only while this style is selected and a sound-only item is playing, also with the screen off. It fades out
  when the player pauses or stops, and follows the fade of the sleep timer. It never takes the sound from the player.
- It is not played with videos, on a TV or network speaker (DLNA), or in the car, and it is not part of recordings.
  It is also silent while the user shows the cover only instead of a visualizer.
- "During speech" means: while the main sound is louder than a threshold (-40 dBFS). The rain then drops by about 6 dB
  and comes back slowly in the pauses. The app does not tell speech from music, so with steady music it stays lowered.
- The analyzer hears the main sound only. `iChannel0`, `iChannel1`, `uBass` ... `uFlow` never contain rain or thunder.

## shader.frag

The entry point is the same as on Shadertoy, so single-pass audio shaders from there usually work unchanged
(check the licence of a shader before sharing it):

```glsl
void mainImage(out vec4 fragColor, in vec2 fragCoord) { ... }
```

Do not write `#version`, `precision`, `main()` or declarations of the inputs below; the app adds them. `#extension` is refused.

| Input | Meaning |
|---|---|
| `vec3 iResolution` | Size of the picture in pixels (the resolution changes with automatic quality) |
| `float iTime`, `float iTimeDelta`, `int iFrame` | Seconds (restarts after an hour), length of the frame, frame number |
| `sampler2D iChannel0` | Sound, 512 x 2, value in `.r`. Row `y = 0.25`: spectrum 0-12 kHz. Row `y = 0.75`: waveform, silence = 0.5 |
| `sampler2D iChannel1` | Spectrum in 30 steps of equal pitch, 40 Hz-16 kHz, levelled so every band moves. Best for bars |
| `float uBass, uMid, uHigh` | Level of each range, about 0-1 (up to 1.6 on strong moments) |
| `float uBeat` | Jumps up on each beat and fades, about 0-1.3 |
| `float uEnergy` | Loudness of the passage, slow |
| `float uFlow` | Time that runs faster with the music. Use it for movement, instead of `iTime` times a level |
| `sampler2D iChannel2` | **[v2]** The background picture, sRGB values as in the file. `(0,0)` is the bottom left corner, like `fragCoord`. Smooth filtering, edges clamped, with mipmaps: `textureLod(iChannel2, uv, 3.0)` gives a cheap blur. Black when there is no picture |
| `vec3 iChannelResolution[3]` | **[v2]** Size of each channel in pixels, as on Shadertoy; the picture is `iChannelResolution[2].xy` |
| `float uThunder` | **[v2]** Strength of the thunder being heard now, 0-1, already smoothed (rises in 0.15 s or more). It does not depend on the thunder slider, but is 0 while the ambience is off or the slider is at zero |

The **[v2]** inputs exist only in packages with `"formatVersion": 2`.

Picture filling the screen, upright or wide:

```glsl
vec2 coverUv(vec2 fragCoord) {
  vec2 s = iResolution.xy, p = iChannelResolution[2].xy;
  float k = max(s.x / p.x, s.y / p.y);
  return (fragCoord - 0.5 * s) / (p * k) + 0.5;
}
// vec3 city = texture(iChannel2, coverUv(fragCoord)).rgb;
// city += vec3(0.10, 0.12, 0.18) * uThunder * smoothstep(0.35, 0.6, fragCoord.y / iResolution.y);
```

Without sound the values move slowly by themselves. Not in version 2: several passes, previous-frame
feedback, more than one picture, video, `iMouse`, `iDate`.

Advice: keep it light (loops under about 60 steps with cheap content), show no text, work in both upright
and wide pictures (`min(iResolution.x, iResolution.y)`), and avoid flashes of the whole screen faster than 3 per second.
**[v2]** A scene must also look complete with `uThunder` at 0, because the ambience is off at first. Use only pictures and sounds you
have the right to share.

## Complete manifest [v2]

```json
{
  "format": "kona-visualizer",
  "formatVersion": 2,
  "id": "rain-city",
  "name": "Rain City",
  "nameAr": "مدينة المطر",
  "author": "AUDIO VX",
  "version": "1.0",
  "heavy": true,
  "background": { "file": "city.webp" },
  "ambience": {
    "rain":    { "file": "rain.ogg",    "level": 0.5 },
    "thunder": { "files": ["thunder1.ogg", "thunder2.ogg", "thunder3.ogg"], "level": 0.4, "minGap": 60, "maxGap": 180 }
  },
  "params": [
    { "id": "drops", "name": "Drops on the glass", "nameAr": "قطرات الزجاج", "min": 0, "max": 1, "default": 0.6 }
  ]
}
```

## Example (version 1)

`docs/visualizer_example/neon-rings/` is a complete style; `python make_kviz.py neon-rings` packs it.
For an online library later, a list of `.kviz` links with their `id`, `version` and preview is enough; the file format stays the same.
