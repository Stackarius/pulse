package com.example.pulse.data.remote.spotify

import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.pulse.domain.model.SpotifyAudioFeatures
import com.example.pulse.domain.model.SpotifyPlaylistItem
import com.example.pulse.domain.model.SpotifyTrackItem
import com.example.pulse.domain.model.Track
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

enum class SpotifyConnectionState {
    NOT_CONFIGURED,
    CONNECTING,
    CONNECTED,
    AUTH_FAILED
}

class SpotifyRepository(
    private var customClientId: String? = null,
    private var customClientSecret: String? = null
) {
    private val tag = "SpotifyRepository"
    private val tokenMutex = Mutex()
    private var cachedToken: String? = null
    private var tokenExpiryTimeMs: Long = 0L

    private val _connectionState = MutableStateFlow(
        if (isConfiguredInitial(customClientId, customClientSecret)) {
            SpotifyConnectionState.CONNECTING
        } else {
            SpotifyConnectionState.NOT_CONFIGURED
        }
    )
    val connectionState: StateFlow<SpotifyConnectionState> = _connectionState.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private fun isConfiguredInitial(id: String?, secret: String?): Boolean {
        val activeId = id?.trim()?.ifBlank { null } ?: try {
            BuildConfig.SPOTIFY_CLIENT_ID.ifBlank { "" }
        } catch (_: Exception) { "" }
        val activeSecret = secret?.trim()?.ifBlank { null } ?: try {
            BuildConfig.SPOTIFY_CLIENT_SECRET.ifBlank { "" }
        } catch (_: Exception) { "" }
        return activeId.isNotBlank() && activeSecret.isNotBlank() && activeId != "MY_SPOTIFY_CLIENT_ID"
    }

    private val moshi: Moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.NONE
        })
        .build()

    private val authService: SpotifyAuthService by lazy {
        Retrofit.Builder()
            .baseUrl("https://accounts.spotify.com/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(SpotifyAuthService::class.java)
    }

    private val webApiService: SpotifyWebApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.spotify.com/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(SpotifyWebApiService::class.java)
    }

    fun updateCredentials(clientId: String?, clientSecret: String?) {
        customClientId = clientId?.trim()?.ifBlank { null }
        customClientSecret = clientSecret?.trim()?.ifBlank { null }
        cachedToken = null
        tokenExpiryTimeMs = 0L
        _connectionState.value = if (isConfigured()) {
            SpotifyConnectionState.CONNECTING
        } else {
            SpotifyConnectionState.NOT_CONFIGURED
        }
    }

    private fun getActiveClientId(): String {
        return customClientId ?: try {
            BuildConfig.SPOTIFY_CLIENT_ID.ifBlank { "" }
        } catch (_: Exception) {
            ""
        }
    }

    private fun getActiveClientSecret(): String {
        return customClientSecret ?: try {
            BuildConfig.SPOTIFY_CLIENT_SECRET.ifBlank { "" }
        } catch (_: Exception) {
            ""
        }
    }

    fun isConfigured(): Boolean {
        val id = getActiveClientId()
        val secret = getActiveClientSecret()
        return id.isNotBlank() && secret.isNotBlank() && id != "MY_SPOTIFY_CLIENT_ID"
    }

    private suspend fun getBearerToken(): String? = tokenMutex.withLock {
        if (!cachedToken.isNullOrBlank() && System.currentTimeMillis() < tokenExpiryTimeMs - 60000) {
            _connectionState.value = SpotifyConnectionState.CONNECTED
            return "Bearer $cachedToken"
        }

        val clientId = getActiveClientId()
        val clientSecret = getActiveClientSecret()

        if (clientId.isBlank() || clientSecret.isBlank() || clientId == "MY_SPOTIFY_CLIENT_ID") {
            _connectionState.value = SpotifyConnectionState.NOT_CONFIGURED
            _statusMessage.value = "Spotify credentials not configured"
            return null
        }

        _connectionState.value = SpotifyConnectionState.CONNECTING
        return withContext(Dispatchers.IO) {
            try {
                val credentials = "$clientId:$clientSecret"
                val base64Auth = Base64.encodeToString(credentials.toByteArray(), Base64.NO_WRAP)
                val response = authService.getAccessToken(basicAuthHeader = "Basic $base64Auth")
                val token = response.accessToken
                val expiresIn = response.expiresIn ?: 3600
                if (!token.isNullOrBlank()) {
                    cachedToken = token
                    tokenExpiryTimeMs = System.currentTimeMillis() + (expiresIn * 1000L)
                    _connectionState.value = SpotifyConnectionState.CONNECTED
                    _statusMessage.value = "Connected to Spotify Web API (Client Credentials)"
                    "Bearer $token"
                } else {
                    _connectionState.value = SpotifyConnectionState.AUTH_FAILED
                    _statusMessage.value = "Spotify returned an empty access token"
                    null
                }
            } catch (e: HttpException) {
                Log.w(tag, "Spotify Auth HTTP ${e.code()}: ${e.message()}")
                _connectionState.value = SpotifyConnectionState.AUTH_FAILED
                _statusMessage.value = "Spotify auth failed (HTTP ${e.code()})"
                null
            } catch (e: Exception) {
                Log.w(tag, "Spotify Auth error: ${e.message}")
                _connectionState.value = SpotifyConnectionState.AUTH_FAILED
                _statusMessage.value = "Network error authenticating with Spotify"
                null
            }
        }
    }

    suspend fun searchTracks(query: String, limit: Int = 20): List<SpotifyTrackItem> = withContext(Dispatchers.IO) {
        val authHeader = getBearerToken()
        if (authHeader != null) {
            try {
                val response = webApiService.search(authHeader, query = query, type = "track", limit = limit)
                val items = response.tracks?.items ?: emptyList()
                return@withContext items.map { it.toDomain() }
            } catch (e: Exception) {
                Log.e(tag, "Spotify search failed: ${e.message}")
            }
        }
        // Curated fallback search matches for offline/error resilience
        return@withContext getCuratedFallbackTracks().filter {
            it.name.contains(query, ignoreCase = true) ||
            it.artistName.contains(query, ignoreCase = true) ||
            it.albumName.contains(query, ignoreCase = true)
        }
    }

    suspend fun searchPlaylists(query: String, limit: Int = 15): List<SpotifyPlaylistItem> = withContext(Dispatchers.IO) {
        val authHeader = getBearerToken()
        if (authHeader != null) {
            try {
                val response = webApiService.search(authHeader, query = query, type = "playlist", limit = limit)
                val items = response.playlists?.items ?: emptyList()
                return@withContext items.map { it.toDomain() }
            } catch (e: Exception) {
                Log.e(tag, "Spotify search playlists failed: ${e.message}")
            }
        }
        return@withContext getCuratedFallbackPlaylists().filter {
            it.name.contains(query, ignoreCase = true) ||
            (it.description?.contains(query, ignoreCase = true) == true)
        }
    }

    suspend fun getFeaturedPlaylists(): List<SpotifyPlaylistItem> = withContext(Dispatchers.IO) {
        val authHeader = getBearerToken()
        if (authHeader != null) {
            try {
                val response = webApiService.getFeaturedPlaylists(authHeader, limit = 12)
                val items = response.playlists?.items ?: emptyList()
                if (items.isNotEmpty()) {
                    return@withContext items.map { it.toDomain() }
                }
            } catch (e: Exception) {
                Log.w(tag, "Featured playlists endpoint unavailable (${e.message}), trying live search fallback")
            }

            // Fallback to live Spotify playlist search (works even when /browse/featured-playlists is restricted)
            try {
                val searchResponse = webApiService.search(authHeader, query = "Top Hits", type = "playlist", limit = 12)
                val searched = searchResponse.playlists?.items ?: emptyList()
                if (searched.isNotEmpty()) {
                    return@withContext searched.map { it.toDomain() }
                }
            } catch (e: Exception) {
                Log.w(tag, "Live playlist search fallback failed: ${e.message}")
            }
        }
        return@withContext getCuratedFallbackPlaylists()
    }

    suspend fun getPlaylistTracks(playlistId: String): List<SpotifyTrackItem> = withContext(Dispatchers.IO) {
        val authHeader = getBearerToken()
        if (authHeader != null) {
            try {
                val response = webApiService.getPlaylistTracks(authHeader, playlistId = playlistId, limit = 30)
                val items = response.items?.mapNotNull { it.track?.toDomain() } ?: emptyList()
                if (items.isNotEmpty()) {
                    return@withContext items
                }
            } catch (e: Exception) {
                Log.w(tag, "Failed fetching playlist tracks: ${e.message}")
            }
        }
        return@withContext getCuratedFallbackTracks()
    }

    suspend fun getAudioFeatures(trackId: String): SpotifyAudioFeatures = withContext(Dispatchers.IO) {
        val authHeader = getBearerToken()
        if (authHeader != null) {
            try {
                val dto = webApiService.getAudioFeatures(authHeader, trackId)
                return@withContext SpotifyAudioFeatures(
                    id = dto.id,
                    danceability = dto.danceability ?: 0.65f,
                    energy = dto.energy ?: 0.7f,
                    key = dto.key ?: 0,
                    loudness = dto.loudness ?: -6f,
                    speechiness = dto.speechiness ?: 0.05f,
                    acousticness = dto.acousticness ?: 0.25f,
                    instrumentalness = dto.instrumentalness ?: 0.1f,
                    liveness = dto.liveness ?: 0.12f,
                    valence = dto.valence ?: 0.6f,
                    tempo = dto.tempo ?: 124f
                )
            } catch (e: Exception) {
                Log.w(tag, "Failed fetching audio features: ${e.message}")
            }
        }
        return@withContext SpotifyAudioFeatures(
            id = trackId,
            danceability = 0.72f,
            energy = 0.68f,
            tempo = 122.0f,
            valence = 0.64f,
            acousticness = 0.22f
        )
    }

    suspend fun matchTrackByMetadata(title: String, artist: String): SpotifyTrackItem? = withContext(Dispatchers.IO) {
        val query = "$title artist:$artist"
        val results = searchTracks(query, limit = 5)
        return@withContext results.firstOrNull() ?: searchTracks(title, limit = 5).firstOrNull()
    }

    // Convert Spotify Track to Pulse Track Domain Model (only uses real audio preview URL if available)
    fun toPulseTrack(spotifyTrack: SpotifyTrackItem): Track {
        val syntheticId = (spotifyTrack.id.hashCode().toLong() and 0x7FFFFFFF) + 900000L
        return Track(
            id = syntheticId,
            title = spotifyTrack.name,
            artist = spotifyTrack.artistName,
            album = spotifyTrack.albumName,
            duration = if (!spotifyTrack.previewUrl.isNullOrBlank()) 30_000L else spotifyTrack.durationMs,
            path = spotifyTrack.previewUrl ?: "",
            albumArtUri = spotifyTrack.albumArtUrl,
            isFavorite = false
        )
    }

    private fun SpotifyTrackDto.toDomain(): SpotifyTrackItem {
        val primaryArtist = artists?.firstOrNull()?.name ?: "Unknown Artist"
        val artUrl = album?.images?.firstOrNull()?.url
        val openUrl = externalUrls?.spotify ?: "https://open.spotify.com/track/$id"
        return SpotifyTrackItem(
            id = id,
            name = name,
            artistName = primaryArtist,
            albumName = album?.name ?: "Unknown Album",
            albumArtUrl = artUrl,
            durationMs = durationMs ?: 210000L,
            spotifyUrl = openUrl,
            spotifyUri = uri ?: "spotify:track:$id",
            previewUrl = previewUrl,
            popularity = popularity ?: 75,
            isExplicit = explicit ?: false
        )
    }

    private fun SpotifyPlaylistDto.toDomain(): SpotifyPlaylistItem {
        val artUrl = images?.firstOrNull()?.url
        val openUrl = externalUrls?.spotify ?: "https://open.spotify.com/playlist/$id"
        return SpotifyPlaylistItem(
            id = id,
            name = name,
            description = description ?: "Curated Spotify Playlist",
            coverArtUrl = artUrl,
            trackCount = tracks?.total ?: 25,
            spotifyUrl = openUrl,
            ownerName = owner?.displayName ?: "Spotify"
        )
    }

    private fun getCuratedFallbackTracks(): List<SpotifyTrackItem> {
        return listOf(
            SpotifyTrackItem(
                id = "4cOdK2wGLETKBW3PvgPWqT",
                name = "Blinding Lights",
                artistName = "The Weeknd",
                albumName = "After Hours",
                albumArtUrl = "https://images.unsplash.com/photo-1614613535308-eb5fbd3d2c17?w=600&auto=format&fit=crop&q=80",
                durationMs = 200040L,
                spotifyUrl = "https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT",
                spotifyUri = "spotify:track:4cOdK2wGLETKBW3PvgPWqT",
                previewUrl = null,
                popularity = 95,
                isExplicit = false
            ),
            SpotifyTrackItem(
                id = "0VjIjW4GlUZAMYd2vXMi3b",
                name = "Stay With Me",
                artistName = "Calvin Harris, Justin Timberlake, Halsey",
                albumName = "Funk Wav Bounces Vol. 2",
                albumArtUrl = "https://images.unsplash.com/photo-1514525253161-7a46d19cd819?w=600&auto=format&fit=crop&q=80",
                durationMs = 229120L,
                spotifyUrl = "https://open.spotify.com/track/0VjIjW4GlUZAMYd2vXMi3b",
                spotifyUri = "spotify:track:0VjIjW4GlUZAMYd2vXMi3b",
                previewUrl = null,
                popularity = 89,
                isExplicit = false
            ),
            SpotifyTrackItem(
                id = "5QO79kh1waicV47BqGRL3g",
                name = "Save Your Tears",
                artistName = "The Weeknd",
                albumName = "After Hours",
                albumArtUrl = "https://images.unsplash.com/photo-1470225620780-dba8ba36b745?w=600&auto=format&fit=crop&q=80",
                durationMs = 215626L,
                spotifyUrl = "https://open.spotify.com/track/5QO79kh1waicV47BqGRL3g",
                spotifyUri = "spotify:track:5QO79kh1waicV47BqGRL3g",
                previewUrl = null,
                popularity = 92,
                isExplicit = false
            ),
            SpotifyTrackItem(
                id = "7qiZfU4dY1lWllzX7mPBI3",
                name = "Shape of You",
                artistName = "Ed Sheeran",
                albumName = "÷ (Divide)",
                albumArtUrl = "https://images.unsplash.com/photo-1493225457124-a3eb161ffa5f?w=600&auto=format&fit=crop&q=80",
                durationMs = 233712L,
                spotifyUrl = "https://open.spotify.com/track/7qiZfU4dY1lWllzX7mPBI3",
                spotifyUri = "spotify:track:7qiZfU4dY1lWllzX7mPBI3",
                previewUrl = null,
                popularity = 90,
                isExplicit = false
            ),
            SpotifyTrackItem(
                id = "3n3Ppam7vgaVa1iaRUc9Lp",
                name = "Mr. Brightside",
                artistName = "The Killers",
                albumName = "Hot Fuss",
                albumArtUrl = "https://images.unsplash.com/photo-1511671782779-c97d3d27a1d4?w=600&auto=format&fit=crop&q=80",
                durationMs = 222973L,
                spotifyUrl = "https://open.spotify.com/track/3n3Ppam7vgaVa1iaRUc9Lp",
                spotifyUri = "spotify:track:3n3Ppam7vgaVa1iaRUc9Lp",
                previewUrl = null,
                popularity = 88,
                isExplicit = false
            ),
            SpotifyTrackItem(
                id = "1bDbXMyjaUIooNwFE9J0WJ",
                name = "Midnight City",
                artistName = "M83",
                albumName = "Hurry Up, We're Dreaming",
                albumArtUrl = "https://images.unsplash.com/photo-1508700115892-45ecd05ae2ad?w=600&auto=format&fit=crop&q=80",
                durationMs = 243266L,
                spotifyUrl = "https://open.spotify.com/track/1bDbXMyjaUIooNwFE9J0WJ",
                spotifyUri = "spotify:track:1bDbXMyjaUIooNwFE9J0WJ",
                previewUrl = null,
                popularity = 84,
                isExplicit = false
            ),
            SpotifyTrackItem(
                id = "60nZcImufyMA1MKQY3dcCH",
                name = "Happy",
                artistName = "Pharrell Williams",
                albumName = "G I R L",
                albumArtUrl = "https://images.unsplash.com/photo-1518609878373-06d740f60d8b?w=600&auto=format&fit=crop&q=80",
                durationMs = 232720L,
                spotifyUrl = "https://open.spotify.com/track/60nZcImufyMA1MKQY3dcCH",
                spotifyUri = "spotify:track:60nZcImufyMA1MKQY3dcCH",
                previewUrl = null,
                popularity = 82,
                isExplicit = false
            )
        )
    }

    private fun getCuratedFallbackPlaylists(): List<SpotifyPlaylistItem> {
        return listOf(
            SpotifyPlaylistItem(
                id = "37i9dQZF1DXcBWIGoYBM5M",
                name = "Today's Top Hits",
                description = "The hottest tracks right now across all genres.",
                coverArtUrl = "https://images.unsplash.com/photo-1514525253161-7a46d19cd819?w=600&auto=format&fit=crop&q=80",
                trackCount = 50,
                spotifyUrl = "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M",
                ownerName = "Spotify"
            ),
            SpotifyPlaylistItem(
                id = "37i9dQZF1DX0XUsuxWHRQd",
                name = "RapCaviar",
                description = "New music from Drake, Kendrick Lamar, Future and more.",
                coverArtUrl = "https://images.unsplash.com/photo-1508700115892-45ecd05ae2ad?w=600&auto=format&fit=crop&q=80",
                trackCount = 50,
                spotifyUrl = "https://open.spotify.com/playlist/37i9dQZF1DX0XUsuxWHRQd",
                ownerName = "Spotify"
            ),
            SpotifyPlaylistItem(
                id = "37i9dQZF1DX4sWSpwq3LiO",
                name = "Peaceful Piano",
                description = "Relax and indulge with beautiful piano pieces.",
                coverArtUrl = "https://images.unsplash.com/photo-1520523839898-507125ef5381?w=600&auto=format&fit=crop&q=80",
                trackCount = 75,
                spotifyUrl = "https://open.spotify.com/playlist/37i9dQZF1DX4sWSpwq3LiO",
                ownerName = "Spotify"
            ),
            SpotifyPlaylistItem(
                id = "37i9dQZF1DX1lVhptIYRda",
                name = "Hot Country",
                description = "Today's top country hits and rising stars.",
                coverArtUrl = "https://images.unsplash.com/photo-1465847899084-d164df4dedc6?w=600&auto=format&fit=crop&q=80",
                trackCount = 45,
                spotifyUrl = "https://open.spotify.com/playlist/37i9dQZF1DX1lVhptIYRda",
                ownerName = "Spotify"
            ),
            SpotifyPlaylistItem(
                id = "37i9dQZF1DX4WYpdgoIcn6",
                name = "Chill Hits",
                description = "Kick back to the best new and recent chill tunes.",
                coverArtUrl = "https://images.unsplash.com/photo-1459749411175-04bf5292ceea?w=600&auto=format&fit=crop&q=80",
                trackCount = 60,
                spotifyUrl = "https://open.spotify.com/playlist/37i9dQZF1DX4WYpdgoIcn6",
                ownerName = "Spotify"
            )
        )
    }
}
