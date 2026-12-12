package app.balootv.escritorio.reproductor

/**
 * Las líneas de una fuente («4K · Castellano AAC · 15,9 GB · origen») dicen de dónde viene el enlace. Cuando ese
 * origen es una dirección (el addon no tiene nombre y se usa su dominio), no se enseña: las direcciones de las fuentes
 * son del usuario y no salen en pantalla (ni, por tanto, en una captura).
 */
object SinDirecciones {
    private val DOMINIO = Regex("""^(?:https?://)?[a-z0-9-]+(?:\.[a-z0-9-]+)+(?::\d+)?(?:/\S*)?$""", RegexOption.IGNORE_CASE)

    private val EN_TEXTO = Regex(""""?(?:https?://[^\s,)"]+|\d{1,3}(?:\.\d{1,3}){3}(?::\d+)?(?:/[^\s,)"]*)?|\b[a-z0-9-]+(?:\.[a-z0-9-]+)*\.[a-z]{2,}(?::\d+)?(?:/[^\s,)"]*)?)"?""", RegexOption.IGNORE_CASE)

    /** Un mensaje (de fallo, de una excepción) con «una fuente» donde decía una dirección. */
    fun enTexto(texto: String): String = EN_TEXTO.replace(texto, "una fuente")

    fun limpiar(linea: String): String = linea.split(" · ").filterNot { DOMINIO.matches(it.trim()) }.joinToString(" · ")
}
