package app.balootv.cerebro.servicio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset

/**
 * Estado de la cuenta del servicio para Ajustes. No se avisa antes de que caduque (TorBox se renueva solo;
 * Real-Debrid y Premiumize se pagan por días): solo se dice «caducada» si de verdad ha pasado la fecha.
 */
sealed interface EstadoServicio {
    data object Funciona : EstadoServicio
    data object Caducada : EstadoServicio
    /** El servicio no reconoce la clave (mal copiada, o la cuenta la cambió). */
    data object ClaveMala : EstadoServicio
    data object SinConexion : EstadoServicio
}

object Caducidad {
    /** [expiraIso]: la fecha en ISO 8601 (`premium_expires_at` de TorBox, `expiration` de Real-Debrid). */
    fun estado(expiraIso: String?, hoy: LocalDate): EstadoServicio {
        val caduca = expiraIso?.takeIf { it.isNotBlank() }
            ?.let { runCatching { OffsetDateTime.parse(it).withOffsetSameInstant(ZoneOffset.UTC).toLocalDate() }.getOrNull() }
            ?: return EstadoServicio.SinConexion
        return segun(caduca, hoy)
    }

    /** [segundos]: `premium_until` de Premiumize (Unix); null es una cuenta gratis, sin nada que reproducir. */
    fun estado(segundos: Long?, hoy: LocalDate): EstadoServicio {
        if (segundos == null || segundos <= 0) return EstadoServicio.Caducada
        return segun(Instant.ofEpochSecond(segundos).atOffset(ZoneOffset.UTC).toLocalDate(), hoy)
    }

    private fun segun(caduca: LocalDate, hoy: LocalDate) =
        if (caduca.isBefore(hoy)) EstadoServicio.Caducada else EstadoServicio.Funciona
}

/**
 * Lee la cuenta del servicio: TorBox `/v1/api/user/me`, Real-Debrid `/rest/1.0/user` (las dos con Bearer),
 * Premiumize `/api/account/info?apikey=` (responde 200 también con la clave mala: el error va en `status`),
 * AllDebrid `/v4/user` con Bearer (lo mismo: 200 y `status`). Va con
 * agente de usuario propio (TorBox rechaza las peticiones sin él). Cualquier fallo de red es «Sin conexión»: Ajustes
 * nunca se rompe por el servicio. [base] solo cambia en las pruebas.
 */
class CuentaServicio(
    private val http: OkHttpClient,
    private val agente: String = "BalooTV",
    private val base: String? = null,
) {
    suspend fun estado(enUso: ClaveEnUso, hoy: LocalDate = LocalDate.now()): EstadoServicio = withContext(Dispatchers.IO) {
        val clave = enUso.clave.trim()
        if (clave.isEmpty()) return@withContext EstadoServicio.ClaveMala
        runCatching {
            val (camino, raiz) = when (enUso.servicio) {
                Servicio.TORBOX -> "v1/api/user/me" to "https://api.torbox.app"
                Servicio.REAL_DEBRID -> "rest/1.0/user" to "https://api.real-debrid.com"
                Servicio.PREMIUMIZE -> "api/account/info" to "https://www.premiumize.me"
                Servicio.ALLDEBRID -> "v4/user" to "https://api.alldebrid.com"
            }
            val url = (base ?: raiz).toHttpUrl().newBuilder().addPathSegments(camino).apply {
                if (enUso.servicio == Servicio.PREMIUMIZE) addQueryParameter("apikey", clave)
            }.build()
            val peticion = Request.Builder().url(url)
                .apply { if (enUso.servicio != Servicio.PREMIUMIZE) header("Authorization", "Bearer $clave") }
                .header("User-Agent", agente)
                .build()
            http.newCall(peticion).execute().use { r ->
                val cuerpo = r.body?.string()
                if (enUso.servicio == Servicio.ALLDEBRID) return@use alldebrid(r.code, cuerpo, hoy)
                when {
                    r.code == 401 -> EstadoServicio.ClaveMala
                    // TorBox: 403 es la clave mala (como siempre); Real-Debrid: una cuenta bloqueada.
                    r.code == 403 -> if (enUso.servicio == Servicio.REAL_DEBRID) EstadoServicio.Caducada else EstadoServicio.ClaveMala
                    !r.isSuccessful || cuerpo == null -> EstadoServicio.SinConexion
                    else -> leer(enUso.servicio, Json.parseToJsonElement(cuerpo) as JsonObject, hoy)
                }
            }
        }.getOrDefault(EstadoServicio.SinConexion)
    }

    private fun leer(servicio: Servicio, json: JsonObject, hoy: LocalDate): EstadoServicio = when (servicio) {
        Servicio.TORBOX -> Caducidad.estado((json["data"] as? JsonObject)?.texto("premium_expires_at"), hoy)
        Servicio.REAL_DEBRID ->
            if (json.texto("type") != "premium") EstadoServicio.Caducada else Caducidad.estado(json.texto("expiration"), hoy)
        Servicio.PREMIUMIZE ->
            if (json.texto("status") != "success") EstadoServicio.ClaveMala
            else Caducidad.estado((json["premium_until"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull, hoy)
        Servicio.ALLDEBRID -> {
            val usuario = ((json["data"] as? JsonObject)?.get("user") as? JsonObject)
            when {
                usuario == null -> EstadoServicio.SinConexion
                (usuario["isPremium"] as? JsonPrimitive)?.booleanOrNull != true -> EstadoServicio.Caducada
                // Con `isPremium` manda la fecha solo si es una fecha de verdad: sin ella (o a 0) no se rechaza una clave buena.
                else -> (usuario["premiumUntil"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull?.takeIf { it > 0 }
                    ?.let { Caducidad.estado(it, hoy) } ?: EstadoServicio.Funciona
            }
        }
    }

    /**
     * AllDebrid decide por el cuerpo: el rechazo real llega con 200 y `"status":"error"` (la documentación dice 4xx;
     * se aceptan los dos). Los `AUTH_…` son la clave; 429 y 5xx, el límite o una caída, nunca «clave mala».
     */
    private fun alldebrid(codigo: Int, cuerpo: String?, hoy: LocalDate): EstadoServicio {
        if (codigo == 429 || codigo >= 500) return EstadoServicio.SinConexion
        val json = cuerpo?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
            ?: return if (codigo == 401 || codigo == 403) EstadoServicio.ClaveMala else EstadoServicio.SinConexion
        if (json.texto("status") != "success") {
            val error = (json["error"] as? JsonObject)?.texto("code").orEmpty()
            return if (error.startsWith("AUTH_") || codigo == 401 || codigo == 403) EstadoServicio.ClaveMala else EstadoServicio.SinConexion
        }
        return leer(Servicio.ALLDEBRID, json, hoy)
    }

    private fun JsonObject.texto(campo: String): String? = (get(campo) as? JsonPrimitive)?.contentOrNull
}
