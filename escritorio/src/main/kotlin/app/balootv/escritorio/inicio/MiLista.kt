package app.balootv.escritorio.inicio

import app.balootv.escritorio.datos.FicheroJson
import app.balootv.escritorio.trakt.Escritura
import app.balootv.escritorio.trakt.RepositorioTrakt
import app.balootv.escritorio.trakt.TraktApuntado
import app.balootv.escritorio.trakt.TraktIds
import app.balootv.escritorio.trakt.TraktListaPropia
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import java.io.File
import java.time.Instant

/** Un título de Mi lista. [tmdb] puede faltar en lo que llega de Trakt. */
@Serializable
data class Apuntado(
    val serie: Boolean,
    val tmdb: Int?,
    val nombre: String,
    val anio: Int? = null,
    val imdb: String? = null,
    val trakt: Int? = null,
    val apuntadoEnMs: Long = 0,
) {
    val id: String get() = tmdb?.let { "tmdb:$it" } ?: imdb ?: "trakt:$trakt"
    fun mismo(o: Apuntado) = serie == o.serie && ((tmdb != null && tmdb == o.tmdb) || (trakt != null && trakt == o.trakt) || (imdb != null && imdb == o.imdb))
}

/** Un cambio de Mi lista que aún no ha llegado a la cuenta [servicio] (`trakt` o `simkl`). */
@Serializable
data class CambioLista(val apuntar: Boolean, val titulo: Apuntado, val servicio: String = ListaTrakt.SERVICIO)

/** Una lista propia de Trakt o de SIMKL, con sus películas y series en su orden. Solo se lee. */
@Serializable
data class ListaPropia(val id: Long, val nombre: String, val titulos: List<Apuntado>)

/**
 * La cuenta en la que vive Mi lista: Trakt o SIMKL, una a la vez. Las lecturas devuelven null si no hay red o la
 * cuenta falla (se queda lo de aquí).
 */
interface CuentaLista {
    /** `trakt` o `simkl`: lo que está pendiente de subir es de una cuenta. */
    val servicio: String
    val conCuenta: Boolean
    /** De quién son las listas propias guardadas; al vincular otra, las de la anterior no salen. */
    val cuenta: String?
    suspend fun titulos(): List<Apuntado>?
    suspend fun listas(): List<ListaPropia>?
    suspend fun apuntar(titulo: Apuntado): Escritura
    suspend fun desapuntar(titulo: Apuntado): Escritura
}

/** Mi lista en Trakt: la watchlist y las listas propias. */
class ListaTrakt(private val trakt: RepositorioTrakt) : CuentaLista {
    override val servicio = SERVICIO
    override val conCuenta get() = trakt.conCuenta
    override val cuenta get() = trakt.usuario

    override suspend fun titulos() = trakt.miLista()?.mapNotNull(MiLista::deTrakt)

    override suspend fun listas(): List<ListaPropia>? {
        val propias = trakt.misListas() ?: return null
        val leidas = MiLista.aPedir(propias).map { l -> l to (trakt.elementosLista(l.ids!!.trakt!!) ?: return null) }
        return MiLista.componer(leidas)
    }

    override suspend fun apuntar(titulo: Apuntado) = trakt.apuntar(titulo.serie, ids(titulo))
    override suspend fun desapuntar(titulo: Apuntado) = trakt.desapuntar(titulo.serie, ids(titulo))

    private fun ids(a: Apuntado) = TraktIds(trakt = a.trakt, tmdb = a.tmdb, imdb = a.imdb)

    companion object {
        const val SERVICIO = "trakt"
    }
}

@Serializable
data class ListaGuardada(
    val titulos: List<Apuntado> = emptyList(),
    val pendientes: List<CambioLista> = emptyList(),
    /** Las listas propias de Trakt, una fila cada una debajo de Mi lista; sin cuenta, ninguna. */
    val listas: List<ListaPropia> = emptyList(),
    /** De qué cuenta son [listas]: al vincular otra, las de la anterior no salen. */
    val cuentaListas: String? = null,
)

