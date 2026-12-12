package app.balootv.cerebro.catalogo

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.Normalizer
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

// Traído de la tele (`AniList.kt` de su catálogo), con kotlinx.serialization en vez de Gson y sin Android.

/** Las cuatro listas de AniList de la pestaña Anime, una por fila. */
enum class ListaAniList(val tipo: TipoFila) {
    TEMPORADA(TipoFila.SERIE),
    TENDENCIAS(TipoFila.SERIE),
    IMPRESCINDIBLES(TipoFila.SERIE),
    PELICULAS(TipoFila.PELICULA),
}

/** Una obra de AniList: cada temporada de una serie es una obra aparte. [anio]: el de su temporada o su estreno. */
data class ObraAniList(val id: Int, val nativo: String?, val romaji: String?, val ingles: String?, val anio: Int?)

/**
 * Lo que se le pide a AniList (su API pública, sin clave): la misma consulta para las cuatro filas, con 50 obras
 * japonesas y sin contenido para adultos, cambiando las variables.
 */
object ConsultaAniList {
    const val URL = "https://graphql.anilist.co"

    const val CONSULTA = "query(\$season:MediaSeason,\$seasonYear:Int,\$sort:[MediaSort],\$format:[MediaFormat]," +
        "\$minPop:Int,\$antes:FuzzyDateInt){Page(page:1,perPage:50){media(type:ANIME,isAdult:false," +
        "countryOfOrigin:\"JP\",season:\$season,seasonYear:\$seasonYear,sort:\$sort,format_in:\$format," +
        "popularity_greater:\$minPop,startDate_lesser:\$antes){id format seasonYear startDate{year} " +
        "title{romaji english native}}}}"

    /** Popularidad mínima de «Imprescindibles» y de las películas: sin ella entran rarezas con pocas notas. */
    const val POPULARES_SERIES = 100_000
    const val POPULARES_PELICULAS = 50_000

    /** La temporada de AniList de [hoy]: la del trimestre natural (ene–mar invierno… oct–dic otoño). */
    fun temporada(hoy: LocalDate): String = listOf("WINTER", "SPRING", "SUMMER", "FALL")[(hoy.monthValue - 1) / 3]

    fun variables(lista: ListaAniList, hoy: LocalDate): JsonObject = buildJsonObject {
        fun lista(nombre: String, vararg valores: String) = putJsonArray(nombre) { valores.forEach { add(JsonPrimitive(it)) } }
        when (lista) {
            ListaAniList.TEMPORADA -> {
                put("season", temporada(hoy))
                put("seasonYear", hoy.year)
                lista("sort", "POPULARITY_DESC")
                lista("format", "TV", "ONA")
            }
            ListaAniList.TENDENCIAS -> {
                // Solo lo que empezó antes de esta temporada: lo de ahora ya está en «De esta temporada».
                val inicio = Temporada.de(hoy).inicio
                lista("sort", "TRENDING_DESC")
                lista("format", "TV", "ONA")
                put("antes", inicio.year * 10_000 + inicio.monthValue * 100 + inicio.dayOfMonth)
            }
            ListaAniList.IMPRESCINDIBLES -> {
                lista("sort", "SCORE_DESC")
                lista("format", "TV", "ONA")
                put("minPop", POPULARES_SERIES)
            }
            ListaAniList.PELICULAS -> {
                lista("sort", "SCORE_DESC")
                lista("format", "MOVIE")
                put("minPop", POPULARES_PELICULAS)
            }
        }
    }

    fun cuerpo(lista: ListaAniList, hoy: LocalDate): String =
        buildJsonObject { put("query", CONSULTA); put("variables", variables(lista, hoy)) }.toString()

    /** Las obras de una respuesta de AniList (`data.Page.media`), en su orden. */
    fun obras(cuerpo: String): List<ObraAniList> {
        val raiz = runCatching { Json.parseToJsonElement(cuerpo) as? JsonObject }.getOrNull()
        val media = ((raiz?.get("data") as? JsonObject)?.get("Page") as? JsonObject)?.get("media") as? JsonArray ?: return emptyList()
        return media.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val id = (o["id"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
            val t = o["title"] as? JsonObject
            fun texto(campo: String) = (t?.get(campo) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }
            val anio = (o["seasonYear"] as? JsonPrimitive)?.intOrNull
                ?: ((o["startDate"] as? JsonObject)?.get("year") as? JsonPrimitive)?.intOrNull
            ObraAniList(id, texto("native"), texto("romaji"), texto("english"), anio)
        }
    }
}

/**
 * Cómo se encuentra en TMDB una obra de AniList (para tener su id, su cartel y su ficha en castellano). AniList tiene
 * una obra por temporada; TMDB, una serie con todas: se busca el título sin la marca de temporada y varias obras que
 * dan la misma serie se juntan en una.
 */
object CruceAniList {

