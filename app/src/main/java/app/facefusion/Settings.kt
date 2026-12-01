package app.facefusion

import android.content.Context

data class Settings(
    val detectScore: Float = 0.5f,
    val similarity: Float = 0.35f,
    val maxFaces: Int = 10,
    val maskBlur: Float = 0.3f,
    val padTop: Int = 0,
    val padRight: Int = 0,
    val padBottom: Int = 0,
    val padLeft: Int = 0,
    val opacity: Float = 1f,
    val colorMatch: Boolean = false,
    val enhance: Boolean = false,
    val enhanceBlend: Float = 0.7f,
    val enhanceVideo: Boolean = false,
    val photoMaxSide: Int = 2048,
    val jpegQuality: Int = 95,
    val videoHeight: Int = 720,
    val bitrate: Int = 1,
    val threads: Int = 4,
) {
    fun withPreset(index: Int) = when (index) {
        0 -> copy(enhance = false, colorMatch = false, photoMaxSide = 1080, jpegQuality = 90, videoHeight = 480, bitrate = 0)
        1 -> copy(enhance = false, colorMatch = false, photoMaxSide = 2048, jpegQuality = 95, videoHeight = 720, bitrate = 1)
        else -> copy(enhance = true, colorMatch = true, photoMaxSide = 4096, jpegQuality = 100, videoHeight = 1080, bitrate = 2)
    }

    val presetIndex get() = (0..2).firstOrNull { withPreset(it) == this } ?: -1

    val summary get() = buildString {
        append(listOf("Rapide", "Équilibré", "Max").getOrElse(presetIndex) { "Personnalisé" })
        append(" · ")
        append(if (videoHeight == 0) "vidéo originale" else "vidéo ${videoHeight}p")
        if (enhance) append(" · amélioration")
    }
}

object SettingsStore {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun load(ctx: Context): Settings {
        val p = prefs(ctx)
        val d = Settings()
        return Settings(
            detectScore = p.getFloat("detectScore", d.detectScore),
            similarity = p.getFloat("similarity", d.similarity),
            maxFaces = p.getInt("maxFaces", d.maxFaces),
            maskBlur = p.getFloat("maskBlur", d.maskBlur),
            padTop = p.getInt("padTop", d.padTop),
            padRight = p.getInt("padRight", d.padRight),
            padBottom = p.getInt("padBottom", d.padBottom),
            padLeft = p.getInt("padLeft", d.padLeft),
            opacity = p.getFloat("opacity", d.opacity),
            colorMatch = p.getBoolean("colorMatch", d.colorMatch),
            enhance = p.getBoolean("enhance", d.enhance),
            enhanceBlend = p.getFloat("enhanceBlend", d.enhanceBlend),
            enhanceVideo = p.getBoolean("enhanceVideo", d.enhanceVideo),
            photoMaxSide = p.getInt("photoMaxSide", d.photoMaxSide),
            jpegQuality = p.getInt("jpegQuality", d.jpegQuality),
            videoHeight = p.getInt("videoHeight", d.videoHeight),
            bitrate = p.getInt("bitrate", d.bitrate),
            threads = p.getInt("threads", d.threads),
        )
    }

    fun save(ctx: Context, s: Settings) {
        prefs(ctx).edit()
            .putFloat("detectScore", s.detectScore)
            .putFloat("similarity", s.similarity)
            .putInt("maxFaces", s.maxFaces)
            .putFloat("maskBlur", s.maskBlur)
            .putInt("padTop", s.padTop)
            .putInt("padRight", s.padRight)
            .putInt("padBottom", s.padBottom)
            .putInt("padLeft", s.padLeft)
            .putFloat("opacity", s.opacity)
            .putBoolean("colorMatch", s.colorMatch)
            .putBoolean("enhance", s.enhance)
            .putFloat("enhanceBlend", s.enhanceBlend)
            .putBoolean("enhanceVideo", s.enhanceVideo)
            .putInt("photoMaxSide", s.photoMaxSide)
            .putInt("jpegQuality", s.jpegQuality)
            .putInt("videoHeight", s.videoHeight)
            .putInt("bitrate", s.bitrate)
            .putInt("threads", s.threads)
            .apply()
    }
}
