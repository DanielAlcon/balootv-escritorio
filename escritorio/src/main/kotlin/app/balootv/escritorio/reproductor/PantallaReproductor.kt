package app.balootv.escritorio.reproductor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.balootv.escritorio.ui.componentes.BotonCristal
import app.balootv.escritorio.ui.componentes.BotonIcono
import app.balootv.escritorio.ui.componentes.FilaPanel
import app.balootv.escritorio.ui.tema.Colores
import app.balootv.escritorio.ui.tema.Escala
import app.balootv.escritorio.ui.tema.TemaBalooTV
import app.balootv.escritorio.ui.tema.cristal
import app.balootv.escritorio.ui.tema.estilo
import coil3.compose.AsyncImage
import app.balootv.cerebro.fuentes.EtiquetaFuente
import app.balootv.cerebro.reproduccion.AjusteImagen
import app.balootv.cerebro.reproduccion.DesfaseSubtitulos
import app.balootv.cerebro.servicio.siglas
import app.balootv.cerebro.fuentes.LineasFuente
import app.balootv.cerebro.reproduccion.Oferta
import kotlinx.coroutines.delay
import java.awt.Cursor
import java.awt.Point
import java.awt.Toolkit
import java.awt.image.BufferedImage

private enum class Panel { NINGUNO, PISTAS, FUENTES }

/**
 * Teclas de mentira para las capturas de las pruebas (`desarrollo`): pasan por el mismo sitio que las de verdad, sin
 * mandar pulsaciones al sistema (que irían a la ventana que tenga el foco, que puede ser otra).
 */
object TeclasDemo {
    val teclas = kotlinx.coroutines.flow.MutableSharedFlow<Key>(extraBufferCapacity = 8)
}

/** Para que la capa transparente reciba el ratón en toda la ventana (un píxel del todo transparente no lo recibe). */
private val CASI_TRANSPARENTE = Color.Black.copy(alpha = 0.004f)

private val TECLAS_SIN_PANEL = setOf(Key.Spacebar, Key.DirectionRight, Key.DirectionLeft, Key.DirectionUp, Key.DirectionDown)
private val TECLAS = TECLAS_SIN_PANEL + setOf(Key.F, Key.F11, Key.A, Key.C, Key.I, Key.N, Key.Escape)

/** Cuánto siguen a la vista los controles tras mover el ratón. */
private const val CONTROLES_MS = 3_000L

