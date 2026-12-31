#!/usr/bin/env python3
"""Build Hittite Reader EPUB 3.3 books (Unicode Cuneiform + transliteration/English), Kaikki SQLite lexicon, and grammar."""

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
import xml.etree.ElementTree as ET
from html import escape

from epub_writer import EpubChapter, EpubMetadata, TocNode, write_epub
from validate_outputs import validate_epub
from works_catalog import CORE_DRAWABLE, DIST_DIR, REPO_ROOT, SOURCES_DIR

HITTITE_SRC = SOURCES_DIR / "hittite"
HITTITE_DIST = DIST_DIR / "hittite"
HITTITE_ASSETS = REPO_ROOT / "hittitereader/compose/src/main/assets"
HITTITE_FONT_RES = REPO_ROOT / "hittitereader/src/main/res/font/noto_sans_cuneiform.ttf"
CUNEIFORM_FONT = HITTITE_SRC / "NotoSansCuneiform-Regular.ttf"

WS_RE = re.compile(r"\s+")
CUNEI_RE = re.compile(r"[\U00012000-\U0001254F]+")


def extract_cuneiform(text: str) -> str:
    return "".join(ch for ch in text if 0x12000 <= ord(ch) <= 0x1254F)


def normalize_translit_ascii(text: str) -> str:
    decomposed = unicodedata.normalize("NFD", text)
    return "".join(ch.lower() for ch in decomposed if unicodedata.category(ch) != "Mn" and "a" <= ch.lower() <= "z")


# --- Kaikki Wiktionary Hittite JSONL (CC BY-SA 4.0) -> SQLite .db.gz ---

def build_hittite_dictionary() -> tuple[pathlib.Path, int, int, int]:
    jsonl_path = HITTITE_SRC / "kaikki_hittite.jsonl"
    out_gz = HITTITE_DIST / "hittite.db.gz"
    out_gz.parent.mkdir(parents=True, exist_ok=True)

    # First pass: collect romanization -> cuneiform links and primary cuneiform entries.
    grouped: dict[str, dict] = {}
    for ln in jsonl_path.read_text(encoding="utf-8", errors="replace").splitlines():
        if not ln.strip():
            continue
        obj = json.loads(ln)
        word = obj.get("word", "").strip()
        cunei = extract_cuneiform(word)
        if not cunei:
            continue

        pos = obj.get("pos", "").strip()
        romans: list[str] = []
        for f in obj.get("forms", []):
            tags = f.get("tags", [])
            form = (f.get("form") or "").strip()
            if form and ("romanization" in tags or "transliteration" in tags):
                if form not in romans:
                    romans.append(form)
        glosses: list[str] = []
        for sense in obj.get("senses", []):
            for g in sense.get("glosses", []):
                g_clean = WS_RE.sub(" ", g).strip()
                if g_clean and g_clean not in glosses:
                    glosses.append(g_clean)
        etym = WS_RE.sub(" ", (obj.get("etymology_text") or "")).strip()

        rec = grouped.setdefault(
            cunei,
            {"headword": cunei, "romans": [], "senses": [], "etym": ""},
        )
        for r in romans:
            if r not in rec["romans"]:
                rec["romans"].append(r)
        if glosses:
            rec["senses"].append((pos, glosses))
        if etym and not rec["etym"]:
            rec["etym"] = etym

    # Build clean sorted rows: (entry_key, headword_cunei, norm_cunei, translit_ascii, body_html)
    entries: list[tuple[str, str, str, str, str]] = []
    for cunei, rec in grouped.items():
        if not rec["senses"] and not rec["romans"]:
            continue
        primary_roman = rec["romans"][0] if rec["romans"] else ""
        ascii_key = normalize_translit_ascii(primary_roman) if primary_roman else ""
        roman_label = ", ".join(rec["romans"][:4])
        parts = [f'<div class="headword">{escape(cunei)}']
        if roman_label:
            parts[0] += f' <span class="gloss">({escape(roman_label)})</span>'
        parts[0] += "</div>"
        for pos, glosses in rec["senses"]:
            pos_tag = f"<i>{escape(pos)}</i> — " if pos else ""
            parts.append(f"<p>{pos_tag}{escape('; '.join(glosses[:6]))}</p>")
        if rec["etym"]:
            parts.append(f'<p class="note"><i>Etymology:</i> {escape(rec["etym"])}</p>')
        body_html = unicodedata.normalize("NFC", "".join(parts))
        entries.append((f"hit:{cunei}", cunei, cunei, ascii_key, body_html))

    # Sort deterministically by transliteration ASCII (when present) then cuneiform code points.
    entries.sort(key=lambda r: (r[3] == "", r[3], r[2]))

    with tempfile.TemporaryDirectory() as td:
        db_path = pathlib.Path(td) / "hittite.db"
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
            for idx, (entry_key, cunei, norm_cunei, ascii_key, body_html) in enumerate(entries):
                # Group TOC cleanly by initial transliteration letter when known, else initial cuneiform sign.
                if ascii_key:
                    letter = ascii_key[0].upper()
                    prefix3 = ascii_key[:3]
                else:
                    letter = norm_cunei[0]
                    prefix3 = norm_cunei[:2]
                if prefix3 not in prefix_stats:
                    prefix_stats[prefix3] = [letter, idx, 0]
                prefix_stats[prefix3][2] += 1
                rows.append((idx + 1, idx, entry_key, cunei, norm_cunei, ascii_key or None, prefix3, body_html))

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
                    ("title", "Hittite–English Cuneiform Lexicon"),
                    ("author", "Wiktionary / Kaikki.org Contributors (CC BY-SA 4.0)"),
                    ("language", "hit"),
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

    print(f"DICT   hittite.db.gz ({out_gz.stat().st_size/1024:.1f} KB gz / {raw_bytes/1024:.1f} KB raw | {len(entries)} entries | {len(prefix_stats)} prefixes)")
    return out_gz, len(entries), len(prefix_stats), raw_bytes


