package app.balootv.escritorio.ui

import app.balootv.escritorio.inicio.enCastellano
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.balootv.escritorio.Aplicacion
import app.balootv.escritorio.catalogo.CatalogoBalooTV
import app.balootv.cerebro.catalogo.ConfigCatalogo
import app.balootv.cerebro.catalogo.Portada
import app.balootv.cerebro.catalogo.Plataforma
import app.balootv.cerebro.catalogo.OpcionesCatalogo
import app.balootv.escritorio.inicio.Apuntado
import app.balootv.escritorio.inicio.EnCurso
import app.balootv.escritorio.inicio.EnSeguir
import app.balootv.escritorio.inicio.EpisodioFicha
import app.balootv.escritorio.inicio.FilaInicio
import app.balootv.escritorio.inicio.FilasInicio
import app.balootv.escritorio.inicio.Ids
import app.balootv.escritorio.inicio.Marca
import app.balootv.escritorio.inicio.Tipo
import app.balootv.escritorio.modelo.Tarjeta
import app.balootv.escritorio.reproductor.Reproductor
import app.balootv.escritorio.ui.ajustes.EstadoAjustes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** Las pestañas de la barra, las de la tele. */
enum class Pestana(val titulo: String) { INICIO("Inicio"), PELICULAS("Películas"), SERIES("Series"), ANIME("Anime"), MI_LISTA("Mi lista") }

/** Adónde se puede ir. Las pestañas, Buscar y Ajustes son raíces; la ficha se apila encima. */
sealed interface Destino {
    data class EnPestana(val pestana: Pestana) : Destino
    data object Buscar : Destino
    data object Ajustes : Destino
    /** [reproducir]: al abrirla, reproduce lo que toca (Seguir viendo). */
    data class Ficha(val tarjeta: Tarjeta, val episodio: EpisodioFicha? = null, val reproducir: Boolean = false) : Destino
}

/** La pila de pantallas: Esc (o el botón de atrás) vuelve a la anterior. */
class Navegacion {
    val pila = mutableStateListOf<Destino>(Destino.EnPestana(Pestana.INICIO))
    val actual: Destino get() = pila.last()

    /** Lo que se cierra con Esc antes de volver atrás (un panel abierto): devuelve true si había algo que cerrar. */
    var capa: (() -> Boolean)? = null

    fun ir(d: Destino) {
        capa = null
        if (d is Destino.Ficha) pila.add(d) else { pila.clear(); pila.add(d) }
    }

    /** false si ya estaba en una raíz. */
    fun atras(): Boolean {
        if (capa?.invoke() == true) return true
        capa = null
        if (pila.size <= 1) return false
        pila.removeAt(pila.lastIndex)
        return true
    }

    /** La pestaña que se ve subrayada en la barra (con una ficha encima, la de debajo). */
    val pestana: Pestana? get() = (pila.firstOrNull() as? Destino.EnPestana)?.pestana
}

/** El título señalado de una pantalla y su nota de IMDb, que llega un poco después (como en la tele). */
class Enfoque(private val app: Aplicacion, private val ambito: CoroutineScope) {
    var tarjeta by mutableStateOf<Tarjeta?>(null)
        private set
    var nota by mutableStateOf<Float?>(null)
        private set
    private var pidiendo: Job? = null

    fun enfocar(t: Tarjeta) {
        if (t.id == tarjeta?.id && t.serie == tarjeta?.serie) return
        tarjeta = t
        nota = null
        pidiendo?.cancel()
        pidiendo = ambito.launch {
            delay(250) // al pasar el ratón por encima de una fila no se pide la de cada cartel
            nota = app.notas.nota(t)
        }
    }

    fun limpiar() { tarjeta = null; nota = null; pidiendo?.cancel() }
}

/** Seguir viendo con su imagen (el fondo de la película o de la serie, de TMDB). */
data class TarjetaSeguir(val en: EnSeguir, val fondo: String?, val cartel: String?)

/**
 * El Inicio: lo guardado se enseña al momento y, detrás, se rehace si es de ayer. Seguir viendo y Mi lista se cruzan con
 * las ideas al dibujar (lo que está en ellos no sale como idea).
 */
class EstadoInicio(private val app: Aplicacion, private val ambito: CoroutineScope) {
    var filas by mutableStateOf<List<FilaInicio>>(emptyList())
        private set
    var seguir by mutableStateOf<List<TarjetaSeguir>>(emptyList())
        private set
    var cargando by mutableStateOf(true)
        private set
    val enfoque = Enfoque(app, ambito)
    private var trabajo: Job? = null

