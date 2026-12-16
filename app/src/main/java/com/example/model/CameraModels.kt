package com.example.model

enum class CameraMode(val label: String) {
    TIME_LAPSE("SELANG WAKTU"),
    SLOW_MO("GERAK LAMBAT"),
    CINEMATIC("SINEMATIK"),
    VIDEO("VIDEO"),
    PHOTO("FOTO"),
    PORTRAIT("POTRET"),
    PRO("PRO");

    val isVideoMode: Boolean
        get() = this == VIDEO || this == CINEMATIC || this == SLOW_MO || this == TIME_LAPSE

    val isStillMode: Boolean
        get() = this == PHOTO || this == PORTRAIT || this == PRO
}

enum class FlashMode(val label: String) {
    OFF("Mati"),
    AUTO("Otomatis"),
    ON("Aktif")
}

enum class AspectRatioOption(val label: String, val ratioWidth: Int, val ratioHeight: Int) {
    RATIO_4_3("4:3", 4, 3),
    RATIO_16_9("16:9", 16, 9),
    RATIO_1_1("1:1", 1, 1),
    RATIO_CINEMA("2.39:1", 239, 100)
}

enum class TimerOption(val label: String, val seconds: Int) {
    OFF("Mati", 0),
    SEC_3("3d", 3),
    SEC_10("10d", 10)
}

enum class VideoResolution(val label: String, val shortLabel: String) {
    FHD_1080P("Full HD 1080p", "FHD"),
    HD_720P("HD 720p", "HD")
}

enum class VideoFps(val fps: Int, val label: String) {
    FPS_24(24, "24"),
    FPS_30(30, "30"),
    FPS_60(60, "60")
}

enum class StabilizationLevel(val label: String, val strength: Float, val overscanScale: Float) {
    OFF("Mati", 0.0f, 1.0f),
    STANDARD("Standar", 0.72f, 1.12f),
    CINEMATIC_ULTRA("Ultra", 0.94f, 1.20f)
}

enum class WhiteBalanceMode(val label: String, val awbValue: Int, val warmthBias: Float, val tintBias: Float) {
    AUTO("Otomatis", 1, 0f, 0f),
    DAYLIGHT("Siang", 5, 0.05f, 0f),
    CLOUDY("Berawan", 6, 0.14f, 0.02f),
    TUNGSTEN("Hangat", 3, -0.18f, -0.02f),
    FLUORESCENT("Sejuk", 4, -0.08f, 0.06f)
}

enum class LutPreset(
    val id: String,
    val label: String,
    val contrast: Float,
    val saturation: Float,
    val warmth: Float,
    val highlights: Float,
    val shadows: Float,
    val tealOrangeSplit: Float,
    val monochrome: Boolean = false
) {
    NATURAL("natural", "Asli", 1.04f, 1.08f, 0.02f, 0.10f, 0.08f, 0.0f),
    VIVID("vivid", "Cerah", 1.14f, 1.22f, 0.04f, 0.12f, 0.04f, 0.04f),
    WARM("warm", "Hangat", 1.06f, 1.10f, 0.18f, 0.08f, 0.06f, 0.06f),
    COOL("cool", "Sejuk", 1.08f, 1.02f, -0.16f, 0.12f, 0.04f, -0.06f),
    CINEMATIC("cinematic", "Sinematik", 1.16f, 0.96f, 0.06f, 0.18f, -0.04f, 0.24f),
    KODAK("kodak", "Film 2383", 1.18f, 1.05f, 0.12f, 0.14f, -0.02f, 0.18f),
    MONO("mono", "Monokrom", 1.20f, 0.0f, 0.0f, 0.10f, 0.02f, 0.0f, monochrome = true),
    NOIR("noir", "Noir", 1.38f, 0.0f, 0.0f, 0.14f, -0.12f, 0.0f, monochrome = true)
}

data class CustomLutConfig(
    val preset: LutPreset = LutPreset.NATURAL,
    val intensity: Float = 1.0f,
    val contrastOffset: Float = 0.0f,
    val saturationOffset: Float = 0.0f,
    val warmthOffset: Float = 0.0f,
    val highlightLift: Float = 0.0f,
    val shadowLift: Float = 0.0f
) {
    fun effectiveContrast(): Float = (1f + (preset.contrast - 1f) * intensity + contrastOffset).coerceIn(0.6f, 1.6f)
    fun effectiveSaturation(): Float {
        if (preset.monochrome && intensity > 0.7f) return 0f
        val base = 1f + (preset.saturation - 1f) * intensity + saturationOffset
        return base.coerceIn(0f, 1.8f)
    }
    fun effectiveWarmth(): Float = (preset.warmth * intensity + warmthOffset).coerceIn(-0.4f, 0.4f)
    fun effectiveHighlights(): Float = (preset.highlights * intensity + highlightLift).coerceIn(-0.3f, 0.4f)
    fun effectiveShadows(): Float = (preset.shadows * intensity + shadowLift).coerceIn(-0.3f, 0.4f)
    fun effectiveSplit(): Float = (preset.tealOrangeSplit * intensity).coerceIn(-0.4f, 0.4f)
}

data class ProSettings(
    val autoIso: Boolean = true,
    val iso: Int = 200,
    val autoShutter: Boolean = true,
    val shutterSpeedDenom: Int = 120,
    val exposureEv: Float = 0.0f,
    val whiteBalance: WhiteBalanceMode = WhiteBalanceMode.AUTO,
    val autoFocus: Boolean = true,
    val focusDistanceNorm: Float = 0.35f
) {
    fun shutterDurationNs(): Long = 1_000_000_000L / shutterSpeedDenom.coerceAtLeast(2)
}

data class CameraSettings(
    val resolution: VideoResolution = VideoResolution.FHD_1080P,
    val fps: VideoFps = VideoFps.FPS_30,
    val hdrNatural: Boolean = true,
    val stabilization: StabilizationLevel = StabilizationLevel.STANDARD,
    val gridEnabled: Boolean = true,
    val levelEnabled: Boolean = true,
    val mirrorFrontCamera: Boolean = true,
    val shutterSound: Boolean = true,
    val autoSaveToDeviceGallery: Boolean = false,
    val timeLapseIntervalMs: Long = 1000L
)

enum class MediaType {
    PHOTO,
    LIVE_PHOTO,
    PORTRAIT,
    VIDEO,
    CINEMATIC,
    SLOW_MO,
    TIME_LAPSE,
    PRO_PHOTO;

    val isVideoOnly: Boolean
        get() = this == VIDEO || this == CINEMATIC || this == SLOW_MO || this == TIME_LAPSE

    val hasMotionPreview: Boolean
        get() = isVideoOnly || this == LIVE_PHOTO
}

enum class GalleryFilter(val label: String) {
    ALL("Semua"),
    LIVE("Live"),
    PHOTO("Foto"),
    VIDEO("Video")
}

data class FocusIndicatorState(
    val xFraction: Float,
    val yFraction: Float,
    val timestampMs: Long
)
