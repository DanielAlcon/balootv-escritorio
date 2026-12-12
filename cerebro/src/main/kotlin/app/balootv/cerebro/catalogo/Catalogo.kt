package app.balootv.cerebro.catalogo

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.LocalDate

/**
 * Un título de una fila y la plataforma del filtro (solo con una elegida; sin ella, null). El logo del cartel lo
 * decide [CriterioLogo] con [LogosPlataforma], aparte, para no frenar la fila.
 */
data class TituloEnFila(val titulo: Titulo, val plataforma: Plataforma?)

/**
 * Una página de una fila del catálogo o de una búsqueda. [siguiente]: el `skip` de la página que va detrás.
 * [fallida]: TMDB no respondió; [siguiente] es la misma página, para volver a pedirla. [incompleta]: llegó solo una
 * parte (o la fila de arriba con la que no se repite falló); no se recuerda y [siguiente] vuelve a pedir esta página.
 * [deRespaldo]: una fila de AniList que ha salido de su respaldo porque AniList no llegó a tiempo; se recuerda poco.
 */
data class PaginaTitulos(
    val id: String,
    val titulo: String,
    val serie: Boolean,
    val titulos: List<TituloEnFila>,
    val hayMas: Boolean,
    val siguiente: Int,
    val fallida: Boolean = false,
    val incompleta: Boolean = false,
    internal val deRespaldo: Boolean = false,
)

/**
 * El catálogo de BalooTV, el de la tele (`CatalogoBalooTV.kt`, sin el addon de Nuvio): filas por intención y búsqueda
 * en castellano, desde TMDB, «Lo más visto del mes» desde Trakt y las filas de Anime desde AniList ([anime]), con TMDB
 * y Trakt de respaldo si AniList no llega. Lo usan el móvil y el programa de Windows.
 * Las filas de Películas y Series se piden a todo el catálogo (sin filtrar por las plataformas) salvo que
 * se elija una. [opciones]: las del modo avanzado de Ajustes, leídas en cada página. [masVisto]: null, sin esa fila.
 */
