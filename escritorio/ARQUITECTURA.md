# Arquitectura del programa de ordenador (Windows y macOS)

Compatibilidad: Windows 10/11 y macOS 14 (Sonoma) o posterior, probado en Mac Intel. Apple Silicon aún no está
verificado.

`:escritorio` es Compose Desktop sobre JDK 21, paquete `app.balootv.escritorio`. Usa `:cerebro` (Kotlin/JVM puro, el motor
que comparte con la app del móvil) **sin cambios**. Sin inyección de dependencias: se montan a mano en `Aplicacion.kt`.

Paquetes:

- `datos/`: dónde guarda y cómo. `FicheroJson` (escritura por fichero temporal), `AlmacenCifrado` con DPAPI en Windows y
  `CifradorLlaveroMac` (AES-GCM con llave en el Llavero) en macOS, `Carpetas`, `Ajustes`, `Puntos` (por dónde ibas).
- `reproductor/`: mpv (`libmpv-2.dll` en Windows; `libmpv.2.dylib` y puente OpenGL en macOS), cargado con JNA
  (`Mpv`, `MotorMpv`); vídeo en su ventana (`VentanaVideo`) y controles Compose encima (`PantallaReproductor`), pistas
  (`PistasMpv`) y `SeguimientoLocal`.
- `inicio/`: portado de la tele. Inicio (`FilasInicio`, `RepositorioInicio`), Seguir viendo, Mi lista y el historial
  local. Las filas de Películas, Series y Anime (`Catalogo`, `ConfigCatalogo`, `OpcionesAvanzadas`) viven desde la
  1.0.6 en `:cerebro` (`catalogo/`), compartidas con el móvil. `OpcionesAvanzadas` son las opciones de Catálogo en
  Ajustes, siempre a la vista (ya no hay interruptor de modo avanzado); quien lo tenía apagado vuelve a lo de siempre
  una sola vez con `Ajustes.sinModoAvanzado`, al leer `ajustes.json`. Los resúmenes de la lista de Ajustes salen de
  `cerebro/.../ajustes/ResumenAjustes.kt` (`SeccionAjustes`, `ResumenAjustes`) y los créditos de `CreditosBalooTV`.
- `trakt/`: cliente, vinculación por código, repositorio y `SeguimientoTrakt` (avisos al ver).
- `episodios/`: Cinemeta, la numeración de las fuentes. `tmdb/`: notas y datos para el motor de fuentes.
- `ficha/`: película y serie (Reproducir, Cambiar fuente, Mi lista, episodios, saga y Más como esta).
- `actualizador/`: mira `releases/latest` de `balootvapp/balootv-escritorio` y baja el `.msi` de Windows o el `.dmg`
  de macOS para la arquitectura del ordenador.
- `ui/`: barra de pestañas, pantallas, bienvenida, Ajustes, tema y componentes. Modelo de UI propio: `modelo/Tarjeta`.

Dónde guarda: en Windows, `%APPDATA%\BalooTV` el programa instalado y `%APPDATA%\BalooTV-dev` el de desarrollo; en
macOS, `~/Library/Application Support/BalooTV` y `BalooTV-dev`. Nunca se mezclan.
Ficheros: `puntos.json` (por dónde vas), `vistos.json` (historial local), `mi-lista.json` (Mi lista y cambios sin subir),
`inicio.json` (el Inicio de hoy), `trakt-pendientes.json` (vistos sin subir a Trakt), `ajustes.json`, y los secretos
(servicio y su clave, fuentes, sesión de Trakt) cifrados, uno por fichero `.dat`.

El `.msi` lo hace jpackage a través del plugin de Compose (`packageMsi`); la versión sale de `versionEscritorio` en
`escritorio/build.gradle.kts`.

## En macOS

Lo que cambia lo decide `Plataforma` (`esMac`, `arquitectura`, y los textos «este Mac» y «macOS»):

- `datos/`: la carpeta es `~/Library/Application Support/BalooTV` (y `BalooTV-dev`). Los secretos van con
  `CifradorLlaveroMac` en lugar de DPAPI: AES-GCM con una llave de 256 bits guardada en el llavero del usuario
  (servicio «BalooTV»), que guarda y lee la herramienta `security` de macOS (así no pide permiso tras actualizar).
- `reproductor/mac/`: en macOS mpv no acepta el `wid` de una ventana. `VideoMac` es el puente nativo
  (`escritorio/nativo-mac/BalooVideoMac.m`, adaptado de NuvioDesktop): una capa OpenGL encima del contenido de la ventana
  del vídeo donde mpv pinta con su API de render (`vo=libmpv`). `VistaNativaMac` saca la vista nativa de una ventana de
  AWT (por reflexión, con los `--add-opens` de `jvmArgsMac`). La capa de controles es ventana hija de la del vídeo (se
  mueve con ella) y la pantalla completa es la de macOS. El vídeo se suelta antes de cerrar mpv. `PruebaVideoMac` es la
  prueba sola (`./gradlew :escritorio:probarVideoMac`).
- libmpv (la de NuvioDesktop, fijada y comprobada con SHA-256) y el puente los prepara `scripts/mpv-macos.sh` en
  `escritorio/recursos-app/macos-<x64|arm64>/`; antes de cada `mpv_create` los números van en formato C (con el sistema
  en castellano, mpv no arranca).
- `actualizador/`: baja `BalooTV-escritorio-macos-<x64|arm64>.dmg` y lo abre con `open`.
- El `.dmg` lo hace `scripts/empaquetar-macos.sh`: `createDistributable`, firma ad hoc (sin certificado de Apple),
  comprobación de macOS 14 en cada binario y `hdiutil`. ⌃⌘F pone la pantalla completa (F11 es del sistema).
