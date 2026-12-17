#!/usr/bin/env python3
"""Build compact, pre-indexed, API-24-compatible SQLite dictionaries (.db.gz).

Outputs:
- ``dist/latin/lewis.db.gz`` from ``latinreader/src/main/res/raw/lewis.xml``
- ``dist/greek/ml.db.gz`` from ``greekreader/src/main/res/raw/ml.xml``

All Beta Code inside ``lang="greek"`` spans (``orth``, ``foreign``, ``note``, ``ref``,
``head``) is converted to 1-to-1 precomposed UTF-8 NFC in both ``ml.xml`` and ``lewis.xml``.
"""

from __future__ import annotations

import gzip
import pathlib
import re
import sqlite3
import tempfile
import xml.etree.ElementTree as ET
from collections import OrderedDict
from html import escape

from beta_code import beta_code_to_nfc, compute_prefix3, normalize_headword, to_nfc
from works_catalog import DIST_DIR, GREEK_RAW, LATIN_RAW

SCHEMA_VERSION = "1"
WS_RE = re.compile(r"\s+")
ASCII_LETTER_RE = re.compile(r"[A-Za-z]")
TRAILING_NUM_RE = re.compile(r"(\d+)$")

SCHEMA_SQL = """
CREATE TABLE metadata (
    key TEXT PRIMARY KEY,
    value TEXT NOT NULL
);

CREATE TABLE entries (
    id INTEGER PRIMARY KEY,
    sort_order INTEGER NOT NULL UNIQUE,
    entry_key TEXT NOT NULL,
    headword TEXT NOT NULL,
    headword_normalized TEXT NOT NULL,
    betacode TEXT,
    prefix3 TEXT NOT NULL,
    body_html TEXT NOT NULL
);

CREATE TABLE toc_prefix (
    letter TEXT NOT NULL,
    prefix3 TEXT PRIMARY KEY,
    first_sort_order INTEGER NOT NULL,
    entry_count INTEGER NOT NULL
);

CREATE INDEX idx_entries_norm ON entries(headword_normalized COLLATE BINARY);
CREATE INDEX idx_entries_betacode ON entries(betacode COLLATE BINARY);
CREATE INDEX idx_entries_prefix3 ON entries(prefix3 COLLATE BINARY, sort_order);
CREATE INDEX idx_entries_key ON entries(entry_key);
CREATE INDEX idx_toc_letter ON toc_prefix(letter, first_sort_order);
"""


def _local(tag: str) -> str:
    return tag.rsplit("}", 1)[-1]


def _lang_is_greek(elem: ET.Element) -> bool | None:
    """Return explicit Greek flag when ``lang`` is set, or ``None`` to inherit."""
    lang = (
        elem.attrib.get("lang")
        or elem.attrib.get("{http://www.w3.org/XML/1998/namespace}lang")
        or ""
    ).lower()
    if not lang:
        return None
    return lang in ("greek", "grc")


# Exact 1-of-1 upstream Perseus OCR/markup typos in ml.xml (verified unique in the corpus).
ML_XML_EXACT_FIXES: tuple[tuple[str, str], ...] = (
    ('<foreign lang="greek">\\s\\#</foreign>', '<foreign lang="greek">\u03db\u02b9</foreign>'),  # stigma ϛʹ (6)
    ('<foreign lang="greek">k41</foreign>', '<foreign lang="greek">\u03ba\u02b9</foreign>'),  # κʹ (20)
    ('<foreign lang="greek">k\\\\, \\\\</foreign>', '<foreign lang="greek">\u0375\u03ba</foreign>'),  # ͵κ (20,000)
    ('<foreign lang="greek">2m</foreign>', '<foreign lang="greek">\u0375\u03bc</foreign>'),  # ͵μ (40,000)
    ('<foreign lang="greek">p41</foreign>', '<foreign lang="greek">\u03c0\u02b9</foreign>'),  # πʹ (80)
    ('<foreign lang="greek">\\\\, \\\\p</foreign>', '<foreign lang="greek">\u0375\u03c0</foreign>'),  # ͵π (80,000)
    ('[\\h\\ \\v\\ \\h\\]', '[\u2014 \u23d1 \u2014]'),  # Cretic meter
    ('sampi=, \\\\y\\\\,', 'sampi=, \u03e1,'),  # sampi ϡ (900)
    (
        '<foreign lang="greek">c. tw=| e)/rgw| \\66\\to</foreign>',
        'c. <foreign lang="greek">tw=| e)/rgw|</foreign>, to',
    ),
    ('<foreign lang="greek">e</foreign>#', '<foreign lang="greek">e#</foreign>'),  # εʹ (5)
    ('#22<foreign lang="greek">e</foreign>', '<foreign lang="greek">#22e</foreign>'),  # ͵ε (5,000)
    ('(#4)', '(\u03df)'),  # koppa ϟ (90)
    ('>#an embassage', '>an embassage'),
    ('</usg>\\:tPass.', '</usg>: Pass.'),
    ('generally, \\6tto go to work', 'generally, to go to work'),
)
LEMBUF_FOREIGN_RE = re.compile(
    r'failing on lembuf \[\]</foreign>\s*</note>\s*<note anchored="yes" type="alt" lang="greek">(/[^,\s<]+)(,)'
)
LEMBUF_PLAIN_RE = re.compile(
    r'failing on lembuf \[\]\s*</note>\s*<note anchored="yes" type="alt" lang="greek">'
)
LEMBUF_ORPHAN_RE = re.compile(r'<note anchored="yes" type="alt" lang="greek">[^<]*failing on lembuf \[\]</note>\s*')


