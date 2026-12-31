#!/usr/bin/env python3
"""Convert all Latin and Greek works (original + English translation) into EPUB 3.3."""

from __future__ import annotations

import argparse
import html.entities
import pathlib
import re
import xml.etree.ElementTree as ET
from html import escape

from beta_code import beta_code_to_nfc, to_nfc
from epub_writer import EpubChapter, EpubMetadata, TocNode, write_epub
from works_catalog import DIST_DIR, WORKS, WorkSpec

WS_RE = re.compile(r"\s+")
ASCII_LETTER_RE = re.compile(r"[A-Za-z]")
GREEK_BETA_TRIGGER_RE = re.compile(r"[A-Za-z:']")
SAFE_ID_RE = re.compile(r"[^A-Za-z0-9._-]+")
DOCTYPE_RE = re.compile(r"<!DOCTYPE[^>]*\[.*?\]>|<!DOCTYPE[^>]*>", re.S)
ENTITY_RE = re.compile(r"&([A-Za-z][A-Za-z0-9._-]*);")
SKIP_TAGS = frozenset({"note", "bibl", "del", "teiHeader", "header"})

PERSEUS_BOILERPLATE_ENTITIES = frozenset({
    "responsibility",
    "Perseus.publish",
    "Perseus.Funder",
    "Perseus.fund",
    "Perseus.Funder.Ann",
    "Perseus.Funder.NEH",
    "Perseus.Funder.Annenberg",
    "fund.AnnCPB",
    "fund.NEH",
})

PERSEUS_CHAR_ENTITIES: dict[str, str] = {
    "mdash": "\u2014",
    "ndash": "\u2013",
    "ldquo": "\u201c",
    "rdquo": "\u201d",
    "lsquo": "\u2018",
    "rsquo": "\u2019",
    "hellip": "\u2026",
    "lpar": "(",
    "rpar": ")",
    "lsqb": "[",
    "rsqb": "]",
    "dagger": "\u2020",
    "Dagger": "\u2021",
    "sect": "\u00a7",
    "para": "\u00b6",
    "deg": "\u00b0",
    "nbsp": " ",
    "thinsp": " ",
    "emsp": " ",
    "ensp": " ",
}


def _parse_xml(xml_path: pathlib.Path) -> ET.Element:
    raw = xml_path.read_text(encoding="utf-8", errors="replace")
    if "<!DOCTYPE" not in raw and not ENTITY_RE.search(raw):
        return ET.fromstring(raw)

    cleaned = DOCTYPE_RE.sub("", raw)

    def _replace_entity(match: re.Match[str]) -> str:
        name = match.group(1)
        if name in ("amp", "lt", "gt", "quot", "apos"):
            return match.group(0)
        if name in PERSEUS_BOILERPLATE_ENTITIES:
            return ""
        if name in PERSEUS_CHAR_ENTITIES:
            return PERSEUS_CHAR_ENTITIES[name]
        resolved = html.entities.html5.get(name + ";")
        if resolved and not any(ch in resolved for ch in "<>&\""):
            return resolved
        return ""

    cleaned = ENTITY_RE.sub(_replace_entity, cleaned)
    return ET.fromstring(cleaned)


def _local(tag: str) -> str:
    return tag.rsplit("}", 1)[-1]


def _lang_attr(elem: ET.Element) -> str:
    return (
        elem.attrib.get("lang")
        or elem.attrib.get("{http://www.w3.org/XML/1998/namespace}lang")
        or ""
    ).lower()


def _safe_id(raw: str, seen: set[str]) -> str:
    cleaned = SAFE_ID_RE.sub("-", raw.strip()).strip("-")
    if not cleaned or not cleaned[0].isalpha():
        cleaned = f"id-{cleaned}" if cleaned else "id-x"
    candidate = cleaned
    suffix = 2
    while candidate in seen:
        candidate = f"{cleaned}-{suffix}"
        suffix += 1
    seen.add(candidate)
    return candidate


def _convert_text(text: str, is_greek_span: bool) -> str:
    if is_greek_span and GREEK_BETA_TRIGGER_RE.search(text):
        return beta_code_to_nfc(text)
    return to_nfc(text)


