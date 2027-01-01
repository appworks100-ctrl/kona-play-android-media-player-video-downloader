# Building KONA MD

## Option A — Android Studio
1. Install Android Studio (Ladybug or newer) with JDK 17 and Android SDK 35.
2. *File → Open* the project folder, let Gradle sync (needs internet: Google Maven, Maven Central, JitPack).
3. *Build → Build Bundle(s)/APK(s) → Build APK(s)*, or run on a device.

## Option B — command line
```bash
chmod +x gradlew
./gradlew testDebugUnitTest          # JVM unit tests
./gradlew assembleDebug assembleRelease
# APKs: app/build/outputs/apk/{debug,release}/
./scripts/checksums.sh               # SHA-256 + package id
```
Release signing: set `KONA_KEYSTORE_PATH`, `KONA_KEYSTORE_PASSWORD`, `KONA_KEY_ALIAS`, `KONA_KEY_PASSWORD`.
Without them the release APK is signed with the debug key (installable, not for store publishing).

## Option C — GitHub Actions
Push the project to a GitHub repository. `.github/workflows/build.yml` runs the unit tests, builds both APKs and uploads
them with SHA-256 checksums as the `KONA_MD_build` artifact. Optional secrets for signing: `KONA_KEYSTORE_BASE64`,
`KONA_KEYSTORE_PASSWORD`, `KONA_KEY_ALIAS`, `KONA_KEY_PASSWORD`.

## Live platform tests (real network, device or emulator)
Use only URLs you are allowed to download:
```bash
./gradlew connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.url_vimeo=https://vimeo.com/XXXX \
  -Pandroid.testInstrumentationRunnerArguments.url_soundcloud=https://soundcloud.com/XXXX
```
Keys: `url_youtube` (defaults to Blender's CC-BY *Big Buck Bunny*), `url_soundcloud`, `url_twitter`, `url_facebook`,
`url_tiktok`, `url_instagram`, `url_reddit`, `url_vimeo`, `url_direct`. A platform without a URL is *skipped*, never
counted as passed. Each run appends PASS/FAIL lines to `Android/data/com.kona.mediadownloader/files/live_report.txt`.
The workflow also has a manual `live-tests` job (emulator) with the same inputs.

## If the first build fails
The code was written without a compiler. Paste the Gradle error output back and each issue will be fixed.