/**
 * Mi lista: la watchlist de Trakt, la lista «Plan to watch» de SIMKL o, sin cuenta, una lista de este PC
 * (`mi-lista.json`). Lo de aquí manda: cada cambio se guarda primero y después se sube; lo que no llega (sin red, 420 de
 * Trakt, el límite diario de SIMKL) queda pendiente y se sube al refrescar, antes de leer la de la cuenta, para que no se
 * pierda. Lo pendiente de una cuenta espera a que vuelva a estar vinculada. Con cuenta trae también sus listas propias
 * ([listas]), que solo se leen: si fallan, se quedan las de antes.
 */
class MiLista(
    carpeta: File,
    trakt: RepositorioTrakt,
    /** SIMKL; si está vinculada, manda sobre Trakt (las dos no lo están nunca a la vez). */
    private val simkl: CuentaLista? = null,
    private val ahora: () -> Instant = Instant::now,
) {
    private val trakt: CuentaLista = ListaTrakt(trakt)

    /** La cuenta vinculada; null sin ninguna. */
    private fun activa(): CuentaLista? = simkl?.takeIf { it.conCuenta } ?: trakt.takeIf { it.conCuenta }

    private val fichero = FicheroJson(File(carpeta, "mi-lista.json"), ListaGuardada.serializer()) { ListaGuardada() }
    private val cerrojo = Mutex()
    private val _titulos = MutableStateFlow(fichero.leer().titulos)
    val titulos: StateFlow<List<Apuntado>> = _titulos.asStateFlow()
    private val _listas = MutableStateFlow(fichero.leer().let { it.listas to it.cuentaListas })

    /** Las listas propias con algo dentro; sin cuenta o con otra cuenta, ninguna (aunque quedaran guardadas). */
    val listas: List<ListaPropia>
        get() = _listas.value.let { (l, cuenta) -> activa()?.takeIf { it.cuenta == cuenta }?.let { l } ?: emptyList() }

    /** Lo que avisa la ficha: el último cambio chocó con el límite de la cuenta (el 420 de Trakt o el diario de SIMKL). */
    @Volatile var limite: Boolean = false
        private set

    /** Si Mi lista vive en SIMKL (para el aviso del límite). */
    val enSimkl: Boolean get() = simkl?.conCuenta == true

    fun contiene(serie: Boolean, tmdb: Int): Boolean = _titulos.value.any { it.serie == serie && it.tmdb == tmdb }

    /** Con cuenta: sube lo pendiente y trae su lista. Si la cuenta no contesta, se queda la de aquí. */
    suspend fun refrescar() = cerrojo.withLock {
        val cuenta = activa()
        if (cuenta == null) {
            if (_listas.value.first.isNotEmpty()) guardar(fichero.leer().copy(listas = emptyList(), cuentaListas = null))
            return@withLock
        }
        subirPendientes(cuenta)
        refrescarListas(cuenta)
        val remota = cuenta.titulos() ?: return@withLock
        val pendientes = fichero.leer().pendientes
        val titulos = pendientes.filter { it.servicio == cuenta.servicio }.fold(remota) { acc, c ->
            // Lo que aún no subió manda sobre lo que dice la cuenta.
            if (c.apuntar) listOf(c.titulo) + acc.filterNot { it.mismo(c.titulo) } else acc.filterNot { it.mismo(c.titulo) }
        }
        guardar(fichero.leer().copy(titulos = titulos, pendientes = pendientes))
    }

    /** Las listas propias: si la cuenta no contesta a algo, se quedan las de antes. */
    private suspend fun refrescarListas(cuenta: CuentaLista) {
        val listas = cuenta.listas() ?: return
        guardar(fichero.leer().copy(listas = listas, cuentaListas = cuenta.cuenta))
    }

    /**
     * Al vincular otra cuenta: la lista que se ve era de la anterior y no se enseña (ni se toca) hasta leer la nueva.
     * Lo pendiente de subir se queda.
     */
    suspend fun olvidarTitulos() = cerrojo.withLock { guardar(fichero.leer().copy(titulos = emptyList())) }

    /** Pone o quita [titulo]. Devuelve si ahora está. */
    suspend fun alternar(titulo: Apuntado): Boolean = cerrojo.withLock {
        val actual = fichero.leer()
        val esta = actual.titulos.any { it.mismo(titulo) }
        val nuevo = titulo.copy(apuntadoEnMs = ahora().toEpochMilli())
        val titulos = if (esta) actual.titulos.filterNot { it.mismo(titulo) } else listOf(nuevo) + actual.titulos
        val cuenta = activa()
        val pendientes = if (cuenta != null) {
            actual.pendientes.filterNot { it.servicio == cuenta.servicio && it.titulo.mismo(titulo) } + CambioLista(!esta, nuevo, cuenta.servicio)
        } else {
            // Sin cuenta (o con la sesión caducada), lo pendiente de cada cuenta espera a que vuelva.
            actual.pendientes
        }
        guardar(actual.copy(titulos = titulos, pendientes = pendientes))
        if (cuenta != null) subirPendientes(cuenta)
        !esta
    }

    /** Sube lo pendiente de [cuenta]; lo de la otra se queda esperando. */
    private suspend fun subirPendientes(cuenta: CuentaLista) {
        val pendientes = fichero.leer().pendientes.filter { it.servicio == cuenta.servicio }.takeIf { it.isNotEmpty() } ?: return
        val quedan = mutableListOf<CambioLista>()
        for (c in pendientes) {
            val r = if (c.apuntar) cuenta.apuntar(c.titulo) else cuenta.desapuntar(c.titulo)
            limite = r == Escritura.LIMITE
            // Un error que no es de red ni de límite (un título que no conoce) no se reintenta en bucle.
            if (r == Escritura.SIN_RED || r == Escritura.LIMITE) quedan += c
        }
        guardar(fichero.leer().let { g -> g.copy(pendientes = g.pendientes.filterNot { it.servicio == cuenta.servicio } + quedan) })
    }

    private fun guardar(g: ListaGuardada) {
        fichero.cambiar { g }
        _titulos.value = g.titulos
        _listas.value = g.listas to g.cuentaListas
    }

    companion object {
        /** Como mucho, cuántas listas propias se leen (una petición cada una). */
        const val MAXIMO_LISTAS = 20

        /** Las listas que vale la pena pedir: con id y, si Trakt lo dice, con algo dentro. */
        fun aPedir(listas: List<TraktListaPropia>): List<TraktListaPropia> =
            listas.filter { it.ids?.trakt != null && (it.itemCount ?: 1) > 0 }.take(MAXIMO_LISTAS)

        /**
         * Una fila por lista, con su nombre y sus películas y series en el orden de Trakt, sin repetir un título. La que
         * no tiene nada que enseñar (vacía, o solo episodios) no sale. Lo que ya está en Mi lista sale igual en su fila.
         */
        fun componer(listas: List<Pair<TraktListaPropia, List<TraktApuntado>>>): List<ListaPropia> =
            listas.mapNotNull { (l, elementos) ->
                val id = l.ids?.trakt ?: return@mapNotNull null
                val nombre = l.name?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val titulos = elementos.mapNotNull(::deTrakt).fold(emptyList<Apuntado>()) { acc, a -> if (acc.any { it.mismo(a) }) acc else acc + a }
                ListaPropia(id.toLong(), nombre, titulos).takeIf { titulos.isNotEmpty() }
            }

        fun deTrakt(a: TraktApuntado): Apuntado? {
            val enMs = a.listedAt?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0
            a.movie?.let { m -> return Apuntado(false, m.ids?.tmdb, m.title.orEmpty(), m.year, m.ids?.imdb, m.ids?.trakt, enMs) }
            a.show?.let { s -> return Apuntado(true, s.ids?.tmdb, s.title.orEmpty(), s.year, s.ids?.imdb, s.ids?.trakt, enMs) }
            return null
        }
    }
}