/**
 * Los controles de BalooTV sobre el vídeo de mpv (van en la capa transparente de [VentanaVideo]): título y fuente
 * arriba; barra de tiempo y botones abajo, sobre un velo; panel «Audio y subtítulos» y «Cambiar fuente» a la derecha.
 * Se esconden solos (y el puntero con ellos) mientras se ve. Teclado: espacio pausa, flechas ±10 s, arriba y abajo el
 * volumen, F o doble clic pantalla completa, A el panel de audio y subtítulos (con la imagen), C el de fuentes, I el
 * modo de imagen (Ajustar, Rellenar, Estirar), N el siguiente episodio, Esc cierra el panel, sale de pantalla completa o sale.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun PantallaReproductor(
    c: Controlador,
    ventana: VentanaVideo,
    onSalir: () -> Unit,
) {
    val e by c.estado.collectAsState()
    var panel by remember { mutableStateOf(Panel.NINGUNO) }
    var ultimoMovimiento by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var visibles by remember { mutableStateOf(true) }
    val foco = remember { FocusRequester() }
    // El modo de imagen recién cambiado con la tecla, a la vista un momento; [cambiosImagen] reinicia la espera.
    var avisoImagen by remember { mutableStateOf<AjusteImagen?>(null) }
    var cambiosImagen by remember { mutableLongStateOf(0L) }
    LaunchedEffect(avisoImagen, cambiosImagen) { if (avisoImagen != null) { delay(2_000); avisoImagen = null } }
    val viendo = e.fase is Fase.Reproduciendo && !e.pausa && panel == Panel.NINGUNO

    LaunchedEffect(ultimoMovimiento, viendo) {
        visibles = true
        if (viendo) {
            delay(CONTROLES_MS)
            visibles = false
        }
    }
    LaunchedEffect(visibles) {
        ventana.capa.cursor = if (visibles) Cursor.getDefaultCursor() else cursorInvisible
    }
    // La ventana de los controles puede activarse después de pedir el foco (Windows la activa al abrir el vídeo):
    // sin volver a pedirlo, Esc y el espacio no llegan hasta que se pulsa dentro.
    val ventanaActiva = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(ventanaActiva) { if (ventanaActiva && panel == Panel.NINGUNO) foco.requestFocus() }
    fun moverRaton() {
        ultimoMovimiento = System.currentTimeMillis()
    }
    val tecla: (Key) -> Boolean = { k ->
        moverRaton()
        when (k) {
            Key.Spacebar -> if (panel == Panel.NINGUNO) c.alternarPausa()
            Key.DirectionRight -> if (panel == Panel.NINGUNO) c.saltar(10.0)
            Key.DirectionLeft -> if (panel == Panel.NINGUNO) c.saltar(-10.0)
            Key.DirectionUp -> if (panel == Panel.NINGUNO) c.volumen(e.volumen + 5)
            Key.DirectionDown -> if (panel == Panel.NINGUNO) c.volumen(e.volumen - 5)
            Key.F, Key.F11 -> ventana.alternarPantallaCompleta()
            Key.A -> panel = if (panel == Panel.PISTAS) Panel.NINGUNO else Panel.PISTAS
            Key.C -> panel = if (panel == Panel.FUENTES) Panel.NINGUNO else Panel.FUENTES
            Key.I -> if (e.fase is Fase.Reproduciendo) {
                c.siguienteImagen()
                avisoImagen = c.estado.value.ajusteImagen
                cambiosImagen++
            }
            Key.N -> if (e.haySiguiente) c.siguiente()
            Key.Escape -> when {
                panel != Panel.NINGUNO -> panel = Panel.NINGUNO
                ventana.pantallaCompleta -> ventana.ponerPantallaCompleta(false)
                else -> onSalir()
            }
            else -> Unit
        }
        k in TECLAS && (panel == Panel.NINGUNO || k !in TECLAS_SIN_PANEL)
    }
    val teclaActual by rememberUpdatedState(tecla)
    LaunchedEffect(Unit) { TeclasDemo.teclas.collect { teclaActual(it) } }
    LaunchedEffect(e.terminado) { if (e.terminado) onSalir() }

    TemaBalooTV { app.balootv.escritorio.ui.tema.Escalado {
        Box(
            Modifier.fillMaxSize().background(CASI_TRANSPARENTE)
                .focusRequester(foco).focusable()
                .onPreviewKeyEvent { k ->
                    if (k.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    // Con un panel abierto, espacio y flechas son para moverse por él.
                    if (panel != Panel.NINGUNO && k.key in TECLAS_SIN_PANEL) return@onPreviewKeyEvent false
                    tecla(k.key)
                }
                .onPointerEvent(PointerEventType.Move) { moverRaton() }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = { ventana.alternarPantallaCompleta() },
                        onTap = {
                            moverRaton()
                            if (panel != Panel.NINGUNO) panel = Panel.NINGUNO else c.alternarPausa()
                        },
                    )
                },
        ) {
            when (val f = e.fase) {
                Fase.Buscando, Fase.Preparando -> Espera(e, if (f == Fase.Buscando) "Buscando la mejor fuente…" else "Preparando el vídeo…")
                is Fase.Fallo -> Espera(e, null) {
                    Text(f.causa, style = estilo(Escala.TITULAR, FontWeight.SemiBold), textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 620.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 22.dp)) {
                        if (f.cambiar) BotonCristal("Cambiar fuente", { panel = Panel.FUENTES }, icono = "swap_horiz", principal = true)
                        BotonCristal("Reintentar", c::reintentar, icono = "refresh")
                        BotonCristal("Salir", onSalir, icono = "arrow_back")
                    }
                }
                Fase.Reproduciendo -> Unit
            }

            AnimatedVisibility(visibles && e.fase is Fase.Reproduciendo, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
                Controles(e, c, ventana, onSalir, abrirPanel = { panel = it })
            }

            if (e.cargando && e.fase is Fase.Reproduciendo) {
                CircularProgressIndicator(Modifier.align(Alignment.Center).size(46.dp), color = Color.White, strokeWidth = 3.dp)
            }

            avisoImagen?.let { a ->
                Row(
                    Modifier.align(Alignment.TopCenter).padding(top = 96.dp)
                        .cristal(CircleShape, Colores.CRISTAL_OPACO).padding(horizontal = 22.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${AjusteImagen.TITULO}: ${a.nombre}", style = estilo(Escala.CUERPO, FontWeight.SemiBold))
                }
            }

            Oferta(e.oferta, c, Modifier.align(Alignment.BottomEnd).padding(end = 36.dp, bottom = if (visibles) 150.dp else 48.dp))

            AnimatedVisibility(
                panel != Panel.NINGUNO, modifier = Modifier.align(Alignment.CenterEnd),
                enter = slideInHorizontally { it / 3 } + fadeIn(), exit = slideOutHorizontally { it / 3 } + fadeOut(),
            ) {
                when (panel) {
                    Panel.PISTAS -> PanelPistas(e, c)
                    Panel.FUENTES -> PanelFuentes(e) { f -> panel = Panel.NINGUNO; c.cambiarFuente(f) }
                    Panel.NINGUNO -> Unit
                }
            }
        }
    } }
}

private val cursorInvisible: Cursor by lazy {
    Toolkit.getDefaultToolkit().createCustomCursor(BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), Point(0, 0), "nada")
}

/** Mientras se busca o se prepara: la imagen del título velada, el título y qué pasa (o el fallo y sus botones). */
@Composable
private fun Espera(e: EstadoReproductor, texto: String?, abajo: @Composable () -> Unit = {}) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        e.fondo?.let {
            AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)))
        }
        Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(e.titulo, style = estilo(Escala.TITULO_2, FontWeight.Bold), textAlign = TextAlign.Center)
            e.subtitulo?.let { Text(it, style = estilo(Escala.LLAMADA), color = Colores.TEXTO_2, modifier = Modifier.padding(top = 6.dp)) }
            Spacer(Modifier.height(28.dp))
            if (texto != null) {
                CircularProgressIndicator(Modifier.size(34.dp), color = Color.White, strokeWidth = 3.dp)
                Text(texto, style = estilo(Escala.CUERPO), color = Colores.TEXTO_2, modifier = Modifier.padding(top = 14.dp))
                e.fuente?.let { Text(it, style = estilo(Escala.PIE_1), color = Colores.TEXTO_3, modifier = Modifier.padding(top = 6.dp)) }
            }
            abajo()
        }
    }
}

