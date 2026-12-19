package com.futhorc.keyboard

/**
 * A rune letter: glyph, name, the Latin letter(s) it transliterates,
 * and (where one exists) its alternate form — long-branch vs short-twig,
 * dotted variants, and so on.
 */
data class Rune(
    val glyph: String,
    val name: String,
    val latin: String,
    val variant: String? = null,
    val variantLatin: String? = null,
)

private data class RuneBoard(
    val topRow: List<String>,
    val homeRow: List<String>,
    val bottomRow: List<String>,
    val clusterRow: List<String>,
    val info: Map<String, Rune> = emptyMap(),
)

/**
 * Layout tables.
 *
 * The rune board is laid out like QWERTY, each key holding the rune for that
 * key's sound: R = ᚱ, T = ᛏ, W = ᚹ, and so on. Runes for sounds no single
 * letter covers get the cluster row — they are too common to bury under a
 * long press.
 *
 * [alphabet] keeps the traditional futhorc three-ættir order for reference
 * (it drives the cheat sheet in Rune Pad).
 */
object Layouts {

    val alphabet: List<Rune> = listOf(
        // First ættir
        Rune("ᚠ", "feoh", "f", "ᚡ", "v"),
        Rune("ᚢ", "ur", "u", "ᚤ", "y"),
        Rune("ᚦ", "thorn", "th", "ᚧ", "ð"),
        Rune("ᚩ", "os", "o", "ᚬ", "o"),
        Rune("ᚱ", "rad", "r"),
        Rune("ᚳ", "cen", "c", "ᚲ", "k"),
        Rune("ᚷ", "gyfu", "g", "ᚵ", "g"),
        Rune("ᚹ", "wynn", "w"),
        // Second ættir
        Rune("ᚻ", "haegl", "h", "ᚺ", "h"),
        Rune("ᚾ", "nyd", "n", "ᚿ", "n"),
        Rune("ᛁ", "is", "i"),
        Rune("ᛄ", "ger", "j", "ᛃ", "j"),
        Rune("ᛇ", "eoh", "eo"),
        Rune("ᛈ", "peorth", "p", "ᛔ", "p"),
        Rune("ᛉ", "eolh", "x"),
        Rune("ᛋ", "sigel", "s", "ᛊ", "s"),
        // Third ættir
        Rune("ᛏ", "tiw", "t", "ᛐ", "t"),
        Rune("ᛒ", "beorc", "b", "ᛓ", "b"),
        Rune("ᛖ", "eh", "e"),
        Rune("ᛗ", "mann", "m", "ᛘ", "m"),
        Rune("ᛚ", "lagu", "l", "ᛛ", "l"),
        Rune("ᛝ", "ing", "ng", "ᛜ", "ng"),
        Rune("ᛟ", "ethel", "oe"),
        Rune("ᛞ", "daeg", "d"),
        // The later additions
        Rune("ᚪ", "ac", "a", "ᚨ", "a"),
        Rune("ᚫ", "aesc", "ae", "ᛅ", "ae"),
        Rune("ᚣ", "yr", "y", "ᛦ", "y"),
        Rune("ᛠ", "ear", "ea"),
        Rune("ᛡ", "ior", "io"),
        Rune("ᛢ", "cweorth", "cw"),
        Rune("ᛣ", "calc", "k", "ᛤ", "cc"),
        Rune("ᛥ", "stan", "st"),
        Rune("ᛲ", "sh", "sh"),
        // Not futhorc, but Unicode has runic letters for v and z and a
        // keyboard needs V and Z keys. Their long press falls back to futhorc.
        Rune("ᚡ", "v", "v", "ᚠ", "f"),
        Rune("ᛎ", "z", "z"),
    )

    private val futhorcInfo: Map<String, Rune> = alphabet.associateBy { it.glyph }

    private val futhorcBoard = RuneBoard(
        topRow = listOf("ᛢ", "ᚹ", "ᛖ", "ᚱ", "ᛏ", "ᚣ", "ᚢ", "ᛁ", "ᚩ", "ᛈ"),
        homeRow = listOf("ᚪ", "ᛋ", "ᛞ", "ᚠ", "ᚷ", "ᚻ", "ᛄ", "ᛣ", "ᛚ"),
        bottomRow = listOf("ᛎ", "ᛉ", "ᚳ", "ᚡ", "ᛒ", "ᚾ", "ᛗ"),
        clusterRow = listOf("ᚦ", "ᛇ", "ᛠ", "ᛡ", "ᛝ", "ᚫ", "ᛟ", "ᛥ", "ᛲ"),
        info = futhorcInfo,
    )

