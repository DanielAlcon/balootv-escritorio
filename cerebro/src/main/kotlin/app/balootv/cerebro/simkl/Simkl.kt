package app.balootv.cerebro.simkl

import java.time.Instant

/**
 * SIMKL, lo que comparten el móvil y Windows: la app registrada en simkl.com (AUTH V2, «TV, devices & command line»,
 * sin secreto ni redirección; se vincula con código) y lo que pide cada petición. [clientId] entra al compilar
 * (`SIMKL_CLIENT_ID`); vacío, SIMKL sale como no disponible y no se llama a nada.
 */
data class ConfigSimkl(
    val clientId: String,
    /** `app-name`: corto y en minúsculas. */
    val appName: String,
    /** `app-version`: la versión de la app que llama. */
    val appVersion: String,
    val base: String = BASE,
) {
    val disponible: Boolean get() = clientId.isNotBlank()

    /** Descriptivo, como pide SIMKL (`nombre/versión`). */
    val userAgent: String get() = "BalooTV-$appName/$appVersion"

    override fun toString() = "ConfigSimkl(appName=$appName, appVersion=$appVersion, disponible=$disponible)"

    companion object {
        const val BASE = "https://api.simkl.com"
    }
}

/**
 * La sesión de SIMKL de un aparato: cada aparato vincula la suya (si dos procesos renuevan el mismo permiso se cortan
 * entre sí). El de acceso dura 7 días y el de renovación 180, que se alargan con cada renovación. [idCuenta] es el
 * `account.id` (para no subir lo de una cuenta a otra y para las listas personales); [plan], `free`, `pro` o `vip`.
 */
data class SesionSimkl(
    val accessToken: String,
    val refreshToken: String,
    val caducaEn: Instant,
    val usuario: String,
    val idCuenta: Long?,
    val plan: String? = null,
) {
    /**
     * La cuenta, para la cola de escrituras: `simkl:<id>` o, sin id, el nombre. Sin ninguno de los dos (no se pudieron
     * leer los ajustes al vincular), null: no se sabe de quién es y no se borra nada de otra cuenta por ella.
     */
    val cuenta: String? get() = idCuenta?.let { "simkl:$it" } ?: usuario.takeIf { it.isNotBlank() }?.let { "simkl:$it" }

    // Nunca con los tokens dentro.
    override fun toString() = "SesionSimkl(usuario=$usuario, caducaEn=$caducaEn, plan=$plan)"
}

/** Dónde guarda cada app su sesión (cifrada). El cliente la lee, la renueva y la marca caducada. */
interface AlmacenSesionSimkl {
    suspend fun leer(): SesionSimkl?
    suspend fun guardar(sesion: SesionSimkl)

    /** SIMKL rechazó la renovación: hay que volver a vincular. Lo local y la cola se quedan. */
    suspend fun marcarCaducada()
}

/** Lo que puede salir mal al hablar con SIMKL. Ningún mensaje lleva tokens. */
sealed class FalloSimkl(mensaje: String, causa: Throwable? = null) : Exception(mensaje, causa) {
    /** Sin red: se reintenta con la red. */
    class SinRed(causa: Throwable) : FalloSimkl("Sin conexión con SIMKL", causa)

    /** SIMKL caído (5xx): como sin red. */
    class Caido(val codigo: Int) : FalloSimkl("SIMKL respondió $codigo")

    /**
     * Demasiado deprisa: 429 `rate_limit`, o 400 `RATE_LIMIT` (otra escritura de la cuenta aún en curso, un cerrojo de
     * 20 s). Se reintenta al poco; no es la cuota.
     */
    class Ritmo : FalloSimkl("SIMKL pide ir más despacio")

    /**
     * La cuota del día de la cuenta, gastada (429 `user_limit_exceeded`; 500 peticiones en la gratis, sumando todas
     * sus apps). Como el 420 de Trakt: es límite, no fallo. [reintentarEnS], lo que falta hasta el corte de cuota.
     */
    class CuotaAgotada(val reintentarEnS: Long?) : FalloSimkl("Cuota diaria de SIMKL agotada")

    /** No hay sesión. */
    class SinSesion : FalloSimkl("SIMKL no está vinculado")

    /** La renovación falló del todo: hay que volver a vincular. */
    class SesionCaducada : FalloSimkl("La sesión de SIMKL ha caducado")

    /** SIMKL no conoce el título (`not_found` o 404 `id_err`). */
    class NoEncontrado : FalloSimkl("SIMKL no conoce el título")

    /** Otro 4xx: [error] es el identificador de SIMKL, si lo dio. */
    class Rechazo(val codigo: Int, val error: String?) : FalloSimkl("SIMKL respondió $codigo${error?.let { " ($it)" } ?: ""}")
}

/** Película o serie (el anime va como serie: SIMKL lo encuentra por los ids de TMDB e IMDb). */
enum class MedioSimkl { PELICULA, SERIE }

/** Un título para escribir en SIMKL, con todo lo que se sepa de él (SIMKL usa el primer id que reconoce). */
data class TituloSimkl(
    val medio: MedioSimkl,
    val tmdb: Int?,
    val imdb: String? = null,
    val titulo: String? = null,
    val anio: Int? = null,
)

/** Un episodio en la numeración de TMDB (temporada y número). */
data class EpisodioSimkl(val temporada: Int, val numero: Int)

/** El mismo título: por TMDB o, si falta, por IMDb, y del mismo medio. */
fun TituloSimkl.mismo(otro: TituloSimkl): Boolean =
    medio == otro.medio && ((tmdb != null && tmdb == otro.tmdb) || (!imdb.isNullOrBlank() && imdb == otro.imdb))
