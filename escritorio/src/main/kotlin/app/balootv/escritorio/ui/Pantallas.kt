package app.balootv.escritorio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.balootv.cerebro.catalogo.Portada
import androidx.compose.foundation.lazy.LazyRow
import app.balootv.escritorio.ui.componentes.Pildora
import app.balootv.cerebro.catalogo.Plataforma
import app.balootv.escritorio.ui.componentes.Aviso
import app.balootv.escritorio.ui.componentes.CabeceraEnfocada
import app.balootv.escritorio.ui.componentes.Cartel
import app.balootv.escritorio.ui.componentes.FilaCargando
import app.balootv.escritorio.ui.componentes.FilaCarteles
import app.balootv.escritorio.ui.componentes.FondoEscena
import app.balootv.escritorio.ui.componentes.Icono
import app.balootv.escritorio.ui.tema.Colores
import app.balootv.escritorio.ui.tema.Escala
import app.balootv.escritorio.ui.tema.Medidas
import app.balootv.escritorio.ui.tema.cristal
import app.balootv.escritorio.ui.tema.estilo

/** Películas, Series o Anime: la cabecera del título señalado y las filas de la portada, que cargan más al final. */
@Composable
fun PantallaPortada(e: EstadoPortada, barra: @Composable () -> Unit, onAbrir: (Destino.Ficha) -> Unit) {
    LaunchedEffect(e.portada) { e.cargar() }
    Box(Modifier.fillMaxSize()) {
        FondoEscena(e.enfoque.tarjeta?.fondo)
        Column(Modifier.fillMaxSize()) {
            barra()
            if (e.ofreceFiltro) ChipsPlataforma(e.plataformas, e.plataforma, e::elegirPlataforma)
            CabeceraEnfocada(e.enfoque.tarjeta, e.enfoque.nota)
            if (e.fallo) {
                Aviso(
                    "No se ha podido cargar ${nombre(e.portada)}",
                    "TMDB no contesta. Mira la conexión y vuelve a intentarlo.",
                    onReintentar = { e.cargar(forzar = true) },
                )
                return@Column
            }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 8.dp, bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                items(e.filas.filter { it.cargando || it.tarjetas.isNotEmpty() }, key = { it.id }) { f ->
                    if (f.tarjetas.isEmpty()) FilaCargando(f.titulo)
                    else FilaCarteles(f.titulo, f.tarjetas, e.enfoque::enfocar, { onAbrir(Destino.Ficha(it)) }, alFinal = { e.mas(f.id) })
                }
            }
        }
    }
}

/** «Todas» y una píldora por plataforma, como en la tele: la elegida filtra todas las filas de la portada. */
@Composable
private fun ChipsPlataforma(plataformas: List<Plataforma>, elegida: Plataforma?, onElegir: (Plataforma?) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = Medidas.MARGEN, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "todas") { Pildora("Todas", elegida == null) { onElegir(null) } }
        items(plataformas, key = { it.id }) { p -> Pildora(p.nombre, p == elegida) { onElegir(p) } }
    }
}

private fun nombre(p: Portada) = when (p) {
    Portada.PELICULAS -> "Películas"
    Portada.SERIES -> "Series"
    Portada.ANIME -> "Anime"
}

