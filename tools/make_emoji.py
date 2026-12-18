#!/usr/bin/env python3
"""Generate Emoji.kt from Unicode emoji-test.txt and CLDR English annotations.

The emoji board uses the full Unicode 18 fully-qualified catalogue (including
skin-tone and gender variants), grouped into the nine standard emoji groups.
CLDR keywords make search work the way people actually ask for emoji — "happy",
"sob", "phone", "fire engine", "tired", and so on — rather than only matching
the formal Unicode name.

Run from the project root:  python3 tools/make_emoji.py
"""

import re
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CACHE = Path("/tmp/opencode")
EMOJI_TEST = CACHE / "emoji-test.txt"
CLDR_MAIN = CACHE / "cldr-en.xml"
CLDR_DERIVED = CACHE / "cldr-en-derived.xml"
OUT = ROOT / "app/src/main/java/com/futhorc/keyboard/Emoji.kt"

SOURCES = {
    EMOJI_TEST: "https://unicode.org/Public/emoji/latest/emoji-test.txt",
    CLDR_MAIN: "https://raw.githubusercontent.com/unicode-org/cldr/main/common/annotations/en.xml",
    CLDR_DERIVED: "https://raw.githubusercontent.com/unicode-org/cldr/main/common/annotationsDerived/en.xml",
}

LABELS = {
    "Smileys & Emotion": "smileys",
    "People & Body": "people",
    "Animals & Nature": "nature",
    "Food & Drink": "food",
    "Travel & Places": "travel",
    "Activities": "activities",
    "Objects": "objects",
    "Symbols": "symbols",
    "Flags": "flags",
}

# Small British/common-language additions on top of CLDR. These are the words
# people in this keyboard's locale tend to search for.
ALIASES = {
    "🇬🇧": "united kingdom britain uk flag british great britain england",
    "🏴\U000e0067\U000e0062\U000e0065\U000e006e\U000e0067\U000e007f": "england flag english st george",
    "🏴\U000e0067\U000e0062\U000e0073\U000e0063\U000e0074\U000e007f": "scotland flag scottish",
    "🏴\U000e0067\U000e0062\U000e0077\U000e006c\U000e0073\U000e007f": "wales flag welsh",
    "🇮🇪": "ireland irish flag",
    "🇪🇺": "european union eu flag",
    "🇺🇸": "united states america usa us flag american",
    "🇨🇦": "canada canadian flag",
    "🇦🇺": "australia australian flag",
    "🇳🇿": "new zealand flag kiwi",
    "❤️": "heart love red",
    "👍": "thumbs up yes ok good like",
    "👎": "thumbs down no bad dislike",
    "😂": "laugh crying laughing lol funny",
    "🤣": "rofl laugh rolling funny lol",
    "😭": "cry crying sad sob",
    "😍": "love heart eyes",
    "🔥": "fire lit hot",
    "💩": "poop poo shit",
    "🎉": "party celebrate celebration",
    "🙏": "pray thanks please hope",
}

CHUNK = 400


def fetch() -> None:
    CACHE.mkdir(parents=True, exist_ok=True)
    for path, url in SOURCES.items():
        if not path.exists():
            path.write_bytes(urllib.request.urlopen(url, timeout=60).read())


def kotlin_string(value: str) -> str:
    return '"' + (
        value.replace("\\", "\\\\")
        .replace('"', '\\"')
        .replace("$", "\\$")
        .replace("\n", "\\n")
    ) + '"'


def load_emojis():
    """(group, emoji, formal name) in Unicode/emoji-test order."""
    result = []
    group = None
    pattern = re.compile(r"#\s+\S+\s+E[\d.]+\s+(.+)$")
    for line in EMOJI_TEST.read_text(encoding="utf-8").splitlines():
        if line.startswith("# group:"):
            group = line.split(":", 1)[1].strip()
        if "; fully-qualified" not in line:
            continue
        if group not in LABELS:
            continue
        points = line.split(";")[0].split()
        emoji = "".join(chr(int(point, 16)) for point in points)
        match = pattern.search(line)
        name = match.group(1).strip() if match else emoji
        result.append((LABELS[group], emoji, name))
    return result


