#!/usr/bin/env bash
# Pruebas JVM de cada módulo y lint de la debug del módulo de Android (si lo hay). Termina en rojo (salida 1) si algo
# no compila, falla una prueba o lint encuentra un error. Se pasa antes de cada commit. Uso: bash scripts/comprobar.sh
set -u
cd "$(dirname "$0")/.."

# Los módulos salen de settings.gradle.kts: el de Android (el que tiene AndroidManifest.xml) pasa las pruebas de la
# debug y lint; los demás, sus pruebas JVM.
TAREAS=""
RESULTADOS=""
INFORMES=""
LINT=""
for m in $(sed -n 's/^include(":\([a-z]*\)").*/\1/p' settings.gradle.kts); do
  if [ -f "$m/src/main/AndroidManifest.xml" ]; then
    TAREAS="$TAREAS :$m:testDebugUnitTest :$m:lintDebug"
    RESULTADOS="$RESULTADOS $m/build/test-results/testDebugUnitTest"
    INFORMES="$INFORMES $m/build/reports/tests/testDebugUnitTest/index.html"
    LINT="$m/build/reports/lint-results-debug.xml"
  else
    TAREAS="$TAREAS :$m:test"
    RESULTADOS="$RESULTADOS $m/build/test-results/test"
    INFORMES="$INFORMES $m/build/reports/tests/test/index.html"
  fi
done
REGISTRO=build/comprobar.log
mkdir -p build
# Sin resultados de antes: lo que se cuente es de esta pasada.
# shellcheck disable=SC2086
rm -rf $RESULTADOS $LINT

if [ "${OS:-}" = "Windows_NT" ]; then GRADLE=./gradlew.bat; else GRADLE=./gradlew; fi
# shellcheck disable=SC2086
"$GRADLE" $TAREAS --continue >"$REGISTRO" 2>&1
estado=$?

pruebas=0
fallos=0
for carpeta in $RESULTADOS; do
  for xml in "$carpeta"/*.xml; do
    [ -f "$xml" ] || continue
    cabecera=$(grep -o '<testsuite [^>]*>' "$xml" | head -1)
    t=$(echo "$cabecera" | sed -n 's/.* tests="\([0-9]*\)".*/\1/p')
    f=$(echo "$cabecera" | sed -n 's/.* failures="\([0-9]*\)".*/\1/p')
    e=$(echo "$cabecera" | sed -n 's/.* errors="\([0-9]*\)".*/\1/p')
    pruebas=$((pruebas + ${t:-0}))
    fallos=$((fallos + ${f:-0} + ${e:-0}))
  done
done

errores_lint=0
[ -n "$LINT" ] && [ -f "$LINT" ] && errores_lint=$(grep -c 'severity="Error"' "$LINT")

echo "Pruebas ejecutadas: $pruebas, fallos: $fallos"
echo "Errores de lint: $errores_lint"

rojo=0
if [ "$fallos" -gt 0 ]; then
  echo "ROJO: fallan pruebas (detalle en$INFORMES)."
  for carpeta in $RESULTADOS; do grep -h -A3 '<failure' "$carpeta"/*.xml 2>/dev/null; done | head -40
  rojo=1
fi
if [ "$errores_lint" -gt 0 ]; then
  echo "ROJO: lint tiene errores (detalle en ${LINT%.xml}.html)."
  rojo=1
fi
if [ "$estado" -ne 0 ]; then
  echo "ROJO: Gradle terminó con $estado. Lo esencial de $REGISTRO:"
  grep -E '^e: |What went wrong|FAILED|error:' "$REGISTRO" | head -30
  rojo=1
fi
if [ -n "$LINT" ] && [ ! -f "$LINT" ]; then
  echo "ROJO: no se generó $LINT."
  rojo=1
fi
[ "$rojo" -eq 0 ] && echo "VERDE"
exit "$rojo"
