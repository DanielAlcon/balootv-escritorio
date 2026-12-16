#!/usr/bin/env bash
# Prepara el reproductor de macOS: baja libmpv (la de NuvioDesktop, fijada en escritorio/mpv-macos.properties), comprueba
# cada fichero con su SHA-256 y compila el puente del vídeo (escritorio/nativo-mac/BalooVideoMac.m). Lo deja todo junto
# en escritorio/recursos-app/macos-<arquitectura>/, donde lo empaqueta :escritorio. Solo usa lo que traen macOS y Xcode
# (curl, shasum, clang, codesign, vtool, otool): no hace falta Homebrew. Pide el JDK 21 (JAVA_HOME o el instalado).
#
# Uso: bash scripts/mpv-macos.sh
set -euo pipefail
cd "$(dirname "$0")/.."

if [ "$(uname -s)" != "Darwin" ]; then
  echo "Este script es solo para macOS."
  exit 1
fi
case "$(uname -m)" in
  x86_64) ARQ=x64; ARQ_CLANG=x86_64; ARQ_NUVIO=x86_64 ;;
  arm64) ARQ=arm64; ARQ_CLANG=arm64; ARQ_NUVIO=arm64 ;;
  *) echo "Arquitectura no soportada: $(uname -m)"; exit 1 ;;
esac

CONFIG=escritorio/mpv-macos.properties
valor() { sed -n "s/^$1=//p" "$CONFIG"; }
COMMIT="$(valor commit)"
CABECERAS="$(valor cabeceras)"
LISTA="escritorio/mpv-macos-$ARQ.txt"
DESTINO="escritorio/recursos-app/macos-$ARQ"
CACHE="build/mpv-macos/$ARQ"
INCLUIR="build/mpv-macos/include"
BASE="https://media.githubusercontent.com/media/NuvioMedia/NuvioDesktop/$COMMIT/composeApp/src/desktopMain/native/macos/runtime/$ARQ_NUVIO"

suma() { shasum -a 256 "$1" | cut -d' ' -f1; }

# 1. libmpv y todo lo que necesita: cada fichero, con su suma; si no coincide, no se usa.
mkdir -p "$DESTINO" "$CACHE"
rm -f "$DESTINO"/*.dylib
n=0
while read -r esperada nombre; do
  [ -n "${nombre:-}" ] || continue
  f="$CACHE/$nombre"
  if [ ! -f "$f" ] || [ "$(suma "$f")" != "$esperada" ]; then
    echo "Bajando $nombre…"
    curl -sSL --fail --retry 3 -o "$f.parcial" "$BASE/$nombre"
    if [ "$(suma "$f.parcial")" != "$esperada" ]; then
      rm -f "$f.parcial"
      echo "La suma SHA-256 de $nombre no coincide: no se usa."
      exit 1
    fi
    mv "$f.parcial" "$f"
  fi
  cp "$f" "$DESTINO/$nombre"
  n=$((n + 1))
done < "$LISTA"
echo "libmpv: $n ficheros comprobados."

# 2. Las cabeceras de libmpv (solo para compilar el puente).
mkdir -p "$INCLUIR/mpv"
for h in client render render_gl; do
  esperada="$(valor "suma_$h")"
  f="$INCLUIR/mpv/$h.h"
  if [ ! -f "$f" ] || [ "$(suma "$f")" != "$esperada" ]; then
    curl -sSL --fail --retry 3 -o "$f" "https://raw.githubusercontent.com/mpv-player/mpv/$CABECERAS/libmpv/$h.h"
    if [ "$(suma "$f")" != "$esperada" ]; then
      rm -f "$f"
      echo "La suma SHA-256 de $h.h no coincide: no se usa."
      exit 1
    fi
  fi
done

# 3. El puente del vídeo, junto a libmpv: la encuentra a su lado (@loader_path).
JDK="${JAVA_HOME:-}"
if [ -z "$JDK" ]; then JDK="$(/usr/libexec/java_home -v 21)"; fi
if [ ! -f "$JDK/include/jni.h" ]; then
  echo "No encuentro el JDK 21 (pon JAVA_HOME o instala Temurin 21)."
  exit 1
fi
xcrun clang -dynamiclib -fobjc-arc -arch "$ARQ_CLANG" -mmacosx-version-min=14.0 -O2 \
  -Wall -Wextra -Wno-unused-parameter \
  -I"$JDK/include" -I"$JDK/include/darwin" -I"$INCLUIR" \
  -framework Cocoa -framework QuartzCore -framework OpenGL \
  -L"$DESTINO" -lmpv.2 -Wl,-rpath,@loader_path -install_name @rpath/libbaloovideomac.dylib \
  -o "$DESTINO/libbaloovideomac.dylib" escritorio/nativo-mac/BalooVideoMac.m
codesign --force --sign - "$DESTINO/libbaloovideomac.dylib"
echo "Puente del vídeo compilado."

# 4. Nada de lo que va en el programa puede pedir un macOS más nuevo que el 14.
for f in "$DESTINO"/*.dylib; do
  minimo="$(vtool -show-build "$f" 2>/dev/null | awk '/minos/ {print $2; exit}')"
  if [ -z "$minimo" ]; then
    minimo="$(otool -l "$f" | awk '/LC_VERSION_MIN_MACOSX/ {getline; getline; print $2; exit}')"
  fi
  mayor="${minimo%%.*}"
  if [ -z "$minimo" ] || [ "$mayor" -gt 14 ]; then
    echo "$(basename "$f") pide macOS ${minimo:-desconocido}: no vale para macOS 14."
    exit 1
  fi
done
echo "Listo: $DESTINO ($n ficheros de libmpv y el puente; todos valen para macOS 14)."
