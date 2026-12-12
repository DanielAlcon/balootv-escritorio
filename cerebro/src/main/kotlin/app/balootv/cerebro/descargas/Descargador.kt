package app.balootv.cerebro.descargas

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.coroutines.coroutineContext

/** Cómo terminó una vuelta de [Descargador.bajar]. */
sealed interface FinDescarga {
    data object Completa : FinDescarga
    /** Se pidió parar (pausa o cancelación): lo bajado se queda en el `.parte` para seguir luego. */
    data object Parada : FinDescarga
    /** No cabe: faltan [faltan] bytes (con el margen). */
    data class SinEspacio(val faltan: Long) : FinDescarga
    /** Sin red tras varios intentos: se sigue cuando vuelva. */
    data object SinConexion : FinDescarga
    data class Fallo(val causa: String) : FinDescarga
}

/**
 * Baja un vídeo del servicio (TorBox, Real-Debrid, Premiumize o AllDebrid) a [destino] por trozos y sabe seguir donde lo dejó: escribe en `<destino>.parte` y pide el
 * resto con `Range`. Los enlaces del servicio caducan (403/404/410): entonces pide uno nuevo a [renovar] y sigue. Un
 * corte de red se reintenta [intentos] veces con espera; si no vuelve, [FinDescarga.SinConexion] y el `.parte` queda.
 * Antes de empezar mira que quepa lo que falta más [margen] con [espacioLibre].
 */
class Descargador(
    http: OkHttpClient,
    private val agente: String = "BalooTV",
    private val espacioLibre: (File) -> Long = { it.usableSpace },
    private val margen: Long = 200L * 1024 * 1024,
    private val intentos: Int = 4,
    private val esperaMs: Long = 2_000,
) {
    private val http = http.newBuilder().retryOnConnectionFailure(false).build()

    /**
     * [total] es el tamaño si ya se sabe (de la resolución); si no, sale de la respuesta. [progreso] recibe lo bajado
     * y el total cada medio segundo como mucho; [seguir] se mira entre trozos (false = parar).
     */
    suspend fun bajar(
        url: String,
        destino: File,
        total: Long? = null,
        renovar: suspend () -> String? = { null },
        progreso: (Long, Long?) -> Unit = { _, _ -> },
        seguir: () -> Boolean = { true },
    ): FinDescarga = withContext(Dispatchers.IO) {
        destino.parentFile?.mkdirs()
        val parte = parte(destino)
        var actual = url
        var tamano = total
        var fallosRed = 0
        var renovaciones = 0
        while (true) {
            coroutineContext.ensureActive()
            if (!seguir()) return@withContext FinDescarga.Parada
            val hecho = if (parte.exists()) parte.length() else 0L
            if (tamano != null && hecho >= tamano) return@withContext terminar(parte, destino)
            tamano?.let { t ->
                val falta = t - hecho + margen
                val libre = espacioLibre(destino.parentFile ?: destino)
                if (libre < falta) return@withContext FinDescarga.SinEspacio(falta - libre)
            }
            val r = try {
                http.newCall(peticion(actual, hecho)).execute()
            } catch (e: IOException) {
                if (++fallosRed > intentos) return@withContext FinDescarga.SinConexion
                delay(esperaMs * fallosRed)
                continue
            }
            val fin: FinDescarga? = r.use { resp ->
                when {
                    // 416 a «desde aquí hasta el final»: ya no queda nada que pedir, el archivo está entero (el tamaño
                    // que dio el addon era mayor que el real). Sin nada bajado, no hay archivo que servir.
                    resp.code == 416 && hecho > 0 -> terminar(parte, destino)
                    resp.code == 416 -> FinDescarga.Fallo("El servicio respondió 416")
                    resp.code in CADUCADO -> {
                        val nueva = if (renovaciones++ < 2) renovar() else null
                        if (nueva == null) FinDescarga.Fallo("El servicio ya no sirve este enlace") else {
                            actual = nueva
                            null
                        }
                    }
                    resp.code == 200 || resp.code == 206 -> {
                        // El enlace sirve: las renovaciones cuentan de nuevo (una descarga larga puede caducar varias veces).
                        renovaciones = 0
                        // 200 a una petición con Range: el servidor manda el archivo entero; se empieza de cero.
                        val desde = if (resp.code == 206) hecho else 0L
                        tamano = tamano ?: totalDe(resp, desde)
                        if (desde == 0L && hecho > 0) parte.delete()
                        tamano?.let { t ->
                            val falta = t - desde + margen
                            val libre = espacioLibre(destino.parentFile ?: destino)
                            if (libre < falta) return@use FinDescarga.SinEspacio(falta - libre)
                        }
                        try {
                            if (copiar(resp, parte, desde, tamano, progreso, seguir)) {
                                fallosRed = 0
                                if (tamano == null || parte.length() >= tamano!!) terminar(parte, destino) else null
                            } else {
                                FinDescarga.Parada
                            }
                        } catch (e: IOException) {
                            if (++fallosRed > intentos) FinDescarga.SinConexion else {
                                delay(esperaMs * fallosRed)
                                null
                            }
                        }
                    }
                    else -> FinDescarga.Fallo("El servicio respondió ${resp.code}")
                }
            }
            if (fin != null) return@withContext fin
        }
        @Suppress("UNREACHABLE_CODE")
        FinDescarga.Fallo("")
    }

    /** Copia el cuerpo al final de [parte]. false si [seguir] pidió parar. */
    private suspend fun copiar(
        r: Response,
        parte: File,
        desde: Long,
        tamano: Long?,
        progreso: (Long, Long?) -> Unit,
        seguir: () -> Boolean,
    ): Boolean {
        val cuerpo = r.body ?: throw IOException("Sin cuerpo")
        var bajados = desde
        var ultimo = 0L
        FileOutputStream(parte, desde > 0).use { salida ->
            cuerpo.byteStream().use { entrada ->
                val buf = ByteArray(TROZO)
                while (true) {
                    coroutineContext.ensureActive()
                    if (!seguir()) return false
                    val n = entrada.read(buf)
                    if (n < 0) break
                    salida.write(buf, 0, n)
                    bajados += n
                    val ahora = System.currentTimeMillis()
                    if (ahora - ultimo >= 500) {
                        ultimo = ahora
                        progreso(bajados, tamano)
                    }
                }
            }
        }
        progreso(bajados, tamano)
        // El servidor cerró antes de tiempo: es un corte, se sigue desde ahí.
        if (tamano != null && bajados < tamano) throw IOException("Cortado en $bajados de $tamano")
        return true
    }

    private fun terminar(parte: File, destino: File): FinDescarga {
        destino.delete()
        return if (parte.renameTo(destino)) FinDescarga.Completa else FinDescarga.Fallo("No se pudo guardar el archivo")
    }

    private fun peticion(url: String, desde: Long): Request = Request.Builder()
        .url(url)
        .header("User-Agent", agente)
        .apply { if (desde > 0) header("Range", "bytes=$desde-") }
        .build()

    companion object {
        private const val TROZO = 256 * 1024
        private val CADUCADO = setOf(403, 404, 410)

        fun parte(destino: File) = File(destino.path + ".parte")

        /** El tamaño entero: de `Content-Range` (…/total) o, si no, lo que falta más lo que ya había. */
        fun totalDe(r: Response, desde: Long): Long? =
            r.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                ?: r.body?.contentLength()?.takeIf { it >= 0 }?.plus(desde)
    }
}
