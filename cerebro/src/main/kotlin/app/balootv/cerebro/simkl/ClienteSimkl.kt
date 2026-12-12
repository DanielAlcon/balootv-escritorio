package app.balootv.cerebro.simkl

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.Duration
import java.time.Instant

/**
 * El cliente de SIMKL que usan el móvil y Windows (AUTH V2, https://api.simkl.org). Cada petición lleva `client_id`,
 * `app-name` y `app-version` en la dirección y un `User-Agent` descriptivo; las de la cuenta, `Authorization: Bearer`.
 *
 * - **La sesión** la guarda cada app ([AlmacenSesionSimkl]). El token de acceso dura 7 días: se renueva solo cuando le
 *   queda menos de [ANTES_DE_CADUCAR] o con un 401 (una vez, y se repite la petición). Si la renovación falla del todo
 *   (`invalid_grant`), la sesión queda caducada y se pide vincular otra vez; lo local y la cola se quedan.
 * - **Ritmo:** una escritura por segundo como mucho ([RitmoPostSimkl]); las lecturas sin esperar.
 * - **Fallos:** [FalloSimkl]. La cuota del día agotada es [FalloSimkl.CuotaAgotada], como el 420 de Trakt.
 * - **Nunca se registran tokens**, ni en mensajes de error.
 */
