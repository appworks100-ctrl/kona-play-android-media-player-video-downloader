# KONA Play

**[⬇️ تنزيل APK (الإصدار 1.0.13) · Download APK](https://github.com/appworks100-ctrl/kona-play-android-media-player-video-downloader/releases/download/v1.0.13/KONA_Play_1.0.13.apk)** · أندرويد 10 فأحدث · [ملاحظات الإصدار](https://github.com/appworks100-ctrl/kona-play-android-media-player-video-downloader/releases/tag/v1.0.13)

<p align="center">
  <img src="screenshots/home.png" width="24%" alt="الشاشة الرئيسية">
  <img src="screenshots/downloads.png" width="24%" alt="شاشة التنزيلات">
  <img src="screenshots/music.png" width="24%" alt="مكتبة الموسيقى">
  <img src="screenshots/player.png" width="24%" alt="المشغّل والمؤثرات البصرية">
</p>

<sub>اللقطات من الإصدار 1.0.13 على محاكي أندرويد، بملفات صوتية مولّدة للعرض.</sub>

**KONA Play** مشغّل وسائط متكامل لأندرويد، فيه أيضاً **تنزيل** الفيديو والصوت الذي تملكه أو يحق لك تنزيله. مبني بـ Kotlin و Jetpack Compose و Material 3. الإصدار 1.0.13.

*KONA Play is an Android media player that also downloads content you own or are allowed to download.*

## طريقة الاستخدام
من أي تطبيق اضغط **مشاركة ← KONA Play**. يفتح التطبيق على شاشة الاستخراج، يتعرف على المنصة، ويعرض الجودات المتاحة فعلاً، ثم يضيف التنزيل إلى قائمة الانتظار.

## المزايا
- **التنزيل:** طابور تنزيل مع إيقاف مؤقت واستئناف وإلغاء وإعادة محاولة، وتنزيل قوائم التشغيل، ودعم HLS، ودمج الصوت والفيديو دون إعادة ترميز، وكشف التكرار، وسجل محفوظ.
- **المشغّل:** مكتبة محلية وقوائم للمستخدم، إذاعات ومكتبات بحسب الدولة، ترجمة مع ضبط التوقيت، مؤثرات صوتية، تلاشي بين المقاطع، تسجيل، وأداة (Widget) على الشاشة الرئيسية.
- **المؤثرات البصرية:** عدة أنماط بتقنية OpenGL، ويمكن إضافة أنماط بصيغة `.kviz` (انظر `docs/VISUALIZER_FORMAT.md`).
- **المشاركة مع الأجهزة القريبة:** DLNA و Bluetooth.
- **محرر وسائط** مدمج.
- واجهة عربية (من اليمين إلى اليسار) وإنجليزية، ومظهر داكن وفاتح.

## المنصات التي يتعرف عليها الكود
YouTube و SoundCloud و X و Facebook و TikTok و Instagram والروابط المباشرة. عمل كل منصة يتوقف على تغيّر مواقعها. التفاصيل في `docs/PROVIDERS.md`.

## البناء
Android Studio مع JDK 17 و Android SDK 35. الحد الأدنى Android 10 (API 29).

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```
تفاصيل أكثر في `BUILDING.md`. مفاتيح التوقيع لا توجد في المستودع.

## بنية المشروع
| المجلد | المحتوى |
|---|---|
| `core/` | تحليل الروابط وتخطيط التنزيل |
| `extract/` | مستخرج لكل منصة |
| `download/` | محرك التنزيل والتخزين |
| `playback/` | المشغّل والمؤثرات |
| `nearby/` | DLNA و Bluetooth |
| `edit/` | محرر الوسائط |
| `ui/` | شاشات Compose |
| `scripts/` | سكربتات البناء و Cloudflare Worker لمكتبات الدول |

## المكتبات الخارجية
NewPipeExtractor (رخصة GPL-3.0) و OkHttp و Jsoup و AndroidX Media3 و Room و WorkManager و Coil. خط IBM Plex Sans Arabic برخصة OFL (`licenses/`).

## الاستخدام المسؤول
نزّل فقط ما تملكه أو يُسمح لك بتنزيله. التطبيق لا يتجاوز DRM أو الاشتراكات المدفوعة أو تسجيل الدخول. التزم بشروط كل منصة.

## الرخصة · License
Copyright (C) 2026 appworks100-ctrl

هذا المشروع مرخّص برخصة **GNU GPL v3.0** (انظر ملف `LICENSE`). المكونات الخارجية تبقى تحت رخصها الأصلية.

Licensed under the GNU General Public License v3.0. Third-party components keep their own licenses.
