package app.balootv.escritorio.reproductor

import app.balootv.escritorio.Plataforma
import com.sun.jna.Pointer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Lo que se ve del reproductor en cada momento. */
data class EstadoMpv(
    val posicionS: Double = 0.0,
    val duracionS: Double = 0.0,
    val pausa: Boolean = false,
    /** Esperando a tener imagen (al abrir o al saltar). */
    val cargando: Boolean = true,
    /** Lo que lleva en el búfer por delante, en segundos. */
    val bufer: Double = 0.0,
    val pistas: List<PistaMpv> = emptyList(),
    val volumen: Double = 100.0,
    val fin: Fin? = null,
)

sealed interface Fin {
    data object Terminado : Fin
    data class Error(val causa: String, val antesDeEmpezar: Boolean) : Fin
}

/**
 * Un reproductor mpv pintando en la ventana nativa [ventana] (el HWND de un `Canvas`). En macOS [ventana] es 0: mpv pinta
 * con su API de render en la capa del puente del vídeo (VentanaVideo.adjuntarVideo con [manejador]). Las órdenes son
 * asíncronas para no parar nunca la interfaz; el estado llega por [estado] desde un hilo que espera los eventos de mpv.
 */
class MotorMpv(ventana: Long, private val lib: LibMpv = LibMpv.cargar()) : AutoCloseable {
    private val ctx: Pointer = lib.mpv_create() ?: error("No se pudo crear mpv")
    private val _estado = MutableStateFlow(EstadoMpv())
    val estado: StateFlow<EstadoMpv> = _estado.asStateFlow()

    /** El `mpv_handle`, para el puente del vídeo de macOS. */
    val manejador: Long get() = Pointer.nativeValue(ctx)

    @Volatile private var cerrado = false
    @Volatile private var empezado = false
    private val hilo: Thread

    init {
        if (ventana != 0L) opcion("wid", ventana.toString())
        // Decodificación por hardware cuando se puede (HEVC y 4K sin tirones) y la salida moderna de mpv; en macOS, la
        // de la API de render (libmpv), que pinta en la capa del puente.
        opcion("vo", if (Plataforma.esMac) "libmpv" else "gpu-next")
        opcion("hwdec", "auto-safe")
        opcion("keep-open", "yes")
        opcion("idle", "yes")
        opcion("osc", "no")
        opcion("osd-level", "0")
        opcion("input-default-bindings", "no")
        opcion("input-vo-keyboard", "no")
        opcion("input-cursor", "no")
        opcion("cursor-autohide", "no")
        opcion("terminal", "no")
        // Castellano primero si mpv tiene que elegir antes que BalooTV (luego manda EleccionPistas).
        opcion("alang", "spa,es,esp,cas,eng,en")
        opcion("slang", "spa,es,esp,cas")
        opcion("sub-auto", "no")
        opcion("cache", "yes")
        opcion("demuxer-max-bytes", "400MiB")
        opcion("demuxer-readahead-secs", "60")
        opcion("network-timeout", "30")
        opcion("user-agent", "BalooTV")
        opcion("sub-font", "Inter")
        opcion("sub-font-size", "44")
        opcion("sub-border-size", "2.5")
        opcion("sub-shadow-offset", "1")
        check(lib.mpv_initialize(ctx) >= 0) { "No se pudo iniciar mpv" }
        listOf("time-pos", "duration", "demuxer-cache-duration", "volume").forEachIndexed { i, p ->
            lib.mpv_observe_property(ctx, i + 1L, p, LibMpv.FORMATO_DOUBLE)
        }
        listOf("pause", "paused-for-cache", "seeking", "eof-reached").forEachIndexed { i, p ->
            lib.mpv_observe_property(ctx, i + 10L, p, LibMpv.FORMATO_FLAG)
        }
        // Sin datos: solo avisa de que cambió (pista elegida, subtítulos añadidos) y se vuelven a leer.
        lib.mpv_observe_property(ctx, 20L, "track-list", 0)
        hilo = Thread(::bucle, "mpv-eventos").apply { isDaemon = true; start() }
    }

    /** Abre [url] desde [inicio] (lo que entiende mpv: segundos «754.2» o porcentaje «37.5%»; null, el principio). */
    fun abrir(url: String, inicio: String? = null) {
        empezado = false
        _estado.update { it.copy(cargando = true, fin = null, posicionS = 0.0, duracionS = 0.0, pistas = emptyList()) }
        if (inicio != null) orden("loadfile", url, "replace", "-1", "start=$inicio") else orden("loadfile", url, "replace")
    }

