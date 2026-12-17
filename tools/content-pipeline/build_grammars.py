#!/usr/bin/env python3
"""Convert Perseus TEI.2 grammars (Smyth & Allen and Greenough) into EPUB 3.3.

- Splits spine chapters by ``div2`` for fast loading and builds a nested TOC (``div1`` -> ``div2`` -> ``div3``).
- Converts Beta Code inside ``lang="greek"`` spans to 1-to-1 precomposed UTF-8 NFC.
- Renders TEI tables with ``colspan``/``rowspan`` inside horizontally scrollable wrappers.
- Emits ``id="s{n}"`` section anchors, resolves cross-chapter ``<ref>`` links in a second pass,
  and embeds ``OEBPS/sections.json`` mapping section numbers to ``text/chNNN.xhtml#s{n}``.
"""

from __future__ import annotations

import json
import pathlib
import re
import xml.etree.ElementTree as ET
from html import escape

from beta_code import beta_code_to_nfc, to_nfc
from epub_writer import EpubChapter, EpubMetadata, TocNode, write_epub
from works_catalog import DIST_DIR, GREEK_RAW, LATIN_RAW

WS_RE = re.compile(r"\s+")
ASCII_LETTER_RE = re.compile(r"[A-Za-z]")
SAFE_ID_RE = re.compile(r"[^A-Za-z0-9._-]+")
DIV_TAGS = frozenset({"div1", "div2", "div3", "div4", "div5", "div6", "div7"})


def _local(tag: str) -> str:
    return tag.rsplit("}", 1)[-1]


def _lang_attr(elem: ET.Element) -> str:
    return (
        elem.attrib.get("lang")
        or elem.attrib.get("{http://www.w3.org/XML/1998/namespace}lang")
        or ""
    ).lower()


def _safe_id(raw: str) -> str:
    cleaned = SAFE_ID_RE.sub("-", raw.strip()).strip("-")
    if not cleaned or not cleaned[0].isalpha():
        return f"s-{cleaned}" if cleaned else "s-x"
    return cleaned


def _norm_sec_key(n: str) -> str:
    return WS_RE.sub("", n.strip()).lower()


def _convert_text(text: str, *, is_greek: bool) -> str:
    if is_greek and ASCII_LETTER_RE.search(text):
        return beta_code_to_nfc(text)
    return to_nfc(text)


def _head_text(elem: ET.Element, fallback: str) -> str:
    head = next((c for c in elem if _local(c.tag) == "head"), None)
    if head is None:
        return fallback
    parts: list[str] = []

    def walk(node: ET.Element, greek: bool) -> None:
        if node.text:
            parts.append(_convert_text(node.text, is_greek=greek))
        for ch in node:
            cg = _lang_attr(ch) in ("greek", "grc") or greek
            if _local(ch.tag) != "note":
                walk(ch, cg)
            if ch.tail:
                parts.append(_convert_text(ch.tail, is_greek=greek))

    walk(head, False)
    txt = WS_RE.sub(" ", "".join(parts)).strip()
    return txt or fallback


def _collect_anchors(
    elem_root: ET.Element,
    fname: str,
    anchor_to_file: dict[str, str],
    sections_index: dict[str, str],
    milestone_anchors: dict[int, tuple[str, str]],
    current_smythp: list[str],
) -> None:
    """Pass 1: record every emitted section/div anchor inside a chapter subtree."""
    for elem in elem_root.iter():
        tag = _local(elem.tag)
        if tag in DIV_TAGS:
            eid = elem.attrib.get("id", "").strip()
            sec_type = elem.attrib.get("type", "").lower()
            if sec_type == "smythp":
                n_raw = elem.attrib.get("n", "").strip()
                if n_raw:
                    current_smythp[0] = n_raw
            if eid:
                sid = _safe_id(eid)
                anchor_to_file.setdefault(sid, fname)
                if sec_type == "smythp":
                    n = _norm_sec_key(elem.attrib.get("n", ""))
                    if n:
                        sections_index.setdefault(n, f"text/{fname}#{sid}")
        elif tag == "milestone":
            unit = elem.attrib.get("unit", "").lower()
            if unit not in ("smythp", "smythsub"):
                continue
            n_raw = elem.attrib.get("n", "").strip()
            if not n_raw:
                continue
            if unit == "smythp":
                current_smythp[0] = n_raw
                display_n = n_raw
            elif current_smythp[0] and not n_raw[0].isdigit():
                display_n = f"{current_smythp[0]}{n_raw}"
            else:
                display_n = n_raw
            n_key = _norm_sec_key(display_n)
            if n_key:
                sid = _safe_id(f"s{n_key}")
                milestone_anchors[id(elem)] = (display_n, sid)
                anchor_to_file.setdefault(sid, fname)
                sections_index.setdefault(n_key, f"text/{fname}#{sid}")