@Composable
private fun Controles(e: EstadoReproductor, c: Controlador, ventana: VentanaVideo, onSalir: () -> Unit, abrirPanel: (Panel) -> Unit) {
    Box(Modifier.fillMaxSize()) {
        // Velo arriba y abajo: los textos se leen sobre una imagen clara.
        Box(Modifier.fillMaxWidth().height(150.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent))))
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(230.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp), verticalAlignment = Alignment.Top) {
            BotonIcono("arrow_back", onSalir, descripcion = "Volver")
            Column(Modifier.weight(1f).padding(start = 14.dp, top = 2.dp)) {
                Text(e.titulo, style = estilo(Escala.TITULO_3, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                val linea = listOfNotNull(e.subtitulo, e.fuente).joinToString(" · ")
                if (linea.isNotEmpty()) Text(linea, style = estilo(Escala.PIE_1), color = Colores.TEXTO_2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp)) {
            BarraTiempo(e, c)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                BotonIcono("replay_10", { c.saltar(-10.0) }, descripcion = "Atrás 10 segundos")
                BotonIcono(if (e.pausa) "play_arrow" else "pause", c::alternarPausa, tamano = 54.dp, descripcion = if (e.pausa) "Reproducir" else "Pausa")
                BotonIcono("forward_10", { c.saltar(10.0) }, descripcion = "Adelante 10 segundos")
                if (e.haySiguiente) BotonIcono("skip_next", c::siguiente, descripcion = "Siguiente episodio")
                Text(
                    "${tiempo(e.posicionS)} / ${tiempo(e.duracionS)}", style = estilo(Escala.PIE_1, FontWeight.SemiBold), color = Colores.TEXTO_2,
                    modifier = Modifier.padding(start = 14.dp),
                )
                Spacer(Modifier.weight(1f))
                BotonCristal("Audio y subtítulos", { abrirPanel(Panel.PISTAS) }, icono = "subtitles")
                Spacer(Modifier.width(10.dp))
                BotonCristal("Cambiar fuente", { abrirPanel(Panel.FUENTES) }, icono = "swap_horiz")
                Spacer(Modifier.width(10.dp))
                BotonIcono("fit_screen", ventana::alternarPantallaCompleta, descripcion = "Pantalla completa")
            }
        }
    }
}

