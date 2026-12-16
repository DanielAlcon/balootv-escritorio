package app.balootv.escritorio.ui.ficha

import app.balootv.cerebro.addons.FallosFuentes
import app.balootv.cerebro.servicio.Conexion
import app.balootv.escritorio.reproductor.SinDirecciones
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.balootv.escritorio.Aplicacion
import app.balootv.escritorio.Plataforma
import app.balootv.escritorio.ficha.EpisodioVista
import app.balootv.escritorio.ficha.FichaCompleta
import app.balootv.escritorio.ficha.Numeracion
import app.balootv.escritorio.ficha.Saga
import app.balootv.escritorio.ficha.Toca
import app.balootv.escritorio.inicio.Apuntado
import app.balootv.escritorio.reproductor.EpisodioReproducible
import app.balootv.escritorio.reproductor.PeticionReproduccion
import app.balootv.escritorio.ui.Destino
import app.balootv.cerebro.fuentes.LineasFuente
import app.balootv.cerebro.fuentes.Puntuado
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Lo de «Cambiar fuente» desde la ficha: buscando, la lista (vacía: nada que elegir) o por qué no hay. */
sealed interface EstadoFuentes {
    data object Cerrado : EstadoFuentes
    data object Buscando : EstadoFuentes
    data class Lista(val fuentes: List<Puntuado>, val peticion: PeticionReproduccion) : EstadoFuentes
    data class Fallo(val texto: String) : EstadoFuentes
}

/**
 * La ficha de una película o de una serie. Todo llega por partes: la ficha de TMDB primero; la nota, la saga, los
 * episodios y lo visto, después y cada uno por su lado (si uno falla, el resto sigue).
 */