    // NFKC ya ha pasado los números y letras de ancho completo a los normales.
    private val SUFIJOS = listOf(
        "第\\s*[0-9一二三四五六七八九十]+\\s*(期|クール|部|章|シリーズ)",
        "(season|シーズン)\\s*[0-9]+",
        "[0-9]+\\s*(st|nd|rd|th)\\s*(season|cour)",
        "(part|cour|パート)\\s*[0-9]+",
        "(final season|ファイナルシーズン|the final|完結編|後編|前編)",
        "\\s(ii|iii|iv|v|vi|2|3|4|5|6)\\s*$",
    ).map { Regex(it, RegexOption.IGNORE_CASE) }
    private val SIGNOS_AL_FINAL = Regex("[\\s:：\\-–—!！?？.。・☆★\"'()（）\\[\\]]+$")
    private val ESPACIOS = Regex("\\s+")
    // Los dos puntos de ancho completo llegan como «:» tras NFKC: sin espacio parten solo junto a un signo no latino
    // (en títulos latinos como «Re:…» son parte del nombre).
    private val SEPARADOR = Regex("\\s*[:：\\-–—]\\s+|\\s+[-–—]\\s*|：|(?<=[^\\x00-\\x7F]):|:(?=[^\\x00-\\x7F])")
    private val DE_CINE = Regex("^\\s*(劇場版|映画)")
    private val NO_LETRA = Regex("[^\\p{L}\\p{N}]")

    /** El título sin la marca de temporada, de parte o de final, ni signos sueltos al final. */
    fun limpiar(titulo: String?): String {
        if (titulo.isNullOrBlank()) return ""
        var s = Normalizer.normalize(titulo, Normalizer.Form.NFKC).trim()
        SUFIJOS.forEach { s = it.replace(s, " ") }
        s = SIGNOS_AL_FINAL.replace(s.trim(), "")
        return ESPACIOS.replace(s, " ").trim()
    }

    /** Para comparar: NFKC, minúsculas, sin «劇場版» ni «映画» delante y solo letras y números. */
    fun normalizar(titulo: String?): String {
        val s = Normalizer.normalize(titulo.orEmpty(), Normalizer.Form.NFKC).lowercase().trim()
        return NO_LETRA.replace(DE_CINE.replace(s, ""), "")
    }

    /** Lo de antes del primer separador (el subtítulo del arco o de la temporada fuera). */
    fun corto(titulo: String): String = SEPARADOR.split(titulo, 2).first().trim()

    /** Lo que se busca en TMDB, en orden: nativo, romaji e inglés limpios y, después, sus formas cortas. */
    fun consultas(obra: ObraAniList): List<String> {
        val largas = listOf(obra.nativo, obra.romaji, obra.ingles).map(::limpiar).filter { it.isNotEmpty() }.distinct()
        val cortas = largas.map(::corto).filter { it !in largas && normalizar(it).length >= 2 }
        return (largas + cortas).distinct()
    }

    private fun noLatino(s: String) = s.any { it.code > 127 }

    /** 2: mismo título; 1: uno empieza por el otro (o, si no son latinos, los 5 primeros signos iguales); 0: nada. */
    fun parecido(obra: ObraAniList, t: Titulo): Int {
        val deTmdb = listOf(t.nombreOriginal, t.nombre).map(::normalizar).filter { it.isNotEmpty() }.toSet()
        val deObra = listOf(obra.nativo, obra.romaji, obra.ingles).map { normalizar(limpiar(it)) }.filter { it.isNotEmpty() }.toSet()
        if (deTmdb.any { it in deObra }) return 2
        for (a in deObra) for (b in deTmdb) {
            if (a.length >= 2 && b.length >= 2 && (a.startsWith(b) || b.startsWith(a))) return 1
            if (noLatino(a) && noLatino(b) && a.length >= 5 && b.length >= 5 && a.take(5) == b.take(5)) return 1
        }
        return 0
    }

