package com.futhorc.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Plain-JVM tests for the layout tables and the transliterator — the two
 * pieces that can be wrong in ways the compiler will never notice.
 */
class LayoutTest {

    private fun rows(layer: Layer, emojiGroup: Int = 0, runeSet: RuneSet = RuneSet.FUTHORC) =
        Layouts.rows(layer, latinShift = false, enterLabel = "↵", emojiGroup = emojiGroup, runeSet = runeSet)

    private fun board() = rows(Layer.RUNES)

    @Test
    fun layerRowCounts() {
        for (layer in Layer.values()) {
            val expected = if (layer == Layer.LATIN || layer == Layer.NUMBER) 4 else 5
            assertEquals("layer $layer", expected, rows(layer).size)
        }
    }

    @Test
    fun numberPadHasDigitsAndBasicControls() {
        val board = rows(Layer.NUMBER)
        assertEquals(4, board.size)
        val labels = board.flatten().filter { it.action != KeyAction.NONE }.map { it.label }
        for (d in "0123456789") assertTrue("missing $d", labels.contains(d.toString()))
        assertTrue(labels.contains("ABC"))
        assertTrue(labels.contains("."))
        assertTrue(labels.contains("-"))
        assertTrue(board.flatten().any { it.action == KeyAction.BACKSPACE })
        assertTrue(board.flatten().any { it.action == KeyAction.ENTER })
        assertTrue(board.flatten().any { it.action == KeyAction.SPACE })
    }

