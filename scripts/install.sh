#!/bin/bash
# Compila, instala en /Applications y abre AVD Toolbox (macOS).
set -euo pipefail
cd "$(dirname "$0")/.."
./scripts/build-app.sh
# Cierra la versión abierta por nombre exacto de proceso (la anterior en Swift se llamaba AVDToolbox).
pkill -x "AVD Toolbox" 2>/dev/null || true
pkill -x AVDToolbox 2>/dev/null || true
rm -rf "/Applications/AVD Toolbox.app"
cp -R "build/AVD Toolbox.app" /Applications/
open "/Applications/AVD Toolbox.app"
echo "✓ Instalado en /Applications/AVD Toolbox.app"