    private fun enCastellano(t: Titulo) = t.poster != null && t.sinopsis != null

    /**
     * De los resultados de una búsqueda en TMDB, el que es esa obra: anime (16 + `ja`) con fecha; en series, de como
     * mucho un año después (TMDB junta las temporadas en la serie del primer año); en películas, a un año como mucho.
     * Gana el más parecido; a igualdad, el que está en castellano; a igualdad, el primero. Null si ninguno se parece.
     */
    fun elegir(obra: ObraAniList, resultados: List<Titulo>, tipo: TipoFila): Titulo? = resultados
        .filter { r ->
            val anio = r.fecha?.take(4)?.toIntOrNull() ?: return@filter false
            ConfigCatalogo.esAnime(r) &&
                (obra.anio == null || if (tipo == TipoFila.PELICULA) abs(anio - obra.anio) <= 1 else anio <= obra.anio + 1)
        }
        .mapIndexed { i, r -> Triple(parecido(obra, r), if (enCastellano(r)) 1 else 0, -i) to r }
        .filter { it.first.first > 0 }
        .maxWithOrNull(compareBy({ it.first.first }, { it.first.second }, { it.first.third }))
        ?.second

    /**
     * Las obras ya cruzadas, en el orden de AniList, sin repetir serie y con las reglas de siempre: en castellano y, en
     * series, sin lo infantil. Si el nombre en castellano viene en japonés, el inglés de AniList (o su romaji).
     */
    fun fila(obras: List<Pair<ObraAniList, Titulo?>>, tipo: TipoFila): List<Titulo> = obras
        .mapNotNull { (obra, t) -> t?.let { obra to it } }
        .distinctBy { it.second.tmdbId }
        .filter { (_, t) -> enCastellano(t) && (tipo == TipoFila.PELICULA || ConfigCatalogo.INFANTIL !in t.generos) }
        .map { (obra, t) -> t.copy(nombre = TituloEspanol.elegir(t.nombre, obra.ingles ?: obra.romaji)) }
}

/**
 * El cartel de un anime. TMDB, pedido en castellano, da el del idioma original (en japonés) cuando no tiene uno en
 * castellano, y sin título debajo no se sabe qué anime es: se prefiere el mejor en castellano, si no hay el mejor en
 * inglés (el de mayor nota y, a igualdad, el de más votos) y, si tampoco, el de siempre (null).
 */
object CartelAnime {
    val IDIOMAS = listOf("es", "en")

