#!/usr/bin/env python3
"""Update repo raw XML/JSON files from fetched Perseus sources and normalize Greek to NFC.

- Replaces truncated ``gk_aristot_pol_gk.xml`` and ``gk_lys_gk.xml`` with clean UTF-8 NFC
  ``<work><text><body><div1><p>`` XMLs built from PerseusDL/canonical-greekLit (preserving
  inline milestone tags and matching the legacy ``BookXmlHelpers`` contract).
- Replaces the 53-byte ``allenandgreenough.xml`` stub with the official Perseus TEI.2 XML.
- Normalizes existing ``gk_hom_il_gk.xml``, ``gk_hom_od_gk.xml``, ``gk_xen_anab_gk.xml``,
  and the 16 oxia entries in ``latin_greek_text_conversion.json`` to Unicode NFC.
"""

from __future__ import annotations

import json
import pathlib
import re
import xml.etree.ElementTree as ET
from xml.sax.saxutils import escape, quoteattr

from beta_code import count_non_nfc_chars, to_nfc
from works_catalog import GREEK_RAW, LATIN_RAW, LYSIAS_TITLES, SOURCES_DIR

WS_RE = re.compile(r"\s+")


def _local(tag: str) -> str:
    return tag.rsplit("}", 1)[-1]


def _serialize_inline(elem: ET.Element, out: list[str], *, skip_tags: set[str] = frozenset({"note", "bibl", "del"})) -> None:
    if elem.text:
        out.append(escape(to_nfc(elem.text)))
    for child in elem:
        tag = _local(child.tag)
        if tag in skip_tags:
            pass
        elif tag == "milestone":
            unit = child.attrib.get("unit", "")
            n = child.attrib.get("n", "")
            if unit and n:
                out.append(f'<milestone unit={quoteattr(unit)} n={quoteattr(n)} />')
        elif tag == "l":
            out.append(" ")
            _serialize_inline(child, out, skip_tags=skip_tags)
            out.append(" ")
        else:
            _serialize_inline(child, out, skip_tags=skip_tags)
        if child.tail:
            out.append(escape(to_nfc(child.tail)))


def _clean_xml_fragment(parts: list[str]) -> str:
    return WS_RE.sub(" ", "".join(parts)).strip()


def _build_work_xml(title: str, author: str, editor: str, source_note: str, divs: list[tuple[str, str, list[str]]]) -> str:
    lines = [
        '<?xml version="1.0" encoding="UTF-8"?>',
        "<work>",
        "  <header>",
        f"    <title>{escape(title)}</title>",
        f"    <author>{escape(author)}</author>",
        f"    <editor>{escape(editor)}</editor>",
        f"    <source>{escape(source_note)}</source>",
        "  </header>",
        "  <text>",
        "    <body>",
    ]
    for n, head, paragraphs in divs:
        lines.append(f'      <div1 type="book" n={quoteattr(n)}>')
        if head:
            lines.append(f"        <head>{escape(head)}</head>")
        for p in paragraphs:
            if p:
                lines.append(f"        <p>{p}</p>")
        lines.append("      </div1>")
    lines.extend(["    </body>", "  </text>", "</work>", ""])
    return "\n".join(lines)


def build_aristotle_politics() -> pathlib.Path:
    src = SOURCES_DIR / "aristotle_politics_grc.xml"
    root = ET.parse(src).getroot()
    divs: list[tuple[str, str, list[str]]] = []
    for book_div in root.iter():
        if _local(book_div.tag) != "div" or book_div.attrib.get("subtype") != "book":
            continue
        book_n = book_div.attrib.get("n", str(len(divs) + 1))
        paragraphs: list[str] = []
        for child in book_div:
            ctag = _local(child.tag)
            if ctag == "div" and child.attrib.get("subtype") == "bekker_page":
                page_n = child.attrib.get("n", "")
                p_elems = [e for e in child if _local(e.tag) == "p"]
                if not p_elems:
                    p_elems = [child]
                for idx, p_el in enumerate(p_elems):
                    parts: list[str] = []
                    if idx == 0 and page_n:
                        parts.append(f'<milestone unit="section" n={quoteattr(page_n)} />')
                    _serialize_inline(p_el, parts)
                    frag = _clean_xml_fragment(parts)
                    if frag:
                        paragraphs.append(frag)
            elif ctag == "p":
                parts = []
                _serialize_inline(child, parts)
                frag = _clean_xml_fragment(parts)
                if frag:
                    paragraphs.append(frag)
        divs.append((book_n, f"Book {book_n}", paragraphs))

    if len(divs) != 8:
        raise RuntimeError(f"Expected 8 books in Aristotle Politics, got {len(divs)}")
    xml_text = _build_work_xml(
        title="Politics",
        author="Aristotle",
        editor="W. D. Ross",
        source_note="PerseusDL/canonical-greekLit tlg0086.tlg035.perseus-grc2.xml (CC BY-SA)",
        divs=divs,
    )
    # Fix 2 upstream PerseusDL OCR typos: Latin 'o' (U+006F) before Greek 'ὐ' (U+1F50).
    xml_text = xml_text.replace("o\u1f50", "\u03bf\u1f50")
    ET.fromstring(xml_text.encode("utf-8"))
    dest = GREEK_RAW / "gk_aristot_pol_gk.xml"
    dest.write_text(xml_text, encoding="utf-8")
    total_p = sum(len(d[2]) for d in divs)
    print(f"WRITE  {dest.name}: {len(divs)} books, {total_p} <p>, {len(xml_text.encode('utf-8')):,} B")
    return dest


