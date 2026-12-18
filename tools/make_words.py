#!/usr/bin/env python3
"""Build app/src/main/assets/words.txt: a British-English word list.

Source: the google-10000-english list (frequency order, no swear words),
https://github.com/first20hours/google-10000-english

American spellings are rewritten to British ones in place, so the list ranks
"colour" where "color" used to sit and the autocorrector treats the American
form as a misspelling. Words that are correct in both are left alone.

Run from the project root:  python3 tools/make_words.py
"""

import re
import urllib.request
from pathlib import Path

SOURCE = ("https://raw.githubusercontent.com/first20hours/"
          "google-10000-english/master/google-10000-english-usa-no-swears.txt")
OUT = Path(__file__).resolve().parent.parent / "app/src/main/assets/words.txt"

# -or -> -our. Applied as a prefix so "honorable" -> "honourable" too.
OUR_STEMS = """
color favor honor labor neighbor behavior rumor humor harbor armor
endeavor flavor odor vapor vigor savior splendor tumor candor clamor demeanor
fervor rancor rigor succor valor parlor glamor
""".split()

# ...but not where British English keeps the bare -or.
OUR_EXCEPTIONS = {
    "humorous", "humorously", "vigorous", "vigorously", "rigorous",
    "rigorously", "honorary", "laboratory", "laborious", "glamorous",
    "glamorously", "vaporous", "odorous", "valorous", "colorado", "colorados",
}

# -ize -> -ise, except words that end in -ize in British English too.
IZE_EXCEPTIONS = {
    "size", "sizes", "sized", "sizing", "prize", "prizes", "prized",
    "prizing", "seize", "seizes", "seized", "seizing", "capsize",
    "capsizes", "capsized", "capsizing", "resize", "resizes", "resized",
    "resizing", "downsize", "downsizes", "downsized", "downsizing",
    "supersize", "midsize", "assize", "assizes",
}

# -re instead of -er/-re. Prefix rule, same as -our.
RE_STEMS = """
center theater meter liter fiber caliber somber specter luster saber meager
sepulcher kilometer centimeter millimeter milliliter
""".split()

RE_EXCEPTIONS = {"parameter", "parameters", "diameter", "diameters"}

# -ogue instead of -og.
OGUE = ["catalog", "dialog", "analog", "monolog", "travelog", "demagog"]

# Doubled consonant before -ed/-ing/-er in British English.
DOUBLING = """
travel cancel label model fuel signal total level dial marvel channel shovel
tunnel jewel quarrel worship counsel equal
""".split()

# One-off spellings.
EXACT = {
    "gray": "grey", "grays": "greys", "grayish": "greyish",
    "plow": "plough", "plows": "ploughs", "plowed": "ploughed",
    "plowing": "ploughing",
    "tire": "tyre", "tires": "tyres",
    "airplane": "aeroplane", "airplanes": "aeroplanes",
    "math": "maths", "mom": "mum", "moms": "mums",
    "program": "programme", "programs": "programmes",
    "aluminum": "aluminium", "pajamas": "pyjamas",
    "jewelry": "jewellery", "donut": "doughnut", "donuts": "doughnuts",
    "defense": "defence", "defenses": "defences",
    "offense": "offence", "offenses": "offences",
    "pretense": "pretence",
    "yogurt": "yoghurt", "yogurts": "yoghurts",
    "cozy": "cosy", "cozier": "cosier",
    "skeptic": "sceptic", "skeptics": "sceptics", "skeptical": "sceptical",
    "mustache": "moustache", "mustaches": "moustaches",
    "maneuver": "manoeuvre", "maneuvers": "manoeuvres",
    "maneuvered": "manoeuvred",
    "aging": "ageing",
    "enrollment": "enrolment", "enrollments": "enrolments",
    "installment": "instalment", "installments": "instalments",
    "skillful": "skilful",
    "fulfill": "fulfil", "fulfillment": "fulfilment",
    "specialty": "speciality", "specialties": "specialities",
}

# Words the source list doesn't have, or that we removed above and want back
# with a proper rank. Appended in this order (so they sit at the bottom and
# never trigger an automatic correction, only suggestions/completions).
SUPPLEMENT = """
mum mums maths aeroplane aeroplanes pyjamas jewellery tyre tyres cheque cheques
kerb kerbs plough ploughs aluminium practise practised practising licence
licences defence defences offence offences pretence programme programmes
catalogue catalogues dialogue dialogues analogue analyse analysed analyses
analysing centre centred centres theatre theatres metre metres litre litres
fibre fibres sombre spectre travelled travelling traveller travellers cancelled
cancelling labelled labelling modelled modelling fuelled fuelling signalled
signalling counselled worshipping organisation organisations realise realised
realising realise recognise recognised recognising apologise apologised
criticise criticised emphasise emphasised summarise summarised
don't it's i'm i've i'll you're they're we're he's she's that's what's
isn't aren't wasn't weren't doesn't didn't wouldn't couldn't shouldn't
haven't hasn't hadn't can't won't let's there's here's who's how's
i'd you'd he'd she'd we'd they'd you'll he'll she'll we'll they'll
colourful humour humorous honorary honour vapour vigour armour armoury
seize seized capsize capsize resize yoghurt cosy cosier sceptic sceptical
moustache manoeuvre ageing enrolment instalment skilful fulfil fulfilment
speciality axe emoji emojis futhorc runes runic anglo saxon saxons
""".split()


def britishise(word: str) -> str:
    if word in EXACT:
        return EXACT[word]

    for stem in OUR_STEMS:
        if word.startswith(stem) and word not in OUR_EXCEPTIONS:
            return word[: len(stem) - 2] + "our" + word[len(stem):]

    for stem in RE_STEMS:
        if word.startswith(stem) and word not in RE_EXCEPTIONS:
            return stem[:-2] + "re" + word[len(stem):]

    m = re.match(r"^(.+?)yz(e|es|ed|ing|er)$", word)
    if m:
        return m.group(1) + "ys" + m.group(2)

    m = re.match(r"^(.+?)iz(e|es|ed|ing|er|ers|ation|ations|ational)$", word)
    if m and word not in IZE_EXCEPTIONS:
        return m.group(1) + "is" + m.group(2)

    for stem in OGUE:
        if word == stem:
            return stem + "ue"
        if word == stem + "s":
            return stem + "ues"

    for stem in DOUBLING:
        m = re.match(r"^" + stem + r"([^aeiou])(ed|ing|er|ers)$", word)
        if m:
            return stem + m.group(1) + m.group(1) + m.group(2)

    return word


def main() -> None:
    raw = urllib.request.urlopen(SOURCE, timeout=60).read().decode()
    words, seen = [], set()

    def add(word: str) -> None:
        word = word.strip().lower()
        if word and word not in seen:
            seen.add(word)
            words.append(word)

    for line in raw.splitlines():
        add(britishise(line.strip()))

    for word in SUPPLEMENT:
        add(word)

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(words) + "\n")
    print(f"{len(words)} words -> {OUT}")


if __name__ == "__main__":
    main()
