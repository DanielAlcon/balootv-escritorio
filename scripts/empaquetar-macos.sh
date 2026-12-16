#!/usr/bin/env bash
# El instalador de macOS: BalooTV.app (de Compose), firmado ad hoc (sin certificado de Apple: no hace falta pagar a
# Apple), dentro de un .dmg con el acceso a Aplicaciones. Comprueba que todo vale para macOS 14. Antes, una vez:
# bash scripts/mpv-macos.sh. Uso: bash scripts/empaquetar-macos.sh
# Deja build/macos/BalooTV-escritorio-macos-<x64|arm64>.dmg y su .sha256.
set -euo pipefail
cd "$(dirname "$0")/.."

if [ "$(uname -s)" != "Darwin" ]; then
  echo "Este script es solo para macOS."
  exit 1
fi
case "$(uname -m)" in
  x86_64) ARQ=x64 ;;
  arm64) ARQ=arm64 ;;
  *) echo "Arquitectura no soportada: $(uname -m)"; exit 1 ;;
esac

# El Mac puede tener Java 25 por defecto (por ejemplo, con SDKMAN), pero Gradle 8.13 necesita Java 21.
# Fuerza el JDK 21 instalado para que no falle con una excepción cuyo único mensaje es "25.0.5.1".
JAVA_21="$(/usr/libexec/java_home -v 21 2>/dev/null || true)"
if [ -z "$JAVA_21" ] || [ ! -x "$JAVA_21/bin/java" ]; then
  echo "No encuentro Java 21. Instala Temurin 21 y comprueba /usr/libexec/java_home -v 21."
  exit 1
fi
export JAVA_HOME="$JAVA_21"
export PATH="$JAVA_HOME/bin:$PATH"
echo "Usando Java 21."

if [ ! -f "escritorio/recursos-app/macos-$ARQ/libbaloovideomac.dylib" ]; then
  echo "Falta el reproductor: ejecuta antes bash scripts/mpv-macos.sh"
  exit 1
fi

# 1. El .app, con Compose (jpackage).
./gradlew --console=plain :escritorio:createDistributable
APP="escritorio/build/compose/binaries/main/app/BalooTV.app"
if [ ! -d "$APP" ]; then
  echo "No se ha generado $APP"
  exit 1
fi

# 2. Firma ad hoc de todo el paquete (lo que se puede sin Apple Developer). Sin restos de atributos que la impidan.
xattr -cr "$APP"
codesign --force --deep --sign - "$APP"
codesign --verify --deep --strict "$APP"
echo "Firmado ad hoc."

# 3. macOS 14 como mínimo: en el Info.plist y en cada binario del paquete.
minimo_plist="$(/usr/libexec/PlistBuddy -c 'Print :LSMinimumSystemVersion' "$APP/Contents/Info.plist")"
if [ "$minimo_plist" != "14.0" ]; then
  echo "LSMinimumSystemVersion es $minimo_plist (tiene que ser 14.0)."
  exit 1
fi
binarios=0
while IFS= read -r -d '' f; do
  file -b "$f" | grep -q "Mach-O" || continue
  minimo="$(vtool -show-build "$f" 2>/dev/null | awk '/minos/ {print $2; exit}')"
  if [ -z "$minimo" ]; then
    minimo="$(otool -l "$f" | awk '/LC_VERSION_MIN_MACOSX/ {getline; getline; print $2; exit}')"
  fi
  mayor="${minimo%%.*}"
  if [ -z "$minimo" ] || [ "$mayor" -gt 14 ]; then
    echo "$f pide macOS ${minimo:-desconocido}: no vale para macOS 14."
    exit 1
  fi
  binarios=$((binarios + 1))
done < <(find "$APP" -type f -print0)
echo "$binarios binarios comprobados: todos valen para macOS 14."

# 4. El .dmg: BalooTV.app y el acceso a Aplicaciones, para arrastrarlo.
SALIDA="build/macos"
NOMBRE="BalooTV-escritorio-macos-$ARQ.dmg"
rm -rf "$SALIDA/dmg" "$SALIDA/$NOMBRE" "$SALIDA/$NOMBRE.sha256"
mkdir -p "$SALIDA/dmg"
ditto "$APP" "$SALIDA/dmg/BalooTV.app"
ln -s /Applications "$SALIDA/dmg/Aplicaciones"
hdiutil create -volname "BalooTV" -srcfolder "$SALIDA/dmg" -ov -format UDZO "$SALIDA/$NOMBRE" >/dev/null
rm -rf "$SALIDA/dmg"
hdiutil verify "$SALIDA/$NOMBRE" >/dev/null
(cd "$SALIDA" && shasum -a 256 "$NOMBRE" > "$NOMBRE.sha256")
echo "Listo: $SALIDA/$NOMBRE ($(du -h "$SALIDA/$NOMBRE" | cut -f1))"
cat "$SALIDA/$NOMBRE.sha256"
