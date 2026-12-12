package app.balootv.escritorio.reproductor

import app.balootv.escritorio.datos.PuntosLocales
import app.balootv.escritorio.inicio.RegistroVisto
import app.balootv.escritorio.inicio.VistosLocales
import app.balootv.cerebro.reproduccion.Avance
import java.time.Instant

/**
 * El punto de retomar y lo visto, solo en este PC (sin Trakt). [SeguimientoTrakt] lo usa por debajo: primero se guarda
 * aquí y después se sube.
 */
class SeguimientoLocal(
    private val puntos: PuntosLocales,
    private val vistos: VistosLocales? = null,
    private val ahora: () -> Instant = Instant::now,
) : Seguimiento {
    override suspend fun progresoGuardado(p: PeticionReproduccion): Double? = puntos.leer(p.clave)?.progreso
    override suspend fun empezar(p: PeticionReproduccion, progreso: Double) = Unit
    override suspend fun pausar(p: PeticionReproduccion, progreso: Double) = guardar(p, progreso)

    override suspend fun parar(p: PeticionReproduccion, progreso: Double) {
        if (progreso < Avance.VISTO * 100) return guardar(p, progreso)
        puntos.borrar(p.clave)
        vistos?.apuntar(
            RegistroVisto(p.serie, p.tmdbId, p.titulo, ahora().toEpochMilli(), p.episodio?.temporada, p.episodio?.episodio, p.imdb.takeIf { it.startsWith("tt") }),
        )
    }

    private fun guardar(p: PeticionReproduccion, progreso: Double) =
        puntos.guardar(p.clave, progreso, ahora(), p.titulo, p.imdb.takeIf { it.startsWith("tt") }, p.episodio?.titulo)
}
