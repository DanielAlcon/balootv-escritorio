package app.balootv.escritorio.reproductor

import app.balootv.cerebro.reproduccion.EleccionPistas
import app.balootv.cerebro.reproduccion.EtiquetaPista
import app.balootv.cerebro.reproduccion.OpcionesSubtitulos
import app.balootv.cerebro.reproduccion.Pista
import app.balootv.cerebro.reproduccion.SubtituloExterno
import app.balootv.cerebro.reproduccion.Subtitulos
import app.balootv.cerebro.reproduccion.SubtitulosCastellano

/** Una opción del panel «Audio y subtítulos». [id] es el de mpv; null en «Sin subtítulos». */
data class Opcion(val id: Int?, val texto: String, val elegida: Boolean)

/** Lo que se pone al empezar: el id de mpv del audio y de los subtítulos (null: sin subtítulos). */
data class Puesta(val audio: Int?, val subtitulos: Int?, val externo: Boolean = false)

/**
 * Las reglas del `:cerebro` (castellano primero) sobre las pistas que cuenta mpv: pasar sus pistas a [Pista], elegir
 * lo que suena al empezar y escribir las opciones del panel. Sin mpv ni ventanas: se prueba en JVM.
 */
object PistasMpv {
    /** El título con el que se añaden los subtítulos de OpenSubtitles: así se reconocen luego en la lista de mpv. */
    const val TITULO_EXTERNO = "Castellano (OpenSubtitles)"

    fun pista(p: PistaMpv): Pista = Pista(
        grupo = if (p.tipo == "audio") 0 else 1,
        indice = p.id,
        idioma = p.idioma,
        nombre = p.titulo,
        codec = p.codec,
        canales = p.canales,
        forzada = p.forzada,
        porDefecto = p.porDefecto,
    )

    private fun audios(pistas: List<PistaMpv>) = pistas.filter { it.tipo == "audio" }
    private fun internos(pistas: List<PistaMpv>) = pistas.filter { it.tipo == "sub" && !esExterno(it) }
    private fun esExterno(p: PistaMpv) = p.externa && p.titulo == TITULO_EXTERNO

    /** El de OpenSubtitles ya añadido a mpv, si está. */
    fun externo(pistas: List<PistaMpv>): PistaMpv? = pistas.firstOrNull { it.tipo == "sub" && esExterno(it) }

    fun opciones(pistas: List<PistaMpv>, externos: List<SubtituloExterno>): OpcionesSubtitulos =
        SubtitulosCastellano.opciones(internos(pistas).map(::pista), externos)

    /**
     * Qué poner al empezar: audio en castellano (aunque mpv lo marque «und», lo dice el nombre o el [textoFuente]); con
     * él, forzados; sin él, subtítulos completos en castellano (los del vídeo y, si no, los de OpenSubtitles).
     */
    fun alEmpezar(pistas: List<PistaMpv>, textoFuente: String?, externos: List<SubtituloExterno>, anime: Boolean = false): Puesta {
        val inicial = EleccionPistas.alEmpezar(audios(pistas).map(::pista), textoFuente, anime)
        val audio = inicial.pista
        val opciones = opciones(pistas, externos)
        return when (EleccionPistas.subtitulos(inicial.castellano, opciones)) {
            Subtitulos.NINGUNO -> Puesta(audio?.indice, null)
            Subtitulos.FORZADOS -> Puesta(audio?.indice, opciones.forzados?.indice)
            Subtitulos.CASTELLANO_INTERNO -> Puesta(audio?.indice, opciones.completoInterno?.indice)
            Subtitulos.CASTELLANO_EXTERNO -> Puesta(audio?.indice, externo(pistas)?.id, externo = true)
        }
    }

    /** [anime]: con una sola pista sin idioma, es el japonés de la fuente (no «Pista 1»). */
    fun opcionesAudio(pistas: List<PistaMpv>, textoFuente: String?, anime: Boolean = false): List<Opcion> {
        val japones = anime && audios(pistas).size == 1
        return audios(pistas).map { Opcion(it.id, EtiquetaPista.audio(pista(it), textoFuente, japones), it.elegida) }
    }

    /** «Sin subtítulos», forzados, castellano (y las otras pistas en castellano), y el de OpenSubtitles si está. */
    fun opcionesSubtitulos(pistas: List<PistaMpv>, externos: List<SubtituloExterno>): List<Opcion> {
        val o = opciones(pistas, externos)
        val elegida = pistas.firstOrNull { it.tipo == "sub" && it.elegida }?.id
        val ext = externo(pistas)
        return buildList {
            add(Opcion(null, "Sin subtítulos", elegida == null))
            o.forzados?.let { add(Opcion(it.indice, "Forzados en castellano", elegida == it.indice)) }
            o.completoInterno?.let { add(Opcion(it.indice, "Castellano", elegida == it.indice)) }
            o.otrosInternos.forEachIndexed { n, it -> add(Opcion(it.indice, "Castellano (pista ${n + 2})", elegida == it.indice)) }
            ext?.let { add(Opcion(it.id, TITULO_EXTERNO, elegida == it.id)) }
        }
    }

    /** «Castellano AC-3» del audio que suena, para la línea de la fuente. */
    fun audioQueSuena(pistas: List<PistaMpv>, textoFuente: String?, anime: Boolean = false): String? =
        audios(pistas).firstOrNull { it.elegida }?.let { EtiquetaPista.corta(pista(it), textoFuente, anime && audios(pistas).size == 1) }
}
