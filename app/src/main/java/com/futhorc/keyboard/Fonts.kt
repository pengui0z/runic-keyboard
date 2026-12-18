package com.futhorc.keyboard

import android.content.Context
import android.graphics.Typeface

/**
 * The bundled runic typeface (Noto Sans Runic, SIL OFL 1.1).
 *
 * Bundling matters: not every Android build ships Runic coverage in its
 * system fallback chain, so without this the keys could render as tofu.
 */
object Fonts {

    const val RUNIC_ASSET = "fonts/NotoSansRunic-Regular.ttf"

    private var cached: Typeface? = null

    fun runic(context: Context): Typeface {
        cached?.let { return it }
        val tf = try {
            Typeface.createFromAsset(context.applicationContext.assets, RUNIC_ASSET)
        } catch (t: Throwable) {
            Typeface.DEFAULT
        }
        cached = tf
        return tf
    }

    /** True when [s] is entirely inside the Unicode Runic block. */
    fun isRunic(s: String): Boolean =
        s.isNotEmpty() && s.all { it.code in 0x16A0..0x16F8 }
}
