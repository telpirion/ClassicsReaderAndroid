#!/usr/bin/env python3
"""Build Sanskrit Reader EPUB 3.3 books (Devanāgarī + English), Macdonell SQLite lexicon, and grammar."""

from __future__ import annotations

import gzip
import hashlib
import json
import pathlib
import re
import shutil
import sqlite3
import tempfile
import unicodedata
from html import escape

from epub_writer import EpubChapter, EpubMetadata, TocNode, write_epub
from validate_outputs import validate_dictionary, validate_epub
from works_catalog import CORE_DRAWABLE, DIST_DIR, REPO_ROOT, SOURCES_DIR

SANSKRIT_SRC = SOURCES_DIR / "sanskrit"
SANSKRIT_DIST = DIST_DIR / "sanskrit"
SANSKRIT_ASSETS = REPO_ROOT / "sanskritreader/compose/src/main/assets"

# --- SLP1 -> Devanāgarī and IAST lossless converters ---

SLP1_VOWELS_INDEP: dict[str, str] = {
    "a": "अ", "A": "आ", "i": "इ", "I": "ई", "u": "उ", "U": "ऊ",
    "f": "ऋ", "F": "ॠ", "x": "ऌ", "X": "ॡ",
    "e": "ए", "E": "ऐ", "o": "ओ", "O": "औ",
}
SLP1_VOWELS_MATRA: dict[str, str] = {
    "a": "", "A": "ा", "i": "ि", "I": "ी", "u": "ु", "U": "ू",
    "f": "ृ", "F": "ॄ", "x": "ॢ", "X": "ॣ",
    "e": "े", "E": "ै", "o": "ो", "O": "ौ",
}
SLP1_CONSONANTS: dict[str, str] = {
    "k": "क", "K": "ख", "g": "ग", "G": "घ", "N": "ङ",
    "c": "च", "C": "छ", "j": "ज", "J": "झ", "Y": "ञ",
    "w": "ट", "W": "ठ", "q": "ड", "Q": "ढ", "R": "ण",
    "t": "त", "T": "थ", "d": "द", "D": "ध", "n": "न",
    "p": "प", "P": "फ", "b": "ब", "B": "भ", "m": "म",
    "y": "य", "r": "र", "l": "ल", "L": "ळ", "v": "व",
    "S": "श", "z": "ष", "s": "स", "h": "ह",
}
SLP1_MARKS: dict[str, str] = {
    "M": "ं", "H": "ः", "~": "ँ", "'": "ऽ", "|": "ळ्ह",
}
SLP1_TO_IAST: dict[str, str] = {
    "a": "a", "A": "ā", "i": "i", "I": "ī", "u": "u", "U": "ū",
    "f": "ṛ", "F": "ṝ", "x": "ḷ", "X": "ḹ", "e": "e", "E": "ai", "o": "o", "O": "au",
    "M": "ṃ", "H": "ḥ", "~": "m̐", "'": "'",
    "k": "k", "K": "kh", "g": "g", "G": "gh", "N": "ṅ",
    "c": "c", "C": "ch", "j": "j", "J": "jh", "Y": "ñ",
    "w": "ṭ", "W": "ṭh", "q": "ḍ", "Q": "ḍh", "R": "ṇ",
    "t": "t", "T": "th", "d": "d", "D": "dh", "n": "n",
    "p": "p", "P": "ph", "b": "b", "B": "bh", "m": "m",
    "y": "y", "r": "r", "l": "l", "L": "ḷ", "v": "v",
    "S": "ś", "z": "ṣ", "s": "s", "h": "h",
    "|": "ḻh",
}
VIRAMA = "्"


def slp1_to_devanagari(text: str) -> str:
    """Convert SLP1 transliteration to NFC Devanāgarī."""
    out: list[str] = []
    n = len(text)
    i = 0
    while i < n:
        ch = text[i]
        if ch in SLP1_CONSONANTS:
            base = SLP1_CONSONANTS[ch]
            if i + 1 < n and text[i + 1] in SLP1_VOWELS_MATRA:
                out.append(base + SLP1_VOWELS_MATRA[text[i + 1]])
                i += 2
            else:
                out.append(base + VIRAMA)
                i += 1
        elif ch in SLP1_VOWELS_INDEP:
            out.append(SLP1_VOWELS_INDEP[ch])
            i += 1
        elif ch in SLP1_MARKS:
            out.append(SLP1_MARKS[ch])
            i += 1
        elif ch in ("^", "/", "\\", "˚"):
            # Skip Vedic pitch markers & Macdonell compound-stem ring.
            i += 1
        else:
            out.append(ch)
            i += 1
    return unicodedata.normalize("NFC", "".join(out))


def slp1_to_iast(text: str) -> str:
    out: list[str] = []
    for ch in text:
        if ch in SLP1_TO_IAST:
            out.append(SLP1_TO_IAST[ch])
        elif ch in ("^", "/", "\\"):
            continue
        elif ch == "˚":
            out.append("-")
        else:
            out.append(ch)
    return unicodedata.normalize("NFC", "".join(out))


def normalize_devanagari(text: str) -> str:
    nfc = unicodedata.normalize("NFC", text)
    return "".join(
        ch for ch in nfc
        if (0x0901 <= ord(ch) <= 0x094F) or (0x0958 <= ord(ch) <= 0x0963) or (0x0971 <= ord(ch) <= 0x097F)
    )


def normalize_iast_ascii(iast: str) -> str:
    decomposed = unicodedata.normalize("NFD", iast)
    return "".join(ch.lower() for ch in decomposed if unicodedata.category(ch) != "Mn" and "a" <= ch.lower() <= "z")


# --- Macdonell Practical Sanskrit Dictionary (CC BY-SA 4.0) -> SQLite .db.gz ---

