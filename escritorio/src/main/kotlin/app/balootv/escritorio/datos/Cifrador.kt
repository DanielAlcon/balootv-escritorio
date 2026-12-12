package app.balootv.escritorio.datos

import com.sun.jna.platform.win32.Crypt32Util

/** Cifra y descifra lo que no puede quedar en claro en el disco (clave del servicio, fuentes, sesión de Trakt). */
interface Cifrador {
    fun cifrar(datos: ByteArray): ByteArray
    fun descifrar(datos: ByteArray): ByteArray
}

/**
 * DPAPI de Windows: solo el mismo usuario de Windows, en este PC, puede descifrar (como el Keystore del móvil). La
 * entropía añade una segunda llave propia del programa: otro programa del mismo usuario no lo descifra sin saberla.
 */
class CifradorDpapi : Cifrador {
    override fun cifrar(datos: ByteArray): ByteArray =
        Crypt32Util.cryptProtectData(datos, ENTROPIA, 0, "BalooTV", null)

    override fun descifrar(datos: ByteArray): ByteArray =
        Crypt32Util.cryptUnprotectData(datos, ENTROPIA, 0, null)

    private companion object {
        val ENTROPIA = "BalooTV-escritorio".toByteArray()
    }
}
