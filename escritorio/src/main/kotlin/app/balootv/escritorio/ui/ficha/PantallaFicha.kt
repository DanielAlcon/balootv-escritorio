package app.balootv.escritorio.ui.ficha

import app.balootv.escritorio.ui.componentes.Pildora
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.balootv.escritorio.ficha.EpisodioVista
import app.balootv.escritorio.ficha.FichaCompleta
import app.balootv.escritorio.ui.Destino
import app.balootv.escritorio.ui.Estados
import app.balootv.escritorio.ui.LocalVentana
import app.balootv.escritorio.ui.componentes.Aviso
import app.balootv.escritorio.ui.componentes.BotonCristal
import app.balootv.escritorio.ui.componentes.FilaCarteles
import app.balootv.escritorio.ui.componentes.FilaDesplazable
import app.balootv.escritorio.ui.componentes.FilaPanel
import app.balootv.escritorio.ui.componentes.FondoEscena
import app.balootv.escritorio.ui.componentes.Icono
import app.balootv.escritorio.ui.componentes.NotaImdb
import app.balootv.escritorio.ui.componentes.Progreso
import app.balootv.escritorio.ui.componentes.pulsable
import app.balootv.escritorio.ui.componentes.resaltado
import app.balootv.escritorio.ui.tema.Colores
import app.balootv.escritorio.ui.tema.Escala
import app.balootv.escritorio.ui.tema.Medidas
import app.balootv.escritorio.ui.tema.cristal
import app.balootv.escritorio.ui.tema.estilo
import coil3.compose.AsyncImage
import app.balootv.cerebro.fuentes.EtiquetaFuente
import app.balootv.cerebro.servicio.siglas
import app.balootv.cerebro.fuentes.LineasFuente

private val RADIO = RoundedCornerShape(8.dp)
private val PILDORA = RoundedCornerShape(50)

/**
 * La ficha de la tele en el PC: la imagen del título de fondo, el logo o el nombre, la nota, la línea de datos, la
 * sinopsis y los botones (Reproducir, Cambiar fuente, Mi lista); en series, las temporadas y sus episodios; después la
 * saga y «Más como esta».
 */
@Composable
fun PantallaFicha(e: Estados, d: Destino.Ficha) {
    val ambito = rememberCoroutineScope()
    val ventana = LocalVentana.current
    val app = e.app
    lateinit var estado: EstadoFicha
    estado = remember(d) {
        EstadoFicha(app, ambito, d, reproducir = { p ->
            runCatching {
                e.reproductor.abrir(p, ventana) { estado.alVolver(); e.inicio.refrescar() }
            }.onFailure { estado.avisar(it.message ?: "No se pudo abrir el reproductor.") }
        })
    }
    LaunchedEffect(d) { estado.cargar() }
    DisposableEffect(estado) {
        val capa = { estado.cerrarFuentes() }
        e.navegacion.capa = capa
        e.fichaAbierta = estado
        onDispose { if (e.navegacion.capa === capa) e.navegacion.capa = null }
    }
    val lista by app.miLista.titulos.collectAsState()
    val enLista = remember(lista, estado.ficha) { estado.enLista() }
    val f = estado.ficha
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // A la medida de la ventana: el fondo ocupa la pantalla entera y la cabecera baja hasta poco más
        // de la mitad, para que con lo de debajo no quede media pantalla vacía.
        val alto = maxHeight
        FondoEscena(f?.tarjeta?.fondo ?: d.tarjeta.fondo, alto = maxOf(Medidas.ALTO_FONDO + 140.dp, alto))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 56.dp), verticalArrangement = Arrangement.spacedBy(26.dp)) {
            item(key = "volver") {
                BotonCristal("Volver", { e.navegacion.atras() }, Modifier.padding(start = Medidas.MARGEN, top = 22.dp), icono = "arrow_back")
            }
            item(key = "cabecera") {
                when {
                    estado.fallo -> Aviso("No se ha podido abrir la ficha", "TMDB no contesta. Mira la conexión y vuelve a intentarlo.", onReintentar = estado::cargar)
                    else -> Cabecera(estado, f, d, enLista, Modifier.heightIn(min = alto * ALTO_CABECERA_FICHA))
                }
            }
            if (f != null && f.serie) item(key = "episodios") { Episodios(estado) }
            estado.saga?.let { s ->
                item(key = "saga") {
                    FilaCarteles(s.nombre, s.partes.map { it.tarjeta }, {}, { e.navegacion.ir(Destino.Ficha(it)) })
                }
            }
            if (f != null && f.parecidas.isNotEmpty()) item(key = "parecidas") {
                FilaCarteles("Más como esta", f.parecidas, {}, { e.navegacion.ir(Destino.Ficha(it)) })
            }
        }
        if (estado.fuentes != EstadoFuentes.Cerrado) PanelFuentes(estado, Modifier.align(Alignment.CenterEnd))
        estado.aviso?.let { texto -> AvisoFlotante(texto, estado::quitarAviso, Modifier.align(Alignment.BottomCenter)) }
    }
}

