package app.balootv.cerebro.ajustes

/**
 * «Créditos y licencias», iguales en el móvil, la tablet y Windows. Las frases de TMDB y Trakt son las
 * literales que piden; no se retocan. AniList y SIMKL, con la misma frase que la tele.
 */
object CreditosBalooTV {
    /** La misma que la tele (`about_gpl_attribution`). */
    const val LICENCIA = "BalooTV se basa en NuvioTV (GPL-3.0)."

    /** TMDB pide su aviso en la app que usa su API; Trakt, el suyo (en inglés, la frase exacta). */
    val CREDITOS = listOf(
        "Este producto usa la API de TMDB, pero no está respaldado ni certificado por TMDB.",
        "BalooTV usa Trakt, pero no está avalada ni certificada por Trakt.",
        "BalooTV uses Trakt but is not endorsed or certified by Trakt.",
        "Con SIMKL vinculado, lo visto y tu lista vienen de SIMKL (simkl.com), que no respalda ni certifica BalooTV.",
        "Las filas de Anime salen de AniList (anilist.co), que no respalda ni certifica BalooTV.",
    )
}
