package app.balootv.escritorio.ui.componentes

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.balootv.cerebro.catalogo.Catalogo
import app.balootv.cerebro.catalogo.LogosPlataforma
import app.balootv.cerebro.catalogo.TipoFila
import app.balootv.escritorio.modelo.InsigniaPlataforma
import app.balootv.escritorio.modelo.Tarjeta
import app.balootv.escritorio.ui.tema.Colores
import app.balootv.escritorio.ui.tema.Escala
import app.balootv.escritorio.ui.tema.Medidas
import app.balootv.escritorio.ui.tema.estilo
import coil3.compose.AsyncImage
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val RADIO_CARTEL = RoundedCornerShape(8.dp)

/**
 * Un cartel de la tele: al pasar el ratón (o con el foco del teclado) crece un poco, se bordea de blanco y avisa con
 * [onFoco] para que la cabecera enseñe ese título. Sin cartel, el nombre sobre el fondo de la tarjeta.
 */
@Composable
fun Cartel(
    t: Tarjeta,
    onFoco: (Tarjeta) -> Unit,
    onClick: (Tarjeta) -> Unit,
    modifier: Modifier = Modifier,
    ancho: Dp = Medidas.ANCHO_CARTEL,
    conNombre: Boolean = false,
) {
    val i = remember { MutableInteractionSource() }
    val luz = resaltado(i)
    val escala by animateFloatAsState(if (luz) 1.06f else 1f, tween(150))
    val plataforma = insigniaDe(t)
    // La cabecera enseña también el logo, aunque llegue después del cartel.
    if (luz) androidx.compose.runtime.LaunchedEffect(t.id, plataforma) { onFoco(if (plataforma == t.plataforma) t else t.copy(plataforma = plataforma)) }
    Column(modifier.width(ancho), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier.fillMaxWidth().height(ancho * 1.5f)
                .graphicsLayer { scaleX = escala; scaleY = escala }
                .clip(RADIO_CARTEL)
                .background(Colores.TARJETA)
                .border(if (luz) 2.dp else 0.dp, if (luz) Color.White else Color.Transparent, RADIO_CARTEL)
                .pulsable(i) { onClick(t) },
        ) {
            if (t.cartel != null) {
                AsyncImage(t.cartel, contentDescription = t.nombre, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(t.nombre, Modifier.align(Alignment.BottomStart).padding(10.dp), style = estilo(Escala.PIE_1, FontWeight.Bold), maxLines = 4)
            }
            plataforma?.let { LogoPlataforma(it, Modifier.align(Alignment.TopStart).padding(6.dp).size(20.dp)) }
        }
        if (conNombre) {
            Text(t.nombre, style = estilo(Escala.PIE_1, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            t.detalle?.let { Text(it, style = estilo(Escala.PIE_2), color = Colores.TEXTO_3, maxLines = 1) }
        }
    }
}

/** Los logos de los carteles de todo el programa (los pone [app.balootv.escritorio.ui.Programa]). */
val LocalLogos = androidx.compose.runtime.staticCompositionLocalOf<LogosPlataforma?> { null }

/**
 * El logo de un cartel, con el criterio de [app.balootv.cerebro.catalogo.CriterioLogo] en todas las pantallas: el de
 * la tarjeta si ya lo trae (el filtro del catálogo) o, si no, el que diga TMDB del título, sin frenar el cartel (el logo
 * aparece cuando llega). Sin id de TMDB, sin logo.
 */
@Composable
fun insigniaDe(t: Tarjeta): InsigniaPlataforma? {
    val logos = LocalLogos.current
    val id = t.tmdbId
    if (t.plataforma != null || id == null || logos == null) return t.plataforma
    val tipo = if (t.serie) TipoFila.SERIE else TipoFila.PELICULA
    val p by androidx.compose.runtime.produceState(logos.sabida(tipo, id), tipo, id) { value = logos.de(tipo, id) }
    return p?.let { InsigniaPlataforma(it.nombre, "${Catalogo.IMAGENES}/w92${it.logo}") }
}

@Composable
fun LogoPlataforma(p: InsigniaPlataforma, modifier: Modifier = Modifier) {
    AsyncImage(p.logo, contentDescription = p.nombre, contentScale = ContentScale.Crop, modifier = modifier.clip(RoundedCornerShape(5.dp)))
}

/**
 * Una fila de la tele: su título y los carteles en fila. Con el ratón encima salen flechas a los lados para pasar de
 * página (la rueda mueve la pantalla hacia abajo; con Mayúsculas, la fila). [alFinal]: se acerca el final (cargar más).
 */
@Composable
fun FilaCarteles(
    titulo: String,
    tarjetas: List<Tarjeta>,
    onFoco: (Tarjeta) -> Unit,
    onClick: (Tarjeta) -> Unit,
    modifier: Modifier = Modifier,
    alFinal: (() -> Unit)? = null,
) {
    val primero = remember { FocusRequester() }
    var primeroConFoco by remember { mutableStateOf(false) }
    FilaDesplazable(titulo, modifier, alFinal = alFinal, cuantos = tarjetas.size, primero = primero, enPrimero = { primeroConFoco }) { relleno, estado ->
        LazyRow(state = estado, contentPadding = relleno, horizontalArrangement = Arrangement.spacedBy(Medidas.HUECO_CARTELES)) {
            itemsIndexed(tarjetas, key = { _, it -> "${it.serie}:${it.id}" }) { i, t ->
                Cartel(
                    t, onFoco, onClick,
                    if (i == 0) Modifier.focusRequester(primero).onFocusChanged { primeroConFoco = it.hasFocus } else Modifier,
                )
            }
        }
    }
}

/**
 * El armazón de una fila que se desplaza a los lados: título, flechas al pasar el ratón, arrastre con el ratón
 * ([arrastrable]) y aviso del final (llegue como llegue la fila hasta él).
 */
@Composable
fun FilaDesplazable(
    titulo: String?,
    modifier: Modifier = Modifier,
    alFinal: (() -> Unit)? = null,
    cuantos: Int,
    /** El primer elemento y si tiene el foco: con los dos, Esc dentro de la fila vuelve a él ([FilaConFoco]). */
    primero: FocusRequester? = null,
    enPrimero: () -> Boolean = { true },
    contenido: @Composable (PaddingValues, androidx.compose.foundation.lazy.LazyListState) -> Unit,
) {
    val estado = rememberLazyListState()
    val densidad = androidx.compose.ui.platform.LocalDensity.current.density
    val ambito = rememberCoroutineScope()
    val encimaI = remember { MutableInteractionSource() }
    val encima by encimaI.collectIsHoveredAsState()
    if (alFinal != null) {
        val ultimo = estado.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (cuantos > 0 && ultimo >= cuantos - 6) androidx.compose.runtime.LaunchedEffect(cuantos) { alFinal() }
    }
    val alPrincipio: () -> Boolean = remember(primero) {
        {
            if (primero == null || enPrimero()) false
            else {
                ambito.launch {
                    estado.scrollToItem(0)
                    withFrameNanos { }
                    runCatching { primero.requestFocus() }
                }
                true
            }
        }
    }
    // Una fila que se va (otra pantalla) no puede quedarse con Esc.
    androidx.compose.runtime.DisposableEffect(alPrincipio) {
        onDispose { if (FilaConFoco.alPrincipio === alPrincipio) FilaConFoco.alPrincipio = null }
    }
    val conFoco = if (primero == null) Modifier else Modifier.onFocusChanged { f ->
        if (f.hasFocus) FilaConFoco.alPrincipio = alPrincipio
        else if (FilaConFoco.alPrincipio === alPrincipio) FilaConFoco.alPrincipio = null
    }
    Column(modifier.fillMaxWidth().hoverable(encimaI).then(conFoco)) {
        titulo?.let {
            Text(it, Modifier.padding(start = Medidas.MARGEN, bottom = 4.dp), style = estilo(Escala.TITULAR, FontWeight.Bold))
        }
        BoxWithConstraints(Modifier.fillMaxWidth().arrastrable(estado)) {
            val paso = (maxWidth - Medidas.MARGEN * 2).value * 0.85f
            contenido(PaddingValues(horizontal = Medidas.MARGEN, vertical = 10.dp), estado)
            if (encima && estado.canScrollBackward) {
                Flecha(Modifier.align(Alignment.CenterStart), izquierda = true) { ambito.launch { estado.animateScrollBy(-paso * densidad, tween(350)) } }
            }
            if (encima && estado.canScrollForward) {
                Flecha(Modifier.align(Alignment.CenterEnd), izquierda = false) { ambito.launch { estado.animateScrollBy(paso * densidad, tween(350)) } }
            }
        }
    }
}

/** Lo que hay que mover el ratón con el botón pulsado para que sea un arrastre y no un clic. */
private val UMBRAL_ARRASTRE = 8.dp

/**
 * La fila se arrastra con el botón izquierdo del ratón y sigue un poco al soltar; un arrastre no abre el cartel
 * ([Arrastre]). Se mira antes que los carteles (pase `Initial`): el arrastre se queda con el movimiento y con la suelta,
 * y el clic del cartel no llega a saltar. Con lo demás (teclado, rueda, flechas) no tiene que ver.
 */
@Composable
private fun Modifier.arrastrable(estado: androidx.compose.foundation.lazy.LazyListState): Modifier {
    val inercia = androidx.compose.foundation.gestures.ScrollableDefaults.flingBehavior()
    val ambito = rememberCoroutineScope()
    val umbral = with(androidx.compose.ui.platform.LocalDensity.current) { UMBRAL_ARRASTRE.toPx() }
    return pointerInput(estado, inercia, umbral) {
        var siguiendo: Job? = null
        awaitEachGesture {
            val abajo = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (abajo.type != PointerType.Mouse || !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
            // Pulsar para la fila si aún iba sola.
            siguiendo?.cancel()
            val arrastre = Arrastre(umbral)
            val velocidad = VelocityTracker().apply { addPosition(abajo.uptimeMillis, abajo.position) }
            while (true) {
                val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == abajo.id } ?: break
                if (!c.pressed) {
                    if (!arrastre.esClic) c.consume()
                    break
                }
                velocidad.addPosition(c.uptimeMillis, c.position)
                val desplazar = arrastre.mover(c.position.x - c.previousPosition.x)
                if (!arrastre.esClic) {
                    if (desplazar != 0f) estado.dispatchRawDelta(-desplazar)
                    c.consume()
                }
            }
            if (!arrastre.esClic) {
                val v = velocidad.calculateVelocity().x
                siguiendo = ambito.launch { estado.scroll { with(inercia) { performFling(-v) } } }
            }
        }
    }
}

/**
 * Esc dentro de una fila de carteles: si el foco no está en el primero, vuelve a él (como Atrás en la tele); si ya
 * está, Esc hace lo de siempre. La raíz del programa ([app.balootv.escritorio.ui.Programa]) lo pregunta antes de volver atrás.
 */
object FilaConFoco {
    var alPrincipio: (() -> Boolean)? = null
}

@Composable
private fun Flecha(modifier: Modifier, izquierda: Boolean, onClick: () -> Unit) {
    val fondo = Brush.horizontalGradient(
        if (izquierda) listOf(Colores.ESCENA.copy(alpha = 0.85f), Color.Transparent) else listOf(Color.Transparent, Colores.ESCENA.copy(alpha = 0.85f)),
    )
    Box(modifier.width(Medidas.MARGEN).fillMaxHeight().background(fondo), contentAlignment = Alignment.Center) {
        BotonIcono("chevron_right", onClick, Modifier.rotate(if (izquierda) 180f else 0f), tamano = 40.dp, descripcion = if (izquierda) "Anterior" else "Siguiente")
    }
}

/**
 * La cabecera del título señalado, como la de la tele: logo de la plataforma, nombre grande, nota de IMDb y año, y la
 * sinopsis en dos líneas. Alto fijo, para que las filas no bailen al cambiar de título.
 */
@Composable
fun CabeceraEnfocada(t: Tarjeta?, nota: Float?, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(Medidas.ALTO_CABECERA).padding(start = Medidas.MARGEN, end = Medidas.MARGEN, bottom = 16.dp)) {
        Crossfade(t, animationSpec = tween(220)) { actual ->
            if (actual == null) return@Crossfade
            BoxWithConstraints(Modifier.fillMaxSize()) {
                Column(Modifier.width(maxWidth * 0.55f).align(Alignment.BottomStart), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    actual.plataforma?.let { LogoPlataforma(it, Modifier.size(26.dp)) }
                    Text(actual.nombre, style = estilo(Escala.TITULO_2, FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(Modifier.height(22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (nota != null && t?.id == actual.id) NotaImdb(nota)
                        actual.detalle?.let { Text(it, style = estilo(Escala.PIE_1, FontWeight.SemiBold), color = Colores.TEXTO_2) }
                    }
                    actual.sinopsis?.let {
                        Text(it, style = estilo(Escala.CUERPO), color = Colores.TEXTO_2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** La etiqueta amarilla de IMDb con la nota («IMDb 8,1»), la de la tele. */
@Composable
fun NotaImdb(nota: Float) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("IMDb", Modifier.background(Colores.NOTA, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
            style = estilo(Escala.PIE_2, FontWeight.ExtraBold), color = Color.Black)
        Text("%.1f".format(java.util.Locale.forLanguageTag("es-ES"), nota), style = estilo(Escala.PIE_1, FontWeight.Bold))
    }
}

/**
 * El fondo de la escena: la imagen del título señalado arriba a la derecha, fundida a la escena por la izquierda y por
 * abajo (el velo de la tele), cambiando con un fundido.
 */
@Composable
fun FondoEscena(url: String?, modifier: Modifier = Modifier, alto: Dp = Medidas.ALTO_FONDO) {
    Box(modifier.fillMaxWidth().height(alto)) {
        Crossfade(url, animationSpec = tween(400)) { u ->
            if (u != null) {
                Box(Modifier.fillMaxSize()) {
                    AsyncImage(u, contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopEnd,
                        modifier = Modifier.fillMaxHeight().fillMaxWidth(0.78f).align(Alignment.TopEnd))
                }
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Colores.ESCENA, 0.22f to Colores.ESCENA, 0.4f to Colores.ESCENA.copy(alpha = 0.85f), 0.64f to Colores.ESCENA.copy(alpha = 0.35f), 1f to Color.Transparent)))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Colores.ESCENA)))
    }
}

/** Un mensaje en el sitio de lo que no ha llegado: título, explicación y, si se puede, «Volver a intentarlo». */
@Composable
fun Aviso(titulo: String, texto: String?, modifier: Modifier = Modifier, icono: String = "cloud_off", onReintentar: (() -> Unit)? = null) {
    Column(modifier.padding(start = Medidas.MARGEN, top = 40.dp, end = Medidas.MARGEN), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Icono(icono, 30.dp, Colores.TEXTO_2)
        Text(titulo, style = estilo(Escala.TITULO_3, FontWeight.Bold))
        texto?.let { Text(it, style = estilo(Escala.CUERPO), color = Colores.TEXTO_2) }
        onReintentar?.let { BotonCristal("Volver a intentarlo", it, Modifier.padding(top = 6.dp), icono = "refresh", principal = true) }
    }
}

/** Unos carteles grises mientras llega la fila (sin girar nada: la tele tampoco). */
@Composable
fun FilaCargando(titulo: String?) {
    Column(Modifier.fillMaxWidth()) {
        titulo?.let { Text(it, Modifier.padding(start = Medidas.MARGEN, bottom = 4.dp), style = estilo(Escala.TITULAR, FontWeight.Bold), color = Colores.TEXTO_3) }
        Row(Modifier.padding(horizontal = Medidas.MARGEN, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(Medidas.HUECO_CARTELES)) {
            repeat(8) { Box(Modifier.width(Medidas.ANCHO_CARTEL).height(Medidas.ANCHO_CARTEL * 1.5f).background(Colores.TARJETA, RADIO_CARTEL)) }
        }
    }
}

/** Una barra de progreso fina (Seguir viendo). */
@Composable
fun Progreso(fraccion: Float, modifier: Modifier = Modifier) {
    Box(modifier.height(3.dp).background(Color.White.copy(alpha = 0.3f), CircleShape)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraccion.coerceIn(0f, 1f)).background(Color.White, CircleShape))
    }
}
