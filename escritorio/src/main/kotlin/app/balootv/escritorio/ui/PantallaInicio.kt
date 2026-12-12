package app.balootv.escritorio.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.balootv.escritorio.modelo.Tarjeta
import app.balootv.escritorio.ui.componentes.Aviso
import app.balootv.escritorio.ui.componentes.CabeceraEnfocada
import app.balootv.escritorio.ui.componentes.FilaCargando
import app.balootv.escritorio.ui.componentes.FilaCarteles
import app.balootv.escritorio.ui.componentes.FilaDesplazable
import app.balootv.escritorio.ui.componentes.FondoEscena
import app.balootv.escritorio.ui.componentes.Icono
import app.balootv.escritorio.ui.componentes.Progreso
import app.balootv.escritorio.ui.componentes.pulsable
import app.balootv.escritorio.ui.componentes.resaltado
import app.balootv.escritorio.ui.tema.Colores
import app.balootv.escritorio.ui.tema.Escala
import app.balootv.escritorio.ui.tema.Medidas
import app.balootv.escritorio.ui.tema.estilo
import coil3.compose.AsyncImage

private val RADIO_TARJETA = RoundedCornerShape(8.dp)

/**
 * El Inicio de la tele: barra, cabecera del título señalado (al pasar el ratón por un cartel), Seguir viendo y las filas
 * de ideas del día. Sin nada señalado, la cabecera da paso directamente a las filas.
 */
@Composable
fun PantallaInicio(e: EstadoInicio, barra: @Composable () -> Unit, onAbrir: (Destino.Ficha) -> Unit, onSeguir: (TarjetaSeguir) -> Unit) {
    LaunchedEffect(Unit) { e.refrescar() }
    Box(Modifier.fillMaxSize()) {
        FondoEscena(e.enfoque.tarjeta?.fondo)
        Column(Modifier.fillMaxSize()) {
            barra()
            CabeceraEnfocada(e.enfoque.tarjeta, e.enfoque.nota)
            val lista = rememberLazyListState()
            // Seguir viendo llega después de las filas (se lee del disco y de Trakt): al aparecer encima, la lista se
            // queda en la fila que ya enseñaba y la de Seguir viendo quedaría escondida arriba. Si se estaba al principio,
            // se vuelve a él.
            val haySeguir = e.seguir.isNotEmpty()
            LaunchedEffect(haySeguir) { if (haySeguir && lista.firstVisibleItemIndex <= 1) lista.scrollToItem(0) }
            LazyColumn(Modifier.weight(1f), state = lista, contentPadding = PaddingValues(top = 8.dp, bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                if (e.seguir.isNotEmpty()) item(key = "seguir") {
                    FilaSeguir(e.seguir, onFoco = { t -> e.enfoque.enfocar(t) }, onClick = onSeguir)
                }
                items(e.filas, key = { it.clave }) { fila ->
                    FilaCarteles(fila.titulo, fila.tarjetas, e.enfoque::enfocar, { onAbrir(Destino.Ficha(it, fila.temporadas[it.id])) })
                }
                if (e.cargando && e.filas.isEmpty()) {
                    items(3) { FilaCargando(null) }
                } else if (e.filas.isEmpty() && e.seguir.isEmpty()) item(key = "nada") {
                    Aviso(
                        "No se ha podido preparar el Inicio",
                        "Hace falta conexión para traer las ideas de hoy. Mira la conexión y vuelve a intentarlo.",
                        onReintentar = e::refrescar,
                    )
                }
            }
        }
    }
}

/** Seguir viendo: tarjetas anchas con la imagen del título, su barra de progreso y el episodio. */
@Composable
private fun FilaSeguir(lista: List<TarjetaSeguir>, onFoco: (Tarjeta) -> Unit, onClick: (TarjetaSeguir) -> Unit) {
    FilaDesplazable("Seguir viendo", cuantos = lista.size) { relleno, estado ->
        LazyRow(state = estado, contentPadding = relleno, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            items(lista, key = { it.en.clave + it.en.detalle }) { s -> TarjetaSeguirVista(s, onFoco, onClick) }
        }
    }
}

@Composable
private fun TarjetaSeguirVista(s: TarjetaSeguir, onFoco: (Tarjeta) -> Unit, onClick: (TarjetaSeguir) -> Unit) {
    val i = remember { MutableInteractionSource() }
    val luz = resaltado(i)
    val escala by animateFloatAsState(if (luz) 1.06f else 1f, tween(150))
    if (luz) LaunchedEffect(s.en.clave) {
        onFoco(Tarjeta(s.en.id, s.en.serie, s.en.nombre, fondo = s.fondo, detalle = s.en.detalle, imdb = s.en.imdb,
            sinopsis = s.en.tituloEpisodio))
    }
    Column(Modifier.width(Medidas.ANCHO_SEGUIR), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.fillMaxWidth().height(Medidas.ANCHO_SEGUIR * 9f / 16f)
                .graphicsLayer { scaleX = escala; scaleY = escala }
                .clip(RADIO_TARJETA).background(Colores.TARJETA)
                .border(if (luz) 2.dp else 0.dp, if (luz) Color.White else Color.Transparent, RADIO_TARJETA)
                .pulsable(i) { onClick(s) },
        ) {
            if (s.fondo != null) {
                AsyncImage(s.fondo, contentDescription = s.en.nombre, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(s.en.nombre, Modifier.align(Alignment.Center).padding(12.dp), style = estilo(Escala.CUERPO, FontWeight.Bold), maxLines = 2)
            }
            if (s.en.progreso > 0) {
                Progreso((s.en.progreso / 100).toFloat(), Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(10.dp))
            } else {
                // El siguiente episodio no lleva barra vacía: lo dice su icono.
                Box(Modifier.align(Alignment.BottomStart).padding(8.dp).background(Colores.CRISTAL_OPACO, RoundedCornerShape(50)).padding(4.dp)) {
                    Icono("skip_next", 16.dp)
                }
            }
        }
        Text(s.en.nombre, Modifier.padding(top = 4.dp), style = estilo(Escala.PIE_1, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        val linea = listOfNotNull(s.en.detalle, s.en.tituloEpisodio).joinToString(" · ")
        if (linea.isNotEmpty()) Text(linea, style = estilo(Escala.PIE_2), color = Colores.TEXTO_3, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
