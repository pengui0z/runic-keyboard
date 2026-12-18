#!/usr/bin/env python3
"""Regenerate app/src/main/assets/words.txt from SCOWL.

SCOWL is a DFSG-free word list (Debian main, source package "scowl"). This
replaces an earlier frequency list whose licence did not allow redistribution.
The generated file is committed, so normal builds need no network access.

Run from the project root:  python3 tools/make_words.py
"""

import io
import tarfile
import urllib.request
from pathlib import Path

SOURCE = (
    "https://deb.debian.org/debian/pool/main/s/scowl/"
    "scowl_2020.12.07.orig.tar.gz"
)
ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "app/src/main/assets/words.txt"
NOTICE = ROOT / "licenses/SCOWL-COPYRIGHT.txt"

# A few high-value British spellings and common words go first. Within each
# SCOWL size class, shorter words sort ahead of longer ones so "the" beats
# "thou" for "th" without using a non-free frequency corpus.
PREFERRED = """
the that this and you for are with not have but they from
colour colours coloured organise organised organises organising organisation
organisations behaviour behaviours centre centres favourite favourites
neighbour neighbours licence cheque cheques defence offences programme
programmes aluminium jewellery travelling cancelled labelled modelling
fuelled signalling totalled levelled dialled marvelled channelled skilful
fulfil fulfilment enrolment instalment ageing analyse analysed apologise
apologised footpath emoji maths alice mcdonald futhorc runic runes
""".split()

# Size 10 is the most common band, 20 the next. British forms are merged in
# at the same band so their rank stays close to the shared English word.
SOURCES = (
    "english-contractions.10",
    "british-words.10",
    "english-words.10",
    "british-words.20",
    "english-words.20",
)


def clean(line: str) -> str:
    word = line.strip().lower()
    if word.endswith("'s"):
        word = word[:-2]
    if not word or word.startswith("'") or word.endswith("'"):
        return ""
    if not all(character.isalpha() or character == "'" for character in word):
        return ""
    return word


def main() -> None:
    with urllib.request.urlopen(SOURCE) as response:
        archive = response.read()
    with tarfile.open(fileobj=io.BytesIO(archive), mode="r:gz") as tar:
        members = {
            Path(member.name).name: member
            for member in tar.getmembers()
            if member.isfile()
        }
        notice = tar.extractfile(members["Copyright"]).read()
        lists = {}
        for name in SOURCES:
            data = tar.extractfile(members[name]).read().decode("latin-1")
            words = {word for word in (clean(line) for line in data.splitlines()) if word}
            lists[name] = sorted(words, key=lambda word: (len(word), word))

    seen = set()
    ordered = []

    def add(word: str) -> None:
        if word and word not in seen:
            seen.add(word)
            ordered.append(word)

    for word in PREFERRED:
        add(clean(word))
    for name in SOURCES:
        for word in lists[name]:
            add(word)

    OUT.write_text("\n".join(ordered) + "\n", encoding="utf-8")
    NOTICE.parent.mkdir(parents=True, exist_ok=True)
    NOTICE.write_bytes(notice)
    print(f"wrote {len(ordered)} words to {OUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