    fun elegir(carteles: List<CartelTmdb>): String? = IDIOMAS.firstNotNullOfOrNull { idioma ->
        carteles.filter { it.idioma == idioma }.maxWithOrNull(compareBy({ it.nota }, { it.votos }))?.ruta
    }
}

/** Las filas de Anime que salen de AniList; null si hoy no se puede (entonces, su respaldo). */
fun interface FuenteAnime {
    suspend fun lista(lista: ListaAniList): List<Titulo>?

    /**
     * [titulos] (los del respaldo) con el cartel de [CartelAnime] que ya se sepa, sin esperar: los que faltan se piden
     * aparte para la próxima vez.
     */
    suspend fun conCarteles(titulos: List<Titulo>): List<Titulo> = titulos
}

/**
 * Las filas de Anime desde AniList: una llamada respondida por fila y día como mucho ([pedir] hace el POST y da el
 * cuerpo, o null si falla; sin respuesta se vuelve a probar la próxima vez; la respuesta se guarda en cuanto llega),
 * cada obra cruzada con TMDB ([CruceAniList], las búsquedas de una en una) y la fila guardada un día en [carpeta]. Los
 * cruces se guardan para siempre (una obra que no cruza se vuelve a probar a los [DIAS_REINTENTO] días). [tmdb]
 * conviene que sea un cliente aparte del de las filas: el primer día son muchas búsquedas y no deben poner a la cola
 * las de las otras pestañas.
 *
 * Cada título lleva el cartel de [CartelAnime], pedido a TMDB (de una en una, con las búsquedas) al preparar la lista y
 * guardado con ella; el de un título que ya lo tenía se vuelve a mirar, aparte, a los [DIAS_CARTEL] días. Si TMDB
 * falla, queda el de siempre y no se apunta.
 *
 * El catálogo espera como mucho [limiteMs] (lo mismo que a Trakt); si no llega, sale el respaldo y la lista se termina
 * de preparar en [ambito] para la próxima vez. Una lista vacía no pisa la buena de otro día.
 */
class AniListAnime(
    private val pedir: suspend (String) -> String?,
    private val tmdb: FuenteTmdb,
    private val carpeta: File?,
    private val hoy: () -> LocalDate = LocalDate::now,
    private val limiteMs: Long = LIMITE_MS,
    private val ambito: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : FuenteAnime {

    private class Cruce(val titulo: Titulo?, val dia: LocalDate)

    /** El cartel elegido de un título y cuándo se miró; [ruta] null: no hay en castellano ni en inglés. */
    private class Cartel(val ruta: String?, val dia: LocalDate)

    private val listas = ConcurrentHashMap<ListaAniList, Pair<LocalDate, List<Titulo>>>()
    private val intentos = ConcurrentHashMap<ListaAniList, LocalDate>()
    private val enCurso = ConcurrentHashMap<ListaAniList, Deferred<List<Titulo>?>>()
    private val cruces = ConcurrentHashMap<String, Cruce>()
    /** La respuesta de AniList de hoy de cada fila, guardada en cuanto llega. */
    private val respuestas = ConcurrentHashMap<ListaAniList, Pair<LocalDate, String>>()
    private val carteles = ConcurrentHashMap<String, Cartel>()
    private val pidiendoCartel = ConcurrentHashMap<String, Deferred<Unit>>()
    private val busquedas = Semaphore(1)
    private val cerrojo = Mutex()
    private val disco = Mutex()
    private var leido = false

    private suspend fun leerUnaVez() = disco.withLock { if (!leido) { leer(); leido = true } }

    override suspend fun conCarteles(titulos: List<Titulo>): List<Titulo> {
        leerUnaVez()
        return conCartel(titulos, hoy(), esperar = false)
    }

    override suspend fun lista(lista: ListaAniList): List<Titulo>? {
        val dia = hoy()
        val trabajo = cerrojo.withLock {
            leerUnaVez()
            listas[lista]?.takeIf { it.first == dia }?.let { return it.second }
            enCurso[lista]?.takeIf { it.isActive } ?: run {
                // Una llamada por fila y día: si hoy ya se intentó y no salió, lo de otro día o el respaldo. Si llegó
                // pero la app se cerró antes de cruzarla, se cruza la respuesta guardada, sin volver a llamar.
                if (intentos[lista] == dia && respuestas[lista]?.first != dia) return guardada(lista, dia)
                intentos[lista] = dia
                ambito.async { preparar(lista, dia) }.also { enCurso[lista] = it }
            }
        }
        // `preparar` no lanza: lo que falla sale como null.
        return withTimeoutOrNull(limiteMs) { trabajo.await() } ?: guardada(lista, dia)
    }

    /**
     * La lista de otro día, si aún vale: la de la temporada y la de lo más visto, solo si son de esta misma temporada
     * (la de la anterior ya no lo es; mejor el respaldo); las de siempre, de cuando sean.
     */
    private fun guardada(lista: ListaAniList, dia: LocalDate): List<Titulo>? {
        val (fecha, titulos) = listas[lista] ?: return null
        val porTemporada = lista == ListaAniList.TEMPORADA || lista == ListaAniList.TENDENCIAS
        return titulos.takeIf { !porTemporada || Temporada.de(fecha) == Temporada.de(dia) }
    }

    private suspend fun preparar(lista: ListaAniList, dia: LocalDate): List<Titulo>? {
        val nueva = runCatching { construir(lista, dia) }.getOrNull()
        disco.withLock {
            if (!nueva.isNullOrEmpty()) listas[lista] = dia to nueva
            // Si AniList no contestó (sin red, caído), no se gasta el intento del día: se vuelve a pedir la próxima vez.
            if (respuestas[lista]?.first != dia) intentos.remove(lista, dia)
            escribir()
        }
        return nueva?.takeIf { it.isNotEmpty() }
    }

    private suspend fun construir(lista: ListaAniList, dia: LocalDate): List<Titulo>? = coroutineScope {
        val cuerpo = respuestas[lista]?.takeIf { it.first == dia }?.second
            ?: pedir(ConsultaAniList.cuerpo(lista, dia))?.also { c ->
                // Se guarda en cuanto llega: si la app se cierra a mitad del cruce, no hay que volver a llamar hoy.
                respuestas[lista] = dia to c
                disco.withLock { escribir() }
            }
            ?: return@coroutineScope null
        val obras = ConsultaAniList.obras(cuerpo)
        val cruzadas = obras.map { obra -> async { obra to cruzar(obra, lista.tipo, dia) } }.awaitAll()
        conCartel(CruceAniList.fila(cruzadas, lista.tipo), dia, esperar = true)
    }

    private fun clave(t: Titulo) = "${t.tipo.name}:${t.tmdbId}"

    /**
     * [titulos] con su cartel de [CartelAnime]. Con [esperar], los que aún no lo tienen se piden ahora; si no, aparte.
     * Los que lo tienen de hace [DIAS_CARTEL] días o más se vuelven a mirar aparte: hasta entonces, el que ya tenían.
     */
    private suspend fun conCartel(titulos: List<Titulo>, dia: LocalDate, esperar: Boolean): List<Titulo> {
        if (esperar) titulos.filter { carteles[clave(it)] == null }.forEach { pedirCartel(it, dia) }
        val aparte = titulos.filter { t ->
            val c = carteles[clave(t)]
            if (c == null) !esperar else !c.dia.plusDays(DIAS_CARTEL).isAfter(dia)
        }
        if (aparte.isNotEmpty()) ambito.launch {
            aparte.forEach { pedirCartel(it, dia) }
            disco.withLock { escribir() }
        }
        return titulos.map { t -> carteles[clave(t)]?.ruta?.let { t.copy(poster = it) } ?: t }
    }

    /** Pide el cartel de [t]; si ya se está pidiendo (para el respaldo o para otra fila), espera a esa petición. */
    private suspend fun pedirCartel(t: Titulo, dia: LocalDate) {
        val clave = clave(t)
        if (carteles[clave]?.dia == dia) return
        val trabajo = pidiendoCartel.computeIfAbsent(clave) {
            ambito.async(start = CoroutineStart.LAZY) {
                // De una en una, con las búsquedas del cruce. Si TMDB falla, el de siempre y no se apunta.
                val opciones = runCatching { busquedas.withPermit { tmdb.carteles(t.tipo, t.tmdbId) } }.getOrNull()
                if (opciones != null) carteles[clave] = Cartel(CartelAnime.elegir(opciones), dia)
            }
        }
        try {
            trabajo.await()
        } finally {
            pidiendoCartel.remove(clave, trabajo)
        }
    }

    private suspend fun cruzar(obra: ObraAniList, tipo: TipoFila, dia: LocalDate): Titulo? {
        val clave = "${tipo.name}:${obra.id}"
        cruces[clave]?.let { c -> if (c.titulo != null || c.dia.plusDays(DIAS_REINTENTO).isAfter(dia)) return c.titulo }
        for (consulta in CruceAniList.consultas(obra)) {
            // De una en una (en todas las filas juntas): la primera vez son cientos de búsquedas.
            val resultados = busquedas.withPermit { tmdb.buscar(tipo, consulta, 1) }
                ?: return null // TMDB falla: no se apunta, se reintenta
            CruceAniList.elegir(obra, resultados, tipo)?.let { cruces[clave] = Cruce(it, dia); return it }
        }
        cruces[clave] = Cruce(null, dia)
        return null
    }

    private suspend fun leer() = withContext(Dispatchers.IO) {
        val f = carpeta?.let { File(it, FICHERO) }?.takeIf { it.exists() } ?: return@withContext
        runCatching {
            val o = Json.parseToJsonElement(f.readText()) as JsonObject
            // Las listas y los intentos de una versión anterior no valen (sus carteles no son los de [CartelAnime]): se
            // vuelven a preparar, con la respuesta de hoy si la hay. Lo demás sí vale.
            val vigente = ((o["version"] as? JsonPrimitive)?.intOrNull ?: 1) >= VERSION
            if (vigente) ListaAniList.entries.forEach { l ->
                val dia = (o["dia_${l.name}"] as? JsonPrimitive)?.contentOrNull?.let(LocalDate::parse) ?: return@forEach
                val titulos = (o[l.name] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(TmdbCatalogoJson::deGuardado) } ?: return@forEach
                listas[l] = dia to titulos
            }
            if (vigente) (o["intentos"] as? JsonObject)?.forEach { (k, v) ->
                runCatching { intentos[ListaAniList.valueOf(k)] = LocalDate.parse((v as JsonPrimitive).content) }
            }
            (o["respuestas"] as? JsonObject)?.forEach { (k, v) ->
                runCatching {
                    val r = v as JsonObject
                    respuestas[ListaAniList.valueOf(k)] =
                        LocalDate.parse((r["dia"] as JsonPrimitive).content) to (r["cuerpo"] as JsonPrimitive).content
                }
            }
            (o["cruces"] as? JsonArray)?.forEach { e ->
                runCatching {
                    val c = e as JsonObject
                    val clave = (c["clave"] as JsonPrimitive).content
                    val titulo = (c["titulo"] as? JsonObject)?.let(TmdbCatalogoJson::deGuardado)
                    cruces[clave] = Cruce(titulo, LocalDate.parse((c["dia"] as JsonPrimitive).content))
                }
            }
            (o["carteles"] as? JsonArray)?.forEach { e ->
                runCatching {
                    val c = e as JsonObject
                    val ruta = (c["ruta"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                    carteles[(c["clave"] as JsonPrimitive).content] = Cartel(ruta, LocalDate.parse((c["dia"] as JsonPrimitive).content))
                }
            }
        }
    }

    private suspend fun escribir() = withContext(Dispatchers.IO) {
        val f = carpeta?.let { File(it, FICHERO) } ?: return@withContext
        runCatching {
            val o = buildJsonObject {
                put("version", VERSION)
                listas.forEach { (l, par) ->
                    put("dia_${l.name}", par.first.toString())
                    put(l.name, JsonArray(par.second.map(TmdbCatalogoJson::aGuardado)))
                }
                put("intentos", buildJsonObject { intentos.forEach { (l, d) -> put(l.name, d.toString()) } })
                // Solo la de hoy: la de otro día ya no sirve (mañana se vuelve a llamar).
                val dia = hoy()
                put("respuestas", buildJsonObject {
                    respuestas.filterValues { it.first == dia }.forEach { (l, r) ->
                        put(l.name, buildJsonObject { put("dia", r.first.toString()); put("cuerpo", r.second) })
                    }
                })
                put("cruces", JsonArray(cruces.map { (clave, c) ->
                    buildJsonObject {
                        put("clave", clave)
                        put("dia", c.dia.toString())
                        c.titulo?.let { put("titulo", TmdbCatalogoJson.aGuardado(it)) }
                    }
                }))
                put("carteles", JsonArray(carteles.map { (clave, c) ->
                    buildJsonObject {
                        put("clave", clave)
                        put("dia", c.dia.toString())
                        c.ruta?.let { put("ruta", it) }
                    }
                }))
            }
            f.parentFile?.mkdirs()
            // Se escribe aparte y se cambia de golpe: un cierre a medias no deja el fichero roto.
            val temporal = File(f.parentFile, "$FICHERO.tmp")
            temporal.writeText(o.toString())
            Files.move(temporal.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }
    }

    companion object {
        const val FICHERO = "balootv_anilist.json"

        /** Días tras los que se vuelve a buscar en TMDB una obra que no cruzó (puede que TMDB ya la tenga). */
        const val DIAS_REINTENTO = 7L

        /** Días tras los que se vuelve a mirar, aparte, el cartel elegido de un título (puede haber uno mejor). */
        const val DIAS_CARTEL = 7L

        /** La de lo guardado: al subirla, las listas guardadas con la anterior se vuelven a preparar. */
        const val VERSION = 2

        /** Lo que el catálogo espera a una fila de AniList, lo mismo que a Trakt. */
        const val LIMITE_MS = 6_000L

        /** El POST a AniList de la app: sin clave ni cuenta, y con un User-Agent de la app sin nada del usuario. */
        fun pedirPorHttp(base: OkHttpClient): suspend (String) -> String? {
            val http = base.newBuilder().callTimeout(10, TimeUnit.SECONDS).build()
            val json = "application/json".toMediaType()
            return { cuerpo ->
                withContext(Dispatchers.IO) {
                    runCatching {
                        val peticion = Request.Builder().url(ConsultaAniList.URL)
                            .header("Accept", "application/json")
                            .header("User-Agent", "BalooTV")
                            .post(cuerpo.toRequestBody(json))
                            .build()
                        http.newCall(peticion).execute().use { r -> r.body?.string()?.takeIf { r.isSuccessful } }
                    }.getOrNull()
                }
            }
        }
    }
}
