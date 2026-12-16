# Créditos y licencias

BalooTV para Windows y macOS se distribuye bajo la **GPL-3.0** (ver [`LICENSE`](LICENSE)). Si repartes una versión
modificada, tiene que seguir siendo GPL-3.0 y con su código disponible. La versión macOS requiere macOS 14 (Sonoma) o
posterior y está probada en Intel; Apple Silicon aún no está verificado.

## De dónde viene

El motor de `:cerebro` (motor de reproducción y descargas) y la forma del programa (el Inicio, las filas y las fichas)
vienen de [BalooTV para Android TV](https://github.com/balootvapp/balootv), que es a su vez un fork de
[NuvioTV](https://github.com/NuvioMedia/NuvioTV) 1.1.0-beta.7, GPL-3.0. La interfaz de escritorio es propia. Gracias
a quienes hacen NuvioTV.

## Componentes de terceros

| Componente | Para qué | Licencia |
|---|---|---|
| [mpv](https://mpv.io) / libmpv (`libmpv-2.dll`) | Reproductor. Se reparte la DLL **sin modificar**, de la compilación oficial para Windows que enlaza mpv.io ([shinchiro/mpv-winbuild-cmake](https://github.com/shinchiro/mpv-winbuild-cmake); versión y suma en `escritorio/mpv.properties` y `escritorio/recursos-app/windows/mpv-version.txt`; la baja `scripts/mpv.py`) | LGPL-2.1 o posterior |
| libmpv para macOS (mpv 0.38.0 con FFmpeg 7.0.1, libplacebo, libass y sus dependencias: `libmpv.2.dylib` y las demás de `escritorio/recursos-app/macos-*/`) | Reproductor en macOS. Se reparte **sin modificar**: la que lleva [NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop) en `composeApp/src/desktopMain/native/macos/runtime`, fijada a un commit y comprobada fichero a fichero con SHA-256 (`escritorio/mpv-macos.properties`, `escritorio/mpv-macos-x64.txt` y `escritorio/mpv-macos-arm64.txt`; la baja `scripts/mpv-macos.sh`) | GPL-2.0 o posterior (mpv compilado con `gpl`) y la de cada biblioteca |
| Puente del vídeo de macOS (`escritorio/nativo-mac/BalooVideoMac.m`) | La capa OpenGL donde pinta mpv dentro de la ventana. Adaptado de `player_bridge.mm` de [NuvioDesktop](https://github.com/NuvioMedia/NuvioDesktop) | GPL-3.0 |
| [Inter](https://rsms.me/inter/) (`escritorio/src/main/resources/fuentes/`) | Tipografía | SIL Open Font License 1.1 |
| [Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform), [Kotlin](https://kotlinlang.org), [kotlinx](https://github.com/Kotlin) (serialización y corrutinas), [OkHttp](https://square.github.io/okhttp/), [Coil](https://coil-kt.github.io/coil/) | Interfaz, red, JSON e imágenes | Apache-2.0 |
| [JNA](https://github.com/java-native-access/jna) | Cargar libmpv y acceder a funciones nativas de la plataforma | Apache-2.0 o LGPL-2.1 |
| JRE de [Eclipse Temurin](https://adoptium.net) (dentro del `.msi` y del `.dmg`) | Ejecutar el programa | GPL-2.0 con Classpath Exception |

Como libmpv es LGPL, se puede sustituir la DLL por otra versión compatible. Su código fuente está en mpv.io y en el
repositorio de la compilación citado. La libmpv de macOS es GPL: el código de mpv está en mpv.io y el de esa compilación,
en el repositorio de NuvioDesktop (el commit de `escritorio/mpv-macos.properties`).

La lista completa de dependencias está en `gradle/libs.versions.toml` y `escritorio/build.gradle.kts`.

## Datos y servicios

- Este producto usa la API de TMDB, pero TMDB no lo respalda ni lo certifica.
- Trakt y SIMKL son servicios de terceros; BalooTV solo se conecta a ellos con la cuenta de cada usuario.
- BalooTV no aloja, guarda ni proporciona contenido: cada usuario es responsable de lo que conecta y reproduce.
