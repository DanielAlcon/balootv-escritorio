package app.balootv.escritorio.trakt

import app.balootv.escritorio.datos.FicheroJson
import app.balootv.escritorio.datos.PuntosLocales
import app.balootv.escritorio.reproductor.PeticionReproduccion
import app.balootv.escritorio.reproductor.Seguimiento
import app.balootv.escritorio.reproductor.SeguimientoLocal
import app.balootv.cerebro.reproduccion.Avance
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Un «visto» que no llegó a Trakt (sin red o con el límite de la cuenta): se sube en la siguiente ocasión. */
@Serializable
data class VistoPendiente(val tmdb: Int, val imdb: String?, val temporada: Int?, val episodio: Int?, val vistoEn: String)

/**
 * El progreso en Trakt y en este PC, como el móvil y la tele: primero se guarda aquí ([SeguimientoLocal]) y al empezar,
 * pausar y parar se apunta en Trakt con `scrobble` (así lo que se ve en el PC sale en Seguir viendo de la tele, y al
 * revés: el punto de retomar se lee también de `sync/playback`, y manda el más reciente). Al parar pasado el 80 %,
 * Trakt lo da por visto; si el «stop» no llega, se apunta en `sync/history` y, si tampoco, queda en `trakt-pendientes.json`.
 * Los episodios van en la numeración de los addons (Cinemeta), que casi siempre es la de Trakt.
 */
class SeguimientoTrakt(
    private val trakt: RepositorioTrakt,
    private val local: SeguimientoLocal,
    private val puntos: PuntosLocales,
    carpeta: File,
    private val ahora: () -> Instant = Instant::now,
) : Seguimiento {
    private val pendientes = FicheroJson(File(carpeta, "trakt-pendientes.json"), ListSerializer(VistoPendiente.serializer())) { emptyList() }

    /** Lo que avisa Ajustes: la última escritura chocó con el límite de la cuenta (420). */
    @Volatile var limite: Boolean = false
        private set

    override suspend fun progresoGuardado(p: PeticionReproduccion): Double? {
        val enPc = puntos.leer(p.clave)?.let { it.progreso to Instant.ofEpochMilli(it.enMs) }
        val enTrakt = if (trakt.conCuenta) deTrakt(p) else null
        return listOfNotNull(enPc, enTrakt).maxByOrNull { it.second }?.first
    }

    private suspend fun deTrakt(p: PeticionReproduccion): Pair<Double, Instant>? {
        val item = trakt.playback().orEmpty().firstOrNull { i ->
            if (!p.serie) i.movie?.ids?.tmdb == p.tmdbId || (i.movie?.ids?.imdb != null && i.movie.ids.imdb == p.imdb)
            else (i.show?.ids?.tmdb == p.tmdbId || (i.show?.ids?.imdb != null && i.show.ids.imdb == p.imdb)) &&
                i.episode?.season == p.episodio?.temporada && i.episode?.number == p.episodio?.episodio
        } ?: return null
        val progreso = item.progress ?: return null
        return progreso to (item.pausedAt?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: Instant.EPOCH)
    }

    override suspend fun empezar(p: PeticionReproduccion, progreso: Double) {
        local.empezar(p, progreso)
        if (trakt.conCuenta) {
            subirPendientes()
            scrobble("start", p, progreso)
        }
    }

    override suspend fun pausar(p: PeticionReproduccion, progreso: Double) {
        local.pausar(p, progreso)
        if (trakt.conCuenta) scrobble("pause", p, progreso)
    }

    override suspend fun parar(p: PeticionReproduccion, progreso: Double) {
        local.parar(p, progreso)
        if (!trakt.conCuenta) return
        val hecho = scrobble("stop", p, progreso)
        if (hecho || progreso < Avance.VISTO * 100) return
        // El «stop» no llegó: que llegue como visto. Si solo se perdió la respuesta, Trakt lo tendrá dos veces en el
        // historial, como el móvil sin red (es lo menos malo: no perder el visto).
        val visto = VistoPendiente(p.tmdbId, p.imdb.takeIf { it.startsWith("tt") }, p.episodio?.temporada, p.episodio?.episodio,
            ahora().truncatedTo(ChronoUnit.SECONDS).toString())
        if (!subir(visto)) pendientes.cambiar { it + visto }
    }

    /** Sube lo que quedó pendiente; se queda lo que vuelva a fallar. */
    suspend fun subirPendientes() {
        // Una subida cada vez: dos reanudaciones seguidas subirían los mismos vistos dos veces.
        if (!SUBIENDO.tryLock()) return
        try {
            val lista = pendientes.leer().takeIf { it.isNotEmpty() } ?: return
            val quedan = lista.filterNot { subir(it) }
            pendientes.cambiar { actuales -> quedan + (actuales - lista.toSet()) }
        } finally {
            SUBIENDO.unlock()
        }
    }

    private suspend fun subir(v: VistoPendiente): Boolean {
        val r = trakt.marcarVisto(TraktIds(tmdb = v.tmdb, imdb = v.imdb), v.temporada, v.episodio, v.vistoEn)
        limite = r == Escritura.LIMITE
        return r == Escritura.HECHA
    }

    private suspend fun scrobble(accion: String, p: PeticionReproduccion, progreso: Double): Boolean {
        val ids = TraktIds(tmdb = p.tmdbId, imdb = p.imdb.takeIf { it.startsWith("tt") })
        val r = trakt.scrobble(accion, ids, p.episodio?.temporada, p.episodio?.episodio, progreso)
        limite = r == Escritura.LIMITE
        return r == Escritura.HECHA
    }

    private companion object {
        val SUBIENDO = kotlinx.coroutines.sync.Mutex()
    }
}
