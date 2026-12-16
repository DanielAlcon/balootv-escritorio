#!/usr/bin/env bash
# Hace el icono de macOS (escritorio/icono/balootv.icns) desde el logo (.github/img/balootv.svg), solo con lo que trae
# macOS: Quick Look pasa el SVG a PNG, sips lo escala e iconutil lo empaqueta. Como los iconos de macOS, el dibujo va en
# 824 px dentro de un lienzo transparente de 1024. Uso: bash scripts/icono-macos.sh
set -euo pipefail
cd "$(dirname "$0")/.."

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

qlmanage -t -s 1024 -o "$TMP" .github/img/balootv.svg >/dev/null 2>&1
if [ ! -f "$TMP/balootv.svg.png" ]; then
  echo "Quick Look no ha podido pasar el SVG a PNG."
  exit 1
fi
sips -z 824 824 "$TMP/balootv.svg.png" --out "$TMP/cuerpo.png" >/dev/null
sips --padToHeightWidth 1024 1024 "$TMP/cuerpo.png" --out "$TMP/base.png" >/dev/null
mkdir -p "$TMP/BalooTV.iconset"
for s in 16 32 128 256 512; do
  sips -z "$s" "$s" "$TMP/base.png" --out "$TMP/BalooTV.iconset/icon_${s}x${s}.png" >/dev/null
  sips -z $((s * 2)) $((s * 2)) "$TMP/base.png" --out "$TMP/BalooTV.iconset/icon_${s}x${s}@2x.png" >/dev/null
done
iconutil -c icns "$TMP/BalooTV.iconset" -o escritorio/icono/balootv.icns
echo "Hecho: escritorio/icono/balootv.icns"
