package app.balootv.cerebro.fuentes

import app.balootv.cerebro.servicio.AutorizacionAllDebrid
import app.balootv.cerebro.servicio.Resolucion
import app.balootv.cerebro.servicio.Servicio

/**
 * Si la fuente elegida sola falla al abrir, se pasa a otra solo si el selector, vuelto a preguntar sin las que ya
 * fallaron, elegiría una por sí mismo (`SaltoFuente.siguiente`). Lo sin confirmar, lo dudoso y lo
 * no cacheado quedan en la lista para elegirlos a mano: nunca se saltan solos.
 *
 * Con varios servicios: primero otra del mismo servicio que falló ([actual]); agotado ese, el
 * siguiente en [orden] (el mismo archivo en otro servicio sí vale: su enlace es otro). Los servicios de [caidos]
 * (clave rechazada, caducada, límite) se saltan enteros.
 */
object SaltoFuente {
    fun siguiente(
        lista: List<Puntuado>,
        p: Peticion,
        pref: Preferencias,
        fallidas: Set<String>,
        orden: List<Servicio> = emptyList(),
        actual: Servicio? = null,
        caidos: Set<Servicio> = emptySet(),
    ): Puntuado? {
        val quedan = lista.map { it.candidato }
            .filter { c -> c.enlace?.url?.let { it !in fallidas } != false }
            .filter { it.servicio !in caidos }
        val porOrden = (listOfNotNull(actual) + orden).distinct().filter { it !in caidos }
        return (PrioridadServicios.elegir(quedan, porOrden, p, pref) as? Eleccion.Elegido)?.mejor
    }

    /** Qué hacer cuando falla al abrirse un candidato elegido solo. */
    enum class Accion {
        /** Otro candidato: del mismo servicio si queda, si no del siguiente. */
        OTRA_FUENTE,
        /** La cuenta del servicio falló: se salta el servicio entero. */
        OTRO_SERVICIO,
        /** Sin red, o un fallo que otra fuente no arregla: no se salta. */
        NINGUNA,
    }

    fun accion(r: Resolucion): Accion = when (r) {
        is Resolucion.Lista -> Accion.NINGUNA
        Resolucion.NoEnCache -> Accion.OTRA_FUENTE
        is Resolucion.Fallo -> when (r.alcance) {
            Resolucion.Alcance.ARCHIVO -> Accion.OTRA_FUENTE
            Resolucion.Alcance.CUENTA -> Accion.OTRO_SERVICIO
            Resolucion.Alcance.RED -> Accion.NINGUNA
        }
    }
}

/**
 * Lo que se lleva del salto automático en una reproducción o una descarga: qué enlaces fallaron, qué servicios
 * cayeron y cuántos saltos van. Tope: [MAX_POR_SERVICIO] saltos dentro de un servicio y [MAX_TOTAL] en total, para que
 * quepa al menos un salto de servicio, y nunca más de [MAX_MS] probando.
 */
class IntentosFuente(private val orden: List<Servicio>, private val reloj: () -> Long = System::currentTimeMillis) {
    private val fallidas = mutableSetOf<String>()
    private val caidos = mutableSetOf<Servicio>()
    private val porServicio = mutableMapOf<Servicio?, Int>()
    private var total = 0
    private var desde: Long? = null
    private var ultimo: Long? = null

    /** Si algún enlace de esta reproducción ha caído en el bloqueo por correo de AllDebrid. */
    private var porAutorizar = false

    /**
     * Lo que se dice al rendirse con [causa] (la del último fallo): si algún enlace pedía autorizar el acceso por
     * correo, eso, que es lo que el usuario puede arreglar; si no, [causa]. Un corte de red al final ([ultimo] con
     * alcance RED) se dice tal cual: el correo no lo arregla.
     */
    fun textoFinal(causa: String, ultimo: Resolucion? = null): String =
        if (porAutorizar && !esDeRed(ultimo)) AutorizacionAllDebrid.TEXTO else causa

