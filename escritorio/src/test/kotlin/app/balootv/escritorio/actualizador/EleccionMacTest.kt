package app.balootv.escritorio.actualizador

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EleccionMacTest {
    private val msi = Fichero("BalooTV-escritorio.msi", "https://ejemplo.invalid/windows.msi", 1)
    private val intel = Fichero("BalooTV-escritorio-macos-x64.dmg", "https://ejemplo.invalid/intel.dmg", 2)
    private val appleSilicon = Fichero("BalooTV-escritorio-macos-arm64.dmg", "https://ejemplo.invalid/arm.dmg", 3)

    private fun publicacion(vararg ficheros: Fichero) = Publicacion(etiqueta = "v9.9.9", ficheros = ficheros.toList())

    @Test
    fun eligeElDmgDeIntel() {
        val a = EleccionPublicacion.elegir(publicacion(msi, intel, appleSilicon), "1.0.9", nombre = EleccionPublicacion.nombreDmg("x64"))
        assertEquals(intel, a?.instalador)
    }

    @Test
    fun eligeElDmgDeAppleSilicon() {
        val a = EleccionPublicacion.elegir(publicacion(msi, intel, appleSilicon), "1.0.9", nombre = EleccionPublicacion.nombreDmg("arm64"))
        assertEquals(appleSilicon, a?.instalador)
    }

    @Test
    fun windowsSigueConElMsi() {
        val a = EleccionPublicacion.elegir(publicacion(msi, intel, appleSilicon), "1.0.9", nombre = EleccionPublicacion.NOMBRE_MSI)
        assertEquals(msi, a?.instalador)
    }

    @Test
    fun sinDmgNoSeOfreceNada() {
        assertNull(EleccionPublicacion.elegir(publicacion(msi), "1.0.9", nombre = EleccionPublicacion.nombreDmg("x64")))
    }
}
