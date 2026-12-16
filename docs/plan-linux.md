# Linux (CachyOS): plan y estado

Documento de trabajo de la rama `linux`: la revisión del código, las decisiones y las fases del soporte de Linux. Al
cerrar un paso, marca su casilla y apunta en la [bitácora](#bitácora) qué se probó y qué salió. Cuando el soporte esté
hecho, lo que siga valiendo pasa a `escritorio/ARQUITECTURA.md` y `CONTRIBUTING.md`, y este fichero se borra.

## Decisiones

- **Configuración objetivo:** CachyOS (Arch) con KDE Plasma 6 en Wayland y GPU AMD (Mesa). Es la única que se dará por
  probada; NVIDIA, Hyprland, Niri, Sway y GNOME quedan sin verificar.
- **Capa de controles del reproductor:** primero se prueba el diseño de dos ventanas de Windows (fase 0); solo si no
  vale, se hace el de una sola ventana (fase 2).
- **Alcance:** uso personal. Se compila en el propio Linux y se instala con un PKGBUILD (`makepkg -si`); sin CI ni AUR
  por ahora. El actualizador solo avisa.
- **Claves:** la llave AES-GCM va en el llavero del sistema (KWallet, por Secret Service, con `secret-tool`); si no hay
  llavero, en un fichero que solo puede leer tu usuario. Se recuerda cuál se usó, para no cambiar de uno a otro sin
  avisar.
- **Dónde se trabaja:** en el propio Linux. `jpackage` solo empaqueta para el sistema donde corre y
  `compose.desktop.currentOs` trae la Skia de ese sistema: lo compilado en el Mac no sirve en Linux. En el Mac se puede
  escribir código y pasar las pruebas que no dependen del sistema, y conviene comprobar ahí que macOS sigue bien
  (`./gradlew :escritorio:test` y `./gradlew :escritorio:probarVideoMac`).

## Preparar el equipo (una vez)

```bash
sudo pacman -S --needed git jdk21-openjdk mpv libsecret
git clone -b linux <url-del-repositorio>
```

- Gradle 8.13 no arranca con Java 25 (el `jdk-openjdk` de Arch). Si el 21 no es el de por defecto:
  `sudo archlinux-java set java-21-openjdk`, o `JAVA_HOME=/usr/lib/jvm/java-21-openjdk`.
- `local.properties` no está en Git: créalo con `cp local.example.properties local.properties` y pon tus claves, o
  cópialo a mano del otro ordenador. Nunca lo subas.
- Que el llavero responde (tiene que salir `prueba`):

  ```bash
  printf prueba | secret-tool store --label='BalooTV prueba' service balootv-prueba account prueba
  secret-tool lookup service balootv-prueba account prueba; echo
  secret-tool clear service balootv-prueba account prueba
  ```

  Si falla, mira que KWallet esté activo y con la interfaz Secret Service; si no, el programa usará el fichero.
- `echo $XDG_SESSION_TYPE` tiene que decir `wayland`. Opcional: `vainfo` (paquete `libva-utils`) dice qué códecs
  decodifica la GPU.

## Qué falla hoy en Linux

Todo lo que no es macOS va por la rama de Windows (`Plataforma.esMac` es un sí o no). Rutas desde
`escritorio/src/main/kotlin/app/balootv/escritorio/`.

| Qué | Qué pasa en Linux | Dónde |
|---|---|---|
| Claves | Usa DPAPI (`CifradorDpapi`), que no existe: guardar la clave del servicio falla con un error nativo y puede cerrar el programa | `Aplicacion.kt:57`, `datos/Cifrador.kt` |
| libmpv | Busca `libmpv-2`, el nombre de la DLL de Windows | `reproductor/Mpv.kt:61-73` |
| Arranque de mpv | `mpv_create` falla: la JVM pone los números del sistema (coma decimal) y mpv pide los de C; el arreglo (`ponerNumerosC`) solo se aplica en macOS | `reproductor/Mpv.kt:64` |
| Ventana del vídeo | Sin `gpu-context`, en Wayland mpv abre su propia ventana en lugar de pintar en la del programa | `reproductor/MotorMpv.kt:47-51` |
| Capa de controles | `ComposeDialog` transparente: en Linux pierde la aceleración (CMP-5957) y, según CMP-3887, puede pedir JDK 22 o posterior | `reproductor/VentanaVideo.kt:43,74-77` |
| Carpeta de datos | Crea `~/AppData/Roaming/BalooTV` | `datos/Carpetas.kt:23-24` |
| Actualizador | Baja el `.msi` y lanza `msiexec` | `actualizador/Actualizador.kt:45,99-101` |
| Navegador | `Desktop.browse` sin respaldo: «Abrir en el navegador» (vincular Trakt o SIMKL) puede no hacer nada | `ui/ajustes/PantallaAjustes.kt:476,495` |
| Textos | «solo tu usuario de Windows», «para Windows» y `windows` como app de SIMKL | `ui/ajustes/TextosFuentes.kt:18-19`, `Aplicacion.kt:108`, `Plataforma.kt:17-20` |
| Empaquetado | Solo `Msi` y `Dmg`; sin bloque `linux {}` ni icono PNG | `escritorio/build.gradle.kts:153-182` |

Ya vale tal cual: `BarraOscura` (no hace nada fuera de Windows), `Escalado` (la interfaz crece con la ventana, lo que
disimula casi todas las rarezas de escala de Linux), F11, `:cerebro`, `scripts/comprobar.sh` y las tres pruebas de
`:escritorio` (pasan el sistema como parámetro o se saltan con `assumeTrue`). Las posiciones de los campos de
`mpv_event` que lee `MotorMpv` valen igual en Linux x86-64, y `Native.getComponentID` da el XID del `Canvas`.

## Trampas de Linux

Salen del manual de mpv y del puente de Linux de NuvioDesktop, que mete mpv en un `Canvas` de AWT igual que BalooTV en
Windows (ver [referencias](#referencias)).

1. **`--wid` solo en X11.** mpv no puede pintar dentro de una ventana ajena en Wayland. El programa va por XWayland (la
   JDK 21 lo hace sola) y mpv tiene que ir a X11: `gpu-context=x11egl,x11vk` (mpv acepta la lista en orden; `x11vk` es
   el respaldo para NVIDIA).
2. **Números en C.** Antes de cada `mpv_create`, `setlocale(LC_NUMERIC, "C")` con JNA (en glibc `LC_NUMERIC` vale 1;
   en macOS, 4). No cambia cómo escribe los números Java (`java.util.Locale`).
3. **Manejador de errores de X.** Al cerrar su salida de vídeo X11, mpv deja el de Xlib por defecto, que termina el
   proceso ante cualquier error de X: el siguiente error inofensivo de AWT cierra el programa. Hay que guardar el de AWT
   al arrancar y reponerlo tras cada `mpv.close()`. Para leer el actual con JNA, `XSetErrorHandler` con un manejador
   vacío de paso, nunca con NULL (dejaría un instante el de por defecto).
4. **`_JAVA_AWT_WM_NONREPARENTING=1` en Wayland.** Con XWayland las ventanas X11 no van dentro de un marco del gestor
   de ventanas, y AWT, si no lo sabe, puede quedarse con un tamaño viejo del `Canvas`. La JVM la lee al arrancar: va en
   el lanzador y en `environment()` de Gradle, no en el código.
5. **libmpv del sistema.** El paquete `mpv` de Arch (0.42) trae `libmpv.so.2`: JNA la carga por ese nombre. No se
   empaqueta (arrastraría ffmpeg, libplacebo, Mesa…).
6. **Java para Gradle.** Gradle 8.13 no corre en Java 25: hace falta `jdk21-openjdk`.

## Fases

### Fase 0 · Prueba del vídeo (decide la capa de controles)

- [ ] `Plataforma`: Windows, macOS o Linux (`esLinux`), sin romper los usos de `esMac`.
- [ ] `Mpv.kt`: `cargarLinux()` (la carpeta de `balootv.mpv.dir` o la `libmpv.so.2` del sistema) y `ponerNumerosC()`
  también en Linux.
- [ ] `MotorMpv`: en Linux, `vo=gpu-next`, `gpu-context=x11egl,x11vk` y `hwdec=auto-safe`.
- [ ] El manejador de errores de X vuelve tras cerrar mpv.
- [ ] `_JAVA_AWT_WM_NONREPARENTING=1` para `run` y para la prueba en sesiones Wayland.
- [ ] `PruebaVideoLinux` y `./gradlew :escritorio:probarVideoLinux`, como `probarVideoMac`:
  - imagen de prueba, H.264 y HEVC (los vídeos de `PruebaVideoMac`); `hwdec-current` (tiene que ser `vaapi`) y
    fotogramas caídos;
  - CPU del proceso con los controles a la vista;
  - entrar y salir de pantalla completa; mover la ventana y ver que la capa la sigue;
  - si el `Canvas` recibe el ratón mientras mpv pinta (con `input-cursor=no` mpv no debería quedárselo; lo necesita el
    plan de una sola ventana);
  - cerrar sin que se caiga el programa;
  - preguntar si se ven los controles (en Wayland no hay forma fiable de capturar la pantalla);
  - opción para repetirla con JDK 25 (por ejemplo, `-PjdkPrueba=25`).

**Se queda el diseño de dos ventanas si se cumple todo:**

- los controles se ven, transparentes, encima del vídeo (con JDK 21 o, si no, con JDK 25);
- siguen a la ventana al moverla, cambiarla de tamaño o maximizarla, y quedan encima en pantalla completa;
- espacio, flechas, F y Esc llegan al reproductor, y el puntero se esconde a los 3 s;
- la CPU con los controles a la vista es razonable;
- cerrar el reproductor nunca tira el programa.

Resultado: _pendiente_.

Commits previstos: `Linux: Plataforma con Linux`, `Linux: carga la libmpv del sistema (números en C, contexto X11)`,
`Linux: el manejador de errores de X vuelve tras cerrar mpv` y `Linux: prueba del vídeo (./gradlew
:escritorio:probarVideoLinux)`.

### Fase 1 · Lo propio de Linux

- [ ] **Datos:** `$XDG_DATA_HOME/BalooTV` (si no está, `~/.local/share/BalooTV`) y `BalooTV-dev` en desarrollo. La
  caché sigue en `<datos>/cache`, como en los otros sistemas. `CarpetasLinuxTest`.
- [ ] **Claves:** `CifradorLlaveroMac` ya es AES-GCM sobre un `Llavero`: se renombra `CifradorLlavero` y se añaden:
  - `LlaveroSecretService`, con `secret-tool lookup` y `store` (la llave en hexadecimal por la entrada, como
    `LlaveroSecurity`). Si termina con 1 sin nada en stderr, la llave no está; con texto en stderr es un fallo del
    servicio, y entonces **nunca** se crea una llave nueva (dejaría ilegibles los `.dat`).
  - `LlaveroFichero`: 32 bytes en un fichero `rw-------`.
  - Una marca de cuál creó la llave, para no pasar del llavero al fichero (o al revés) porque KWallet esté cerrado un
    momento.
  - Pruebas: en memoria, los permisos del fichero y una con el `secret-tool` de verdad (`assumeTrue` y un servicio de
    prueba).
- [ ] **Textos:** «Linux», «este PC», la ayuda de la clave según dónde vaya la llave, y `linux` como app de SIMKL.
- [ ] **Navegador:** `abrirWeb` prueba `xdg-open` si `Desktop.browse` no puede.
- [ ] **Actualizador:** en Linux solo avisa: dice que hay una versión nueva y su botón abre la página de esa versión
  (`html_url` de GitHub). Se actualiza con `git pull` y el script de empaquetado. Con su prueba.
- [ ] **Pantalla:** comprobar que no se apaga ni se bloquea en 30 min de vídeo (el `stop-screensaver` de mpv por
  XWayland no está garantizado en KWin). Si se apaga, mantener `systemd-inhibit --what=idle … sleep infinity` mientras
  se reproduce, tras comprobar que Plasma lo respeta.

### Fase 2 · La capa de controles, según la fase 0

- **Vale con JDK 21:** nada más.
- **Solo vale con JDK 25:** Linux empaqueta JDK 25 (`compose.desktop.application.javaHome`, solo en Linux); se sigue
  compilando con 21.
- **Vale pero gasta mucha CPU:** la barra de tiempo se refresca unas pocas veces por segundo en lugar de a cada
  fotograma (no se nota en una barra de 5 dp).
- **No vale:** una sola ventana, como NuvioDesktop:
  - los controles Compose se pintan fuera de pantalla (`ImageComposeScene`) y sus píxeles (BGRA premultiplicado) se le
    dan a mpv con `overlay-add`, con doble búfer y solo mientras se ven (`overlay-remove` al esconderse);
  - el ratón y el teclado de la ventana del vídeo se reenvían a la escena;
  - `PantallaReproductor` se reutiliza detrás de una capa pequeña para el puntero y el foco (hoy usa `ventana.capa`
    directamente).

### Fase 3 · Empaquetar y documentar

- [ ] `escritorio/build.gradle.kts`: `esLinux` y `linux { iconFile … }`; la variable de Wayland en `run` y en
  `probarVideoLinux`.
- [ ] `escritorio/linux/`:
  - lanzador `balootv`: pone la variable en Wayland y ejecuta `/opt/balootv/bin/BalooTV`;
  - `.desktop` con `StartupWMClass` (compruébalo con `xprop WM_CLASS`, del paquete `xorg-xprop`; AWT lo saca de la
    clase principal, normalmente `app-balootv-escritorio-MainKt`);
  - plantilla de PKGBUILD: `depends=(mpv libsecret xdg-utils)`, `options=(!strip !debug)` y todo en `/opt/balootv`.
- [ ] `scripts/empaquetar-linux.sh [--instalar]`: busca Java 21, comprueba `libmpv.so.2`, hace `createDistributable`
  (la comprobación de TMDB sigue valiendo) y deja el tarball y su `.sha256` en `build/linux/`; con `--instalar`, además,
  `makepkg -si`. Actualizar es volver a ejecutarlo.
- [ ] `CONTRIBUTING.md` y `escritorio/ARQUITECTURA.md`: sección de Linux. README, NOTICE y la plantilla de fallos no
  cambian mientras no se publique.

## Comprobar en el equipo

- `probarVideoLinux` termina en `PRUEBA OK` y el HEVC va por `vaapi`.
- Guardar la clave del servicio, cerrar y abrir: sigue ahí, y `secret-tool lookup service BalooTV …` encuentra la llave.
- Vincular Trakt o SIMKL abre el navegador.
- En el reproductor:
  - los paneles de fuentes y pistas, F, F11, Esc, el doble clic y el puntero que se esconde;
  - tras Alt+Tab y volver, las teclas siguen llegando;
  - con la escala de pantalla al 125 % y al 150 %;
  - programa a pantalla completa → reproductor → vuelta: sigue a pantalla completa.
- 30 min de vídeo sin que se apague la pantalla; abrir y cerrar el reproductor 10 veces sin que se caiga; el
  `arranque.log` en `~/.local/share/BalooTV`.

## Límites conocidos

- Va por XWayland, no por Wayland nativo: mpv solo se mete en ventanas X11.
- Sin HDR: por XWayland, `gpu-next` lo pasa a SDR.
- Sin probar: NVIDIA, Hyprland, Niri, Sway y GNOME. Quedan preparados el respaldo `x11vk` y el plan de una sola
  ventana, pero no se anuncian.

## Referencias

- Compose: [CMP-5957](https://youtrack.jetbrains.com/issue/CMP-5957) (las ventanas transparentes pierden la
  aceleración en Linux y en NVIDIA ni se ven; abierto) y [CMP-3887](https://youtrack.jetbrains.com/issue/CMP-3887)
  (según un comentario, en Linux funcionan desde JDK 22).
- NuvioDesktop,
  [`player_bridge.cpp` de Linux](https://github.com/NuvioMedia/NuvioDesktop/blob/Dev/composeApp/src/desktopMain/native/linux/player_bridge.cpp):
  `wid` en un `Canvas` de AWT, `setlocale`, `gpu-context` con respaldo, el manejador de errores de X,
  `_JAVA_AWT_WM_NONREPARENTING` y la capa de controles metida en mpv con `overlay-add` (lo que sería la fase 2 si el
  diseño de dos ventanas no vale). Enlaza la libmpv del sistema y usa JDK 25 en escritorio.
- [Manual de mpv](https://mpv.io/manual/stable/): `--wid` (X11, win32 y Android; Wayland no), `--gpu-context` (lista
  en orden) y `--stop-screensaver`.
- [Paquete `mpv` de Arch](https://archlinux.org/packages/extra/x86_64/mpv/): 0.42, da `libmpv.so=2`.

## Bitácora

- **2026-12-16** · Plan hecho desde macOS revisando el código, el manual de mpv y el puente de Linux de NuvioDesktop.
  Aún no se ha probado nada en Linux. Siguiente: la fase 0.
