package app.balootv.escritorio.datos

import app.balootv.escritorio.Plataforma
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CifradorLlaveroMacTest {
    /** Un llavero en memoria: la llave se crea la primera vez y después es siempre la misma. */
    private class LlaveroEnMemoria : Llavero {
        val llaves = mutableMapOf<String, ByteArray>()
        override fun leerOCrear(servicio: String, cuenta: String): ByteArray =
            llaves.getOrPut("$servicio/$cuenta") { ByteArray(32) { it.toByte() } }
    }

    private var carpeta: File? = null

    @After
    fun borrarLlavero() {
        val c = carpeta ?: return
        ProcessBuilder("/usr/bin/security", "delete-keychain", File(c, "prueba.keychain-db").absolutePath).start().waitFor()
        c.deleteRecursively()
    }

    @Test
    fun cifraYDescifra() {
        val cifrador = CifradorLlaveroMac("prueba", LlaveroEnMemoria())
        val texto = "clave del servicio: ñandú 1234".toByteArray()
        val cifrado = cifrador.cifrar(texto)
        assertFalse(cifrado.contentEquals(texto))
        assertArrayEquals(texto, cifrador.descifrar(cifrado))
    }

    @Test
    fun cadaVezConOtroNonce() {
        val cifrador = CifradorLlaveroMac("prueba", LlaveroEnMemoria())
        val texto = "lo mismo".toByteArray()
        assertFalse(cifrador.cifrar(texto).contentEquals(cifrador.cifrar(texto)))
    }

    @Test(expected = Exception::class)
    fun otraLlaveNoDescifra() {
        val cifrado = CifradorLlaveroMac("una", LlaveroEnMemoria()).cifrar("secreto".toByteArray())
        val otro = object : Llavero {
            override fun leerOCrear(servicio: String, cuenta: String) = ByteArray(32) { 7 }
        }
        CifradorLlaveroMac("una", otro).descifrar(cifrado)
    }

    /** Con la herramienta `security` de verdad, en un llavero de prueba (nunca en el del usuario). */
    @Test
    fun conElLlaveroDeMacOS() {
        assumeTrue(Plataforma.esMac)
        val c = Files.createTempDirectory("balootv-llavero").toFile().also { carpeta = it }
        val archivo = File(c, "prueba.keychain-db")
        assertEquals(0, ProcessBuilder("/usr/bin/security", "create-keychain", "-p", "prueba", archivo.absolutePath).start().waitFor())
        assertEquals(0, ProcessBuilder("/usr/bin/security", "unlock-keychain", "-p", "prueba", archivo.absolutePath).start().waitFor())
        val primera = LlaveroSecurity(archivo).leerOCrear("BalooTV-prueba", "clave-datos")
        val segunda = LlaveroSecurity(archivo).leerOCrear("BalooTV-prueba", "clave-datos")
        assertEquals(32, primera.size)
        assertArrayEquals(primera, segunda)
        val cifrador = CifradorLlaveroMac("clave-datos", LlaveroSecurity(archivo))
        assertArrayEquals("hola".toByteArray(), cifrador.descifrar(cifrador.cifrar("hola".toByteArray())))
    }
}
