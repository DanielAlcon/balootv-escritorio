# Diseño de BalooTV para ordenador (Windows y macOS)

La interfaz de escritorio se parece a la **tele**, no al móvil: estilo Apple TV, escena oscura con la imagen del título y
un velo, pestañas de cristal arriba, filas de carteles. Cambia lo que cambia el aparato: se mira a medio metro, no a tres,
y se maneja con ratón y teclado. macOS 14 (Sonoma) o posterior está probado en Intel; Apple Silicon aún no está verificado.

## Lo que se adopta de la tele

- **Escena**: fondo `Colores.ESCENA` (#0E0E10), la imagen del título arriba a la derecha (78 % del ancho) fundida a la
  escena por la izquierda y por abajo (`FondoEscena`). Cambia con un fundido de 400 ms.
- **Cabecera del título señalado** (`CabeceraEnfocada`): logo de plataforma, nombre grande, nota de IMDb amarilla
  (de Cinemeta, nunca la de TMDB), año y dos líneas de sinopsis. Alto fijo: las filas no bailan.
- **Pestañas**: píldora de cristal centrada arriba (Inicio, Películas, Series, Anime, Mi lista; Buscar y Ajustes como
  iconos). La abierta en cristal claro; la señalada, blanca con texto negro.
- **Letra**: Inter e Inter Display con el espaciado de tvOS (`Tema.kt`, `estilo()`); escala propia más pequeña que la
  de la tele (título 40, titular 18, cuerpo 14).
- **Iconos**: Material Symbols Rounded, del tamaño del texto que acompañan. Sin emojis.
- **Un solo modo**: oscuro.

## Lo que cambia en el ordenador

- **El ratón hace de foco**: pasar por encima de un cartel lo crece un 6 %, lo bordea de blanco y cambia la cabecera
  y el fondo a ese título (la nota llega 250 ms después, para no pedirla de cada cartel al cruzar una fila). El foco
  del teclado (Tab, flechas) se ve igual. Intro pulsa; Esc cierra el panel abierto o vuelve atrás.
- **Filas con flechas**: con el ratón encima de una fila salen flechas a los lados que la pasan de página
  (`FilaDesplazable`); la rueda mueve la pantalla.
- **Cristal de verdad no hace falta**: los paneles son colores translúcidos (`Colores.CRISTAL`, `CRISTAL_OPACO`) con un
  borde fino (`Modifier.cristal`). Sin blur: no aporta a medio metro y cuesta.
- **Medidas** (`Medidas`): margen lateral 48, cartel 132 de ancho (2:3), tarjeta ancha 248 (16:9), cabecera 210.
- **Escala** (`Escalado.kt`): las medidas de arriba están pensadas para una ventana de **1440 × 820 dp**. La interfaz
  entera (y los controles del reproductor) crece con la ventana cambiando la densidad en la raíz: factor =
  min(ancho/1440, alto/820), entre 0,8 y 2,2 (maximizada en 1080p ≈ 1,23; en 1440p ≈ 1,67).
- **Ventana**: se abre maximizada la primera vez y recuerda cómo la dejó el usuario (`ventana` en `ajustes.json`; si
  no cabe en ninguna pantalla conectada o es menor de 960 × 600, maximizada). La barra nativa es oscura: en Windows se
  configura con DWM; en macOS, con la apariencia de AWT. La ventana del vídeo conserva los controles Compose encima.
  **Pantalla completa**: en Windows, F11 o el botón; en macOS, F en el reproductor y ⌃⌘F en la ventana principal
  (F11 pertenece al sistema). Esc también la quita. Si el programa está en pantalla completa, el vídeo también.

## Pantallas

- **Inicio**: cabecera, Seguir viendo (tarjetas anchas con barra de progreso o, si es el siguiente episodio, su icono)
  y las filas de ideas del día, de **20 títulos** cada una (`FilasInicio.POR_FILA`, solo en el escritorio). Al abrir,
  la cabecera enseña el primer título.
- **Películas, Series, Anime**: cabecera y filas de `discover`; cada fila carga más al acercarse al final. En
  Películas y Series, chips «Todas · Netflix · Prime Video…» para ver solo una plataforma. En una fila de carteles,
  Esc vuelve al primer cartel de la fila; si ya está en el primero, vuelve atrás.
- **Mi lista**: rejilla de carteles con nombre y año.
- **Buscar**: campo de cristal con el cursor puesto; una fila de películas y otra de series.
- **Ficha**: a la medida de la ventana (el fondo ocupa su alto y la cabecera baja hasta ~52 % para no dejar media
  pantalla vacía). Logo (o nombre) sobre la imagen, nota y datos, sinopsis, Reproducir / Seguir (con lo que queda o el
  episodio que toca), Cambiar fuente (panel lateral de cristal), Mi lista; en series, temporadas en píldoras y
  episodios en tarjetas anchas con su imagen, ✓ si está visto y barra si está a medias; después la saga y «Más como
  esta».
- **Ajustes**: dos paneles, con la lista a la izquierda (icono, nombre y una línea de resumen) y la sección a la
  derecha. Secciones, en este orden: Cuenta (Trakt o SIMKL, una a la vez; Desvincular pide una segunda pulsación),
  Servicios (una fila por servicio con su puesto y estado; las acciones, cambiar la clave, Subir y Bajar con texto y
  quitar en dos pulsaciones, se despliegan en la propia fila), Fuentes, Catálogo y Acerca de. No tiene Descargas ni
  Apariencia. Catálogo oculta las películas sin estreno digital y deja elegir los géneros de Películas y de Series,
  siempre a la vista. Acerca de lleva la versión, la actualización, «Ver el código», «Repetir los primeros pasos» y «Créditos y
  licencias» (con las mismas frases que el móvil). La clave nunca se enseña; las direcciones de las fuentes, solo al
  pedir cambiarlas.
- **Bienvenida**: tarjeta de cristal centrada con los tres pasos del móvil (TorBox, fuentes, Trakt opcional).

## Estados

Cada pantalla tiene cargando (carteles grises, sin girar nada), vacío con explicación, error con la causa en llano y
«Volver a intentarlo», y sin Trakt (todo funciona con lo guardado en el ordenador).

## Lo que no hacemos

Modo claro, blur, menús largos, textos en mayúsculas, listas de enlaces a la vista, direcciones de fuentes en
pantalla salvo al editarlas.
