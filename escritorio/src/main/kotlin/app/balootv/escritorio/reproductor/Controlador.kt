package app.balootv.escritorio.reproductor

import app.balootv.cerebro.addons.FallosFuentes
import app.balootv.escritorio.datos.Carpetas
import app.balootv.cerebro.Busqueda
import app.balootv.cerebro.Hallazgo
import app.balootv.cerebro.MotorFuentes
import app.balootv.cerebro.fuentes.Candidato
import app.balootv.cerebro.fuentes.Eleccion
import app.balootv.cerebro.fuentes.LineasFuente
import app.balootv.cerebro.fuentes.Preferencias
import app.balootv.cerebro.fuentes.Puntuado
import app.balootv.cerebro.fuentes.IntentosFuente
import app.balootv.cerebro.fuentes.TextoSinCastellano
import app.balootv.cerebro.fuentes.TextoSinEleccion
import app.balootv.cerebro.reproduccion.Avance
import app.balootv.cerebro.reproduccion.ClienteIntroDb
import app.balootv.cerebro.reproduccion.ClienteOpenSubtitles
import app.balootv.cerebro.reproduccion.AjusteImagen
import app.balootv.cerebro.reproduccion.DesfaseSubtitulos
import app.balootv.cerebro.reproduccion.Oferta
import app.balootv.cerebro.reproduccion.Saltos
import app.balootv.cerebro.reproduccion.SubtituloExterno
import app.balootv.cerebro.reproduccion.SubtitulosCastellano
import app.balootv.cerebro.servicio.Resolucion
import app.balootv.cerebro.servicio.Servicio
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** En qué está el reproductor. */
sealed interface Fase {
    data object Buscando : Fase
    data object Preparando : Fase
    data object Reproduciendo : Fase
    /** [causa] en llano; [cambiar]: hay otras fuentes que probar. */
    data class Fallo(val causa: String, val cambiar: Boolean) : Fase
}

data class EstadoReproductor(
    val titulo: String,
    val subtitulo: String?,
    val fondo: String?,
    val fase: Fase = Fase.Buscando,
    val pausa: Boolean = false,
    val cargando: Boolean = true,
    val posicionS: Double = 0.0,
    val duracionS: Double = 0.0,
    val buferS: Double = 0.0,
    val volumen: Double = 100.0,
    val audios: List<Opcion> = emptyList(),
    val subtitulos: List<Opcion> = emptyList(),
    val oferta: Oferta = Oferta.Ninguna,
    /** La línea de la fuente que suena («4K HDR10 · Castellano AC-3»). */
    val fuente: String? = null,
    /** Las fuentes para «Cambiar fuente», sin repetir la misma publicación. */
    val fuentes: List<Puntuado> = emptyList(),
    val urlFuente: String? = null,
    /** El nombre del servicio en uso, para «TorBox tiene que prepararla». */
    val servicio: String = "TorBox",
    /** Hay un episodio después. */
    val haySiguiente: Boolean = false,
    /** Se terminó (sin siguiente): la ventana se cierra. */
    val terminado: Boolean = false,
    /** Los subtítulos a mano: positivo, más tarde; negativo, antes (`DesfaseSubtitulos`). */
    val desfaseSubtitulosMs: Long = 0,
    /** Cómo llena la imagen la ventana; se recuerda para lo siguiente que se vea. */
    val ajusteImagen: AjusteImagen = AjusteImagen.AJUSTAR,
)

/**
 * La reproducción de una [PeticionReproduccion] en el PC (el `ReproductorViewModel` del móvil con mpv): busca la fuente
 * con el motor de `:cerebro` si no viene elegida, la resuelve en el servicio, la abre en mpv, pone el castellano con
 * [PistasMpv], salta sola de fuente si la elegida no abre, ofrece saltar la intro y el siguiente episodio y cuenta el
 * progreso a [Seguimiento] (punto para retomar y aviso a Trakt).
 */
