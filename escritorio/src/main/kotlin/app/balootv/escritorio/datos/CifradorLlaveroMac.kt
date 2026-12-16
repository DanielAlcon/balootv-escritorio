package app.balootv.escritorio.datos

import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * macOS: AES-GCM con una llave de 256 bits guardada en el llavero del usuario (servicio «BalooTV», cuenta «clave-datos»
 * o «clave-datos-dev» en desarrollo). Como DPAPI en Windows: solo este usuario de este Mac la tiene. Cada dato cifrado
 * lleva delante su nonce de 12 bytes.
 */
class CifradorLlaveroMac(
    private val cuenta: String = if (Carpetas.esDesarrollo()) "clave-datos-dev" else "clave-datos",
    private val llavero: Llavero = LlaveroSecurity(),
) : Cifrador {
    private val llave: SecretKeySpec by lazy { SecretKeySpec(llavero.leerOCrear(SERVICIO, cuenta), "AES") }
    private val azar = SecureRandom()

    override fun cifrar(datos: ByteArray): ByteArray {
        val nonce = ByteArray(NONCE).also(azar::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, llave, GCMParameterSpec(ETIQUETA_BITS, nonce))
        return nonce + c.doFinal(datos)
    }

    override fun descifrar(datos: ByteArray): ByteArray {
        require(datos.size > NONCE) { "El dato cifrado es demasiado corto." }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, llave, GCMParameterSpec(ETIQUETA_BITS, datos, 0, NONCE))
        return c.doFinal(datos, NONCE, datos.size - NONCE)
    }

    private companion object {
        const val SERVICIO = "BalooTV"
        const val NONCE = 12
        const val ETIQUETA_BITS = 128
    }
}

/** Dónde vive la llave: el llavero de macOS ([LlaveroSecurity]) o, en las pruebas, la memoria. */
interface Llavero {
    /** La llave de [servicio]/[cuenta] (32 bytes); si no la hay, la crea, la guarda y la devuelve. */
    fun leerOCrear(servicio: String, cuenta: String): ByteArray
}

/**
 * El llavero del usuario con la herramienta `security` de macOS. La llave va en hexadecimal y nunca en la línea de
 * órdenes (se le pasa por la entrada). Como la guarda y la lee `security`, macOS no vuelve a pedir permiso cuando el
 * programa se actualiza (no va firmado con un certificado de Apple). [archivo] es otro llavero (para las pruebas).
 */
class LlaveroSecurity(
    private val archivo: File? = null,
    private val herramienta: String = "/usr/bin/security",
) : Llavero {
    override fun leerOCrear(servicio: String, cuenta: String): ByteArray {
        leer(servicio, cuenta)?.let { return it }
        guardar(servicio, cuenta, ByteArray(32).also(SecureRandom()::nextBytes))
        return leer(servicio, cuenta) ?: error("No se pudo guardar la llave en el llavero de macOS.")
    }

    private fun leer(servicio: String, cuenta: String): ByteArray? {
        val orden = listOf(herramienta, "find-generic-password", "-s", servicio, "-a", cuenta, "-w") +
            listOfNotNull(archivo?.absolutePath)
        val p = ProcessBuilder(orden).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        val salida = p.inputStream.readBytes().toString(Charsets.UTF_8).trim()
        return when (val codigo = p.waitFor()) {
            0 -> deHex(salida)
            NO_ESTA -> null
            else -> error("El llavero de macOS no responde (security terminó con $codigo).")
        }
    }

    private fun guardar(servicio: String, cuenta: String, llave: ByteArray) {
        val p = ProcessBuilder(herramienta, "-i").redirectErrorStream(true).start()
        val destino = archivo?.let { " \"${it.absolutePath}\"" }.orEmpty()
        p.outputStream.bufferedWriter().use {
            it.write("add-generic-password -U -s $servicio -a $cuenta -l $servicio -w ${hex(llave)}$destino\n")
        }
        p.inputStream.readBytes()
        p.waitFor()
    }

    private companion object {
        /** `security` termina con 44 cuando no encuentra lo que se le pide. */
        const val NO_ESTA = 44

        fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }

        fun deHex(s: String): ByteArray {
            require(s.length == 64 && s.all { it in '0'..'9' || it in 'a'..'f' }) { "La llave del llavero no es válida." }
            return ByteArray(32) { i -> s.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        }
    }
}