    private val elderRunes: List<Rune> = listOf(
        Rune("ᚠ", "fehu", "f"),
        Rune("ᚢ", "uruz", "u"),
        Rune("ᚦ", "thurisaz", "th"),
        Rune("ᚨ", "ansuz", "a"),
        Rune("ᚱ", "raidho", "r"),
        Rune("ᚲ", "kaunan", "k"),
        Rune("ᚷ", "gebo", "g"),
        Rune("ᚹ", "wunjo", "w"),
        Rune("ᚺ", "hagalaz", "h"),
        Rune("ᚾ", "naudiz", "n"),
        Rune("ᛁ", "isa", "i"),
        Rune("ᛃ", "jera", "j"),
        Rune("ᛇ", "eihwaz", "ei"),
        Rune("ᛈ", "pertho", "p"),
        Rune("ᛉ", "algiz", "z"),
        Rune("ᛊ", "sowilo", "s"),
        Rune("ᛏ", "tiwaz", "t"),
        Rune("ᛒ", "berkanan", "b"),
        Rune("ᛖ", "ehwaz", "e"),
        Rune("ᛗ", "mannaz", "m"),
        Rune("ᛚ", "laguz", "l"),
        Rune("ᛜ", "ingwaz", "ng"),
        Rune("ᛞ", "dagaz", "d"),
        Rune("ᛟ", "othala", "o"),
    )

    private val elderBoard = RuneBoard(
        topRow = listOf("ᚲ", "ᚹ", "ᛖ", "ᚱ", "ᛏ", "ᛃ", "ᚢ", "ᛁ", "ᛟ", "ᛈ"),
        homeRow = listOf("ᚨ", "ᛊ", "ᛞ", "ᚠ", "ᚷ", "ᚺ", "ᛃ", "ᚲ", "ᛚ"),
        bottomRow = listOf("ᛉ", "ᛇ", "ᚲ", "ᚠ", "ᛒ", "ᚾ", "ᛗ"),
        clusterRow = listOf("ᚦ", "ᛜ"),
        info = elderRunes.associateBy { it.glyph },
    )

    private fun youngerInfo(longBranch: Boolean): Map<String, Rune> {
        val s = if (longBranch) "ᛋ" else "ᛌ"
        val t = if (longBranch) "ᛏ" else "ᛐ"
        val b = if (longBranch) "ᛒ" else "ᛓ"
        val m = if (longBranch) "ᛘ" else "ᛙ"
        val n = if (longBranch) "ᚾ" else "ᚿ"
        val a = if (longBranch) "ᛅ" else "ᛆ"
        val h = if (longBranch) "ᚼ" else "ᚽ"
        val o = if (longBranch) "ᚬ" else "ᚭ"
        val rEnd = if (longBranch) "ᛦ" else "ᛧ"
        val alt = if (longBranch) "long" else "short"
        return listOf(
            Rune("ᚠ", "fe", "f"),
            Rune("ᚢ", "ur", "u"),
            Rune("ᚦ", "thurs", "th"),
            Rune(o, "oss", "o"),
            Rune("ᚱ", "reid", "r"),
            Rune("ᚴ", "kaun", "k"),
            Rune(h, "hagall", "h"),
            Rune(n, "naud", "n"),
            Rune("ᛁ", "iss", "i"),
            Rune(a, "ar", "a"),
            Rune(s, "sol", "s"),
            Rune(t, "tyr", "t"),
            Rune(b, "bjarkan", "b"),
            Rune(m, "madr", "m"),
            Rune("ᛚ", "logr", "l"),
            Rune(rEnd, "yr", "R", alt, alt),
        ).associateBy { it.glyph }
    }

    private fun youngerBoard(longBranch: Boolean): RuneBoard {
        val s = if (longBranch) "ᛋ" else "ᛌ"
        val t = if (longBranch) "ᛏ" else "ᛐ"
        val b = if (longBranch) "ᛒ" else "ᛓ"
        val m = if (longBranch) "ᛘ" else "ᛙ"
        val n = if (longBranch) "ᚾ" else "ᚿ"
        val a = if (longBranch) "ᛅ" else "ᛆ"
        val h = if (longBranch) "ᚼ" else "ᚽ"
        val o = if (longBranch) "ᚬ" else "ᚭ"
        val rEnd = if (longBranch) "ᛦ" else "ᛧ"
        return RuneBoard(
            topRow = listOf("ᚴ", "ᚢ", "ᛁ", "ᚱ", t, "ᚢ", "ᚢ", "ᛁ", o, b),
            homeRow = listOf(a, s, t, "ᚠ", "ᚴ", h, "ᛁ", "ᚴ", "ᛚ"),
            bottomRow = listOf(rEnd, s, "ᚴ", "ᚠ", b, n, m),
            clusterRow = listOf("ᚦ"),
            info = youngerInfo(longBranch),
        )
    }