# --- TLHdig XML (CC BY 4.0) -> Paired Unicode Cuneiform & Transliteration/Gloss EPUBs ---

def _local(tag: str) -> str:
    return tag.rsplit("}", 1)[-1]


def _extract_mrp_gloss(w_el: ET.Element) -> str:
    """Extract concise lexical gloss from TLHdig's mrp1 attribute (format: lemma@gloss@morph)."""
    mrp = w_el.attrib.get("mrp1") or w_el.attrib.get("mrp0") or ""
    parts = mrp.split("@")
    if len(parts) >= 2:
        gloss = parts[1].strip()
        if gloss and gloss not in ("?", ""):
            return gloss
    return ""


def _parse_tlhdig_paragraphs(xml_path: pathlib.Path) -> list[list[tuple[str, str, str, list[str]]]]:
    """Return paragraphs -> list of (line_nr, cuneiform_str, translit_str, word_glosses)."""
    root = ET.parse(xml_path).getroot()
    text_el = next((e for e in root.iter() if _local(e.tag) == "text"), root)

    paragraphs: list[list[tuple[str, str, str, list[str]]]] = []
    cur_para: list[tuple[str, str, str, list[str]]] = []
    cur_lnr = ""
    cur_cu = ""
    cur_words: list[str] = []
    cur_glosses: list[str] = []

    def flush_line() -> None:
        nonlocal cur_lnr, cur_cu, cur_words, cur_glosses
        if cur_cu or cur_words:
            # Replace TLHdig damage filler characters with scholarly ellipsis brackets cleanly.
            clean_cu = re.sub(r"[▒°?]+", " […] ", cur_cu).strip()
            clean_cu = WS_RE.sub(" ", clean_cu)
            translit = " ".join(cur_words).strip()
            if clean_cu and any(0x12000 <= ord(c) <= 0x1254F for c in clean_cu):
                cur_para.append((cur_lnr, clean_cu, translit, list(cur_glosses)))
        cur_lnr = ""
        cur_cu = ""
        cur_words = []
        cur_glosses = []

    def flush_para() -> None:
        flush_line()
        if cur_para:
            paragraphs.append(list(cur_para))
            cur_para.clear()

    for elem in text_el.iter():
        tag = _local(elem.tag)
        if tag == "lb":
            flush_line()
            cur_lnr = elem.attrib.get("lnr", "").strip()
            cur_cu = elem.attrib.get("cu", "").strip()
        elif tag == "parsep":
            flush_para()
        elif tag == "w":
            raw_w = WS_RE.sub("", "".join(elem.itertext())).strip()
            trans = elem.attrib.get("trans", "").strip() or raw_w
            if trans:
                cur_words.append(trans)
            gloss = _extract_mrp_gloss(elem)
            if gloss and trans:
                cur_glosses.append(f"{trans} ({gloss})")

    flush_para()
    return paragraphs


