#!/usr/bin/env python3
"""Convert all Latin and Greek works (original + English translation) into EPUB 3.3."""

from __future__ import annotations

import pathlib
import re
import xml.etree.ElementTree as ET
from html import escape

from beta_code import beta_code_to_nfc, to_nfc
from epub_writer import EpubChapter, EpubMetadata, TocNode, write_epub
from works_catalog import DIST_DIR, WORKS, WorkSpec

WS_RE = re.compile(r"\s+")
ASCII_LETTER_RE = re.compile(r"[A-Za-z]")
SAFE_ID_RE = re.compile(r"[^A-Za-z0-9._-]+")
SKIP_TAGS = frozenset({"note", "bibl", "del", "teiHeader", "header"})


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
    if is_greek_span and ASCII_LETTER_RE.search(text):
        return beta_code_to_nfc(text)
    return to_nfc(text)


def _milestone_anchor_and_label(book_key: str, unit: str, n: str, state: dict[str, str]) -> tuple[str | None, str | None, bool]:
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
            txt = escape(to_nfc(WS_RE.sub(" ", "".join(child.itertext())).strip()))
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
        elif tag in ("lb",):
            current.append("<br />")
        else:
            _render_prose_element(
                child, book_key, seen_ids, state, paragraphs, current,
                split_on_milestones=split_on_milestones, split_on_section=split_on_section, in_greek=in_greek,
            )

        if child.tail:
            current.append(escape(_convert_text(child.tail, in_greek)))


def _render_poem_div(div_el: ET.Element, book_key: str, seen_ids: set[str]) -> list[str]:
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
        # Inline text + optional card/para milestones inside the line.
        if elem.text:
            chunks.append(escape(to_nfc(elem.text)))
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
                chunks.append(escape(to_nfc("".join(child.itertext()))))
            if child.tail:
                chunks.append(escape(to_nfc(child.tail)))
        body = WS_RE.sub(" ", "".join(chunks)).strip()
        if body:
            out.append(f'<p class="line" id="{lid}">{body}</p>')
    return out


def _render_prose_div(div_el: ET.Element, book_key: str, seen_ids: set[str], *, is_tei_p5: bool) -> list[str]:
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
                            split_on_milestones=True, split_on_section=False,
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
                                    split_on_milestones=True, split_on_section=False,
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

    p_elems = [e for e in div_el.iter() if _local(e.tag) == "p"]
    single_blob = len(p_elems) <= 2
    for p_el in p_elems:
        cur = []
        _render_prose_element(
            p_el, book_key, seen_ids, state, paragraphs, cur,
            split_on_milestones=True,
            split_on_section=single_blob,
        )
        html = WS_RE.sub(" ", "".join(cur)).strip()
        if html:
            paragraphs.append(f"<p>{html}</p>")
    return paragraphs


def _chapter_label(div_el: ET.Element, idx: int, spec: WorkSpec) -> tuple[str, str]:
    n = div_el.attrib.get("n", "").strip() or str(idx)
    if spec.toc_labels and n in spec.toc_labels:
        return (n, spec.toc_labels[n])
    head_el = next((c for c in div_el if _local(c.tag) == "head"), None)
    if head_el is not None:
        head_txt = WS_RE.sub(" ", "".join(head_el.itertext())).strip()
        if head_txt:
            return (n, to_nfc(head_txt))
    div_type = div_el.attrib.get("type", "").strip().lower()
    if div_type in ("chapter", "section", "speech", "poem"):
        return (n, f"{div_type.capitalize()} {n}")
    if spec.id == "SalJug":
        return (n, f"Chapter {n}")
    if spec.id == "SenApoc":
        return (n, f"Section {n}")
    if spec.id == "Petronius":
        return (n, {"1": "Satyricon", "2": "Fragments", "3": "Poems"}.get(n, f"Part {n}"))
    return (n, f"Book {n}")


def convert_work_xml(xml_path: pathlib.Path, spec: WorkSpec, *, is_translation: bool, output_path: pathlib.Path) -> pathlib.Path:
    root = ET.parse(xml_path).getroot()
    is_tei_p5 = _local(root.tag) == "TEI"

    if is_tei_p5:
        div_elems = [e for e in root.iter() if _local(e.tag) == "div" and e.attrib.get("subtype") == "book"]
    else:
        div_elems = [e for e in root.iter() if _local(e.tag) == "div1"]

    if not div_elems:
        raise RuntimeError(f"No top-level book divisions found in {xml_path}")

    chapters: list[EpubChapter] = []
    toc: list[TocNode] = []
    lang = "en" if is_translation else spec.source_lang

    for idx, div_el in enumerate(div_elems, start=1):
        book_key, label = _chapter_label(div_el, idx, spec)
        seen_ids: set[str] = set()
        bid = _safe_id(f"b{book_key}", seen_ids)

        p_elems = [e for e in div_el.iter() if _local(e.tag) == "p"]
        use_poem_layout = False
        if spec.work_type == "poem" and len(p_elems) > 5:
            sample = p_elems[:50]
            avg_len = sum(len("".join(p.itertext()).strip()) for p in sample) / max(len(sample), 1)
            use_poem_layout = (not is_translation) or avg_len <= 110

        body_parts = [f'<h1 id="{bid}">{escape(label)}</h1>']
        if use_poem_layout:
            body_parts.extend(_render_poem_div(div_el, book_key, seen_ids))
        else:
            body_parts.extend(_render_prose_div(div_el, book_key, seen_ids, is_tei_p5=is_tei_p5))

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


def build_all_books() -> list[tuple[WorkSpec, pathlib.Path, pathlib.Path]]:
    results: list[tuple[WorkSpec, pathlib.Path, pathlib.Path]] = []
    for spec in WORKS:
        if not spec.source_xml.exists() or not spec.english_xml.exists():
            print(f"SKIP   {spec.id} (missing source XML)")
            continue
        out_dir = DIST_DIR / spec.app / "books"
        src_out = convert_work_xml(spec.source_xml, spec, is_translation=False, output_path=out_dir / f"{spec.id}_{spec.source_lang}.epub")
        eng_out = convert_work_xml(spec.english_xml, spec, is_translation=True, output_path=out_dir / f"{spec.id}_en.epub")
        print(f"EPUB   {spec.id:14s} {src_out.stat().st_size/1024:6.1f} KB ({spec.source_lang}) | {eng_out.stat().st_size/1024:6.1f} KB (en)")
        results.append((spec, src_out, eng_out))
    return results


if __name__ == "__main__":
    build_all_books()