def _patch_ml_xml_text(raw: str) -> str:
    """Repair known upstream Perseus ml.xml lexer splits and TLG markup glitches."""
    patched = LEMBUF_FOREIGN_RE.sub(r"\1</foreign>\2", raw)
    patched = LEMBUF_PLAIN_RE.sub("", patched)
    patched = LEMBUF_ORPHAN_RE.sub("", patched)
    for old, new in ML_XML_EXACT_FIXES:
        patched = patched.replace(old, new)
    return patched


def _convert_text(text: str, *, is_greek: bool) -> str:
    if is_greek and ASCII_LETTER_RE.search(text):
        return beta_code_to_nfc(text)
    return to_nfc(text)


def _render_entry_html(elem: ET.Element, out: list[str], *, in_greek: bool = False) -> None:
    if elem.text:
        out.append(escape(_convert_text(elem.text, is_greek=in_greek)))
    for child in elem:
        tag = _local(child.tag)
        explicit_greek = _lang_is_greek(child)
        cg = in_greek if explicit_greek is None else explicit_greek
        if tag == "orth":
            out.append('<b class="orth">')
            _render_entry_html(child, out, in_greek=cg)
            out.append("</b>")
        elif tag in ("tr", "trans"):
            if tag == "tr":
                out.append('<span class="tr">')
                _render_entry_html(child, out, in_greek=cg)
                out.append("</span>")
            else:
                _render_entry_html(child, out, in_greek=cg)
        elif tag in ("emph", "itype", "pos", "gen"):
            out.append("<i>")
            _render_entry_html(child, out, in_greek=cg)
            out.append("</i>")
        elif tag == "usg":
            out.append('<span class="usg">')
            _render_entry_html(child, out, in_greek=cg)
            out.append("</span>")
        elif tag == "foreign":
            if cg:
                out.append('<span class="grc">')
                _render_entry_html(child, out, in_greek=True)
                out.append("</span>")
            else:
                out.append("<i>")
                _render_entry_html(child, out, in_greek=False)
                out.append("</i>")
        elif tag == "sense":
            n = child.attrib.get("n", "").strip()
            out.append('<div class="sense">')
            if n and n != "0":
                out.append(f'<b class="sn">{escape(n)}.</b> ')
            _render_entry_html(child, out, in_greek=cg)
            out.append("</div>")
        elif tag == "note":
            note_txt = "".join(child.itertext()).strip()
            if note_txt.startswith(("#skipped", "#skirred")):
                pass
            else:
                out.append(" ")
                _render_entry_html(child, out, in_greek=cg)
                out.append(" ")
        elif tag == "etym":
            out.append(' <span class="etym">')
            _render_entry_html(child, out, in_greek=cg)
            out.append("</span> ")
        else:
            _render_entry_html(child, out, in_greek=cg)

        if child.tail:
            out.append(escape(_convert_text(child.tail, is_greek=in_greek)))


def _extract_headword(entry_el: ET.Element, entry_key: str, *, is_greek: bool) -> str:
    orth = next((e for e in entry_el.iter() if _local(e.tag) == "orth"), None)
    raw = ""
    if orth is not None:
        raw = WS_RE.sub(" ", "".join(orth.itertext())).strip()
    if not raw:
        raw = entry_key.strip()
    if is_greek:
        return beta_code_to_nfc(raw) if ASCII_LETTER_RE.search(raw) else to_nfc(raw)
    return to_nfc(raw)


