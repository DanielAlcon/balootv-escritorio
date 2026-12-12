package app.balootv.escritorio.ui.ajustes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.balootv.escritorio.Aplicacion
import app.balootv.escritorio.actualizador.Actualizacion
import app.balootv.escritorio.actualizador.Aplazamiento
import app.balootv.escritorio.actualizador.Comprobacion
import app.balootv.cerebro.ajustes.SeccionAjustes
import app.balootv.cerebro.catalogo.OpcionesAvanzadas
import app.balootv.cerebro.catalogo.TipoFila
import app.balootv.cerebro.servicio.ClaveEnUso
import app.balootv.cerebro.servicio.EstadoServicio
import app.balootv.cerebro.servicio.Servicio
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.system.exitProcess

/** En qué está la actualización: nada pedido, mirando, al día, una nueva, bajándola o un fallo. */
sealed interface EstadoActualizacion {
    data object Nada : EstadoActualizacion
    data object Mirando : EstadoActualizacion
    data object AlDia : EstadoActualizacion
    data class Nueva(val a: Actualizacion) : EstadoActualizacion
    data class Bajando(val a: Actualizacion, val fraccion: Float) : EstadoActualizacion
    data class Fallo(val causa: String) : EstadoActualizacion
}

/**
 * Ajustes y bienvenida: los servicios en orden y sus claves (nunca se enseñan: solo si funcionan), las fuentes, Trakt o
 * SIMKL y la actualización.
 * La actualización se mira sola al abrir el programa y, si hay una nueva que no se ha aplazado, sale el aviso.
 */
class EstadoAjustes(private val app: Aplicacion, private val ambito: CoroutineScope, private val salir: () -> Unit = { exitProcess(0) }) {
    /** Cómo está cada servicio puesto; falta mientras se comprueba. */
    val estados = mutableStateMapOf<Servicio, EstadoServicio>()
    /** Lo ya comprobado de cada clave: al reordenar no se vuelve a preguntar. Solo en memoria. */
    private val comprobados = mutableMapOf<ClaveEnUso, EstadoServicio>()
    /** Cómo está el primero (la bienvenida enseña uno); null mientras se comprueba. */
    val estadoServicio: EstadoServicio? get() = app.cuenta.servicios.value.primero?.servicio?.let { estados[it] }
    /** Se está comprobando una clave nueva (de todos menos TorBox) antes de guardarla. */
    var comprobando by mutableStateOf(false)
        private set
    /** Por qué no se guardó la última clave nueva, y de qué servicio era. */
    private var rechazoClave by mutableStateOf<Pair<Servicio, String>?>(null)

    /** El aviso de la última clave rechazada, si es del servicio elegido ahora. */
    val avisoClave: String? get() = rechazoClave?.takeIf { it.first == servicioElegido }?.second
    var actualizacion by mutableStateOf<EstadoActualizacion>(EstadoActualizacion.Nada)
        private set
    /** El aviso de versión nueva al abrir (no se enseña si se aplazó hace menos de tres días). */
    var aviso by mutableStateOf<Actualizacion?>(null)
        private set

    val vinculacion get() = app.vinculacion
    val vinculacionSimkl get() = app.vinculacionSimkl
    val cuenta get() = app.cuenta

    /** Mira cómo está cada servicio puesto (los ya mirados con esa clave no se vuelven a preguntar). */
    fun comprobarClave() {
        // Solo se recuerda lo que funciona: «Sin conexión», «Caducada» o «Clave no válida» se vuelven a mirar (vuelve
        // la red, se renueva la cuenta) sin tener que cerrar el programa.
        comprobados.values.removeAll { it != EstadoServicio.Funciona }
        val activos = app.cuenta.servicios.value
        fun poner() {
            estados.clear()
            activos.activos.forEach { a -> comprobados[a]?.let { estados[a.servicio] = it } }
        }
        poner()
        activos.activos.filter { it !in comprobados }.forEach { a ->
            ambito.launch {
                comprobados[a] = app.cuentaServicio.estado(a)
                if (app.cuenta.servicios.value == activos) poner()
            }
        }
    }

    /**
     * Guarda [clave] para [servicio] (nuevo, al final; ya puesto, en su sitio); vacía, lo quita. TorBox, como siempre:
     * se guarda y luego se comprueba.
     * Los demás se comprueban antes y solo se guardan si funcionan (como en la tele):
     * [alTerminar] dice si se guardó.
     */
    fun guardarClave(servicio: Servicio, clave: String, alTerminar: (Boolean) -> Unit = {}) {
        // Una sola a la vez: una segunda pulsación mientras se comprueba no hace nada.
        if (comprobando) return
        val limpia = clave.trim()
        rechazoClave = null
        if (limpia.isEmpty() || servicio == Servicio.TORBOX) {
            app.cuenta.guardarClave(servicio, limpia)
            comprobarClave()
            alTerminar(true)
            return
        }
        comprobando = true
        ambito.launch {
            val enUso = ClaveEnUso(servicio, limpia)
            val estado = app.cuentaServicio.estado(enUso)
            val rechazo = TextosFuentes.rechazo(servicio, estado)
            comprobando = false
            if (rechazo == null) comprobados[enUso] = estado
            if (rechazo != null) {
                rechazoClave = servicio to rechazo
                alTerminar(false)
            } else {
                app.cuenta.guardarClave(servicio, limpia)
                comprobarClave()
                alTerminar(true)
            }
        }
    }

    fun olvidarAviso() { rechazoClave = null }

    fun quitar(servicio: Servicio) = guardarClave(servicio, "")