@Composable
private fun BarraTiempo(e: EstadoReproductor, c: Controlador) {
    val dur = e.duracionS.coerceAtLeast(0.001)
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(22.dp).pointerHoverIcon(PointerIcon.Hand)
            .pointerInput(dur) { detectTapGestures { p -> c.irA(p.x / size.width * dur) } },
        contentAlignment = Alignment.CenterStart,
    ) {
        val ancho = maxWidth
        Box(Modifier.fillMaxWidth().height(5.dp).background(Color.White.copy(alpha = 0.22f), CircleShape))
        val bufer = ((e.posicionS + e.buferS) / dur).toFloat().coerceIn(0f, 1f)
        Box(Modifier.width(ancho * bufer).height(5.dp).background(Color.White.copy(alpha = 0.35f), CircleShape))
        val hecho = (e.posicionS / dur).toFloat().coerceIn(0f, 1f)
        Box(Modifier.width(ancho * hecho).height(5.dp).background(Color.White, CircleShape))
        Box(Modifier.padding(start = (ancho * hecho - 7.dp).coerceAtLeast(0.dp)).size(14.dp).background(Color.White, CircleShape))
    }
}

@Composable
private fun Oferta(o: Oferta, c: Controlador, modifier: Modifier) {
    when (o) {
        is Oferta.Saltar -> BotonCristal(o.texto, c::ofertaPulsada, modifier, icono = "skip_next", principal = true)
        is Oferta.Siguiente -> Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BotonCristal("Siguiente episodio", c::ofertaPulsada, icono = "skip_next", principal = true, detalle = "En ${o.segundos} s")
            BotonCristal(null, c::descartarSiguiente, icono = "close", relleno = androidx.compose.foundation.layout.PaddingValues(12.dp))
        }
        Oferta.Ninguna -> Unit
    }
}

@Composable
private fun PanelLateral(titulo: String, contenido: @Composable () -> Unit) {
    Column(
        // Deja ver la barra de abajo y el título: el panel no tapa los controles.
        Modifier.fillMaxHeight().width(400.dp).padding(start = 18.dp, end = 18.dp, top = 86.dp, bottom = 120.dp)
            .cristal(RoundedCornerShape(24.dp), Colores.CRISTAL_OPACO)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(18.dp),
    ) {
        Text(titulo, style = estilo(Escala.TITULAR, FontWeight.Bold), modifier = Modifier.padding(start = 6.dp, bottom = 12.dp))
        contenido()
    }
}