def build_dictionary_db(
    xml_path: pathlib.Path,
    output_gz: pathlib.Path,
    *,
    is_greek: bool,
    title: str,
    author: str,
) -> tuple[pathlib.Path, int, int, int]:
    """Return ``(output_gz, entry_count, prefix_count, uncompressed_bytes)``."""
    raw_xml = xml_path.read_text(encoding="utf-8")
    if is_greek:
        raw_xml = _patch_ml_xml_text(raw_xml)
    root = ET.fromstring(raw_xml.encode("utf-8"))
    rows: list[tuple[str, int, int, str, str, str | None, str]] = []

    for xml_idx, elem in enumerate(root.iter()):
        if _local(elem.tag) != "entry":
            continue
        entry_key = elem.attrib.get("key", "").strip()
        if not entry_key:
            continue
        headword = _extract_headword(elem, entry_key, is_greek=is_greek)
        # Prefer key-derived normalized string for Greek so punctuation/gender articles in <orth> don't shift sort.
        key_for_norm = beta_code_to_nfc(entry_key) if is_greek else entry_key
        norm = normalize_headword(key_for_norm, is_greek=is_greek)
        if not norm:
            norm = normalize_headword(headword, is_greek=is_greek)
        if not norm:
            norm = entry_key.lower()

        hom_match = TRAILING_NUM_RE.search(entry_key)
        hom_num = int(hom_match.group(1)) if hom_match else 0

        betacode: str | None = None
        if is_greek:
            bc_letters = "".join(c for c in entry_key.lower() if c.isalpha())
            betacode = bc_letters or entry_key.lower()

        html_parts: list[str] = []
        _render_entry_html(elem, html_parts, in_greek=False)
        body_html = WS_RE.sub(" ", "".join(html_parts)).strip()
        rows.append((norm, hom_num, xml_idx, entry_key, headword, betacode, body_html))

    rows.sort(key=lambda r: (r[0], r[1], r[2]))

    output_gz.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as td:
        db_path = pathlib.Path(td) / "dict.db"
        conn = sqlite3.connect(db_path)
        try:
            conn.executescript(SCHEMA_SQL)
            entry_inserts: list[tuple[int, str, str, str, str | None, str, str]] = []
            toc_map: OrderedDict[str, list] = OrderedDict()

            for sort_order, (norm, _hom, _idx, entry_key, headword, betacode, body_html) in enumerate(rows):
                letter, prefix3 = compute_prefix3(norm)
                entry_inserts.append((sort_order, entry_key, headword, norm, betacode, prefix3, body_html))
                if prefix3 not in toc_map:
                    toc_map[prefix3] = [letter, prefix3, sort_order, 1]
                else:
                    toc_map[prefix3][3] += 1

            conn.executemany(
                "INSERT INTO entries(sort_order, entry_key, headword, headword_normalized, betacode, prefix3, body_html) "
                "VALUES (?, ?, ?, ?, ?, ?, ?)",
                entry_inserts,
            )
            conn.executemany(
                "INSERT INTO toc_prefix(letter, prefix3, first_sort_order, entry_count) VALUES (?, ?, ?, ?)",
                [tuple(v) for v in toc_map.values()],
            )
            conn.executemany(
                "INSERT INTO metadata(key, value) VALUES (?, ?)",
                [
                    ("schema_version", SCHEMA_VERSION),
                    ("title", title),
                    ("author", author),
                    ("language", "grc" if is_greek else "la"),
                    ("entry_count", str(len(entry_inserts))),
                    ("prefix_count", str(len(toc_map))),
                ],
            )
            conn.commit()
            conn.execute("ANALYZE")
            conn.execute("VACUUM")
        finally:
            conn.close()

        raw_bytes = db_path.read_bytes()
        with output_gz.open("wb") as fh:
            with gzip.GzipFile(filename="", mode="wb", fileobj=fh, compresslevel=9, mtime=0) as gz:
                gz.write(raw_bytes)

    return (output_gz, len(rows), len(toc_map), len(raw_bytes))


def build_all_dictionaries() -> dict[str, tuple[pathlib.Path, int, int, int]]:
    out: dict[str, tuple[pathlib.Path, int, int, int]] = {}
    for app, xml_path, fname, is_greek, title, author in [
        ("latin", LATIN_RAW / "lewis.xml", "lewis.db.gz", False, "An Elementary Latin Dictionary", "Charlton T. Lewis"),
        ("greek", GREEK_RAW / "ml.xml", "ml.db.gz", True, "An Intermediate Greek-English Lexicon", "Liddell and Scott"),
    ]:
        gz, n_entries, n_prefix, raw_b = build_dictionary_db(
            xml_path, DIST_DIR / app / fname, is_greek=is_greek, title=title, author=author,
        )
        print(
            f"DICT   {fname:14s} {gz.stat().st_size/1e6:5.2f} MB gz "
            f"({raw_b/1e6:5.2f} MB raw) | {n_entries:5d} entries | {n_prefix:4d} 3-letter prefixes"
        )
        out[app] = (gz, n_entries, n_prefix, raw_b)
    return out


if __name__ == "__main__":
    build_all_dictionaries()
