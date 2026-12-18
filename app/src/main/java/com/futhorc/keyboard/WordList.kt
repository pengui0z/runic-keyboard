package com.futhorc.keyboard

/**
 * A word list that completes what you are typing and corrects near misses.
 *
 * [words] must be in rough frequency order, most common first: that order is
 * the tie-breaker, so "th" completes to "the" rather than "thou".
 *
 * Everything here is plain Kotlin so it can be tested on the JVM; loading the
 * asset lives in [Words].
 */
class WordList(words: List<String>) {

    private val ordered: List<String> = words.map { it.lowercase() }.distinct()
    private val sorted: List<String> = ordered.sorted()
    private val rank: Map<String, Int> =
        ordered.withIndex().associate { (index, word) -> word to index }

    fun contains(word: String): Boolean = rank.containsKey(word.lowercase())

    /**
     * Normalized scores for plausible next letters after [prefix], from the
     * most common dictionary words that continue it. Used only for gentle
     * key-target resizing, never to change committed text.
     */
    fun nextLetterScores(prefix: String): Map<Char, Float> {
        val p = prefix.lowercase()
        if (p.isEmpty() || p.length > 12) return emptyMap()

        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid] < p) lo = mid + 1 else hi = mid
        }

        val scores = HashMap<Char, Float>()
        var index = lo
        var scanned = 0
        while (index < sorted.size && scanned < PREFIX_SCAN) {
            val candidate = sorted[index]
            if (!candidate.startsWith(p)) break
            if (candidate.length > p.length) {
                val ch = candidate[p.length]
                val weight = 1f / ((rank[candidate] ?: Int.MAX_VALUE) + 1).toFloat()
                scores[ch] = (scores[ch] ?: 0f) + weight
            }
            index++
            scanned++
        }
        if (scores.isEmpty()) return emptyMap()
        val max = scores.values.max()
        return scores.mapValues { it.value / max }
    }

    /**
     * Up to [limit] words for the strip above the keyboard. The typed word
     * comes first when it is already a word (tapping it keeps it and adds a
     * space), then completions; if nothing completes it, near misses.
     */
    fun suggestions(word: String, limit: Int = 3): List<String> {
        val typed = word.lowercase()
        if (typed.length < 2) return emptyList()

        val result = LinkedHashSet<String>()
        if (typed.length >= 3 && contains(typed)) result += typed
        for (stem in completionStems(typed)) {
            completions(stem, limit).forEach { result += it }
        }
        if (result.isEmpty() && typed.length >= 3) corrections(typed).forEach { result += it }
        if (result.isEmpty()) result += typed
        return result.take(limit)
    }

    /**
     * The typed stem, and its British respelling when it is half-way through
     * an American -ize/-yze, so "organiz" still suggests "organise".
     */
    private fun completionStems(typed: String): List<String> = buildList {
        add(typed)
        if (typed.endsWith("iz")) add(typed.dropLast(2) + "is")
        if (typed.endsWith("yz")) add(typed.dropLast(2) + "ys")
    }

    /**
     * What to replace a finished word with, or null to leave it alone.
     *
     * Deliberately cautious: known words, names and anything with a capital
     * after the first letter are never touched, and a correction has to be a
     * one-edit fix of a fairly common word. This is British English, so
     * "color" and "organize" are misspellings and "colour" and "organise"
     * are not.
     */
    fun correction(word: String): String? {
        val typed = word.lowercase()
        FIXES[typed]?.let { return it }
        if (typed.length < 4 || contains(typed)) return null
        if (word.drop(1).any { it.isUpperCase() }) return null

        // "organize" → "organise" even though neither is a common word: the
        // respelling is the point, not the frequency.
        respell(typed)?.let { if (contains(it)) return it }

        return corrections(typed).firstOrNull { (rank[it] ?: Int.MAX_VALUE) < AUTO_CORRECT_RANK }
    }

    /** The British spelling of an American one, if this rule knows it. */
    private fun respell(word: String): String? {
        for (suffix in IZE_SUFFIXES) {
            if (word.endsWith(suffix)) {
                return word.dropLast(suffix.length) + suffix.replaceFirst("iz", "is")
            }
        }
        for (suffix in YZE_SUFFIXES) {
            if (word.endsWith(suffix)) {
                return word.dropLast(suffix.length) + suffix.replaceFirst("yz", "ys")
            }
        }
        return RESPELL[word]
    }

    /** Words beginning with [prefix], most common first. */
    private fun completions(prefix: String, limit: Int): List<String> {
        if (prefix.length < 2) return emptyList()

        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid] < prefix) lo = mid + 1 else hi = mid
        }

        val best = ArrayList<Pair<Int, String>>()
        var index = lo
        while (index < sorted.size && sorted[index].startsWith(prefix)) {
            val candidate = sorted[index]
            if (candidate != prefix) best += (rank[candidate] ?: Int.MAX_VALUE) to candidate
            index++
            if (index - lo >= PREFIX_SCAN) break
        }
        best.sortBy { it.first }
        return best.take(limit).map { it.second }
    }

    /** Known words one edit away (delete, swap, change or add a letter). */
    private fun corrections(word: String): List<String> {
        val found = HashMap<String, Int>()

        fun consider(candidate: String) {
            val position = rank[candidate] ?: return
            if (position < (found[candidate] ?: Int.MAX_VALUE)) found[candidate] = position
        }

        for (i in word.indices) consider(word.removeRange(i, i + 1))
        for (i in 0 until word.lastIndex) {
            val swapped = StringBuilder(word).apply {
                val c = this[i]
                this[i] = this[i + 1]
                this[i + 1] = c
            }
            consider(swapped.toString())
        }
        for (i in word.indices) {
            for (c in ALPHABET) {
                if (c != word[i]) {
                    consider(word.substring(0, i) + c + word.substring(i + 1))
                }
            }
        }
        for (i in 0..word.length) {
            for (c in ALPHABET) consider(word.substring(0, i) + c + word.substring(i))
        }

        return found.entries.sortedBy { it.value }.map { it.key }
    }

    private companion object {
        const val ALPHABET = "abcdefghijklmnopqrstuvwxyz'"

        /** How many alphabetical neighbours to consider for a completion. */
        const val PREFIX_SCAN = 400

        /** Corrections only suggest words at least this common. */
        const val AUTO_CORRECT_RANK = 1500

        /** Suffixes whose American -ize/-yze spelling becomes British -ise/-yse. */
        val IZE_SUFFIXES = listOf(
            "izations", "ization", "izers", "izer", "izing", "ized", "izes", "ize",
        )
        val YZE_SUFFIXES = listOf("yzes", "yzed", "yzing", "yze")

        /** American spellings that are worth respelling whatever their rank. */
        val RESPELL = mapOf(
            "defense" to "defence",
            "defenses" to "defences",
            "offense" to "offence",
            "offenses" to "offences",
            "pretense" to "pretence",
            "gray" to "grey",
            "grayish" to "greyish",
            "plow" to "plough",
            "plowed" to "ploughed",
            "plowing" to "ploughing",
            "tire" to "tyre",
            "tires" to "tyres",
            "aluminum" to "aluminium",
            "pajamas" to "pyjamas",
            "jewelry" to "jewellery",
            "donut" to "doughnut",
            "donuts" to "doughnuts",
            "mustache" to "moustache",
            "mustaches" to "moustaches",
            "cozy" to "cosy",
            "cozier" to "cosier",
            "skeptic" to "sceptic",
            "skeptics" to "sceptics",
            "skeptical" to "sceptical",
            "maneuver" to "manoeuvre",
            "maneuvers" to "manoeuvres",
            "aging" to "ageing",
            "enrollment" to "enrolment",
            "installment" to "instalment",
            "skillful" to "skilful",
            "fulfill" to "fulfil",
            "fulfillment" to "fulfilment",
            "yogurt" to "yoghurt",
            "specialty" to "speciality",
            "program" to "programme",
            "programs" to "programmes",
        )

        /** Misspellings no edit-distance rule would get right. */
        val FIXES = mapOf(
            "teh" to "the",
            "adn" to "and",
            "recieve" to "receive",
            "recieved" to "received",
            "seperate" to "separate",
            "definately" to "definitely",
            "occured" to "occurred",
            "occurance" to "occurrence",
            "thier" to "their",
            "freind" to "friend",
            "beacuse" to "because",
            "becuase" to "because",
            "wich" to "which",
            "untill" to "until",
            "acheive" to "achieve",
            "tommorow" to "tomorrow",
            "alot" to "a lot",
            "dont" to "don't",
            "cant" to "can't",
            "wont" to "won't",
            "didnt" to "didn't",
            "doesnt" to "doesn't",
            "isnt" to "isn't",
            "wasnt" to "wasn't",
            "couldnt" to "couldn't",
            "shouldnt" to "shouldn't",
            "wouldnt" to "wouldn't",
            "havent" to "haven't",
            "hasnt" to "hasn't",
            "hadnt" to "hadn't",
            "im" to "I'm",
            "ive" to "I've",
            "ill" to "I'll",
            "youre" to "you're",
            "theyre" to "they're",
            "thats" to "that's",
            "whats" to "what's",
            "hes" to "he's",
            "shes" to "she's",
        )
    }
}