META_RE = re.compile(r"^<L>([^<]+)<pc>[^<]*<k1>([^<]+)<k2>([^<\n]+?)(?:<h>([^<\n]+))?$")
DEV_SPAN_RE = re.compile(r"\{#([^#}]*)#\}")
ITAL_SPAN_RE = re.compile(r"\{%([^%}]*)%\}")
BOLD_SPAN_RE = re.compile(r"\{@([^@}]*)@\}")
TAG_CLEAN_RE = re.compile(r"</?(?:ab|lex|hom|ls|s1|lang|p|div|pb)[^>]*>")
WS_RE = re.compile(r"\s+")


def _format_macdonell_body(raw_body: str, dev_hw: str, iast_hw: str) -> str:
    body = raw_body.replace("🞄", "").replace("¦", " — ")
    body = DEV_SPAN_RE.sub(lambda m: f"<b>{escape(slp1_to_devanagari(m.group(1)))}</b>", body)
    body = ITAL_SPAN_RE.sub(lambda m: f"<i>{escape(m.group(1))}</i>", body)
    body = BOLD_SPAN_RE.sub(lambda m: f"<b>{escape(m.group(1))}</b>", body)
    body = re.sub(r"<lex>([^<]+)</lex>", r"<i>\1</i>", body)
    body = re.sub(r"<ab>([^<]+)</ab>", r"<i>\1</i>", body)
    body = re.sub(r"<hom>([^<]+)</hom>", r"<b>\1</b>", body)
    body = TAG_CLEAN_RE.sub("", body)
    body = re.sub(r"\[Page[^\]]+\]", "", body)
    body = WS_RE.sub(" ", body).strip()
    header = f'<div class="headword">{escape(dev_hw)} <span class="gloss">({escape(iast_hw)})</span></div>'
    return unicodedata.normalize("NFC", f"{header}<p>{body}</p>")


def build_macdonell_dictionary() -> tuple[pathlib.Path, int, int, int]:
    md_path = SANSKRIT_SRC / "md.txt"
    out_gz = SANSKRIT_DIST / "macdonell.db.gz"
    out_gz.parent.mkdir(parents=True, exist_ok=True)

    lines = md_path.read_text(encoding="utf-8", errors="replace").splitlines()
    entries: list[tuple[str, str, str, str, str]] = []  # (key, dev_hw, dev_norm, ascii_iast, body_html)

    i = 0
    n = len(lines)
    while i < n:
        m = META_RE.match(lines[i].strip())
        if not m:
            i += 1
            continue
        l_num, k1, k2, hom = m.group(1).strip(), m.group(2).strip(), m.group(3).strip(), (m.group(4) or "").strip()
        i += 1
        body_lines: list[str] = []
        while i < n and not lines[i].startswith("<LEND>"):
            if not lines[i].startswith("[Page"):
                body_lines.append(lines[i])
            i += 1
        i += 1  # skip <LEND>

        dev_hw = slp1_to_devanagari(k1)
        dev_norm = normalize_devanagari(dev_hw)
        iast_hw = slp1_to_iast(k2 or k1)
        ascii_key = normalize_iast_ascii(iast_hw)
        if not dev_norm or not ascii_key:
            continue
        display_hw = f"{dev_hw} ({hom})" if hom else dev_hw
        entry_key = f"{k1}:{l_num}"
        body_html = _format_macdonell_body(" ".join(body_lines), display_hw, iast_hw)
        entries.append((entry_key, display_hw, dev_norm, ascii_key, body_html))

    # Sort deterministically by normalized Devanāgarī then ASCII IAST then key.
    entries.sort(key=lambda r: (r[2], r[3], r[0]))

    with tempfile.TemporaryDirectory() as td:
        db_path = pathlib.Path(td) / "macdonell.db"
        conn = sqlite3.connect(db_path)
        try:
            conn.executescript(
                """
                PRAGMA journal_mode = OFF;
                PRAGMA synchronous = OFF;
                CREATE TABLE metadata (key TEXT PRIMARY KEY, value TEXT NOT NULL);
                CREATE TABLE entries (
                    id INTEGER PRIMARY KEY,
                    sort_order INTEGER NOT NULL,
                    entry_key TEXT NOT NULL,
                    headword TEXT NOT NULL,
                    headword_normalized TEXT NOT NULL COLLATE BINARY,
                    betacode TEXT COLLATE BINARY,
                    prefix3 TEXT NOT NULL COLLATE BINARY,
                    body_html TEXT NOT NULL
                );
                CREATE TABLE toc_prefix (
                    letter TEXT NOT NULL,
                    prefix3 TEXT NOT NULL PRIMARY KEY,
                    first_sort_order INTEGER NOT NULL,
                    entry_count INTEGER NOT NULL
                );
                """
            )

            prefix_stats: dict[str, list] = {}
            rows = []
            for idx, (entry_key, display_hw, dev_norm, ascii_key, body_html) in enumerate(entries):
                letter = dev_norm[0]
                prefix3 = dev_norm[:3]
                if prefix3 not in prefix_stats:
                    prefix_stats[prefix3] = [letter, idx, 0]
                prefix_stats[prefix3][2] += 1
                rows.append((idx + 1, idx, entry_key, display_hw, dev_norm, ascii_key, prefix3, body_html))

            conn.executemany(
                "INSERT INTO entries (id, sort_order, entry_key, headword, headword_normalized, betacode, prefix3, body_html) "
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                rows,
            )
            conn.executemany(
                "INSERT INTO toc_prefix (letter, prefix3, first_sort_order, entry_count) VALUES (?, ?, ?, ?)",
                [(v[0], k, v[1], v[2]) for k, v in sorted(prefix_stats.items(), key=lambda kv: kv[1][1])],
            )
            conn.executemany(
                "INSERT INTO metadata (key, value) VALUES (?, ?)",
                [
                    ("schema_version", "1"),
                    ("title", "A Practical Sanskrit Dictionary"),
                    ("author", "Arthur Anthony Macdonell (1893)"),
                    ("language", "sa"),
                    ("entry_count", str(len(rows))),
                    ("prefix_count", str(len(prefix_stats))),
                ],
            )
            conn.executescript(
                """
                CREATE INDEX idx_entries_sort ON entries(sort_order);
                CREATE INDEX idx_entries_key ON entries(entry_key);
                CREATE INDEX idx_entries_norm ON entries(headword_normalized COLLATE BINARY);
                CREATE INDEX idx_entries_beta ON entries(betacode COLLATE BINARY);
                CREATE INDEX idx_entries_prefix ON entries(prefix3 COLLATE BINARY);
                VACUUM;
                """
            )
            conn.commit()
        finally:
            conn.close()

        raw_bytes = db_path.stat().st_size
        with db_path.open("rb") as src_f, gzip.GzipFile(filename=str(out_gz), mode="wb", compresslevel=9, mtime=0) as dst_f:
            shutil.copyfileobj(src_f, dst_f)

    print(f"DICT   macdonell.db.gz ({out_gz.stat().st_size/1e6:.2f} MB gz / {raw_bytes/1e6:.2f} MB raw | {len(entries)} entries | {len(prefix_stats)} prefixes)")
    return out_gz, len(entries), len(prefix_stats), raw_bytes


