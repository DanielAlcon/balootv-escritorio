package app.balootv.escritorio.simkl

import app.balootv.cerebro.reproduccion.Avance
import app.balootv.cerebro.simkl.EpisodioSimkl
import app.balootv.cerebro.simkl.MedioSimkl
import app.balootv.cerebro.simkl.Reanudar
import app.balootv.cerebro.simkl.TituloSimkl
import app.balootv.escritorio.datos.FicheroJson
import app.balootv.escritorio.datos.PuntosLocales
import app.balootv.escritorio.reproductor.PeticionReproduccion
import app.balootv.escritorio.reproductor.Seguimiento
import app.balootv.escritorio.reproductor.SeguimientoLocal
import app.balootv.escritorio.trakt.Escritura
import app.balootv.escritorio.trakt.VistoPendiente
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * El progreso en SIMKL y en este PC, como [app.balootv.escritorio.trakt.SeguimientoTrakt]: primero se guarda aquí y al
 * empezar, pausar y parar se apunta en SIMKL con `scrobble` (así lo empezado en la tele o el móvil sale en Seguir
 * viendo, y al revés). El punto de retomar es el más reciente de los dos ([Reanudar.elegir]). Al parar pasado el 80 %,
 * SIMKL lo da por visto; si el «stop» no llega, se apunta en `sync/history` y, si tampoco, queda en
 * `simkl-pendientes.json`.
 */
class SeguimientoSimkl(
    private val simkl: RepositorioSimkl,
    private val local: SeguimientoLocal,
    private val puntos: PuntosLocales,
    carpeta: File,
    private val ahora: () -> Instant = Instant::now,
) : Seguimiento {
    private val pendientes = FicheroJson(File(carpeta, "simkl-pendientes.json"), ListSerializer(VistoPendiente.serializer())) { emptyList() }

    /** La última escritura chocó con el límite diario de SIMKL. */
    @Volatile var limite: Boolean = false
        private set

    override suspend fun progresoGuardado(p: PeticionReproduccion): Double? {
        val enPc = puntos.leer(p.clave)?.let { Reanudar.Punto(it.progreso, Instant.ofEpochMilli(it.enMs)) }
        val enSimkl = if (simkl.conCuenta) deSimkl(p) else null
        return Reanudar.elegir(enPc, enSimkl)?.progreso
    }

    private suspend fun deSimkl(p: PeticionReproduccion): Reanudar.Punto? {
        val medio = if (p.serie) MedioSimkl.SERIE else MedioSimkl.PELICULA
        val pausado = simkl.pausados().orEmpty().firstOrNull { it.corresponde(medio, p.tmdbId, imdb(p), episodio(p)) } ?: return null
        return Reanudar.Punto(pausado.progreso, pausado.pausadoEn ?: Instant.EPOCH)
    }

    override suspend fun empezar(p: PeticionReproduccion, progreso: Double) {
        local.empezar(p, progreso)
        if (simkl.conCuenta) {
            subirPendientes()
            scrobble("start", p, progreso)
        }
    }

    override suspend fun pausar(p: PeticionReproduccion, progreso: Double) {
        local.pausar(p, progreso)
        if (simkl.conCuenta) scrobble("pause", p, progreso)
    }

    override suspend fun parar(p: PeticionReproduccion, progreso: Double) {
        local.parar(p, progreso)
        if (!simkl.conCuenta) return
        val hecho = scrobble("stop", p, progreso)
        if (hecho || progreso < Avance.VISTO * 100) return
        val visto = VistoPendiente(p.tmdbId, imdb(p), p.episodio?.temporada, p.episodio?.episodio, ahora().truncatedTo(ChronoUnit.SECONDS).toString())
        if (!subir(visto, p.serie)) pendientes.cambiar { it + visto }
    }

    /** Sube lo que quedó pendiente; se queda lo que vuelva a fallar por red o por el límite. */
    suspend fun subirPendientes() {
        if (!SUBIENDO.tryLock()) return
        try {
            val lista = pendientes.leer().takeIf { it.isNotEmpty() } ?: return
            val quedan = lista.filterNot { subir(it, it.temporada != null) }
            pendientes.cambiar { actuales -> quedan + (actuales - lista.toSet()) }
        } finally {
            SUBIENDO.unlock()
        }
    }

    /** true si ya no hay que reintentarlo (subido, o rechazado por SIMKL). */
    private suspend fun subir(v: VistoPendiente, serie: Boolean): Boolean {
        val titulo = TituloSimkl(if (serie) MedioSimkl.SERIE else MedioSimkl.PELICULA, v.tmdb, v.imdb)
        val episodio = if (v.temporada != null && v.episodio != null) EpisodioSimkl(v.temporada, v.episodio) else null
        val r = simkl.marcarVisto(titulo, episodio, runCatching { Instant.parse(v.vistoEn) }.getOrElse { ahora() })
        limite = r == Escritura.LIMITE
        return r == Escritura.HECHA || r == Escritura.ERROR
    }

    private suspend fun scrobble(accion: String, p: PeticionReproduccion, progreso: Double): Boolean {
        val titulo = TituloSimkl(if (p.serie) MedioSimkl.SERIE else MedioSimkl.PELICULA, p.tmdbId, imdb(p), p.titulo, p.anio)
        val r = simkl.scrobble(accion, titulo, episodio(p), progreso)
        limite = r == Escritura.LIMITE
        return r == Escritura.HECHA
    }

    private fun imdb(p: PeticionReproduccion) = p.imdb.takeIf { it.startsWith("tt") }
    private fun episodio(p: PeticionReproduccion) = p.episodio?.let { EpisodioSimkl(it.temporada, it.episodio) }

    private companion object {
        val SUBIENDO = Mutex()
    }
}

/** El seguimiento de la cuenta vinculada: SIMKL si lo está y, si no, el de Trakt (que sin cuenta guarda solo aquí). */
class SeguimientoDeCuenta(
    private val trakt: Seguimiento,
    private val simkl: Seguimiento,
    private val simklVinculado: () -> Boolean,
) : Seguimiento {
    private fun uno() = if (simklVinculado()) simkl else trakt
    override suspend fun progresoGuardado(p: PeticionReproduccion) = uno().progresoGuardado(p)
    override suspend fun empezar(p: PeticionReproduccion, progreso: Double) = uno().empezar(p, progreso)
    override suspend fun pausar(p: PeticionReproduccion, progreso: Double) = uno().pausar(p, progreso)
    override suspend fun parar(p: PeticionReproduccion, progreso: Double) = uno().parar(p, progreso)
}