    private val youngerLongBoard = youngerBoard(true)
    private val youngerShortBoard = youngerBoard(false)

    private val medievalRunes: List<Rune> = listOf(
        Rune("ᚠ", "fe", "f", "ᚡ", "v"),
        Rune("ᚡ", "v", "v", "ᚠ", "f"),
        Rune("ᚢ", "ur", "u", "ᚤ", "y"),
        Rune("ᚤ", "y", "y", "ᚢ", "u"),
        Rune("ᚦ", "thurs", "th", "ᚧ", "dh"),
        Rune("ᚧ", "dh", "dh", "ᚦ", "th"),
        Rune("ᚮ", "os", "o", "ᚯ", "ø"),
        Rune("ᚯ", "ø", "ø", "ᚮ", "o"),
        Rune("ᚱ", "reid", "r"),
        Rune("ᚴ", "kaun", "k", "ᚵ", "g"),
        Rune("ᚵ", "g", "g", "ᚴ", "k"),
        Rune("ᚼ", "hagall", "h"),
        Rune("ᚿ", "naud", "n"),
        Rune("ᛁ", "iss", "i", "ᛂ", "e"),
        Rune("ᛂ", "e", "e", "ᛁ", "i"),
        Rune("ᛆ", "ar", "a"),
        Rune("ᛋ", "sol", "s", "ᛌ", "s"),
        Rune("ᛌ", "sol", "s", "ᛋ", "s"),
        Rune("ᛐ", "tyr", "t", "ᛑ", "d"),
        Rune("ᛑ", "d", "d", "ᛐ", "t"),
        Rune("ᛒ", "bjarkan", "b", "ᛔ", "p"),
        Rune("ᛔ", "p", "p", "ᛒ", "b"),
        Rune("ᛘ", "madr", "m"),
        Rune("ᛚ", "logr", "l"),
        Rune("ᛦ", "yr", "y"),
        Rune("ᛪ", "x", "x"),
        Rune("ᛨ", "z", "z"),
    )

    private val medievalBoard = RuneBoard(
        topRow = listOf("ᚴ", "ᚡ", "ᛂ", "ᚱ", "ᛐ", "ᚤ", "ᚢ", "ᛁ", "ᚮ", "ᛔ"),
        homeRow = listOf("ᛆ", "ᛋ", "ᛑ", "ᚠ", "ᚵ", "ᚼ", "ᛁ", "ᚴ", "ᛚ"),
        bottomRow = listOf("ᛨ", "ᛪ", "ᚴ", "ᚡ", "ᛒ", "ᚿ", "ᛘ"),
        clusterRow = listOf("ᚦ", "ᚧ", "ᚯ", "ᛦ"),
        info = medievalRunes.associateBy { it.glyph },
    )

    private fun boardFor(set: RuneSet): RuneBoard = when (set) {
        RuneSet.FUTHORC -> futhorcBoard
        RuneSet.ELDER -> elderBoard
        RuneSet.YOUNGER_LONG -> youngerLongBoard
        RuneSet.YOUNGER_SHORT -> youngerShortBoard
        RuneSet.MEDIEVAL -> medievalBoard
    }

    /** ᛫ — the runic word separator; also on long-press of space. */
    private val separator = KeySpec(KeyAction.TEXT, "᛫", hint = "sep", alt = "᛬", width = 0.7f)

    /** The emoji board is three rows of nine keys, with nine tabs under them. */
    private const val EMOJI_COLUMNS = 9
    private const val EMOJI_ROWS = 3

    /**
     * One rune key. [forms] builds the alternate-forms layer: the variant
     * glyph where one exists, otherwise the base glyph, and long-press always
     * gives you the other form.
     */
    private fun runeKey(glyph: String, forms: Boolean, info: Map<String, Rune>): KeySpec {
        val rune = info[glyph] ?: futhorcInfo[glyph] ?: return KeySpec(KeyAction.TEXT, glyph, glyph)
        val alt = rune.variant
        return if (forms && alt != null) {
            KeySpec(KeyAction.TEXT, alt, alt, rune.variantLatin ?: rune.latin, rune.glyph)
        } else {
            KeySpec(KeyAction.TEXT, glyph, glyph, rune.latin, alt)
        }
    }

    private fun shiftKey(forms: Boolean) = KeySpec(
        KeyAction.SHIFT, "⇧", hint = "forms", width = 1.5f, accent = forms,
    )