# --- Sanskrit EPUB 3.3 Books ---

def _clean_sanskrit_verse(text: str) -> list[str]:
    cleaned = unicodedata.normalize("NFC", text).strip()
    return [WS_RE.sub(" ", ln).strip() for ln in cleaned.splitlines() if ln.strip()]


def build_bhagavad_gita() -> tuple[pathlib.Path, pathlib.Path]:
    chapters_raw = json.loads((SANSKRIT_SRC / "gita_chapters.json").read_text(encoding="utf-8"))
    verses_raw = json.loads((SANSKRIT_SRC / "gita_verses.json").read_text(encoding="utf-8"))
    trans_raw = json.loads((SANSKRIT_SRC / "gita_translations.json").read_text(encoding="utf-8"))

    # Pick Swami Sivananda's clear English translation (complete across all 701 verses).
    trans_by_vid: dict[int, str] = {}
    for row in trans_raw:
        if row.get("lang") == "english" and row.get("authorName") == "Swami Sivananda":
            trans_by_vid[int(row["verse_id"])] = row.get("description", "").strip()

    verses_by_ch: dict[int, list[dict]] = {}
    for v in verses_raw:
        verses_by_ch.setdefault(int(v["chapter_number"]), []).append(v)

    sa_chapters: list[EpubChapter] = []
    en_chapters: list[EpubChapter] = []
    sa_toc: list[TocNode] = []
    en_toc: list[TocNode] = []

    for ch in sorted(chapters_raw, key=lambda c: int(c["chapter_number"])):
        cnum = int(ch["chapter_number"])
        sa_title = f"{cnum}. {unicodedata.normalize('NFC', ch.get('name', f'अध्याय {cnum}')).strip()}"
        en_title = f"Chapter {cnum}: {ch.get('name_meaning', ch.get('name_translation', f'Chapter {cnum}')).strip()}"
        fname = f"ch{cnum:03d}.xhtml"

        sa_parts = [f'<h1 id="b{cnum}">{escape(sa_title)}</h1>']
        en_parts = [f'<h1 id="b{cnum}">{escape(en_title)}</h1>']

        seen_v: set[int] = set()
        for v in sorted(verses_by_ch.get(cnum, []), key=lambda x: int(x["id"])):
            vnum = int(v.get("verse_number") or v.get("externalId") or v["id"])
            if vnum in seen_v:
                vnum = len(seen_v) + 1
            seen_v.add(vnum)
            aid = f"b{cnum}-l{vnum}"
            sa_lines = _clean_sanskrit_verse(v.get("text", ""))
            if sa_lines:
                joined = "<br />".join(escape(ln) for ln in sa_lines)
                sa_parts.append(f'<p class="line" id="{aid}"><span class="line-num">{vnum}</span>{joined}</p>')
            en_text = unicodedata.normalize("NFC", WS_RE.sub(" ", trans_by_vid.get(int(v["id"]), "")).strip())
            if en_text:
                en_parts.append(f'<p id="{aid}"><span class="milestone">{cnum}.{vnum}</span> {escape(en_text)}</p>')

        sa_chapters.append(EpubChapter(filename=fname, title=sa_title, body_xhtml="\n".join(sa_parts), lang="sa"))
        en_chapters.append(EpubChapter(filename=fname, title=en_title, body_xhtml="\n".join(en_parts), lang="en"))
        sa_toc.append(TocNode(label=sa_title, href=f"text/{fname}#b{cnum}"))
        en_toc.append(TocNode(label=en_title, href=f"text/{fname}#b{cnum}"))

    books_dir = SANSKRIT_DIST / "books"
    sa_out = write_epub(
        books_dir / "BhagavadGita_sa.epub",
        EpubMetadata(
            identifier="urn:classicsreader:sanskrit:BhagavadGita:sa",
            title="भगवद्गीता (Bhagavad Gītā)",
            author="व्यासः (Vyāsa)",
            language="sa",
            rights="Public Domain / Unlicense (gita/gita)",
        ),
        sa_chapters,
        sa_toc,
        cover_path=CORE_DRAWABLE / "work_default_1.webp",
    )
    en_out = write_epub(
        books_dir / "BhagavadGita_en.epub",
        EpubMetadata(
            identifier="urn:classicsreader:sanskrit:BhagavadGita:en",
            title="The Bhagavad Gītā",
            author="Vyāsa",
            language="en",
            translator="Swami Sivananda",
            rights="Public Domain / Unlicense (gita/gita)",
        ),
        en_chapters,
        en_toc,
        cover_path=CORE_DRAWABLE / "work_default_1.webp",
    )
    print(f"EPUB   BhagavadGita   {sa_out.stat().st_size/1024:6.1f} KB (sa) | {en_out.stat().st_size/1024:6.1f} KB (en)")
    return sa_out, en_out