def cldr_key(emoji: str) -> str:
    # CLDR removes U+FE0F variation selectors from its cp attributes.
    return emoji.replace("\ufe0f", "")


def load_cldr_keywords():
    keywords = {}
    for path in (CLDR_MAIN, CLDR_DERIVED):
        root = ET.parse(path).getroot()
        for annotation in root.iter("annotation"):
            if annotation.attrib.get("type") == "tts":
                continue
            cp = cldr_key(annotation.attrib.get("cp", ""))
            text = (annotation.text or "").strip()
            if not cp or not text:
                continue
            bucket = keywords.setdefault(cp, [])
            for term in text.split("|"):
                term = term.strip().lower()
                if term and term not in bucket:
                    bucket.append(term)
    return keywords


def chunks(items):
    for i in range(0, len(items), CHUNK):
        yield items[i:i + CHUNK]


def map_chunks(name: str, pairs) -> list:
    lines = [f"    private val {name}Chunks: List<Map<String, String>> by lazy {{", "        listOf("]
    for part in chunks(pairs):
        lines.append("        hashMapOf<String, String>().apply {")
        for key, value in part:
            lines.append(f"            put({kotlin_string(key)}, {kotlin_string(value)})")
        lines.append("        },")
    lines.append("        )")
    lines.append("    }")
    lines.append("")
    lines.append(f"    private val {name}: Map<String, String> by lazy {{")
    lines.append("        HashMap<String, String>().apply {")
    lines.append(f"            for (chunk in {name}Chunks) putAll(chunk)")
    lines.append("        }")
    lines.append("    }")
    return lines


