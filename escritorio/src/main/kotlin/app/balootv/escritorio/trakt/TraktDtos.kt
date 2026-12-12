package app.balootv.escritorio.trakt

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Lo que el programa lee de Trakt: solo los campos que usa (lo demás se ignora al leer).

@Serializable
data class TraktIds(
    val trakt: Int? = null,
    val tmdb: Int? = null,
    val imdb: String? = null,
    val slug: String? = null,
)

@Serializable
data class TraktPelicula(val title: String? = null, val year: Int? = null, val ids: TraktIds? = null)

@Serializable
data class TraktSerie(val title: String? = null, val year: Int? = null, val ids: TraktIds? = null, val status: String? = null)

@Serializable
data class TraktEpisodio(
    val season: Int? = null,
    val number: Int? = null,
    val title: String? = null,
    val ids: TraktIds? = null,
)

/** `sync/watched/movies|shows`. */
@Serializable
data class TraktVisto(
    @SerialName("last_watched_at") val lastWatchedAt: String? = null,
    val movie: TraktPelicula? = null,
    val show: TraktSerie? = null,
)

/** `{movies|shows}/watched/{weekly|monthly}`. */
@Serializable
data class TraktMasVisto(val movie: TraktPelicula? = null, val show: TraktSerie? = null)

@Serializable
data class TraktEpisodioProgreso(val number: Int? = null, val completed: Boolean? = null)

@Serializable
data class TraktTemporadaProgreso(val number: Int? = null, val episodes: List<TraktEpisodioProgreso>? = null)

/** `shows/{id}/progress/watched`. */
@Serializable
data class TraktProgreso(
    val aired: Int? = null,
    val completed: Int? = null,
    @SerialName("last_watched_at") val lastWatchedAt: String? = null,
    val seasons: List<TraktTemporadaProgreso>? = null,
    @SerialName("next_episode") val nextEpisode: TraktEpisodio? = null,
    @SerialName("last_episode") val lastEpisode: TraktEpisodio? = null,
)

/** `sync/playback`: lo empezado y sin terminar. */
@Serializable
data class TraktPlayback(
    val id: Long? = null,
    val progress: Double? = null,
    @SerialName("paused_at") val pausedAt: String? = null,
    val type: String? = null,
    val movie: TraktPelicula? = null,
    val episode: TraktEpisodio? = null,
    val show: TraktSerie? = null,
)

/** Una lista propia del usuario (`users/me/lists`): su nombre, su id y cuántos títulos tiene. */
@Serializable
data class TraktListaPropia(
    val name: String? = null,
    @SerialName("item_count") val itemCount: Int? = null,
    val ids: TraktIds? = null,
)

/** `sync/watchlist` y los elementos de una lista propia. */
@Serializable
data class TraktApuntado(
    @SerialName("listed_at") val listedAt: String? = null,
    val type: String? = null,
    val movie: TraktPelicula? = null,
    val show: TraktSerie? = null,
)

@Serializable
data class TraktCodigoDispositivo(
    @SerialName("device_code") val deviceCode: String,
    @SerialName("user_code") val userCode: String,
    @SerialName("verification_url") val verificationUrl: String,
    @SerialName("expires_in") val expiresIn: Long,
    val interval: Int,
)

@Serializable
data class TraktToken(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresIn: Long,
    @SerialName("created_at") val createdAt: Long,
) {
    override fun toString() = "TraktToken(…)"
}

@Serializable
data class TraktUsuario(val username: String? = null, val ids: TraktIds? = null)

@Serializable
data class TraktAjustes(val user: TraktUsuario? = null)