def build_ramayana_kanda(work_id: str, json_name: str, sa_title: str, en_title: str, cover_name: str) -> tuple[pathlib.Path, pathlib.Path]:
    rows = json.loads((SANSKRIT_SRC / json_name).read_text(encoding="utf-8"))
    by_sarga: dict[int, list[dict]] = {}
    for row in rows:
        sarg = int(row.get("sarg", 1))
        by_sarga.setdefault(sarg, []).append(row)

    sa_chapters: list[EpubChapter] = []
    en_chapters: list[EpubChapter] = []
    sa_toc: list[TocNode] = []
    en_toc: list[TocNode] = []

    for idx, sarg in enumerate(sorted(by_sarga.keys()), start=1):
        fname = f"ch{idx:03d}.xhtml"
        s_label_sa = f"सर्गः {sarg}"
        s_label_en = f"Sarga {sarg}"
        sa_parts = [f'<h1 id="b{idx}">{escape(s_label_sa)}</h1>']
        en_parts = [f'<h1 id="b{idx}">{escape(s_label_en)}</h1>']

        seen_v: set[int] = set()
        for row in sorted(by_sarga[sarg], key=lambda x: int(x.get("shloka", 0))):
            shloka = int(row.get("shloka", 0)) or (len(seen_v) + 1)
            while shloka in seen_v:
                shloka += 1
            seen_v.add(shloka)
            aid = f"b{idx}-l{shloka}"
            sa_lines = _clean_sanskrit_verse(str(row.get("text") or ""))
            en_text = unicodedata.normalize("NFC", WS_RE.sub(" ", str(row.get("translation") or "")).strip())
            if sa_lines:
                joined = "<br />".join(escape(ln) for ln in sa_lines)
                sa_parts.append(f'<p class="line" id="{aid}"><span class="line-num">{shloka}</span>{joined}</p>')
            if en_text:
                en_parts.append(f'<p id="{aid}"><span class="milestone">{sarg}.{shloka}</span> {escape(en_text)}</p>')

        if len(sa_parts) == 1:
            sa_parts.append("<p />")
        if len(en_parts) == 1:
            en_parts.append("<p />")

        sa_chapters.append(EpubChapter(filename=fname, title=s_label_sa, body_xhtml="\n".join(sa_parts), lang="sa"))
        en_chapters.append(EpubChapter(filename=fname, title=s_label_en, body_xhtml="\n".join(en_parts), lang="en"))
        sa_toc.append(TocNode(label=s_label_sa, href=f"text/{fname}#b{idx}"))
        en_toc.append(TocNode(label=s_label_en, href=f"text/{fname}#b{idx}"))

    books_dir = SANSKRIT_DIST / "books"
    sa_out = write_epub(
        books_dir / f"{work_id}_sa.epub",
        EpubMetadata(
            identifier=f"urn:classicsreader:sanskrit:{work_id}:sa",
            title=sa_title,
            author="वाल्मीकिः (Vālmīki)",
            language="sa",
            rights="ODC Open Database License (ODbL) via DharmicData",
        ),
        sa_chapters,
        sa_toc,
        cover_path=CORE_DRAWABLE / cover_name,
    )
    en_out = write_epub(
        books_dir / f"{work_id}_en.epub",
        EpubMetadata(
            identifier=f"urn:classicsreader:sanskrit:{work_id}:en",
            title=en_title,
            author="Vālmīki",
            language="en",
            rights="ODC Open Database License (ODbL) via DharmicData",
        ),
        en_chapters,
        en_toc,
        cover_path=CORE_DRAWABLE / cover_name,
    )
    print(f"EPUB   {work_id:14s} {sa_out.stat().st_size/1024:6.1f} KB (sa) | {en_out.stat().st_size/1024:6.1f} KB (en)")
    return sa_out, en_out


# --- Structured Sanskrit Reference Grammar (based on Whitney 1889, Public Domain) ---