/** Mi lista: los carteles en rejilla, con su nombre debajo, y debajo una fila por cada lista propia de Trakt o SIMKL. */
@Composable
fun PantallaMiLista(e: EstadoMiLista, barra: @Composable () -> Unit, onAbrir: (Destino.Ficha) -> Unit) {
    LaunchedEffect(Unit) { e.refrescar() }
    Box(Modifier.fillMaxSize()) {
        FondoEscena(e.enfoque.tarjeta?.fondo)
        Column(Modifier.fillMaxSize()) {
            barra()
            Text("Mi lista", Modifier.padding(start = Medidas.MARGEN, top = 28.dp, bottom = 8.dp), style = estilo(Escala.TITULO_2, FontWeight.Bold))
            when {
                e.tarjetas.isEmpty() && e.listas.isEmpty() && e.cargando -> FilaCargando(null)
                e.tarjetas.isEmpty() && e.listas.isEmpty() -> Aviso(
                    "Mi lista está vacía",
                    "Lo que guardes desde la ficha de una película o una serie aparece aquí. Con Trakt o SIMKL vinculado, es la misma lista que en la tele y el móvil.",
                    icono = "bookmark_add",
                )
                else -> LazyVerticalGrid(
                    GridCells.Adaptive(Medidas.ANCHO_CARTEL + Medidas.HUECO_CARTELES),
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(start = Medidas.MARGEN, end = Medidas.MARGEN, top = 10.dp, bottom = 48.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    items(e.tarjetas, key = { "${it.serie}:${it.id}" }) { t ->
                        Box(contentAlignment = Alignment.TopCenter) { Cartel(t, e.enfoque::enfocar, { onAbrir(Destino.Ficha(it)) }, conNombre = true) }
                    }
                    // Las listas propias de la cuenta, a todo lo ancho: la fila llega a los bordes como en Inicio.
                    items(e.listas, key = { "lista:${it.id}" }, span = { GridItemSpan(maxLineSpan) }) { l ->
                        BoxWithConstraints {
                            FilaCarteles(
                                l.nombre, l.tarjetas, e.enfoque::enfocar, { onAbrir(Destino.Ficha(it)) },
                                Modifier.requiredWidth(maxWidth + Medidas.MARGEN * 2),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Buscar: el campo arriba (con el cursor puesto al abrir) y debajo una fila de películas y otra de series. */
@Composable
fun PantallaBuscar(e: EstadoBuscar, barra: @Composable () -> Unit, onAbrir: (Destino.Ficha) -> Unit) {
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { foco.requestFocus() } }
    Box(Modifier.fillMaxSize()) {
        FondoEscena(e.enfoque.tarjeta?.fondo)
        Column(Modifier.fillMaxSize()) {
            barra()
            Row(
                Modifier.padding(start = Medidas.MARGEN, top = 28.dp, end = Medidas.MARGEN, bottom = 18.dp).widthIn(max = 640.dp).fillMaxWidth()
                    .cristal(RoundedCornerShape(50)).padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icono("search", 22.dp, Colores.TEXTO_2)
                Box(Modifier.weight(1f)) {
                    if (e.texto.isEmpty()) Text("Películas y series", style = estilo(Escala.TITULAR), color = Colores.TEXTO_3)
                    BasicTextField(
                        e.texto, e::escribir, Modifier.fillMaxWidth().focusRequester(foco),
                        textStyle = estilo(Escala.TITULAR), singleLine = true, cursorBrush = SolidColor(Colores.TEXTO),
                    )
                }
            }
            when {
                e.texto.isBlank() -> Aviso("Busca por título", "Escribe el nombre de una película o de una serie, en castellano o en su idioma.", icono = "search")
                e.fallo -> Aviso("No se ha podido buscar", "TMDB no contesta. Mira la conexión y vuelve a intentarlo.", onReintentar = { e.escribir(e.texto) })
                e.buscando && e.peliculas.isEmpty() && e.series.isEmpty() -> FilaCargando(null)
                e.peliculas.isEmpty() && e.series.isEmpty() -> Aviso("Nada con «${e.texto.trim()}»", "Prueba con otro nombre o con el título original.", icono = "search")
                else -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                    if (e.peliculas.isNotEmpty()) item(key = "p") { FilaCarteles("Películas", e.peliculas, e.enfoque::enfocar, { onAbrir(Destino.Ficha(it)) }) }
                    if (e.series.isNotEmpty()) item(key = "s") { FilaCarteles("Series", e.series, e.enfoque::enfocar, { onAbrir(Destino.Ficha(it)) }) }
                }
            }
        }
    }
}
