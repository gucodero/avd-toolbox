#!/bin/bash
# Crea y sube el tag de una release desde main. GitHub Actions (release.yml) genera los instaladores
# y publica la release con ellos.
#   ./scripts/release.sh 1.2.0
#   ./scripts/release.sh 1.3.0-beta.1    (pre-release)
set -euo pipefail
cd "$(dirname "$0")/.."

VERSION="${1:-}"
if ! [[ "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.]+)?$ ]]; then
  echo "Uso: $0 MAYOR.MENOR.PARCHE[-sufijo]   (p. ej. 1.2.0)" >&2
  exit 1
fi
if [ "${VERSION%%.*}" -lt 1 ]; then
  echo "La versión mayor debe ser 1 o más (lo exige el .dmg de macOS)." >&2
  exit 1
fi
TAG="v$VERSION"

[ "$(git branch --show-current)" = main ] || { echo "Las releases salen de main." >&2; exit 1; }
[ -z "$(git status --porcelain)" ] || { echo "Hay cambios sin commitear." >&2; exit 1; }
git fetch --quiet origin main --tags
[ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || { echo "main no coincide con origin/main." >&2; exit 1; }
if git rev-parse -q --verify "refs/tags/$TAG" >/dev/null; then echo "El tag $TAG ya existe." >&2; exit 1; fi

git tag -a "$TAG" -m "AVD Toolbox $VERSION"
git push origin "$TAG"
echo "✓ $TAG subido. Sigue la release en: https://github.com/gucodero/avd-toolbox/actions/workflows/release.yml"
