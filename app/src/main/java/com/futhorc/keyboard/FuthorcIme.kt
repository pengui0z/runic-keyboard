package com.futhorc.keyboard

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.inputmethodservice.InputMethodService
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.max

/**
 * The IME. Owns the editor side: committing text, the transliteration
 * composing region, and editor actions.
 */
class FuthorcIme : InputMethodService(), RuneKeyboardView.Listener {

    private var keyboard: RuneKeyboardView? = null
    private var inputFrame: FrameLayout? = null
    private var wallpaperView: View? = null
    private var wallpaperPlaybackUri: Uri? = null
    private var wallpaperPlaybackResId: Int = 0
    private var mediaPlayer: MediaPlayer? = null
    private var wallpaperSurfaceTexture: SurfaceTexture? = null
    private var themeReceiverRegistered = false

    private val themeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            main.post { refreshTheme() }
        }
    }

    /** Raw Latin keys typed while transliterating, e.g. "t", "th". */
    private val compose = StringBuilder()

    /** Set while the service itself picks a board, so the choice isn't saved. */
    private var boardChosenByService = false

    /**
     * False in password, email, URL and number fields: the Latin board is
     * forced there and completing or correcting an address is more harm than
     * help.
     */
    private var suggestionsAllowed = false

    private val boardPrefs by lazy { getSharedPreferences("futhorc-keyboard", MODE_PRIVATE) }

    private val main = Handler(Looper.getMainLooper())

    // Autocorrect learning: if the user reverts the same autocorrect repeatedly,
    // stop autocorrecting that word.
    private var lastAutoOriginal: String? = null
    private var lastAutoCorrected: String? = null
    private val allowedWords: MutableSet<String> by lazy {
        (boardPrefs.getStringSet(KEY_AUTOCORRECT_ALLOW, emptySet()) ?: emptySet()).toMutableSet()
    }
    private val revertCounts: MutableMap<String, Int> by lazy { loadRevertCounts() }

    private fun loadRevertCounts(): MutableMap<String, Int> {
        // Learned only from this install's own local prefs; a fresh install
        // starts empty.
        val raw = boardPrefs.getString(KEY_AUTOCORRECT_REVERTS, null) ?: return mutableMapOf()
        val out = mutableMapOf<String, Int>()
        for (entry in raw.split('|')) {
            val parts = entry.split(':')
            if (parts.size == 2) {
                val word = parts[0]
                val count = parts[1].toIntOrNull() ?: continue
                if (word.isNotEmpty()) out[word] = count
            }
        }
        return out
    }

    private fun saveAutocorrectState() {
        val raw = revertCounts.entries.joinToString("|") { "${it.key}:${it.value}" }
        boardPrefs.edit()
            .putStringSet(KEY_AUTOCORRECT_ALLOW, allowedWords.toSet())
            .putString(KEY_AUTOCORRECT_REVERTS, raw)
            .apply()
    }

    private fun noteAutocorrect(original: String, corrected: String) {
        val key = original.lowercase()
        val same = lastAutoOriginal?.equals(original, ignoreCase = true) == true &&
            lastAutoCorrected?.equals(corrected, ignoreCase = true) == true
        if (same) {
            val count = (revertCounts[key] ?: 0) + 1
            revertCounts[key] = count
            if (count > 2) {
                allowedWords += key
            }
            saveAutocorrectState()
        }
        lastAutoOriginal = original
        lastAutoCorrected = corrected
    }

    private fun shouldSkipAutocorrect(typed: String): Boolean {
        return allowedWords.contains(typed.lowercase())
    }

    override fun onCreate() {
        super.onCreate()
        registerThemeReceiver()
        pinWindow()
        // The word list is a few thousand entries; read it off the main thread
        // and re-offer suggestions for whatever is on screen when it lands.
        Words.load(this) { main.post { refreshSuggestions() } }
    }

    override fun onCreateInputView(): View {
        val view = RuneKeyboardView(this)
        view.listener = this
        keyboard = view

        // The board is returned inside a frame anchored to the bottom. If the
        // system hands the input view a full-height window, gravity keeps the
        // keys on the floor instead of leaving them stranded at the top; if it
        // wraps content, the frame wraps with it and the window docks itself.
        val frame = object : FrameLayout(this) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
                val h = view.measuredHeight
                if (h > 0) {
                    val w = measuredWidth
                    for (i in 0 until childCount) {
                        val c = getChildAt(i)
                        if (c !== view) {
                            c.measure(
                                MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
                            )
                        }
                    }
                }
            }

            override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
                super.onLayout(changed, left, top, right, bottom)
                val h = view.height
                if (h <= 0) return
                val w = right - left
                val totalH = bottom - top
                for (i in 0 until childCount) {
                    val c = getChildAt(i)
                    if (c !== view) {
                        c.layout(0, totalH - h, w, totalH)
                    }
                }
            }
        }
        frame.setBackgroundColor(view.backgroundColor)
        inputFrame = frame
        frame.addView(
            view,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ),
        )

        setupWallpaper(frame, view)
        pinWindow()
        return frame
    }

    /**
     * Belt and braces for OEMs whose input-method theme ends up floating: force
     * the window to full width, wrapping height, docked to the bottom.
     */
    private fun pinWindow() {
        val w = window?.window ?: return
        val lp = w.attributes
        lp.width = ViewGroup.LayoutParams.MATCH_PARENT
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
        lp.gravity = Gravity.BOTTOM or Gravity.FILL_HORIZONTAL
        w.attributes = lp
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        compose.setLength(0)
        setCandidatesViewShown(false)
        val view = keyboard ?: return
        view.applyTheme()
        val frame = inputFrame
        if (frame != null && wallpaperView == null) setupWallpaper(frame, view)
        view.resetState()
        view.hideSuggestions()
        view.enterLabel = enterLabelFor(info)
        view.runeSet = rememberedRuneSet()
        // Number-only fields get the keypad automatically. Password/URL/email
        // fields get plain Latin. Everywhere else reopen on the last board.
        val numberField = isNumberField(info)
        val latinField = needsLatin(info)
        suggestionsAllowed = !latinField && !numberField
        val board = when {
            numberField -> Layer.NUMBER
            latinField -> Layer.LATIN
            else -> rememberedBoard()
        }
        chooseBoard(view, board)
        startWallpaper()
    }

    /** Select a board from the service's side, without recording it as a choice. */
    private fun chooseBoard(view: RuneKeyboardView, board: Layer) {
        boardChosenByService = true
        try {
            view.layer = board
        } finally {
            boardChosenByService = false
        }
    }

    private fun rememberedBoard(): Layer =
        if (boardPrefs.getString(KEY_BOARD, null) == Layer.LATIN.name)
            Layer.LATIN else Layer.RUNES

    private fun rememberedRuneSet(): RuneSet = runCatching {
        RuneSet.valueOf(boardPrefs.getString(KEY_RUNE_SET, RuneSet.FUTHORC.name) ?: RuneSet.FUTHORC.name)
    }.getOrDefault(RuneSet.FUTHORC)

    override fun onFinishInput() {
        flushCompose()
        super.onFinishInput()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        flushCompose()
        stopWallpaper()
        super.onFinishInputView(finishingInput)
    }

    override fun onWindowShown() {
        super.onWindowShown()
        startWallpaper()
    }

    override fun onWindowHidden() {
        stopWallpaper()
        super.onWindowHidden()
    }

    override fun onDestroy() {
        unregisterThemeReceiver()
        releaseWallpaper()
        clearClipboardImageCache()
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    // ---- editor helpers ------------------------------------------------

    /** Number/phone/datetime fields get the keypad automatically. */
    private fun isNumberField(info: EditorInfo): Boolean {
        return when (info.inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_NUMBER,
            InputType.TYPE_CLASS_PHONE,
            InputType.TYPE_CLASS_DATETIME -> true
            else -> false
        }
    }

    /**
     * Runes are not usable in a password, URL or email field, and typing
     * them there is actively annoying, so those get a plain Latin board.
     */
    private fun needsLatin(info: EditorInfo): Boolean {
        val type = info.inputType
        return when (type and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> when (type and InputType.TYPE_MASK_VARIATION) {
                InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_URI -> true

                else -> false
            }

            else -> false
        }
    }

    private fun enterLabelFor(info: EditorInfo): String =
        when (info.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_GO -> "Go"
            EditorInfo.IME_ACTION_SEARCH -> "Search"
            EditorInfo.IME_ACTION_SEND -> "Send"
            EditorInfo.IME_ACTION_NEXT -> "Next"
            EditorInfo.IME_ACTION_DONE -> "Done"
            else -> "↵"
        }

    // ---- Listener ------------------------------------------------------

    private fun runePunctuationActive(): Boolean {
        val view = keyboard ?: return false
        return view.layer == Layer.RUNES || view.layer == Layer.ALT ||
            (view.layer == Layer.LATIN && view.translit)
    }

    override fun onText(text: String) {
        val view = keyboard
        val transliterating = view != null &&
            view.layer == Layer.LATIN && view.translit &&
            text.length == 1 && text[0].isLetter()

        if (transliterating) {
            view?.hideSuggestions()
            compose.append(text)
            val ic = currentInputConnection
            if (ic != null && compose.isNotEmpty()) {
                ic.setComposingText(Translit.convert(compose.toString(), view?.translitSet ?: RuneSet.FUTHORC), 1)
            }
            if (view != null) refreshNextLetterPrediction(view)
            return
        }

        val out = when {
            runePunctuationActive() && text == "," -> "᛬"
            runePunctuationActive() && text == "." -> "᛭"
            else -> text
        }
        flushCompose()
        currentInputConnection?.commitText(out, 1)
        refreshSuggestions()
    }

    override fun onBackspace(repeating: Boolean) {
        val view = keyboard
        if (view != null && view.layer == Layer.LATIN && view.translit && compose.isNotEmpty()) {
            compose.deleteCharAt(compose.length - 1)
            val ic = currentInputConnection
            if (compose.isEmpty()) ic?.finishComposingText()
            else ic?.setComposingText(Translit.convert(compose.toString(), view?.translitSet ?: RuneSet.FUTHORC), 1)
            refreshNextLetterPrediction(view)
            return
        }
        flushCompose()
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        refreshSuggestions()
    }

    override fun onSpace() {
        flushCompose()
        if (runePunctuationActive()) {
            currentInputConnection?.commitText("᛫", 1)
            keyboard?.hideSuggestions()
            return
        }
        autoCorrect()
        currentInputConnection?.commitText(" ", 1)
        keyboard?.hideSuggestions()
    }

    override fun onEnter() {
        flushCompose()
        autoCorrect()
        keyboard?.hideSuggestions()
        if (!sendDefaultEditorAction(false)) sendKeyChar('\n')
    }

    /** Take a word from the suggestion strip: replace the current word, space. */
    override fun onSuggestion(word: String) {
        val typed = wordBeforeCursor()
        if (typed != null) replaceWord(typed, word)
        currentInputConnection?.commitText(" ", 1)
        keyboard?.hideSuggestions()
    }

    /**
     * Open the system keyboard switcher. This is the same thing the strip's
     * "keyboard ▾" button does — deliberately the picker rather than
     * switchToNextInputMethod, so you can see what you are switching to.
     */
    override fun onGlobe() {
        val imm = getSystemService(InputMethodManager::class.java) ?: return
        runCatching { imm.showInputMethodPicker() }
    }

    override fun onThemes() {
        val intent = Intent(this, ThemeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(intent) }
    }

    override fun onPaste() {
        val manager = getSystemService(ClipboardManager::class.java) ?: return
        val clip = manager.primaryClip
        val imageMime = clipboardImageMime(clip)
        if (imageMime != null) {
            commitClipboardImage(clip!!, imageMime)
            return
        }
        val text = runCatching {
            clip?.let { current ->
                if (current.itemCount > 0) {
                    current.getItemAt(0).coerceToText(this).toString()
                } else {
                    null
                }
            }
        }.getOrNull()
        if (text.isNullOrEmpty()) {
            Toast.makeText(this, "Clipboard empty — set this keyboard as default to read it", Toast.LENGTH_SHORT).show()
            return
        }
        val connection = currentInputConnection ?: return
        connection.commitText(text, 1)
    }

    private fun clipboardImageMime(clip: ClipData?): String? {
        if (clip == null) return null
        for (index in 0 until clip.description.mimeTypeCount) {
            val mime = ClipboardImageProvider.normalizedImageMime(
                clip.description.getMimeType(index),
            )
            if (mime != null) return mime
        }
        return null
    }

    private fun commitClipboardImage(clip: ClipData, mimeType: String) {
        val editor = currentInputEditorInfo
        val accepted = editor?.contentMimeTypes?.any { supported ->
            ClipDescription.compareMimeTypes(mimeType, supported)
        } == true
        if (!accepted) {
            Toast.makeText(this, "This field does not accept images", Toast.LENGTH_SHORT).show()
            return
        }
        val file = cacheClipboardImage(clip, mimeType)
        if (file == null) {
            Toast.makeText(this, "Could not read the copied image", Toast.LENGTH_SHORT).show()
            return
        }
        val contentInfo = InputContentInfo(
            ClipboardImageProvider.uriFor(this, file),
            ClipDescription("Copied image", arrayOf(mimeType)),
            null,
        )
        val committed = runCatching {
            currentInputConnection?.commitContent(
                contentInfo,
                InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION,
                null,
            ) == true
        }.getOrDefault(false)
        if (!committed) {
            runCatching { file.delete() }
            Toast.makeText(this, "This field did not accept the image", Toast.LENGTH_SHORT).show()
        }
    }

    /** Copy the clipboard URI into our own cache so the editor can be granted access. */
    private fun cacheClipboardImage(clip: ClipData, mimeType: String): File? {
        val source = (0 until clip.itemCount)
            .map { clip.getItemAt(it).uri }
            .firstOrNull { it != null } ?: return null
        val extension = ClipboardImageProvider.extensionFor(mimeType) ?: return null
        val directory = File(cacheDir, ClipboardImageProvider.DIRECTORY)
        if (!directory.isDirectory && !directory.mkdirs()) return null
        runCatching {
            directory.listFiles()?.forEach { runCatching { it.delete() } }
        }
        val file = File(directory, "clip-${System.nanoTime()}.$extension")
        return try {
            contentResolver.openInputStream(source)?.use { input ->
                FileOutputStream(file).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_CLIPBOARD_IMAGE_BYTES) {
                            throw IOException("clipboard image too large")
                        }
                        output.write(buffer, 0, read)
                    }
                }
            } ?: return null
            if (file.length() == 0L) {
                runCatching { file.delete() }
                null
            } else {
                file
            }
        } catch (_: Throwable) {
            runCatching { file.delete() }
            null
        }
    }

    private fun clearClipboardImageCache() {
        runCatching {
            File(cacheDir, ClipboardImageProvider.DIRECTORY).listFiles()
                ?.forEach { runCatching { it.delete() } }
        }
    }

    /** Remember a board the user picked, so the next session opens on it. */
    override fun onRuneSetChanged(set: RuneSet) {
        boardPrefs.edit().putString(KEY_RUNE_SET, set.name).apply()
    }

    override fun onBoardChanged(layer: Layer) {
        if (!boardChosenByService) {
            boardPrefs.edit().putString(KEY_BOARD, layer.name).apply()
        }
        if (layer == Layer.LATIN) refreshSuggestions() else keyboard?.hideSuggestions()
    }

    // ---- theme + wallpaper ---------------------------------------------

    private fun registerThemeReceiver() {
        if (themeReceiverRegistered) return
        val filter = IntentFilter(ThemeStore.ACTION_THEME_CHANGED)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(themeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(themeReceiver, filter)
            }
            themeReceiverRegistered = true
        } catch (_: Throwable) {
            // A duplicate registration or a restricted OEM is harmless here.
        }
    }

    private fun unregisterThemeReceiver() {
        if (!themeReceiverRegistered) return
        runCatching { unregisterReceiver(themeReceiver) }
        themeReceiverRegistered = false
    }

    /** Re-read the theme manager's choices without recreating the input view. */
    private fun refreshTheme() {
        val view = keyboard ?: return
        val frame = inputFrame ?: return
        view.applyTheme()
        frame.setBackgroundColor(view.backgroundColor)
        setupWallpaper(frame, view)
    }

    /** The old bundled clip stays as a debug-only fallback; public users pick their own. */
    private fun wallpaperResId(): Int =
        resources.getIdentifier("keyboard_bg", "raw", packageName)

    private fun setupWallpaper(container: FrameLayout, keyboardView: RuneKeyboardView) {
        removeWallpaperView()
        val uri = ThemeStore.wallpaperUri(this)
        when {
            uri != null && ThemeStore.wallpaperIsVideo(this) ->
                setupVideoWallpaper(container, keyboardView, uri, 0)

            uri != null -> setupImageWallpaper(container, keyboardView, uri)

            !BuildConfig.PUBLIC_BUILD && wallpaperResId() != 0 ->
                setupVideoWallpaper(container, keyboardView, null, wallpaperResId())

            else -> {
                keyboardView.wallpaperMode = false
                keyboardView.setBackgroundColor(keyboardView.backgroundColor)
                container.setBackgroundColor(keyboardView.backgroundColor)
            }
        }
    }

    private fun addWallpaperView(
        container: FrameLayout,
        keyboardView: RuneKeyboardView,
        view: View,
    ) {
        wallpaperView = view
        keyboardView.wallpaperMode = true
        keyboardView.setBackgroundColor(Color.TRANSPARENT)
        container.setBackgroundColor(Color.TRANSPARENT)
        container.addView(
            view,
            0,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                Gravity.BOTTOM,
            ),
        )
    }

    private fun setupImageWallpaper(
        container: FrameLayout,
        keyboardView: RuneKeyboardView,
        uri: Uri,
    ) {
        val bitmap = runCatching {
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        }.getOrNull() ?: return
        val stretch = ThemeStore.wallpaperStretch(this)
        val crop = if (stretch) null else ThemeStore.crop(this)
        val image = ImageView(this).apply {
            scaleType = when {
                stretch -> ImageView.ScaleType.FIT_XY
                crop == null -> ImageView.ScaleType.CENTER_CROP
                else -> ImageView.ScaleType.MATRIX
            }
            setImageBitmap(bitmap)
        }
        addWallpaperView(container, keyboardView, image)
        if (crop != null) {
            fun applyCrop() {
                if (image.width <= 0 || image.height <= 0) return
                val scale = crop.scale * image.width
                image.imageMatrix = Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(crop.dx * image.width, crop.dy * image.height)
                }
            }
            image.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyCrop() }
            applyCrop()
        }
    }

    private fun setupVideoWallpaper(
        container: FrameLayout,
        keyboardView: RuneKeyboardView,
        uri: Uri?,
        resId: Int,
    ) {
        val texture = TextureView(this).apply { isOpaque = false }
        wallpaperPlaybackUri = uri
        wallpaperPlaybackResId = resId
        addWallpaperView(container, keyboardView, texture)

        texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                wallpaperSurfaceTexture = surface
                playWallpaper(surface, width, height)
            }

            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                configureVideoCrop(width, height)
            }

            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                if (wallpaperSurfaceTexture === surface) wallpaperSurfaceTexture = null
                releaseWallpaperPlayer()
                return true
            }

            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
        }

        keyboardView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val w = texture.width
            val h = texture.height
            if (w > 0 && h > 0) configureVideoCrop(w, h)
        }
    }

    private fun playWallpaper(surfaceTexture: SurfaceTexture, viewWidth: Int, viewHeight: Int) {
        val uri = wallpaperPlaybackUri
        val resId = wallpaperPlaybackResId
        if (uri == null && resId == 0) return
        releaseWallpaperPlayer()
        try {
            // Match the buffer to the video, otherwise MediaPlayer bakes
            // letterbox bars into it and no TextureView transform can stretch
            // the picture itself afterwards.
            val source = wallpaperVideoSize(uri, resId) ?: (viewWidth to viewHeight)
            runCatching { surfaceTexture.setDefaultBufferSize(source.first, source.second) }
            val surface = Surface(surfaceTexture)
            val player = MediaPlayer()
            if (uri != null) {
                player.setDataSource(this, uri)
            } else {
                val afd = resources.openRawResourceFd(resId) ?: return
                player.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
            }
            player.setSurface(surface)
            player.isLooping = true
            player.setVolume(0f, 0f)
            player.setOnPreparedListener { mp ->
                mp.isLooping = true
                runCatching { surfaceTexture.setDefaultBufferSize(mp.videoWidth, mp.videoHeight) }
                configureVideoCrop(viewWidth, viewHeight, mp.videoWidth, mp.videoHeight)
                mp.start()
            }
            player.setOnVideoSizeChangedListener { mp, _, _ ->
                val tv = wallpaperView as? TextureView ?: return@setOnVideoSizeChangedListener
                runCatching { surfaceTexture.setDefaultBufferSize(mp.videoWidth, mp.videoHeight) }
                configureVideoCrop(tv.width, tv.height, mp.videoWidth, mp.videoHeight)
            }
            player.prepareAsync()
            mediaPlayer = player
        } catch (_: Throwable) {
            releaseWallpaperPlayer()
        }
    }

    private fun wallpaperVideoSize(uri: Uri?, resId: Int): Pair<Int, Int>? {
        val retriever = MediaMetadataRetriever()
        try {
            if (uri != null) {
                retriever.setDataSource(this, uri)
            } else {
                val afd = resources.openRawResourceFd(resId) ?: return null
                try {
                    retriever.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                } finally {
                    afd.close()
                }
            }
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            return if (width != null && height != null && width > 0 && height > 0) {
                width to height
            } else {
                null
            }
        } catch (_: Throwable) {
            return null
        } finally {
            retriever.release()
        }
    }

    private fun configureVideoCrop(viewWidth: Int, viewHeight: Int) {
        val mp = mediaPlayer ?: return
        configureVideoCrop(viewWidth, viewHeight, mp.videoWidth, mp.videoHeight)
    }

    /**
     * Apply the saved crop, or center-crop the video when no crop was chosen.
     */
    private fun configureVideoCrop(viewWidth: Int, viewHeight: Int, videoWidth: Int, videoHeight: Int) {
        val texture = wallpaperView as? TextureView ?: return
        if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) return
        if (ThemeStore.wallpaperStretch(this)) {
            // The surface buffer now has the video's own aspect ratio, so the
            // identity transform stretches it to fill the keyboard exactly.
            texture.setTransform(Matrix())
            return
        }
        val saved = ThemeStore.crop(this)
        if (saved != null) {
            // saved.scale is source pixels per pixel in the crop preview.
            // TextureView's matrix works in fractions of the view, hence the
            // per-axis conversion below.
            texture.setTransform(Matrix().apply {
                setScale(
                    saved.scale * videoWidth.toFloat() / viewWidth.toFloat(),
                    saved.scale * videoHeight.toFloat() / viewHeight.toFloat(),
                )
                postTranslate(saved.dx * viewWidth, saved.dy * viewHeight)
            })
            return
        }
        val pixelScale = max(
            viewWidth.toFloat() / videoWidth.toFloat(),
            viewHeight.toFloat() / videoHeight.toFloat(),
        )
        val dx = (viewWidth - videoWidth * pixelScale) / 2f
        val dy = (viewHeight - videoHeight * pixelScale) / 2f
        texture.setTransform(Matrix().apply {
            setScale(
                pixelScale * videoWidth.toFloat() / viewWidth.toFloat(),
                pixelScale * videoHeight.toFloat() / viewHeight.toFloat(),
            )
            postTranslate(dx, dy)
        })
    }

    private fun startWallpaper() {
        val player = mediaPlayer ?: return
        try {
            if (!player.isPlaying) player.start()
        } catch (_: Throwable) {
        }
    }

    private fun stopWallpaper() {
        val player = mediaPlayer ?: return
        try {
            if (player.isPlaying) player.pause()
        } catch (_: Throwable) {
        }
    }

    private fun releaseWallpaperPlayer() {
        val player = mediaPlayer ?: return
        mediaPlayer = null
        try {
            player.stop()
        } catch (_: Throwable) {
        }
        try {
            player.release()
        } catch (_: Throwable) {
        }
    }

    private fun removeWallpaperView() {
        releaseWallpaperPlayer()
        wallpaperView?.let { (it.parent as? ViewGroup)?.removeView(it) }
        wallpaperView = null
        wallpaperPlaybackUri = null
        wallpaperPlaybackResId = 0
    }

    private fun releaseWallpaper() = removeWallpaperView()

    // ---- suggestions ---------------------------------------------------

    /**
     * Offer completions (or near misses) for the word under the cursor. Only
     * the Latin board gets them: on the rune board there is no English word to
     * complete, and during transliteration the composing region is ours.
     */
    private fun refreshSuggestions() {
        val view = keyboard ?: return
        refreshNextLetterPrediction(view)
        if (!suggestionsAllowed || view.layer != Layer.LATIN || view.translit) {
            view.hideSuggestions()
            return
        }
        val word = wordBeforeCursor()
        if (word == null || word.length < 2) {
            view.hideSuggestions()
            return
        }
        val capitalise = word.first().isUpperCase()
        val words = Words.suggestions(word, SUGGESTIONS).map { candidate ->
            if (capitalise) candidate.replaceFirstChar { it.uppercaseChar() } else candidate
        }
        if (words.isEmpty()) view.hideSuggestions() else view.showSuggestions(words)
    }

    /**
     * Push a gentle next-letter prediction into the view for anchored
     * key-target resizing. Works on every board (including transliteration),
     * unlike the suggestion strip; it only affects touch hit boxes.
     */
    private fun refreshNextLetterPrediction(view: RuneKeyboardView) {
        val prefix = if (view.layer == Layer.LATIN && view.translit) {
            compose.toString()
        } else {
            wordBeforeCursor()
        }
        if (prefix.isNullOrEmpty() || !suggestionsAllowed) {
            view.setNextLetterScores(emptyMap())
            return
        }
        view.setNextLetterScores(Words.nextLetterScores(prefix))
    }

    /**
     * Fix the finished word in place when it is one of the known slips or a
     * one-edit misspelling of a common word. Names and real words are left be.
     */
    private fun autoCorrect() {
        val view = keyboard ?: return
        if (!suggestionsAllowed || view.layer != Layer.LATIN || view.translit) return
        val typed = wordBeforeCursor() ?: return
        if (shouldSkipAutocorrect(typed)) {
            lastAutoOriginal = null
            lastAutoCorrected = null
            return
        }
        val fixed = Words.correction(typed) ?: return
        if (fixed.equals(typed, ignoreCase = true)) return

        noteAutocorrect(typed, fixed)
        if (shouldSkipAutocorrect(typed)) {
            lastAutoOriginal = null
            lastAutoCorrected = null
            return
        }

        val replacement = if (typed.first().isUpperCase()) {
            fixed.replaceFirstChar { it.uppercaseChar() }
        } else {
            fixed
        }
        replaceWord(typed, replacement)
    }

    /** The run of letters and apostrophes immediately before the cursor. */
    private fun wordBeforeCursor(): String? {
        val connection = currentInputConnection ?: return null
        val before = connection.getTextBeforeCursor(MAX_WORD, 0)?.toString() ?: return null
        return WORD_TAIL.find(before)?.value
    }

    /** Replace [typed] just before the cursor with [replacement]. */
    private fun replaceWord(typed: String, replacement: String) {
        val connection = currentInputConnection ?: return
        connection.beginBatchEdit()
        try {
            connection.deleteSurroundingText(typed.length, 0)
            connection.commitText(replacement, 1)
        } finally {
            connection.endBatchEdit()
        }
    }

    /** Commit the transliteration buffer and drop the composing region. */
    private fun flushCompose() {
        if (compose.isEmpty()) return
        compose.setLength(0)
        currentInputConnection?.finishComposingText()
    }

    private companion object {
        const val MAX_CLIPBOARD_IMAGE_BYTES = 20L * 1024L * 1024L
        /** Which board to reopen on: "RUNES" or "LATIN". */
        const val KEY_BOARD = "board"
        /** Which rune set the rune boards render. */
        const val KEY_RUNE_SET = "rune_set"
        /** Words the user has taught autocorrect not to change. */
        const val KEY_AUTOCORRECT_ALLOW = "autocorrect_allow"
        /** Revert counts for repeated autocorrect fixes. */
        const val KEY_AUTOCORRECT_REVERTS = "autocorrect_reverts"

        /** How far back to look for the word being typed. */
        const val MAX_WORD = 32

        /** Words offered at once in the strip. */
        const val SUGGESTIONS = 3

        val WORD_TAIL = Regex("[A-Za-z']+$")
    }
}