def _plain_text(elem: ET.Element, *, in_greek: bool = False) -> str:
    parts: list[str] = []

    def _walk(node: ET.Element, greek: bool) -> None:
        if node.text:
            parts.append(_convert_text(node.text, greek))
        for ch in node:
            ctag = _local(ch.tag)
            if ctag in SKIP_TAGS:
                pass
            elif ctag == "foreign":
                lang = _lang_attr(ch)
                child_greek = lang in ("greek", "grc") if lang else greek
                _walk(ch, child_greek)
            elif ctag == "gap":
                parts.append(" […] ")
            else:
                _walk(ch, greek)
            if ch.tail:
                parts.append(_convert_text(ch.tail, greek))

    _walk(elem, in_greek)
    return WS_RE.sub(" ", "".join(parts)).strip()


def _milestone_anchor_and_label(
    book_key: str,
    unit: str,
    n: str,
    state: dict[str, str],
) -> tuple[str | None, str | None, bool]:
    """Return ``(anchor_raw, visible_label, start_new_para)`` for a TEI milestone."""
    u = unit.lower().strip()
    n_clean = n.strip()
    if u in ("para", "p"):
        return (None, None, True)
    if u in ("chapter", "chap", "loeb chap"):
        if n_clean:
            state["chapter"] = n_clean
            return (f"b{book_key}-c{n_clean}", f"{n_clean}.", True)
        return (None, None, True)
    if u == "section":
        if n_clean:
            ch = state.get("chapter")
            anchor = f"b{book_key}-c{ch}-s{n_clean}" if ch else f"b{book_key}-s{n_clean}"
            return (anchor, n_clean, False)
        return (None, None, False)
    if u == "page":
        if n_clean:
            return (f"b{book_key}-p{n_clean}", n_clean, False)
        return (None, None, False)
    if u == "card":
        if n_clean:
            return (f"b{book_key}-k{n_clean}", None, False)
        return (None, None, False)
    if u == "line":
        if n_clean:
            return (f"b{book_key}-l{n_clean}", None, False)
        return (None, None, False)
    return (None, None, False)


def _format_milestone_html(
    book_key: str,
    unit: str,
    n: str,
    seen_ids: set[str],
    state: dict[str, str],
) -> tuple[str, bool]:
    anchor_raw, label, is_break = _milestone_anchor_and_label(book_key, unit, n, state)
    if anchor_raw:
        aid = _safe_id(anchor_raw, seen_ids)
        if label:
            return (f'<span id="{aid}" class="milestone">{escape(label)}</span> ', is_break)
        return (f'<span id="{aid}" />', is_break)
    if label:
        return (f'<span class="milestone">{escape(label)}</span> ', is_break)
    return ("", is_break)


def _render_prose_element(
    elem: ET.Element,
    book_key: str,
    seen_ids: set[str],
    state: dict[str, str],
    paragraphs: list[str],
    current: list[str],
    *,
    split_on_milestones: bool,
    split_on_section: bool,
    in_greek: bool = False,
) -> None:
    def flush() -> None:
        html = WS_RE.sub(" ", "".join(current)).strip()
        if html:
            paragraphs.append(f"<p>{html}</p>")
        current.clear()

    if elem.text:
        current.append(escape(_convert_text(elem.text, in_greek)))

    for child in elem:
        tag = _local(child.tag)
        if tag in SKIP_TAGS:
            pass
        elif tag == "milestone":
            unit = child.attrib.get("unit", "")
            n = child.attrib.get("n", "")
            anchor_raw, label, is_break = _milestone_anchor_and_label(book_key, unit, n, state)
            u_low = unit.lower().strip()
            if split_on_milestones and (is_break or (split_on_section and u_low == "section" and len(current) > 4)):
                flush()
            if anchor_raw:
                aid = _safe_id(anchor_raw, seen_ids)
                if label:
                    current.append(f'<span id="{aid}" class="milestone">{escape(label)}</span> ')
                else:
                    current.append(f'<span id="{aid}" />')
            elif label:
                current.append(f'<span class="milestone">{escape(label)}</span> ')
        elif tag in ("emph", "hi", "title"):
            current.append("<em>")
            _render_prose_element(
                child, book_key, seen_ids, state, paragraphs, current,
                split_on_milestones=split_on_milestones, split_on_section=split_on_section, in_greek=in_greek,
            )
            current.append("</em>")
        elif tag == "foreign":
            lang = _lang_attr(child)
            child_greek = lang in ("greek", "grc")
            cls = "foreign-grc" if child_greek else "foreign"
            current.append(f'<span class="{cls}">')
            _render_prose_element(
                child, book_key, seen_ids, state, paragraphs, current,
                split_on_milestones=False, split_on_section=False, in_greek=child_greek,
            )
            current.append("</span>")
        elif tag == "speaker":
            txt = escape(_plain_text(child, in_greek=in_greek))
            if txt:
                current.append(f'<span class="speaker">{txt}</span> ')
        elif tag == "l":
            current.append("<br />")
            _render_prose_element(
                child, book_key, seen_ids, state, paragraphs, current,
                split_on_milestones=False, split_on_section=False, in_greek=in_greek,
            )
        elif tag == "quote":
            current.append("<em>")
            _render_prose_element(
                child, book_key, seen_ids, state, paragraphs, current,
                split_on_milestones=False, split_on_section=False, in_greek=in_greek,
            )
            current.append("</em>")
        elif tag == "gap":
            current.append(" […] ")
        elif tag in ("lb",):
            current.append("<br />")
        else:
            _render_prose_element(
                child, book_key, seen_ids, state, paragraphs, current,
                split_on_milestones=split_on_milestones, split_on_section=split_on_section, in_greek=in_greek,
            )

        if child.tail:
            current.append(escape(_convert_text(child.tail, in_greek)))


