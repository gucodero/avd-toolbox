#!/bin/bash
# Genera la app de este sistema con Gradle (Compose Desktop + jpackage).
#   macOS:   build/AVD Toolbox.app (firmada; con --dmg también el .dmg)
#   Windows: usa "gradlew.bat :app:packageReleaseMsi" (ver README)
#   Linux:   con --deb o --rpm genera el paquete
set -euo pipefail
cd "$(dirname "$0")/.."

# gradlew necesita un JDK para arrancar: si no hay uno en JAVA_HOME ni en el PATH, usamos el JBR de
# Android Studio o un JDK 17+ que Gradle ya haya descargado.
if [ -z "${JAVA_HOME:-}" ] && ! java -version >/dev/null 2>&1; then
  for candidate in \
    "/Applications/Android Studio.app/Contents/jbr/Contents/Home" \
    "$HOME/Applications/Android Studio.app/Contents/jbr/Contents/Home" \
    "$HOME/.local/share/JetBrains/Toolbox/apps/android-studio/jbr" \
    /opt/android-studio/jbr \
    $(ls -d "$HOME"/.gradle/jdks/*/ 2>/dev/null | sort -r); do
    for home in "$candidate" "$candidate/Contents/Home" "$candidate"/*/Contents/Home "$candidate"/*; do
      if [ -x "$home/bin/java" ] && "$home/bin/java" -version 2>&1 | grep -qE 'version "(1[7-9]|2[0-9])'; then
        export JAVA_HOME="$home"; break 2
      fi
    done
  done
  [ -n "${JAVA_HOME:-}" ] && echo "JAVA_HOME=$JAVA_HOME"
fi

case "$(uname -s)" in
  Darwin)
    # Regenera el icono si falta o si cambió el script que lo dibuja (y de paso el .png y el .ico)
    if [ ! -f Resources/AppIcon.icns ] || [ scripts/make-icon.swift -nt Resources/AppIcon.icns ]; then
      ICONSET="$(mktemp -d)/AppIcon.iconset"
      swift scripts/make-icon.swift "$ICONSET" Resources/AppIcon.png
      iconutil -c icns "$ICONSET" -o Resources/AppIcon.icns
      rm -rf "$(dirname "$ICONSET")"
      if command -v magick >/dev/null; then
        magick Resources/AppIcon.png -define icon:auto-resize=256,128,64,48,32,16 Resources/AppIcon.ico
      fi
    fi

    ./gradlew :app:createReleaseDistributable
    APP="build/AVD Toolbox.app"
    rm -rf "$APP"
    mkdir -p build
    cp -R "app/build/compose/binaries/main-release/app/AVD Toolbox.app" "$APP"

    # Firma con un certificado estable si existe (así el permiso de Accesibilidad sobrevive a las recompilaciones).
    IDENTITY=$(security find-identity -v -p codesigning 2>/dev/null \
      | grep -E '"(Developer ID Application|Apple Development):' | head -1 | awk '{print $2}')
    codesign --force --deep --sign "${IDENTITY:--}" "$APP"
    echo "Firmado con: ${IDENTITY:-ad-hoc}"
    echo "✓ $APP"

    if [ "${1:-}" = "--dmg" ]; then
      ./gradlew :app:packageReleaseDmg
      echo "✓ $(ls app/build/compose/binaries/main-release/dmg/*.dmg)"
    fi
    ;;
  Linux)
    case "${1:---deb}" in
      --rpm) ./gradlew :app:packageReleaseRpm; ls app/build/compose/binaries/main-release/rpm/*.rpm ;;
      *)     ./gradlew :app:packageReleaseDeb; ls app/build/compose/binaries/main-release/deb/*.deb ;;
    esac
    ;;
  *)
    echo "En Windows: gradlew.bat :app:packageReleaseMsi" >&2
    exit 1
    ;;
esac
