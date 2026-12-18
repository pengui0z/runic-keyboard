package com.futhorc.keyboard

import android.content.Context
import android.graphics.Color
import kotlin.math.roundToInt

/**
 * The keyboard palette. Presets are opaque base colours; the user's key
 * opacity is applied to the four key fills so an optional wallpaper can show
 * through without changing the text colours.
 */
class Palette(
    context: Context,
    preset: ThemePreset = ThemeStore.theme(context),
    keyOpacity: Int = ThemeStore.keyOpacity(context),
) {
    val background: Int
    val backgroundTop: Int
    val backgroundBottom: Int
    val key: Int
    val keyControl: Int
    val keyPressed: Int
    val keyAccent: Int
    val glyph: Int
    val hint: Int
    val accent: Int

    init {
        val base = when (preset) {
            ThemePreset.LIGHT -> Base(
                background = 0xFFFAFAF8.toInt(),
                backgroundTop = 0xFFFFFFFF.toInt(),
                backgroundBottom = 0xFFECECEA.toInt(),
                key = 0xFFFFFFFF.toInt(),
                keyControl = 0xFFEFEFF0.toInt(),
                keyPressed = 0xFFDADCE0.toInt(),
                keyAccent = 0xFFD2E3FC.toInt(),
                glyph = 0xFF202124.toInt(),
                hint = 0xFF5F6368.toInt(),
                accent = 0xFF1A73E8.toInt(),
            )
            ThemePreset.DARK -> Base(
                background = 0xFF141417.toInt(),
                backgroundTop = 0xFF3A3A40.toInt(),
                backgroundBottom = 0xFF0A0A0D.toInt(),
                key = 0xFF3D3D44.toInt(),
                keyControl = 0xFF2F2F35.toInt(),
                keyPressed = 0xFF5A5A64.toInt(),
                keyAccent = 0xFF4A4A55.toInt(),
                glyph = 0xFFF0F0F4.toInt(),
                hint = 0xFFB0B0B8.toInt(),
                accent = 0xFF8AB4F8.toInt(),
            )
            ThemePreset.ORIGINAL -> Base(
                background = 0xFFF2EBDC.toInt(),
                backgroundTop = 0xFFF7ECD7.toInt(),
                backgroundBottom = 0xFFE4D4B4.toInt(),
                key = 0xFFD8C6A0.toInt(),
                keyControl = 0xFFCBB68C.toInt(),
                keyPressed = 0xFFE5D3AC.toInt(),
                keyAccent = 0xFFD0AF72.toInt(),
                glyph = 0xFF2A1D12.toInt(),
                hint = 0xFF5A4632.toInt(),
                accent = 0xFF8A5A2B.toInt(),
            )
        }
        background = base.background
        backgroundTop = base.backgroundTop
        backgroundBottom = base.backgroundBottom
        key = base.key.withOpacity(keyOpacity)
        keyControl = base.keyControl.withOpacity(keyOpacity)
        keyPressed = base.keyPressed.withOpacity(keyOpacity)
        keyAccent = base.keyAccent.withOpacity(keyOpacity)
        glyph = base.glyph
        hint = base.hint
        accent = base.accent
    }

    private data class Base(
        val background: Int,
        val backgroundTop: Int,
        val backgroundBottom: Int,
        val key: Int,
        val keyControl: Int,
        val keyPressed: Int,
        val keyAccent: Int,
        val glyph: Int,
        val hint: Int,
        val accent: Int,
    )

    private fun Int.withOpacity(percent: Int): Int {
        val alpha = (Color.alpha(this) * percent.coerceIn(20, 100) / 100f).roundToInt()
        return Color.argb(alpha, Color.red(this), Color.green(this), Color.blue(this))
    }
}
