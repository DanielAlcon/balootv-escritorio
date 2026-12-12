package app.balootv.escritorio.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import app.balootv.cerebro.catalogo.Portada
import app.balootv.escritorio.actualizador.Actualizacion
import app.balootv.escritorio.actualizador.lineaDeNotas
import app.balootv.escritorio.ui.ajustes.Bienvenida
import app.balootv.escritorio.ui.ajustes.PantallaAjustes
import app.balootv.escritorio.ui.componentes.BotonCristal
import app.balootv.escritorio.ui.componentes.Icono
import app.balootv.escritorio.ui.tema.Escala
import app.balootv.escritorio.ui.tema.cristal
import app.balootv.escritorio.ui.tema.estilo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import app.balootv.escritorio.ui.componentes.FilaConFoco
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.balootv.escritorio.ui.tema.Colores

/**
 * El programa entero: la pantalla de arriba de la pila. Esc vuelve atrás; las flechas mueven el foco como el mando de
 * la tele (las que no se queda antes un campo de texto).
 */
@Composable
fun Programa(e: Estados) {
    val nav = e.navegacion
    val foco = LocalFocusManager.current
    val barra: @Composable () -> Unit = { BarraPestanas(nav.pila.first(), nav::ir) }
    val guardados by e.app.ajustes.valor.collectAsState()
    LaunchedEffect(Unit) { e.ajustes.buscarActualizacion(alAbrir = true) }
    if (!guardados.bienvenidaHecha) {
        Bienvenida(e.ajustes) { nav.ir(Destino.EnPestana(Pestana.INICIO)); e.inicio.refrescar() }
        return
    }
    Box(
        Modifier.fillMaxSize().background(Colores.ESCENA)
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) {
                    FilaConFoco.alPrincipio?.invoke() == true || nav.atras()
                } else false
            }
            .onKeyEvent {
                if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
                val dir = when (it.key) {
                    Key.DirectionLeft -> FocusDirection.Left
                    Key.DirectionRight -> FocusDirection.Right
                    Key.DirectionUp -> FocusDirection.Up
                    Key.DirectionDown -> FocusDirection.Down
                    else -> return@onKeyEvent false
                }
                foco.moveFocus(dir)
            },
    ) {
        Crossfade(nav.actual, animationSpec = tween(180)) { d ->
            androidx.compose.runtime.CompositionLocalProvider(app.balootv.escritorio.ui.componentes.LocalLogos provides e.app.logos) {
            when (d) {
                is Destino.EnPestana -> when (d.pestana) {
                    Pestana.INICIO -> PantallaInicio(e.inicio, barra, nav::ir) { s -> nav.ir(fichaDe(s)) }
                    Pestana.PELICULAS -> PantallaPortada(e.portadas.getValue(Portada.PELICULAS), barra, nav::ir)
                    Pestana.SERIES -> PantallaPortada(e.portadas.getValue(Portada.SERIES), barra, nav::ir)
                    Pestana.ANIME -> PantallaPortada(e.portadas.getValue(Portada.ANIME), barra, nav::ir)
                    Pestana.MI_LISTA -> PantallaMiLista(e.miLista, barra, nav::ir)
                }
                Destino.Buscar -> PantallaBuscar(e.buscar, barra, nav::ir)
                Destino.Ajustes -> PantallaAjustes(e.ajustes, barra)
                is Destino.Ficha -> app.balootv.escritorio.ui.ficha.PantallaFicha(e, d)
            }
            }
        }
        e.ajustes.aviso?.let { a -> AvisoActualizacion(a, { e.ajustes.instalar(a); e.ajustes.elegirSeccion(app.balootv.cerebro.ajustes.SeccionAjustes.ACERCA_DE); nav.ir(Destino.Ajustes) }, e.ajustes::aplazar, Modifier.align(Alignment.BottomCenter)) }
    }
}

/** Seguir viendo abre la ficha y reproduce en seguida lo que estaba a medias (al cerrar el vídeo, se queda en la ficha). */
private fun fichaDe(s: TarjetaSeguir) = Destino.Ficha(
    app.balootv.escritorio.modelo.Tarjeta(s.en.id, s.en.serie, s.en.nombre, cartel = s.cartel, fondo = s.fondo, detalle = s.en.detalle, imdb = s.en.imdb),
    episodio = s.en.temporada?.let { t -> s.en.episodio?.let { app.balootv.escritorio.inicio.EpisodioFicha(t, it) } },
    reproducir = true,
)

/** El aviso de versión nueva al abrir: «Actualizar» o «Más tarde» (tres días para esa versión). */
@Composable
private fun AvisoActualizacion(a: Actualizacion, onActualizar: () -> Unit, onMasTarde: () -> Unit, modifier: Modifier) {
    Row(
        modifier.padding(bottom = 28.dp).widthIn(max = 720.dp).cristal(RoundedCornerShape(20.dp), Colores.CRISTAL_OPACO)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icono("sync", 22.dp)
        Column(Modifier.weight(1f, fill = false)) {
            Text("BalooTV ${a.version} está lista", style = estilo(Escala.CUERPO, FontWeight.Bold))
            lineaDeNotas(a.notas)?.let { Text(it, style = estilo(Escala.PIE_1), color = Colores.TEXTO_2, maxLines = 2) }
        }
        BotonCristal("Más tarde", onMasTarde)
        BotonCristal("Actualizar", onActualizar, principal = true)
    }
}

/** La ventana del programa, para que el reproductor se abra encima con su tamaño. */
val LocalVentana = androidx.compose.runtime.staticCompositionLocalOf<java.awt.Window?> { null }
