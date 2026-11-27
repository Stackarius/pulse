package com.example.pulse.data.remote.spotify

import retrofit2.http.*

interface SpotifyAuthService {
    @FormUrlEncoded
    @POST("api/token")
    suspend fun getAccessToken(
        @Header("Authorization") basicAuthHeader: String,
        @Field("grant_type") grantType: String = "client_credentials"
    ): SpotifyTokenResponse
}

interface SpotifyWebApiService {
    @GET("v1/search")
    suspend fun search(
        @Header("Authorization") bearerToken: String,
        @Query("q") query: String,
        @Query("type") type: String = "track,album,artist,playlist",
        @Query("limit") limit: Int = 20
    ): SpotifySearchResponse

    @GET("v1/tracks/{id}")
    suspend fun getTrack(
        @Header("Authorization") bearerToken: String,
        @Path("id") trackId: String
    ): SpotifyTrackDto

    @GET("v1/audio-features/{id}")
    suspend fun getAudioFeatures(
        @Header("Authorization") bearerToken: String,
        @Path("id") trackId: String
    ): SpotifyAudioFeaturesDto

    @GET("v1/browse/featured-playlists")
    suspend fun getFeaturedPlaylists(
        @Header("Authorization") bearerToken: String,
        @Query("limit") limit: Int = 15
    ): SpotifyFeaturedPlaylistsResponse

    @GET("v1/playlists/{playlist_id}/tracks")
    suspend fun getPlaylistTracks(
        @Header("Authorization") bearerToken: String,
        @Path("playlist_id") playlistId: String,
        @Query("limit") limit: Int = 30
    ): SpotifyPlaylistTracksResponse
}