HITTITE_WORKS: list[dict] = [
    {
        "id": "Anitta",
        "xml": "cth1_anitta.xml",
        "title": "𒁹𒀀𒉌𒀉𒋫 (Anitta Text, CTH 1)",
        "author": "Anitta, King of Kuššara",
        "english_title": "The Proclamation of Anitta (CTH 1)",
        "english_author": "Anitta of Kuššara",
        "tablet": "KBo 3.22 (Old Hittite)",
        "cover": "work_default_1.webp",
        "description": (
            "The oldest known prose text in any Indo-European language (c. 17th century BCE). "
            "King Anitta recounts his father Pithana's conquest of Neša (Kaneš), his own campaigns "
            "across central Anatolia, and the cursing of Ḫattuša."
        ),
        "intro_en": (
            "CTH 1 (tablet KBo 3.22) is the earliest surviving Hittite royal inscription. Below, each "
            "section aligns line-by-line with the Unicode Cuneiform edition, providing the scholarly "
            "TLHdig transliteration and lexical word glosses."
        ),
    },
    {
        "id": "Telipinu",
        "xml": "cth19_telipinu.xml",
        "title": "𒁹𒋼𒇷𒁉𒉡 (Telipinu Proclamation, CTH 19)",
        "author": "Telipinu, Great King of Ḫatti",
        "english_title": "The Proclamation of Telipinu (CTH 19)",
        "english_author": "King Telipinu",
        "tablet": "KBo 3.67+",
        "cover": "work_default_2.webp",
        "description": (
            "A constitutional edict of Old Kingdom Ḫatti (c. 1525 BCE) surveying the reigns of Labarna, "
            "Ḫattušili I, and Muršili I before establishing strict legal rules of royal succession."
        ),
        "intro_en": (
            "CTH 19 (tablet KBo 3.67+) records King Telipinu's historical prologue and succession law. "
            "Each numbered section aligns directly with the cuneiform manuscript."
        ),
    },
    {
        "id": "HattusiliApology",
        "xml": "cth81_hattusili.xml",
        "title": "𒁹𒄩𒀜𒌅𒅆𒇷 (Apology of Ḫattušili III, CTH 81)",
        "author": "Ḫattušili III, Great King of Ḫatti",
        "english_title": "The Apology of Ḫattušili III (CTH 81)",
        "english_author": "Ḫattušili III",
        "tablet": "KUB 1.1+",
        "cover": "work_default_3.webp",
        "description": (
            "The autobiographical defense of Great King Ḫattušili III (c. 1265 BCE), crediting the "
            "goddess Šauška (Ištar) of Šamuḫa for his rise to the Hittite throne over his nephew Urḫi-Teššub."
        ),
        "intro_en": (
            "CTH 81 (tablet KUB 1.1+) is one of the finest literary autobiographies of the Late Bronze Age. "
            "Each section aligns directly with the cuneiform tablet."
        ),
    },
    {
        "id": "HittiteLaws",
        "xml": "cth291_laws.xml",
        "title": "𒋺𒆪 𒇽𒀸 (Hittite Laws, CTH 291)",
        "author": "Royal Chancery of Ḫattuša",
        "english_title": "The Hittite Laws — Tablet I (CTH 291)",
        "english_author": "Royal Chancery of Ḫattuša",
        "tablet": "KBo 22.62+ / KBo 6.2",
        "cover": "work_default_1.webp",
        "description": (
            "The great Old Hittite legal compilation ('If a man...'), covering homicide, assault, "
            "property restitution, marriage, and agricultural obligations with notably restorative penalties."
        ),
        "intro_en": (
            "CTH 291 (tablet KBo 22.62+) preserves the casuistic legal clauses ('If anyone...') of the "
            "Hittite kingdom, aligned clause-by-clause with the cuneiform edition."
        ),
    },
    {
        "id": "Illuyanka",
        "xml": "cth321_illuyanka.xml",
        "title": "𒈲𒅋𒇻𒅀𒀭𒅗 (Myth of Illuyanka, CTH 321)",
        "author": "Kella, Priest of the Storm God of Nerik",
        "english_title": "The Myth of Illuyanka (CTH 321)",
        "english_author": "Kella of Nerik",
        "tablet": "KBo 3.7",
        "cover": "work_default_2.webp",
        "description": (
            "Two versions of the Anatolian Purulli festival myth recounting the battle between the "
            "Storm God Tarḫunna and the primordial serpent Illuyanka."
        ),
        "intro_en": (
            "CTH 321 (tablet KBo 3.7) preserves the celebrated Storm God vs. Dragon myth recited at the "
            "Purulli New Year festival, aligned paragraph-by-paragraph with the cuneiform text."
        ),
    },
]


