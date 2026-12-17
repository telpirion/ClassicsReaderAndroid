"""Canonical Perseus Beta Code -> 1-to-1 precomposed UTF-8 (Unicode NFC) utilities.

Every polytonic Greek character is emitted in Unicode NFC (using standard tonos
rather than Greek Extended oxia) so Android Greek keyboards match stored text
identically. The only Unicode exception is a vowel combining both a macron/breve
and an accent (e.g. ``a_/`` -> ``ᾱ́``), which has no single precomposed code point.
"""

from __future__ import annotations

import re
import unicodedata

# Order matters only for readability; NFC canonical reordering handles combining classes.
DIACRITIC_MAP: dict[str, str] = {
    ")": "\u0313",  # combining comma above (smooth breathing)
    "(": "\u0314",  # combining reversed comma above (rough breathing)
    "/": "\u0301",  # combining acute accent (normalizes to tonos on bare vowels in NFC)
    "\\": "\u0300",  # combining grave accent
    "=": "\u0342",  # combining Greek perispomeni (circumflex)
    "+": "\u0308",  # combining diaeresis
    "|": "\u0345",  # combining Greek ypogegrammeni (iota subscript)
    "&": "\u0304",  # combining macron (TLG)
    "_": "\u0304",  # combining macron (Perseus)
    "'": "\u0306",  # handled contextually below (elision vs breve)
    "^": "\u0306",  # combining breve (Perseus)
}

BETA_DIACRITICS = set(")(/\\=+|&_^")

LOWER_MAP: dict[str, str] = {
    "a": "α",
    "b": "β",
    "g": "γ",
    "d": "δ",
    "e": "ε",
    "z": "ζ",
    "h": "η",
    "q": "θ",
    "i": "ι",
    "k": "κ",
    "l": "λ",
    "m": "μ",
    "n": "ν",
    "c": "ξ",
    "o": "ο",
    "p": "π",
    "r": "ρ",
    "s": "σ",
    "t": "τ",
    "u": "υ",
    "f": "φ",
    "x": "χ",
    "y": "ψ",
    "w": "ω",
    "v": "ϝ",
}

UPPER_MAP: dict[str, str] = {
    "a": "Α",
    "b": "Β",
    "g": "Γ",
    "d": "Δ",
    "e": "Ε",
    "z": "Ζ",
    "h": "Η",
    "q": "Θ",
    "i": "Ι",
    "k": "Κ",
    "l": "Λ",
    "m": "Μ",
    "n": "Ν",
    "c": "Ξ",
    "o": "Ο",
    "p": "Π",
    "r": "Ρ",
    "s": "Σ",
    "t": "Τ",
    "u": "Υ",
    "f": "Φ",
    "x": "Χ",
    "y": "Ψ",
    "w": "Ω",
    "v": "Ϝ",
}

GREEK_BASE_CHARS = set(LOWER_MAP.values()) | set(UPPER_MAP.values()) | {"ς", "ϲ"}
TRAILING_DIGITS_RE = re.compile(r"\d+$")
NON_ALPHA_RE = re.compile(r"[^\w]|_", re.UNICODE)


def to_nfc(text: str) -> str:
    """Normalize text to Unicode NFC (precomposed 1-to-1 code points)."""
    return unicodedata.normalize("NFC", text)


def _is_greek_letter_at(text: str, idx: int) -> bool:
    if idx >= len(text):
        return False
    ch = text[idx]
    if ch == "*":
        j = idx + 1
        while j < len(text) and text[j] in BETA_DIACRITICS:
            j += 1
        return j < len(text) and text[j].lower() in LOWER_MAP
    return ch.lower() in LOWER_MAP or ch in GREEK_BASE_CHARS