    /** [servicio] un puesto arriba ([paso] = -1) o abajo (+1). */
    fun mover(servicio: Servicio, paso: Int) {
        app.cuenta.mover(servicio, paso)
        comprobarClave()
    }

    /** El servicio cuya clave se está pegando en Ajustes › Servicios (uno a la vez); null si ninguno. */
    var abierto by mutableStateOf<Servicio?>(null)
        private set

    fun abrir(servicio: Servicio?) { abierto = servicio; elegido = servicio; nuevaClave = ""; rechazoClave = null }

    /** El servicio elegido en Ajustes o en la bienvenida, aún sin guardar; null = el guardado. */
    var elegido by mutableStateOf<Servicio?>(null)
        private set
    /** La clave escrita y aún no guardada (la bienvenida la guarda al pulsar «Siguiente»). */
    var nuevaClave by mutableStateOf("")
        private set
    /** El campo de la clave abierto para cambiarla. */
    var cambiandoClave by mutableStateOf(false)

    val servicioElegido: Servicio get() = elegido ?: app.cuenta.enUso.servicio

    fun elegir(servicio: Servicio) { elegido = servicio }

    fun escribirClave(texto: String) { nuevaClave = texto; rechazoClave = null }

    /** Deja el campo como estaba: sin texto, con el servicio guardado y cerrado. */
    fun cancelarClave() { nuevaClave = ""; elegido = null; cambiandoClave = false; rechazoClave = null; abierto = null }

    /** Si lo escrito da para guardarlo. */
    val claveEscritaVale: Boolean get() = nuevaClave.trim().length >= TextosFuentes.LARGO_MINIMO

    /** Guarda lo escrito para el servicio elegido; [alTerminar] dice si se guardó (y entonces se cierra el campo). */
    fun guardarClaveEscrita(alTerminar: (Boolean) -> Unit = {}) {
        if (!claveEscritaVale || comprobando) return alTerminar(false)
        val escrita = nuevaClave
        guardarClave(servicioElegido, escrita) { ok ->
            // Si mientras se comprobaba se escribió otra cosa, no se borra.
            if (ok && nuevaClave == escrita) cancelarClave()
            alTerminar(ok)
        }
    }

    fun guardarFuentes(texto: String) = app.cuenta.guardarFuentes(texto)

    /** Las fuentes tal y como se guardaron, para cambiarlas (solo se enseñan si se pide). */
    fun textoFuentes(): String = app.cuenta.fuentes.value.joinToString("\n")

    fun buscarActualizacion(alAbrir: Boolean = false) {
        if (actualizacion is EstadoActualizacion.Mirando || actualizacion is EstadoActualizacion.Bajando) return
        if (!alAbrir) actualizacion = EstadoActualizacion.Mirando
        ambito.launch {
            val r = app.actualizador.comprobar()
            if (alAbrir) {
                val a = (r as? Comprobacion.Nueva)?.actualizacion ?: return@launch
                val g = app.ajustes.valor.value
                if (!Aplazamiento.vigente(g.aplazadaVersion, g.aplazadaDesde, a.version, System.currentTimeMillis())) aviso = a
                actualizacion = EstadoActualizacion.Nueva(a)
                return@launch
            }
            actualizacion = when (r) {
                is Comprobacion.Nueva -> EstadoActualizacion.Nueva(r.actualizacion)
                Comprobacion.AlDia -> EstadoActualizacion.AlDia
                is Comprobacion.Fallo -> EstadoActualizacion.Fallo(r.causa)
            }
        }
    }

    fun aplazar() {
        val a = aviso ?: return
        app.ajustes.cambiar { it.copy(aplazadaVersion = a.version, aplazadaDesde = System.currentTimeMillis()) }
        aviso = null
    }

    /** Baja el instalador, lo lanza y cierra el programa (el instalador lo sustituye). */
    fun instalar(a: Actualizacion) {
        aviso = null
        actualizacion = EstadoActualizacion.Bajando(a, 0f)
        ambito.launch {
            val fallo = app.actualizador.instalar(a) { f -> actualizacion = EstadoActualizacion.Bajando(a, f) }
            if (fallo == null) salir() else actualizacion = EstadoActualizacion.Fallo(fallo)
        }
    }

    val bienvenidaHecha: Boolean get() = app.ajustes.valor.value.bienvenidaHecha

    fun terminarBienvenida() = app.ajustes.cambiar { it.copy(bienvenidaHecha = true) }

    fun repetirBienvenida() = app.ajustes.cambiar { it.copy(bienvenidaHecha = false) }

    /** La sección abierta a la derecha de Ajustes (la primera al abrir el programa). */
    var seccion by mutableStateOf(SeccionAjustes.CUENTA)
    /** Dentro de Acerca de, «Créditos y licencias» abierto. */
    var creditos by mutableStateOf(false)

    fun elegirSeccion(s: SeccionAjustes) { seccion = s; creditos = false }

    // El catálogo: se guarda en ajustes.json; el catálogo lo lee en cada página.

    val guardados: kotlinx.coroutines.flow.StateFlow<app.balootv.escritorio.datos.AjustesGuardados> get() = app.ajustes.valor

    fun soloEstrenoDigital(si: Boolean) = app.ajustes.cambiar { it.copy(soloEstrenoDigital = si) }

    /** Marca o desmarca el género [clave] en las filas de [tipo]. */
    fun alternarGenero(tipo: TipoFila, clave: String) = app.ajustes.cambiar {
        if (tipo == TipoFila.PELICULA) it.copy(generosPeliculas = OpcionesAvanzadas.alternar(tipo, it.generosPeliculas, clave))
        else it.copy(generosSeries = OpcionesAvanzadas.alternar(tipo, it.generosSeries, clave))
    }
}