def _render_poem_div(div_el: ET.Element, book_key: str, seen_ids: set[str], *, in_greek: bool = False) -> list[str]:
    out: list[str] = []
    line_num = 0
    for elem in div_el.iter():
        if _local(elem.tag) != "p":
            continue
        line_num += 1
        explicit_n = elem.attrib.get("n", "").strip()
        if explicit_n.isdigit():
            line_num = int(explicit_n)
        lid = _safe_id(f"b{book_key}-l{line_num}", seen_ids)
        chunks: list[str] = []
        if line_num == 1 or line_num % 5 == 0:
            chunks.append(f'<span class="line-num">{line_num}</span>')
        if elem.text:
            chunks.append(escape(_convert_text(elem.text, in_greek)))
        for child in elem:
            ctag = _local(child.tag)
            if ctag in SKIP_TAGS:
                pass
            elif ctag == "milestone":
                unit = child.attrib.get("unit", "").lower()
                mn = child.attrib.get("n", "").strip()
                if unit == "card" and mn:
                    aid = _safe_id(f"b{book_key}-k{mn}", seen_ids)
                    chunks.append(f'<span id="{aid}" />')
            else:
                chunks.append(escape(_plain_text(child, in_greek=in_greek)))
            if child.tail:
                chunks.append(escape(_convert_text(child.tail, in_greek)))
        body = WS_RE.sub(" ", "".join(chunks)).strip()
        if body:
            out.append(f'<p class="line" id="{lid}">{body}</p>')
    return out


def _div2_heading(div2_el: ET.Element, *, in_greek: bool) -> str | None:
    head_el = next((c for c in div2_el if _local(c.tag) == "head"), None)
    if head_el is not None:
        txt = _plain_text(head_el, in_greek=in_greek)
        if txt:
            return txt
    dtype = div2_el.attrib.get("type", "").strip().lower()
    dn = div2_el.attrib.get("n", "").strip()
    if dtype in ("strophe", "antistrophe", "epode", "anapests", "lyric", "prologue", "parodos", "exodos"):
        label = dtype.capitalize()
        return f"{label} {dn}".strip() if dn else label
    return None


def _render_cast_list(cast_el: ET.Element, *, in_greek: bool) -> str | None:
    roles: list[str] = []
    for item in cast_el.iter():
        if _local(item.tag) == "role":
            txt = _plain_text(item, in_greek=in_greek)
            if txt:
                roles.append(txt)
    if not roles:
        return None
    return f'<p class="note"><em>{escape(", ".join(roles))}</em></p>'