class ClienteSimkl(
    private val config: ConfigSimkl,
    private val almacen: AlmacenSesionSimkl,
    private val reloj: () -> Instant = Instant::now,
    http: OkHttpClient = OkHttpClient(),
    /** Lo mínimo entre dos escrituras (las pruebas lo ponen a 0). */
    ritmoMs: Long = 1_000,
) {
    private val http: OkHttpClient = http.newBuilder().addNetworkInterceptor(RitmoPostSimkl(ritmoMs)).build()
    private val base: HttpUrl = config.base.toHttpUrl()
    private val renovando = Mutex()

    // --- Vinculación (sin sesión) ---

    /** Pide un código para vincular (con permiso de escritura: scrobble, visto y lista). */
    suspend fun pedirCodigo(): CodigoDispositivo {
        val r = ejecutar(formulario("oauth2/device", "client_id" to config.clientId, "scope" to "media:read media:write"))
        if (r.codigo !in 200..299) throw falloOauth(r)
        return LeerSimkl.codigo(r.cuerpo) ?: throw FalloSimkl.Rechazo(r.codigo, "respuesta_rara")
    }

    /** Un sondeo del código: si ya se aprobó, los tokens. Sin red lanza [FalloSimkl.SinRed]. */
    suspend fun sondear(deviceCode: String): Sondeo {
        val r = ejecutar(
            formulario(
                "oauth2/token",
                "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                "client_id" to config.clientId,
                "device_code" to deviceCode,
            ),
        )
        if (r.codigo in 200..299) return LeerSimkl.tokens(r.cuerpo)?.let(Sondeo::Aprobado) ?: Sondeo.Otro(r.codigo, "respuesta_rara")
        if (r.codigo >= 500) throw FalloSimkl.Caido(r.codigo)
        return when (val error = LeerSimkl.error(r.cuerpo)) {
            "authorization_pending" -> Sondeo.Pendiente
            "slow_down" -> Sondeo.MasDespacio
            "expired_token" -> Sondeo.Caducado
            "invalid_client" -> Sondeo.ClienteInvalido
            else -> if (r.codigo == 401) Sondeo.ClienteInvalido else Sondeo.Otro(r.codigo, error)
        }
    }

    /** El nombre, el id y el plan de la cuenta con un token recién dado (aún sin guardar). */
    suspend fun ajustes(accessToken: String): AjustesSimkl {
        val r = ejecutar(peticion("users/settings").header("Authorization", "Bearer $accessToken").build())
        if (r.codigo !in 200..299) throw fallo(r)
        return LeerSimkl.ajustes(r.cuerpo) ?: throw FalloSimkl.Rechazo(r.codigo, "respuesta_rara")
    }

    // --- Lecturas de la cuenta ---

    /** Las marcas de tiempo de cada lista: se pregunta antes de bajar nada (es la petición más barata). */
    suspend fun actividades(): ActividadesSimkl {
        val r = conSesion { peticion("sync/activities", token = it).build() }
        return LeerSimkl.objeto(r.cuerpo)?.let(::ActividadesSimkl) ?: throw FalloSimkl.Rechazo(r.codigo, "respuesta_rara")
    }

    /** Lo pausado (uno por título), para «Seguir viendo» y para retomar. */
    suspend fun pausados(): List<PausadoSimkl> =
        LeerSimkl.pausados(conSesion { peticion("sync/playback", token = it).build() }.cuerpo)

    /** «Plan to watch» de [tipo] (`movies`, `shows` o `anime`). */
    suspend fun pendientes(tipo: String): List<PendienteSimkl> =
        LeerSimkl.pendientes(conSesion { peticion("sync/all-items/$tipo/plantowatch", token = it).build() }.cuerpo)

    /**
     * Las listas personales de la cuenta [idCuenta]. Solo las tienen PRO y VIP: a una gratis SIMKL responde 200 con
     * `premium_only`, y entonces (o con un 403) no hay ninguna, sin error.
     */
    suspend fun listas(idCuenta: Long): List<ListaSimkl> {
        val r = try {
            conSesion { peticion("lists/user/$idCuenta", "limit" to "500", token = it).build() }
        } catch (e: FalloSimkl.Rechazo) {
            if (e.codigo == 403) return emptyList() else throw e
        }
        return LeerSimkl.listas(r.cuerpo).orEmpty()
    }

    /** Los títulos de la lista [id], hasta [MAX_PAGINAS] páginas de 500. Vacío si SIMKL no la da. */
    suspend fun elementosLista(id: Long): List<TituloSimkl> = buildList {
        var pagina = 1
        do {
            val r = conSesion { peticion("lists/$id", "limit" to "500", "page" to "$pagina", token = it).build() }
            val (titulos, paginas) = LeerSimkl.elementosLista(r.cuerpo) ?: break
            addAll(titulos)
            pagina++
        } while (pagina <= paginas && pagina <= MAX_PAGINAS)
    }

    // --- Escrituras ---

    /**
     * Scrobble: [accion] es `start`, `pause` o `stop`; [progreso] en % (0-100). Un `stop` a partir del 80 % lo da por
     * visto. Un 409 (ese visto ya estaba apuntado) cuenta como hecho.
     */
    suspend fun scrobble(accion: String, titulo: TituloSimkl, episodio: EpisodioSimkl?, progreso: Double) {
        require(accion in ACCIONES_SCROBBLE) { "Acción de scrobble desconocida: $accion" }
        val cuerpo = buildJsonObject {
            put("progress", Math.round(progreso.coerceIn(0.0, 100.0) * 100) / 100.0)
            if (titulo.medio == MedioSimkl.PELICULA) put("movie", objeto(titulo)) else put("show", objeto(titulo))
            if (episodio != null) {
                put("episode", buildJsonObject { put("season", episodio.temporada); put("number", episodio.numero) })
            }
        }
        val r = conSesion(aceptar = setOf(409)) { postJson("scrobble/$accion", cuerpo, it) }
        if (r.codigo == 404) throw FalloSimkl.NoEncontrado()
    }

    /**
     * A «Plan to watch», salvo que ya esté visto o a medias. SIMKL guarda un solo estado por título: pasar a «Plan to
     * watch» una película vista le borra la fecha en que se vio (comprobado con la API). Así que antes se
     * pregunta (`sync/watched`) y, si ya está en «vista», «viendo» o «en pausa», o tiene algo visto, no se mueve.
     * Devuelve si se ha apuntado.
     */
    suspend fun anadirAPendientes(titulo: TituloSimkl): Boolean {
        val consulta = buildJsonArray {
            add(
                buildJsonObject {
                    titulo.tmdb?.let { put("tmdb", it.toString()) }
                    titulo.imdb?.takeIf { it.startsWith("tt") }?.let { put("imdb", it) }
                    put("type", if (titulo.medio == MedioSimkl.PELICULA) "movie" else "show")
                },
            )
        }
        val r = conSesion { peticion("sync/watched", token = it).post(consulta.toString().toRequestBody(JSON)).build() }
        if (LeerSimkl.yaVisto(r.cuerpo)) return false
        escribir("sync/add-to-list", agrupar(titulo, objeto(titulo, "to" to JsonPrimitive("plantowatch"))))
        return true
    }

    /**
     * Fuera de «Plan to watch» sin perder lo visto. SIMKL no tiene «quitar de una lista»: lo que hay es
     * `sync/history/remove`, que saca el título de la biblioteca con todo lo visto. Así que primero se mira si está en
     * «Plan to watch» (una o dos lecturas): si no está, no se toca (estará en «viendo» o «vista» y no es de Mi lista);
     * si está y tiene algo visto, se pasa a «viendo» (serie) o «vista» (película); y solo si no tiene nada visto se
     * saca de la biblioteca.
     */
    suspend fun quitarDePendientes(titulo: TituloSimkl) {
        val tipos = if (titulo.medio == MedioSimkl.PELICULA) listOf("movies") else listOf("shows", "anime")
        val esta = tipos.firstNotNullOfOrNull { tipo -> pendientes(tipo).firstOrNull { it.titulo.mismo(titulo) } } ?: return
        if (esta.visto) {
            val a = if (titulo.medio == MedioSimkl.PELICULA) "completed" else "watching"
            escribir("sync/add-to-list", agrupar(titulo, objeto(titulo, "to" to JsonPrimitive(a))))
        } else {
            quitarDeBiblioteca(titulo)
        }
    }

    /**
     * Fuera de la biblioteca de SIMKL (`sync/history/remove` sin temporadas): sale de su lista y de lo visto. Solo para
     * desmarcar algo visto; para Mi lista, [quitarDePendientes].
     */
    suspend fun quitarDeBiblioteca(titulo: TituloSimkl) {
        escribir("sync/history/remove", agrupar(titulo, objeto(titulo)))
    }

    /** Una película vista en [vistoEn] (al historial). */
    suspend fun marcarPeliculaVista(titulo: TituloSimkl, vistoEn: Instant) {
        escribir("sync/history", agrupar(titulo, objeto(titulo, "watched_at" to JsonPrimitive(vistoEn.toString()))))
    }

    /** Un episodio visto en [vistoEn], con la numeración de TMDB (que en el anime es la de TVDB). */
    suspend fun marcarEpisodioVisto(titulo: TituloSimkl, episodio: EpisodioSimkl, vistoEn: Instant) {
        val temporadas = buildJsonArray {
            add(
                buildJsonObject {
                    put("number", episodio.temporada)
                    put("episodes", buildJsonArray { add(buildJsonObject { put("number", episodio.numero); put("watched_at", vistoEn.toString()) }) })
                },
            )
        }
        val item = objeto(titulo, "seasons" to temporadas, "use_tvdb_anime_seasons" to JsonPrimitive(true))
        escribir("sync/history", agrupar(titulo, item))
    }

    /** Una serie entera vista: SIMKL marca todos sus episodios emitidos. */
    suspend fun marcarSerieVista(titulo: TituloSimkl, vistoEn: Instant) {
        val item = objeto(titulo, "status" to JsonPrimitive("completed"), "watched_at" to JsonPrimitive(vistoEn.toString()))
        escribir("sync/history", agrupar(titulo, item))
    }

    /** Borra algo de «Seguir viendo». Uno que ya no existe (404) cuenta como borrado. */
    suspend fun borrarPausado(id: Long) {
        conSesion(aceptar = setOf(404)) { peticion("sync/playback/$id", token = it).delete().build() }
    }

    // --- Lo de dentro ---

    private suspend fun escribir(ruta: String, cuerpo: JsonObject) {
        val r = conSesion { postJson(ruta, cuerpo, it) }
        if (LeerSimkl.noEncontrado(r.cuerpo)) throw FalloSimkl.NoEncontrado()
    }

    private fun agrupar(titulo: TituloSimkl, item: JsonObject): JsonObject = buildJsonObject {
        put(if (titulo.medio == MedioSimkl.PELICULA) "movies" else "shows", JsonArray(listOf(item)))
    }

    /** El título con todo lo que se sabe: SIMKL busca por los ids y, si no, por título y año. */
    private fun objeto(titulo: TituloSimkl, vararg extra: Pair<String, kotlinx.serialization.json.JsonElement>): JsonObject =
        buildJsonObject {
            titulo.titulo?.takeIf { it.isNotBlank() }?.let { put("title", it) }
            titulo.anio?.let { put("year", it) }
            put(
                "ids",
                buildJsonObject {
                    titulo.tmdb?.let { put("tmdb", it) }
                    titulo.imdb?.takeIf { it.startsWith("tt") }?.let { put("imdb", it) }
                },
            )
            extra.forEach { (clave, valor) -> put(clave, valor) }
        }

    private fun postJson(ruta: String, cuerpo: JsonObject, token: String): Request =
        peticion(ruta, token = token).post(cuerpo.toString().toRequestBody(JSON)).build()

    private fun formulario(ruta: String, vararg campos: Pair<String, String>): Request {
        val cuerpo: RequestBody = FormBody.Builder().apply { campos.forEach { (k, v) -> add(k, v) } }.build()
        return peticion(ruta).post(cuerpo).build()
    }

    private fun peticion(ruta: String, vararg consulta: Pair<String, String>, token: String? = null): Request.Builder {
        val url = base.newBuilder().addPathSegments(ruta)
            .addQueryParameter("client_id", config.clientId)
            .addQueryParameter("app-name", config.appName)
            .addQueryParameter("app-version", config.appVersion)
            .apply { consulta.forEach { (k, v) -> addQueryParameter(k, v) } }
            .build()
        return Request.Builder().url(url).header("User-Agent", config.userAgent).apply {
            if (token != null) header("Authorization", "Bearer $token")
        }
    }

    /**
     * Una petición con la sesión guardada: la renueva antes si le queda poco y, con un 401, una vez más y se repite.
     * Lo que no sea 2xx (ni esté en [aceptar]) es [FalloSimkl].
     */
    private suspend fun conSesion(aceptar: Set<Int> = emptySet(), hacer: (token: String) -> Request): Respuesta {
        var sesion = almacen.leer() ?: throw FalloSimkl.SinSesion()
        if (!reloj().plus(ANTES_DE_CADUCAR).isBefore(sesion.caducaEn)) sesion = renovar(sesion, forzada = false)
        var r = ejecutar(hacer(sesion.accessToken))
        if (r.codigo == 401) {
            sesion = renovar(sesion, forzada = true)
            r = ejecutar(hacer(sesion.accessToken))
            if (r.codigo == 401) {
                almacen.marcarCaducada()
                throw FalloSimkl.SesionCaducada()
            }
        }
        if (r.codigo in 200..299 || r.codigo in aceptar) return r
        throw fallo(r)
    }

    /**
     * Renueva [usada]. Uno a la vez: si otro ya la renovó mientras se esperaba, vale la suya. Sin red, si no es
     * [forzada] y el token aún vale, se sigue con él.
     */
    private suspend fun renovar(usada: SesionSimkl, forzada: Boolean): SesionSimkl = renovando.withLock {
        val actual = almacen.leer() ?: throw FalloSimkl.SinSesion()
        if (actual.accessToken != usada.accessToken) return@withLock actual
        val r = try {
            ejecutar(
                formulario(
                    "oauth2/token",
                    "grant_type" to "refresh_token",
                    "client_id" to config.clientId,
                    "refresh_token" to actual.refreshToken,
                ),
            )
        } catch (e: FalloSimkl.SinRed) {
            if (!forzada && reloj().isBefore(actual.caducaEn)) return@withLock actual
            throw e
        }
        when {
            r.codigo in 200..299 -> {
                val tokens = LeerSimkl.tokens(r.cuerpo) ?: throw FalloSimkl.Rechazo(r.codigo, "respuesta_rara")
                val nueva = actual.copy(
                    accessToken = tokens.accessToken,
                    refreshToken = tokens.refreshToken.ifBlank { actual.refreshToken },
                    caducaEn = reloj().plusSeconds(tokens.duraS),
                )
                almacen.guardar(nueva)
                nueva
            }
            r.codigo >= 500 || r.codigo == 429 -> {
                if (!forzada && reloj().isBefore(actual.caducaEn)) actual else throw falloOauth(r)
            }
            else -> {
                // invalid_grant (revocada desde simkl.com o 180 días sin usarla) o invalid_client: vincular otra vez.
                almacen.marcarCaducada()
                throw FalloSimkl.SesionCaducada()
            }
        }
    }

    private suspend fun ejecutar(peticion: Request): Respuesta = withContext(Dispatchers.IO) {
        try {
            http.newCall(peticion).execute().use { Respuesta(it.code, it.body?.string().orEmpty(), it.headers) }
        } catch (e: IOException) {
            throw FalloSimkl.SinRed(e)
        }
    }

    private fun falloOauth(r: Respuesta): FalloSimkl = when {
        r.codigo >= 500 -> FalloSimkl.Caido(r.codigo)
        r.codigo == 429 -> FalloSimkl.Ritmo()
        else -> FalloSimkl.Rechazo(r.codigo, LeerSimkl.error(r.cuerpo))
    }

    private class Respuesta(val codigo: Int, val cuerpo: String, val cabeceras: Headers)

    private companion object {
        val JSON = "application/json".toMediaType()
        val ACCIONES_SCROBBLE = setOf("start", "pause", "stop")

        /** Se renueva cuando al token le queda menos de esto (SIMKL aconseja un día antes). */
        val ANTES_DE_CADUCAR: Duration = Duration.ofDays(1)

        const val MAX_PAGINAS = 5

        fun fallo(r: Respuesta): FalloSimkl {
            val error = LeerSimkl.error(r.cuerpo)
            return when {
                r.codigo >= 500 -> FalloSimkl.Caido(r.codigo)
                r.codigo == 429 && error == "user_limit_exceeded" ->
                    FalloSimkl.CuotaAgotada(r.cabeceras["Retry-After"]?.trim()?.toLongOrNull())
                r.codigo == 429 -> FalloSimkl.Ritmo()
                // El cerrojo de 20 s de una escritura en curso (RATE_LIMIT) o el de las listas (rate_limit).
                r.codigo == 400 && (error == "RATE_LIMIT" || error == "rate_limit") -> FalloSimkl.Ritmo()
                r.codigo == 404 -> FalloSimkl.NoEncontrado()
                else -> FalloSimkl.Rechazo(r.codigo, error)
            }
        }
    }
}

/**
 * SIMKL admite una escritura (lo que no es `GET`) por segundo por cuenta, y pasarse bloquea un rato: cada una sale
 * como pronto [intervaloMs] después de la anterior (el hilo de OkHttp espera). Uno por cliente.
 */
class RitmoPostSimkl(private val intervaloMs: Long = 1_000) : Interceptor {
    private val cerrojo = Any()
    private var ultimo: Long? = null

    override fun intercept(chain: Interceptor.Chain): okhttp3.Response {
        if (chain.request().method != "GET") {
            synchronized(cerrojo) {
                ultimo?.let { antes ->
                    val esperaMs = intervaloMs - (System.nanoTime() - antes) / 1_000_000
                    if (esperaMs > 0) Thread.sleep(esperaMs)
                }
                ultimo = System.nanoTime()
            }
        }
        return chain.proceed(chain.request())
    }
}
