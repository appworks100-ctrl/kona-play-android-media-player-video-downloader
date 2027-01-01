# Optional neumorphic look

Settings > Appearance > "Neumorphic look". Off by default (`AppSettings.neumorphic`, DataStore key `neumorphic`).
Only appearance changes: no screen, feature, text or order of controls was added, removed or moved, apart from the switch itself.

## 1. The brief, reviewed

Strong points kept: one scope switch, colours derived from the theme, fixed light source, media untouched, dense lists flat.

Adapted because the target is Jetpack Compose and not the web:

| Brief | Problem on Android | What was done |
|---|---|---|
| Two box shadows per element | Compose `Modifier.shadow` has one light and no direction | Two `Paint.setShadowLayer` passes, hardware accelerated for paths since API 28 (the app's minimum is 29) |
| Scope class | There is no cascade | `KonaThemeState.neu`, a composition local that every skin function reads |
| Token overrides first | - | `NeuPalette.of(id, dark)` replaces the palette, so most of the app follows without edits |
| One surface colour | The palettes have five | Page, surfaces, cards and bars share one |

Questions an expert would ask, answered:

1. *How is a control recognised when everything has one colour?* Raised can be tapped, pressed in is chosen or editable. Text and icon colours still carry the meaning, so depth is never the only sign.
2. *What happens on near-black themes, where a dark shadow has no room?* The surface is lifted until the shadow can be seen. The unit test found this for Nebula.
3. *What does it cost while scrolling?* Rows of long lists have one small shadow pair each (artwork or card), nothing animated. Paths and paints are cached per size (`drawWithCache`).
4. *Does the light turn around in Arabic?* No. It stays top left; it is a lamp and not reading direction.
5. *Which windows must not change?* The player, visualizers, their sheets and menus stay glass, because they lie over moving pictures (`LocalOverPicture`). Since 1.0.12 dialogs and menus of the app screens follow the theme with a solid background.

## 2. Three ways, and the choice

| Way | For | Against |
|---|---|---|
| A. A second set of screens | Full freedom | Two apps to maintain; features drift apart |
| B. Only a new palette | Smallest change | No depth, so not neumorphic |
| **C. Palette + skin components with the same names (chosen)** | Call sites unchanged; off = the original code path | Self-drawn surfaces need a small edit each |

## 3. Tokens (`ui/skin/NeuPalette.kt`)

- surface: dark = page 40 % + raised card 60 %; light = page 65 % + outline 35 %; lifted if needed
- light shadow: surface + white (8.5 % dark, 80 % light); dark shadow: surface + black (50 % dark, 20 % light)
- secondary texts and accents used as text are moved toward the main text colour until the contrast is at least 4.6:1
- depth: 5 dp cards, 4 dp buttons and bars, 3 dp chips and switches

## 4. What is restyled

| Element | Look |
|---|---|
| Cards, settings groups, home feature cards, "More" rows, permission card | raised |
| Buttons | raised; pressed in while held; flat when disabled |
| Filter chips | raised; chosen = pressed in with accent text |
| Text fields, switch track | pressed in; accent ring with focus, red ring with an error |
| Bottom bar, mini player | raised |
| Download and library cards, grid tiles, artwork in song / station rows, selection bars (1.0.12) | raised |
| Playing or selected row, search field (1.0.12) | pressed in |
| Tabs of Music, Video, Radio (1.0.12) | raised keys, the open one pressed in |
| Setup and country rows (1.0.12) | raised, chosen = pressed in |
| Dialogs and menus on app screens (1.0.12) | solid surface colour, fields and buttons inside as above |
| Player with its windows, visualizers, editor | unchanged |

Fields with a help text underneath keep their plain frame. No animation and no library was added.

## 5. Roll back

Users: turn the switch off. Code: remove `ui/skin/`, point the `skin.*` imports back to `androidx.compose.material3.*`,
undo the `neu` / `neuOr` / `neuOn` call sites (search for `neu`) and the `neumorphic` setting. The full source before this
round is `backups/phase9_src_before_1.0.11.tgz`.

## 6. Acceptance checklist

- [x] Off by default; each skin function returns the original modifier or component when off (by code reading)
- [x] Text contrast at least 4.5:1 in all 6 palettes, dark and light (`Round111Test`)
- [x] Both shadows distinguishable from the surface in all palettes, no pure black or white (`Round111Test`)
- [ ] NOT TESTED: appearance on a real screen, dark and light
- [ ] NOT TESTED: Arabic layout with the look turned on
- [ ] NOT TESTED: smooth scrolling on the phone
- [ ] NOT TESTED: TalkBack
