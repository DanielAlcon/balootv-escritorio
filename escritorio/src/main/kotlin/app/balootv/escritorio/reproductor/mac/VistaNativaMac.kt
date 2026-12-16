package app.balootv.escritorio.reproductor.mac

import java.awt.Component

/**
 * La vista nativa (NSView) de la ventana de AWT donde está un componente: `peer.getPlatformWindow().getContentView()
 * .getAWTView()`, por reflexión, como NuvioDesktop. Pide los `--add-opens` de java.desktop que pone
 * escritorio/build.gradle.kts en macOS (`jvmArgsMac`). La ventana tiene que estar ya a la vista.
 */
object VistaNativaMac {
    fun de(componente: Component): Long {
        val campo = Component::class.java.getDeclaredField("peer").apply { isAccessible = true }
        val par = campo.get(componente) ?: error("La ventana aún no tiene vista nativa.")
        val ventana = invocar(par, "getPlatformWindow")
        val contenido = invocar(ventana, "getContentView")
        val puntero = (invocar(contenido, "getAWTView") as Number).toLong()
        check(puntero != 0L) { "La vista nativa de la ventana es 0." }
        return puntero
    }

    private fun invocar(objeto: Any, nombre: String): Any {
        var clase: Class<*>? = objeto.javaClass
        while (clase != null) {
            val actual: Class<*> = clase
            val metodo = runCatching { actual.getDeclaredMethod(nombre) }.getOrNull()
            if (metodo != null) {
                metodo.isAccessible = true
                return metodo.invoke(objeto) ?: error("$nombre ha devuelto null.")
            }
            clase = actual.superclass
        }
        error("No está $nombre en ${objeto.javaClass.name}.")
    }
}