def build_hittite_book(spec: dict) -> tuple[pathlib.Path, pathlib.Path]:
    xml_path = HITTITE_SRC / spec["xml"]
    paragraphs = _parse_tlhdig_paragraphs(xml_path)
    if not paragraphs:
        raise RuntimeError(f"No cuneiform lines extracted from {xml_path}")

    # Group into readable tablet sections (~10 paragraphs per chapter for long tablets, or 1 chapter if <= 18).
    chunk_size = 18 if len(paragraphs) <= 18 else 12
    hit_chapters: list[EpubChapter] = []
    en_chapters: list[EpubChapter] = []
    hit_toc: list[TocNode] = []
    en_toc: list[TocNode] = []

    para_num = 0
    for ch_idx in range(0, len(paragraphs), chunk_size):
        chunk = paragraphs[ch_idx : ch_idx + chunk_size]
        c_no = (ch_idx // chunk_size) + 1
        start_p = para_num + 1
        end_p = para_num + len(chunk)
        label = f"{spec['tablet']} (§{start_p}–§{end_p})"
        fname = f"ch{c_no:03d}.xhtml"

        hit_parts = [f'<h1 id="b{c_no}">{escape(label)}</h1>']
        en_parts = [f'<h1 id="b{c_no}">{escape(label)}</h1>']
        if c_no == 1:
            en_parts.append(f'<p class="note"><em>{escape(spec["intro_en"])}</em></p>')

        for para in chunk:
            para_num += 1
            sid = f"b{c_no}-s{para_num}"
            hit_parts.append(f'<h2 id="{sid}">§{para_num}</h2>')
            en_parts.append(f'<h2 id="{sid}">§{para_num}</h2>')

            para_glosses: list[str] = []
            for l_idx, (lnr, cu_text, translit, glosses) in enumerate(para, start=1):
                lid = f"b{c_no}-s{para_num}-l{l_idx}"
                lnr_tag = f'<span class="line-num">{escape(lnr)}</span>' if lnr else ""
                hit_parts.append(f'<p class="line" id="{lid}">{lnr_tag}{escape(cu_text)}</p>')
                if translit:
                    en_parts.append(f'<p class="line" id="{lid}">{lnr_tag}<em>{escape(translit)}</em></p>')
                para_glosses.extend(glosses)

            if para_glosses:
                deduped = list(dict.fromkeys(para_glosses))[:18]
                en_parts.append(f'<p class="note"><b>Glosses:</b> {escape("; ".join(deduped))}</p>')

        hit_chapters.append(EpubChapter(filename=fname, title=label, body_xhtml="\n".join(hit_parts), lang="hit"))
        en_chapters.append(EpubChapter(filename=fname, title=label, body_xhtml="\n".join(en_parts), lang="en"))
        hit_toc.append(TocNode(label=label, href=f"text/{fname}#b{c_no}"))
        en_toc.append(TocNode(label=label, href=f"text/{fname}#b{c_no}"))

    books_dir = HITTITE_DIST / "books"
    fonts = [("NotoSansCuneiform", CUNEIFORM_FONT)]
    hit_out = write_epub(
        books_dir / f"{spec['id']}_hit.epub",
        EpubMetadata(
            identifier=f"urn:classicsreader:hittite:{spec['id']}:hit",
            title=spec["title"],
            author=spec["author"],
            language="hit",
            editor="Hethitologie-Portal Mainz / TLHdig",
            rights="CC BY 4.0 (TLHdig / Hethitologie-Portal Mainz; Noto Sans Cuneiform OFL-1.1)",
        ),
        hit_chapters,
        hit_toc,
        cover_path=CORE_DRAWABLE / spec["cover"],
        embed_fonts=fonts,
    )
    en_out = write_epub(
        books_dir / f"{spec['id']}_en.epub",
        EpubMetadata(
            identifier=f"urn:classicsreader:hittite:{spec['id']}:en",
            title=spec["english_title"],
            author=spec["english_author"],
            language="en",
            editor="Hethitologie-Portal Mainz / TLHdig",
            translator="Transliteration & Lexical Glosses",
            rights="CC BY 4.0 (TLHdig / Hethitologie-Portal Mainz)",
        ),
        en_chapters,
        en_toc,
        cover_path=CORE_DRAWABLE / spec["cover"],
    )
    print(f"EPUB   {spec['id']:16s} {hit_out.stat().st_size/1024:6.1f} KB (hit) | {en_out.stat().st_size/1024:6.1f} KB (en) | {para_num} §§")
    return hit_out, en_out


# --- Structured Hittite Reference Grammar with Embedded Unicode Cuneiform ---

HITTITE_GRAMMAR_CHAPTERS: list[tuple[str, list[tuple[str, str, str]]]] = [
    (
        "I. Hittite Cuneiform Writing System",
        [
            ("1", "Mixed Syllabic & Logographic Script",
             "<p>Hittite (<i>nešili</i>, 'in the language of Neša') is the oldest attested Indo-European language, written on clay tablets from c. 1650–1180 BCE in Mesopotamian cuneiform adapted from Old Babylonian scribal schools. A single sentence typically combines four sign classes:</p>"
             "<ul><li><b>Phonetic Syllabograms</b> (V, CV, VC, CVC): e.g. 𒉿𒀀𒋻 <i>wa-a-tar</i> ('water'), 𒉡 <i>nu</i> ('and/now').</li>"
             "<li><b>Sumerograms</b> (word signs read in Hittite): 𒈗 <i>LUGAL</i> (= <i>ḫaššuš</i>, 'king'), 𒌷 <i>URU</i> (= <i>ḫappiraš</i>, 'city'), 𒃻 <i>NINDA</i> ('bread').</li>"
             "<li><b>Akkadograms</b> (Akkadian words/prepositions): 𒀸 <i>INA</i> ('in/to'), 𒌝𒈠 <i>UM-MA</i> ('thus speaks'), 𒆠𒉈𒈠 <i>QÍ-BÍ-MA</i> ('speak!').</li>"
             "<li><b>Determinatives</b> (unpronounced semantic classifiers): 𒁹 (personal male name), 𒀭 <i>DINGIR</i> (deity), 𒌷 <i>URU</i> (city), 𒆳 <i>KUR</i> (land), 𒇽 <i>LÚ</i> (man/profession).</li></ul>"),
            ("2", "Core Hittite Cuneiform Syllabary",
             '<div class="table-wrap"><table><tr><th>Cuneiform</th><th>Value</th><th>Cuneiform</th><th>Value</th><th>Cuneiform</th><th>Value</th></tr>'
             "<tr><td>𒀀</td><td>a</td><td>𒂊</td><td>e</td><td>𒄿</td><td>i</td></tr>"
             "<tr><td>𒌋 / 𒌑</td><td>u / ú</td><td>𒁀</td><td>ba / pa</td><td>𒁕</td><td>da / ta</td></tr>"
             "<tr><td>𒄩</td><td>ḫa</td><td>𒅗</td><td>ka</td><td>𒆷</td><td>la</td></tr>"
             "<tr><td>𒈠</td><td>ma</td><td>𒈾</td><td>na</td><td>𒊏</td><td>ra</td></tr>"
             "<tr><td>𒊭</td><td>ša</td><td>𒋫</td><td>ta</td><td>𒉿</td><td>wa</td></tr>"
             "<tr><td>𒉡</td><td>nu</td><td>𒉌</td><td>ni</td><td>𒋾</td><td>ti</td></tr>"
             "<tr><td>𒍑</td><td>uš</td><td>𒀸</td><td>aš</td><td>𒀭</td><td>an / DINGIR</td></tr></table></div>"),
            ("3", "Sturtevant's Law & Plene Writing",
             "<p><b>Sturtevant's Law:</b> Hittite distinguishes inherited Indo-European voiceless stops from voiced/aspirated stops not by voicing choice of cuneiform sign, but by <b>geminate (double) writing</b> between vowels: voiceless stops are written double (𒀜𒋫𒀸 <i>at-ta-aš</i> 'father', 𒀀𒀊𒉺 <i>a-ap-pa</i> 'back'), while voiced stops are written single (𒉿𒀀𒋻 <i>wa-a-tar</i> 'water').</p>"
             "<p><b>Plene spelling:</b> An extra vowel sign (e.g. <i>wa-a-tar</i>, <i>ḫa-a-ra-aš</i>) marks vowel length or word accent.</p>"),
        ],
    ),
    (
        "II. Nominal Inflection",
        [
            ("4", "Gender, Number & Cases",
             "<p>Hittite preserves a two-gender system—<b>Common</b> (animate) and <b>Neuter</b> (inanimate)—two numbers (singular and plural), and eight cases: Nominative, Vocative, Accusative, Genitive, Dative-Locative, Allative (directional 'into/to', Old Hittite <i>-a</i>), Ablative (<i>-az</i>), and Instrumental (<i>-it</i>).</p>"),
            ("5", "Common a-Stem: 𒀜𒋫𒀸 attaš ('father')",
             '<div class="table-wrap"><table><tr><th>Case</th><th>Singular</th><th>Plural</th></tr>'
             "<tr><td>Nom.</td><td>𒀜𒋫𒀸 (attaš)</td><td>𒀜𒋾𒌍 (atteš)</td></tr>"
             "<tr><td>Acc.</td><td>𒀜𒋫𒀭 (attan)</td><td>𒀜𒋫𒍑 (attuš)</td></tr>"
             "<tr><td>Gen.</td><td>𒀜𒋫𒀸 (attaš)</td><td>𒀜𒋫𒀭 (attan)</td></tr>"
             "<tr><td>Dat.-Loc.</td><td>𒀜𒋾 (atti)</td><td>𒀜𒋫𒀸 (attaš)</td></tr>"
             "<tr><td>Abl.</td><td>𒀜𒋫𒊍 (attaz)</td><td>𒀜𒋫𒊍 (attaz)</td></tr></table></div>"),
            ("6", "Heteroclitic r/n-Stems: 𒉿𒀀𒋻 wātar ('water')",
             "<p>A hallmark of Indo-European antiquity in Hittite is the productive neuter <i>r/n</i>-stem declension, where Nominative/Accusative ends in <b>-r</b> and oblique cases shift to <b>-n-</b>: Nom./Acc. 𒉿𒀀𒋻 <i>wātar</i> ('water'), Gen. 𒌑𒄿𒋼𒈾𒀸 <i>witenaš</i>, Dat.-Loc. <i>witēni</i>, Abl. <i>witenaz</i>.</p>"),
        ],
    ),
    (
        "III. Pronouns & Wackernagel Enclitic Chains",
        [
            ("7", "Personal & Demonstrative Pronouns",
             '<div class="table-wrap"><table><tr><th>Case</th><th>1st Sg. ('"'"'I'"'"')</th><th>2nd Sg. ('"'"'you'"'"')</th><th>Demonstrative ('"'"'this'"'"')</th></tr>'
             "<tr><td>Nom.</td><td>𒌑𒊌 (ūk)</td><td>𒍣𒅅 (zik)</td><td>𒅗𒀀𒀸 (kāš c.) / 𒆠𒄿 (kī n.)</td></tr>"
             "<tr><td>Acc./Dat.</td><td>𒄠𒈬𒊌 (ammuk)</td><td>𒌅𒊌 (tuk)</td><td>𒆪𒌋𒌦 (kūn c.) / 𒆠𒄿 (kī n.)</td></tr>"
             "<tr><td>Gen.</td><td>𒄠𒈨𒂊𒂖 (ammēl)</td><td>𒌅𒂊𒂖 (tuēl)</td><td>𒆠𒂊𒂖 (kēl)</td></tr></table></div>"),
            ("8", "Sentence Connectives & Enclitic Chains",
             "<p>Nearly every Hittite main clause opens with a sentence connective—most famously 𒉡 <b>nu</b> ('and, now'), <i>ta</i>, or <i>šu</i>—followed immediately by a strict second-position (Wackernagel) enclitic chain:</p>"
             "<p><b>Connective + Quotative (-wa(r)-) + 3rd-person Pronoun (-aš/-an/-at/-e) + Reflexive (-za) + Local Particle (-kan / -šan / -apa)</b></p>"
             "<p>Example: 𒉡𒉿𒊏𒀭 <b>nu-wa-ra-an</b> ('and [quote] him/her') = <i>nu</i> + <i>-war-</i> + <i>-an</i>.</p>"),
        ],
    ),
    (
        "IV. The Hittite Verb",
        [
            ("9", "The Two Conjugations: mi- and ḫi-Verbs",
             "<p>Hittite verbs have two tenses (Present-Future and Preterite), two moods (Indicative and Imperative), two voices (Active and Mediopassive), and two active conjugations named after their 1st-person singular present endings: the <b>mi-conjugation</b> (e.g. 𒂊𒌍𒍣 <i>ēšzi</i> 'is', 𒆪𒂗𒍣 <i>kuenzi</i> 'strikes') and the <b>ḫi-conjugation</b> (e.g. 𒁕𒀀𒄿 <i>dāi</i> 'takes', 𒊭𒀝𒆠 <i>šakki</i> 'knows').</p>"),
            ("10", "Present & Preterite Active Endings",
             '<div class="table-wrap"><table><tr><th>Person</th><th>mi-Pres.</th><th>mi-Pret.</th><th>ḫi-Pres.</th><th>ḫi-Pret.</th></tr>'
             "<tr><td>1st Sg.</td><td>-mi</td><td>-un / -nun</td><td>-ḫi</td><td>-ḫun</td></tr>"
             "<tr><td>2nd Sg.</td><td>-ši</td><td>-š / -t</td><td>-ti</td><td>-ta / -šta</td></tr>"
             "<tr><td>3rd Sg.</td><td>-zi</td><td>-t / -ta</td><td>-i</td><td>-š / -šta</td></tr>"
             "<tr><td>1st Pl.</td><td>-weni</td><td>-wen</td><td>-weni</td><td>-wen</td></tr>"
             "<tr><td>2nd Pl.</td><td>-teni</td><td>-ten</td><td>-teni</td><td>-ten</td></tr>"
             "<tr><td>3rd Pl.</td><td>-anzi</td><td>-er</td><td>-anzi</td><td>-er</td></tr></table></div>"),
            ("11", "Word Order & Clause Syntax",
             "<p>Hittite is strictly <b>SOV (Subject–Object–Verb)</b> with postpositions and preposed genitives. Subordinate clauses (conditional <i>mān</i> / <i>takku</i> 'if', temporal <i>kuitman</i> 'while', relative <i>kuiš</i> 'who') precede the main clause, which is normally resumed by 𒉡 <i>nu</i>.</p>"),
        ],
    ),
]


def build_hittite_grammar() -> tuple[pathlib.Path, int, int]:
    chapters: list[EpubChapter] = []
    toc: list[TocNode] = []
    sections_index: dict[str, str] = {}

    for idx, (ch_title, secs) in enumerate(HITTITE_GRAMMAR_CHAPTERS, start=1):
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

    out_path = HITTITE_DIST / "hittite_grammar.epub"
    sec_bytes = (json.dumps(sections_index, indent=2, ensure_ascii=False) + "\n").encode("utf-8")
    write_epub(
        out_path,
        EpubMetadata(
            identifier="urn:classicsreader:hittite:grammar:en",
            title="Hittite Reference Grammar",
            author="Classics Reader Project",
            language="en",
            rights="CC BY-SA 4.0 (Noto Sans Cuneiform SIL OFL-1.1)",
        ),
        chapters,
        toc,
        extra_files={"sections.json": (sec_bytes, "application/json")},
        embed_fonts=[("NotoSansCuneiform", CUNEIFORM_FONT)],
    )
    print(f"GRAM   hittite_grammar.epub ({out_path.stat().st_size/1024:.1f} KB | {len(chapters)} chapters | {len(sections_index)} sections)")
    return out_path, len(chapters), len(sections_index)


def _sha256(path: pathlib.Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def main() -> int:
    HITTITE_DIST.mkdir(parents=True, exist_ok=True)
    dict_gz, n_entries, n_prefix, raw_b = build_hittite_dictionary()
    g_path, n_ch, n_sec = build_hittite_grammar()

    works_json = []
    built_pairs: list[tuple[pathlib.Path, pathlib.Path]] = []
    for spec in HITTITE_WORKS:
        hit_ep, en_ep = build_hittite_book(spec)
        for ep in (hit_ep, en_ep):
            errs = validate_epub(ep)
            if errs:
                raise RuntimeError(f"Validation failed for {ep}: {errs}")
        built_pairs.append((hit_ep, en_ep))
        works_json.append(
            {
                "id": spec["id"],
                "version": 1,
                "bundled": True,
                "workType": "prose",
                "title": spec["title"],
                "author": spec["author"],
                "englishTitle": spec["english_title"],
                "englishAuthor": spec["english_author"],
                "editor": "Hethitologie-Portal Mainz / TLHdig",
                "translator": "Transliteration & Lexical Glosses",
                "cover": spec["cover"],
                "sourceLang": "hit",
                "description": spec["description"],
                "original": {"file": f"books/{hit_ep.name}", "sizeBytes": hit_ep.stat().st_size, "sha256": _sha256(hit_ep)},
                "translation": {"file": f"books/{en_ep.name}", "sizeBytes": en_ep.stat().st_size, "sha256": _sha256(en_ep)},
            }
        )

    g_errs = validate_epub(g_path)
    if g_errs:
        raise RuntimeError(f"Grammar validation failed: {g_errs}")

    catalog = {
        "catalogVersion": 1,
        "app": "hittite",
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
    cat_path = HITTITE_DIST / "catalog.json"
    cat_path.write_text(json.dumps(catalog, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    # Sync bundled assets into hittitereader/compose/src/main/assets/ and font into hittitereader/src/main/res/font/
    (HITTITE_ASSETS / "books").mkdir(parents=True, exist_ok=True)
    HITTITE_FONT_RES.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(CUNEIFORM_FONT, HITTITE_FONT_RES)
    shutil.copy2(dict_gz, HITTITE_ASSETS / dict_gz.name)
    shutil.copy2(g_path, HITTITE_ASSETS / g_path.name)
    shutil.copy2(cat_path, HITTITE_ASSETS / "catalog.json")
    for hit_ep, en_ep in built_pairs:
        shutil.copy2(hit_ep, HITTITE_ASSETS / "books" / hit_ep.name)
        shutil.copy2(en_ep, HITTITE_ASSETS / "books" / en_ep.name)

    print(f"OK     Hittite assets synced to {HITTITE_ASSETS} + font to {HITTITE_FONT_RES}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
