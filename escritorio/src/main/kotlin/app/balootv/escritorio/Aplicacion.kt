package app.balootv.escritorio

import app.balootv.escritorio.datos.AlmacenCifrado
import app.balootv.escritorio.datos.Carpetas
import app.balootv.escritorio.datos.Cifrador
import app.balootv.escritorio.datos.CifradorDpapi
import app.balootv.escritorio.datos.CifradorLlaveroMac
import app.balootv.escritorio.datos.Cuenta
import app.balootv.escritorio.datos.PuntosLocales
import app.balootv.escritorio.reproductor.BuscadorSiguiente
import app.balootv.escritorio.reproductor.DatosFuentes
import app.balootv.escritorio.reproductor.Seguimiento
import app.balootv.escritorio.reproductor.SeguimientoLocal
import app.balootv.cerebro.MotorFuentes
import app.balootv.cerebro.addons.ClienteAddons
import app.balootv.cerebro.addons.FuentesUsuario
import app.balootv.cerebro.fuentes.Origenes
import app.balootv.cerebro.fuentes.Preferencias
import app.balootv.cerebro.reproduccion.ClienteIntroDb
import app.balootv.cerebro.reproduccion.ClienteOpenSubtitles
import app.balootv.cerebro.servicio.CuentaServicio
import app.balootv.cerebro.servicio.Resolutor
import app.balootv.escritorio.catalogo.CatalogoBalooTV
import app.balootv.cerebro.catalogo.ClienteTmdbCatalogo
import app.balootv.cerebro.catalogo.ClienteTraktMasVisto
import app.balootv.escritorio.episodios.BuscadorSiguienteCinemeta
import app.balootv.escritorio.episodios.ClienteCinemeta
import app.balootv.escritorio.inicio.ClienteTmdbInicio
import app.balootv.escritorio.inicio.MiLista
import app.balootv.escritorio.inicio.RepositorioInicio
import app.balootv.escritorio.inicio.RepositorioSeguir
import app.balootv.escritorio.inicio.VistosLocales
import app.balootv.escritorio.simkl.AlmacenSimkl
import app.balootv.escritorio.simkl.RepositorioSimkl
import app.balootv.escritorio.simkl.SeguimientoDeCuenta
import app.balootv.escritorio.simkl.SeguimientoSimkl
import app.balootv.escritorio.simkl.VinculacionSimkl
import app.balootv.escritorio.tmdb.DatosFuentesTmdb
import app.balootv.escritorio.tmdb.Notas
import app.balootv.escritorio.trakt.AlmacenSesion
import app.balootv.escritorio.trakt.ClienteTrakt
import app.balootv.escritorio.trakt.RepositorioTrakt
import app.balootv.escritorio.trakt.SeguimientoTrakt
import app.balootv.escritorio.trakt.Vinculacion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Las piezas del programa, hechas a mano (en el escritorio no hay Hilt): una por programa, creadas al arrancar.
 */
