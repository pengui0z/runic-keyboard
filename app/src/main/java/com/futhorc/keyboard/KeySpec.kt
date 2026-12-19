package com.futhorc.keyboard

/** The keyboard layers. */
enum class Layer { RUNES, ALT, SYMBOLS, LATIN, EMOJI, EMOJI_SEARCH, NUMBER }

enum class RuneSet(val label: String) {
    FUTHORC("Anglo-Saxon futhorc"),
    ELDER("Elder Futhark"),
    YOUNGER_LONG("Younger Futhark (long-branch)"),
    YOUNGER_SHORT("Younger Futhark (short-twig)"),
    MEDIEVAL("Medieval runes"),
}

enum class KeyAction {
    /** Commit [KeySpec.output] (or [KeySpec.alt] on long press). */
    TEXT,

    /** A gap in the row: takes up space, draws nothing, cannot be pressed. */
    NONE,

    SHIFT,
    BACKSPACE,
    SPACE,
    ENTER,
    GLOBE,
    TO_RUNES,
    TO_ALT,
    TO_SYMBOLS,
    TO_LATIN,
    TO_NUMBER,
    TO_EMOJI,
    TRANSLIT,

    /** Show the emoji page in [KeySpec.group]. */
    EMOJI_GROUP,

    /** Leave the suggestion strip and show the tool bar instead. */
    SHOW_TOOLBAR,

    /** Open emoji search. */
    EMOJI_SEARCH,
    /** Type a character into the emoji search query. */
    EMOJI_QUERY_TEXT,
    /** Backspace in the emoji search query. */
    EMOJI_QUERY_BACKSPACE,

    /** Page through emoji results (the grid or the search row). */
    EMOJI_PAGE_PREV,
    EMOJI_PAGE_NEXT,

    /** Open extra symbols popup/menu. */
    MORE_SYMBOLS,

    /** Open the in-app theme manager from the keyboard's top bar. */
    THEMES,

    /** Paste the current clipboard text into the focused field. */
    PASTE,
}

/**
 * One key on the board.
 *
 * [width] is a relative weight inside its row, so rows with different key
 * counts still fill the full width (like a real keyboard's key units).
 */
data class KeySpec(
    val action: KeyAction,
    val label: String,
    val output: String = label,
    val hint: String = "",
    val alt: String? = null,
    val width: Float = 1f,
    val accent: Boolean = false,
    /** Emoji page this key switches to, for [KeyAction.EMOJI_GROUP]. */
    val group: Int = -1,
)
