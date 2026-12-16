# Cómo colaborar

Gracias por echar una mano. BalooTV para Windows se diseña para el ordenador: ratón, teclado y una ventana que
cambia de tamaño.

## Qué se acepta

- Fallos, con pasos para reproducirlos.
- Mejoras pequeñas y acotadas.
- Para cambios grandes o de diseño, abre antes una propuesta y lo hablamos.

No se aceptan enlaces a contenido ni a servicios que lo proporcionen.

## Compilar

Kotlin y Compose Multiplatform para escritorio. Requisitos: Windows y JDK 21 (en el Mac, mira más abajo).

1. La clave de TMDB y los ids de Trakt y SIMKL (`TMDB_API_KEY`, `TRAKT_CLIENT_ID`, `SIMKL_CLIENT_ID`) van en un
   `local.properties` en la raíz (ignorado por Git) o como variables de entorno. Pon los tuyos: sin ellos compila
   igual, pero no carga las fichas. Quien compile pone su propio identificador de app de SIMKL (se crea gratis en
   simkl.com/settings/developer); sin él, el programa compila y SIMKL sale como «no disponible».
2. Baja el reproductor y compila:

```bash
python -I scripts/mpv.py                 # baja libmpv (el reproductor) y comprueba su suma SHA-256
./gradlew.bat :escritorio:run            # abre el programa; guarda sus datos aparte, en %APPDATA%\BalooTV-dev
./gradlew.bat :escritorio:packageMsi     # deja el instalador en escritorio/build/compose/binaries/main/msi/
```

El módulo `:escritorio` es el programa; `:cerebro` es el motor que comparte con la app del móvil (Kotlin/JVM puro).
Cómo está hecho por dentro, en [`escritorio/ARQUITECTURA.md`](escritorio/ARQUITECTURA.md).

### En el Mac

macOS 14 o posterior, las herramientas de Xcode (`xcode-select --install`) y el JDK 21 (Temurin). No hace falta
Homebrew ni una cuenta de desarrollador de Apple.

```bash
bash scripts/mpv-macos.sh                # baja libmpv (comprobada con SHA-256) y compila el puente del vídeo
./gradlew :escritorio:probarVideoMac     # prueba del vídeo sola: tiene que terminar con «PRUEBA OK»
./gradlew :escritorio:run                # abre el programa; guarda sus datos aparte, en ~/Library/Application Support/BalooTV-dev
bash scripts/empaquetar-macos.sh         # deja build/macos/BalooTV-escritorio-macos-<x64|arm64>.dmg, firmado ad hoc
```

El `.dmg` sale para la arquitectura del Mac donde se compila (Intel o Apple Silicon).

## Estilo

- Código nuevo, comentarios y textos en castellano de España.
- Commits cortos y en castellano.
- Nada de claves, correos, IPs ni rutas personales en el repositorio.

## Licencia

Al enviar una contribución aceptas que se publique bajo la [GPL-3.0](LICENSE), como el resto del proyecto.