SANSKRIT_GRAMMAR_CHAPTERS: list[tuple[str, list[tuple[str, str, str]]]] = [
    (
        "I. Alphabet, Devanāgarī & IAST",
        [
            ("1", "The Devanāgarī Syllabary",
             "<p>Sanskrit is written in <b>Devanāgarī</b> (देवनागरी), an abugida in which every consonant carries an inherent short <i>a</i> (अ) unless modified by a vowel sign (<i>mātrā</i>) or silenced by the virāma (्, <i>halanta</i>). IAST (International Alphabet of Sanskrit Transliteration) provides a lossless 1-to-1 Romanization used for searching in Sanskrit Reader.</p>"
             '<div class="table-wrap"><table><tr><th>Vowels</th><th>Independent</th><th>After क् (k)</th><th>IAST</th></tr>'
             "<tr><td>Short / Long a</td><td>अ / आ</td><td>क / का</td><td>a / ā</td></tr>"
             "<tr><td>Short / Long i</td><td>इ / ई</td><td>कि / की</td><td>i / ī</td></tr>"
             "<tr><td>Short / Long u</td><td>उ / ऊ</td><td>कु / कू</td><td>u / ū</td></tr>"
             "<tr><td>Vocalic r / l</td><td>ऋ / ॠ / ऌ</td><td>कृ / कॄ / कॢ</td><td>ṛ / ṝ / ḷ</td></tr>"
             "<tr><td>Diphthongs</td><td>ए / ऐ / ओ / औ</td><td>के / कै / को / कौ</td><td>e / ai / o / au</td></tr>"
             "<tr><td>Anusvāra / Visarga</td><td>अं / अः</td><td>कं / कः</td><td>ṃ / ḥ</td></tr></table></div>"),
            ("2", "Classification of Consonants (Vargas)",
             "<p>The twenty-five stop consonants (<i>sparśa</i>) are arranged phonetically from the back of the mouth forward into five classes (<i>varga</i>): velar, palatal, retroflex, dental, and labial.</p>"
             '<div class="table-wrap"><table><tr><th>Place</th><th>Unvoiced</th><th>Unv. Asp.</th><th>Voiced</th><th>Voiced Asp.</th><th>Nasal</th></tr>'
             "<tr><td>Velar</td><td>क (ka)</td><td>ख (kha)</td><td>ग (ga)</td><td>घ (gha)</td><td>ङ (ṅa)</td></tr>"
             "<tr><td>Palatal</td><td>च (ca)</td><td>छ (cha)</td><td>ज (ja)</td><td>झ (jha)</td><td>ञ (ña)</td></tr>"
             "<tr><td>Retroflex</td><td>ट (ṭa)</td><td>ठ (ṭha)</td><td>ड (ḍa)</td><td>ढ (ḍha)</td><td>ण (ṇa)</td></tr>"
             "<tr><td>Dental</td><td>त (ta)</td><td>थ (tha)</td><td>द (da)</td><td>ध (dha)</td><td>न (na)</td></tr>"
             "<tr><td>Labial</td><td>प (pa)</td><td>फ (pha)</td><td>ब (ba)</td><td>भ (bha)</td><td>म (ma)</td></tr></table></div>"
             "<p>Semivowels: य (ya), र (ra), ल (la), व (va). Sibilants: श (śa), ष (ṣa), स (sa). Aspirate: ह (ha).</p>"),
            ("3", "Guṇa and Vṛddhi Vowel Grades",
             "<p>Vowel strengthening (<i>guṇa</i> and <i>vṛddhi</i>) drives Sanskrit inflection and derivation:</p>"
             '<div class="table-wrap"><table><tr><th>Simple</th><th>Guṇa</th><th>Vṛddhi</th></tr>'
             "<tr><td>अ (a)</td><td>अ (a)</td><td>आ (ā)</td></tr>"
             "<tr><td>इ / ई (i / ī)</td><td>ए (e)</td><td>ऐ (ai)</td></tr>"
             "<tr><td>उ / ऊ (u / ū)</td><td>ओ (o)</td><td>औ (au)</td></tr>"
             "<tr><td>ऋ / ॠ (ṛ / ṝ)</td><td>अर् (ar)</td><td>आर् (ār)</td></tr></table></div>"),
        ],
    ),
    (
        "II. Sandhi (Euphonic Combination)",
        [
            ("4", "Vowel Sandhi (Svara-sandhi)",
             "<p>Adjacent vowels across word or morpheme boundaries coalesce:</p>"
             '<div class="table-wrap"><table><tr><th>Combination</th><th>Result</th><th>Example</th></tr>'
             "<tr><td>a/ā + a/ā</td><td>आ (ā)</td><td>देव + आलयः → देवालयः (devālayaḥ)</td></tr>"
             "<tr><td>a/ā + i/ī</td><td>ए (e)</td><td>महा + इन्द्रः → महेन्द्रः (mahendraḥ)</td></tr>"
             "<tr><td>a/ā + u/ū</td><td>ओ (o)</td><td>सूर्य + उदयः → सूर्योदयः (sūryodayaḥ)</td></tr>"
             "<tr><td>a/ā + ṛ</td><td>अर् (ar)</td><td>महा + ऋषिः → महर्षिः (maharṣiḥ)</td></tr>"
             "<tr><td>i/ī + dissimilar vowel</td><td>य् (y)</td><td>इति + आह → इत्याह (ityāha)</td></tr>"
             "<tr><td>u/ū + dissimilar vowel</td><td>व् (v)</td><td>मधु + अरिः → मध्वरिः (madhvariḥ)</td></tr>"
             "<tr><td>e/o + a</td><td>e/o + ऽ (avagraha)</td><td>ते + अपि → तेऽप (te 'pi)</td></tr></table></div>"),
            ("5", "Consonant & Visarga Sandhi",
             "<p>Final stops assimilate in voicing to a following sound (e.g. वाक् + ईशः → वागीशः <i>vāgīśaḥ</i>; तत् + च → तच्च <i>tacca</i>). Final visarga (ः <i>ḥ</i>) changes according to its environment:</p>"
             "<ul><li><b>-aḥ + voiced consonant / a</b> → <b>-o</b> (रामः गच्छति → रामो गच्छति; रामः अपि → रामोऽपि).</li>"
             "<li><b>-aḥ + other vowel</b> → <b>-a</b> (visarga drops).</li>"
             "<li><b>-āḥ + voiced sound</b> → <b>-ā</b>.</li>"
             "<li><b>other vowel + ḥ + voiced sound</b> → <b>-r</b> (मुनिः इति → मुनिरिति).</li>"
             "<li><b>-ḥ + c/ch → ś</b>; <b>+ ṭ/ṭh → ṣ</b>; <b>+ t/th → s</b>.</li></ul>"),
        ],
    ),
    (
        "III. Nominal Declension",
        [
            ("6", "The Eight Cases and Three Numbers",
             "<p>Sanskrit nouns, adjectives, and pronouns distinguish three genders (masculine, feminine, neuter), three numbers (singular, dual, plural), and eight cases: <b>Nominative</b> (subject), <b>Accusative</b> (direct object / goal), <b>Instrumental</b> (means / accompaniment), <b>Dative</b> (indirect object / purpose), <b>Ablative</b> (separation / cause), <b>Genitive</b> (possession), <b>Locative</b> (location / time / absolute), and <b>Vocative</b> (direct address).</p>"),
            ("7", "Thematic a-Stems: देव (deva, m. 'god')",
             '<div class="table-wrap"><table><tr><th>Case</th><th>Singular</th><th>Dual</th><th>Plural</th></tr>'
             "<tr><td>Nom.</td><td>देवः (devaḥ)</td><td>देवौ (devau)</td><td>देवाः (devāḥ)</td></tr>"
             "<tr><td>Acc.</td><td>देवम् (devam)</td><td>देवौ (devau)</td><td>देवान् (devān)</td></tr>"
             "<tr><td>Inst.</td><td>देवेन (devena)</td><td>देवाभ्याम् (devābhyām)</td><td>देवैः (devaiḥ)</td></tr>"
             "<tr><td>Dat.</td><td>देवाय (devāya)</td><td>देवाभ्याम् (devābhyām)</td><td>देवेभ्यः (devebhyaḥ)</td></tr>"
             "<tr><td>Abl.</td><td>देवात् (devāt)</td><td>देवाभ्याम् (devābhyām)</td><td>देवेभ्यः (devebhyaḥ)</td></tr>"
             "<tr><td>Gen.</td><td>देवस्य (devasya)</td><td>देवयोः (devayoḥ)</td><td>देवानाम् (devānām)</td></tr>"
             "<tr><td>Loc.</td><td>देवे (deve)</td><td>देवयोः (devayoḥ)</td><td>देवेषु (deveṣu)</td></tr>"
             "<tr><td>Voc.</td><td>देव (deva)</td><td>देवौ (devau)</td><td>देवाः (devāḥ)</td></tr></table></div>"
             "<p>Neuter a-stems (फल <i>phala</i> 'fruit') differ only in Nom./Acc./Voc.: sg. फलम्, du. फले, pl. फलानि.</p>"),
            ("8", "Feminine ā-Stems: सेना (senā, f. 'army')",
             '<div class="table-wrap"><table><tr><th>Case</th><th>Singular</th><th>Dual</th><th>Plural</th></tr>'
             "<tr><td>Nom.</td><td>सेना (senā)</td><td>सेने (sene)</td><td>सेनाः (senāḥ)</td></tr>"
             "<tr><td>Acc.</td><td>सेनाम् (senām)</td><td>सेने (sene)</td><td>सेनाः (senāḥ)</td></tr>"
             "<tr><td>Inst.</td><td>सेनया (senayā)</td><td>सेनाभ्याम् (senābhyām)</td><td>सेनाभिः (senābhiḥ)</td></tr>"
             "<tr><td>Dat.</td><td>सेनायै (senāyai)</td><td>सेनाभ्याम् (senābhyām)</td><td>सेनाभ्यः (senābhyaḥ)</td></tr>"
             "<tr><td>Abl./Gen.</td><td>सेनायाः (senāyāḥ)</td><td>सेनयोः (senayoḥ)</td><td>सेनाभ्यः / सेनानाम्</td></tr>"
             "<tr><td>Loc.</td><td>सेनायाम् (senāyām)</td><td>सेनयोः (senayoḥ)</td><td>सेनासु (senāsu)</td></tr>"
             "<tr><td>Voc.</td><td>सेने (sene)</td><td>सेने (sene)</td><td>सेनाः (senāḥ)</td></tr></table></div>"),
            ("9", "Consonant Stems (आत्मन् ātman, राजन् rājan)",
             "<p>Consonant stems take the standard athematic case endings (Nom. sg. -s/Ø, Acc. -am, Inst. -ā, Dat. -e, Abl./Gen. -as, Loc. -i; Pl. Nom./Acc. -as, Inst. -bhis, Dat./Abl. -bhyas, Gen. -ām, Loc. -su) and often alternate between strong (Nom./Acc. sg. du., Nom. pl.) and weak stem grades: राजन् → राजा (Nom. sg.), राजानम् (Acc. sg.), राज्ञा (Inst. sg.), राज्ञः (Gen. sg.), राजसु (Loc. pl.).</p>"),
        ],
    ),
    (
        "IV. Pronouns",
        [
            ("10", "Personal Pronouns: अहम् (aham 'I') & त्वम् (tvam 'you')",
             '<div class="table-wrap"><table><tr><th>Case</th><th>1st Sg.</th><th>1st Pl.</th><th>2nd Sg.</th><th>2nd Pl.</th></tr>'
             "<tr><td>Nom.</td><td>अहम् (aham)</td><td>वयम् (vayam)</td><td>त्वम् (tvam)</td><td>यूयम् (yūyam)</td></tr>"
             "<tr><td>Acc.</td><td>माम् / मा</td><td>अस्मान् / नः</td><td>त्वाम् / त्वा</td><td>युष्मान् / वः</td></tr>"
             "<tr><td>Inst.</td><td>मया (mayā)</td><td>अस्माभिः</td><td>त्वया (tvayā)</td><td>युष्माभिः</td></tr>"
             "<tr><td>Dat.</td><td>मह्यम् / मे</td><td>अस्मभ्यम् / नः</td><td>तुभ्यम् / ते</td><td>युष्मभ्यम् / वः</td></tr>"
             "<tr><td>Gen.</td><td>मम / मे</td><td>अस्माकम् / नः</td><td>तव / ते</td><td>युष्माकम् / वः</td></tr></table></div>"),
            ("11", "Demonstrative (तद् tad) & Relative (यद् yad)",
             "<p>Demonstrative <b>तद्</b> (Nom. sg. सः m., सा f., तत् n.; Acc. तम्, ताम्, तत्) serves as both 'that' and the 3rd-person pronoun. Relative clauses pair <b>यद्</b> (यः, या, यत् 'who/which') with a correlative demonstrative <b>तद्</b>: <i>यो मां पश्यति सर्वत्र ... तस्याहं न प्रणश्यामि</i> ('He who sees Me everywhere ... to him I am not lost').</p>"),
        ],
    ),
    (
        "V. Verb System & Conjugation",
        [
            ("12", "Voices, Moods & Ten Present Classes",
             "<p>Sanskrit verbs distinguish two voices—<b>Parasmaipada</b> (active, 'word for another') and <b>Ātmanepada</b> (middle, 'word for oneself')—plus a distinct passive stem in <b>-ya-</b> with middle endings. Present stems belong to ten classes: four <b>thematic</b> classes ending in -a (1: bhū → bhava-; 4: div → dīvya-; 6: tud → tuda-; 10: cur → coraya-) and six <b>athematic</b> classes (2: ad; 3: hu; 5: su → suno-/sunu-; 7: rudh; 8: tan; 9: krī).</p>"),
            ("13", "Thematic Present Indicative: भू (bhū 'be, become')",
             '<div class="table-wrap"><table><tr><th>Person</th><th>Singular</th><th>Dual</th><th>Plural</th></tr>'
             "<tr><td>1st</td><td>भवामि (bhavāmi)</td><td>भवावः (bhavāvaḥ)</td><td>भवामः (bhavāmaḥ)</td></tr>"
             "<tr><td>2nd</td><td>भवसि (bhavasi)</td><td>भवथः (bhavathaḥ)</td><td>भवथ (bhavatha)</td></tr>"
             "<tr><td>3rd</td><td>भवति (bhavati)</td><td>भवतः (bhavataḥ)</td><td>भवन्ति (bhavanti)</td></tr></table></div>"
             "<p>Imperfect prefixes the augment <b>अ-</b> (a-): अभवम्, अभवः, अभवत्, अभवन्. Future adds <b>-sya-/-iṣya-</b>: भविष्यति (bhaviṣyati 'will be'). Optative adds <b>-ī-/-e-</b>: भवेत् (bhavet 'may/should be').</p>"),
            ("14", "Perfect, Aorist & Non-Finite Forms",
             "<p>The <b>Perfect</b> (<i>liṭ</i>) normally reduplicates the root (कृ → चकार <i>cakāra</i> 'did', गम् → जगाम <i>jagāma</i> 'went'). Essential non-finite forms dominate classical prose and epic verse:</p>"
             "<ul><li><b>Past Passive Participle (-ta / -na):</b> कृत (kṛta 'done'), गत (gata 'gone'), उक्त (ukta 'spoken').</li>"
             "<li><b>Gerund / Absolutive (-tvā / -ya):</b> कृत्वा (kṛtvā 'having done'), आगत्य (āgatya 'having come').</li>"
             "<li><b>Infinitive (-tum):</b> कर्तुम् (kartum 'to do'), गन्तुम् (gantum 'to go').</li>"
             "<li><b>Gerundive (-tavya / -anīya / -ya):</b> कर्तव्य (kartavya 'to be done, duty').</li></ul>"),
        ],
    ),
    (
        "VI. Compounds (Samāsa) & Syntax",
        [
            ("15", "The Four Major Compound Types",
             "<p>Classical Sanskrit relies heavily on nominal compounds (<i>samāsa</i>), where only the final member takes case endings:</p>"
             "<ul><li><b>Dvandva (copulative):</b> रामलक्ष्मणौ (Rāma and Lakṣmaṇa), सुखदुःखे (pleasure and pain).</li>"
             "<li><b>Tatpuruṣa (determinative):</b> राजपुत्रः (king's son), धर्मक्षेत्रम् (field of dharma).</li>"
             "<li><b>Karmadhāraya (descriptive Tatpuruṣa):</b> महाभारतम् (Great Bhārata), नीलोत्पलम् (blue lotus).</li>"
             "<li><b>Bahuvrīhi (possessive exocentric):</b> महाबाहुः (mighty-armed one), पीताम्बरः (wearing yellow garments).</li></ul>"),
            ("16", "Core Syntax Notes: Locative Absolute & Iti",
             "<p><b>Locative Absolute:</b> A noun and participle both in the locative express a circumstantial clause ('when/while/although X'): <i>सूर्ये अस्तं गते</i> ('when the sun had set').</p>"
             "<p><b>Quotation particle इति (iti):</b> Marks the close of direct speech, thought, or motive without requiring quotation marks.</p>"),
        ],
    ),
]