def build_lysias() -> pathlib.Path:
    divs: list[tuple[str, str, list[str]]] = []
    for i in range(1, 35):
        src = SOURCES_DIR / f"lysias/tlg0540.tlg{i:03d}.xml"
        root = ET.parse(src).getroot()
        paragraphs: list[str] = []
        for elem in root.iter():
            if _local(elem.tag) == "div" and elem.attrib.get("subtype") == "section":
                sec_n = elem.attrib.get("n", "")
                p_elems = [e for e in elem if _local(e.tag) == "p"]
                if not p_elems:
                    p_elems = [elem]
                for idx, p_el in enumerate(p_elems):
                    parts: list[str] = []
                    if idx == 0 and sec_n:
                        parts.append(f'<milestone unit="section" n={quoteattr(sec_n)} />')
                    _serialize_inline(p_el, parts)
                    frag = _clean_xml_fragment(parts)
                    if frag:
                        paragraphs.append(frag)
        if not paragraphs:
            raise RuntimeError(f"Lysias speech {i} produced 0 paragraphs from {src.name}")
        n_str = str(i)
        head = LYSIAS_TITLES.get(n_str, f"Speech {i}")
        divs.append((n_str, head, paragraphs))

    xml_text = _build_work_xml(
        title="Speeches",
        author="Lysias",
        editor="W. R. M. Lamb, M.A.",
        source_note="PerseusDL/canonical-greekLit tlg0540.tlg001-tlg034 (CC BY-SA)",
        divs=divs,
    )
    ET.fromstring(xml_text.encode("utf-8"))
    dest = GREEK_RAW / "gk_lys_gk.xml"
    dest.write_text(xml_text, encoding="utf-8")
    total_p = sum(len(d[2]) for d in divs)
    print(f"WRITE  {dest.name}: {len(divs)} speeches, {total_p} <p>, {len(xml_text.encode('utf-8')):,} B")
    return dest


def install_allen_and_greenough() -> pathlib.Path:
    src = SOURCES_DIR / "allen_and_greenough.xml"
    text = to_nfc(src.read_text(encoding="utf-8"))
    # Unwrap erroneous internal <ref> around external citation "Goodwin's Greek Grammar, § 1588".
    text = text.replace('<ref n="1588" targOrder="U">1588</ref>', "1588")
    ET.fromstring(text.encode("utf-8"))
    dest = LATIN_RAW / "allenandgreenough.xml"
    dest.write_text(text, encoding="utf-8")
    print(f"WRITE  {dest.name}: {len(text.encode('utf-8')):,} B")
    return dest


def normalize_existing_greek_files() -> None:
    for name in ("gk_hom_il_gk.xml", "gk_hom_od_gk.xml", "gk_xen_anab_gk.xml"):
        fp = GREEK_RAW / name
        raw = fp.read_text(encoding="utf-8")
        before = count_non_nfc_chars(raw)
        updated = to_nfc(raw)
        if name == "gk_hom_od_gk.xml":
            # Fix Odyssey 3.159 transposed Beta Code typo from original Perseus XML (qeois=n -> θεοῖσιν).
            updated = updated.replace("θεοιs=ν", "θεοῖσιν")
        if updated != raw:
            ET.fromstring(updated.encode("utf-8"))
            fp.write_text(updated, encoding="utf-8")
            print(f"PATCH  {name}: normalized {before:,} non-NFC chars ({len(raw.encode()):,} -> {len(updated.encode()):,} B)")
        else:
            print(f"OK     {name}: already NFC")

    conv_path = GREEK_RAW / "latin_greek_text_conversion.json"
    mapping: dict[str, str] = json.loads(conv_path.read_text(encoding="utf-8"))
    changed = 0
    normalized_map: dict[str, str] = {}
    for k, v in mapping.items():
        nv = to_nfc(v)
        if nv != v:
            changed += 1
        normalized_map[k] = nv
    if changed > 0:
        conv_path.write_text(json.dumps(normalized_map, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        print(f"NFC    {conv_path.name}: normalized {changed} oxia entries to NFC tonos")
    else:
        print(f"OK     {conv_path.name}: already NFC")


def main() -> None:
    build_aristotle_politics()
    build_lysias()
    install_allen_and_greenough()
    normalize_existing_greek_files()


if __name__ == "__main__":
    main()
