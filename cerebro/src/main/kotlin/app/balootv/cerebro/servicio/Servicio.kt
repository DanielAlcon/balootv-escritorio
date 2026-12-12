package app.balootv.cerebro.servicio

/**
 * Los servicios que preparan los enlaces de vídeo. Las fuentes llevan [marcador] donde va la clave del servicio
 * (`{torbox}`, `{realdebrid}`, `{premiumize}`, `{alldebrid}`): una lista escrita para un servicio vale para cualquiera que lo pague.
 * [id] es como se guarda en el aparato; no se cambia. [web]: donde se renueva la suscripción. [dondeClave]: dónde
 * encuentra el usuario la clave que se pega. Los mismos que en la tele.
 */
enum class Servicio(val id: String, val nombre: String, val web: String, val dondeClave: String) {
    TORBOX("torbox", "TorBox", "torbox.app", "Está en tu cuenta de TorBox, en Ajustes › API."),
    REAL_DEBRID("realdebrid", "Real-Debrid", "real-debrid.com", "Está en real-debrid.com/apitoken."),
    PREMIUMIZE("premiumize", "Premiumize", "premiumize.me", "Está en premiumize.me/account, en «API Key»."),
    ALLDEBRID("alldebrid", "AllDebrid", "alldebrid.com", "Está en alldebrid.com/apikeys, en «API key»."),
    ;

    val marcador: String get() = "{$id}"

    companion object {
        /** El servicio guardado; sin ninguno (instalaciones antiguas) es TorBox. */
        fun deId(id: String?): Servicio = entries.firstOrNull { it.id == id } ?: TORBOX
    }
}

/** El servicio elegido y su clave; clave vacía = sin vincular. */
data class ClaveEnUso(val servicio: Servicio = Servicio.TORBOX, val clave: String = "") {
    val vinculada: Boolean get() = clave.isNotBlank()
}

/** Las siglas que lleva cada resultado en «Cambiar fuente» (TB, RD, PM, AD). También es el código del servicio en las fuentes con «stores». */
val Servicio.siglas: String
    get() = when (this) {
        Servicio.TORBOX -> "TB"
        Servicio.REAL_DEBRID -> "RD"
        Servicio.PREMIUMIZE -> "PM"
        Servicio.ALLDEBRID -> "AD"
    }

/**
 * Los servicios activos (los que tienen clave), en el orden de prioridad que eligió el usuario. Se usa el
 * primero que tenga el título en caché; los siguientes, si el primero no lo tiene o falla. Sin servicios repetidos ni
 * claves vacías: lo que llegue así se quita al construirlo.
 */
class ServiciosEnUso(activos: List<ClaveEnUso> = emptyList()) {
    val activos: List<ClaveEnUso> = activos
        .map { it.copy(clave = it.clave.trim()) }
        .filter { it.vinculada }
        .distinctBy { it.servicio }

    /** Los servicios, en orden. */
    val orden: List<Servicio> get() = activos.map { it.servicio }
    val primero: ClaveEnUso? get() = activos.firstOrNull()
    val vinculado: Boolean get() = activos.isNotEmpty()

    fun clave(s: Servicio): String? = activos.firstOrNull { it.servicio == s }?.clave
    fun activo(s: Servicio): Boolean = activos.any { it.servicio == s }

    /** El puesto de [s] (0 = el primero); null si no está activo. */
    fun puesto(s: Servicio): Int? = activos.indexOfFirst { it.servicio == s }.takeIf { it >= 0 }

    /** Con [s] y su [clave]: si ya estaba, en su puesto; si no, al final. Clave vacía = quitarlo. */
    fun con(s: Servicio, clave: String?): ServiciosEnUso {
        val limpia = clave?.trim().orEmpty()
        if (limpia.isEmpty()) return sin(s)
        return if (activo(s)) ServiciosEnUso(activos.map { if (it.servicio == s) ClaveEnUso(s, limpia) else it })
        else ServiciosEnUso(activos + ClaveEnUso(s, limpia))
    }

    fun sin(s: Servicio): ServiciosEnUso = ServiciosEnUso(activos.filter { it.servicio != s })

    /** [s] un puesto antes ([paso] = -1) o después (+1); en el borde se queda donde está. */
    fun mover(s: Servicio, paso: Int): ServiciosEnUso {
        val i = puesto(s) ?: return this
        val j = (i + paso).coerceIn(0, activos.lastIndex)
        if (i == j) return this
        val lista = activos.toMutableList()
        lista.add(j, lista.removeAt(i))
        return ServiciosEnUso(lista)
    }

    override fun equals(other: Any?) = other is ServiciosEnUso && other.activos == activos
    override fun hashCode() = activos.hashCode()
    override fun toString() = "ServiciosEnUso(${orden.joinToString { it.id }})" // sin las claves: no van a ningún log

    companion object {
        /** Lo de antes de admitir varios: un servicio y su clave (vacía = ninguno). */
        fun de(enUso: ClaveEnUso) = ServiciosEnUso(listOf(enUso))

        /**
         * El orden guardado ([ids] separados por comas) con las claves de cada servicio. Un servicio con clave que
         * no esté en el orden va al final (en el orden de [Servicio]); uno del orden sin clave no cuenta.
         */
        fun leer(ids: String?, claves: Map<Servicio, String>): ServiciosEnUso {
            val orden = ids.orEmpty().split(',').mapNotNull { id -> Servicio.entries.firstOrNull { it.id == id.trim() } }
            val todos = (orden + Servicio.entries).distinct()
            return ServiciosEnUso(todos.mapNotNull { s -> claves[s]?.let { ClaveEnUso(s, it) } })
        }

        /** El orden para guardarlo: los ids separados por comas. */
        fun escribir(s: ServiciosEnUso): String = s.orden.joinToString(",") { it.id }
    }
}