def _resolve_ref(elem: ET.Element, anchor_to_file: dict[str, str], sections_index: dict[str, str]) -> str | None:
    target = elem.attrib.get("target", "").strip()
    if target:
        sid = _safe_id(target)
        if sid in anchor_to_file:
            return f"{anchor_to_file[sid]}#{sid}"
        key = _norm_sec_key(target.lstrip("sS"))
        if key in sections_index:
            return sections_index[key].removeprefix("text/")
    n = elem.attrib.get("n", "").strip()
    if n:
        key = _norm_sec_key(n)
        if key in sections_index:
            return sections_index[key].removeprefix("text/")
    return None


def _render_inline(
    elem: ET.Element,
    out: list[str],
    seen_ids: set[str],
    anchor_to_file: dict[str, str],
    sections_index: dict[str, str],
    milestone_anchors: dict[int, tuple[str, str]],
    *,
    in_greek: bool = False,
) -> None:
    if elem.text:
        out.append(escape(_convert_text(elem.text, is_greek=in_greek)))
    for child in elem:
        tag = _local(child.tag)
        if tag == "pb":
            pass
        elif tag == "milestone" and id(child) in milestone_anchors:
            display_n, sid = milestone_anchors[id(child)]
            id_attr = f' id="{sid}"' if sid not in seen_ids else ""
            seen_ids.add(sid)
            out.append(f'<span{id_attr} class="sec-num">§{escape(display_n)}</span> ')
        elif tag == "milestone":
            pass
        elif tag in ("emph", "hi", "title", "term", "mentioned"):
            out.append("<em>")
            _render_inline(child, out, seen_ids, anchor_to_file, sections_index, milestone_anchors, in_greek=in_greek)
            out.append("</em>")
        elif tag == "gloss":
            out.append('<span class="gloss">')
            _render_inline(child, out, seen_ids, anchor_to_file, sections_index, milestone_anchors, in_greek=in_greek)
            out.append("</span>")
        elif tag == "foreign":
            lang = _lang_attr(child)
            cg = lang in ("greek", "grc")
            cls = "foreign-grc" if cg else "foreign"
            out.append(f'<span class="{cls}">')
            _render_inline(child, out, seen_ids, anchor_to_file, sections_index, milestone_anchors, in_greek=cg)
            out.append("</span>")
        elif tag == "ref":
            href = _resolve_ref(child, anchor_to_file, sections_index)
            if href:
                out.append(f'<a href="{escape(href, quote=True)}">')
                _render_inline(child, out, seen_ids, anchor_to_file, sections_index, milestone_anchors, in_greek=in_greek)
                out.append("</a>")
            else:
                _render_inline(child, out, seen_ids, anchor_to_file, sections_index, milestone_anchors, in_greek=in_greek)
        elif tag == "lb":
            out.append("<br />")
        elif tag == "label":
            out.append("<strong>")
            _render_inline(child, out, seen_ids, anchor_to_file, sections_index, milestone_anchors, in_greek=in_greek)
            out.append("</strong> ")
        elif tag == "note":
            out.append(" [")
            _render_inline(child, out, seen_ids, anchor_to_file, sections_index, milestone_anchors, in_greek=in_greek)
            out.append("] ")
        elif tag in ("bibl",):
            out.append(' <span class="gloss">')
            _render_inline(child, out, seen_ids, anchor_to_file, sections_index, milestone_anchors, in_greek=in_greek)
            out.append("</span>")
        elif tag in ("table", "list"):
            # Flatten nested tables/lists inside inline context into readable text.
            _render_inline(child, out, seen_ids, anchor_to_file, sections_index, milestone_anchors, in_greek=in_greek)
            out.append(" ")
        else:
            _render_inline(child, out, seen_ids, anchor_to_file, sections_index, milestone_anchors, in_greek=in_greek)

        if child.tail:
            out.append(escape(_convert_text(child.tail, is_greek=in_greek)))