    val huboBloqueo: Boolean get() = porAutorizar

    /**
     * El candidato al que saltar tras fallar [c] con [r]; null si no se salta (sin red, tope alcanzado o nada que el
     * selector elegiría solo). Si devuelve uno, ya cuenta como salto.
     */
    fun tras(c: Candidato, r: Resolucion, lista: List<Puntuado>, p: Peticion, pref: Preferencias): Puntuado? {
        c.enlace?.url?.let { fallidas += it }
        if ((r as? Resolucion.Fallo)?.porAutorizar == true) porAutorizar = true
        val accion = SaltoFuente.accion(r)
        val ahora = reloj()
        // Un fallo mucho después del anterior (el enlace que caduca con la película ya sonando) es otra tanda de
        // intentos: los topes vuelven a empezar. Lo que ya falló y los servicios caídos se siguen recordando.
        if (ultimo?.let { ahora - it > MAX_MS } == true) {
            desde = null; total = 0; porServicio.clear()
        }
        ultimo = ahora
        val empezo = desde ?: ahora.also { desde = it }
        if (accion == SaltoFuente.Accion.NINGUNA || total >= MAX_TOTAL || ahora - empezo > MAX_MS) return null
        if (accion == SaltoFuente.Accion.OTRO_SERVICIO) c.servicio?.let { caidos += it }
        // Agotados los saltos de un servicio, se sigue en el siguiente y no se vuelve a él en esta tanda.
        val agotados = porServicio.filterValues { it >= MAX_POR_SERVICIO }.keys.filterNotNull()
        val sigue = c.servicio.takeIf { accion == SaltoFuente.Accion.OTRA_FUENTE && it !in agotados }
        val otra = SaltoFuente.siguiente(lista, p, pref, fallidas, orden, sigue, caidos + agotados) ?: return null
        total++
        porServicio[otra.candidato.servicio] = (porServicio[otra.candidato.servicio] ?: 0) + 1
        return otra
    }

    companion object {
        internal fun esDeRed(r: Resolucion?): Boolean = (r as? Resolucion.Fallo)?.alcance == Resolucion.Alcance.RED

        const val MAX_POR_SERVICIO = 2
        const val MAX_TOTAL = 4
        /** Desde el primer fallo: pasado un minuto probando, se para y se dice qué pasa. */
        const val MAX_MS = 60_000L
    }
}

/**
 * Resolver con el salto solo de [IntentosFuente], para lo que no tiene pantalla delante (las descargas):
 * se prueba [primero] y, mientras falle y haya otro que el selector elegiría solo, el siguiente (mismo servicio,
 * luego el siguiente servicio). Devuelve lo último probado y cómo fue.
 */
object ResolverConSalto {
    data class Resultado(val elegido: Puntuado, val resolucion: Resolucion)

    suspend fun resolver(
        primero: Puntuado,
        lista: List<Puntuado>,
        p: Peticion,
        pref: Preferencias,
        orden: List<Servicio>,
        resolver: suspend (Candidato) -> Resolucion,
    ): Resultado {
        val intentos = IntentosFuente(orden)
        var actual = primero
        while (true) {
            val r = resolver(actual.candidato)
            if (r is Resolucion.Lista) return Resultado(actual, r)
            actual = intentos.tras(actual.candidato, r, lista, p, pref) ?: return Resultado(actual, final(r, intentos))
        }
    }

    /** Al rendirse: si algún enlace pedía autorizar por correo, ese aviso en vez del último fallo. */
    private fun final(r: Resolucion, intentos: IntentosFuente): Resolucion =
        if (r is Resolucion.Lista || !intentos.huboBloqueo || IntentosFuente.esDeRed(r)) r
        else Resolucion.Fallo(AutorizacionAllDebrid.TEXTO, (r as? Resolucion.Fallo)?.alcance ?: Resolucion.Alcance.ARCHIVO, porAutorizar = true)
}