open class Aplicacion(
    val carpeta: File = Carpetas.datos(),
    cifrador: Cifrador = if (Plataforma.esMac) CifradorLlaveroMac() else CifradorDpapi(),
) {
    init {
        // Antes que nada del motor: la lista de orígenes configurable al compilar.
        Origenes.fijar(Origenes.leer(Construccion.ORIGENES))
    }

    val almacen = AlmacenCifrado(carpeta, cifrador)
    val cuenta = Cuenta(almacen)
    val puntos = PuntosLocales(carpeta)

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    val motor = MotorFuentes(
        ClienteAddons(http, AGENTE), Resolutor(http, AGENTE) { cuenta.enUso.servicio.nombre },
        servicios = { cuenta.servicios.value.orden },
    ) {
        FuentesUsuario.para(cuenta.fuentes.value, cuenta.servicios.value)
    }
    val openSubtitles = ClienteOpenSubtitles(http, agente = AGENTE)
    val introDb = ClienteIntroDb(http, agente = AGENTE)
    val cuentaServicio = CuentaServicio(http, AGENTE)

    /** El PC decodifica 4K, HEVC y Dolby Vision con mpv (lo pasa a la pantalla que haya): las de la tele. */
    open val preferencias: () -> Preferencias = { Preferencias() }

    val vistos = VistosLocales(carpeta)
    val ajustes = app.balootv.escritorio.datos.Ajustes(carpeta)
    open val actualizador by lazy {
        app.balootv.escritorio.actualizador.Actualizador(
            http, Construccion.ACTUALIZACIONES_URL, Construccion.VERSION, File(cache, "actualizacion"), soloHttps = !Carpetas.esDesarrollo(),
        )
    }
    val cache: File by lazy { Carpetas.cache(carpeta) }

    val sesionTrakt = AlmacenSesion(almacen)
    val clienteTrakt by lazy { ClienteTrakt(http, Construccion.TRAKT_CLIENT_ID, sesionTrakt) }
    val trakt by lazy { RepositorioTrakt(clienteTrakt) }
    // Una cuenta a la vez: al vincular una, la otra se desvincula en este PC.
    val vinculacion: Vinculacion by lazy { Vinculacion(clienteTrakt, Construccion.TRAKT_CLIENT_ID, ambito, alVincular = { cambioDeCuenta { vinculacionSimkl.desvincular() } }) }

    /** Al vincular una cuenta: se desvincula la otra y Mi lista deja de enseñar la de antes. */
    private fun cambioDeCuenta(desvincularOtra: () -> Unit) {
        desvincularOtra()
        kotlinx.coroutines.runBlocking { miLista.olvidarTitulos() }
    }

    val sesionSimkl = AlmacenSimkl(almacen)
    val configSimkl = app.balootv.cerebro.simkl.ConfigSimkl(Construccion.SIMKL_CLIENT_ID, if (Plataforma.esMac) "macos" else "windows", Construccion.VERSION)
    val clienteSimkl by lazy { app.balootv.cerebro.simkl.ClienteSimkl(configSimkl, sesionSimkl, http = http) }
    val simkl by lazy { RepositorioSimkl(clienteSimkl, sesionSimkl) }
    val vinculacionSimkl: VinculacionSimkl by lazy {
        val vinculo = app.balootv.cerebro.simkl.VinculoSimkl(clienteSimkl)
        VinculacionSimkl(sesionSimkl, configSimkl.disponible, { vinculo.vincular(it) }, ambito, alVincular = { cambioDeCuenta { vinculacion.desvincular() } })
    }

    val fichasTmdb by lazy { ClienteTmdbInicio.deLaApp(http, cache, Construccion.TMDB_API_KEY) }
    val catalogo by lazy {
        CatalogoBalooTV(
            ClienteTmdbCatalogo.deLaApp(http, cache, Construccion.TMDB_API_KEY),
            opciones = { ajustes.valor.value.opcionesCatalogo() },
            masVisto = ClienteTraktMasVisto.deLaApp(http, cache, Construccion.TRAKT_CLIENT_ID),
            // Las filas de Anime, de AniList; lo cruzado con TMDB se guarda en la carpeta de datos, no en la caché. Con
            // su propio cliente de TMDB: las búsquedas del primer día no deben hacer esperar a las filas.
            anime = app.balootv.cerebro.catalogo.AniListAnime(
                app.balootv.cerebro.catalogo.AniListAnime.pedirPorHttp(http),
                ClienteTmdbCatalogo.deLaApp(http, cache, Construccion.TMDB_API_KEY, "balootv_tmdb_anilist", 5),
                carpeta,
            ),
        )
    }
    /** El logo de la plataforma en los carteles: lo que TMDB dice de cada título, guardado tres días. */
    val logos by lazy {
        app.balootv.cerebro.catalogo.LogosPlataforma(
            app.balootv.cerebro.catalogo.ClienteTmdbPlataformas.deLaApp(http, cache, Construccion.TMDB_API_KEY),
        )
    }
    val cinemeta by lazy { ClienteCinemeta(http) }
    val fichas by lazy { app.balootv.escritorio.ficha.ClienteFicha(http, Construccion.TMDB_API_KEY) }
    val notas by lazy { Notas(http, Construccion.TMDB_API_KEY, cinemeta) }
    val inicio by lazy { RepositorioInicio(carpeta, trakt, fichasTmdb, vistos) }
    val miLista by lazy { MiLista(carpeta, trakt, simkl) }
    val seguir by lazy { RepositorioSeguir(trakt, puntos, vistos, cinemeta, simkl) }

    /** Para lo que sigue vivo mientras el programa está abierto (la vinculación de Trakt o de SIMKL). */
    val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    open val seguimiento: Seguimiento by lazy {
        SeguimientoDeCuenta(
            SeguimientoTrakt(trakt, SeguimientoLocal(puntos, vistos), puntos, carpeta),
            SeguimientoSimkl(simkl, SeguimientoLocal(puntos, vistos), puntos, carpeta),
        ) { sesionSimkl.conCuenta }
    }
    open val buscadorSiguiente: BuscadorSiguiente by lazy { BuscadorSiguienteCinemeta(cinemeta) }
    open val datosFuentes: DatosFuentes by lazy { DatosFuentesTmdb(http, Construccion.TMDB_API_KEY) }

    companion object {
        val AGENTE = "BalooTV-escritorio/${Construccion.VERSION}"
    }
}