class Catalogo(
    private val tmdb: FuenteTmdb,
    private val hoy: () -> LocalDate = LocalDate::now,
    private val opciones: () -> OpcionesCatalogo = { OpcionesCatalogo() },
    private val masVisto: FuenteMasVisto? = null,
    private val anime: FuenteAnime? = null,
) {
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private data class Clave(val id: String, val plataforma: Int?, val opciones: OpcionesCatalogo, val hoy: LocalDate)
    private class Recordada(val desde: Long, val pagina: Deferred<PaginaTitulos>) {
        @Volatile var dura: Long = RECORDAR_MS
    }

    /** Las primeras páginas, compartidas entre las filas que las piden a la vez (para no repetir de arriba abajo). */
    private val primeras = HashMap<Clave, Recordada>()

    /**
     * Las filas de [portada] con las opciones de ahora; con [conPlataforma], sin «Lo más visto del mes». Sin fuente de
     * lo más visto, sin esas filas («De esta temporada» sí sale: le basta TMDB; la de Anime, si hay AniList).
     */
    fun filas(portada: Portada, conPlataforma: Boolean = false): List<Fila> =
        ConfigCatalogo.filas(portada, opciones(), conPlataforma).filterNot {
            masVisto == null && (it.origen == OrigenFila.MAS_VISTO || it.origen == OrigenFila.MAS_VISTO_ANIME) &&
                (anime == null || it.aniList == null)
        }

    /**
     * Una página de la fila [id] ([ConfigCatalogo.fila]). [plataforma]: el id de una sola plataforma (null: todas).
     * Si TMDB no responde, la fila sale vacía y [PaginaTitulos.fallida]. Un id que ya no existe da una fila vacía.
     */
    suspend fun fila(id: String, skip: Int, plataforma: Int? = null): PaginaTitulos {
        if (skip > 0) return pedir(id, skip, plataforma)
        val clave = Clave(id, plataforma, opciones(), hoy())
        val ahora = System.currentTimeMillis()
        val recordada = synchronized(primeras) {
            primeras[clave]?.takeIf { ahora - it.desde < it.dura }
                ?: Recordada(ahora, ambito.async { pedir(id, 0, plataforma) }).also { primeras[clave] = it }
        }
        val p = runCatching { recordada.pagina.await() }.getOrElse { e -> olvidar(clave, recordada); throw e }
        if (p.fallida || p.incompleta) olvidar(clave, recordada)
        // El respaldo de una fila de AniList, poco: AniList sigue preparando la lista y la próxima vez puede estar.
        if (p.deRespaldo) recordada.dura = RECORDAR_RESPALDO_MS
        return p
    }

    private fun olvidar(clave: Clave, r: Recordada) = synchronized(primeras) { if (primeras[clave] === r) primeras.remove(clave) }

    private suspend fun pedir(id: String, skip: Int, plataforma: Int?): PaginaTitulos {
        val fila = ConfigCatalogo.fila(id) ?: return PaginaTitulos(id, id, false, emptyList(), false, skip)
        // El anime nunca se filtra por plataforma.
        val conPlataforma = plataforma.takeUnless { fila.sinPlataformas }
        val elegida = conPlataforma?.let { p -> ConfigCatalogo.plataformas.firstOrNull { it.id == p } }
        // Lo que ya enseñan las filas de arriba (su primera página) no sale aquí. Si alguna de ellas no ha llegado
        // entera, esta tampoco se recuerda: al volver a pedirla se quitan bien los repetidos.
        // La lista de AniList de esta fila se pide a la vez que las de arriba: no se suman las dos esperas.
        val (deArriba, conAniList) = coroutineScope {
            val arriba = ConfigCatalogo.sinRepetirDe(id).map { async { fila(it, 0, conPlataforma) } }
            val propia = async { deAniList(fila, skip) }
            arriba.awaitAll() to propia.await()
        }
        val arriba = deArriba.flatMap { p -> p.titulos.map { it.titulo.tmdbId } }.toSet()
        val p = conAniList ?: when (fila.origen) {
            OrigenFila.MAS_VISTO -> masVisto(fila, skip, elegida)
            OrigenFila.MAS_VISTO_ANIME -> masVistoAnime(fila, skip)
            OrigenFila.ANIME_TEMPORADA -> temporada(fila, skip)
            OrigenFila.TMDB -> if (fila.sinPlataformas) anime(fila, skip) else descubrir(fila, skip, elegida)
        }.let { r ->
            if (fila.aniList == null || anime == null) return@let r
            // El respaldo de Anime, con los carteles en castellano o en inglés que ya se sepan (sin esperar a los demás).
            val conCartel = anime.conCarteles(r.titulos.map { it.titulo })
            r.copy(titulos = r.titulos.zip(conCartel) { e, t -> e.copy(titulo = t) }, deRespaldo = skip == 0)
        }
        val sinRepetir = p.titulos.filterNot { it.titulo.tmdbId in arriba }
        val deTrakt = fila.origen == OrigenFila.MAS_VISTO || fila.origen == OrigenFila.MAS_VISTO_ANIME
        return p.copy(
            // Lo más visto se corta después de quitar los repetidos, para que no se quede corta.
            titulos = if (deTrakt) sinRepetir.take(POR_PAGINA) else sinRepetir,
            incompleta = p.incompleta || deArriba.any { it.fallida || it.incompleta },
        )
    }

    /**
     * Una fila de Anime desde AniList: una sola página, con todo lo que da (sin más páginas). Null si la fila no es de
     * AniList, si no hay fuente, si es una página siguiente (la primera vino del respaldo) o si AniList no llega hoy:
     * entonces sale su respaldo de TMDB y Trakt.
     */
    private suspend fun deAniList(fila: Fila, skip: Int): PaginaTitulos? {
        val lista = fila.aniList ?: return null
        if (skip > 0) return null
        val titulos = anime?.lista(lista)?.takeIf { it.isNotEmpty() } ?: return null
        return PaginaTitulos(fila.id, fila.titulo, fila.tipo == TipoFila.SERIE, titulos.map { TituloEnFila(it, null) }, false, 0)
    }

    /**
     * Las filas de TMDB de Películas y Series: [Fila.paginasTmdb] páginas de TMDB por página de la fila (dos, o tres en
     * Estrenos de series), sin plataforma o con la elegida.
     */
    private suspend fun descubrir(fila: Fila, skip: Int, elegida: Plataforma?): PaginaTitulos {
        val opciones = opciones()
        val porPagina = fila.paginasTmdb * TMDB_POR_PAGINA
        val pagina = skip / porPagina + 1
        val paginasTmdb = (pagina - 1) * fila.paginasTmdb + 1..pagina * fila.paginasTmdb
        val respuestas = coroutineScope {
            paginasTmdb.map { n -> async { tmdb.descubrir(fila.tipo, ConfigCatalogo.parametros(fila, elegida, n, hoy(), opciones)) } }.awaitAll()
        }
        val titulos = respuestas.flatMap { it.orEmpty() }.distinctBy { it.tmdbId }.filter { valeEn(fila, it) }
        val fallida = respuestas.all { it == null }
        // Si una de las páginas de TMDB falla, la fila no se acaba: la próxima vez se vuelve a pedir esta.
        val incompleta = !fallida && respuestas.any { it == null }
        return PaginaTitulos(
            id = fila.id,
            titulo = fila.titulo,
            serie = fila.tipo == TipoFila.SERIE,
            titulos = titulos.map { TituloEnFila(it, elegida) },
            hayMas = fallida || incompleta || (respuestas.last()?.size ?: 0) >= TMDB_POR_PAGINA,
            siguiente = if (fallida || incompleta) skip else pagina * porPagina,
            fallida = fallida,
            incompleta = incompleta,
        )
    }

    /**
     * «Lo más visto del mes»: lo de Trakt con su ficha en castellano de TMDB, de una vez (sin más páginas). Con una
     * plataforma elegida no sale: no se puede filtrar. Si Trakt no da nada, o TMDB falla en más de la mitad de las
     * fichas, cuenta como fallida: no se recuerda y se vuelve a pedir.
     */
    private suspend fun masVisto(fila: Fila, skip: Int, elegida: Plataforma?): PaginaTitulos {
        val vacia = PaginaTitulos(fila.id, fila.titulo, fila.tipo == TipoFila.SERIE, emptyList(), false, skip)
        val fuente = masVisto ?: return vacia
        if (skip > 0 || elegida != null) return vacia
        val fallida = vacia.copy(hayMas = true, fallida = true)
        val ids = fuente.masVisto(fila.tipo)?.takeIf { it.isNotEmpty() } ?: return fallida
        val pedidas = coroutineScope { ids.map { id -> async { tmdb.ficha(fila.tipo, id) } }.awaitAll() }
        val fichas = pedidas.filterNotNull()
        if (fichas.size * 2 < ids.size) return fallida
        val opciones = opciones()
        val titulos = fichas.filter { t ->
            valeEn(fila, t) && (fila.tipo == TipoFila.SERIE || !opciones.soloEstrenoDigital || t.estrenoDigital == true)
        }
        return vacia.copy(titulos = titulos.map { TituloEnFila(it, null) })
    }

    /**
     * Si un título puede salir en una fila de Películas o Series: con cartel y ficha en castellano (sinopsis en
     * castellano), y en Series sin anime (va en su apartado) ni tertulias, noticias o realities.
     */
    private fun valeEn(fila: Fila, t: Titulo): Boolean {
        if (t.poster == null || t.sinopsis == null) return false
        if (fila.tipo == TipoFila.PELICULA) return true
        return !ConfigCatalogo.esAnime(t) && t.generos.none { it in ConfigCatalogo.PROGRAMAS }
    }

    /**
     * Las filas de Anime que son solo `discover` (Imprescindibles, Películas de anime): una página de TMDB por página
     * de la fila, sin plataformas y solo con cartel y sinopsis en castellano.
     */
    private suspend fun anime(fila: Fila, skip: Int): PaginaTitulos {
        val opciones = opciones()
        val pagina = skip / POR_PAGINA + 1
        val respuesta = tmdb.descubrir(fila.tipo, ConfigCatalogo.parametros(fila, null, pagina, hoy(), opciones))
        val titulos = conNombre(respuesta.orEmpty().filter(::valeAnime)).map { TituloEnFila(it, null) }
        val fallida = respuesta == null
        return PaginaTitulos(
            id = fila.id,
            titulo = fila.titulo,
            serie = fila.tipo == TipoFila.SERIE,
            titulos = titulos,
            hayMas = fallida || respuesta!!.size >= TMDB_POR_PAGINA,
            siguiente = if (fallida) skip else pagina * POR_PAGINA,
            fallida = fallida,
        )
    }

    /**
     * «De esta temporada»: primero, en el orden de Trakt, lo más visto del mes de anime que se emite este trimestre
     * (y no lleva más de [Temporada.ANIOS_MAXIMO] años); detrás, sin repetir, `discover` de la temporada por
     * popularidad, de [TMDB_TEMPORADA] páginas en [TMDB_TEMPORADA] páginas. Si Trakt falla o tarda, solo lo segundo.
     */
    private suspend fun temporada(fila: Fila, skip: Int): PaginaTitulos {
        val opciones = opciones()
        val dia = hoy()
        val pagina = skip / POR_PAGINA_TEMPORADA + 1
        val paginasTmdb = (pagina - 1) * TMDB_TEMPORADA + 1..pagina * TMDB_TEMPORADA
        val (respuestas, deTrakt) = coroutineScope {
            val trakt = async { if (skip == 0) animeDeTrakt().orEmpty().filter { enTemporada(it, dia) } else emptyList() }
            val tmdbPaginas = paginasTmdb.map { n -> async { tmdb.descubrir(fila.tipo, ConfigCatalogo.parametros(fila, null, n, dia, opciones)) } }
            tmdbPaginas.awaitAll() to trakt.await()
        }
        val descubiertos = conNombre(respuestas.flatMap { it.orEmpty() }.filter(::valeAnime))
        val titulos = (deTrakt + descubiertos).distinctBy { it.tmdbId }
        val fallida = respuestas.all { it == null } && deTrakt.isEmpty()
        val incompleta = !fallida && respuestas.any { it == null }
        return PaginaTitulos(
            id = fila.id,
            titulo = fila.titulo,
            serie = true,
            titulos = titulos.map { TituloEnFila(it, null) },
            hayMas = respuestas.all { it == null } || incompleta || (respuestas.last()?.size ?: 0) >= TMDB_POR_PAGINA,
            siguiente = if (respuestas.all { it == null } || incompleta) skip else pagina * POR_PAGINA_TEMPORADA,
            fallida = fallida,
            incompleta = incompleta,
        )
    }

    /**
     * «Lo más visto ahora» de Anime sin AniList: lo más visto del mes de Trakt solo de anime, en su orden, de una vez (sin más páginas). Si
     * Trakt no da nada, fallida (no se recuerda); lo que ya sale en «De esta temporada» lo quita [pedir].
     */
    private suspend fun masVistoAnime(fila: Fila, skip: Int): PaginaTitulos {
        val vacia = PaginaTitulos(fila.id, fila.titulo, true, emptyList(), false, skip)
        if (skip > 0 || masVisto == null) return vacia
        val titulos = animeDeTrakt() ?: return vacia.copy(hayMas = true, fallida = true)
        return vacia.copy(titulos = titulos.map { TituloEnFila(it, null) })
    }

    private class AnimeRecordado(val desde: Long, val dia: LocalDate, val lista: Deferred<List<Titulo>?>)

    private var animeRecordado: AnimeRecordado? = null

    /**
     * Lo más visto del mes de anime de Trakt con su ficha en castellano de TMDB, en el orden de Trakt y solo lo que
     * vale ([valeAnime]); null si Trakt no da nada o TMDB falla en más de la mitad de las fichas. Una sola vez para las
     * dos filas que lo usan.
     */
    private suspend fun animeDeTrakt(): List<Titulo>? {
        val fuente = masVisto ?: return null
        val ahora = System.currentTimeMillis()
        val dia = hoy()
        val r = synchronized(this) {
            animeRecordado?.takeIf { ahora - it.desde < RECORDAR_MS && it.dia == dia }
                ?: AnimeRecordado(ahora, dia, ambito.async { fichasAnime(fuente) }).also { animeRecordado = it }
        }
        val lista = runCatching { r.lista.await() }.getOrNull()
        if (lista == null) synchronized(this) { if (animeRecordado === r) animeRecordado = null }
        return lista
    }

    private suspend fun fichasAnime(fuente: FuenteMasVisto): List<Titulo>? {
        val ids = fuente.masVistoAnime()?.takeIf { it.isNotEmpty() } ?: return null
        val pedidas = coroutineScope { ids.map { id -> async { tmdb.ficha(TipoFila.SERIE, id) } }.awaitAll() }
        val fichas = pedidas.filterNotNull()
        if (fichas.size * 2 < ids.size) return null
        return conNombre(fichas.filter(::valeAnime))
    }

    /**
     * Si un título puede salir en Anime: animación japonesa, sin lo infantil, con cartel y con ficha en castellano
     * (sinopsis en castellano).
     */
    private fun valeAnime(t: Titulo): Boolean =
        t.poster != null && t.sinopsis != null && ConfigCatalogo.esAnime(t) && ConfigCatalogo.INFANTIL !in t.generos

    /** Si una serie de lo más visto se emite esta temporada: algo emitido o por emitir en el trimestre, y no muy vieja. */
    private fun enTemporada(t: Titulo, hoy: LocalDate): Boolean {
        val temporada = Temporada.de(hoy)
        val dias = listOfNotNull(t.ultimaEmision, t.proximaEmision).mapNotNull(::fecha)
        val desde = fecha(t.fecha) ?: return false
        return dias.any { it in temporada } && !desde.isBefore(hoy.minusYears(Temporada.ANIOS_MAXIMO))
    }

    private fun fecha(texto: String?): LocalDate? = texto?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    /**
     * Anime sin traducción española: TMDB devuelve el título japonés. Para esos (pocos, que casi todos sin traducción
     * tampoco tienen sinopsis y no salen) se pide el nombre en inglés.
     */
    private suspend fun conNombre(titulos: List<Titulo>): List<Titulo> {
        if (titulos.none { TituloEspanol.esJapones(it.nombre) }) return titulos
        return coroutineScope {
            titulos.map { t ->
                async {
                    if (!TituloEspanol.esJapones(t.nombre)) t
                    else t.copy(nombre = TituloEspanol.elegir(t.nombre, tmdb.nombreEnIngles(t.tipo, t.tmdbId)))
                }
            }.awaitAll()
        }
    }

    /** Una página de búsqueda de [tipo]: lo conocido primero y solo con cartel. */
    suspend fun buscar(tipo: TipoFila, texto: String, skip: Int): PaginaTitulos {
        val pagina = skip / TMDB_POR_PAGINA + 1
        val encontrados = tmdb.buscar(tipo, texto, pagina).orEmpty()
        // TMDB ordena por parecido del título; lo útil es lo conocido primero, y sin cartel no sirve.
        val titulos = encontrados.filter { it.poster != null }.sortedByDescending { it.popularidad ?: 0.0 }
        return PaginaTitulos(
            id = if (tipo == TipoFila.SERIE) BUSCAR_SERIES else BUSCAR_PELICULAS,
            titulo = if (tipo == TipoFila.SERIE) "Series" else "Películas",
            serie = tipo == TipoFila.SERIE,
            titulos = titulos.map { TituloEnFila(it, null) },
            hayMas = encontrados.size >= TMDB_POR_PAGINA,
            siguiente = pagina * TMDB_POR_PAGINA,
        )
    }

    companion object {
        const val BUSCAR_PELICULAS = "buscar-peliculas"
        const val BUSCAR_SERIES = "buscar-series"
        const val POR_PAGINA = 40
        private const val TMDB_POR_PAGINA = 20

        /** «De esta temporada» pide tres páginas de TMDB de una vez: lo de Trakt va delante y no debe quedarse corta. */
        private const val TMDB_TEMPORADA = 3
        private const val POR_PAGINA_TEMPORADA = TMDB_TEMPORADA * TMDB_POR_PAGINA

        /** Lo que se recuerda una primera página (para no repetir de arriba abajo sin pedirla otra vez). */
        private const val RECORDAR_MS = 10 * 60 * 1000L

        /** El respaldo de una fila de AniList se recuerda solo esto: luego se vuelve a mirar si AniList ya está. */
        private const val RECORDAR_RESPALDO_MS = 60 * 1000L
        const val IMAGENES = "https://image.tmdb.org/t/p"
    }
}
