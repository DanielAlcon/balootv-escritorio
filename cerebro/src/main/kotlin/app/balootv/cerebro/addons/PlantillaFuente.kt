package app.balootv.cerebro.addons

import app.balootv.cerebro.servicio.ClaveEnUso
import app.balootv.cerebro.servicio.Servicio
import app.balootv.cerebro.servicio.siglas
import java.util.Base64

/**
 * Una fuente es la dirección del manifiesto de un addon de Stremio, tal como la pega el usuario. Puede llevar el
 * marcador de un servicio ([Servicio.marcador]: `{torbox}`, `{realdebrid}`, `{premiumize}`, `{alldebrid}`) donde va su clave, para
 * que una misma lista le valga a cualquiera que lo pague: tal cual, escapado (`%7Btorbox%7D`) o dentro de una
 * configuración en base64 (lo habitual en los addons que se configuran con JSON). Copia de `PlantillaFuente` de la
 * tele (bb6562c), sin okio.
 */
object PlantillaFuente {
    private val ESCAPADO = Servicio.entries.associateWith { Regex("%7B${it.id}%7D", RegexOption.IGNORE_CASE) }
    private val PARECE_BASE64 = Regex("^[A-Za-z0-9_+-]{8,}={0,2}$")

    /** El servicio cuya clave necesita [plantilla] para funcionar; null si no necesita ninguno. */
    fun pide(plantilla: String): Servicio? = Servicio.entries.firstOrNull { contiene(plantilla, it) }

    private fun contiene(plantilla: String, s: Servicio): Boolean =
        plantilla.contains(s.marcador) || ESCAPADO.getValue(s).containsMatchIn(plantilla) ||
            plantilla.split('/', '?', '&').any { decodificar(it)?.contains(s.marcador) == true }

    // Las dos formas que se saben adaptar de un servicio a otro. Ver [variante].
    // Salen de [Servicio.entries] (el id y las siglas en minúsculas): un servicio nuevo no vuelve a pasar por aquí.
    private val IDS = Servicio.entries.joinToString("|") { it.id }
    private val CODIGOS = Servicio.entries.joinToString("|") { it.siglas.lowercase() }
    private val PARAMETRO = Regex("""(/|\||%7[Cc])($IDS)=(\{($IDS)\}|%7[Bb]($IDS)%7[Dd])""")
    private val ALMACEN = Regex("""\{\s*"c"\s*:\s*"($CODIGOS)"\s*,\s*"t"\s*:\s*"\{($IDS)\}"\s*\}""")

    /**
     * [plantilla] escrita para [para]; null si no se sabe adaptar. Si ya pide [para], tal cual. Se adaptan solo dos
     * formas, y solo si después no queda nada del servicio de antes:
     * - un parámetro en la ruta, tras `/`, `|` o `%7C`: `torbox={torbox}` ↔ `realdebrid={realdebrid}` ↔
     *   `premiumize={premiumize}` ↔ `alldebrid={alldebrid}` (también con el marcador escapado);
     * - un tramo en base64 con un JSON de «stores»: `{"c":"tb","t":"{torbox}"}` ↔ `"rd"` ↔ `"pm"` ↔ `"ad"`, codificado como
     *   el original (mismo alfabeto y relleno).
     * Una plantilla sin marcador no tiene variantes (null).
     */
    fun variante(plantilla: String, para: Servicio): String? {
        val origen = pide(plantilla) ?: return null
        if (origen == para) return plantilla
        val enRuta = PARAMETRO.replace(plantilla) { m ->
            val marcador = m.groupValues[4].ifEmpty { m.groupValues[5] }
            if (m.groupValues[2] == origen.id && marcador == origen.id) m.value.replace(origen.id, para.id) else m.value
        }
        var roto = false
        val adaptada = enRuta.split('/').joinToString("/") { trozo ->
            val texto = decodificar(trozo)
            if (texto == null || !texto.contains(origen.marcador)) return@joinToString trozo
            val nuevo = ALMACEN.replace(texto) { m ->
                if (m.groupValues[1] == origen.siglas.lowercase() && m.groupValues[2] == origen.id)
                    m.value.replace("\"${m.groupValues[1]}\"", "\"${para.siglas.lowercase()}\"").replace(origen.marcador, para.marcador)
                else m.value
            }
            if (nuevo == texto) return@joinToString trozo
            recodificar(nuevo, comoEn = trozo) ?: trozo.also { roto = true }
        }
        if (roto || contiene(adaptada, origen) || !contiene(adaptada, para)) return null
        return adaptada
    }

