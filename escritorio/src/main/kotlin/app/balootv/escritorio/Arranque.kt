package app.balootv.escritorio

import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Lo que va antes de abrir la ventana y lo que pasa si no se abre. Un fallo al arrancar salía en Windows como «Failed
 * to launch JVM», sin causa: el lanzador del `.msi` lo dice de cualquier excepción que se escapa de `main`. Ahora se
 * guarda el detalle en `arranque.log` y se avisa en castellano de qué ha pasado y dónde está ese fichero.
 */
object Arranque {

    /** La ventana ya se ha abierto: un fallo de después no es «no ha podido arrancar». */
    @Volatile var ventanaAbierta = false

    /**
     * JNA (claves cifradas, barra oscura, mpv) carga su biblioteca de la carpeta del programa, donde la pone el `.msi`,
     * en vez de sacarla a la carpeta temporal: si esa carpeta no existe, no se puede escribir o el antivirus no deja
     * cargar bibliotecas de ahí, el programa se quedaba sin guardar la clave ni reproducir.
     */
    fun prepararJna(recursos: String? = System.getProperty("compose.application.resources.dir")) {
        val carpeta = recursos?.let(::File)?.takeIf { File(it, "jnidispatch.dll").isFile } ?: return
        if (System.getProperty("jna.boot.library.path") == null) System.setProperty("jna.boot.library.path", carpeta.absolutePath)
    }

    /** Dónde se guarda el detalle: la carpeta de datos del programa o, si no se puede, la del usuario. */
    fun ficheroRegistro(
        datos: () -> File = { app.balootv.escritorio.datos.Carpetas.datos() },
        usuario: String = System.getProperty("user.home").orEmpty(),
    ): File {
        val carpeta = runCatching { datos() }.getOrNull()?.takeIf { it.isDirectory && it.canWrite() } ?: File(usuario)
        return File(carpeta, "arranque.log")
    }

    /** Añade el fallo [t] a [fichero], con la versión, Java y Windows; devuelve si se pudo escribir. */
    fun registrar(t: Throwable, fichero: File, ahora: LocalDateTime = LocalDateTime.now()): Boolean = runCatching {
        val traza = StringWriter().also { t.printStackTrace(PrintWriter(it)) }.toString()
        val texto = buildString {
            appendLine("== ${ahora.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)} · BalooTV ${Construccion.VERSION}")
            appendLine("Windows: ${System.getProperty("os.name")} ${System.getProperty("os.version")} (${System.getProperty("os.arch")})")
            appendLine("Java: ${System.getProperty("java.version")} · memoria máxima: ${Runtime.getRuntime().maxMemory() / (1024 * 1024)} MB")
            appendLine(traza)
        }
        fichero.parentFile?.mkdirs()
        fichero.appendText(texto, Charsets.UTF_8)
    }.isSuccess

    /** El aviso para quien lo ve: qué ha fallado, en una línea, y dónde está el detalle. */
    fun aviso(t: Throwable, fichero: File?, guardado: Boolean, abierta: Boolean = ventanaAbierta): String = buildString {
        appendLine(if (abierta) "BalooTV se ha cerrado por un fallo." else "BalooTV no ha podido arrancar.")
        appendLine()
        appendLine("Causa: ${causa(t)}")
        if (fichero != null && guardado) {
            appendLine()
            appendLine("El detalle está en:")
            appendLine(fichero.absolutePath)
            append("Si cuentas el fallo, ese fichero dice qué ha pasado.")
        }
    }.trim()

    /** La causa de más abajo, que es la que dice algo («UnsatisfiedLinkError: …» y no «Error en la composición»). */
    fun causa(t: Throwable): String {
        var raiz = t
        val vistos = HashSet<Throwable>()
        while (raiz.cause != null && vistos.add(raiz)) raiz = raiz.cause!!
        val nombre = raiz.javaClass.simpleName.ifBlank { raiz.javaClass.name }
        return raiz.message?.takeIf { it.isNotBlank() }?.let { "$nombre: ${it.lineSequence().first().take(300)}" } ?: nombre
    }

    /** Guarda el fallo, lo dice en una ventana (si se puede) y cierra el programa sin el «Failed to launch JVM». */
    fun fallo(t: Throwable): Nothing {
        val fichero = runCatching { ficheroRegistro() }.getOrNull()
        val guardado = fichero?.let { registrar(t, it) } ?: false
        System.err.println(aviso(t, fichero, guardado))
        t.printStackTrace()
        runCatching {
            javax.swing.JOptionPane.showMessageDialog(null, aviso(t, fichero, guardado), "BalooTV", javax.swing.JOptionPane.ERROR_MESSAGE)
        }
        kotlin.system.exitProcess(1)
    }
}
