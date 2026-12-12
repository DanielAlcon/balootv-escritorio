# Arquitectura del programa de Windows

`:escritorio` es Compose Desktop sobre JDK 21, paquete `app.balootv.escritorio`. Usa `:cerebro` (Kotlin/JVM puro, el motor
que comparte con la app del móvil) **sin cambios**. Sin inyección de dependencias: se montan a mano en `Aplicacion.kt`.

Paquetes:

- `datos/`: dónde guarda y cómo. `FicheroJson` (escritura por fichero temporal), `AlmacenCifrado` con DPAPI de Windows
  (`Cifrador`: solo este usuario de este PC puede descifrar), `Carpetas`, `Ajustes`, `Puntos` (por dónde ibas).
- `reproductor/`: mpv (`libmpv-2.dll`) cargado con JNA (`Mpv`, `MotorMpv`), el vídeo en su ventana (`VentanaVideo`) y los
  controles de Compose encima (`PantallaReproductor`), pistas (`PistasMpv`) y `SeguimientoLocal`.
- `inicio/`: portado de la tele. Inicio (`FilasInicio`, `RepositorioInicio`), Seguir viendo, Mi lista y el historial
  local. Las filas de Películas, Series y Anime (`Catalogo`, `ConfigCatalogo`, `OpcionesAvanzadas`) viven desde la
  1.0.6 en `:cerebro` (`catalogo/`), compartidas con el móvil. `OpcionesAvanzadas` son las opciones de Catálogo en
  Ajustes, siempre a la vista (ya no hay interruptor de modo avanzado); quien lo tenía apagado vuelve a lo de siempre
  una sola vez con `Ajustes.sinModoAvanzado`, al leer `ajustes.json`. Los resúmenes de la lista de Ajustes salen de
  `cerebro/.../ajustes/ResumenAjustes.kt` (`SeccionAjustes`, `ResumenAjustes`) y los créditos de `CreditosBalooTV`.
- `trakt/`: cliente, vinculación por código, repositorio y `SeguimientoTrakt` (avisos al ver).
- `episodios/`: Cinemeta, la numeración de las fuentes. `tmdb/`: notas y datos para el motor de fuentes.
- `ficha/`: película y serie (Reproducir, Cambiar fuente, Mi lista, episodios, saga y Más como esta).
- `actualizador/`: mira `releases/latest` de `balootvapp/balootv-escritorio` y baja `BalooTV-escritorio.msi`.
- `ui/`: barra de pestañas, pantallas, bienvenida, Ajustes, tema y componentes. Modelo de UI propio: `modelo/Tarjeta`.

Dónde guarda: `%APPDATA%\BalooTV` el programa instalado y `%APPDATA%\BalooTV-dev` el de desarrollo (nunca se mezclan).
Ficheros: `puntos.json` (por dónde vas), `vistos.json` (historial local), `mi-lista.json` (Mi lista y cambios sin subir),
`inicio.json` (el Inicio de hoy), `trakt-pendientes.json` (vistos sin subir a Trakt), `ajustes.json`, y los secretos
(servicio y su clave, fuentes, sesión de Trakt) cifrados, uno por fichero `.dat`.

El `.msi` lo hace jpackage a través del plugin de Compose (`packageMsi`); la versión sale de `versionEscritorio` en
`escritorio/build.gradle.kts`.