    fun refrescar() {
        if (trabajo?.isActive == true) return
        trabajo = ambito.launch {
            cargando = filas.isEmpty()
            val s = async { runCatching { app.seguir.cargar() }.getOrDefault(emptyList()) }
            launch { runCatching { app.miLista.refrescar() } }
            app.inicio.guardado.value?.let { componer(seguir.map { EnCurso(it.en.id, it.en.serie) }) }
            runCatching { app.inicio.asegurar() }
            val enSeguir = s.await()
            componer(enSeguir.map { EnCurso(it.id, it.serie) })
            seguir = enSeguir.map { e -> async { conImagen(e) } }.awaitAll()
            cargando = false
        }
    }

    private fun componer(enCurso: List<EnCurso>) {
        val g = app.inicio.guardado.value ?: return
        val enLista = app.miLista.titulos.value.map { Marca(if (it.serie) Tipo.SERIE else Tipo.PELICULA, Ids(it.tmdb, it.imdb, it.trakt)) }
        filas = FilasInicio.de(g, enLista, enCurso, LocalDate.now(ZoneId.of("Europe/Madrid")))
        // Como en la tele: al abrir, la cabecera enseña el primer título aunque el ratón no esté encima de ninguno.
        if (enfoque.tarjeta == null) filas.firstOrNull { it.tarjetas.isNotEmpty() }?.tarjetas?.first()?.let(enfoque::enfocar)
    }

    private suspend fun conImagen(e: EnSeguir): TarjetaSeguir {
        val (enEspanol, ficha) = enCastellano(e, app.fichasTmdb) { imdb -> app.cinemeta.episodios(imdb)?.map { it.temporada to it.numero } }
        return TarjetaSeguir(enEspanol, ficha?.titulo?.fondo, ficha?.titulo?.cartel)
    }
}

/**
 * Una portada (Películas, Series o Anime): las filas del catálogo, página a página. En Películas y Series se puede ver
 * una sola plataforma ([plataforma], como los chips de la tele); entonces no sale «Lo más visto del mes». Si el modo avanzado cambió las filas desde
 * la última vez, al volver se cargan de nuevo.
 */
class EstadoPortada(private val app: Aplicacion, private val ambito: CoroutineScope, val portada: Portada) {
    class Fila(val id: String, val titulo: String, val tarjetas: List<Tarjeta>, val hayMas: Boolean, val siguiente: Int, val cargando: Boolean)

    /** La plataforma elegida en los chips; null: todas. Va antes que [filas], que la lee al crearse. */
    var plataforma by mutableStateOf<Plataforma?>(null)
        private set
    var filas by mutableStateOf<List<Fila>>(vacias())
        private set
    var fallo by mutableStateOf(false)
        private set
    /** El anime se pide sin plataformas: no tiene sentido filtrarlo por ellas. */
    val ofreceFiltro: Boolean get() = portada != Portada.ANIME
    val plataformas: List<Plataforma> get() = ConfigCatalogo.plataformas
    val enfoque = Enfoque(app, ambito)
    private var empezado = false
    private var opciones: OpcionesCatalogo? = null
    private var carga: Job? = null
    /** Sube con cada carga: una página siguiente pedida antes (con otra plataforma) no se pega a las filas nuevas. */
    private var generacion = 0

    private fun vacias() = app.catalogo.filas(portada, conPlataforma = plataforma != null).map { Fila(it.id, it.titulo, emptyList(), true, 0, true) }

    private fun extra() = plataforma?.let { mapOf("plataforma" to it.id.toString()) }.orEmpty()

    fun elegirPlataforma(p: Plataforma?) {
        if (p == plataforma) return
        plataforma = p
        cargar(forzar = true)
    }

    fun cargar(forzar: Boolean = false) {
        val ahora = app.ajustes.valor.value.opcionesCatalogo()
        if (empezado && !forzar && ahora == opciones) return
        empezado = true
        opciones = ahora
        fallo = false
        filas = vacias()
        carga?.cancel()
        generacion++
        carga = ambito.launch {
            val extra = extra()
            val paginas = filas.map { f -> async { runCatching { app.catalogo.fila(f.id, 0, extra) }.getOrNull() } }.awaitAll()
            filas = filas.zip(paginas).map { (f, p) -> Fila(f.id, f.titulo, p?.tarjetas.orEmpty(), p?.hayMas == true, p?.siguiente ?: 0, false) }
            fallo = filas.all { it.tarjetas.isEmpty() }
            if (enfoque.tarjeta == null) filas.firstOrNull { it.tarjetas.isNotEmpty() }?.tarjetas?.first()?.let(enfoque::enfocar)
        }
    }

