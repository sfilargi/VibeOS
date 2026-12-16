# SPDX-License-Identifier: Apache-2.0
"""
Builds the keyboard's dictionaries, assets/dict/{en,el}.txt, from the FrequencyWords lists
(https://github.com/hermitdave/FrequencyWords, content/2018/{en,el}/{lang}_50k.txt, CC BY-SA 4.0).

  python3 tools/build_dictionaries.py <folder with en_50k.txt and el_50k.txt>

Each output line is "word<TAB>count", most frequent first. The lists are cleaned so that every entry is a word:
  - only letters (and, in English, an apostrophe inside a word);
  - English contractions added, which the source splits apart ("don't" arrives as "don" and "t");
  - "I" and its contractions capitalised;
  - a spelling variant (the same letters without accents or apostrophe) twenty times rarer than the common form
    is dropped as a misspelling, so typing it suggests the accented/apostrophised form:
    "ευχαριστω" -> "ευχαριστώ", "dont" -> "don't".
    Real words that differ only by an apostrophe are kept: "ill" and "I'll", "its" and "it's".
"""
import re
import sys
import unicodedata
from pathlib import Path

KEEP = 40000
RATIO = 20

CONTRACTIONS = {
    # Common: ranked near the top.
    500_000: "don't can't won't I'm I've I'd you're you've you'll you'd he's she's it's that's there's what's "
             "let's we're we've they're they've they'll isn't aren't wasn't weren't doesn't didn't haven't hasn't "
             "couldn't wouldn't shouldn't who's where's here's how's ain't",
    # Contractions that are also spelt as another real word: less common, so the real word is never corrected.
    150_000: "I'll we'll he'll she'll we'd he'd she'd they'd",
    20_000: "hadn't mustn't needn't shan't y'all o'clock ma'am that'll who'd who'll it'll",
}
# Real words that a contraction is spelt like, without its apostrophe. Never dropped, never corrected.
PROTECT = {"ill", "well", "were", "its", "hell", "shell", "wed", "lets", "shed"}
# Fragments the source makes by splitting contractions; not words on their own.
FRAGMENTS = {"s", "t", "m", "d", "ll", "re", "ve", "don", "didn", "doesn", "isn", "wasn", "couldn", "wouldn",
             "shouldn", "aren", "weren", "haven", "hasn", "hadn", "mustn", "needn", "ain", "y"}
SINGLE = {"en": {"a", "i"}, "el": {"ο", "η", "ή", "ω"}}
LETTERS = {"en": re.compile(r"^[a-z]+(?:'[a-z]+)?$"), "el": re.compile(r"^[α-ωάέήίόύώϊϋΐΰς]+$")}


def norm(w: str) -> str:
    w = unicodedata.normalize("NFD", w.lower().replace("ς", "σ").replace("'", ""))
    return "".join(c for c in w if not unicodedata.combining(c))


def build(lang: str, source: Path, out: Path):
    words = {}
    for line in source.read_text(encoding="utf-8").splitlines():
        parts = line.split()
        if len(parts) != 2:
            continue
        w, n = parts[0], int(parts[1])
        if not LETTERS[lang].match(w) or (len(w) == 1 and w not in SINGLE[lang]):
            continue
        if lang == "en" and w in FRAGMENTS:
            continue
        words[w] = words.get(w, 0) + n
    if lang == "en":
        for count, ws in CONTRACTIONS.items():
            for w in ws.split():
                words[w] = max(words.get(w, 0), count)
        words["I"] = words.pop("i")
        for w in [w for w in words if w.startswith("i'")]:
            words["I" + w[1:]] = words.pop(w)

    groups = {}
    for w, n in words.items():
        groups.setdefault(norm(w), []).append((n, w))
    kept = []
    for variants in groups.values():
        top = max(n for n, _ in variants)
        kept += [(n, w) for n, w in variants if n * RATIO >= top or w in PROTECT]
    kept.sort(key=lambda x: (-x[0], x[1]))
    kept = kept[:KEEP]
    out.write_text("".join(f"{w}\t{n}\n" for n, w in kept), encoding="utf-8")
    print(f"{lang}: {len(kept)} words, {out.stat().st_size // 1024} KB")


if __name__ == "__main__":
    src = Path(sys.argv[1])
    dest = Path(__file__).resolve().parent.parent / "assets/dict"
    for lang in ("en", "el"):
        build(lang, src / f"{lang}_50k.txt", dest / f"{lang}.txt")
