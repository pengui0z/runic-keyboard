package com.futhorc.keyboard

import android.content.Context
import android.content.Intent
import android.net.Uri

/** The three built-in keyboard looks. */
enum class ThemePreset(val label: String) {
    LIGHT("Light"),
    DARK("Dark"),
    ORIGINAL("Original (brown)"),
}

/** A crop matrix normalised to the keyboard strip's frame. */
data class WallpaperCrop(val scale: Float, val dx: Float, val dy: Float)

/**
 * One small preferences file for the launcher, the IME and the theme manager.
 * Nothing here leaves the device; a custom wallpaper is a content URI the user
 * picked, with a persisted read grant.
 */
object ThemeStore {
    const val PREFS = "futhorc-keyboard"
    const val KEY_THEME = "theme_preset"
    const val KEY_KEY_OPACITY = "key_opacity"
    const val KEY_WALLPAPER_URI = "wallpaper_uri"
    const val KEY_WALLPAPER_VIDEO = "wallpaper_video"
    const val KEY_WALLPAPER_STRETCH = "wallpaper_stretch"
    const val KEY_CROP_SCALE = "wallpaper_crop_scale"
    const val KEY_CROP_DX = "wallpaper_crop_dx"
    const val KEY_CROP_DY = "wallpaper_crop_dy"
    const val ACTION_THEME_CHANGED = "com.futhorc.keyboard.THEME_CHANGED"
    const val DEFAULT_OPACITY = 85

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun theme(context: Context): ThemePreset = runCatching {
        ThemePreset.valueOf(
            prefs(context).getString(KEY_THEME, ThemePreset.DARK.name) ?: ThemePreset.DARK.name
        )
    }.getOrDefault(ThemePreset.DARK)

    fun keyOpacity(context: Context): Int =
        prefs(context).getInt(KEY_KEY_OPACITY, DEFAULT_OPACITY).coerceIn(20, 100)

    fun wallpaperUri(context: Context): Uri? =
        prefs(context).getString(KEY_WALLPAPER_URI, null)
            ?.let { runCatching { Uri.parse(it) }.getOrNull() }

    fun wallpaperIsVideo(context: Context): Boolean =
        prefs(context).getBoolean(KEY_WALLPAPER_VIDEO, false)

    fun wallpaperStretch(context: Context): Boolean =
        prefs(context).getBoolean(KEY_WALLPAPER_STRETCH, false)

    /** Null means older "centre crop" behaviour for a previously chosen file. */
    fun crop(context: Context): WallpaperCrop? {
        val prefs = prefs(context)
        if (!prefs.contains(KEY_CROP_SCALE) ||
            !prefs.contains(KEY_CROP_DX) ||
            !prefs.contains(KEY_CROP_DY)
        ) return null
        val scale = prefs.getFloat(KEY_CROP_SCALE, 0f)
        if (scale <= 0f) return null
        return WallpaperCrop(
            scale = scale,
            dx = prefs.getFloat(KEY_CROP_DX, 0f),
            dy = prefs.getFloat(KEY_CROP_DY, 0f),
        )
    }

    fun saveTheme(context: Context, preset: ThemePreset) {
        prefs(context).edit().putString(KEY_THEME, preset.name).apply()
        broadcast(context)
    }

    /** [broadcast] is false while a slider is being dragged. */
    fun saveKeyOpacity(context: Context, opacity: Int, broadcast: Boolean = true) {
        prefs(context).edit().putInt(KEY_KEY_OPACITY, opacity.coerceIn(20, 100)).apply()
        if (broadcast) broadcast(context)
    }

    fun saveWallpaper(
        context: Context,
        uri: Uri,
        isVideo: Boolean,
        crop: WallpaperCrop?,
        stretch: Boolean = false,
    ) {
        val editor = prefs(context).edit()
            .putString(KEY_WALLPAPER_URI, uri.toString())
            .putBoolean(KEY_WALLPAPER_VIDEO, isVideo)
            .putBoolean(KEY_WALLPAPER_STRETCH, stretch)
        if (crop == null || stretch) {
            editor.remove(KEY_CROP_SCALE)
                .remove(KEY_CROP_DX)
                .remove(KEY_CROP_DY)
        } else {
            editor.putFloat(KEY_CROP_SCALE, crop.scale)
                .putFloat(KEY_CROP_DX, crop.dx)
                .putFloat(KEY_CROP_DY, crop.dy)
        }
        editor.apply()
        broadcast(context)
    }

    fun clearWallpaper(context: Context) {
        prefs(context).edit()
            .remove(KEY_WALLPAPER_URI)
            .remove(KEY_WALLPAPER_VIDEO)
            .remove(KEY_WALLPAPER_STRETCH)
            .remove(KEY_CROP_SCALE)
            .remove(KEY_CROP_DX)
            .remove(KEY_CROP_DY)
            .apply()
        broadcast(context)
    }

    /** Ask a live keyboard to re-read everything without recreating its view. */
    fun broadcast(context: Context) {
        val intent = Intent(ACTION_THEME_CHANGED).setPackage(context.packageName)
        context.sendBroadcast(intent)
    }
}
