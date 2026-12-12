package app.balootv.escritorio.trakt

import app.balootv.escritorio.datos.AlmacenCifrado
import app.balootv.escritorio.datos.Lectura
import app.balootv.escritorio.datos.Secretos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.Duration
import java.time.Instant

/** La sesión de Trakt de este PC, cifrada con DPAPI en `trakt.dat`. Nunca se escribe en el registro ni en un error. */
@Serializable
data class SesionTrakt(
    val accessToken: String,
    val refreshToken: String,
    val caducaEnS: Long,
    val usuario: String,
    /** Trakt rechazó renovarla: hay que volver a vincular. */
    val caducada: Boolean = false,
) {
    val caducaEn: Instant get() = Instant.ofEpochSecond(caducaEnS)
    override fun toString() = "SesionTrakt(usuario=$usuario, caducada=$caducada)"
}

/** Guarda la sesión de Trakt cifrada. [sesion] cambia al vincular, renovar o desvincular. */
class AlmacenSesion(private val almacen: AlmacenCifrado) {
    private val json = Json { ignoreUnknownKeys = true }
    private val _sesion = MutableStateFlow(
        almacen.texto(Secretos.TRAKT)?.let { runCatching { json.decodeFromString(SesionTrakt.serializer(), it) }.getOrNull() },
    )
    val sesion: StateFlow<SesionTrakt?> = _sesion.asStateFlow()

    /** Si `trakt.dat` no se pudo descifrar (otro usuario de Windows, fichero dañado). */
    val danada: Boolean get() = almacen.leer(Secretos.TRAKT) == Lectura.Danado

    fun guardar(s: SesionTrakt) {
        almacen.guardar(Secretos.TRAKT, json.encodeToString(SesionTrakt.serializer(), s))
        _sesion.value = s
    }

    fun marcarCaducada() { _sesion.value?.let { guardar(it.copy(caducada = true)) } }

    fun borrar() {
        almacen.borrar(Secretos.TRAKT)
        _sesion.value = null
    }
}

/**
 * Trakt admite una escritura (`POST`, `PUT`, `DELETE`) por segundo: cada una sale como pronto [intervaloMs] después de
 * la anterior (el hilo de OkHttp espera). Los `GET` pasan sin esperar. Copia de la del móvil.
 */