def _render_verse_or_drama_div(
    div_el: ET.Element,
    book_key: str,
    seen_ids: set[str],
    *,
    in_greek: bool = False,
) -> list[str]:
    """Render TEI.2 verse or drama using ``<l>``, ``<sp>``, ``<speaker>``, ``<div2>``, and ``<stage>``."""
    out: list[str] = []
    pending_anchors: list[str] = []
    line_num = 0

    def _emit_line(l_el: ET.Element) -> None:
        nonlocal line_num
        line_num += 1
        explicit_n = l_el.attrib.get("n", "").strip()
        if explicit_n.isdigit():
            line_num = int(explicit_n)
        lid = _safe_id(f"b{book_key}-l{line_num}", seen_ids)
        chunks: list[str] = []
        if pending_anchors:
            chunks.extend(pending_anchors)
            pending_anchors.clear()
        if line_num == 1 or line_num % 5 == 0:
            chunks.append(f'<span class="line-num">{line_num}</span>')

        def _walk_inline(node: ET.Element, greek: bool) -> None:
            if node.text:
                chunks.append(escape(_convert_text(node.text, greek)))
            for ch in node:
                ctag = _local(ch.tag)
                if ctag in SKIP_TAGS:
                    pass
                elif ctag == "milestone":
                    u = ch.attrib.get("unit", "").lower().strip()
                    mn = ch.attrib.get("n", "").strip()
                    if u == "card" and mn:
                        aid = _safe_id(f"b{book_key}-k{mn}", seen_ids)
                        chunks.append(f'<span id="{aid}" />')
                elif ctag == "foreign":
                    lang = _lang_attr(ch)
                    child_greek = lang in ("greek", "grc")
                    cls = "foreign-grc" if child_greek else "foreign"
                    chunks.append(f'<span class="{cls}">')
                    _walk_inline(ch, child_greek)
                    chunks.append("</span>")
                elif ctag in ("emph", "hi", "quote"):
                    chunks.append("<em>")
                    _walk_inline(ch, greek)
                    chunks.append("</em>")
                elif ctag == "gap":
                    chunks.append(" […] ")
                else:
                    _walk_inline(ch, greek)
                if ch.tail:
                    chunks.append(escape(_convert_text(ch.tail, greek)))

        _walk_inline(l_el, in_greek)
        body = WS_RE.sub(" ", "".join(chunks)).strip()
        if body:
            out.append(f'<p class="line" id="{lid}">{body}</p>')

    def _walk(node: ET.Element, is_root: bool = False) -> None:
        for child in node:
            tag = _local(child.tag)
            if tag in SKIP_TAGS or (is_root and tag == "head"):
                continue
            if tag == "milestone":
                u = child.attrib.get("unit", "").lower().strip()
                mn = child.attrib.get("n", "").strip()
                if u == "card" and mn:
                    aid = _safe_id(f"b{book_key}-k{mn}", seen_ids)
                    pending_anchors.append(f'<span id="{aid}" />')
            elif tag == "castList":
                cast_html = _render_cast_list(child, in_greek=in_greek)
                if cast_html:
                    out.append(cast_html)
            elif tag == "stage":
                txt = _plain_text(child, in_greek=in_greek)
                if txt:
                    out.append(f'<p class="note"><em>{escape(txt)}</em></p>')
            elif tag == "div2":
                heading = _div2_heading(child, in_greek=in_greek)
                if heading:
                    out.append(f"<h2>{escape(heading)}</h2>")
                _walk(child)
            elif tag == "speaker":
                txt = _plain_text(child, in_greek=in_greek)
                if txt:
                    prefix = "".join(pending_anchors)
                    pending_anchors.clear()
                    out.append(f'<p class="speaker">{prefix}{escape(txt)}</p>')
            elif tag == "l":
                _emit_line(child)
            elif tag in ("sp", "lg", "body", "q", "quote", "div3"):
                _walk(child)
            elif tag == "p":
                txt = _plain_text(child, in_greek=in_greek)
                if txt:
                    prefix = "".join(pending_anchors)
                    pending_anchors.clear()
                    out.append(f"<p>{prefix}{escape(txt)}</p>")

    _walk(div_el, is_root=True)
    if pending_anchors:
        out.append(f'<p class="note">{"".join(pending_anchors)}</p>')
    return out