class Controlador(
    peticionInicial: PeticionReproduccion,
    private val mpv: MotorMpv,
    private val motor: MotorFuentes,
    private val datosFuentes: DatosFuentes,
    private val openSubtitles: ClienteOpenSubtitles,
    private val introDb: ClienteIntroDb,
    private val seguimiento: Seguimiento,
    private val buscadorSiguiente: BuscadorSiguiente,
    private val preferencias: () -> Preferencias,
    private val ambito: CoroutineScope,
    /** Los servicios puestos, en orden: para saltar de uno a otro. */
    private val ordenServicios: () -> List<Servicio> = { emptyList() },
    /** El nombre del primer servicio, para los textos cuando no se sabe de cuál es la fuente. */
    private val primerServicio: () -> String = { "TorBox" },
    /** El modo de imagen guardado, con el que se abre. */
    ajusteInicial: AjusteImagen = AjusteImagen.AJUSTAR,
    /** Guarda el modo elegido para lo siguiente (`ajustes.json`). */
    private val guardarAjuste: (AjusteImagen) -> Unit = {},
) {
    /** El servicio de lo que suena (con varios, el de su fuente); si no se sabe, el primero. */
    private fun servicio(): String = elegido?.servicio?.nombre ?: primerServicio()

    var peticion: PeticionReproduccion = peticionInicial
        private set

    private val _estado = MutableStateFlow(EstadoReproductor(peticion.titulo, peticion.subtitulo, peticion.fondo, servicio = servicio()))
    val estado: StateFlow<EstadoReproductor> = _estado.asStateFlow()

    private var hallazgo: Hallazgo? = null
    private var busquedaHecha: Busqueda? = null
    private var preferenciasHechas: Preferencias? = null
    private var elegido: Candidato? = null
    private var lineaFuente: String? = null
    private var urlAddon: String? = peticion.urlAddon
    private var urlVideo: String? = null
    private var saltos = Saltos()
    private var externos: List<SubtituloExterno> = emptyList()
    private var pistasPuestas = false
    private var externoAnadido = false
    private var descartadoSiguiente = false
    private var empezado = false
    private var renovado = false
    /** Mientras se pide un enlace nuevo tras un corte: mpv está a 0 y no cuenta como avance. */
    private var renovando = false
    /** Lo último que sonó de verdad (mpv pone 0 al abrir otra dirección). */
    private var ultimaPosS = 0.0
    private var ultimaDurS = 0.0
    private var saltando = false
    /** El salto solo de esta búsqueda: enlaces fallidos, servicios caídos y cuántos saltos van. */
    private var intentos = IntentosFuente(emptyList())
    private var carga: Job? = null

    init {
        mpv.imagen(ajusteInicial)
        _estado.update { it.copy(ajusteImagen = ajusteInicial) }
        ambito.launch { mpv.estado.collect(::alCambiarMpv) }
        ambito.launch { vigilar() }
        empezar()
    }

    // ── Carga ───────────────────────────────────────────────────────────────────────────────────────────────────

    private fun empezar(fuente: Puntuado? = null) {
        val automatica = fuente == null || saltando
        saltando = false
        carga?.cancel()
        pistasPuestas = false
        externoAnadido = false
        empezado = false
        renovado = false
        renovando = false
        ultimaPosS = 0.0
        ultimaDurS = 0.0
        descartadoSiguiente = false
        mpv.parar()
        // Otra fuente u otro episodio es otro vídeo: los subtítulos a mano vuelven a cero (mpv guarda el ajuste).
        mpv.desfaseSubtitulos(0)
        _estado.update {
            it.copy(
                titulo = peticion.titulo, subtitulo = peticion.subtitulo, fondo = peticion.fondo,
                fase = if (fuente == null && urlAddon == null) Fase.Buscando else Fase.Preparando,
                oferta = Oferta.Ninguna, posicionS = 0.0, duracionS = 0.0, audios = emptyList(), subtitulos = emptyList(),
                haySiguiente = peticion.siguiente != null, terminado = false, desfaseSubtitulosMs = 0,
            )
        }
        carga = ambito.launch {
            peticion.episodio?.takeIf { peticion.siguiente == null }?.let { e ->
                runCatching { buscadorSiguiente.despues(peticion, e) }.getOrNull()?.let {
                    peticion = peticion.copy(siguiente = it)
                    _estado.update { s -> s.copy(haySiguiente = true) }
                }
            }
            val p = peticion
            val subs = async { runCatching { openSubtitles.buscar(p.imdb, p.episodio?.temporada, p.episodio?.episodio) }.getOrDefault(emptyList()) }
            val pasos = async { runCatching { introDb.saltos(p.imdb, p.episodio?.temporada, p.episodio?.episodio) }.getOrDefault(Saltos()) }
            val guardado = async { if (p.posicionMs != null) null else runCatching { seguimiento.progresoGuardado(p) }.getOrNull() }

            if (fuente != null) {
                elegir(fuente)
            } else if (urlAddon == null) {
                val busqueda = runCatching { datosFuentes.busqueda(p) }.getOrElse { p.busqueda() }
                val pref = preferencias()
                val h = runCatching { motor.buscar(busqueda, pref, p.bingeGroup) }.getOrElse {
                    fallar("No se pudo preguntar a las fuentes (${it.message ?: "sin conexión"}).", cambiar = false)
                    return@launch
                }
                hallazgo = h
                intentos = IntentosFuente(ordenServicios())
                busquedaHecha = busqueda
                preferenciasHechas = pref
                val mejor = (h.eleccion as? Eleccion.Elegido)?.mejor?.candidato?.enlace?.url
                _estado.update { it.copy(fuentes = LineasFuente.sinRepetir(h.eleccion.lista, mejor)) }
                when (val e = h.eleccion) {
                    is Eleccion.Elegido -> elegir(e.mejor)
                    is Eleccion.SinEleccion -> {
                        val causa = when {
                            e.lista.isEmpty() && h.fallos.isNotEmpty() ->
                                FallosFuentes.texto(h.fallos)
                            e.lista.isEmpty() && h.fallos.isEmpty() && falta() != null -> falta()!!
                            else -> TextoSinEleccion.de(e.motivo, servicio())
                                ?: TextoSinCastellano.de(p.titulo, null, e.motivo).let { a -> "${a.titulo}. ${a.texto}" }
                        }
                        fallar(causa, cambiar = e.lista.isNotEmpty())
                        return@launch
                    }
                }
            }
            _estado.update { it.copy(fase = Fase.Preparando) }
            val url = when (val r = runCatching { motor.resolverUrl(urlAddon!!, elegido?.servicio) }.getOrElse { Resolucion.Fallo("Sin conexión con ${servicio()}.", Resolucion.Alcance.RED) }) {
                is Resolucion.Lista -> r.url
                Resolucion.NoEnCache -> {
                    if (automatica && saltarDeFuente(r)) return@launch
                    val causa = "Esta fuente aún no está en ${servicio()}. Elige otra en «Cambiar fuente»."
                    // Una fuente elegida a mano dice su propio fallo, no el del correo de antes.
                    fallar(if (automatica) intentos.textoFinal(causa, r) else causa, cambiar = true)
                    return@launch
                }
                is Resolucion.Fallo -> {
                    // Sin red no se salta; un fallo de la cuenta salta al siguiente servicio (IntentosFuente); el
                    // bloqueo por correo de AllDebrid y el vídeo de error, al enlace siguiente.
                    if (automatica && saltarDeFuente(r)) return@launch
                    fallar(if (automatica) intentos.textoFinal(r.causa, r) else r.causa, cambiar = _estado.value.fuentes.size > 1)
                    return@launch
                }
            }
            saltos = withTimeoutOrNull(2_500) { pasos.await() } ?: Saltos()
            externos = withTimeoutOrNull(2_500) { subs.await() } ?: emptyList()
            val progreso = withTimeoutOrNull(3_000) { guardado.await() }
            urlVideo = url
            mpv.abrir(romperParaProbar(url), inicio(p.posicionMs, progreso))
        }
    }

    private var faltaFn: () -> String? = { null }
    private fun falta() = faltaFn()

    /**
     * Para decir qué falta (fuentes, la clave o fuentes de este servicio) en vez de «no hay nada en castellano» cuando
     * no se pudo preguntar a ninguna fuente.
     */
    fun faltaSi(f: () -> String?) {
        faltaFn = f
    }

    private fun elegir(f: Puntuado) {
        elegido = f.candidato
        urlAddon = f.candidato.enlace?.url
        lineaFuente = SinDirecciones.limpiar(f.linea)
        _estado.update { it.copy(fuente = lineaFuente, urlFuente = urlAddon) }
    }

    /**
     * La fuente elegida sola no va ([r]): otra del mismo servicio y, agotado ese, del siguiente; con un fallo de la
     * cuenta, el servicio entero fuera. Sin red, no ([IntentosFuente]).
     */
    private fun saltarDeFuente(r: Resolucion = Resolucion.Fallo("El vídeo no se pudo abrir")): Boolean {
        val h = hallazgo ?: return false
        val c = elegido ?: return false
        val otra = intentos.tras(c, r, h.eleccion.lista, busquedaHecha?.peticion ?: return false, preferenciasHechas ?: return false)
            ?: return false
        cambiarFuente(otra, sola = true)
        return true
    }

    /**
     * Solo en desarrollo (`balootv.prueba.romper=1`): la primera fuente se abre con una dirección que no responde, para
     * ver de verdad el salto a otra. En el programa instalado no hace nada.
     */
    private var rotas = 0
    private fun romperParaProbar(url: String): String {
        if (!Carpetas.esDesarrollo()) return url
        val cuantas = System.getProperty("balootv.prueba.romper")?.toIntOrNull() ?: 0
        return if (rotas < cuantas) { rotas++; "http://127.0.0.1:9/rota.mkv" } else url
    }

    private fun fallar(causa: String, cambiar: Boolean) {
        _estado.update { it.copy(fase = Fase.Fallo(SinDirecciones.enTexto(causa), cambiar), cargando = false) }
    }

    // ── Lo que llega de mpv ─────────────────────────────────────────────────────────────────────────────────────

    private var pausaAntes = false

    private fun alCambiarMpv(e: EstadoMpv) {
        val texto = peticion.textoFuente ?: elegido?.texto
        if (e.pistas.isNotEmpty() && !pistasPuestas) {
            pistasPuestas = true
            val puesta = PistasMpv.alEmpezar(e.pistas, texto, externos, peticion.anime)
            puesta.audio?.let(mpv::audio)
            val ext = SubtitulosCastellano.opciones(emptyList(), externos).completoExterno
            if (ext != null && !externoAnadido) {
                externoAnadido = true
                mpv.anadirSubtitulos(ext.url, PistasMpv.TITULO_EXTERNO, "spa", poner = puesta.externo)
            }
            if (!puesta.externo) mpv.subtitulos(puesta.subtitulos)
        }
        val fase = _estado.value.fase
        if (!e.cargando && !empezado && e.fin == null && urlVideo != null && fase is Fase.Preparando) {
            empezado = true
            _estado.update { it.copy(fase = Fase.Reproduciendo) }
            avisar { seguimiento.empezar(peticion, progreso(e)) }
        }
        if (renovando && !e.cargando && e.fin == null && e.posicionS > 0) renovando = false
        if (!renovando && e.posicionS > 0) ultimaPosS = e.posicionS
        if (!renovando && e.duracionS > 0) ultimaDurS = e.duracionS
        if (empezado && !renovando && e.pausa != pausaAntes) {
            val p = progreso(e)
            if (e.pausa) avisar { seguimiento.pausar(peticion, p) } else avisar { seguimiento.empezar(peticion, p) }
        }
        pausaAntes = e.pausa
        _estado.update {
            it.copy(
                pausa = e.pausa, cargando = e.cargando, posicionS = e.posicionS, duracionS = e.duracionS, buferS = e.bufer,
                volumen = e.volumen,
                audios = PistasMpv.opcionesAudio(e.pistas, texto, peticion.anime),
                subtitulos = if (e.pistas.isEmpty()) emptyList() else PistasMpv.opcionesSubtitulos(e.pistas, externos),
                fuente = lineaFuente?.let { l -> LineasFuente.conAudio(l, PistasMpv.audioQueSuena(e.pistas, texto, peticion.anime)) } ?: it.fuente,
            )
        }
        when (val fin = e.fin) {
            null -> Unit
            // Con keep-open, mpv también da por acabado el vídeo cuando la conexión se corta: solo es el final de
            // verdad si estaba a punto de acabar; si no, es un corte.
            Fin.Terminado -> when {
                renovando -> enlaceNuevoFallido("se cortó la conexión")
                !empezado -> Unit
                alFinal(ultimaPosS, ultimaDurS) -> terminar()
                else -> errorAlReproducir(Fin.Error("se cortó la conexión", antesDeEmpezar = false))
            }
            is Fin.Error -> if (renovando) enlaceNuevoFallido(fin.causa) else errorAlReproducir(fin)
        }
    }

    private fun errorAlReproducir(fin: Fin.Error) {
        if (_estado.value.fase is Fase.Fallo) return
        val automatica = elegido != null && peticion.urlAddon == null
        if (fin.antesDeEmpezar) {
            if (automatica && saltarDeFuente()) return
            fallar("No se pudo abrir el vídeo de esta fuente (${fin.causa}).", cambiar = _estado.value.fuentes.size > 1)
            return
        }
        // Los enlaces del servicio caducan: se pide otro al addon y se sigue donde iba (una vez).
        val url = urlAddon
        if (!renovado && url != null) {
            renovado = true
            renovando = true
            val pos = ultimaPosS
            carga?.cancel()
            // En `carga`: si mientras tanto se elige otra fuente, empezar() la cancela y no se abre el enlace viejo.
            carga = ambito.launch {
                when (val r = runCatching { motor.resolverUrl(url, elegido?.servicio) }.getOrNull()) {
                    is Resolucion.Lista -> {
                        urlVideo = r.url
                        mpv.abrir(r.url, "%.1f".format(java.util.Locale.ROOT, pos))
                    }
                    else -> {
                        renovando = false
                        guardarPunto()
                        fallar("Se ha cortado el vídeo (${fin.causa}).", cambiar = _estado.value.fuentes.size > 1)
                    }
                }
            }
            return
        }
        guardarPunto()
        fallar("Se ha cortado el vídeo (${fin.causa}).", cambiar = _estado.value.fuentes.size > 1)
    }

    /** El enlace renovado tampoco suena: se guarda el punto y se prueba otra fuente o se explica. */
    private fun enlaceNuevoFallido(causa: String) {
        if (!renovando) return
        renovando = false
        guardarPunto()
        if (elegido != null && peticion.urlAddon == null && saltarDeFuente()) return
        fallar("Se ha cortado el vídeo ($causa).", cambiar = _estado.value.fuentes.size > 1)
    }

    private fun terminar() {
        if (peticion.siguiente != null && !descartadoSiguiente) siguiente()
        else {
            guardarPunto(final = true, progresoForzado = 100.0)
            _estado.update { it.copy(terminado = true) }
        }
    }

    private suspend fun vigilar() {
        while (ambito.isActive) {
            val s = _estado.value
            val posMs = (s.posicionS * 1000).toLong()
            val durMs = (s.duracionS * 1000).toLong()
            val oferta = if (empezado) Avance.oferta(posMs, durMs, saltos, peticion.siguiente != null, descartadoSiguiente) else Oferta.Ninguna
            if (oferta != s.oferta) _estado.update { it.copy(oferta = oferta) }
            if (oferta is Oferta.Siguiente && oferta.segundos == 0 && !s.pausa) siguiente()
            delay(500)
        }
    }

    // ── Lo que pide la pantalla ─────────────────────────────────────────────────────────────────────────────────

    fun alternarPausa() {
        if (_estado.value.fase is Fase.Reproduciendo && !renovando) mpv.alternarPausa()
    }

    fun saltar(segundos: Double) = mpv.saltar(segundos)
    fun irA(segundos: Double) = mpv.saltarA(segundos)
    fun volumen(v: Double) = mpv.volumen(v)
    fun elegirAudio(id: Int) = mpv.audio(id)
    fun elegirSubtitulos(id: Int?) = mpv.subtitulos(id)
    fun adelantarSubtitulos() = desfase(DesfaseSubtitulos.adelantar(_estado.value.desfaseSubtitulosMs))
    fun retrasarSubtitulos() = desfase(DesfaseSubtitulos.retrasar(_estado.value.desfaseSubtitulosMs))
    fun restablecerSubtitulos() = desfase(0)

    /** Otro modo de imagen (el panel o la tecla I): mpv lo pone al momento y se guarda para lo siguiente. */
    fun imagen(a: AjusteImagen) {
        if (a == _estado.value.ajusteImagen) return
        mpv.imagen(a)
        _estado.update { it.copy(ajusteImagen = a) }
        guardarAjuste(a)
    }

    fun siguienteImagen() = imagen(_estado.value.ajusteImagen.siguiente())

    private fun desfase(ms: Long) {
        mpv.desfaseSubtitulos(ms)
        _estado.update { it.copy(desfaseSubtitulosMs = ms) }
    }
    fun reintentar() {
        intentos = IntentosFuente(ordenServicios())
        if (hallazgo == null) urlAddon = peticion.urlAddon
        empezar(fuente = _estado.value.fuentes.firstOrNull { it.candidato.enlace?.url == urlAddon }?.takeIf { hallazgo != null })
    }

    fun cambiarFuente(f: Puntuado) = cambiarFuente(f, sola = false)

    private fun cambiarFuente(f: Puntuado, sola: Boolean) {
        saltando = sola
        val pos = if (empezado) (ultimaPosS * 1000).toLong() else peticion.posicionMs
        guardarPunto()
        peticion = peticion.copy(posicionMs = pos, textoFuente = f.candidato.texto, bingeGroup = f.candidato.bingeGroup)
        empezar(f)
    }

    fun ofertaPulsada() {
        when (val o = _estado.value.oferta) {
            is Oferta.Saltar -> irA(o.hastaMs / 1000.0)
            is Oferta.Siguiente -> siguiente()
            Oferta.Ninguna -> Unit
        }
    }

    fun descartarSiguiente() {
        descartadoSiguiente = true
        _estado.update { it.copy(oferta = Oferta.Ninguna) }
    }

    fun siguiente() {
        val s = peticion.siguiente ?: return
        guardarPunto(final = true)
        carga?.cancel()
        carga = ambito.launch {
            val despues = runCatching { buscadorSiguiente.despues(peticion, s) }.getOrNull()
            val grupo = elegido?.bingeGroup ?: peticion.bingeGroup
            peticion = peticion.paraEpisodio(s, despues).copy(bingeGroup = grupo)
            urlAddon = null
            hallazgo = null
            elegido = null
            lineaFuente = null
            intentos = IntentosFuente(ordenServicios())
            _estado.update { it.copy(fuente = null, urlFuente = null, fuentes = emptyList()) }
            empezar()
        }
    }

    /** Al cerrar la ventana: guarda el punto (o lo da por visto) y avisa a Trakt. Espera a que se haya contado. */
    suspend fun salir() {
        if (!empezado) return
        empezado = false
        val p = peticion
        val pr = Avance.progreso((ultimaPosS * 1000).toLong(), (ultimaDurS * 1000).toLong())
        withContext(NonCancellable) { withTimeoutOrNull(5_000) { runCatching { seguimiento.parar(p, pr) } } }
    }

    private fun guardarPunto(final: Boolean = false, progresoForzado: Double? = null) {
        if (!empezado) return
        val p = peticion
        val pr = progresoForzado ?: progreso(EstadoMpv(posicionS = ultimaPosS, duracionS = ultimaDurS))
        empezado = false
        // «Reintentar» o «Cambiar fuente» después de un corte siguen desde aquí, no desde donde se pidió al abrir.
        if (!final && ultimaPosS > 0) peticion = peticion.copy(posicionMs = (ultimaPosS * 1000).toLong())
        avisar { if (final) seguimiento.parar(p, pr) else seguimiento.pausar(p, pr) }
    }

    private fun progreso(e: EstadoMpv) = Avance.progreso((e.posicionS * 1000).toLong(), (e.duracionS * 1000).toLong())

    private fun avisar(accion: suspend () -> Unit) {
        // Fuera del ciclo de la ventana: cerrar no debe cortar la subida.
        AVISOS.launch { runCatching { accion() } }
    }

    companion object {
        /** A cuántos segundos del final un «fin de fichero» de mpv es el final de verdad. */
        private const val FINAL_S = 20.0
        private val AVISOS = CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

        /** Si [posicionS] está a punto de acabar (sin duración conocida, nunca). */
        fun alFinal(posicionS: Double, duracionS: Double): Boolean = duracionS > 0 && posicionS >= duracionS - FINAL_S

        /**
         * Dónde empieza mpv: en [posicionMs] si se pidió; si no, en el [progreso] guardado (en %) salvo que apenas se
         * empezó o ya se vio (las reglas de [Avance]); null es el principio.
         */
        fun inicio(posicionMs: Long?, progreso: Double?): String? {
            if (posicionMs != null) return if (posicionMs > 0) "%.1f".format(java.util.Locale.ROOT, posicionMs / 1000.0) else null
            if (progreso == null || progreso >= Avance.VISTO * 100 || progreso < 0.5) return null
            return "%.2f%%".format(java.util.Locale.ROOT, progreso)
        }
    }
}
