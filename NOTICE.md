# Créditos y licencias

BalooTV para Windows se distribuye bajo la **GPL-3.0** (ver [`LICENSE`](LICENSE)). Si repartes una versión modificada,
tiene que seguir siendo GPL-3.0 y con su código disponible.

## De dónde viene

El motor de `:cerebro` (motor de reproducción y descargas) y la forma del programa (el Inicio, las filas y las fichas)
vienen de [BalooTV para Android TV](https://github.com/balootvapp/balootv), que es a su vez un fork de
[NuvioTV](https://github.com/NuvioMedia/NuvioTV) 1.1.0-beta.7, GPL-3.0. La interfaz para Windows es propia. Gracias a
quienes hacen NuvioTV.

## Componentes de terceros

| Componente | Para qué | Licencia |
|---|---|---|
| [mpv](https://mpv.io) / libmpv (`libmpv-2.dll`) | Reproductor. Se reparte la DLL **sin modificar**, de la compilación oficial para Windows que enlaza mpv.io ([shinchiro/mpv-winbuild-cmake](https://github.com/shinchiro/mpv-winbuild-cmake); versión y suma en `escritorio/mpv.properties` y `escritorio/recursos-app/windows/mpv-version.txt`; la baja `scripts/mpv.py`) | LGPL-2.1 o posterior |
| [Inter](https://rsms.me/inter/) (`escritorio/src/main/resources/fuentes/`) | Tipografía | SIL Open Font License 1.1 |
| [Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform), [Kotlin](https://kotlinlang.org), [kotlinx](https://github.com/Kotlin) (serialización y corrutinas), [OkHttp](https://square.github.io/okhttp/), [Coil](https://coil-kt.github.io/coil/) | Interfaz, red, JSON e imágenes | Apache-2.0 |
| [JNA](https://github.com/java-native-access/jna) | Cargar libmpv y usar el cifrado de Windows | Apache-2.0 o LGPL-2.1 |
| JRE de [Eclipse Temurin](https://adoptium.net) (dentro del `.msi`) | Ejecutar el programa | GPL-2.0 con Classpath Exception |

Como libmpv es LGPL, se puede sustituir la DLL por otra versión compatible. Su código fuente está en mpv.io y en el
repositorio de la compilación citado.

La lista completa de dependencias está en `gradle/libs.versions.toml` y `escritorio/build.gradle.kts`.

## Datos y servicios

- Este producto usa la API de TMDB, pero TMDB no lo respalda ni lo certifica.
- Trakt y SIMKL son servicios de terceros; BalooTV solo se conecta a ellos con la cuenta de cada usuario.
- BalooTV no aloja, guarda ni proporciona contenido: cada usuario es responsable de lo que conecta y reproduce.