def _render_prose_div(
    div_el: ET.Element,
    book_key: str,
    seen_ids: set[str],
    *,
    is_tei_p5: bool,
    in_greek: bool = False,
) -> list[str]:
    paragraphs: list[str] = []
    state: dict[str, str] = {}

    if is_tei_p5:
        for elem in div_el.iter():
            tag = _local(elem.tag)
            if tag == "div" and elem.attrib.get("subtype") == "chapter":
                state["chapter"] = elem.attrib.get("n", "").strip()
                ch = state["chapter"]
                if ch:
                    cid = _safe_id(f"b{book_key}-c{ch}", seen_ids)
                    paragraphs.append(f'<h2 id="{cid}">{escape(ch)}</h2>')
            elif tag == "div" and elem.attrib.get("subtype") == "section":
                sec = elem.attrib.get("n", "").strip()
                p_children = [c for c in elem if _local(c.tag) == "p"]
                said_children = [c for c in elem if _local(c.tag) == "said"]
                if p_children:
                    for idx, p_el in enumerate(p_children):
                        cur: list[str] = []
                        if idx == 0 and sec:
                            ch = state.get("chapter")
                            aid = _safe_id(f"b{book_key}-c{ch}-s{sec}" if ch else f"b{book_key}-s{sec}", seen_ids)
                            cur.append(f'<span id="{aid}" class="milestone">{escape(sec)}</span> ')
                        _render_prose_element(
                            p_el, book_key, seen_ids, state, paragraphs, cur,
                            split_on_milestones=True, split_on_section=False, in_greek=in_greek,
                        )
                        html = WS_RE.sub(" ", "".join(cur)).strip()
                        if html:
                            paragraphs.append(f"<p>{html}</p>")
                elif said_children:
                    for idx, s_el in enumerate(said_children):
                        who = s_el.attrib.get("who", "").lstrip("#").strip()
                        cur = []
                        if idx == 0 and sec:
                            aid = _safe_id(f"b{book_key}-s{sec}", seen_ids)
                            cur.append(f'<span id="{aid}" class="milestone">{escape(sec)}</span> ')
                        if who:
                            cur.append(f'<span class="speaker">{escape(who)}</span> ')
                        for p_el in s_el:
                            if _local(p_el.tag) == "p":
                                _render_prose_element(
                                    p_el, book_key, seen_ids, state, paragraphs, cur,
                                    split_on_milestones=True, split_on_section=False, in_greek=in_greek,
                                )
                                html = WS_RE.sub(" ", "".join(cur)).strip()
                                if html:
                                    paragraphs.append(f"<p>{html}</p>")
                                cur = []
                        html = WS_RE.sub(" ", "".join(cur)).strip()
                        if html:
                            paragraphs.append(f"<p>{html}</p>")
        if paragraphs:
            return paragraphs

    # Detect structural TEI.2 prose (drama/dialogue/oratory with sibling milestones, <sp>, <stage>, <div2>, <castList>).
    has_structural = any(
        _local(c.tag) in ("sp", "stage", "castList", "div2", "argument", "milestone")
        for c in div_el
    )
    p_elems = [e for e in div_el.iter() if _local(e.tag) == "p"]
    single_blob = len(p_elems) <= 2

    if not has_structural:
        for p_el in p_elems:
            cur = []
            _render_prose_element(
                p_el, book_key, seen_ids, state, paragraphs, cur,
                split_on_milestones=True,
                split_on_section=single_blob,
                in_greek=in_greek,
            )
            html = WS_RE.sub(" ", "".join(cur)).strip()
            if html:
                paragraphs.append(f"<p>{html}</p>")
        return paragraphs

    pending_prefix: list[str] = []

    def _walk_prose(node: ET.Element, is_root: bool = False) -> None:
        for child in node:
            tag = _local(child.tag)
            if tag in SKIP_TAGS or (is_root and tag == "head"):
                continue
            if tag == "milestone":
                ms_html, _ = _format_milestone_html(
                    book_key,
                    child.attrib.get("unit", ""),
                    child.attrib.get("n", ""),
                    seen_ids,
                    state,
                )
                if ms_html:
                    pending_prefix.append(ms_html)
            elif tag == "castList":
                cast_html = _render_cast_list(child, in_greek=in_greek)
                if cast_html:
                    paragraphs.append(cast_html)
            elif tag == "argument":
                txt = _plain_text(child, in_greek=in_greek)
                if txt:
                    paragraphs.append(f'<p class="note"><em>{escape(txt)}</em></p>')
            elif tag == "stage":
                txt = _plain_text(child, in_greek=in_greek)
                if txt:
                    prefix = "".join(pending_prefix)
                    pending_prefix.clear()
                    paragraphs.append(f'<p class="note">{prefix}<em>{escape(txt)}</em></p>')
            elif tag == "div2":
                heading = _div2_heading(child, in_greek=in_greek)
                if heading:
                    paragraphs.append(f"<h2>{escape(heading)}</h2>")
                _walk_prose(child)
            elif tag == "sp":
                speaker_el = next((c for c in child if _local(c.tag) == "speaker"), None)
                if speaker_el is not None:
                    sp_txt = _plain_text(speaker_el, in_greek=in_greek)
                    if sp_txt:
                        pending_prefix.append(f'<span class="speaker">{escape(sp_txt)}</span> ')
                _walk_prose(child)
            elif tag == "speaker":
                continue
            elif tag == "p":
                cur = list(pending_prefix)
                pending_prefix.clear()
                _render_prose_element(
                    child, book_key, seen_ids, state, paragraphs, cur,
                    split_on_milestones=True,
                    split_on_section=single_blob,
                    in_greek=in_greek,
                )
                html = WS_RE.sub(" ", "".join(cur)).strip()
                if html:
                    paragraphs.append(f"<p>{html}</p>")
            elif tag in ("body", "div3", "lg", "q", "quote"):
                _walk_prose(child)

    _walk_prose(div_el, is_root=True)
    if pending_prefix:
        paragraphs.append(f'<p class="note">{"".join(pending_prefix)}</p>')
    return paragraphs


