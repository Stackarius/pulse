package com.example.pulse.playback.equalizer

data class EqualizerBand(
    val id: Int,
    val centerFreqHz: Int,
    val label: String,
    val gainDb: Float,
    val minDb: Float = -12f,
    val maxDb: Float = 12f
)

data class EqualizerPreset(
    val id: String,
    val name: String,
    val genreCategory: String,
    val description: String,
    val gainsDb: List<Float>,
    val bassBoost: Float = 0f, // 0.0 to 1.0 (0% to 100%)
    val virtualizer: Float = 0f, // 0.0 to 1.0 (0% to 100%)
    val isCustom: Boolean = false
)

object EqualizerDefaults {
    val DEFAULT_FREQUENCIES = listOf(60, 230, 910, 3600, 14000)
    val DEFAULT_LABELS = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")

    val DEFAULT_BANDS = listOf(
        EqualizerBand(0, 60, "60 Hz", 0f),
        EqualizerBand(1, 230, "230 Hz", 0f),
        EqualizerBand(2, 910, "910 Hz", 0f),
        EqualizerBand(3, 3600, "3.6 kHz", 0f),
        EqualizerBand(4, 14000, "14 kHz", 0f)
    )

    val PRESETS = listOf(
        EqualizerPreset(
            id = "flat",
            name = "Flat / Studio",
            genreCategory = "Balanced",
            description = "Neutral studio reference curve with zero coloration",
            gainsDb = listOf(0f, 0f, 0f, 0f, 0f),
            bassBoost = 0f,
            virtualizer = 0f
        ),
        EqualizerPreset(
            id = "bass_boost",
            name = "Bass Boost",
            genreCategory = "Low-End Heavy",
            description = "Deep sub-bass punch and low-frequency resonance for club vibes",
            gainsDb = listOf(8f, 6f, 1f, 0f, -1f),
            bassBoost = 0.85f,
            virtualizer = 0.15f
        ),
        EqualizerPreset(
            id = "acoustic",
            name = "Acoustic",
            genreCategory = "Unplugged",
            description = "Warm acoustic guitars, clean string definition and natural presence",
            gainsDb = listOf(4f, 2f, 1f, 4f, 5f),
            bassBoost = 0.20f,
            virtualizer = 0.30f
        ),
        EqualizerPreset(
            id = "vocal",
            name = "Vocal Booster",
            genreCategory = "Speech & Vocals",
            description = "Crystalline speech, podcasts and forward lead vocal clarity",
            gainsDb = listOf(-2f, 1f, 6f, 5f, 2f),
            bassBoost = 0.05f,
            virtualizer = 0.25f
        ),
        EqualizerPreset(
            id = "electronic",
            name = "Electronic & EDM",
            genreCategory = "Dance",
            description = "Pumping kick drums, sparkling synths and spatial festival drop width",
            gainsDb = listOf(7f, 5f, -1f, 4f, 6f),
            bassBoost = 0.75f,
            virtualizer = 0.45f
        ),
        EqualizerPreset(
            id = "hiphop",
            name = "Hip-Hop & R&B",
            genreCategory = "Urban",
            description = "Deep 808 sub-bass, crisp high-hats and smooth mid groove",
            gainsDb = listOf(8f, 5f, 0f, 2f, 4f),
            bassBoost = 0.70f,
            virtualizer = 0.20f
        ),
        EqualizerPreset(
            id = "rock",
            name = "Rock & Metal",
            genreCategory = "Electric",
            description = "Driving distortion guitars, aggressive drums and cutting solos",
            gainsDb = listOf(6f, 3f, -2f, 5f, 7f),
            bassBoost = 0.40f,
            virtualizer = 0.30f
        ),
        EqualizerPreset(
            id = "jazz",
            name = "Jazz & Soul",
            genreCategory = "Warmth",
            description = "Rich upright bass, smooth brass textures and velvety atmosphere",
            gainsDb = listOf(3f, 2f, 2f, 3f, 4f),
            bassBoost = 0.25f,
            virtualizer = 0.35f
        ),
        EqualizerPreset(
            id = "classical",
            name = "Classical & Symphony",
            genreCategory = "Orchestral",
            description = "Expansive dynamic range, grand hall acoustics and silky strings",
            gainsDb = listOf(4f, 3f, 0f, 3f, 5f),
            bassBoost = 0.15f,
            virtualizer = 0.55f
        ),
        EqualizerPreset(
            id = "pop",
            name = "Pop & Hit Radio",
            genreCategory = "Commercial",
            description = "Punchy modern radio mix, clear lead lines and bright polish",
            gainsDb = listOf(2f, 4f, 5f, 3f, 2f),
            bassBoost = 0.35f,
            virtualizer = 0.25f
        ),
        EqualizerPreset(
            id = "lofi",
            name = "Lo-Fi & Chill",
            genreCategory = "Study & Relax",
            description = "Warm analog tape feel, attenuated treble and cozy focus warmth",
            gainsDb = listOf(5f, 3f, -2f, -3f, -6f),
            bassBoost = 0.50f,
            virtualizer = 0.40f
        )
    )
}