def generate() -> None:
    fetch()
    entries = load_emojis()
    cldr = load_cldr_keywords()

    grouped = {label: [] for label in LABELS.values()}
    names = []
    keywords = []
    for group, emoji, name in entries:
        grouped[group].append(emoji)
        names.append((emoji, name))
        terms = list(cldr.get(cldr_key(emoji), []))
        for extra in ALIASES.get(emoji, "").split():
            if extra not in terms:
                terms.append(extra)
        keywords.append((emoji, " ".join(terms)))

    all_emoji = [emoji for _, emoji, _ in entries]
    assert len(all_emoji) == len(set(all_emoji)), "duplicate fully-qualified emoji"

    out = []
    out += [
        "package com.futhorc.keyboard",
        "",
        "/**",
        " * Full Unicode 18 emoji catalogue for the emoji board. Nine standard",
        " * groups, fully-qualified sequences only (including skin-tone and gender",
        " * variants). Search keywords come from CLDR English annotations, with a",
        " * few British/common-language aliases added.",
        " *",
        " * Generated by tools/make_emoji.py; edit the script, not this file.",
        " */",
        "object Emoji {",
        "    data class Entry(val emoji: String, val name: String)",
        "    class Page(val label: String, val emoji: List<String>)",
        "",
        "    private fun pageEmoji(chunks: List<String>): List<String> =",
        "        chunks.flatMap { it.split(' ') }",
        "",
        "    // Chunked so no generated initializer exceeds the JVM 64 KB method limit.",
        "    private val pageChunks: List<Pair<String, List<String>>> by lazy {",
        "        listOf(",
    ]
    page_step = 120
    for label in LABELS.values():
        pieces = [
            " ".join(grouped[label][i:i + page_step])
            for i in range(0, len(grouped[label]), page_step)
        ]
        joined = ", ".join(kotlin_string(piece) for piece in pieces)
        out.append(f"            {kotlin_string(label)} to listOf({joined}),")
    out += [
        "        )",
        "    }",
        "",
        "    val pages: List<Page> by lazy {",
        "        pageChunks.map { (label, chunks) -> Page(label, pageEmoji(chunks)) }",
        "    }",
        "",
        "    /** Every emoji, in Unicode order. */",
        "    val all: List<String> by lazy { pages.flatMap { it.emoji }.distinct() }",
        "",
    ]

    out += map_chunks("names", names)
    out.append("")
    out += map_chunks("keywords", keywords)
    out.append("")

    alias_pairs = [(emoji, ALIASES[emoji]) for emoji in ALIASES if emoji in {e for e, _ in names}]
    out.append("    private val aliasHints: Map<String, String> by lazy {")
    out.append("        mapOf(")
    for emoji, value in alias_pairs:
        out.append(f"        {kotlin_string(emoji)} to {kotlin_string(value)},")
    out.append("        )")
    out.append("    }")
    out.append("")

    out += [
        "    /** Lowercase searchable text for each emoji: name + CLDR keywords + aliases. */",
        "    private val searchText: Map<String, String> by lazy {",
        "        HashMap<String, String>().apply {",
        "            for (emoji in all) {",
        "                val text = listOf(",
        "                    names[emoji].orEmpty(),",
        "                    keywords[emoji].orEmpty(),",
        "                    aliasHints[emoji].orEmpty(),",
        "                ).joinToString(\" \").lowercase()",
        "                put(emoji, text)",
        "            }",
        "        }",
        "    }",
        "",
        "    private data class Hit(val emoji: String, val score: Float, val index: Int)",
        "",
        "    private fun isSkinToneVariant(emoji: String): Boolean =",
        "        emoji.any { it.code in 0x1F3FB..0x1F3FF }",
        "",
        "    private fun hasWord(text: String, token: String, prefix: Boolean): Boolean {",
        "        var from = 0",
        "        while (true) {",
        "            val at = text.indexOf(token, from)",
        "            if (at < 0) return false",
        "            val beforeOk = at == 0 || !text[at - 1].isLetterOrDigit()",
        "            val end = at + token.length",
        "            val afterOk = prefix || end == text.length || !text[end].isLetterOrDigit()",
        "            if (beforeOk && afterOk) return true",
        "            from = at + 1",
        "        }",
        "    }",
        "",
        "    private fun tokenScore(text: String, token: String): Float = when {",
        "        hasWord(text, token, prefix = false) -> 12f",
        "        token.length >= 2 && hasWord(text, token, prefix = true) -> 8f",
        "        text.contains(token) -> 3f",
        "        else -> 0f",
        "    }",
        "",
        "    /**",
        "     * Ranked by how well the words match CLDR keywords, then Unicode order.",
        "     * Exact words beat prefixes, which beat substrings; the full phrase gets",
        "     * a bonus. Skin-tone variants never outrank base emoji unless asked for.",
        "     */",
        "    fun search(query: String, limit: Int = 27): List<String> {",
        "        if (limit <= 0) return emptyList()",
        "        val q = query.trim().lowercase()",
        "        if (q.isEmpty()) return all.take(limit)",
        "        val tokens = q.split(Regex(\"[^a-z0-9]+\")).filter { it.isNotEmpty() }",
        "        if (tokens.isEmpty()) return all.take(limit)",
        "        val toneTokens = setOf(",
        "            \"skin\", \"tone\", \"light\", \"medium\", \"dark\", \"pale\",",
        "            \"fair\", \"tan\", \"brown\", \"black\", \"white\", \"complexion\",",
        "        )",
        "        val toneQuery = tokens.any { it in toneTokens }",
        "",
        "        val hits = ArrayList<Hit>()",
        "        for ((index, emoji) in all.withIndex()) {",
        "            val text = searchText[emoji] ?: continue",
        "            var score = 0f",
        "            var matches = true",
        "            for (token in tokens) {",
        "                val weight = tokenScore(text, token)",
        "                if (weight == 0f) {",
        "                    matches = false",
        "                    break",
        "                }",
        "                score += weight",
        "            }",
        "            if (!matches) continue",
        "            if (tokens.size == 1 && hasWord(text, tokens[0], prefix = false)) score += 10f",
        "            if (q.length >= 3 && text.contains(q)) score += 25f",
        "            if (!toneQuery && isSkinToneVariant(emoji)) score -= 6f",
        "            hits += Hit(emoji, score, index)",
        "        }",
        "        hits.sortWith(compareByDescending<Hit> { it.score }.thenBy { it.index })",
        "        return hits.take(limit).map { it.emoji }",
        "    }",
        "",
        "    /** Every matching emoji, for paged result grids. */",
        "    fun allMatching(query: String): List<String> = search(query, all.size)",
        "}",
        "",
    ]

    OUT.write_text("\n".join(out), encoding="utf-8")
    print(f"{len(entries)} emoji in {len(LABELS)} pages -> {OUT}")


if __name__ == "__main__":
    generate()
