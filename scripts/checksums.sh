#!/usr/bin/env bash
# Prints SHA-256 of the built APKs and their package identifier (needs the Android SDK build-tools).
set -euo pipefail
cd "$(dirname "$0")/.."
for f in app/build/outputs/apk/debug/*.apk app/build/outputs/apk/release/*.apk; do
  [ -f "$f" ] || continue
  sha256sum "$f"
  AAPT2="$(ls -d "${ANDROID_HOME:-$HOME/Android/Sdk}"/build-tools/*/ | sort -V | tail -1)aapt2"
  "$AAPT2" dump badging "$f" | head -1
done
