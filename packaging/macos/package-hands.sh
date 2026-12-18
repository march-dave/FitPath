#!/bin/bash
set -euo pipefail
jdk="$1"
folder="$2"
name="FitPath Hands"
app="$folder/$name.app"
"$jdk/bin/jpackage" --type app-image --name "$name" --dest "$folder" --input "$3" \
  --main-jar FitPath.jar --main-class fitpath.desktop.DesktopKt --add-modules java.desktop \
  --icon "$4" --mac-package-identifier fitpath.local.hands --java-options "-Xmx512m"
xcrun clang++ -std=c++17 -fobjc-arc -fblocks -mmacosx-version-min=12.0 -dynamiclib -O2 \
  -I"$jdk/include" -I"$jdk/include/darwin" "$(dirname "$0")/HandVision.mm" \
  -framework Foundation -framework AVFoundation -framework CoreMedia -framework CoreVideo -framework Vision \
  -o "$app/Contents/app/libFitPathHands.dylib"
info="$app/Contents/Info.plist"
/usr/bin/plutil -replace NSCameraUsageDescription -string 'FitPath uses your camera to move the sofa with your hands. Video stays on this Mac and is never recorded.' "$info"
/usr/bin/plutil -replace LSMinimumSystemVersion -string '12.0' "$info"
if /usr/bin/plutil -extract NSMicrophoneUsageDescription raw "$info" >/dev/null 2>&1; then
  /usr/bin/plutil -remove NSMicrophoneUsageDescription "$info"
fi
/usr/bin/codesign --force --sign - "$app/Contents/app/libFitPathHands.dylib"
/usr/bin/codesign --force --sign - "$app"
/usr/bin/codesign --verify --strict --deep "$app"