def _chapter_label(
    div_el: ET.Element,
    idx: int,
    spec: WorkSpec,
    *,
    type_counts: dict[str, int],
    in_greek: bool = False,
) -> tuple[str, str]:
    raw_n = div_el.attrib.get("n", "").strip()
    # AnchorSyncHelper.rootBookAnchorRegex requires b[0-9]+[a-zA-Z0-9]* so book_key must start with a digit.
    book_key = raw_n if (raw_n and raw_n[0].isdigit()) else str(idx)

    if spec.toc_labels:
        if raw_n and raw_n in spec.toc_labels:
            return (book_key, spec.toc_labels[raw_n])
        if book_key in spec.toc_labels:
            return (book_key, spec.toc_labels[book_key])

    head_el = next((c for c in div_el if _local(c.tag) == "head"), None)
    if head_el is not None:
        head_txt = _plain_text(head_el, in_greek=in_greek)
        if head_txt:
            return (book_key, head_txt)

    div_type = div_el.attrib.get("type", "").strip().lower()
    if div_type in ("episode", "choral", "prologue", "parodos", "exodos"):
        type_counts[div_type] = type_counts.get(div_type, 0) + 1
        return (book_key, f"{div_type.capitalize()} {type_counts[div_type]}")
    if div_type in ("chapter", "section", "speech", "poem"):
        return (book_key, f"{div_type.capitalize()} {raw_n or idx}")
    if spec.id == "SalJug":
        return (book_key, f"Chapter {raw_n or idx}")
    if spec.id == "SenApoc":
        return (book_key, f"Section {raw_n or idx}")
    if spec.id == "Petronius":
        return (book_key, {"1": "Satyricon", "2": "Fragments", "3": "Poems"}.get(raw_n, f"Part {raw_n or idx}"))
    return (book_key, f"Book {raw_n or idx}")