def _render_table(
    table_el: ET.Element,
    out: list[str],
    seen_ids: set[str],
    anchor_to_file: dict[str, str],
    sections_index: dict[str, str],
    milestone_anchors: dict[int, tuple[str, str]],
) -> None:
    rows = [c for c in table_el if _local(c.tag) == "row"]
    if not rows:
        return
    out.append('<div class="table-wrap"><table>')
    for row in rows:
        is_header_row = row.attrib.get("role", "").lower() == "label"
        out.append("<tr>")
        for cell in row:
            if _local(cell.tag) != "cell":
                continue
            ctag = "th" if (is_header_row or cell.attrib.get("role", "").lower() == "label") else "td"
            attrs = ""
            cols = cell.attrib.get("cols", "").strip()
            rspan = cell.attrib.get("rows", "").strip()
            if cols.isdigit() and int(cols) > 1:
                attrs += f' colspan="{cols}"'
            if rspan.isdigit() and int(rspan) > 1:
                attrs += f' rowspan="{rspan}"'
            buf: list[str] = []
            _render_inline(cell, buf, seen_ids, anchor_to_file, sections_index, milestone_anchors)
            out.append(f"<{ctag}{attrs}>{WS_RE.sub(' ', ''.join(buf)).strip()}</{ctag}>")
        out.append("</tr>")
    out.append("</table></div>")


def _render_block(
    elem: ET.Element,
    out: list[str],
    seen_ids: set[str],
    anchor_to_file: dict[str, str],
    sections_index: dict[str, str],
    milestone_anchors: dict[int, tuple[str, str]],
    depth: int,
    fname: str,
    div3_toc: list[TocNode],
) -> None:
    tag = _local(elem.tag)
    if tag == "head":
        hlevel = min(max(depth, 1), 4)
        buf: list[str] = []
        _render_inline(elem, buf, seen_ids, anchor_to_file, sections_index, milestone_anchors)
        txt = WS_RE.sub(" ", "".join(buf)).strip()
        if txt:
            out.append(f"<h{hlevel}>{txt}</h{hlevel}>")
        return

    if tag in DIV_TAGS:
        eid = elem.attrib.get("id", "").strip()
        sec_type = elem.attrib.get("type", "").lower()
        sec_n = elem.attrib.get("n", "").strip()
        id_attr = ""
        assigned_id: str | None = None
        if eid:
            sid = _safe_id(eid)
            if sid not in seen_ids:
                seen_ids.add(sid)
                assigned_id = sid
                id_attr = f' id="{sid}"'
        elif tag == "div3":
            fallback_id = _safe_id(f"d3-{len(div3_toc) + 1}")
            if fallback_id not in seen_ids:
                seen_ids.add(fallback_id)
                assigned_id = fallback_id
                id_attr = f' id="{fallback_id}"'

        if tag == "div3" and sec_type != "smythp":
            label = _head_text(elem, "")
            if label and assigned_id:
                div3_toc.append(TocNode(label=label, href=f"text/{fname}#{assigned_id}"))

        out.append(f"<section{id_attr}>")
        if sec_type == "smythp" and sec_n and assigned_id:
            out.append(f'<p><span class="sec-num">§{escape(sec_n)}</span></p>')
        for child in elem:
            _render_block(
                child, out, seen_ids, anchor_to_file, sections_index, milestone_anchors, depth + 1, fname, div3_toc
            )
        out.append("</section>")
        return

    if tag == "table":
        _render_table(elem, out, seen_ids, anchor_to_file, sections_index, milestone_anchors)
        return

    if tag == "list":
        head = next((c for c in elem if _local(c.tag) == "head"), None)
        if head is not None:
            buf = []
            _render_inline(head, buf, seen_ids, anchor_to_file, sections_index, milestone_anchors)
            txt = WS_RE.sub(" ", "".join(buf)).strip()
            if txt:
                out.append(f"<p><strong>{txt}</strong></p>")
        items = [c for c in elem if _local(c.tag) == "item"]
        if items:
            out.append("<ul>")
            for item in items:
                buf = []
                _render_inline(item, buf, seen_ids, anchor_to_file, sections_index, milestone_anchors)
                txt = WS_RE.sub(" ", "".join(buf)).strip()
                if txt:
                    out.append(f"<li>{txt}</li>")
            out.append("</ul>")
        return

    if tag == "p":
        # Some TEI grammars nest <table> or <list> directly inside <p>; lift them cleanly.
        has_block_child = any(_local(c.tag) in ("table", "list") for c in elem)
        if not has_block_child:
            buf = []
            _render_inline(elem, buf, seen_ids, anchor_to_file, sections_index, milestone_anchors)
            txt = WS_RE.sub(" ", "".join(buf)).strip()
            if txt:
                out.append(f"<p>{txt}</p>")
            return
        cur: list[str] = []

        def flush_cur() -> None:
            txt = WS_RE.sub(" ", "".join(cur)).strip()
            if txt:
                out.append(f"<p>{txt}</p>")
            cur.clear()

        if elem.text:
            cur.append(escape(_convert_text(elem.text, is_greek=False)))
        for child in elem:
            ctag = _local(child.tag)
            if ctag == "table":
                flush_cur()
                _render_table(child, out, seen_ids, anchor_to_file, sections_index, milestone_anchors)
            elif ctag == "list":
                flush_cur()
                _render_block(
                    child, out, seen_ids, anchor_to_file, sections_index, milestone_anchors, depth, fname, div3_toc
                )
            else:
                saved_tail = child.tail
                child.tail = None
                wrapper = ET.Element("span")
                wrapper.append(child)
                _render_inline(wrapper, cur, seen_ids, anchor_to_file, sections_index, milestone_anchors)
                wrapper.remove(child)
                child.tail = saved_tail
            if child.tail:
                cur.append(escape(_convert_text(child.tail, is_greek=False)))
        flush_cur()
        return

    if tag == "note":
        buf = []
        _render_inline(elem, buf, seen_ids, anchor_to_file, sections_index, milestone_anchors)
        txt = WS_RE.sub(" ", "".join(buf)).strip()
        if txt:
            out.append(f'<p class="note">{txt}</p>')
        return

    if tag in ("cit", "quote", "lg"):
        buf = []
        _render_inline(elem, buf, seen_ids, anchor_to_file, sections_index, milestone_anchors)
        txt = WS_RE.sub(" ", "".join(buf)).strip()
        if txt:
            out.append(f"<blockquote>{txt}</blockquote>")
        return

    if tag == "milestone" and id(elem) in milestone_anchors:
        display_n, sid = milestone_anchors[id(elem)]
        id_attr = f' id="{sid}"' if sid not in seen_ids else ""
        seen_ids.add(sid)
        out.append(f'<p><span{id_attr} class="sec-num">§{escape(display_n)}</span></p>')
        return


