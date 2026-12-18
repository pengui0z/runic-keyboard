package com.futhorc.keyboard

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

/**
 * Theme manager for the launcher and the keyboard strip's ⚙ button.
 * Everything is local: presets, key opacity, and a user-picked image or video
 * with a crop chosen in a WhatsApp-style preview.
 */
class ThemeActivity : Activity() {

    private var cropUri: Uri? = null
    private var cropIsVideo = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(R.string.theme_manager_title)
        render()
    }

    private fun render() {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(28), dp(22), dp(36))
        }

        column.addView(TextView(this).apply {
            text = "⚙"
            textSize = 34f
            gravity = Gravity.CENTER_HORIZONTAL
        })
        column.addView(TextView(this).apply {
            text = getString(R.string.theme_manager_title)
            textSize = 22f
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(4), 0, dp(18))
        })
        column.addView(body("Changes apply to the keyboard immediately. The little ⚙ on its top bar opens this screen again."))

        val current = ThemeStore.theme(this)
        column.addView(section("Built-in look"))
        for (preset in ThemePreset.entries) {
            val mark = if (preset == current) "✓ " else ""
            column.addView(button("$mark${preset.label}") {
                ThemeStore.saveTheme(this, preset)
                render()
            })
        }

        column.addView(section("Key opacity"))
        val opacity = ThemeStore.keyOpacity(this)
        val opacityLabel = TextView(this).apply {
            text = "$opacity%"
            textSize = 15f
            setPadding(0, 0, 0, dp(6))
        }
        column.addView(opacityLabel)
        column.addView(SeekBar(this).apply {
            min = 20
            max = 100
            progress = opacity
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    opacityLabel.text = "$progress%"
                    if (fromUser) ThemeStore.saveKeyOpacity(this@ThemeActivity, progress, broadcast = false)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    ThemeStore.broadcast(this@ThemeActivity)
                }
            })
        })
        column.addView(body("Lower values let more of your wallpaper show through the keys."))

        column.addView(section("Background"))
        val uri = ThemeStore.wallpaperUri(this)
        val isVideo = ThemeStore.wallpaperIsVideo(this)
        val stretched = ThemeStore.wallpaperStretch(this)
        val cropSet = ThemeStore.crop(this) != null && !stretched
        val wallpaperText = when {
            uri == null -> "Preset background. No custom wallpaper set."
            isVideo -> "Custom video wallpaper — ${displayName(uri)}. " +
                when {
                    stretched -> "Stretched to fill."
                    cropSet -> "Custom crop set."
                    else -> "Using centre crop."
                }
            else -> "Custom image wallpaper — ${displayName(uri)}. " +
                when {
                    stretched -> "Stretched to fill."
                    cropSet -> "Custom crop set."
                    else -> "Using centre crop."
                }
        }
        column.addView(body(wallpaperText))
        column.addView(button("Choose image wallpaper") { pickMedia("image/*", REQ_IMAGE) })
        column.addView(button("Choose video wallpaper") { pickMedia("video/*", REQ_VIDEO) })
        if (uri != null) {
            column.addView(button("Adjust crop") {
                openCropEditor(uri, isVideo, ThemeStore.crop(this))
            })
        }
        column.addView(button("Clear custom wallpaper") {
            ThemeStore.clearWallpaper(this)
            render()
        })

        column.addView(body(
            "Your choice is stored only on this device. The file itself is not copied " +
                "into the app; Android keeps giving the keyboard read access to the file you picked.",
            top = 18,
        ))

        setContentView(ScrollView(this).apply { addView(column) })
    }

    private fun pickMedia(type: String, requestCode: Int) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            this.type = type
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        runCatching { startActivityForResult(intent, requestCode) }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        if (requestCode != REQ_IMAGE && requestCode != REQ_VIDEO) return
        val uri = data.data ?: return
        runCatching {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        openCropEditor(uri, isVideo = requestCode == REQ_VIDEO, restored = null)
    }

    // ---- crop editor ---------------------------------------------------

    private fun openCropEditor(uri: Uri, isVideo: Boolean, restored: WallpaperCrop?) {
        cropUri = uri
        cropIsVideo = isVideo
        val previewBitmap = if (isVideo) loadVideoFrame(uri) else loadImageBitmap(uri)
        if (previewBitmap == null) {
            ThemeStore.saveWallpaper(this, uri, isVideo, null)
            Toast.makeText(this, "Preview unavailable; using centre crop", Toast.LENGTH_SHORT).show()
            render()
            return
        }
        val frame = wallpaperFrameSize()
        if (previewBitmap.width < frame.first || previewBitmap.height < frame.second) {
            showSmallMediaDialog(previewBitmap, uri, isVideo, restored, frame)
        } else {
            renderCrop(previewBitmap, restored)
        }
    }

    private fun wallpaperFrameSize(): Pair<Int, Int> {
        val width = resources.displayMetrics.widthPixels - dp(44)
        return width to (width / CropPreviewView.ASPECT).roundToInt()
    }

    private fun showSmallMediaDialog(
        bitmap: Bitmap,
        uri: Uri,
        isVideo: Boolean,
        restored: WallpaperCrop?,
        frame: Pair<Int, Int>,
    ) {
        if (isFinishing) return
        val kind = if (isVideo) "Video" else "Image"
        AlertDialog.Builder(this)
            .setTitle("$kind is small for a wallpaper")
            .setMessage(
                "This file is ${bitmap.width}×${bitmap.height}, smaller than the " +
                    "keyboard area (${frame.first}×${frame.second}). Enlarging it can " +
                    "look blurry. Stretch it to fill the keyboard, or crop it anyway?"
            )
            .setPositiveButton("Stretch to fill") { _, _ -> saveStretched(uri, isVideo) }
            .setNeutralButton("Crop anyway") { _, _ -> renderCrop(bitmap, restored) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun saveStretched(uri: Uri, isVideo: Boolean) {
        ThemeStore.saveWallpaper(this, uri, isVideo, crop = null, stretch = true)
        Toast.makeText(this, "Wallpaper stretched to fill", Toast.LENGTH_SHORT).show()
        render()
    }

    private fun renderCrop(bitmap: Bitmap, restored: WallpaperCrop?) {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(28), dp(22), dp(36))
        }
        column.addView(TextView(this).apply {
            text = "Crop wallpaper"
            textSize = 22f
            setPadding(0, 0, 0, dp(6))
        })
        column.addView(body(
            "Drag to choose the part shown behind the keys. Pinch to zoom in or out. " +
                "The frame matches the keyboard shape.",
        ))

        val previewHeight = ((resources.displayMetrics.widthPixels - dp(44)) / CropPreviewView.ASPECT).roundToInt()
        val preview = CropPreviewView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                previewHeight,
            ).apply { topMargin = dp(16) }
            setImage(bitmap, restored)
        }
        column.addView(preview)

        column.addView(button("Reset to centre") { preview.resetToCover() })
        column.addView(button("Stretch to fill (distorts)") {
            cropUri?.let { saveStretched(it, cropIsVideo) }
        })
        column.addView(button("Save crop") {
            val chosen = cropUri
            if (chosen != null) {
                ThemeStore.saveWallpaper(this, chosen, cropIsVideo, preview.currentCrop())
                Toast.makeText(this, "Crop saved to the keyboard", Toast.LENGTH_SHORT).show()
                render()
            }
        })
        column.addView(button("Cancel") { render() })

        setContentView(ScrollView(this).apply { addView(column) })
    }

    private fun loadImageBitmap(uri: Uri): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > 1800 || bounds.outHeight / sample > 1800) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }.getOrNull()

    private fun loadVideoFrame(uri: Uri): Bitmap? = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(this, uri)
            val frame = retriever.frameAtTime
            if (frame == null) {
                null
            } else if (frame.width <= 1800) {
                frame
            } else {
                val height = (frame.height * 1800f / frame.width).roundToInt()
                Bitmap.createScaledBitmap(frame, 1800, height, true)
            }
        } finally {
            retriever.release()
        }
    }.getOrNull()

    private fun displayName(uri: Uri): String =
        uri.lastPathSegment?.substringAfter(':')?.take(48) ?: "selected file"

    private val dp: (Int) -> Int
        get() = { (it * resources.displayMetrics.density).roundToInt() }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        textSize = 15f
        isAllCaps = false
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(9) }
    }

    private fun section(label: String) = TextView(this).apply {
        text = label
        textSize = 13f
        alpha = 0.6f
        isAllCaps = true
        letterSpacing = 0.08f
        setPadding(0, dp(24), 0, dp(4))
    }

    private fun body(label: String, top: Int = 0) = TextView(this).apply {
        text = label
        textSize = 14f
        alpha = 0.85f
        setLineSpacing(dp(4).toFloat(), 1f)
        setPadding(0, dp(top), 0, 0)
    }

    private companion object {
        const val REQ_IMAGE = 71
        const val REQ_VIDEO = 72
    }
}