    fun pausar(pausa: Boolean) = propiedad("pause", if (pausa) "yes" else "no")
    fun alternarPausa() = orden("cycle", "pause")
    fun saltarA(segundos: Double) = orden("seek", segundos.coerceAtLeast(0.0).toString(), "absolute+keyframes")
    fun saltar(segundos: Double) = orden("seek", segundos.toString(), "relative+keyframes")
    fun volumen(v: Double) = propiedad("volume", v.coerceIn(0.0, 130.0).toString())
    fun audio(id: Int) = propiedad("aid", id.toString())
    fun subtitulos(id: Int?) = propiedad("sid", id?.toString() ?: "no")
    /** Los subtítulos a mano: [ms] positivo, más tarde; negativo, antes. Vale para todas las pistas de subtítulos. */
    fun desfaseSubtitulos(ms: Long) = propiedad("sub-delay", (ms / 1000.0).toString())
    /** Cómo llena la imagen la ventana: `panscan` y `keepaspect`, que mpv conserva de un vídeo al siguiente. */
    fun imagen(a: app.balootv.cerebro.reproduccion.AjusteImagen) = a.propiedadesMpv.forEach { (n, v) -> propiedad(n, v) }
    /** Subtítulos de fuera: [poner] los elige ya; si no, quedan en la lista para elegirlos en el panel. */
    fun anadirSubtitulos(url: String, titulo: String, idioma: String, poner: Boolean) =
        orden("sub-add", url, if (poner) "select" else "auto", titulo, idioma)
    fun parar() {
        empezado = false
        _estado.update { EstadoMpv(volumen = it.volumen) }
        orden("stop")
    }

    private fun opcion(n: String, v: String) {
        lib.mpv_set_option_string(ctx, n, v)
    }

    private fun propiedad(n: String, v: String) {
        if (!cerrado) lib.mpv_set_property_string(ctx, n, v)
    }

    private fun orden(vararg args: String) {
        if (!cerrado) lib.mpv_command_async(ctx, 0, arrayOf(*args, null))
    }

    /** Una propiedad de mpv en texto (para diagnosticar: `hwdec-current`, `frame-drop-count`…). */
    fun leer(n: String): String? {
        if (cerrado) return null
        val p = lib.mpv_get_property_string(ctx, n) ?: return null
        return try {
            p.getString(0, "UTF-8")
        } finally {
            lib.mpv_free(p)
        }
    }

    /** Las pistas de ahora, leídas de `track-list`. */
    fun pistas(): List<PistaMpv> {
        val n = leer("track-list/count")?.toIntOrNull() ?: return emptyList()
        return (0 until n).mapNotNull { i ->
            fun c(campo: String) = leer("track-list/$i/$campo")
            PistaMpv(
                id = c("id")?.toIntOrNull() ?: return@mapNotNull null,
                tipo = c("type").orEmpty(),
                idioma = c("lang"),
                titulo = c("title"),
                codec = c("codec"),
                canales = c("demux-channel-count")?.toIntOrNull(),
                porDefecto = c("default") == "yes",
                forzada = c("forced") == "yes",
                externa = c("external") == "yes",
                elegida = c("selected") == "yes",
            )
        }
    }

    private fun bucle() {
        while (!cerrado) {
            val ev = lib.mpv_wait_event(ctx, 0.5)
            val id = ev.getInt(0)
            if (cerrado) break
            when (id) {
                LibMpv.EV_SHUTDOWN -> return
                LibMpv.EV_FILE_LOADED -> _estado.update { it.copy(pistas = pistas()) }
                LibMpv.EV_PLAYBACK_RESTART -> {
                    empezado = true
                    _estado.update { it.copy(cargando = false) }
                }
                LibMpv.EV_END_FILE -> {
                    val datos = ev.getPointer(16)
                    val razon = datos?.getInt(0) ?: -1
                    val error = datos?.getInt(4) ?: 0
                    when (razon) {
                        LibMpv.FIN_EOF -> _estado.update { it.copy(fin = Fin.Terminado) }
                        LibMpv.FIN_ERROR -> _estado.update {
                            it.copy(fin = Fin.Error(lib.mpv_error_string(error), antesDeEmpezar = !empezado), cargando = false)
                        }
                    }
                }
                LibMpv.EV_PROPERTY_CHANGE -> cambio(ev.getPointer(16))
            }
        }
    }

    private fun cambio(p: Pointer?) {
        p ?: return
        val nombre = p.getPointer(0)?.getString(0, "UTF-8") ?: return
        val formato = p.getInt(8)
        if (nombre == "track-list") {
            _estado.update { it.copy(pistas = pistas()) }
            return
        }
        val datos = p.getPointer(16)
        if (datos == null || formato == 0) return
        when (formato) {
            LibMpv.FORMATO_DOUBLE -> {
                val v = datos.getDouble(0)
                _estado.update {
                    when (nombre) {
                        "time-pos" -> it.copy(posicionS = v)
                        "duration" -> it.copy(duracionS = v)
                        "demuxer-cache-duration" -> it.copy(bufer = v)
                        "volume" -> it.copy(volumen = v)
                        else -> it
                    }
                }
            }
            LibMpv.FORMATO_FLAG -> {
                val v = datos.getInt(0) != 0
                _estado.update {
                    when (nombre) {
                        "pause" -> it.copy(pausa = v)
                        "paused-for-cache", "seeking" -> if (empezado) it.copy(cargando = v) else it
                        "eof-reached" -> if (v) it.copy(fin = Fin.Terminado) else it
                        else -> it
                    }
                }
            }
        }
    }

    override fun close() {
        if (cerrado) return
        cerrado = true
        lib.mpv_wakeup(ctx)
        hilo.join(2000)
        lib.mpv_terminate_destroy(ctx)
    }
}