    /** La página siguiente de una fila, si la hay (al acercarse al final). */
    fun mas(id: String) {
        val f = filas.firstOrNull { it.id == id }?.takeIf { it.hayMas && !it.cargando } ?: return
        cambiar(id) { Fila(it.id, it.titulo, it.tarjetas, it.hayMas, it.siguiente, true) }
        val g = generacion
        val extra = extra()
        ambito.launch {
            val p = runCatching { app.catalogo.fila(id, f.siguiente, extra) }.getOrNull()
            if (g != generacion) return@launch
            cambiar(id) {
                val nuevas = (it.tarjetas + p?.tarjetas.orEmpty()).distinctBy { t -> t.id }
                Fila(it.id, it.titulo, nuevas, p?.hayMas == true, p?.siguiente ?: it.siguiente, false)
            }
        }
    }

    private fun cambiar(id: String, f: (Fila) -> Fila) { filas = filas.map { if (it.id == id) f(it) else it } }
}

/** Una lista propia de Trakt en Mi lista: su nombre y sus carteles. */
data class FilaPropia(val id: Long, val nombre: String, val tarjetas: List<Tarjeta>)

/**
 * Mi lista con sus carteles (la watchlist trae el nombre; el cartel y la sinopsis, la ficha de TMDB) y, debajo, las
 * listas propias de Trakt, una fila cada una.
 */
class EstadoMiLista(private val app: Aplicacion, private val ambito: CoroutineScope) {
    var tarjetas by mutableStateOf<List<Tarjeta>>(emptyList())
        private set
    var listas by mutableStateOf<List<FilaPropia>>(emptyList())
        private set
    var cargando by mutableStateOf(true)
        private set
    val enfoque = Enfoque(app, ambito)
    private val fichas = HashMap<String, Tarjeta>()

    fun refrescar() {
        ambito.launch {
            pintar()
            runCatching { app.miLista.refrescar() }
            pintar()
            cargando = false
        }
    }

    private suspend fun pintar() {
        tarjetas = conFichas(app.miLista.titulos.value)
        listas = app.miLista.listas.map { l -> FilaPropia(l.id, l.nombre, conFichas(l.titulos)) }
    }

    private suspend fun conFichas(lista: List<Apuntado>): List<Tarjeta> {
        return lista.map { a ->
            ambito.async {
                fichas.getOrPut(a.id + a.serie) {
                    val ficha = a.tmdb?.let { app.fichasTmdb.ficha(if (a.serie) Tipo.SERIE else Tipo.PELICULA, it) }
                    if (ficha == null) Tarjeta(a.id, a.serie, a.nombre, detalle = a.anio?.toString(), imdb = a.imdb)
                    else FilasInicio.tarjeta(ficha.titulo)?.copy(imdb = a.imdb) ?: Tarjeta(a.id, a.serie, a.nombre)
                }
            }
        }.awaitAll()
    }
}

/** Buscar: películas y series de TMDB en castellano, mientras se escribe (con una pausa corta). */
class EstadoBuscar(private val app: Aplicacion, private val ambito: CoroutineScope) {
    var texto by mutableStateOf("")
        private set
    var peliculas by mutableStateOf<List<Tarjeta>>(emptyList())
        private set
    var series by mutableStateOf<List<Tarjeta>>(emptyList())
        private set
    var buscando by mutableStateOf(false)
        private set
    var fallo by mutableStateOf(false)
        private set
    val enfoque = Enfoque(app, ambito)
    private var trabajo: Job? = null

    fun escribir(nuevo: String) {
        texto = nuevo
        trabajo?.cancel()
        if (nuevo.isBlank()) { peliculas = emptyList(); series = emptyList(); buscando = false; fallo = false; return }
        trabajo = ambito.launch {
            delay(350)
            buscando = true
            val p = async { runCatching { app.catalogo.fila(CatalogoBalooTV.BUSCAR_PELICULAS, 0, mapOf("search" to nuevo)) }.getOrNull() }
            val s = async { runCatching { app.catalogo.fila(CatalogoBalooTV.BUSCAR_SERIES, 0, mapOf("search" to nuevo)) }.getOrNull() }
            val (rp, rs) = p.await() to s.await()
            peliculas = rp?.tarjetas.orEmpty()
            series = rs?.tarjetas.orEmpty()
            fallo = rp == null && rs == null
            buscando = false
        }
    }
}

/** Todos los estados de las pantallas, vivos mientras el programa está abierto: volver a una pestaña es inmediato. */
class Estados(val app: Aplicacion, val ambito: CoroutineScope) {
    val navegacion = Navegacion()
    val reproductor by lazy { Reproductor(app) }

    /** La ficha que se ve ahora (para el recorrido de pruebas). */
    @Volatile var fichaAbierta: app.balootv.escritorio.ui.ficha.EstadoFicha? = null
    val inicio = EstadoInicio(app, ambito)
    val portadas = Portada.entries.associateWith { EstadoPortada(app, ambito, it) }
    val miLista = EstadoMiLista(app, ambito)
    val buscar = EstadoBuscar(app, ambito)
    val ajustes = EstadoAjustes(app, ambito)
}
