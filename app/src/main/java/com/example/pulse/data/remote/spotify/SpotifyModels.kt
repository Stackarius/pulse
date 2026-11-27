package com.example.pulse.data.remote.spotify

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class SpotifyTokenResponse(
    @Json(name = "access_token") val accessToken: String?,
    @Json(name = "token_type") val tokenType: String?,
    @Json(name = "expires_in") val expiresIn: Int?
)

@JsonClass(generateAdapter = true)
data class SpotifySearchResponse(
    @Json(name = "tracks") val tracks: SpotifyTracksPaging?,
    @Json(name = "albums") val albums: SpotifyAlbumsPaging?,
    @Json(name = "artists") val artists: SpotifyArtistsPaging?,
    @Json(name = "playlists") val playlists: SpotifyPlaylistsPaging?
)

@JsonClass(generateAdapter = true)
data class SpotifyTracksPaging(
    @Json(name = "items") val items: List<SpotifyTrackDto>?
)

@JsonClass(generateAdapter = true)
data class SpotifyTrackDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "artists") val artists: List<SpotifyArtistSimpleDto>?,
    @Json(name = "album") val album: SpotifyAlbumDto?,
    @Json(name = "duration_ms") val durationMs: Long?,
    @Json(name = "preview_url") val previewUrl: String?,
    @Json(name = "popularity") val popularity: Int?,
    @Json(name = "uri") val uri: String?,
    @Json(name = "external_urls") val externalUrls: SpotifyExternalUrlsDto?,
    @Json(name = "explicit") val explicit: Boolean?
)

@JsonClass(generateAdapter = true)
data class SpotifyArtistSimpleDto(
    @Json(name = "id") val id: String?,
    @Json(name = "name") val name: String
)

@JsonClass(generateAdapter = true)
data class SpotifyAlbumDto(
    @Json(name = "id") val id: String?,
    @Json(name = "name") val name: String?,
    @Json(name = "images") val images: List<SpotifyImageDto>?,
    @Json(name = "release_date") val releaseDate: String?
)

@JsonClass(generateAdapter = true)
data class SpotifyImageDto(
    @Json(name = "url") val url: String,
    @Json(name = "height") val height: Int?,
    @Json(name = "width") val width: Int?
)

@JsonClass(generateAdapter = true)
data class SpotifyExternalUrlsDto(
    @Json(name = "spotify") val spotify: String?
)

@JsonClass(generateAdapter = true)
data class SpotifyAlbumsPaging(
    @Json(name = "items") val items: List<SpotifyAlbumDto>?
)

@JsonClass(generateAdapter = true)
data class SpotifyArtistsPaging(
    @Json(name = "items") val items: List<SpotifyArtistDto>?
)

@JsonClass(generateAdapter = true)
data class SpotifyArtistDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "genres") val genres: List<String>?,
    @Json(name = "images") val images: List<SpotifyImageDto>?,
    @Json(name = "popularity") val popularity: Int?
)

@JsonClass(generateAdapter = true)
data class SpotifyPlaylistsPaging(
    @Json(name = "items") val items: List<SpotifyPlaylistDto>?
)

@JsonClass(generateAdapter = true)
data class SpotifyPlaylistDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "description") val description: String?,
    @Json(name = "images") val images: List<SpotifyImageDto>?,
    @Json(name = "tracks") val tracks: SpotifyPlaylistTracksCountDto?,
    @Json(name = "external_urls") val externalUrls: SpotifyExternalUrlsDto?,
    @Json(name = "owner") val owner: SpotifyOwnerDto?
)

@JsonClass(generateAdapter = true)
data class SpotifyPlaylistTracksCountDto(
    @Json(name = "total") val total: Int?
)

@JsonClass(generateAdapter = true)
data class SpotifyOwnerDto(
    @Json(name = "display_name") val displayName: String?
)

@JsonClass(generateAdapter = true)
data class SpotifyAudioFeaturesDto(
    @Json(name = "id") val id: String,
    @Json(name = "danceability") val danceability: Float?,
    @Json(name = "energy") val energy: Float?,
    @Json(name = "key") val key: Int?,
    @Json(name = "loudness") val loudness: Float?,
    @Json(name = "speechiness") val speechiness: Float?,
    @Json(name = "acousticness") val acousticness: Float?,
    @Json(name = "instrumentalness") val instrumentalness: Float?,
    @Json(name = "liveness") val liveness: Float?,
    @Json(name = "valence") val valence: Float?,
    @Json(name = "tempo") val tempo: Float?
)

@JsonClass(generateAdapter = true)
data class SpotifyFeaturedPlaylistsResponse(
    @Json(name = "message") val message: String?,
    @Json(name = "playlists") val playlists: SpotifyPlaylistsPaging?
)

@JsonClass(generateAdapter = true)
data class SpotifyPlaylistTracksResponse(
    @Json(name = "items") val items: List<SpotifyPlaylistTrackItemDto>?
)

@JsonClass(generateAdapter = true)
data class SpotifyPlaylistTrackItemDto(
    @Json(name = "track") val track: SpotifyTrackDto?
)
