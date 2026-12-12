package app.balootv.cerebro.servicio

/**
 * AllDebrid bloquea la clave (`AUTH_BLOCKED`) la primera vez que la usa el servidor de cada fuente y manda un correo
 * para autorizar ese acceso. Hasta que el usuario pulsa el enlace del correo, esa fuente responde 500 al pedirle la
 * lista (con `AUTH_BLOCKED` en el cuerpo) o, al abrir un enlace, redirige a un vídeo de aviso
 * (`blocked_access_v2.mp4`, `error_unexpected.mp4`). Comprobado con una cuenta real.
 */
object AutorizacionAllDebrid {
    const val TEXTO = "AllDebrid te ha mandado un correo para autorizar el acceso. Ábrelo, pulsa el enlace y vuelve a probar."

    /** Con `error_unexpected`: puede ser el bloqueo o un fallo de ese archivo; no se sabe cuál. */
    const val TEXTO_ARCHIVO = "AllDebrid no ha podido abrir este archivo. Si te ha llegado un correo suyo para " +
        "autorizar el acceso, ábrelo, pulsa el enlace y vuelve a probar."

    /** Lo que se dice al guardar la clave, y que se recuerda con la clave ya funcionando. */
    const val AL_GUARDAR = "La primera vez que cada fuente use tu clave, AllDebrid te mandará un correo para " +
        "autorizarla. Ábrelo y pulsa el enlace."
    const val RECORDATORIO = "Si una fuente falla, mira tu correo. AllDebrid pide autorizar cada fuente la primera vez."

    /** Si [cuerpo] (la respuesta de una fuente o de AllDebrid) es el bloqueo. */
    fun enCuerpo(cuerpo: String?): Boolean = cuerpo?.contains("AUTH_BLOCKED") == true
}
