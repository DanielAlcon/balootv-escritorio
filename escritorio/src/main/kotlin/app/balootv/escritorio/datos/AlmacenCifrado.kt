package app.balootv.escritorio.datos

import java.io.File
import java.io.IOException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Lo que devuelve [AlmacenCifrado.leer]. */
sealed interface Lectura {
    data class Valor(val texto: String) : Lectura
    data object NoHay : Lectura

    /** El fichero existe pero no se puede descifrar (otro usuario, otro PC, dañado). Se deja como está. */
    data object Danado : Lectura
}

/**
 * Secretos cifrados, uno por fichero (`<nombre>.dat`) en [carpeta]. Leer nunca borra ni reescribe: un fichero que no
 * se puede descifrar se queda como está (lección de WeatherApp 015: lo que no se pudo leer no se pisa por sorpresa).
 * Guardar escribe en un temporal y lo cambia de nombre, para que un corte a mitad no deje el fichero a medias.
 */
class AlmacenCifrado(private val carpeta: File, private val cifrador: Cifrador) {

    fun leer(nombre: String): Lectura {
        val f = fichero(nombre)
        if (!f.exists()) return Lectura.NoHay
        return runCatching { Lectura.Valor(String(cifrador.descifrar(f.readBytes()), Charsets.UTF_8)) }
            .getOrElse { Lectura.Danado }
    }

    /** El texto guardado, o null si no hay o no se puede leer. */
    fun texto(nombre: String): String? = (leer(nombre) as? Lectura.Valor)?.texto

    fun guardar(nombre: String, texto: String) {
        carpeta.mkdirs()
        val tmp = File(carpeta, "$nombre.dat.tmp")
        tmp.writeBytes(cifrador.cifrar(texto.toByteArray(Charsets.UTF_8)))
        mover(tmp, fichero(nombre))
    }

    fun borrar(nombre: String) {
        fichero(nombre).delete()
    }

    private fun fichero(nombre: String): File {
        require(nombre.matches(Regex("[a-z0-9_-]+"))) { "Nombre no válido" }
        return File(carpeta, "$nombre.dat")
    }

    companion object {
        /**
         * Renombra con reemplazo; en Windows el antivirus o el indexador a veces tienen el fichero abierto un momento
         * (lección de WeatherApp 017), así que se reintenta unas veces.
         */
        fun mover(desde: File, hasta: File) {
            var ultimo: IOException? = null
            repeat(8) {
                try {
                    Files.move(desde.toPath(), hasta.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                    return
                } catch (e: FileSystemException) {
                    ultimo = e
                    Thread.sleep(40)
                }
            }
            throw ultimo ?: IOException("No se pudo guardar")
        }
    }
}

/** Nombres de lo que se guarda cifrado. */
object Secretos {
    /**
     * Antes, la clave del único servicio (el nombre viene de cuando solo había uno). Ahora
     * solo se lee para pasarla a [clave] y se borra después.
     */
    const val TORBOX = "torbox"
    /** En el formato antiguo, qué servicio era: `torbox`, `realdebrid` o `premiumize`; sin él, TorBox. Como [TORBOX]. */
    const val SERVICIO = "servicio"
    /** La clave de cada servicio: `clave_torbox`, `clave_realdebrid`, `clave_premiumize`, `clave_alldebrid`. */
    fun clave(s: app.balootv.cerebro.servicio.Servicio) = "clave_${s.id}"
    /** El orden de prioridad de los servicios: sus ids separados por comas. Si existe, ya se migró el formato antiguo. */
    const val ORDEN = "orden"
    const val FUENTES = "fuentes"
    const val TRAKT = "trakt"
    /** La sesión de SIMKL (una cuenta a la vez, Trakt o SIMKL). */
    const val SIMKL = "simkl"
}