def build_sanskrit_grammar() -> tuple[pathlib.Path, int, int]:
    chapters: list[EpubChapter] = []
    toc: list[TocNode] = []
    sections_index: dict[str, str] = {}

    for idx, (ch_title, secs) in enumerate(SANSKRIT_GRAMMAR_CHAPTERS, start=1):
        fname = f"ch{idx:03d}.xhtml"
        parts = [f'<h1 id="b{idx}">{escape(ch_title)}</h1>']
        children: list[TocNode] = []
        for sec_num, sec_title, sec_html in secs:
            sid = f"s{sec_num}"
            parts.append(f'<h2 id="{sid}"><span class="sec-num">§{escape(sec_num)}</span> {escape(sec_title)}</h2>')
            parts.append(sec_html)
            sections_index[sec_num] = f"text/{fname}#{sid}"
            children.append(TocNode(label=f"§{sec_num} {sec_title}", href=f"text/{fname}#{sid}"))
        chapters.append(EpubChapter(filename=fname, title=ch_title, body_xhtml="\n".join(parts), lang="en"))
        toc.append(TocNode(label=ch_title, href=f"text/{fname}#b{idx}", children=children))

    out_path = SANSKRIT_DIST / "sanskrit_grammar.epub"
    sec_bytes = (json.dumps(sections_index, indent=2, ensure_ascii=False) + "\n").encode("utf-8")
    write_epub(
        out_path,
        EpubMetadata(
            identifier="urn:classicsreader:sanskrit:grammar:en",
            title="Sanskrit Reference Grammar",
            author="After William Dwight Whitney",
            language="en",
            rights="Public Domain (after W. D. Whitney, A Sanskrit Grammar, 1889)",
        ),
        chapters,
        toc,
        extra_files={"sections.json": (sec_bytes, "application/json")},
    )
    print(f"GRAM   sanskrit_grammar.epub ({out_path.stat().st_size/1024:.1f} KB | {len(chapters)} chapters | {len(sections_index)} sections)")
    return out_path, len(chapters), len(sections_index)