    /** Si [plantilla] vale para [s]: la pide o se sabe adaptar ([variante]). */
    fun valePara(plantilla: String, s: Servicio): Boolean = variante(plantilla, s) != null

    /** [texto] en base64 como [comoEn]: mismo alfabeto y relleno. null si no cabe en un tramo de ruta (saldría `/`). */
    private fun recodificar(texto: String, comoEn: String): String? {
        val bytes = texto.toByteArray(Charsets.UTF_8)
        val salida = if ('+' in comoEn) Base64.getEncoder().encodeToString(bytes) else Base64.getUrlEncoder().encodeToString(bytes)
        if ('/' in salida) return null
        return if (comoEn.endsWith('=')) salida else salida.trimEnd('=')
    }

    /** Si [plantilla] necesita la clave de algún servicio. */
    fun lleva(plantilla: String): Boolean = pide(plantilla) != null

    /** [plantilla] con la clave en uso en lugar de su marcador; los de otros servicios se quedan. */
    fun rellenar(plantilla: String, enUso: ClaveEnUso): String = rellenar(plantilla, enUso.servicio, enUso.clave)

    /** [plantilla] con la [clave] de TorBox (lo de antes de admitir otros servicios). */
    fun rellenar(plantilla: String, clave: String): String = rellenar(plantilla, Servicio.TORBOX, clave)

    fun rellenar(plantilla: String, servicio: Servicio, clave: String): String {
        val marcador = servicio.marcador
        val directo = plantilla.replace(marcador, clave).replace(ESCAPADO.getValue(servicio), clave)
        return directo.split('/').joinToString("/") { trozo ->
            val texto = decodificar(trozo)
            if (texto == null || !texto.contains(marcador)) trozo
            else codificar(texto.replace(marcador, clave), comoEn = trozo, servicio)
        }
    }

    /** Las direcciones de un texto pegado: una por línea, sin vacías, comentarios (`#`) ni repetidas. */
    fun leerLista(texto: String): List<String> =
        texto.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.distinct()

    /** Si [linea] parece la dirección de un addon (http o https, con algo detrás); para avisar al pegarla. */
    fun pareceDireccion(linea: String): Boolean =
        Regex("^https?://[^\\s/]+\\.[^\\s/]+(/\\S*)?$", RegexOption.IGNORE_CASE).matches(linea.trim())

    private fun decodificar(trozo: String): String? {
        if (!PARECE_BASE64.matches(trozo)) return null
        val bytes = runCatching {
            if ('+' in trozo) Base64.getDecoder().decode(trozo) else Base64.getUrlDecoder().decode(trozo)
        }.getOrNull() ?: return null
        val texto = runCatching { Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString() }
            .getOrNull() ?: return null
        // Solo cuenta si es texto de verdad: un trozo cualquiera de URL decodifica a bytes sin sentido.
        return texto.takeIf { t -> t.isNotEmpty() && t.all { it == '\n' || it == '\t' || it >= ' ' } }
    }

    /**
     * TorBox, como siempre: cambiar su regla cambiaría la dirección de fuentes ya guardadas. Los demás servicios:
     * con `-` o `_` el original era base64 para URL y se respeta, con su relleno solo si lo llevaba; si no, base64
     * estándar y siempre con su relleno, porque algún addon da error 500 sin el `=` que le toca con claves de otra
     * longitud que la de TorBox.
     */
    private fun codificar(texto: String, comoEn: String, servicio: Servicio): String {
        val bytes = texto.toByteArray(Charsets.UTF_8)
        if (servicio == Servicio.TORBOX) {
            val urlSegura = '+' !in comoEn
            // Sin '=' al final puede ser que no lo necesitara: el base64 estándar se rellena si su longitud lo admite.
            val conRelleno = comoEn.endsWith('=') || (!urlSegura && comoEn.length % 4 == 0)
            val salida = if (urlSegura) Base64.getUrlEncoder().encodeToString(bytes) else Base64.getEncoder().encodeToString(bytes)
            return if (conRelleno) salida else salida.trimEnd('=')
        }
        if ('-' !in comoEn && '_' !in comoEn) return Base64.getEncoder().encodeToString(bytes)
        val salida = Base64.getUrlEncoder().encodeToString(bytes)
        return if (comoEn.endsWith('=')) salida else salida.trimEnd('=')
    }
}