    private fun backspace(width: Float) = KeySpec(KeyAction.BACKSPACE, "⌫", width = width)

    /**
     * The way out of the symbols board. It returns to whichever board "?123"
     * was pressed on — including the forms layer — and is labelled for it, so
     * the Latin board does not turn back into futhorc behind your back.
     */
    private fun keypadBack(backLayer: Layer): List<KeySpec> = when (backLayer) {
        Layer.LATIN -> listOf(KeySpec(KeyAction.TO_LATIN, "abc", width = 1.5f))
        Layer.ALT -> listOf(KeySpec(KeyAction.TO_ALT, "ᚠ", hint = "forms", width = 1.5f))
        else -> listOf(KeySpec(KeyAction.TO_RUNES, "ᚠ", hint = "abc", width = 1.5f))
    }

    private fun textKeys(chars: String) = chars.map { KeySpec(KeyAction.TEXT, it.toString()) }

    // ---- assembled layers ---------------------------------------------

    fun rows(
        layer: Layer,
        latinShift: Boolean,
        enterLabel: String,
        /** Where "?123" was pressed from, so the symbols board returns there. */
        backLayer: Layer = Layer.RUNES,
        /** Which emoji page the emoji board is showing. */
        emojiGroup: Int = 0,
        /** Which rune set the rune boards render. */
        runeSet: RuneSet = RuneSet.FUTHORC,
        /** Emoji results to show (full catalogue, recents, or a search). */
        emojiResults: List<String> = emptyList(),
        /** Page into [emojiResults]: 27 per emoji-grid page, 7 per search page. */
        emojiPage: Int = 0,
    ): List<List<KeySpec>> {
        // The board switch, transliteration and keyboard switcher live in the
        // strip above the keys, so the bottom row keeps only what a thumb
        // needs. The rune/symbol boards are five rows tall; the Latin board
        // is four (no number row).
        val control = listOf(
            KeySpec(KeyAction.TO_SYMBOLS, "?123", width = 1.35f),
            KeySpec(KeyAction.TEXT, ",", width = 0.95f),
            KeySpec(KeyAction.SPACE, "᛬", hint = "space", width = 4.7f),
            KeySpec(KeyAction.TEXT, ".", width = 0.95f),
            KeySpec(KeyAction.ENTER, enterLabel, width = 1.75f, accent = true),
        )

        return when (layer) {
            Layer.RUNES, Layer.ALT -> {
                val forms = layer == Layer.ALT
                val board = boardFor(runeSet)
                val info = board.info
                listOf(
                    board.topRow.map { runeKey(it, forms, info) },
                    board.homeRow.map { runeKey(it, forms, info) },
                    listOf(shiftKey(forms)) + board.bottomRow.map { runeKey(it, forms, info) } +
                        backspace(1.5f),
                    board.clusterRow.map { runeKey(it, forms, info).copy(width = 1.15f) } + separator,
                    control,
                )
            }

            // Gboard-like symbols: number row, extra symbols under numbers, then symbols.
            Layer.SYMBOLS -> listOf(
                textKeys("1234567890"),
                listOf("᛫", "᛬", "᛭", "~", "<", ">", "|", "^", "{", "}").map {
                    KeySpec(KeyAction.TEXT, it)
                },
                listOf("@", "#", "$", "_", "&", "-", "+", "(", ")", "/").map {
                    KeySpec(KeyAction.TEXT, it)
                },
                listOf("*", "\"", "'", ":", ";", "!", "?", "=", "%", "\\").map {
                    KeySpec(KeyAction.TEXT, it)
                },
                keypadBack(backLayer) + listOf(
                    KeySpec(KeyAction.MORE_SYMBOLS, "=\\<", width = 1.0f),
                    KeySpec(KeyAction.SPACE, "space", width = 3.5f),
                    KeySpec(KeyAction.TEXT, ".", width = 1.0f),
                    backspace(1.2f),
                    KeySpec(KeyAction.ENTER, enterLabel, width = 1.8f, accent = true),
                ),
            )

            Layer.LATIN -> {
                fun latin(ch: Char) = KeySpec(
                    KeyAction.TEXT,
                    if (latinShift) ch.uppercaseChar().toString() else ch.toString(),
                )

                val digits = "1234567890"
                // Half-key gaps in the home row, as on a stock keyboard: the
                // row is inset half a key each side, so every letter sits
                // where a Gboard-trained thumb expects it.
                val half = KeySpec(KeyAction.NONE, "", width = 0.5f)

                listOf(
                    // Digits on long-press of the top row (no separate number row).
                    "qwertyuiop".mapIndexed { index, ch ->
                        latin(ch).copy(alt = digits[index].toString(), hint = digits[index].toString())
                    },
                    listOf(half) + "asdfghjkl".map(::latin) + listOf(half),
                    listOf(KeySpec(KeyAction.SHIFT, "⇧", width = 1.5f, accent = latinShift)) +
                        "zxcvbnm".map(::latin) +
                        backspace(1.5f),
                    listOf(
                        KeySpec(KeyAction.TO_SYMBOLS, "?123", width = 1.5f),
                        KeySpec(KeyAction.TEXT, ",", width = 1f),
                        KeySpec(KeyAction.SPACE, "space", width = 5f),
                        KeySpec(KeyAction.TEXT, ".", width = 1f),
                        KeySpec(KeyAction.ENTER, enterLabel, width = 1.5f, accent = true),
                    ),
                )
            }

            Layer.NUMBER -> listOf(
                listOf("+", "1", "2", "3", "-").map { KeySpec(KeyAction.TEXT, it) },
                listOf("(", "4", "5", "6", ")").map { KeySpec(KeyAction.TEXT, it) },
                listOf("*", "7", "8", "9", "/").map { KeySpec(KeyAction.TEXT, it) },
                listOf(
                    KeySpec(KeyAction.TO_LATIN, "ABC", width = 1.2f),
                    KeySpec(KeyAction.TEXT, ",", width = 0.8f),
                    KeySpec(KeyAction.TEXT, "0", width = 1f),
                    KeySpec(KeyAction.TEXT, ".", width = 0.8f),
                    KeySpec(KeyAction.SPACE, "space", width = 1.2f),
                    backspace(1.0f),
                    KeySpec(KeyAction.ENTER, enterLabel, width = 1.2f, accent = true),
                ),
            )

            Layer.EMOJI -> {
                val source = if (emojiResults.isNotEmpty()) emojiResults else Emoji.all
                val pageSize = EMOJI_COLUMNS * EMOJI_ROWS
                val start = emojiPage.coerceAtLeast(0) * pageSize
                val results = source.drop(start).take(pageSize)
                val grid = results.chunked(EMOJI_COLUMNS).map { row ->
                    row.map { KeySpec(KeyAction.TEXT, it) }
                }.toMutableList()
                while (grid.size < EMOJI_ROWS) grid.add(listOf(KeySpec(KeyAction.NONE, "", width = 1f)))
                listOf(
                    listOf(KeySpec(KeyAction.EMOJI_SEARCH, "🔍  Search emoji", width = 10f)),
                ) + grid + listOf(
                    keypadBack(backLayer) + listOf(
                        KeySpec(KeyAction.EMOJI_PAGE_PREV, "‹", width = 1f),
                        KeySpec(KeyAction.SPACE, "space", width = 3.5f),
                        backspace(1.2f),
                        KeySpec(KeyAction.EMOJI_PAGE_NEXT, "›", width = 1f),
                        KeySpec(KeyAction.ENTER, enterLabel, width = 1.8f, accent = true),
                    ),
                )
            }

            Layer.EMOJI_SEARCH -> {
                // Seven results plus two page arrows fill one nine-key row;
                // the other rows stay available for typing the query.
                val perPage = EMOJI_COLUMNS - 2
                val start = emojiPage.coerceAtLeast(0) * perPage
                val results = emojiResults.drop(start).take(perPage)
                val resultRow = listOf(KeySpec(KeyAction.EMOJI_PAGE_PREV, "‹", width = 1f)) +
                    results.map { KeySpec(KeyAction.TEXT, it) } +
                    List((perPage - results.size).coerceAtLeast(0)) { KeySpec(KeyAction.NONE, "", width = 1f) } +
                    KeySpec(KeyAction.EMOJI_PAGE_NEXT, "›", width = 1f)
                listOf(
                    resultRow,
                    "qwertyuiop".map { KeySpec(KeyAction.EMOJI_QUERY_TEXT, it.toString()) },
                    "asdfghjkl".map { KeySpec(KeyAction.EMOJI_QUERY_TEXT, it.toString()) },
                    "zxcvbnm".map { KeySpec(KeyAction.EMOJI_QUERY_TEXT, it.toString()) } +
                        KeySpec(KeyAction.EMOJI_QUERY_BACKSPACE, "⌫", width = 1.5f),
                    keypadBack(backLayer) + listOf(
                        KeySpec(KeyAction.EMOJI_QUERY_TEXT, "space", output = " ", width = 4.9f),
                        KeySpec(KeyAction.ENTER, enterLabel, width = 1.8f, accent = true),
                    ),
                )
            }
        }
    }
}
