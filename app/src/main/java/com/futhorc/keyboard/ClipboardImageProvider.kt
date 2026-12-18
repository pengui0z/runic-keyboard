package com.futhorc.keyboard

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/**
 * Serves the small, short-lived copy of a pasted clipboard image to the editor.
 * The IME cannot re-delegate a temporary read grant it received from another
 * app's provider, so the image is cached here and handed over with
 * [android.view.inputmethod.InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION].
 */
class ClipboardImageProvider : ContentProvider() {

    override fun onCreate(): Boolean {
        runCatching { directory().mkdirs() }
        return true
    }

    override fun getType(uri: Uri): String? {
        val file = fileFor(uri) ?: return null
        return mimeFor(file)
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val file = fileFor(uri) ?: throw FileNotFoundException(uri.toString())
        if (mode != "r") throw FileNotFoundException("clipboard images are read-only")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    private fun directory(): File = File(context!!.cacheDir, DIRECTORY)

    private fun fileFor(uri: Uri): File? {
        val name = uri.lastPathSegment ?: return null
        if (name.isEmpty() || name.contains('/') || name.contains('\\') ||
            name == "." || name == ".."
        ) return null
        return runCatching {
            val dir = directory().canonicalPath
            val file = File(dir, name)
            if (file.isFile && file.parentFile?.canonicalPath == dir) file else null
        }.getOrNull()
    }

    companion object {
        const val DIRECTORY = "clipboard-images"

        fun authority(context: Context): String = "${context.packageName}.clipboard"

        fun uriFor(context: Context, file: File): Uri =
            Uri.Builder()
                .scheme("content")
                .authority(authority(context))
                .appendPath(file.name)
                .build()

        /** Normalise the few raster types commitContent handles reliably. */
        fun normalizedImageMime(mime: String?): String? = when (mime?.lowercase()) {
            "image/png" -> "image/png"
            "image/jpeg", "image/jpg" -> "image/jpeg"
            "image/gif" -> "image/gif"
            "image/webp" -> "image/webp"
            else -> null
        }

        fun extensionFor(mime: String): String? = when (mime) {
            "image/png" -> "png"
            "image/jpeg" -> "jpg"
            "image/gif" -> "gif"
            "image/webp" -> "webp"
            else -> null
        }

        fun mimeFor(file: File): String? = when (file.extension.lowercase()) {
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            else -> null
        }
    }
}