def _sha256(path: pathlib.Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def main() -> int:
    SANSKRIT_DIST.mkdir(parents=True, exist_ok=True)
    dict_gz, n_entries, n_prefix, raw_b = build_macdonell_dictionary()
    g_path, n_ch, n_sec = build_sanskrit_grammar()

    built_books = [
        (
            "BhagavadGita", "poem", "भगवद्गीता", "व्यासः", "The Bhagavad Gītā", "Vyāsa",
            "gita/gita", "Swami Sivananda", "work_default_1.webp",
            "The 700-verse philosophical dialogue from the Mahābhārata between Prince Arjuna and Kṛṣṇa on dharma, action, devotion, and liberation.",
            *build_bhagavad_gita(),
        ),
        (
            "RamayanaBala", "poem", "रामायणम् — बालकाण्डम्", "वाल्मीकिः", "Rāmāyaṇa: Bālakāṇḍa", "Vālmīki",
            "DharmicData", "Traditional English", "work_default_2.webp",
            "Book 1 of Vālmīki's Rāmāyaṇa narrating the birth and youth of Rāma, Viśvāmitra's quest, and Rāma's marriage to Sītā.",
            *build_ramayana_kanda("RamayanaBala", "ramayana_1_balakanda.json", "रामायणम् — बालकाण्डम्", "Rāmāyaṇa: Bālakāṇḍa (Book 1)", "work_default_2.webp"),
        ),
        (
            "RamayanaAranya", "poem", "रामायणम् — अरण्यकाण्डम्", "वाल्मीकिः", "Rāmāyaṇa: Araṇyakāṇḍa", "Vālmīki",
            "DharmicData", "Traditional English", "work_default_3.webp",
            "Book 3 of Vālmīki's Rāmāyaṇa chronicling the forest exile of Rāma, Sītā, and Lakṣmaṇa and the abduction of Sītā by Rāvaṇa.",
            *build_ramayana_kanda("RamayanaAranya", "ramayana_3_aranyakanda.json", "रामायणम् — अरण्यकाण्डम्", "Rāmāyaṇa: Araṇyakāṇḍa (Book 3)", "work_default_3.webp"),
        ),
        (
            "RamayanaSundara", "poem", "रामायणम् — सुन्दरकाण्डम्", "वाल्मीकिः", "Rāmāyaṇa: Sundarakāṇḍa", "Vālmīki",
            "DharmicData", "Traditional English", "work_default_1.webp",
            "Book 5 of Vālmīki's Rāmāyaṇa following Hanumān's leap across the ocean to Laṅkā in search of Sītā.",
            *build_ramayana_kanda("RamayanaSundara", "ramayana_5_sundarakanda.json", "रामायणम् — सुन्दरकाण्डम्", "Rāmāyaṇa: Sundarakāṇḍa (Book 5)", "work_default_1.webp"),
        ),
    ]

    works_json = []
    for wid, wtype, title, author, etitle, eauthor, editor, translator, cover, desc, sa_ep, en_ep in built_books:
        for ep in (sa_ep, en_ep):
            errs = validate_epub(ep)
            if errs:
                raise RuntimeError(f"Validation failed for {ep}: {errs}")
        works_json.append(
            {
                "id": wid,
                "version": 1,
                "bundled": True,
                "workType": wtype,
                "title": title,
                "author": author,
                "englishTitle": etitle,
                "englishAuthor": eauthor,
                "editor": editor,
                "translator": translator,
                "cover": cover,
                "sourceLang": "sa",
                "description": desc,
                "original": {"file": f"books/{sa_ep.name}", "sizeBytes": sa_ep.stat().st_size, "sha256": _sha256(sa_ep)},
                "translation": {"file": f"books/{en_ep.name}", "sizeBytes": en_ep.stat().st_size, "sha256": _sha256(en_ep)},
            }
        )

    g_errs = validate_epub(g_path)
    if g_errs:
        raise RuntimeError(f"Grammar validation failed: {g_errs}")

    catalog = {
        "catalogVersion": 1,
        "app": "sanskrit",
        "baseUrl": "https://github.com/telpirion/ClassicsReaderAndroid/releases/download/catalog-v1",
        "flatAssets": True,
        "works": works_json,
        "grammar": {
            "file": g_path.name,
            "sizeBytes": g_path.stat().st_size,
            "sha256": _sha256(g_path),
            "chapters": n_ch,
            "indexedSections": n_sec,
        },
        "dictionary": {
            "file": dict_gz.name,
            "sizeBytes": dict_gz.stat().st_size,
            "sha256": _sha256(dict_gz),
            "uncompressedBytes": raw_b,
            "entryCount": n_entries,
            "prefixCount": n_prefix,
        },
    }
    cat_path = SANSKRIT_DIST / "catalog.json"
    cat_path.write_text(json.dumps(catalog, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    # Sync built bundled assets directly into sanskritreader/compose/src/main/assets/
    (SANSKRIT_ASSETS / "books").mkdir(parents=True, exist_ok=True)
    shutil.copy2(dict_gz, SANSKRIT_ASSETS / dict_gz.name)
    shutil.copy2(g_path, SANSKRIT_ASSETS / g_path.name)
    shutil.copy2(cat_path, SANSKRIT_ASSETS / "catalog.json")
    for row in built_books:
        shutil.copy2(row[-2], SANSKRIT_ASSETS / "books" / row[-2].name)
        shutil.copy2(row[-1], SANSKRIT_ASSETS / "books" / row[-1].name)

    print(f"OK     Sanskrit assets synced to {SANSKRIT_ASSETS}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