def convert_grammar(xml_path: pathlib.Path, metadata: EpubMetadata, output_path: pathlib.Path) -> tuple[pathlib.Path, int, int]:
    root = ET.parse(xml_path).getroot()
    body = next((e for e in root.iter() if _local(e.tag) == "body"), None)
    if body is None:
        raise RuntimeError(f"No <body> in {xml_path}")

    div1s = [c for c in body if _local(c.tag) == "div1"]
    anchor_to_file: dict[str, str] = {}
    sections_index: dict[str, str] = {}
    milestone_anchors: dict[int, tuple[str, str]] = {}
    current_smythp: list[str] = [""]
    # (div1_idx, fname, title, div_el, preamble_elems)
    chapter_plan: list[tuple[int, str, str, ET.Element, list[ET.Element]]] = []
    div1_titles: list[str] = []

    ch_counter = 0
    for d1_idx, d1 in enumerate(div1s):
        d1_title = _head_text(d1, f"Part {d1.attrib.get('n', d1_idx + 1)}")
        div1_titles.append(d1_title)
        d2s = [c for c in d1 if _local(c.tag) == "div2"]
        if d2s:
            preamble = [c for c in d1 if _local(c.tag) not in ("div2", "head", "pb")]
        else:
            d2s = [d1]
            preamble = []
        for idx, d2 in enumerate(d2s):
            ch_counter += 1
            fname = f"ch{ch_counter:03d}.xhtml"
            sec_type = d2.attrib.get("type", "").lower()
            sec_n = d2.attrib.get("n", "").strip()
            fallback_title = f"§{sec_n}" if (sec_type == "smythp" and sec_n) else f"Section {ch_counter}"
            d2_title = _head_text(d2, fallback_title)
            ch_preamble = preamble if idx == 0 else []
            chapter_plan.append((d1_idx, fname, d2_title, d2, ch_preamble))
            for pre_el in ch_preamble:
                _collect_anchors(pre_el, fname, anchor_to_file, sections_index, milestone_anchors, current_smythp)
            _collect_anchors(d2, fname, anchor_to_file, sections_index, milestone_anchors, current_smythp)

    chapters: list[EpubChapter] = []
    part_nodes: dict[int, TocNode] = {}
    toc: list[TocNode] = []

    for d1_idx, fname, d2_title, d2, ch_preamble in chapter_plan:
        seen_ids: set[str] = set()
        out: list[str] = []
        div3_toc: list[TocNode] = []
        if ch_preamble:
            out.append(f'<div class="part-intro"><h1>{escape(div1_titles[d1_idx])}</h1>')
            for pre_el in ch_preamble:
                _render_block(
                    pre_el, out, seen_ids, anchor_to_file, sections_index, milestone_anchors, 2, fname, div3_toc
                )
            out.append("</div>")

        eid = d2.attrib.get("id", "").strip()
        sec_type = d2.attrib.get("type", "").lower()
        sec_n = d2.attrib.get("n", "").strip()
        root_id_attr = ""
        if eid:
            sid = _safe_id(eid)
            if sid not in seen_ids:
                seen_ids.add(sid)
                root_id_attr = f' id="{sid}"'

        has_head = any(_local(c.tag) == "head" for c in d2)
        if root_id_attr:
            out.append(f"<section{root_id_attr}>")
        if not has_head:
            if sec_type == "smythp" and sec_n:
                out.append(f'<h1 class="sec-num">§{escape(sec_n)}</h1>')
            else:
                out.append(f"<h1>{escape(d2_title)}</h1>")
        elif sec_type == "smythp" and sec_n:
            out.append(f'<p><span class="sec-num">§{escape(sec_n)}</span></p>')
        for child in d2:
            _render_block(child, out, seen_ids, anchor_to_file, sections_index, milestone_anchors, 1, fname, div3_toc)
        if root_id_attr:
            out.append("</section>")
        if not out:
            out.append("<p />")
        chapters.append(EpubChapter(filename=fname, title=d2_title, body_xhtml="\n".join(out), lang="en"))

        href = f"text/{fname}"
        if d1_idx not in part_nodes:
            pnode = TocNode(label=div1_titles[d1_idx], href=href)
            part_nodes[d1_idx] = pnode
            toc.append(pnode)
        part_nodes[d1_idx].children.append(TocNode(label=d2_title, href=href, children=div3_toc))

    sections_bytes = (json.dumps(sections_index, sort_keys=True, ensure_ascii=False) + "\n").encode("utf-8")
    write_epub(
        output_path,
        metadata,
        chapters,
        toc,
        extra_files={"sections.json": (sections_bytes, "application/json")},
    )
    return (output_path, len(chapters), len(sections_index))


