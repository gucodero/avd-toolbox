#!/bin/bash
# Compila AVD Toolbox y genera build/AVD Toolbox.app
set -euo pipefail
cd "$(dirname "$0")/.."

APP="build/AVD Toolbox.app"
swift build -c release

# Regenera el icono si falta o si cambió el script que lo dibuja
if [ ! -f Resources/AppIcon.icns ] || [ scripts/make-icon.swift -nt Resources/AppIcon.icns ]; then
  ICONSET="$(mktemp -d)/AppIcon.iconset"
  swift scripts/make-icon.swift "$ICONSET" Resources/AppIcon.png
  iconutil -c icns "$ICONSET" -o Resources/AppIcon.icns
  rm -rf "$(dirname "$ICONSET")"
fi

rm -rf "$APP"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp "$(swift build -c release --show-bin-path)/AVDToolbox" "$APP/Contents/MacOS/AVDToolbox"
cp Resources/AppIcon.icns "$APP/Contents/Resources/AppIcon.icns"

cat > "$APP/Contents/Info.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>CFBundleName</key><string>AVD Toolbox</string>
  <key>CFBundleDisplayName</key><string>AVD Toolbox</string>
  <key>CFBundleIdentifier</key><string>local.avdtoolbox</string>
  <key>CFBundleExecutable</key><string>AVDToolbox</string>
  <key>CFBundleIconFile</key><string>AppIcon</string>
  <key>CFBundlePackageType</key><string>APPL</string>
  <key>CFBundleShortVersionString</key><string>1.0</string>
  <key>CFBundleVersion</key><string>1</string>
  <key>CFBundleDevelopmentRegion</key><string>es</string>
  <key>LSMinimumSystemVersion</key><string>14.0</string>
  <key>LSUIElement</key><true/>
  <key>NSHighResolutionCapable</key><true/>
</dict>
</plist>
PLIST

# Firma con un certificado estable si existe (así el permiso de Accesibilidad sobrevive a las recompilaciones).
IDENTITY=$(security find-identity -v -p codesigning 2>/dev/null \
  | grep -E '"(Developer ID Application|Apple Development):' | head -1 | awk '{print $2}')
codesign --force --deep --sign "${IDENTITY:--}" "$APP"
echo "Firmado con: ${IDENTITY:-ad-hoc}"
echo "✓ $APP"
