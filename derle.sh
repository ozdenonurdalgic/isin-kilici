#!/bin/bash
# Derler, "Akşam"a yükler ve çalıştırır. Ekrana yalnız ilk hatayı basar.
set -o pipefail
cd "$(dirname "$0")"
CIHAZ="${CIHAZ:-Akşam}"
mkdir -p build
[ project.yml -nt IsinKilici.xcodeproj/project.pbxproj ] && xcodegen -q
KIMLIK=$(xcrun devicectl list devices 2>/dev/null | awk -v a="$CIHAZ" '$1==a {print $3}')
[ -z "$KIMLIK" ] && { echo "Cihaz bulunamadı: $CIHAZ"; exit 1; }
xcodebuild -project IsinKilici.xcodeproj -scheme IsinKilici -destination "id=$KIMLIK" -derivedDataPath build \
  -allowProvisioningUpdates build > build/son.log 2>&1 || { grep -m1 "error:" build/son.log || tail -5 build/son.log; exit 1; }
APP=build/Build/Products/Debug-iphoneos/IsinKilici.app
xcrun devicectl device install app --device "$KIMLIK" "$APP" >/dev/null && \
xcrun devicectl device process launch --device "$KIMLIK" com.ozden.isinkilici >/dev/null && echo "Akşam'da çalışıyor."
