#!/bin/bash
# Compila, instala en /Applications y abre AVD Toolbox
set -euo pipefail
cd "$(dirname "$0")/.."
./scripts/build-app.sh
pkill -x AVDToolbox 2>/dev/null || true
rm -rf "/Applications/AVD Toolbox.app"
cp -R "build/AVD Toolbox.app" /Applications/
open "/Applications/AVD Toolbox.app"
echo "✓ Instalado en /Applications/AVD Toolbox.app"
