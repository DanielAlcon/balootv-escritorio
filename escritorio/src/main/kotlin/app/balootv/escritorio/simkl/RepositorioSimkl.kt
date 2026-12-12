package app.balootv.escritorio.simkl

import app.balootv.cerebro.simkl.ClienteSimkl
import app.balootv.cerebro.simkl.EpisodioSimkl
import app.balootv.cerebro.simkl.FalloSimkl
import app.balootv.cerebro.simkl.MedioSimkl
import app.balootv.cerebro.simkl.PausadoSimkl
import app.balootv.cerebro.simkl.TituloSimkl
import app.balootv.escritorio.inicio.Apuntado
import app.balootv.escritorio.inicio.CuentaLista
import app.balootv.escritorio.inicio.ListaPropia
import app.balootv.escritorio.inicio.MiLista
import app.balootv.escritorio.trakt.Escritura
import java.time.Instant

/**
 * Las llamadas a SIMKL que usa el programa, ya leídas, con las mismas reglas que [app.balootv.escritorio.trakt.RepositorioTrakt]:
 * las lecturas devuelven null si no hay red o SIMKL falla, y las escrituras dicen cómo fue. El límite diario de SIMKL
 * cuenta como el 420 de Trakt ([Escritura.LIMITE]): lo escrito se queda pendiente para otro día.
 */
class RepositorioSimkl(val cliente: ClienteSimkl, val almacen: AlmacenSimkl) : CuentaLista {
    override val servicio = SERVICIO
    override val conCuenta: Boolean get() = almacen.conCuenta
    override val cuenta: String? get() = almacen.sesion.value?.cuenta

    /** Lo empezado y sin terminar (`sync/playback`); null si falla. */
    suspend fun pausados(): List<PausadoSimkl>? = leer { cliente.pausados() }

    /** Mi lista: «Plan to watch» de películas, series y anime, lo último apuntado primero. */
    override suspend fun titulos(): List<Apuntado>? {
        val todos = TIPOS.map { tipo -> leer { cliente.pendientes(tipo) } ?: return null }.flatten()
        return todos.sortedByDescending { it.anadidoEn ?: Instant.EPOCH }
            .mapNotNull { apuntado(it.titulo, it.anadidoEn) }
            .fold(emptyList()) { acc, a -> if (acc.any { it.mismo(a) }) acc else acc + a }
    }

    /** Las listas personales (solo PRO y VIP; con la cuenta gratis, ninguna). Solo se leen. */
    override suspend fun listas(): List<ListaPropia>? {
        val id = almacen.sesion.value?.idCuenta ?: return emptyList()
        val listas = leer { cliente.listas(id) } ?: return null
        return listas.filter { it.elementos > 0 }.take(MiLista.MAXIMO_LISTAS).mapNotNull { l ->
            val elementos = leer { cliente.elementosLista(l.id) } ?: return null
            val titulos = elementos.mapNotNull { apuntado(it, null) }.fold(emptyList<Apuntado>()) { acc, a -> if (acc.any { it.mismo(a) }) acc else acc + a }
            ListaPropia(l.id, l.nombre.trim(), titulos).takeIf { titulos.isNotEmpty() && l.nombre.isNotBlank() }
        }
    }

    override suspend fun apuntar(titulo: Apuntado) = escribir { cliente.anadirAPendientes(titulo(titulo)) }

    /** Lo saca de «Plan to watch» sin borrar lo visto ([ClienteSimkl.quitarDePendientes]). */
    override suspend fun desapuntar(titulo: Apuntado) = escribir { cliente.quitarDePendientes(titulo(titulo)) }

    /** `scrobble/{start|pause|stop}`; [progreso] en %. */
    suspend fun scrobble(accion: String, titulo: TituloSimkl, episodio: EpisodioSimkl?, progreso: Double): Escritura =
        escribir { cliente.scrobble(accion, titulo, episodio, progreso.coerceIn(0.0, 100.0)) }

    /** Marca como vista la película [titulo] o su episodio [episodio] en [vistoEn]. */
    suspend fun marcarVisto(titulo: TituloSimkl, episodio: EpisodioSimkl?, vistoEn: Instant): Escritura = escribir {
        if (episodio != null) cliente.marcarEpisodioVisto(titulo, episodio, vistoEn) else cliente.marcarPeliculaVista(titulo, vistoEn)
    }

    private suspend fun <T> leer(hacer: suspend () -> T): T? = try {
        hacer()
    } catch (e: FalloSimkl) {
        null
    }

    private suspend fun escribir(hacer: suspend () -> Unit): Escritura = try {
        hacer()
        Escritura.HECHA
    } catch (e: FalloSimkl) {
        escritura(e)
    }

    companion object {
        const val SERVICIO = "simkl"
        private val TIPOS = listOf("movies", "shows", "anime")

        /**
         * Cómo queda una escritura que falló: sin red, SIMKL caído, el ritmo o sin sesión se reintentan; el límite diario
         * espera a otro día; lo que SIMKL rechaza (un título que no conoce) no se reintenta en bucle.
         */
        fun escritura(e: FalloSimkl): Escritura = when (e) {
            is FalloSimkl.CuotaAgotada -> Escritura.LIMITE
            is FalloSimkl.NoEncontrado, is FalloSimkl.Rechazo -> Escritura.ERROR
            else -> Escritura.SIN_RED
        }

        fun titulo(a: Apuntado) = TituloSimkl(
            if (a.serie) MedioSimkl.SERIE else MedioSimkl.PELICULA, a.tmdb, a.imdb?.takeIf { it.startsWith("tt") }, a.nombre.ifBlank { null }, a.anio,
        )

        /** Un título de SIMKL como uno de Mi lista; sin TMDB ni IMDb no se puede abrir su ficha. */
        fun apuntado(t: TituloSimkl, anadidoEn: Instant?): Apuntado? {
            if (t.tmdb == null && t.imdb.isNullOrBlank()) return null
            return Apuntado(t.medio == MedioSimkl.SERIE, t.tmdb, t.titulo.orEmpty(), t.anio, t.imdb, apuntadoEnMs = anadidoEn?.toEpochMilli() ?: 0)
        }
    }
}