class RitmoEscrituras(private val intervaloMs: Long = 1_000) : Interceptor {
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

/** Lo que contestó Trakt. 420 es el límite de la cuenta (no un fallo que se reintenta). */
class RespuestaTrakt(val codigo: Int, val cuerpo: String?, val cabeceras: Headers) {
    val bien: Boolean get() = codigo in 200..299
    val limite: Boolean get() = codigo == 420
    val paginas: Int? get() = cabeceras["X-Pagination-Page-Count"]?.toIntOrNull()
}

@Serializable
private data class TokenTrakt(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresIn: Long,
    @SerialName("created_at") val createdAt: Long,
)

/**
 * La API de Trakt con la app de la tele (mismo `client_id`, sin secreto). Cabeceras de siempre; con sesión,
 * `Authorization: Bearer`. Si el token caduca en menos de 5 minutos se renueva antes de pedir, y ante un 401 se renueva
 * **una vez** (aunque fallen varias a la vez) y se repite. Si Trakt rechaza la renovación, la sesión queda caducada.
 * null en las respuestas: sin red.
 */
class ClienteTrakt(
    http: OkHttpClient,
    private val clientId: String,
    val sesion: AlmacenSesion,
    private val base: String = "https://api.trakt.tv",
    private val ahora: () -> Instant = Instant::now,
    ritmo: Interceptor = RitmoEscrituras(),
) {
    private val http = http.newBuilder()
        .addInterceptor { c ->
            c.proceed(
                c.request().newBuilder()
                    .header("trakt-api-version", "2")
                    .header("trakt-api-key", clientId)
                    .header("Content-Type", "application/json")
                    .build(),
            )
        }
        .addInterceptor(ritmo)
        .build()
    private val json = Json { ignoreUnknownKeys = true }
    private val renovando = Mutex()

    val conCuenta: Boolean get() = sesion.sesion.value?.let { !it.caducada } == true

    suspend fun get(ruta: String, parametros: Map<String, String> = emptyMap(), conSesion: Boolean = true): RespuestaTrakt? =
        pedir("GET", ruta, parametros, null, conSesion)

    suspend fun post(ruta: String, cuerpo: String, conSesion: Boolean = true): RespuestaTrakt? =
        pedir("POST", ruta, emptyMap(), cuerpo, conSesion)

    suspend fun delete(ruta: String): RespuestaTrakt? = pedir("DELETE", ruta, emptyMap(), null, true)

    private suspend fun pedir(metodo: String, ruta: String, parametros: Map<String, String>, cuerpo: String?, conSesion: Boolean): RespuestaTrakt? {
        val token = if (conSesion) tokenParaPedir() ?: return RespuestaTrakt(401, null, Headers.headersOf()) else null
        val primera = llamar(metodo, ruta, parametros, cuerpo, token) ?: return null
        if (primera.codigo != 401 || token == null) return primera
        val nuevo = tokenTrasRechazo(token) ?: return primera
        return llamar(metodo, ruta, parametros, cuerpo, nuevo)
    }

    private suspend fun llamar(metodo: String, ruta: String, parametros: Map<String, String>, cuerpo: String?, token: String?): RespuestaTrakt? =
        withContext(Dispatchers.IO) {
            val url = "$base/$ruta".toHttpUrl().newBuilder().apply { parametros.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
            val peticion = Request.Builder().url(url)
                .method(metodo, cuerpo?.toRequestBody(JSON_TIPO) ?: if (metodo == "POST") "".toRequestBody(JSON_TIPO) else null)
                .apply { if (token != null) header("Authorization", "Bearer $token") }
                .build()
            try {
                http.newCall(peticion).execute().use { r -> RespuestaTrakt(r.code, r.body?.string(), r.headers) }
            } catch (_: IOException) {
                null
            }
        }

    private suspend fun tokenParaPedir(): String? {
        val s = sesion.sesion.value?.takeUnless { it.caducada } ?: return null
        if (!caducaPronto(s)) return s.accessToken
        return renovando.withLock {
            val actual = sesion.sesion.value?.takeUnless { it.caducada } ?: return@withLock null
            if (caducaPronto(actual)) renovar(actual) ?: actual.accessToken else actual.accessToken
        }
    }

    private suspend fun tokenTrasRechazo(usado: String): String? = renovando.withLock {
        val actual = sesion.sesion.value ?: return@withLock null
        when {
            actual.accessToken != usado -> actual.accessToken
            actual.caducada -> null
            else -> renovar(actual)
        }
    }

    /** El token nuevo, o null. Solo un rechazo de Trakt (400, 401, 403) caduca la sesión, como en la tele. */
    private suspend fun renovar(s: SesionTrakt): String? {
        val cuerpo = """{"refresh_token":${q(s.refreshToken)},"client_id":${q(clientId)},"client_secret":"",""" +
            """"redirect_uri":"http://localhost","grant_type":"refresh_token"}"""
        val r = llamar("POST", "oauth/token", emptyMap(), cuerpo, null) ?: return null
        val token = r.cuerpo?.takeIf { r.bien }?.let { runCatching { json.decodeFromString(TokenTrakt.serializer(), it) }.getOrNull() }
        if (token == null) {
            if (r.codigo in setOf(400, 401, 403)) sesion.marcarCaducada()
            return null
        }
        // Mientras se renovaba, se pudo desvincular: no se resucita la sesión de antes.
        if (sesion.sesion.value?.refreshToken != s.refreshToken) return null
        sesion.guardar(s.copy(accessToken = token.accessToken, refreshToken = token.refreshToken, caducaEnS = token.createdAt + token.expiresIn))
        return token.accessToken
    }

    private fun caducaPronto(s: SesionTrakt) = Duration.between(ahora(), s.caducaEn) < Duration.ofMinutes(5)

    companion object {
        private val JSON_TIPO = "application/json".toMediaType()

        /** Una cadena JSON con sus comillas. */
        fun q(texto: String): String = kotlinx.serialization.json.JsonPrimitive(texto).toString()
    }
}
