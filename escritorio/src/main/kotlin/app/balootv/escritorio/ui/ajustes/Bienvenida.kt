package app.balootv.escritorio.ui.ajustes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.balootv.escritorio.ui.componentes.BotonCristal
import app.balootv.escritorio.ui.tema.Colores
import app.balootv.escritorio.ui.tema.Escala
import app.balootv.escritorio.ui.tema.cristal
import app.balootv.escritorio.ui.tema.estilo

/** Los pasos de la bienvenida, los del móvil: lo que hace falta para reproducir y, al final, Trakt o SIMKL (opcional). */
enum class PasoBienvenida(val titulo: String, val texto: String) {
    SERVICIO(
        "Tu servicio",
        "BalooTV no trae contenido: reproduce lo que tú conectas. Elige tu servicio y pega su clave.",
    ),
    FUENTES(
        "Tus fuentes",
        "Pega aquí las direcciones de tus fuentes, una por línea.",
    ),
    TRAKT(
        "Trakt o SIMKL, si quieres",
        "Con una cuenta de Trakt o de SIMKL, BalooTV sabe qué estás viendo y por dónde vas y guarda Mi lista. Las dos son gratis; se usa una a la vez y puedes vincularla más tarde en Ajustes.",
    ),
}

/** El primer arranque: tres pasos en una tarjeta de cristal sobre la escena. Se puede saltar; vuelve desde Ajustes. */
@Composable
fun Bienvenida(e: EstadoAjustes, onTerminar: () -> Unit) {
    var paso by remember { mutableStateOf(PasoBienvenida.SERVICIO) }
    LaunchedEffect(Unit) { e.comprobarClave() }
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Colores.TARJETA, Colores.ESCENA))),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.padding(32.dp).widthIn(max = 640.dp).fillMaxWidth()
                .cristal(RoundedCornerShape(28.dp), Colores.CRISTAL_OPACO).verticalScroll(rememberScrollState()).padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Te damos la bienvenida a BalooTV", style = estilo(Escala.PIE_1, FontWeight.SemiBold), color = Colores.TEXTO_3)
            Text("Paso ${paso.ordinal + 1} de ${PasoBienvenida.entries.size}", style = estilo(Escala.PIE_2, FontWeight.SemiBold), color = Colores.TEXTO_3)
            Text(paso.titulo, style = estilo(Escala.TITULO_2, FontWeight.Bold))
            Text(paso.texto, style = estilo(Escala.CUERPO), color = Colores.TEXTO_2)
            Spacer(Modifier.padding(2.dp))
            when (paso) {
                PasoBienvenida.SERVICIO -> SeccionServicio(e)
                PasoBienvenida.FUENTES -> SeccionFuentes(e)
                PasoBienvenida.TRAKT -> {
                    Text("Trakt", style = estilo(Escala.TITULAR, FontWeight.Bold))
                    SeccionTrakt(e)
                    Text("SIMKL", Modifier.padding(top = 10.dp), style = estilo(Escala.TITULAR, FontWeight.Bold))
                    SeccionSimkl(e)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (paso.ordinal > 0) BotonCristal("Atrás", { paso = PasoBienvenida.entries[paso.ordinal - 1] }, icono = "arrow_back")
                Spacer(Modifier.weight(1f))
                if (paso != PasoBienvenida.TRAKT) BotonCristal("Saltar", { e.terminarBienvenida(); onTerminar() })
                val ultimo = paso == PasoBienvenida.entries.last()
                BotonCristal(if (ultimo) "Empezar" else "Siguiente", siguiente@{
                    // Mientras se comprueba una clave, «Siguiente» espera: al acabar, avanza solo si vale.
                    if (e.comprobando) return@siguiente
                    val pasar = { if (ultimo) { e.terminarBienvenida(); onTerminar() } else PasoBienvenida.entries.getOrNull(paso.ordinal + 1)?.let { paso = it } }
                    if (paso == PasoBienvenida.SERVICIO && e.claveEscritaVale) {
                        // Lo escrito sin guardar se guarda, como en el móvil; todos menos TorBox se comprueban
                        // antes: solo se pasa si la clave vale.
                        e.guardarClaveEscrita { if (it) pasar() }
                    } else pasar()
                }, principal = true, icono = if (ultimo) "check" else "chevron_right")
            }
        }
    }
}