def build_all_grammars() -> dict[str, tuple[pathlib.Path, int, int]]:
    out: dict[str, tuple[pathlib.Path, int, int]] = {}
    smyth_meta = EpubMetadata(
        identifier="urn:classicsreader:greek:smyth",
        title="A Greek Grammar for Colleges",
        author="Herbert Weir Smyth",
        language="en",
    )
    ag_meta = EpubMetadata(
        identifier="urn:classicsreader:latin:allen_and_greenough",
        title="Allen and Greenough's New Latin Grammar",
        author="J. B. Greenough and J. H. Allen",
        language="en",
        editor="J. B. Greenough, G. L. Kittredge, A. A. Howard, B. L. D'Ooge",
    )
    for app, xml_path, meta, fname in [
        ("greek", GREEK_RAW / "smyth.xml", smyth_meta, "smyth.epub"),
        ("latin", LATIN_RAW / "allenandgreenough.xml", ag_meta, "allen_and_greenough.epub"),
    ]:
        ep, n_ch, n_sec = convert_grammar(xml_path, meta, DIST_DIR / app / fname)
        print(f"GRAM   {fname:26s} {ep.stat().st_size/1024:6.1f} KB | {n_ch:3d} chapters | {n_sec:4d} indexed sections")
        out[app] = (ep, n_ch, n_sec)
    return out


if __name__ == "__main__":
    build_all_grammars()
