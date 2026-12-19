package com.futhorc.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A keyboard drawn entirely with Canvas: no XML key map, no deprecated
 * android.inputmethodservice.KeyboardView, and no dependency on the system
 * font having Runic coverage.
 *
 * The view owns its own layer/shift/transliterate state; the IME service owns
 * everything to do with the editor.
 */
class RuneKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    interface Listener {
        fun onText(text: String)
        fun onBackspace(repeating: Boolean)
        fun onSpace()
        fun onEnter()
        fun onGlobe()

        /** The user moved between the futhorc and Latin boards. */
        fun onBoardChanged(layer: Layer)

        /** The user picked a different rune set. */
        fun onRuneSetChanged(set: RuneSet)

        /** A word in the suggestion strip was tapped. */
        fun onSuggestion(word: String)

        /** The top-bar cogwheel was tapped. */
        fun onThemes()

        /** The top-bar clipboard button was tapped. */
        fun onPaste()
    }

    var listener: Listener? = null

    var layer: Layer = Layer.RUNES
        set(value) {
            if (field == value) return
            field = value
            pressed = null
            stopRepeat()
            rebuild()
            // Rows add up to the same height on every layer, but ask anyway so
            // a future layer with a different shape can't leave us stale.
            requestLayout()
            invalidate()
            if (value == Layer.RUNES || value == Layer.LATIN) listener?.onBoardChanged(value)
        }

    var runeSet: RuneSet = RuneSet.FUTHORC
        set(value) {
            if (field == value) return
            field = value
            if (layer == Layer.RUNES || layer == Layer.ALT) {
                rebuild()
                invalidate()
            }
            listener?.onRuneSetChanged(value)
        }

    var latinShift: Boolean = false
        private set

    /** Which board "?123" was pressed from, so the symbols board can return. */
    private var symbolsReturn: Layer = Layer.RUNES

    /** Which board the emoji button was pressed on, so its "abc" can return. */
    private var emojiReturn: Layer = Layer.RUNES

    /** Which emoji page is showing; the tab row under the emoji switches it. */
    private var emojiGroup = 0

    /** Current emoji search query. */
    private var emojiQuery: String = ""

    /** Page into the emoji grid or search results. */
    private var emojiPage: Int = 0

    private val recentEmojis: MutableList<String> = loadRecentEmojis()

    private fun loadRecentEmojis(): MutableList<String> {
        // Fresh installs start empty; history is local to this app only.
        val raw = context.getSharedPreferences("futhorc-keyboard", android.content.Context.MODE_PRIVATE)
            .getString("recent_emojis", null) ?: return mutableListOf()
        if (raw.isBlank()) return mutableListOf()
        return raw.split("\u0001").filter { it.isNotBlank() }.toMutableList()
    }

    private fun saveRecentEmojis() {
        context.getSharedPreferences("futhorc-keyboard", android.content.Context.MODE_PRIVATE)
            .edit().putString("recent_emojis", recentEmojis.joinToString("\u0001")).apply()
    }

    private fun recordEmoji(emoji: String) {
        recentEmojis.remove(emoji)
        recentEmojis.add(0, emoji)
        if (recentEmojis.size > 60) {
            recentEmojis.subList(60, recentEmojis.size).clear()
        }
        saveRecentEmojis()
    }

    /**
     * Full result list for the current emoji layer. Recents lead, but the
     * whole catalogue follows them so paging never traps the user in recents.
     */
    private fun emojiGridForLayout(): List<String> = when (layer) {
        Layer.EMOJI_SEARCH -> Emoji.allMatching(emojiQuery)
        Layer.EMOJI -> if (recentEmojis.isEmpty()) Emoji.all else (recentEmojis + Emoji.all).distinct()
        else -> emptyList()
    }

    private fun emojiPageSize(): Int = if (layer == Layer.EMOJI_SEARCH) 7 else 27

    private fun clampEmojiPage(results: List<String>) {
        val size = emojiPageSize()
        val pages = maxOf(1, (results.size + size - 1) / size)
        emojiPage = ((emojiPage % pages) + pages) % pages
    }

    private fun rowsForCurrentLayer(): List<List<KeySpec>> {
        val results = emojiGridForLayout()
        clampEmojiPage(results)
        return Layouts.rows(
            layer, latinShift, enterLabel, backLayerFor(layer), emojiGroup, runeSet,
            results, emojiPage,
        )
    }

    private fun turnEmojiPage(forward: Boolean) {
        val results = emojiGridForLayout()
        val size = emojiPageSize()
        val pages = maxOf(1, (results.size + size - 1) / size)
        val step = if (forward) 1 else -1
        emojiPage = ((emojiPage + step) % pages + pages) % pages
        rebuild()
        invalidate()
    }

    /** Words the service wants offered above the keyboard; empty hides them. */
    private var suggestions: List<String> = emptyList()

    /**
     * Plausible next letters for the word being typed. Used only to gently
     * enlarge hit targets; it never changes what a key commits.
     */
    private var nextLetterScores: Map<Char, Float> = emptyMap()

    /** Set when the user taps the chevron: show the toolbar, not suggestions. */
    private var toolbarForced = false

    var translit: Boolean = false
        private set

    var translitSet: RuneSet = RuneSet.FUTHORC
        set(value) {
            field = value
        }

    var enterLabel: String = "↵"
        set(value) {
            if (field == value) return
            field = value
            rebuild()
            invalidate()
        }

    fun resetState() {
        latinShift = false
        translit = false
        nextLetterScores = emptyMap()
        // Keep the board the user was on — futhorc or Latin — while collapsing
        // the sub-boards (forms, symbols, emoji) back to their base.
        val from = when (layer) {
            Layer.SYMBOLS -> symbolsReturn
            Layer.EMOJI, Layer.EMOJI_SEARCH -> emojiReturn
            else -> layer
        }
        val base = if (from == Layer.LATIN) Layer.LATIN else Layer.RUNES
        symbolsReturn = base
        emojiReturn = base
        if (layer != base) layer = base else rebuild()
        invalidate()
    }

    /** Offer [words] in the strip above the keys (empty hides the strip). */
    fun showSuggestions(words: List<String>) {
        toolbarForced = false
        if (suggestions == words) {
            placeChromeButtons()
            invalidate()
            return
        }
        suggestions = words
        placeChromeButtons()
        invalidate()
    }

    fun hideSuggestions() {
        toolbarForced = false
        if (suggestions.isEmpty()) return
        suggestions = emptyList()
        placeChromeButtons()
        invalidate()
    }

    /** Update the predicted next-letter map used for key-target resizing. */
    fun setNextLetterScores(scores: Map<Char, Float>) {
        val fresh = scores.filterValues { it >= 0.05f }
        if (nextLetterScores == fresh) return
        nextLetterScores = fresh
        invalidate()
    }

    // ---- painting -----------------------------------------------------

    private var palette = Palette(context)
    private val runicTypeface = Fonts.runic(context)
    private val uiTypeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    /** The board's own backdrop, so whatever hosts it can match. */
    val backgroundColor: Int get() = palette.background

    /** Re-read the saved preset, opacity and background after a theme change. */
    fun applyTheme() {
        palette = Palette(context)
        wallpaperMode = wallpaperMode
        updateBackground()
        rebuild()
        invalidate()
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val bgPaint = Paint()
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = uiTypeface
    }

    private val audio: AudioManager? =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val soundEnabled: Boolean = try {
        Settings.System.getInt(context.contentResolver, Settings.System.SOUND_EFFECTS_ENABLED, 0) == 1
    } catch (t: Throwable) {
        false
    }

    // ---- geometry -----------------------------------------------------

    private class Box(val spec: KeySpec, val rect: RectF)
    private class Row(val boxes: List<Box>, val top: Float, val bottom: Float)

    private val rows = ArrayList<Row>()
    private var rowHeight = 0f
    private var gap = 0f
    private var padH = 0f
    private var padTop = 0f
    private var padBottom = 0f
    private var cornerRadius = 0f

    /** Slim strip above the keys holding board/mode switches and the switcher. */
    private var chromeHeight = 0f
    private val chromeButtons = ArrayList<ChromeButton>()

    /** A pill in the strip: a switch, or (with [word]) a suggestion chip. */
    private class ChromeButton(
        val action: KeyAction?,
        val label: String,
        val accent: Boolean,
        val word: String? = null,
    ) {
        val rect = RectF()
    }

    private val chromePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        typeface = uiTypeface
    }

    // ---- touch state --------------------------------------------------

    private var pressed: Box? = null
    private var chromeDown: ChromeButton? = null
    private var downTime = 0L
    private val handler = Handler(Looper.getMainLooper())

    private val repeatAction = object : Runnable {
        override fun run() {
            if (pressed?.spec?.action == KeyAction.BACKSPACE) {
                listener?.onBackspace(true)
                handler.postDelayed(this, 55L)
            }
        }
    }

    private fun stopRepeat() = handler.removeCallbacks(repeatAction)

    // ---- measurement / layout -----------------------------------------

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val dm = resources.displayMetrics
        val density = dm.density
        val screenLong = max(dm.widthPixels, dm.heightPixels)

        // A keyboard is as wide as the display. If a window measures us as
        // wrap-content, or hands us a spec narrower than the screen, claim the
        // display width: otherwise the board shrinks into a narrow strip in
        // the middle of the screen.
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        var widthPx = if (widthSize > 0) widthSize else dm.widthPixels
        if (widthMode != MeasureSpec.EXACTLY) widthPx = max(widthPx, dm.widthPixels)
        widthPx = min(widthPx, screenLong)

        val rowCount = rowsForCurrentLayer().size

        // The Latin board is drawn to Gboard's measurements: its keys sit close
        // to the screen edge and to each other, with softer corners. The rune
        // boards keep the airier grid they were drawn for.
        val gboard = layer == Layer.LATIN
        val baseGap = widthPx * 0.011f
        gap = widthPx * if (gboard) 0.006f else 0.011f
        padH = widthPx * if (gboard) 0.008f else 0.011f

        // The whole panel is sized from a five-row board (the tallest layout).
        // Every board uses that same row height so keys don't jump in size when
        // switching. The Latin board is a touch bigger for easier tapping.
        // Size to the screen, not to the IME window's previous measured height
        // (which would shrink us on re-measure).
        val panelShare = if (gboard) 0.38f else PANEL_SHARE
        val panel = screenLong * panelShare

        // The strip keeps one height on every board. Use the baseline gap so
        // the chrome doesn't shift when the board's horizontal gap changes.
        val chromeRow = (panel - baseGap * 4f - 4f * density) /
            (FIVE_ROWS + CHROME_UNITS + PAD_TOP_UNITS + PAD_BOTTOM_UNITS)
        chromeHeight = chromeRow * CHROME_UNITS

        val vertical = FIVE_ROWS + PAD_TOP_UNITS + PAD_BOTTOM_UNITS
        rowHeight = ((panel - chromeHeight - baseGap * (FIVE_ROWS - 1) - 4f * density) / vertical)
            .coerceIn(density * 30f, density * 72f)

        padTop = rowHeight * PAD_TOP_UNITS
        padBottom = rowHeight * PAD_BOTTOM_UNITS + 4f * density
        cornerRadius = rowHeight * if (gboard) 0.10f else 0.17f

        val total = chromeHeight + rowHeight * rowCount + gap * (rowCount - 1) +
            padTop + padBottom
        setMeasuredDimension(widthPx, total.roundToInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateBackground()
        rebuild()
    }

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        applyTheme()
    }

    private fun rebuild() {
        rows.clear()
        if (width == 0 || rowHeight <= 0f) return

        val data = rowsForCurrentLayer()
        var y = chromeHeight + padTop
        for (specs in data) {
            if (specs.isEmpty()) continue
            val weight = specs.fold(0f) { acc, spec -> acc + spec.width }
            val available = width - padH * 2f - gap * (specs.size - 1)
            if (weight <= 0f || available <= 0f) continue
            val unit = available / weight

            var x = padH
            val boxes = ArrayList<Box>(specs.size)
            for (spec in specs) {
                val keyWidth = unit * spec.width
                // A NONE key is a gap: it consumes its width so the letters
                // line up, but gets no box, so it cannot be tapped or drawn.
                if (spec.action != KeyAction.NONE) {
                    boxes.add(Box(spec, RectF(x, y, x + keyWidth, y + rowHeight)))
                }
                x += keyWidth + gap
            }
            rows.add(Row(boxes, y, y + rowHeight))
            y += rowHeight + gap
        }
        placeChromeButtons()
    }

    /** Where the way-out key of a sub-board should lead back to. */
    private fun backLayerFor(layer: Layer): Layer = when (layer) {
        Layer.SYMBOLS -> symbolsReturn
        Layer.EMOJI, Layer.EMOJI_SEARCH -> emojiReturn
        else -> Layer.RUNES
    }

    /**
     * The strip does double duty, like a phone keyboard's suggestion bar: a
     * word being typed fills it with three suggestions and a chevron, and a
     * finished (or untouched) word shows the toolbar instead. Right-to-left:
     * the board switch, transliteration on the Latin board, emoji, then the
     * system keyboard switcher.
     */
    private fun placeChromeButtons() {
        chromeButtons.clear()
        if (width <= 0 || chromeHeight <= 0f) return

        if (layer == Layer.EMOJI_SEARCH) {
            placeEmojiSearchRow()
            return
        }

        if (layer == Layer.LATIN && suggestions.isNotEmpty() && !toolbarForced) {
            placeSuggestionRow()
            return
        }

        val pillHeight = chromeHeight * 0.80f
        val top = (chromeHeight - pillHeight) / 2f
        val padX = chromeHeight * 0.50f
        hintPaint.typeface = uiTypeface
        hintPaint.textSize = pillHeight * 0.46f

        // Compact glyphs keep the strip from being cut off on narrow screens.
        // The board button shows where it takes you: a rune on Latin, "Aa" on
        // the rune boards.
        val buttons = ArrayList<ChromeButton>(4)
        buttons += if (layer == Layer.LATIN) {
            ChromeButton(KeyAction.TO_RUNES, symbol("ᚠ", "R"), accent = false)
        } else {
            ChromeButton(KeyAction.TO_LATIN, "Aa", accent = false)
        }
        if (layer == Layer.LATIN) {
            val toggle = symbol("⇄", "tr")
            val translitLabel = if (translit) toggle + when (translitSet) {
                RuneSet.FUTHORC -> "AS"
                RuneSet.ELDER -> "EF"
                RuneSet.YOUNGER_LONG -> "YL"
                RuneSet.YOUNGER_SHORT -> "YS"
                RuneSet.MEDIEVAL -> "Med"
            } else toggle
            buttons += ChromeButton(KeyAction.TRANSLIT, translitLabel, accent = translit)
        }
        if (layer != Layer.EMOJI) {
            buttons += ChromeButton(KeyAction.TO_EMOJI, symbol("☺", "em"), accent = false)
        }
        buttons += ChromeButton(KeyAction.PASTE, symbol("⎘", "⧉"), accent = false)
        buttons += ChromeButton(KeyAction.GLOBE, symbol("⌨", "kb") + "▾", accent = false)
        buttons += ChromeButton(KeyAction.THEMES, cogLabel(), accent = false)
        var right = width - padH
        for (button in buttons.asReversed()) {
            val pillWidth = hintPaint.measureText(button.label) + padX * 2f
            button.rect.set(right - pillWidth, top, right, top + pillHeight)
            right -= pillWidth + chromeHeight * 0.20f
        }
        chromeButtons.addAll(buttons)
    }

    private fun placeEmojiSearchRow() {
        val pillHeight = chromeHeight * 0.80f
        val top = (chromeHeight - pillHeight) / 2f
        val right = width - padH

        val gap = chromeHeight * 0.20f
        val cog = ChromeButton(KeyAction.THEMES, cogLabel(), accent = false)
        cog.rect.set(right - pillHeight, top, right, top + pillHeight)
        chromeButtons += cog

        val close = ChromeButton(KeyAction.TO_EMOJI, "✕", accent = false)
        close.rect.set(cog.rect.left - gap - pillHeight, top, cog.rect.left - gap, top + pillHeight)
        chromeButtons += close

        val search = symbol("🔍", "⌕")
        val label = if (emojiQuery.isEmpty()) search else "$search $emojiQuery"
        val q = ChromeButton(null, label, accent = false)
        q.rect.set(padH, top, close.rect.left - gap, top + pillHeight)
        chromeButtons += q
    }

    /** Three equal word chips, plus the chevron that brings the toolbar back. */
    private fun placeSuggestionRow() {
        val pillHeight = chromeHeight * 0.80f
        val top = (chromeHeight - pillHeight) / 2f
        val gap = chromeHeight * 0.16f
        val right = width - padH

        val cog = ChromeButton(KeyAction.THEMES, cogLabel(), accent = false)
        cog.rect.set(right - pillHeight, top, right, top + pillHeight)
        chromeButtons += cog

        val chevron = ChromeButton(KeyAction.SHOW_TOOLBAR, "▾", accent = false)
        chevron.rect.set(cog.rect.left - gap - pillHeight, top, cog.rect.left - gap, top + pillHeight)
        chromeButtons += chevron

        val words = suggestions.take(MAX_SUGGESTIONS)
        val areaLeft = padH
        val areaRight = chevron.rect.left - gap
        val unit = (areaRight - areaLeft - gap * (words.size - 1)) / words.size
        if (unit <= 0f) return

        var x = areaLeft
        for (word in words) {
            val chip = ChromeButton(null, word, accent = false, word = word)
            chip.rect.set(x, top, x + unit, top + pillHeight)
            chromeButtons += chip
            x += unit + gap
        }
    }

    // ---- drawing ------------------------------------------------------

    var wallpaperMode: Boolean = false
        set(value) {
            field = value
            setBackgroundColor(if (value) android.graphics.Color.TRANSPARENT else palette.background)
            invalidate()
        }

    private fun updateBackground() {
        if (width <= 0 || height <= 0) return
        bgPaint.shader = LinearGradient(
            0f, 0f, 0f, height.toFloat(),
            palette.backgroundTop, palette.backgroundBottom,
            Shader.TileMode.CLAMP,
        )
    }

    override fun onDraw(canvas: Canvas) {
        if (wallpaperMode) {
            // Faint scrim so keys remain readable over the video wallpaper.
            canvas.drawColor(0x33000000)
        } else {
            if (bgPaint.shader == null) updateBackground()
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        }
        drawChrome(canvas)
        for (row in rows) {
            for (box in row.boxes) drawKey(canvas, box)
        }
    }

    /** The strip above the board: layer name on the left, switches on the right. */
    private fun drawChrome(canvas: Canvas) {
        for (button in chromeButtons) {
            val rect = button.rect
            val radius = rect.height() / 2f
            val down = button === chromeDown
            val chip = button.word != null

            fillPaint.color = when {
                down -> palette.keyPressed
                button.accent -> palette.keyAccent
                chip -> palette.key
                else -> palette.keyControl
            }
            canvas.drawRoundRect(rect, radius, radius, fillPaint)
            if (down || button.accent) {
                strokePaint.color = palette.accent
                strokePaint.strokeWidth =
                    if (down) max(2f, rowHeight * 0.035f) else 1.5f
                canvas.drawRoundRect(rect, radius, radius, strokePaint)
            }

            hintPaint.typeface = uiTypeface
            hintPaint.color = if (down || button.accent || chip) palette.glyph else palette.hint
            var textSize = rect.height() * if (chip) 0.42f else 0.46f
            hintPaint.textSize = textSize
            var guard = 0
            while (hintPaint.measureText(button.label) > rect.width() * 0.88f &&
                textSize > 6f && guard < 30
            ) {
                textSize *= 0.92f
                hintPaint.textSize = textSize
                guard++
            }
            val fm = hintPaint.fontMetrics
            canvas.drawText(
                button.label,
                rect.centerX(),
                rect.centerY() - (fm.ascent + fm.descent) / 2f,
                hintPaint,
            )
        }

        val label = layerLabel()
        chromePaint.color = palette.hint
        chromePaint.textSize = chromeHeight * 0.34f
        val buttonsStart = chromeButtons.minOfOrNull { it.rect.left } ?: width.toFloat()
        if (chromePaint.measureText(label) < buttonsStart - padH - chromeHeight * 0.4f) {
            val fm = chromePaint.fontMetrics
            canvas.drawText(
                label,
                padH + rowHeight * 0.06f,
                chromeHeight / 2f - (fm.ascent + fm.descent) / 2f,
                chromePaint,
            )
        }
    }

    /** Use the real glyph where the device font has it, else a short fallback. */
    private fun symbol(glyph: String, fallback: String): String =
        if (hintPaint.hasGlyph(glyph)) glyph else fallback

    private fun cogLabel(): String = symbol("⚙", "th")

    private fun layerLabel(): String = when (layer) {
        Layer.RUNES -> "runes"
        Layer.ALT -> "forms"
        Layer.SYMBOLS -> "symbols"
        Layer.LATIN -> if (translit) "latin·tr" else "latin"
        Layer.EMOJI -> "emoji"
        Layer.EMOJI_SEARCH -> "emoji srch"
        Layer.NUMBER -> "123"
    }

    /** True for labels that are emoji rather than letters. */
    private fun isEmoji(label: String): Boolean =
        label.codePoints().anyMatch { code ->
            code >= 0x1F000 || code in 0x2600..0x27BF || code in 0x2B00..0x2BFF
        }

    private fun drawKey(canvas: Canvas, box: Box) {
        val spec = box.spec
        if (spec.action == KeyAction.NONE) return
        val rect = box.rect
        val isPressed = box === pressed
        val isControl = spec.action != KeyAction.TEXT

        fillPaint.color = when {
            isPressed -> palette.keyPressed
            spec.accent -> palette.keyAccent
            isControl -> palette.keyControl
            else -> palette.key
        }
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, fillPaint)

        if (isPressed || spec.accent) {
            strokePaint.color = palette.accent
            strokePaint.strokeWidth = if (isPressed) max(2f, rowHeight * 0.035f) else 1.5f
            canvas.drawRoundRect(rect, cornerRadius, cornerRadius, strokePaint)
        }

        val runic = Fonts.isRunic(spec.label)
        val emoji = isEmoji(spec.label)
        glyphPaint.typeface = when {
            runic -> {
                glyphPaint.typeface = runicTypeface
                if (glyphPaint.hasGlyph(spec.label)) runicTypeface else Typeface.DEFAULT
            }
            emoji -> Typeface.DEFAULT
            else -> uiTypeface
        }
        glyphPaint.color = palette.glyph
        hintPaint.color = palette.hint

        val hasHint = spec.hint.isNotEmpty()
        var glyphSize = rect.height() * when {
            runic -> 0.54f
            emoji -> 0.46f
            else -> 0.30f
        }
        glyphPaint.textSize = glyphSize
        var guard = 0
        while (glyphPaint.measureText(spec.label) > rect.width() * 0.86f &&
            glyphSize > 6f && guard < 40
        ) {
            glyphSize *= 0.93f
            glyphPaint.textSize = glyphSize
            guard++
        }

        val metrics = glyphPaint.fontMetrics
        val centerY = rect.centerY() - if (hasHint) rect.height() * 0.13f else 0f
        val baseline = centerY - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(spec.label, rect.centerX(), baseline, glyphPaint)

        if (hasHint) {
            var hintSize = min(rect.height() * if (emoji) 0.20f else 0.17f, rect.width() * 0.32f)
            hintPaint.textSize = hintSize
            guard = 0
            while (hintPaint.measureText(spec.hint) > rect.width() * 0.92f &&
                hintSize > 5f && guard < 30
            ) {
                hintSize *= 0.9f
                hintPaint.textSize = hintSize
                guard++
            }
            val hintMetrics = hintPaint.fontMetrics
            val hintY = rect.centerY() + rect.height() * 0.30f -
                (hintMetrics.ascent + hintMetrics.descent) / 2f
            canvas.drawText(spec.hint, rect.centerX(), hintY, hintPaint)
        }
    }

    // ---- input --------------------------------------------------------

    /**
     * Anchored key-target resizing: every key keeps a central anchor that is
     * always returned, while likely next letters can grow into the outer parts
     * of neighbouring keys. Visible keys and committed text never change.
     */
    private fun hitTest(x: Float, y: Float): Box? {
        if (nextLetterScores.isEmpty()) return hitTestStatic(x, y)

        // Anchors first: the centre of every visible key always types that key.
        val anchorX = rowHeight * 0.21f
        val anchorY = rowHeight * 0.29f
        for (row in rows) {
            for (box in row.boxes) {
                if (x >= box.rect.centerX() - anchorX && x <= box.rect.centerX() + anchorX &&
                    y >= box.rect.centerY() - anchorY && y <= box.rect.centerY() + anchorY
                ) return box
            }
        }

        var best: Box? = null
        var bestWeight = -1f
        var bestDist = Float.MAX_VALUE
        val base = gap * 0.5f
        val maxVertical = rowHeight * 0.20f + base
        for (row in rows) {
            if (y < row.top - maxVertical || y > row.bottom + maxVertical) continue
            for (box in row.boxes) {
                val score = predictedScore(box)
                val inBase =
                    x >= box.rect.left - base && x <= box.rect.right + base &&
                    y >= box.rect.top - base && y <= box.rect.bottom + base
                val extraX = if (score > 0.05f) minOf(rowHeight * 0.55f, box.rect.width() * 0.26f) * score else 0f
                val extraY = if (score > 0.05f) rowHeight * 0.20f * score else 0f
                val inDynamic =
                    x >= box.rect.left - base - extraX && x <= box.rect.right + base + extraX &&
                    y >= box.rect.top - base - extraY && y <= box.rect.bottom + base + extraY
                if (!inBase && !inDynamic) continue

                // Static keys get a small bias; a predicted letter can outweigh it
                // outside the protected centre of the neighbour.
                val weight = if (inDynamic && score > 0.05f) 0.15f + score else 0.15f
                val dx = x - box.rect.centerX()
                val dy = y - box.rect.centerY()
                val dist = dx * dx + dy * dy
                if (weight > bestWeight + 0.02f ||
                    (kotlin.math.abs(weight - bestWeight) <= 0.02f && dist < bestDist)
                ) {
                    best = box
                    bestWeight = weight
                    bestDist = dist
                }
            }
        }
        return best
    }

    /** Original static hit test, used when no prediction context is available. */
    private fun hitTestStatic(x: Float, y: Float): Box? {
        for (row in rows) {
            if (y >= row.top - gap * 0.5f && y <= row.bottom + gap * 0.5f) {
                for (box in row.boxes) {
                    if (x >= box.rect.left - gap * 0.5f && x <= box.rect.right + gap * 0.5f) {
                        return box
                    }
                }
                return null
            }
        }
        return null
    }

    private fun predictedScore(box: Box): Float {
        if (box.spec.action != KeyAction.TEXT) return 0f
        // Latin keys use their output; rune keys carry the Latin sound as a hint.
        val sound = box.spec.hint.ifEmpty { box.spec.output }.lowercase()
        val ch = sound.firstOrNull() ?: return 0f
        return nextLetterScores[ch] ?: 0f
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downTime = SystemClock.uptimeMillis()
                val pill = chromeButtons.firstOrNull { it.rect.contains(event.x, event.y) }
                if (pill != null) {
                    chromeDown = pill
                    pressed = null
                    stopRepeat()
                    feedback()
                    invalidate()
                    return true
                }
                pressed = hitTest(event.x, event.y)
                pressed?.let {
                    feedback()
                    if (it.spec.action == KeyAction.BACKSPACE) {
                        handler.postDelayed(repeatAction, 400L)
                    }
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val pill = chromeDown
                if (pill != null) {
                    if (!pill.rect.contains(event.x, event.y)) {
                        chromeDown = null
                        invalidate()
                    }
                    return true
                }
                val now = hitTest(event.x, event.y)
                if (now !== pressed) {
                    val wasDelete = pressed?.spec?.action == KeyAction.BACKSPACE
                    stopRepeat()
                    pressed = now
                    if (now?.spec?.action == KeyAction.BACKSPACE) {
                        handler.postDelayed(repeatAction, 400L)
                    }
                    if (wasDelete || now != null) invalidate()
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                val pill = chromeDown
                if (pill != null) {
                    chromeDown = null
                    invalidate()
                    val word = pill.word
                    if (word != null) {
                        listener?.onSuggestion(word)
                    } else {
                        pill.action?.let { activate(KeySpec(it, pill.label), longPress = false) }
                    }
                    return true
                }
                val box = pressed
                val held = SystemClock.uptimeMillis() - downTime
                pressed = null
                stopRepeat()
                invalidate()
                if (box != null) {
                    val longPress = box.spec.alt != null && held >= 400L
                    activate(box.spec, longPress)
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                pressed = null
                chromeDown = null
                stopRepeat()
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun activate(spec: KeySpec, longPress: Boolean) {
        when (spec.action) {
            KeyAction.TEXT -> {
                val out = if (longPress) spec.alt ?: spec.output else spec.output
                val wasEmoji = layer == Layer.EMOJI || layer == Layer.EMOJI_SEARCH
                if (wasEmoji) recordEmoji(out)
                listener?.onText(out)
                if (layer == Layer.EMOJI) { rebuild(); invalidate() }
            }

            // Long press on space inserts the runic word separator ᛫.
            KeyAction.SPACE ->
                if (longPress) listener?.onText("᛫") else listener?.onSpace()

            KeyAction.BACKSPACE -> listener?.onBackspace(false)
            KeyAction.ENTER -> listener?.onEnter()
            KeyAction.GLOBE -> listener?.onGlobe()
            KeyAction.THEMES -> listener?.onThemes()
            KeyAction.PASTE -> listener?.onPaste()
            KeyAction.NONE -> Unit

            KeyAction.SHIFT -> when (layer) {
                Layer.RUNES -> layer = Layer.ALT
                Layer.ALT -> layer = Layer.RUNES
                Layer.SYMBOLS -> layer = Layer.RUNES
                Layer.NUMBER -> layer = Layer.SYMBOLS
                Layer.EMOJI, Layer.EMOJI_SEARCH -> layer = Layer.RUNES
                Layer.LATIN -> {
                    latinShift = !latinShift
                    rebuild()
                    invalidate()
                }
            }

            KeyAction.TO_RUNES -> showRuneSetMenu()
            KeyAction.TO_ALT -> layer = Layer.ALT
            KeyAction.TO_SYMBOLS -> {
                if (layer != Layer.SYMBOLS && layer != Layer.EMOJI) symbolsReturn = layer
                layer = Layer.SYMBOLS
            }

            KeyAction.MORE_SYMBOLS -> showMoreSymbolsMenu()
            KeyAction.TO_LATIN -> layer = Layer.LATIN
            KeyAction.TO_NUMBER -> layer = Layer.NUMBER
            KeyAction.TO_EMOJI -> {
                if (layer != Layer.EMOJI && layer != Layer.SYMBOLS) emojiReturn = layer
                emojiPage = 0
                layer = Layer.EMOJI
            }
            KeyAction.EMOJI_GROUP -> {
                if (emojiGroup != spec.group) {
                    emojiGroup = spec.group
                    rebuild()
                    invalidate()
                }
            }

            KeyAction.EMOJI_SEARCH -> {
                emojiQuery = ""
                emojiPage = 0
                layer = Layer.EMOJI_SEARCH
            }

            KeyAction.EMOJI_QUERY_TEXT -> {
                emojiQuery += spec.output
                emojiPage = 0
                rebuild()
                invalidate()
            }

            KeyAction.EMOJI_QUERY_BACKSPACE -> {
                if (emojiQuery.isNotEmpty()) {
                    emojiQuery = emojiQuery.dropLast(1)
                    emojiPage = 0
                    rebuild()
                    invalidate()
                } else {
                    emojiPage = 0
                    layer = Layer.EMOJI
                }
            }

            KeyAction.EMOJI_PAGE_PREV -> turnEmojiPage(forward = false)
            KeyAction.EMOJI_PAGE_NEXT -> turnEmojiPage(forward = true)

            KeyAction.SHOW_TOOLBAR -> {
                toolbarForced = true
                placeChromeButtons()
                invalidate()
            }

            KeyAction.TRANSLIT -> showTranslitMenu()
        }
    }

    private fun showMoreSymbolsMenu() {
        val popup = android.widget.PopupMenu(context, this)
        val symbols = listOf(
            ",", "`", "[", "]", "<", ">", "\\", "€", "£", "¥",
            "•", "°", "©", "®", "™", "±", "§", "¶", "…", "«", "»",
        )
        symbols.forEachIndexed { index, s -> popup.menu.add(0, index, index, s) }
        popup.setOnMenuItemClickListener { item ->
            val s = symbols.getOrNull(item.itemId) ?: return@setOnMenuItemClickListener false
            listener?.onText(s)
            true
        }
        try {
            popup.show()
        } catch (_: Throwable) {
        }
    }

    private fun showTranslitMenu() {
        // Cycle sets inline (PopupMenu can dismiss the IME on some devices).
        val sets = RuneSet.values()
        if (!translit) {
            translitSet = sets.first()
            translit = true
        } else {
            val idx = sets.indexOf(translitSet)
            val next = idx + 1
            if (next >= sets.size) {
                translit = false
            } else {
                translitSet = sets[next]
                translit = true
            }
        }
        rebuild()
        invalidate()
    }

    private fun showRuneSetMenu() {
        val popup = android.widget.PopupMenu(context, this)
        val sets = RuneSet.values()
        sets.forEachIndexed { index, set ->
            val label = if (set == runeSet) "✓ ${set.label}" else set.label
            popup.menu.add(0, index, index, label)
        }
        popup.setOnMenuItemClickListener { item ->
            val chosen = sets.getOrNull(item.itemId) ?: return@setOnMenuItemClickListener false
            runeSet = chosen
            layer = Layer.RUNES
            true
        }
        try {
            popup.show()
        } catch (_: Throwable) {
            // Fallback: if the popup cannot attach, just switch to the current set.
            layer = Layer.RUNES
        }
    }

    private fun feedback() {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        if (soundEnabled) {
            try {
                audio?.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, 0.35f)
            } catch (t: Throwable) {
                // A muted or busy audio stream is not worth crashing over.
            }
        }
    }

    private companion object {
        /** Height of the strip above the keys, measured in row heights. */
        const val CHROME_UNITS = 0.80f

        /** Padding above the first row and below the last, in row heights. */
        const val PAD_TOP_UNITS = 0.14f
        const val PAD_BOTTOM_UNITS = 0.18f

        /** Share of the screen the whole keyboard panel takes. */
        const val PANEL_SHARE = 0.35f

        /** The row count the panel was measured for; sets the strip's height. */
        const val FIVE_ROWS = 5f

        /** Words offered in the strip at once. */
        const val MAX_SUGGESTIONS = 3
    }
}