def beta_code_to_nfc(text: str) -> str:
    """Convert Perseus Beta Code text into precomposed Unicode NFC polytonic Greek.

    Supports both ``*)a`` (Perseus standard) and ``*a)`` (Lewis/alternate) capital
    diacritic orderings, Perseus ``_``/``^`` quantity marks, digamma ``v``, and
    automatic final sigma ``ς`` (including before homonym digits like ``a(mo/s1``).
    """
    if not text:
        return ""
    out: list[str] = []
    n = len(text)
    i = 0

    while i < n:
        ch = text[i]

        # TLG lower numeral sign (aristeri keraia, e.g. #22z -> ͵ζ, #22 y -> ͵ψ, #22s -> ͵σ).
        if text.startswith("#22", i):
            j = i + 3
            while j < n and text[j] == " ":
                j += 1
            if _is_greek_letter_at(text, j):
                out.append("\u0375")
                i = j
                if text[i].lower() == "s" and not _is_greek_letter_at(text, i + 1):
                    out.append("σ")
                    i += 1
                continue

        if ch == "*":
            i += 1
            pre_marks: list[str] = []
            while i < n and text[i] in BETA_DIACRITICS:
                pre_marks.append(DIACRITIC_MAP[text[i]])
                i += 1
            if i < n and text[i].lower() in UPPER_MAP:
                base = UPPER_MAP[text[i].lower()]
                i += 1
                post_marks: list[str] = []
                while i < n and text[i] in BETA_DIACRITICS:
                    post_marks.append(DIACRITIC_MAP[text[i]])
                    i += 1
                out.append(base)
                out.extend(pre_marks)
                out.extend(post_marks)
            else:
                out.append("*")
                out.extend(pre_marks)
            continue

        low = ch.lower()
        if low in LOWER_MAP:
            i += 1
            marks: list[str] = []
            while i < n and text[i] in BETA_DIACRITICS:
                marks.append(DIACRITIC_MAP[text[i]])
                i += 1
            if low == "s":
                # Keep medial sigma before another Greek letter, compounding hyphen (δυσ-), or numeral sign (σʹ).
                is_medial = _is_greek_letter_at(text, i) or (i < n and text[i] in ("-", "#"))
                out.append("σ" if is_medial else "ς")
            else:
                out.append(LOWER_MAP[low])
            out.extend(marks)
            # TLG upper numeral sign (keraia; U+0374 canonically normalizes to U+02B9 in NFC, e.g. z# -> ζʹ).
            if i < n and text[i] == "#":
                out.append("\u02b9")
                i += 1
            continue

        if ch == ":":
            out.append("·")
            i += 1
            continue

        if ch == "'":
            out.append("’")
            i += 1
            continue

        # Stray combining mark or punctuation/digit/whitespace: preserve literal.
        out.append(ch)
        i += 1

    return unicodedata.normalize("NFC", "".join(out))


def strip_diacritics(text: str) -> str:
    """Remove all Unicode combining marks (accents, breathings, macrons, breves, iota sub)."""
    decomposed = unicodedata.normalize("NFD", text)
    return "".join(c for c in decomposed if unicodedata.category(c) != "Mn")


def normalize_headword(headword: str, *, is_greek: bool) -> str:
    """Produce a lowercase, diacritic-stripped, homonym-digit-stripped sort/search key."""
    cleaned = strip_diacritics(headword).lower().strip()
    cleaned = TRAILING_DIGITS_RE.sub("", cleaned)
    cleaned = NON_ALPHA_RE.sub("", cleaned)
    cleaned = "".join(c for c in cleaned if not c.isdigit())
    if is_greek:
        # Fold final sigma into medial sigma so alphabetical order and prefix search align.
        cleaned = cleaned.replace("ς", "σ").replace("ϲ", "σ")
    return cleaned


def compute_prefix3(normalized_headword: str) -> tuple[str, str]:
    """Return ``(letter, prefix3)`` for dictionary TOC grouping."""
    if not normalized_headword:
        return ("#", "#")
    prefix3 = normalized_headword[:3]
    letter = normalized_headword[0].upper()
    return (letter, prefix3)


def count_non_nfc_chars(text: str) -> int:
    """Count non-ASCII code points that differ from their Unicode NFC form."""
    return sum(1 for c in text if ord(c) > 127 and unicodedata.normalize("NFC", c) != c)