def convert_work_xml(xml_path: pathlib.Path, spec: WorkSpec, *, is_translation: bool, output_path: pathlib.Path) -> pathlib.Path:
    root = _parse_xml(xml_path)
    is_tei_p5 = _local(root.tag) == "TEI"
    in_greek = spec.is_beta_code and not is_translation

    scope_root = root
    if spec.text_n:
        match_text = next(
            (e for e in root.iter() if _local(e.tag) == "text" and e.attrib.get("n") == spec.text_n),
            None,
        )
        if match_text is None:
            raise RuntimeError(f"No <text n='{spec.text_n}'> found in {xml_path}")
        scope_root = match_text

    if is_tei_p5:
        div_elems = [e for e in scope_root.iter() if _local(e.tag) == "div" and e.attrib.get("subtype") == "book"]
    else:
        div_elems = [e for e in scope_root.iter() if _local(e.tag) == "div1"]
        if not div_elems:
            # Multi-dialogue / multi-work TEI.2 <group><text n="..."> container (e.g. Plato Tetralogy I).
            group_texts = [
                e for e in scope_root.iter()
                if _local(e.tag) == "text" and e is not scope_root and e.attrib.get("n")
            ]
            if group_texts:
                div_elems = group_texts

    if not div_elems:
        raise RuntimeError(f"No top-level book divisions found in {xml_path}")

    chapters: list[EpubChapter] = []
    toc: list[TocNode] = []
    lang = "en" if is_translation else spec.source_lang
    type_counts: dict[str, int] = {}

    for idx, div_el in enumerate(div_elems, start=1):
        # For <text n="..."> children inside <group>, render its <body> while reading n from <text>.
        content_el = div_el
        if _local(div_el.tag) == "text":
            body_child = next((c for c in div_el if _local(c.tag) == "body"), None)
            if body_child is not None:
                content_el = body_child

        book_key, label = _chapter_label(div_el, idx, spec, type_counts=type_counts, in_greek=in_greek)
        seen_ids: set[str] = set()
        bid = _safe_id(f"b{book_key}", seen_ids)

        p_elems = [e for e in content_el.iter() if _local(e.tag) == "p"]
        l_elems = [e for e in content_el.iter() if _local(e.tag) == "l"]

        use_l_verse_layout = len(l_elems) > 0 and len(l_elems) > len(p_elems)
        use_legacy_poem_layout = False
        if not use_l_verse_layout and spec.work_type == "poem" and len(p_elems) > 5:
            sample = p_elems[:50]
            avg_len = sum(len("".join(p.itertext()).strip()) for p in sample) / max(len(sample), 1)
            use_legacy_poem_layout = (not is_translation) or avg_len <= 110

        body_parts = [f'<h1 id="{bid}">{escape(label)}</h1>']
        if use_l_verse_layout:
            body_parts.extend(_render_verse_or_drama_div(content_el, book_key, seen_ids, in_greek=in_greek))
        elif use_legacy_poem_layout:
            body_parts.extend(_render_poem_div(content_el, book_key, seen_ids, in_greek=in_greek))
        else:
            body_parts.extend(_render_prose_div(content_el, book_key, seen_ids, is_tei_p5=is_tei_p5, in_greek=in_greek))

        if len(body_parts) == 1:
            body_parts.append("<p />")

        fname = f"ch{idx:03d}.xhtml"
        chapters.append(EpubChapter(filename=fname, title=label, body_xhtml="\n".join(body_parts), lang=lang))
        toc.append(TocNode(label=label, href=f"text/{fname}#{bid}"))

    title = spec.english_title if is_translation else spec.title
    author = spec.english_author if is_translation else spec.author
    meta = EpubMetadata(
        identifier=f"urn:classicsreader:{spec.app}:{spec.id}:{'en' if is_translation else spec.source_lang}",
        title=title,
        author=author,
        language=lang,
        editor=spec.editor,
        translator=spec.translator if is_translation else "",
    )
    return write_epub(output_path, meta, chapters, toc, cover_path=spec.cover)


def build_all_books(only_ids: set[str] | None = None) -> list[tuple[WorkSpec, pathlib.Path, pathlib.Path]]:
    results: list[tuple[WorkSpec, pathlib.Path, pathlib.Path]] = []
    for spec in WORKS:
        if only_ids is not None and spec.id not in only_ids:
            continue
        if not spec.source_xml.exists() or not spec.english_xml.exists():
            print(f"SKIP   {spec.id} (missing source XML: {spec.source_xml} / {spec.english_xml})")
            continue
        out_dir = DIST_DIR / spec.app / "books"
        src_out = convert_work_xml(spec.source_xml, spec, is_translation=False, output_path=out_dir / f"{spec.id}_{spec.source_lang}.epub")
        eng_out = convert_work_xml(spec.english_xml, spec, is_translation=True, output_path=out_dir / f"{spec.id}_en.epub")
        print(f"EPUB   {spec.id:14s} {src_out.stat().st_size/1024:6.1f} KB ({spec.source_lang}) | {eng_out.stat().st_size/1024:6.1f} KB (en)")
        results.append((spec, src_out, eng_out))
    return results


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--only", help="Comma-separated work IDs to build (default: all available)")
    args = parser.parse_args()
    only_ids = {x.strip() for x in args.only.split(",") if x.strip()} if args.only else None
    build_all_books(only_ids=only_ids)


if __name__ == "__main__":
    main()