@Composable
private fun PanelPistas(e: EstadoReproductor, c: Controlador) {
    PanelLateral("Audio, subtítulos e imagen") {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item { Seccion("Audio") }
            if (e.audios.isEmpty()) item { Text("El vídeo no trae pistas de audio.", style = estilo(Escala.PIE_1), color = Colores.TEXTO_3) }
            items(e.audios) { o -> FilaPanel(o.texto, o.elegida, { o.id?.let(c::elegirAudio) }, lineas = 2) }
            item { Seccion("Subtítulos", Modifier.padding(top = 14.dp)) }
            items(e.subtitulos) { o -> FilaPanel(o.texto, o.elegida, { c.elegirSubtitulos(o.id) }) }
            if (e.subtitulos.size > 1) item { Sincronizar(e.desfaseSubtitulosMs, c) }
            item { Seccion(AjusteImagen.TITULO, Modifier.padding(top = 14.dp)) }
            items(AjusteImagen.entries) { a -> FilaPanel(a.nombre, a == e.ajusteImagen, { c.imagen(a) }, secundario = a.explicacion) }
            item { Text("Tecla I para cambiarla sin abrir el panel.", style = estilo(Escala.PIE_1), color = Colores.TEXTO_3, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) }
        }
    }
}

@Composable
private fun PanelFuentes(e: EstadoReproductor, elegir: (app.balootv.cerebro.fuentes.Puntuado) -> Unit) {
    PanelLateral("Cambiar fuente") {
        if (e.fuentes.isEmpty()) {
            Text("No hay otras fuentes para este título.", style = estilo(Escala.CUERPO), color = Colores.TEXTO_2)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(e.fuentes) { f ->
                val actual = f.candidato.enlace?.url == e.urlFuente
                val l = LineasFuente.de(f, actual)
                val estado = when (l.etiqueta) {
                    EtiquetaFuente.REPRODUCIENDO -> "Suena ahora"
                    EtiquetaFuente.DUDOSA -> "Idioma dudoso"
                    EtiquetaFuente.PREPARAR -> "${f.candidato.servicio?.nombre ?: e.servicio} tiene que prepararla"
                    EtiquetaFuente.LISTA -> null
                }
                FilaPanel(l.principal, actual, { elegir(f) }, secundario = listOfNotNull(f.candidato.servicio?.siglas, l.tipo, SinDirecciones.limpiar(l.detalle).ifBlank { null }, estado).joinToString(" · "), lineas = 2)
            }
        }
    }
}

/** Los subtítulos a mano: adelantar o retrasar 0,25 s cada vez, con el valor a la vista y «Restablecer». */
@Composable
private fun Sincronizar(desfaseMs: Long, c: Controlador) {
    Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Seccion(DesfaseSubtitulos.TITULO)
        Text(DesfaseSubtitulos.AYUDA, style = estilo(Escala.PIE_1), color = Colores.TEXTO_2, modifier = Modifier.padding(horizontal = 12.dp))
        Text(DesfaseSubtitulos.texto(desfaseMs), style = estilo(Escala.CUERPO, FontWeight.Bold), modifier = Modifier.padding(horizontal = 12.dp))
        Row(Modifier.padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BotonCristal(DesfaseSubtitulos.ADELANTAR, c::adelantarSubtitulos, detalle = "0,25 s antes")
            BotonCristal(DesfaseSubtitulos.RETRASAR, c::retrasarSubtitulos, detalle = "0,25 s después")
        }
        if (desfaseMs != 0L) BotonCristal(DesfaseSubtitulos.RESTABLECER, c::restablecerSubtitulos, Modifier.padding(horizontal = 6.dp))
    }
}

@Composable
private fun Seccion(texto: String, modifier: Modifier = Modifier) {
    Text(texto, style = estilo(Escala.PIE_1, FontWeight.Bold), color = Colores.TEXTO_3, modifier = modifier.padding(start = 12.dp, bottom = 4.dp))
}

/** «1:02:05» o «4:07». */
fun tiempo(segundos: Double): String {
    val s = segundos.toLong().coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val r = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, r) else "%d:%02d".format(m, r)
}