/** Hasta dónde llega la cabecera de la ficha, en parte del alto de la ventana (sin contar «Volver»). */
private const val ALTO_CABECERA_FICHA = 0.52f

@Composable
private fun Cabecera(estado: EstadoFicha, f: FichaCompleta?, d: Destino.Ficha, enLista: Boolean, modifier: Modifier = Modifier) {
    val t = f?.tarjeta ?: d.tarjeta
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = Medidas.MARGEN).padding(top = 60.dp)) {
        Column(Modifier.widthIn(max = maxWidth * 0.58f).align(Alignment.BottomStart), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (t.logo != null) {
                AsyncImage(t.logo, contentDescription = t.nombre, contentScale = ContentScale.Fit, alignment = Alignment.BottomStart,
                    modifier = Modifier.heightIn(max = 120.dp).widthIn(max = 420.dp))
            } else {
                Text(t.nombre, style = estilo(Escala.TITULO_1, FontWeight.Bold), maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.height(24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                estado.nota?.let { NotaImdb(it) }
                Text(f?.linea(estado.temporadas.size.takeIf { it > 0 }) ?: t.detalle.orEmpty(), style = estilo(Escala.PIE_1, FontWeight.SemiBold), color = Colores.TEXTO_2, maxLines = 1)
            }
            f?.tituloOriginal?.let { Text("Título original: $it", style = estilo(Escala.PIE_1), color = Colores.TEXTO_3, maxLines = 1) }
            f?.poscreditos?.let { Etiqueta(it, "sports_score") }
            (f?.tarjeta?.sinopsis ?: t.sinopsis)?.let {
                Text(it, style = estilo(Escala.CUERPO), color = Colores.TEXTO_2, maxLines = 5, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                val (texto, detalle) = textoReproducir(estado, f)
                BotonCristal(texto, { estado.reproducir() }, icono = "play_arrow", principal = true, detalle = detalle)
                BotonCristal("Cambiar fuente", estado::abrirFuentes, icono = "swap_horiz")
                BotonCristal(if (enLista) "En Mi lista" else "Mi lista", estado::alternarLista, icono = if (enLista) "bookmark_added" else "bookmark_add")
            }
            if (f == null && !estado.fallo) Text("Cargando la ficha…", style = estilo(Escala.PIE_1), color = Colores.TEXTO_3)
        }
    }
}

/** «Reproducir» / «Seguir» con lo que queda, o en series el episodio que toca. */
private fun textoReproducir(estado: EstadoFicha, f: FichaCompleta?): Pair<String, String?> {
    if (f == null) return "Reproducir" to null
    if (f.serie) {
        val t = estado.toca ?: return "Reproducir" to null
        val medias = estado.aMedias[t.temporada to t.numero]?.takeIf { it in 1.0..95.0 }
        return (if (medias != null) "Seguir" else "Reproducir") to listOfNotNull(t.etiqueta, t.nombre).joinToString(" · ")
    }
    val p = estado.progreso?.takeIf { it in 1.0..95.0 } ?: return "Reproducir" to null
    val quedan = f.duracionMin?.let { ((100 - p) / 100 * it).toInt().coerceAtLeast(1) }
    return "Seguir" to (quedan?.let { "Quedan ${FichaCompleta.duracion(it)}" } ?: "Donde lo dejaste")
}

@Composable
private fun Etiqueta(texto: String, icono: String) {
    Row(
        Modifier.cristal(PILDORA).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icono(icono, 16.dp, Colores.TEXTO_2)
        Text(texto, style = estilo(Escala.PIE_1, FontWeight.SemiBold), color = Colores.TEXTO_2)
    }
}

@Composable
private fun Episodios(e: EstadoFicha) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            e.cargandoEpisodios && e.episodios.isEmpty() ->
                Text("Cargando los episodios…", Modifier.padding(start = Medidas.MARGEN), style = estilo(Escala.PIE_1), color = Colores.TEXTO_3)
            e.falloEpisodios -> Aviso("No se han podido traer los episodios", "Cinemeta no contesta o no conoce esta serie.", onReintentar = e::reintentarEpisodios)
            else -> {
                if (e.temporadas.size > 1) {
                    // Con flechas al pasar el ratón, como las filas: con muchas temporadas (hay series con casi cuarenta) las
                    // últimas quedaban fuera y la rueda del ratón no mueve una fila horizontal.
                    FilaDesplazable(null, cuantos = e.temporadas.size) { relleno, estadoTemporadas ->
                        LaunchedEffect(e.temporadas.size) {
                            val i = e.temporadas.indexOf(e.temporada)
                            if (i > 2) estadoTemporadas.scrollToItem(i - 2)
                        }
                        LazyRow(
                            state = estadoTemporadas,
                            contentPadding = PaddingValues(start = relleno.calculateStartPadding(LayoutDirection.Ltr), end = relleno.calculateEndPadding(LayoutDirection.Ltr)),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(e.temporadas) { t -> Pildora("Temporada $t", t == e.temporada) { e.elegirTemporada(t) } }
                        }
                    }
                } else {
                    Text("Episodios", Modifier.padding(start = Medidas.MARGEN), style = estilo(Escala.TITULAR, FontWeight.Bold))
                }
                val lista = e.deTemporada
                FilaDesplazable(null, cuantos = lista.size) { relleno, estadoLista ->
                    LaunchedEffect(e.temporada, e.toca) {
                        val i = lista.indexOfFirst { it.temporada == e.toca?.temporada && it.numero == e.toca?.numero }
                        if (i > 0) estadoLista.scrollToItem(i)
                    }
                    LazyRow(state = estadoLista, contentPadding = relleno, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        items(lista, key = { "${it.temporada}:${it.numero}" }) { ep ->
                            TarjetaEpisodio(
                                ep, visto = (ep.temporada to ep.numero) in e.vistos, progreso = e.aMedias[ep.temporada to ep.numero],
                                toca = ep == e.toca,
                            ) { e.reproducir(ep) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TarjetaEpisodio(ep: EpisodioVista, visto: Boolean, progreso: Double?, toca: Boolean, onClick: () -> Unit) {
    val i = remember { MutableInteractionSource() }
    val luz = resaltado(i)
    val escala by animateFloatAsState(if (luz) 1.05f else 1f, tween(150))
    Column(Modifier.width(Medidas.ANCHO_SEGUIR), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.fillMaxWidth().height(Medidas.ANCHO_SEGUIR * 9f / 16f)
                .graphicsLayer { scaleX = escala; scaleY = escala }
                .clip(RADIO).background(Colores.TARJETA)
                .border(if (luz || toca) 2.dp else 0.dp, if (luz) Color.White else if (toca) Colores.ELEGIDO else Color.Transparent, RADIO)
                .pulsable(i, onClick),
        ) {
            ep.imagen?.let { AsyncImage(it, contentDescription = ep.nombre, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            if (luz) {
                Box(Modifier.align(Alignment.Center).size(44.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
                    Icono("play_arrow", 26.dp, Color.Black)
                }
            }
            if (visto) {
                Box(Modifier.align(Alignment.TopEnd).padding(8.dp).background(Colores.CRISTAL_OPACO, CircleShape).padding(3.dp)) {
                    Icono("check", 16.dp)
                }
            }
            progreso?.takeIf { it in 1.0..95.0 }?.let {
                Progreso((it / 100).toFloat(), Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(10.dp))
            }
        }
        Text(listOfNotNull("E${ep.numero}", ep.nombre).joinToString(" · "), Modifier.padding(top = 4.dp),
            style = estilo(Escala.PIE_1, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        val linea = listOfNotNull(ep.duracionMin?.let { FichaCompleta.duracion(it) }, ep.sinopsis).joinToString(" · ")
        if (linea.isNotEmpty()) Text(linea, style = estilo(Escala.PIE_2), color = Colores.TEXTO_3, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** «Cambiar fuente» desde la ficha: el mismo panel de cristal que en el reproductor, a la derecha. */
@Composable
private fun PanelFuentes(e: EstadoFicha, modifier: Modifier) {
    Column(
        modifier.fillMaxHeight().width(420.dp).padding(18.dp)
            .cristal(RoundedCornerShape(24.dp), Colores.CRISTAL_OPACO)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Cambiar fuente", Modifier.weight(1f).padding(start = 6.dp), style = estilo(Escala.TITULAR, FontWeight.Bold))
            app.balootv.escritorio.ui.componentes.BotonIcono("close", { e.cerrarFuentes() }, tamano = 36.dp, descripcion = "Cerrar")
        }
        e.toca?.takeIf { e.ficha?.serie == true }?.let {
            Text(listOfNotNull(it.etiqueta, it.nombre).joinToString(" · "), Modifier.padding(start = 6.dp, top = 2.dp, bottom = 10.dp),
                style = estilo(Escala.PIE_1), color = Colores.TEXTO_3, maxLines = 1)
        }
        when (val f = e.fuentes) {
            EstadoFuentes.Buscando -> Text("Preguntando a las fuentes…", Modifier.padding(6.dp), style = estilo(Escala.CUERPO), color = Colores.TEXTO_2)
            is EstadoFuentes.Fallo -> Text(f.texto, Modifier.padding(6.dp), style = estilo(Escala.CUERPO), color = Colores.TEXTO_2)
            is EstadoFuentes.Lista -> androidx.compose.foundation.lazy.LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(f.fuentes) { p ->
                    val l = LineasFuente.de(p, false)
                    val aviso = when (l.etiqueta) {
                        EtiquetaFuente.DUDOSA -> "Idioma dudoso"
                        EtiquetaFuente.PREPARAR -> "${p.candidato.servicio?.nombre ?: e.servicio} tiene que prepararla"
                        else -> null
                    }
                    FilaPanel(l.principal, false, { e.elegirFuente(p) }, secundario = listOfNotNull(p.candidato.servicio?.siglas, l.tipo, app.balootv.escritorio.reproductor.SinDirecciones.limpiar(l.detalle).ifBlank { null }, aviso).joinToString(" · "), lineas = 2)
                }
            }
            EstadoFuentes.Cerrado -> Unit
        }
    }
}

@Composable
private fun AvisoFlotante(texto: String, onCerrar: () -> Unit, modifier: Modifier) {
    LaunchedEffect(texto) { kotlinx.coroutines.delay(6000); onCerrar() }
    Row(
        modifier.padding(bottom = 28.dp).widthIn(max = 640.dp).cristal(RoundedCornerShape(16.dp), Colores.CRISTAL_OPACO).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icono("error", 20.dp, Colores.TEXTO_2)
        Text(texto, Modifier.weight(1f, fill = false), style = estilo(Escala.CUERPO), color = Colores.TEXTO)
        app.balootv.escritorio.ui.componentes.BotonIcono("close", onCerrar, tamano = 32.dp, descripcion = "Cerrar")
    }
}
