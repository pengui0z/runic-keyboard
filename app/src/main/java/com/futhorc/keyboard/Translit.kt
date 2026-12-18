package com.futhorc.keyboard

/**
 * Latin -> rune transliteration for the "type Latin, get runes" mode.
 *
 * Greedy longest-match (2 letters, then 1) over the whole buffer, so a
 * partial digraph upgrades itself as you type: "t" -> ᛏ, then "th" -> ᚦ.
 */
object Translit {

    private data class TranslitMap(val digraphs: Map<String, String>, val single: Map<Char, String>)

    private val futhorc = TranslitMap(
        digraphs = linkedMapOf(
            "ea" to "ᛠ",
            "eo" to "ᛇ",
            "io" to "ᛡ",
            "ng" to "ᛝ",
            "th" to "ᚦ",
            "dh" to "ᚧ",
            "ae" to "ᚫ",
            "oe" to "ᛟ",
            "sh" to "ᛲ",
            "cw" to "ᛢ",
            "cc" to "ᛤ",
            "st" to "ᛥ",
            "ch" to "ᚳ",
        ),
        single = mapOf(
            'a' to "ᚪ", 'b' to "ᛒ", 'c' to "ᚳ", 'd' to "ᛞ", 'e' to "ᛖ",
            'f' to "ᚠ", 'g' to "ᚷ", 'h' to "ᚻ", 'i' to "ᛁ", 'j' to "ᛄ",
            'k' to "ᛣ", 'l' to "ᛚ", 'm' to "ᛗ", 'n' to "ᚾ", 'o' to "ᚩ",
            'p' to "ᛈ", 'q' to "ᛢ", 'r' to "ᚱ", 's' to "ᛋ", 't' to "ᛏ",
            'u' to "ᚢ", 'v' to "ᚡ", 'w' to "ᚹ", 'x' to "ᛉ", 'y' to "ᚣ",
            'z' to "ᛎ", 'þ' to "ᚦ", 'ð' to "ᚧ", 'æ' to "ᚫ", 'œ' to "ᛟ",
        ),
    )

    private val elder = TranslitMap(
        digraphs = linkedMapOf(
            "th" to "ᚦ",
            "ng" to "ᛜ",
            "ei" to "ᛇ",
        ),
        single = mapOf(
            'a' to "ᚨ", 'b' to "ᛒ", 'c' to "ᚲ", 'd' to "ᛞ", 'e' to "ᛖ",
            'f' to "ᚠ", 'g' to "ᚷ", 'h' to "ᚺ", 'i' to "ᛁ", 'j' to "ᛃ",
            'k' to "ᚲ", 'l' to "ᛚ", 'm' to "ᛗ", 'n' to "ᚾ", 'o' to "ᛟ",
            'p' to "ᛈ", 'q' to "ᚲ", 'r' to "ᚱ", 's' to "ᛊ", 't' to "ᛏ",
            'u' to "ᚢ", 'v' to "ᚠ", 'w' to "ᚹ", 'x' to "ᛉ", 'y' to "ᛃ",
            'z' to "ᛉ", 'þ' to "ᚦ", 'ð' to "ᚦ",
        ),
    )

    private fun younger(longBranch: Boolean): TranslitMap {
        val s = if (longBranch) "ᛋ" else "ᛌ"
        val t = if (longBranch) "ᛏ" else "ᛐ"
        val b = if (longBranch) "ᛒ" else "ᛓ"
        val m = if (longBranch) "ᛘ" else "ᛙ"
        val n = if (longBranch) "ᚾ" else "ᚿ"
        val a = if (longBranch) "ᛅ" else "ᛆ"
        val h = if (longBranch) "ᚼ" else "ᚽ"
        val o = if (longBranch) "ᚬ" else "ᚭ"
        return TranslitMap(
            digraphs = linkedMapOf(
                "th" to "ᚦ",
            ),
            single = mapOf(
                'a' to a, 'b' to b, 'c' to "ᚴ", 'd' to t, 'e' to "ᛁ",
                'f' to "ᚠ", 'g' to "ᚴ", 'h' to h, 'i' to "ᛁ", 'j' to "ᛁ",
                'k' to "ᚴ", 'l' to "ᛚ", 'm' to m, 'n' to n, 'o' to o,
                'p' to b, 'q' to "ᚴ", 'r' to "ᚱ", 's' to s, 't' to t,
                'u' to "ᚢ", 'v' to "ᚠ", 'w' to "ᚢ", 'x' to s, 'y' to "ᚢ",
                'z' to s, 'þ' to "ᚦ", 'ð' to "ᚦ", 'æ' to a, 'ø' to o,
            ),
        )
    }

    private val youngerLong = younger(true)
    private val youngerShort = younger(false)

    private val medieval = TranslitMap(
        digraphs = linkedMapOf(
            "th" to "ᚦ",
            "dh" to "ᚧ",
            "ae" to "ᛆ",
            "oe" to "ᚯ",
        ),
        single = mapOf(
            'a' to "ᛆ", 'b' to "ᛒ", 'c' to "ᚴ", 'd' to "ᛑ", 'e' to "ᛂ",
            'f' to "ᚠ", 'g' to "ᚵ", 'h' to "ᚼ", 'i' to "ᛁ", 'j' to "ᛁ",
            'k' to "ᚴ", 'l' to "ᛚ", 'm' to "ᛘ", 'n' to "ᚿ", 'o' to "ᚮ",
            'p' to "ᛔ", 'q' to "ᚴ", 'r' to "ᚱ", 's' to "ᛋ", 't' to "ᛐ",
            'u' to "ᚢ", 'v' to "ᚡ", 'w' to "ᚡ", 'x' to "ᛪ", 'y' to "ᚤ",
            'z' to "ᛨ", 'þ' to "ᚦ", 'ð' to "ᚧ", 'æ' to "ᛆ", 'ø' to "ᚯ",
        ),
    )

    private fun mapFor(set: RuneSet): TranslitMap = when (set) {
        RuneSet.FUTHORC -> futhorc
        RuneSet.ELDER -> elder
        RuneSet.YOUNGER_LONG -> youngerLong
        RuneSet.YOUNGER_SHORT -> youngerShort
        RuneSet.MEDIEVAL -> medieval
    }

    fun convert(input: String, set: RuneSet = RuneSet.FUTHORC): String {
        if (input.isEmpty()) return ""
        val map = mapFor(set)
        val s = input.lowercase()
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            if (i + 1 < s.length) {
                val pair = map.digraphs[s.substring(i, i + 2)]
                if (pair != null) {
                    out.append(pair)
                    i += 2
                    continue
                }
            }
            val c = s[i]
            out.append(map.single[c] ?: c.toString())
            i++
        }
        return out.toString()
    }

    /** True if every character of [input] can be transliterated. */
    fun isConvertible(input: String, set: RuneSet = RuneSet.FUTHORC): Boolean =
        input.isNotEmpty() && input.lowercase().all { it in mapFor(set).single }
}
