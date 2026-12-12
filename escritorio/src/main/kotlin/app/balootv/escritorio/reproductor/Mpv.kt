package app.balootv.escritorio.reproductor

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

        /** Dónde buscar `libmpv-2.dll`: la carpeta del programa instalado, la de desarrollo o la que se diga. */
        fun carpetas(): List<File> = listOfNotNull(
            System.getProperty("balootv.mpv.dir")?.let(::File),
            System.getProperty("compose.application.resources.dir")?.let(::File),
            System.getProperty("compose.application.resources.dir")?.let { File(it, "windows") },
            File("recursos-app/windows"),
            File("escritorio/recursos-app/windows"),
        )

        @Volatile private var cargada: LibMpv? = null

        /** Carga libmpv una vez. Lanza si no está (el programa lo dice en lugar de reproducir). */
        fun cargar(): LibMpv = cargada ?: synchronized(this) {
            cargada ?: run {
                carpetas().filter { File(it, "libmpv-2.dll").exists() }.forEach {
                    NativeLibrary.addSearchPath("libmpv-2", it.absolutePath)
                }
                Native.load("libmpv-2", LibMpv::class.java, mapOf(Library.OPTION_STRING_ENCODING to "UTF-8"))
            }.also { cargada = it }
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
