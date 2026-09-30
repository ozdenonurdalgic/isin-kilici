#!/bin/bash
# Hata ayıklama APK'sını derler, bağlı Android telefona kurar ve açar; ekrana yalnız ilk hatayı basar. JDK 21 gerekir.
cd "$(dirname "$0")"
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
ADB=~/Library/Android/sdk/platform-tools/adb
./gradlew -q assembleDebug > build.log 2>&1 || { grep -m1 -E "^e:|What went wrong" -A2 build.log; exit 1; }
[ -z "$($ADB devices | sed 1d | grep -w device)" ] && { echo "APK hazır ama bağlı Android yok (USB hata ayıklama açık mı?)"; exit 1; }
$ADB install -r -g app/build/outputs/apk/debug/app-debug.apk >/dev/null || exit 1
$ADB shell am start -n com.ozden.isinkilici/.AnaEtkinlik >/dev/null && echo "Android'de çalışıyor."
