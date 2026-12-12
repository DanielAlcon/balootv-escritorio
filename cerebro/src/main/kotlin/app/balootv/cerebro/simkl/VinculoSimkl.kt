package app.balootv.cerebro.simkl

import kotlinx.coroutines.delay
import java.time.Instant

/** Por qué no se ha podido vincular, ya dicho para el usuario. */
class FalloVinculo(mensaje: String) : Exception(mensaje)

/**
 * La vinculación por código (device code de AUTH V2), igual en el móvil y en Windows: se pide un código, se enseña
 * ([alCodigo]) y se pregunta cada `interval` segundos hasta que se aprueba en simkl.com/pin.
 *
 * - `authorization_pending`: aún no (también si se rechazó: SIMKL no avisa de un «no»). Sin red, también se sigue.
 * - `slow_down`: 5 s más de espera, y se espera de verdad.
 * - `expired_token`, o pasado el plazo del código: caducado, se pide otro.
 * - `invalid_client`: la app no vale (el identificador no es de una app V2); no se insiste.
 *
 * Con los tokens se leen el nombre y el id de la cuenta (si fallan, la vinculación vale igual) y se devuelve la sesión,
 * sin guardarla: la guarda la app, que antes desconecta Trakt y vacía lo de la cuenta anterior.
 */
class VinculoSimkl(
    private val cliente: ClienteSimkl,
    private val reloj: () -> Instant = Instant::now,
    private val esperar: suspend (ms: Long) -> Unit = { delay(it) },
) {

    suspend fun vincular(alCodigo: suspend (codigo: String, url: String, urlCompleta: String?, caducaEn: Instant) -> Unit): SesionSimkl {
        val codigo = try {
            cliente.pedirCodigo()
        } catch (e: FalloSimkl.SinRed) {
            throw FalloVinculo(SIN_RED)
        } catch (e: FalloSimkl.Rechazo) {
            throw FalloVinculo(if (e.codigo == 401) APP_NO_VALE else "SIMKL no ha dado un código (error ${e.codigo}).")
        } catch (e: FalloSimkl) {
            throw FalloVinculo("SIMKL no ha dado un código. Inténtalo otra vez en un rato.")
        }
        val caducaEn = reloj().plusSeconds(codigo.caducaEnS)
        alCodigo(codigo.userCode, codigo.url, codigo.urlCompleta, caducaEn)
        var intervaloS = codigo.intervaloS.coerceAtLeast(1)
        while (true) {
            esperar(intervaloS * 1_000)
            if (!reloj().isBefore(caducaEn)) throw FalloVinculo(CADUCADO)
            val sondeo = try {
                cliente.sondear(codigo.deviceCode)
            } catch (e: FalloSimkl.SinRed) {
                continue
            } catch (e: FalloSimkl.Caido) {
                continue
            }
            when (sondeo) {
                Sondeo.Pendiente -> Unit
                Sondeo.MasDespacio -> intervaloS += 5
                Sondeo.Caducado -> throw FalloVinculo(CADUCADO)
                Sondeo.ClienteInvalido -> throw FalloVinculo(APP_NO_VALE)
                is Sondeo.Otro -> throw FalloVinculo("SIMKL ha respondido con un error (${sondeo.codigo}). Pide otro código.")
                is Sondeo.Aprobado -> return terminar(sondeo.tokens)
            }
        }
    }

    private suspend fun terminar(tokens: TokensSimkl): SesionSimkl {
        if (!tokens.escritura) throw FalloVinculo(SOLO_LECTURA)
        val ajustes = try {
            cliente.ajustes(tokens.accessToken)
        } catch (e: FalloSimkl) {
            null
        }
        return SesionSimkl(
            accessToken = tokens.accessToken,
            refreshToken = tokens.refreshToken,
            caducaEn = reloj().plusSeconds(tokens.duraS),
            usuario = ajustes?.nombre.orEmpty(),
            idCuenta = ajustes?.idCuenta,
            plan = ajustes?.plan,
        )
    }

    companion object {
        const val SIN_RED = "No hay conexión con SIMKL. Inténtalo otra vez."
        const val CADUCADO = "El código ha caducado. Pide otro."
        const val APP_NO_VALE = "SIMKL no reconoce esta app. Hay que revisar su identificador."
        const val SOLO_LECTURA = "SIMKL solo ha dado permiso para leer. Vincula otra vez y acepta todo."
    }
}

/** Dónde retomar: lo de este aparato o lo de SIMKL (o Trakt), el que se guardó después. */
object Reanudar {

    /** Un punto en %, con cuándo se guardó. */
    data class Punto(val progreso: Double, val en: Instant)

    /**
     * El punto de [local] si es más reciente que [remoto] (o no hay remoto) y, si no, el remoto. [remoto] tiene que ser
     * del mismo título y episodio ([PausadoSimkl.corresponde]); uno de otro no se pasa. Sin ninguno, null.
     */
    fun elegir(local: Punto?, remoto: Punto?): Punto? = when {
        local == null -> remoto
        remoto == null -> local
        local.en.isBefore(remoto.en) -> remoto
        else -> local
    }

    /**
     * El punto en milisegundos con la duración del vídeo. Sin duración (aún no se sabe), null: el reproductor lo
     * convierte cuando la sepa.
     */
    fun enMs(punto: Punto?, duracionMs: Long?): Long? {
        punto ?: return null
        if (duracionMs == null || duracionMs <= 0) return null
        return (punto.progreso.coerceIn(0.0, 100.0) / 100 * duracionMs).toLong()
    }
}
