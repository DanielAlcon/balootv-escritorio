package app.balootv.escritorio.reproductor

import app.balootv.escritorio.Plataforma
import app.balootv.escritorio.reproductor.mac.VideoMac
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import java.io.File

/** Las funciones de libmpv que se usan (client.h). Las cadenas van en UTF-8, como pide mpv. */
@Suppress("FunctionName")
interface LibMpv : Library {
    fun mpv_create(): Pointer?
    fun mpv_initialize(ctx: Pointer): Int
    fun mpv_terminate_destroy(ctx: Pointer)
    fun mpv_set_option_string(ctx: Pointer, nombre: String, valor: String): Int
    fun mpv_set_property_string(ctx: Pointer, nombre: String, valor: String): Int
    fun mpv_get_property_string(ctx: Pointer, nombre: String): Pointer?
    fun mpv_free(p: Pointer)
    fun mpv_command_async(ctx: Pointer, userdata: Long, args: Array<String?>): Int
    fun mpv_observe_property(ctx: Pointer, userdata: Long, nombre: String, formato: Int): Int
    fun mpv_wait_event(ctx: Pointer, espera: Double): Pointer
    fun mpv_wakeup(ctx: Pointer)
    fun mpv_error_string(error: Int): String

    companion object {
        const val FORMATO_FLAG = 3
        const val FORMATO_DOUBLE = 5

        const val EV_SHUTDOWN = 1
        const val EV_END_FILE = 7
        const val EV_FILE_LOADED = 8
        const val EV_PLAYBACK_RESTART = 21
        const val EV_PROPERTY_CHANGE = 22

        const val FIN_EOF = 0
        const val FIN_ERROR = 4

        /** En macOS, libmpv; el puente del vídeo (`VideoMac.BIBLIOTECA`) va en la misma carpeta. */
        const val LIBMPV_MAC = "libmpv.2.dylib"

        /** Dónde buscar libmpv: la carpeta del programa instalado, la de desarrollo o la que se diga. */
        fun carpetas(): List<File> {
            val recursos = System.getProperty("compose.application.resources.dir")
            val sistema = if (Plataforma.esMac) "macos-${Plataforma.arquitectura}" else "windows"
            return listOfNotNull(
                System.getProperty("balootv.mpv.dir")?.let(::File),
                recursos?.let(::File),
                recursos?.let { File(it, sistema) },
                File("recursos-app/$sistema"),
                File("escritorio/recursos-app/$sistema"),
            )
        }

        @Volatile private var cargada: LibMpv? = null

        /** Carga libmpv una vez. Lanza si no está (el programa lo dice en lugar de reproducir). */
        fun cargar(): LibMpv {
            val lib = cargada ?: synchronized(this) {
                cargada ?: (if (Plataforma.esMac) cargarMac() else cargarWindows()).also { cargada = it }
            }
            // En macOS, antes de cada mpv_create: con los números del sistema en castellano, mpv no se crea.
            if (Plataforma.esMac) VideoMac.ponerNumerosC()
            return lib
        }

        private fun cargarWindows(): LibMpv {
            carpetas().filter { File(it, "libmpv-2.dll").exists() }.forEach {
                NativeLibrary.addSearchPath("libmpv-2", it.absolutePath)
            }
            return Native.load("libmpv-2", LibMpv::class.java, mapOf(Library.OPTION_STRING_ENCODING to "UTF-8"))
        }

        /** Primero el puente (que trae libmpv de su carpeta) y después libmpv por su ruta: es la misma. */
        private fun cargarMac(): LibMpv {
            val carpeta = carpetas().firstOrNull { File(it, LIBMPV_MAC).isFile && File(it, VideoMac.BIBLIOTECA).isFile }
                ?: error("No está libmpv para macOS (ejecuta scripts/mpv-macos.sh).")
            VideoMac.cargar(carpeta)
            return Native.load(File(carpeta, LIBMPV_MAC).absolutePath, LibMpv::class.java, mapOf(Library.OPTION_STRING_ENCODING to "UTF-8"))
        }
    }
}

/** Una pista del vídeo tal como la cuenta mpv (`track-list/N/...`). */
data class PistaMpv(
    val id: Int,
    val tipo: String,
    val idioma: String?,
    val titulo: String?,
    val codec: String?,
    val canales: Int?,
    val porDefecto: Boolean,
    val forzada: Boolean,
    val externa: Boolean,
    val elegida: Boolean,
)