    @Test
    fun latinBoardIsShapedLikeGboard() {
        val board = rows(Layer.LATIN)
        assertEquals(4, board.size)

        // Top row: qwertyuiop with digit long-press hints.
        assertEquals(listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"), board[0].map { it.label })
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"), board[0].map { it.alt })
        assertTrue(board[0].all { it.width == 1f && it.action == KeyAction.TEXT })

        // Home row: half-key gutters + asdfghjkl.
        assertEquals(KeyAction.NONE, board[1].first().action)
        assertEquals(0.5f, board[1].first().width)
        assertEquals(KeyAction.NONE, board[1].last().action)
        assertEquals(0.5f, board[1].last().width)
        val home = board[1].filter { it.action != KeyAction.NONE }
        assertEquals(listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"), home.map { it.label })
        assertTrue(home.all { it.width == 1f })

        // ZXCV row: shift, seven letters, backspace.
        assertEquals(KeyAction.SHIFT, board[2].first().action)
        assertEquals(1.5f, board[2].first().width)
        assertEquals(listOf("z", "x", "c", "v", "b", "n", "m"), board[2].drop(1).dropLast(1).map { it.label })
        assertTrue(board[2].drop(1).dropLast(1).all { it.width == 1f && it.action == KeyAction.TEXT })
        assertEquals(KeyAction.BACKSPACE, board[2].last().action)
        assertEquals(1.5f, board[2].last().width)

        // Bottom row: symbols, comma, space, full stop, enter.
        assertEquals(listOf("?123", ",", "space", ".", "↵"), board[3].map { it.label })
        assertEquals(
            listOf(KeyAction.TO_SYMBOLS, KeyAction.TEXT, KeyAction.SPACE, KeyAction.TEXT, KeyAction.ENTER),
            board[3].map { it.action },
        )
    }

    @Test
    fun everyLayerFitsTenColumns() {
        // Rows are laid out by relative weight, so this is about sanity, not
        // pixels: no row should be absurdly wide or empty.
        for (layer in Layer.values()) {
            for (row in rows(layer)) {
                assertTrue("empty row in $layer", row.isNotEmpty())
                assertTrue("row too wide in $layer", row.sumOf { it.width.toDouble() } <= 16.0)
            }
        }
    }

    @Test
    fun runeKeysAreOnQwertyPositions() {
        val board = board()
        // Top row: q w e r t y u i o p
        assertEquals(listOf("ᛢ", "ᚹ", "ᛖ", "ᚱ", "ᛏ", "ᚣ", "ᚢ", "ᛁ", "ᚩ", "ᛈ"), board[0].map { it.label })
        // Home row: a s d f g h j k l
        assertEquals(listOf("ᚪ", "ᛋ", "ᛞ", "ᚠ", "ᚷ", "ᚻ", "ᛄ", "ᛣ", "ᛚ"), board[1].map { it.label })
        // w is wynn, r is rad, t is tiw — the point of the whole exercise.
        assertEquals("ᚹ", board[0][1].label)
        assertEquals("ᚱ", board[0][3].label)
        assertEquals("ᛏ", board[0][4].label)
    }

    @Test
    fun everyRuneKeyHasALatinHint() {
        val runes = Layouts.alphabet.map { it.glyph }.toSet()
        val unlabelled = board().flatten()
            .filter { it.action == KeyAction.TEXT && it.label in runes && it.hint.isEmpty() }
            .map { it.label }
        assertEquals("rune keys with no hint: $unlabelled", emptyList<String>(), unlabelled)
    }

    @Test
    fun everyRuneInTheAlphabetIsReachable() {
        val onBoard = board().flatten().map { it.label }.toSet()
        val missing = Layouts.alphabet.map { it.glyph }.filter { it !in onBoard }
        assertEquals("not on the board: $missing", emptyList<String>(), missing)
    }

    @Test
    fun shiftLayerSwapsInTheAlternateForms() {
        val base = board().flatten()
        val alt = rows(Layer.ALT).flatten()
        assertEquals(base.size, alt.size)

        // ᚻ haegl has a short-twig form ᚺ; ᛒ beorc has ᛓ.
        val haeglIndex = base.indexOfFirst { it.label == "ᚻ" }
        assertTrue(haeglIndex >= 0)
        assertEquals("ᚺ", alt[haeglIndex].label)

        val beorcIndex = base.indexOfFirst { it.label == "ᛒ" }
        assertEquals("ᛓ", alt[beorcIndex].label)

        // Every alternate key must remember how to get back to the base form.
        base.zip(alt)
            .filter { (a, b) -> a.label != b.label }
            .forEach { (a, b) -> assertEquals(a.label, b.alt) }
    }

    @Test
    fun controlKeysExistOnEveryLayer() {
        for (layer in Layer.values()) {
            val keys = rows(layer).flatten()
            if (layer == Layer.EMOJI_SEARCH) {
                assertTrue("$layer has no query backspace", keys.any { it.action == KeyAction.EMOJI_QUERY_BACKSPACE })
                assertTrue("$layer has no space", keys.any { it.action == KeyAction.SPACE || (it.action == KeyAction.EMOJI_QUERY_TEXT && it.output == " ") })
                assertTrue("$layer has no enter", keys.any { it.action == KeyAction.ENTER })
            } else {
                assertTrue("$layer has no space", keys.any { it.action == KeyAction.SPACE })
                assertTrue("$layer has no enter", keys.any { it.action == KeyAction.ENTER })
                assertTrue("$layer has no backspace", keys.any { it.action == KeyAction.BACKSPACE })
            }
        }
    }

    @Test
    fun transliterationUsesLongestMatch() {
        assertEquals("ᚦ", Translit.convert("th"))
        assertEquals("ᛏ", Translit.convert("t"))
        assertEquals("ᛠ", Translit.convert("ea"))
        assertEquals("ᛝ", Translit.convert("ng"))
        assertEquals("ᛥ", Translit.convert("st"))
        assertEquals("ᛢ", Translit.convert("cw"))
        assertEquals("ᚫ", Translit.convert("ae"))
        assertEquals("ᛇ", Translit.convert("eo"))
    }

    @Test
    fun transliterationKeepsWordsReadable() {
        assertEquals("ᚦᛁᛚᛞ", Translit.convert("thild"))
        assertEquals("ᛋᛁᛝᚪᚾ", Translit.convert("singan"))
        assertEquals("ᛥᚪᚾ", Translit.convert("stan"))
        assertEquals("ᚻᚹᚫᛏ", Translit.convert("hwaet"))
    }

    @Test
    fun transliterationLeavesPunctuationAlone() {
        assertEquals("ᚪ, ᛒ.", Translit.convert("a, b."))
    }

    @Test
    fun symbolsBoardReturnsToTheBoardItCameFrom() {
        fun backKey(from: Layer) = Layouts.rows(Layer.SYMBOLS, false, "↵", from)
            .flatten()
            .first { it.action == KeyAction.TO_RUNES || it.action == KeyAction.TO_LATIN || it.action == KeyAction.TO_ALT }

        assertEquals(KeyAction.TO_LATIN, backKey(Layer.LATIN).action)
        assertEquals("abc", backKey(Layer.LATIN).label)
        assertEquals(KeyAction.TO_ALT, backKey(Layer.ALT).action)
        assertEquals(KeyAction.TO_RUNES, backKey(Layer.RUNES).action)
    }

    @Test
    fun boardAndModeSwitchesLiveInTheTopBar() {
        // The strip above the keys owns the board switch, transliteration and
        // the system keyboard picker, so the key grid should not spend row
        // space on them. The symbols board keeps its way back to the board it
        // came from.
        for (layer in listOf(Layer.RUNES, Layer.ALT, Layer.LATIN)) {
            val actions = rows(layer).flatten().map { it.action }
            assertFalse("$layer still has a globe key", KeyAction.GLOBE in actions)
            assertFalse("$layer still has a translit key", KeyAction.TRANSLIT in actions)
            assertFalse(
                "$layer still has a board switch key",
                KeyAction.TO_LATIN in actions || KeyAction.TO_RUNES in actions,
            )
        }
    }

    @Test
    fun bottomRowsKeepCommaAndFullStop() {
        for (layer in listOf(Layer.RUNES, Layer.LATIN)) {
            val labels = rows(layer).last().map { it.label }
            assertTrue("$layer has no comma", "," in labels)
            assertTrue("$layer has no full stop", "." in labels)
        }
    }

    @Test
    fun emojiBoardHasSearchAndResults() {
        val board = rows(Layer.EMOJI)
        assertEquals(5, board.size)
        val keys = board.flatten()
        assertTrue(keys.any { it.action == KeyAction.EMOJI_SEARCH })
        assertTrue(keys.any { it.label == "😀" })
        assertTrue(keys.any { it.action == KeyAction.TO_RUNES })
        assertTrue(keys.any { it.action == KeyAction.SPACE })
        assertTrue(keys.any { it.action == KeyAction.BACKSPACE })
        assertTrue(keys.any { it.action == KeyAction.EMOJI_PAGE_PREV })
        assertTrue(keys.any { it.action == KeyAction.EMOJI_PAGE_NEXT })
    }

    @Test
    fun emojiPagesAreUniform() {
        assertEquals(9, Emoji.pages.size)
        assertTrue("full Unicode 18 catalogue expected", Emoji.all.size > 3900)
        for (page in Emoji.pages) {
            assertTrue("page ${page.label} empty", page.emoji.isNotEmpty())
            assertTrue("page ${page.label} has a blank", page.emoji.none { it.isBlank() })
        }
    }

    @Test
    fun emojiSearchModeHasQueryKeysAndResults() {
        val board = Layouts.rows(Layer.EMOJI_SEARCH, latinShift = false, enterLabel = "↵", emojiResults = Emoji.search("heart", 9))
        assertEquals(5, board.size)
        val keys = board.flatten()
        assertTrue(keys.any { it.action == KeyAction.EMOJI_QUERY_TEXT && it.label == "q" })
        assertTrue(keys.any { it.action == KeyAction.EMOJI_QUERY_BACKSPACE })
        assertTrue(keys.any { it.action == KeyAction.EMOJI_QUERY_TEXT && it.output == " " })
        assertTrue(keys.any { it.action == KeyAction.TO_RUNES })
        assertTrue(keys.any { it.action == KeyAction.EMOJI_PAGE_PREV })
        assertTrue(keys.any { it.action == KeyAction.EMOJI_PAGE_NEXT })
        // heart search should return emoji results
        val results = keys.filter { it.action == KeyAction.TEXT }.map { it.output }
        assertTrue(results.isNotEmpty())
    }

    @Test
    fun emojiSearchFindsByName() {
        val hearts = Emoji.search("heart")
        assertTrue(hearts.isNotEmpty())
        assertTrue(hearts.any { it == "❤️" || it == "💔" || it == "💖" || it == "😍" || it == "🥰" })
        val dogs = Emoji.search("dog")
        assertTrue(dogs.any { it == "🐶" })
        val empty = Emoji.search("zzzzzzzzzzz")
        assertTrue(empty.isEmpty())
        // CLDR keywords: searches use the words people actually say, not just
        // the formal Unicode name.
        assertTrue(Emoji.search("happy").contains("😀"))
        assertTrue(Emoji.search("sob").contains("😭"))
        assertTrue(Emoji.search("phone").contains("📱"))
        assertTrue(Emoji.search("fire engine").contains("🚒"))
        assertTrue(Emoji.search("tired").contains("😴"))
        assertTrue(Emoji.search("light skin tone hand").contains("👋🏻"))
    }

    @Test
    fun emojiResultsCanPage() {
        val results = Emoji.allMatching("face")
        assertTrue("face has many results", results.size > 14)
        fun page(index: Int) = Layouts.rows(
            Layer.EMOJI_SEARCH, latinShift = false, enterLabel = "↵",
            emojiResults = results, emojiPage = index,
        ).first().filter { it.action == KeyAction.TEXT }.map { it.output }
        val first = page(0)
        val second = page(1)
        assertEquals(7, first.size)
        assertEquals(7, second.size)
        assertFalse(first == second)

        val grid = Layouts.rows(
            Layer.EMOJI, latinShift = false, enterLabel = "↵",
            emojiResults = Emoji.all, emojiPage = 1,
        ).flatten().filter { it.action == KeyAction.TEXT }.map { it.output }
        assertFalse("page 1 of the grid should not start at 😀", grid.contains("😀"))
    }

    @Test
    fun allRuneSetsHaveFiveRowBoardsWithHints() {
        for (set in RuneSet.values()) {
            val runeRows = rows(Layer.RUNES, runeSet = set)
            val altRows = rows(Layer.ALT, runeSet = set)
            assertEquals("runes $set", 5, runeRows.size)
            assertEquals("alt $set", 5, altRows.size)
            for (row in runeRows + altRows) {
                assertTrue("empty row in $set", row.isNotEmpty())
                assertTrue("row too wide in $set", row.sumOf { it.width.toDouble() } <= 16.0)
            }
            // Check only the rune rows (exclude the bottom control row) and the separator.
            val runeKeys = runeRows.dropLast(1).flatten().filter { it.action == KeyAction.TEXT && it.output != "᛫" }
            assertTrue("no rune keys for $set", runeKeys.isNotEmpty())
            assertTrue("missing hints in $set: " + runeKeys.filter { it.hint.isEmpty() }.map { it.label }, runeKeys.all { it.hint.isNotEmpty() })
            val actions = (runeRows + altRows).flatten().map { it.action }.toSet()
            assertTrue(actions.contains(KeyAction.SHIFT))
            assertTrue(actions.contains(KeyAction.BACKSPACE))
            assertTrue(actions.contains(KeyAction.SPACE))
            assertTrue(actions.contains(KeyAction.ENTER))
            assertTrue(actions.contains(KeyAction.TO_SYMBOLS))
        }
    }

    // ---- suggestions ---------------------------------------------------

    /**
     * The shipped word list. Unit tests run from the module directory, but try
     * the repository root too so the test is not fussy about where it runs.
     */
    private fun dictionary(): WordList {
        val candidates = listOf(
            File("src/main/assets/words.txt"),
            File("app/src/main/assets/words.txt"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("words.txt not found from ${File(".").absolutePath}")
        return WordList(file.readLines())
    }

    @Test
    fun suggestionsCompleteTheWordBeingTyped() {
        val dict = dictionary()
        assertEquals(listOf("the", "that", "this"), dict.suggestions("th"))
        assertTrue("colou", "colour" in dict.suggestions("colou"))
        assertTrue("organiz", dict.suggestions("organiz").any { it.startsWith("organis") })
        assertTrue("emoj", "emoji" in dict.suggestions("emoj"))
    }

    @Test
    fun suggestionsKeepARealWordFirst() {
        val dict = dictionary()
        val suggestions = dict.suggestions("the")
        assertEquals("the", suggestions.first())
        assertEquals(3, suggestions.size)
    }

    @Test
    fun aSingleLetterGetsNoSuggestionStrip() {
        assertTrue(dictionary().suggestions("t").isEmpty())
    }

    @Test
    fun nextLetterPredictionFavoursCommonContinuations() {
        val dict = dictionary()
        val scores = dict.nextLetterScores("th")
        assertTrue(scores.isNotEmpty())
        assertTrue((scores['e'] ?: 0f) > (scores['z'] ?: 0f))
        // Out-of-dictionary prefixes get no boosts.
        assertTrue(dict.nextLetterScores("zzzz").isEmpty())
    }

    @Test
    fun autocorrectFixesKnownSlips() {
        val dict = dictionary()
        assertEquals("the", dict.correction("teh"))
        assertEquals("their", dict.correction("thier"))
        assertEquals("definitely", dict.correction("definately"))
        assertEquals("because", dict.correction("becuase"))
        assertEquals("receive", dict.correction("recieve"))
        assertEquals("don't", dict.correction("dont"))
    }

    @Test
    fun autocorrectIsBritish() {
        val dict = dictionary()
        assertEquals("colour", dict.correction("color"))
        assertEquals("favourite", dict.correction("favorite"))
        assertEquals("centre", dict.correction("center"))
        assertEquals("organise", dict.correction("organize"))
        assertEquals("realise", dict.correction("realize"))
        assertEquals("grey", dict.correction("gray"))
    }

    @Test
    fun autocorrectLeavesRealWordsAndNamesAlone() {
        val dict = dictionary()
        assertNull(dict.correction("colour"))
        assertNull(dict.correction("the"))
        assertNull(dict.correction("Alice"))
        assertNull(dict.correction("McDonald"))
        assertNull(dict.correction("futhorc"))
    }

    @Test
    fun dictionaryIsBritishAndHasTheWordsWeUse() {
        val dict = dictionary()
        assertTrue(dict.contains("colour"))
        assertTrue(dict.contains("favourite"))
        assertTrue(dict.contains("organise"))
        assertTrue(dict.contains("mum"))
        assertTrue(dict.contains("maths"))
        assertTrue(dict.contains("emoji"))
        assertFalse(dict.contains("color"))
        assertFalse(dict.contains("organize"))
    }

    @Test
    fun everyRuneHasAName() {
        for (rune in Layouts.alphabet) {
            assertNotNull(rune.name)
            assertTrue("empty name for ${rune.glyph}", rune.name.isNotBlank())
            assertTrue("empty latin for ${rune.glyph}", rune.latin.isNotBlank())
        }
    }
}
