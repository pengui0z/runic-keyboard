package com.futhorc.keyboard

import android.content.Context

/**
 * Loads the bundled British-English list once, in the background, and answers
 * suggestion questions until it is ready.
 */
object Words {

    private const val ASSET = "words.txt"

    @Volatile
    private var list: WordList? = null

    val ready: Boolean get() = list != null

    /**
     * Read the word list off the main thread; [onReady] is called on that
     * background thread when it is usable (immediately if it already is).
     */
    @Synchronized
    fun load(context: Context, onReady: () -> Unit) {
        if (list != null) {
            onReady()
            return
        }
        val assets = context.applicationContext.assets
        Thread({
            val words = try {
                assets.open(ASSET).bufferedReader().useLines { it.toList() }
            } catch (t: Throwable) {
                emptyList()
            }
            list = WordList(words)
            onReady()
        }, "futhorc-words").apply { priority = Thread.MIN_PRIORITY }.start()
    }

    fun suggestions(word: String, limit: Int = 3): List<String> =
        list?.suggestions(word, limit) ?: emptyList()

    fun correction(word: String): String? = list?.correction(word)

    fun nextLetterScores(prefix: String): Map<Char, Float> =
        list?.nextLetterScores(prefix) ?: emptyMap()
}
