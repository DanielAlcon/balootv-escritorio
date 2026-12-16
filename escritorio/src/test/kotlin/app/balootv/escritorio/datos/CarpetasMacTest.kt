package app.balootv.escritorio.datos

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CarpetasMacTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun enMacVaEnApplicationSupport() {
        val usuario = tmp.root.absolutePath
        assertEquals(File(usuario, "Library/Application Support/BalooTV"), Carpetas.datos(false, null, usuario, mac = true))
        assertEquals(File(usuario, "Library/Application Support/BalooTV-dev"), Carpetas.datos(true, null, usuario, mac = true))
    }

    @Test
    fun enWindowsSigueEnAppData() {
        val appData = tmp.newFolder("Roaming").absolutePath
        assertEquals(File(appData, "BalooTV"), Carpetas.datos(false, appData, tmp.root.absolutePath, mac = false))
    }
}