class EstadoFicha(
    private val app: Aplicacion,
    private val ambito: CoroutineScope,
    val destino: Destino.Ficha,
    private val reproducir: (PeticionReproduccion) -> Unit,
    private val ahora: () -> Instant = Instant::now,
) {
    /** El nombre del servicio en uso, para «TorBox tiene que prepararla». */
    val servicio: String get() = app.cuenta.enUso.servicio.nombre

    /** Qué falta para poder buscar (la clave, las fuentes o fuentes de este servicio), en palabras; null si nada. */
    private fun faltaPara(): String? =
        Conexion.falta(app.cuenta.servicios.value, app.cuenta.fuentes.value)?.let { "${it.titulo}. ${it.texto}" }

    var ficha by mutableStateOf<FichaCompleta?>(null)
        private set
    var fallo by mutableStateOf(false)
        private set
    var nota by mutableStateOf<Float?>(null)
        private set
    var saga by mutableStateOf<Saga?>(null)
        private set
    /** Lo visto de la película, en % (para «Seguir»); null si no se ha empezado. */
    var progreso by mutableStateOf<Double?>(null)
        private set

    // Series
    var episodios by mutableStateOf<List<EpisodioVista>>(emptyList())
        private set
    var falloEpisodios by mutableStateOf(false)
        private set
    var cargandoEpisodios by mutableStateOf(false)
        private set
    var temporada by mutableStateOf<Int?>(null)
        private set
    var vistos by mutableStateOf<Set<Pair<Int, Int>>>(emptySet())
        private set
    /** Lo visto de cada episodio empezado en este PC, en %. */
    var aMedias by mutableStateOf<Map<Pair<Int, Int>, Double>>(emptyMap())
        private set
    var toca by mutableStateOf<EpisodioVista?>(null)
        private set

    var fuentes by mutableStateOf<EstadoFuentes>(EstadoFuentes.Cerrado)
        private set
    var aviso by mutableStateOf<String?>(null)
        private set

    private var buscandoFuentes: Job? = null
    private var autoReproducir = destino.reproducir
    private val tmdb: Int? = destino.tarjeta.tmdbId
    private val serie = destino.tarjeta.serie

    val temporadas: List<Int> get() = episodios.map { it.temporada }.distinct()
    val deTemporada: List<EpisodioVista> get() = episodios.filter { it.temporada == temporada }

    fun cargar() {
        fallo = false
        val id = tmdb ?: run { fallo = true; return }
        ambito.launch {
            val f = app.fichas.ficha(serie, id)
            if (f == null) { fallo = true; return@launch }
            ficha = f
            launch { nota = f.imdb?.let { app.cinemeta.nota(serie, it) } }
            if (serie) cargarEpisodios(f) else {
                launch { progreso = runCatching { peticion(f, null)?.let { app.seguimiento.progresoGuardado(it) } }.getOrNull()?.takeIf { it > 0 } }
                f.coleccion?.let { c -> launch { saga = app.fichas.saga(c, hoy(), vistasLocales()) } }
                if (autoReproducir) { autoReproducir = false; reproducir() }
            }
        }
    }

    fun reintentarEpisodios() { ficha?.let { ambito.launch { cargarEpisodios(it) } } }

    private suspend fun cargarEpisodios(f: FichaCompleta) {
        cargandoEpisodios = true
        falloEpisodios = false
        val cinemeta = f.imdb?.let { app.cinemeta.episodios(it) }
        if (cinemeta.isNullOrEmpty()) { falloEpisodios = true; cargandoEpisodios = false; return }
        episodios = cinemeta.map { EpisodioVista(it.temporada, it.numero, it.nombre, emision = it.emision) }
        aMedias = app.puntos.todos().mapNotNull { (clave, p) ->
            val partes = clave.split(":")
            if (partes.size != 4 || partes[0] != f.tmdb.toString() || partes[1] != "serie") return@mapNotNull null
            val t = partes[2].toIntOrNull() ?: return@mapNotNull null
            val n = partes[3].toIntOrNull() ?: return@mapNotNull null
            (t to n) to p.progreso
        }.toMap()
        val locales = app.vistos.todos().filter { it.serie && it.tmdb == f.tmdb && it.temporada != null && it.episodio != null }
            .map { it.temporada!! to it.episodio!! }.toSet()
        vistos = locales
        elegirToca()
        temporada = toca?.temporada ?: temporadas.firstOrNull()
        cargandoEpisodios = false
        enCastellano(f, temporada)
        // Lo visto en Trakt llega aparte: la lista no lo espera.
        if (app.trakt.conCuenta) ambito.launch {
            val p = app.trakt.progreso(f.imdb!!) ?: return@launch
            val deTrakt = p.seasons.orEmpty().filter { (it.number ?: 0) > 0 }.flatMap { t ->
                t.episodes.orEmpty().filter { it.completed == true }.mapNotNull { e -> e.number?.let { t.number!! to it } }
            }
            vistos = locales + deTrakt
            val antes = toca
            elegirToca()
            if (antes != toca && toca?.temporada != temporada && !autoReproducir) { temporada = toca?.temporada; enCastellano(f, temporada) }
        }
        if (autoReproducir) { autoReproducir = false; reproducir() }
    }

    private fun elegirToca() {
        val medias = aMedias.filterValues { it in 1.0..95.0 }.keys
        val masReciente = medias.maxByOrNull { k -> app.puntos.leer("${tmdb}:serie:${k.first}:${k.second}")?.enMs ?: 0 }
        toca = Toca.episodio(episodios, vistos, masReciente, destino.episodio?.let { it.temporada to it.episodio }, ahora())
    }

    fun elegirTemporada(t: Int) {
        temporada = t
        ficha?.let { enCastellano(it, t) }
    }

    /** Pone los episodios de [t] en castellano con TMDB (nombre, sinopsis, imagen y duración), si casan. */
    private fun enCastellano(f: FichaCompleta, t: Int?) {
        t ?: return
        ambito.launch {
            val mapa = Numeracion.enTmdb(episodios.map { it.temporada to it.numero }, f.temporadas)
            val deEsta = episodios.filter { it.temporada == t }
            val pedidas = deEsta.mapNotNull { mapa[it.temporada to it.numero]?.first }.distinct()
                .associateWith { s -> async { app.fichas.temporada(f.tmdb, s) } }.mapValues { it.value.await() }
            if (pedidas.values.all { it == null }) return@launch
            episodios = episodios.map { e ->
                if (e.temporada != t) return@map e
                val (s, n) = mapa[e.temporada to e.numero] ?: return@map e
                val es = pedidas[s]?.get(n) ?: return@map e
                e.copy(nombre = es.nombre ?: e.nombre, sinopsis = es.sinopsis, imagen = es.imagen, duracionMin = es.duracionMin)
            }
            toca = toca?.let { a -> episodios.firstOrNull { it.temporada == a.temporada && it.numero == a.numero } }
        }
    }

    /** Reproducir: la película o, en una serie, [e] (sin él, el que toca). */
    fun reproducir(e: EpisodioVista? = null) {
        val f = ficha ?: return
        val ep = if (f.serie) (e ?: toca ?: return) else null
        val p = peticion(f, ep) ?: run { aviso = SIN_IMDB; return }
        reproducir(p)
    }

    fun abrirFuentes() {
        val f = ficha ?: return
        val p = peticion(f, if (f.serie) toca else null) ?: run { aviso = SIN_IMDB; return }
        buscandoFuentes?.cancel()
        fuentes = EstadoFuentes.Buscando
        buscandoFuentes = ambito.launch {
            val busqueda = runCatching { app.datosFuentes.busqueda(p) }.getOrElse { p.busqueda() }
            val h = runCatching { app.motor.buscar(busqueda, app.preferencias()) }.getOrElse {
                fuentes = EstadoFuentes.Fallo(SinDirecciones.enTexto("No se pudo preguntar a las fuentes (${it.message ?: "sin conexión"})."))
                return@launch
            }
            val lista = LineasFuente.sinRepetir(h.eleccion.lista, null)
            fuentes = when {
                lista.isNotEmpty() -> EstadoFuentes.Lista(lista, p)
                faltaPara() != null -> EstadoFuentes.Fallo(faltaPara()!!)
                h.fallos.isNotEmpty() -> EstadoFuentes.Fallo(SinDirecciones.enTexto(FallosFuentes.texto(h.fallos)))
                else -> EstadoFuentes.Fallo("Ninguna fuente tiene este título.")
            }
        }
    }

    fun elegirFuente(f: Puntuado) {
        val l = fuentes as? EstadoFuentes.Lista ?: return
        val url = f.candidato.enlace?.url ?: return
        cerrarFuentes()
        reproducir(l.peticion.copy(urlAddon = url, textoFuente = f.candidato.texto, bingeGroup = f.candidato.bingeGroup))
    }

    /** false si no estaba abierto (para que Esc vuelva atrás). */
    fun cerrarFuentes(): Boolean {
        if (fuentes == EstadoFuentes.Cerrado) return false
        buscandoFuentes?.cancel()
        fuentes = EstadoFuentes.Cerrado
        return true
    }

    fun enLista(): Boolean = tmdb != null && app.miLista.titulos.value.any { it.serie == serie && it.tmdb == tmdb }

    fun alternarLista() {
        val f = ficha ?: return
        ambito.launch {
            app.miLista.alternar(Apuntado(f.serie, f.tmdb, f.tarjeta.nombre, f.anio, f.imdb))
            if (app.miLista.limite) aviso = if (app.miLista.enSimkl) "SIMKL no admite más por hoy (su límite diario). Queda guardado en ${Plataforma.equipo} y se sube cuando SIMKL lo admita."
            else "Trakt no deja apuntar más (el límite de la cuenta gratuita). Queda guardado en ${Plataforma.equipo}."
        }
    }

    fun quitarAviso() { aviso = null }

    fun avisar(texto: String) { aviso = texto }

    /** Tras cerrar el reproductor: lo visto y lo empezado han cambiado. */
    fun alVolver() {
        val f = ficha ?: return
        ambito.launch {
            if (f.serie) cargarEpisodios(f)
            else progreso = runCatching { peticion(f, null)?.let { app.seguimiento.progresoGuardado(it) } }.getOrNull()?.takeIf { it > 0 }
        }
    }

    private fun vistasLocales(): Set<Int> = app.vistos.todos().filter { !it.serie }.mapTo(HashSet()) { it.tmdb }

    private fun hoy() = LocalDate.now(ZoneId.of("Europe/Madrid"))

    private fun peticion(f: FichaCompleta, ep: EpisodioVista?): PeticionReproduccion? {
        val imdb = f.imdb ?: return null
        val siguiente = ep?.let { Toca.despues(episodios, it, ahora()) }
        return PeticionReproduccion(
            tmdbId = f.tmdb, imdb = imdb, serie = f.serie, titulo = f.tarjeta.nombre, tituloEs = f.tarjeta.nombre,
            tituloMx = f.tituloMx, tituloOriginal = f.tituloOriginal, anio = f.anio,
            duracionMin = ep?.duracionMin ?: f.duracionMin, anime = f.anime,
            episodio = ep?.let { EpisodioReproducible(it.temporada, it.numero, it.nombre) },
            siguiente = siguiente?.let { EpisodioReproducible(it.temporada, it.numero, it.nombre) },
            fondo = f.tarjeta.fondo,
        )
    }

    companion object {
        const val SIN_IMDB = "TMDB no tiene el id de IMDb de este título y sin él las fuentes no lo encuentran."
    }
}
