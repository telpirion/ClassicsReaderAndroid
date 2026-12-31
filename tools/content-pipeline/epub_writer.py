"""Minimal, deterministic EPUB 3.3 archive writer using only the Python stdlib."""

from __future__ import annotations

import pathlib
import xml.etree.ElementTree as ET
import zipfile
from dataclasses import dataclass, field
from html import escape

FIXED_ZIP_TIME = (2026, 1, 1, 0, 0, 0)
MODIFIED_TIMESTAMP = "2026-01-01T00:00:00Z"

READER_CSS = """\
@charset "UTF-8";

body {
  font-family: "Noto Serif", "Gentium Plus", Georgia, serif;
  line-height: 1.55;
  margin: 0;
  padding: 0 0.5em;
}

h1, h2, h3, h4 {
  font-weight: 600;
  line-height: 1.25;
  margin-top: 1.2em;
  margin-bottom: 0.5em;
}

h1 { font-size: 1.45em; }
h2 { font-size: 1.2em; }
h3 { font-size: 1.05em; }
h4 { font-size: 1em; }

p {
  margin-top: 0;
  margin-bottom: 0.7em;
  text-indent: 0;
}

p.line {
  margin-bottom: 0.15em;
  padding-left: 1.5em;
  text-indent: -1.5em;
}

span.line-num {
  display: inline-block;
  min-width: 2.4em;
  font-size: 0.75em;
  opacity: 0.65;
  margin-right: 0.4em;
  text-align: right;
  text-indent: 0;
}

span.milestone, span.sec-num {
  font-size: 0.78em;
  font-weight: 600;
  opacity: 0.7;
  margin-right: 0.25em;
  vertical-align: super;
  line-height: 0;
}

blockquote {
  margin: 0.6em 1.2em;
  font-style: italic;
}

.speaker {
  font-weight: 600;
  font-variant: small-caps;
  margin-right: 0.35em;
}

.note {
  font-size: 0.88em;
  opacity: 0.85;
  margin: 0.3em 0 0.5em 1em;
}

.gloss { font-style: italic; }
.headword { font-weight: 700; }
.foreign { font-style: italic; }
.foreign-grc { font-style: normal; }

.table-wrap {
  overflow-x: auto;
  margin: 0.8em 0;
}

table {
  border-collapse: collapse;
  width: 100%;
  font-size: 0.9em;
}

th, td {
  border: 1px solid currentColor;
  padding: 0.3em 0.45em;
  text-align: left;
  vertical-align: top;
}

th {
  font-weight: 600;
}

ul, ol {
  margin: 0.4em 0 0.7em 1.3em;
  padding: 0;
}

li {
  margin-bottom: 0.25em;
}

nav#toc ol {
  list-style-type: none;
  padding-left: 1em;
}

nav#toc > ol {
  padding-left: 0;
}
"""


@dataclass
class TocNode:
    label: str
    href: str
    children: list["TocNode"] = field(default_factory=list)


@dataclass
class EpubChapter:
    filename: str  # e.g. "ch001.xhtml"
    title: str
    body_xhtml: str  # inner HTML inside <body>...</body> (must be valid XML)
    lang: str | None = None


@dataclass
class EpubMetadata:
    identifier: str
    title: str
    author: str
    language: str  # BCP-47, e.g. "la", "grc", "en"
    rights: str = "Creative Commons Attribution-ShareAlike 3.0 / 4.0 (Perseus Digital Library)"
    editor: str = ""
    translator: str = ""
    description: str = ""


def _media_type(path: pathlib.Path) -> str:
    ext = path.suffix.lower()
    return {
        ".webp": "image/webp",
        ".jpg": "image/jpeg",
        ".jpeg": "image/jpeg",
        ".png": "image/png",
        ".svg": "image/svg+xml",
        ".ttf": "font/ttf",
        ".otf": "font/otf",
        ".woff2": "font/woff2",
    }.get(ext, "application/octet-stream")


def _wrap_xhtml(title: str, lang: str, body_xhtml: str, css_href: str = "../styles/reader.css") -> str:
    return (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<!DOCTYPE html>\n'
        f'<html xmlns="http://www.w3.org/1999/xhtml" '
        f'xmlns:epub="http://www.idpf.org/2007/ops" '
        f'xml:lang="{escape(lang)}" lang="{escape(lang)}">\n'
        "<head>\n"
        f'  <meta charset="UTF-8" />\n'
        f"  <title>{escape(title)}</title>\n"
        f'  <link rel="stylesheet" type="text/css" href="{escape(css_href)}" />\n'
        "</head>\n"
        "<body>\n"
        f"{body_xhtml}\n"
        "</body>\n"
        "</html>\n"
    )


def _render_nav_ol(nodes: list[TocNode], indent: int = 4) -> str:
    pad = " " * indent
    lines = [f"{pad}<ol>"]
    for node in nodes:
        label = escape(node.label.strip() or node.href)
        href = escape(node.href, quote=True)
        if node.children:
            lines.append(f'{pad}  <li><a href="{href}">{label}</a>')
            lines.append(_render_nav_ol(node.children, indent + 4))
            lines.append(f"{pad}  </li>")
        else:
            lines.append(f'{pad}  <li><a href="{href}">{label}</a></li>')
    lines.append(f"{pad}</ol>")
    return "\n".join(lines)


def _render_ncx_points(
    nodes: list[TocNode],
    id_counter: list[int],
    play_order_by_href: dict[str, int],
    indent: int = 4,
) -> str:
    pad = " " * indent
    lines: list[str] = []
    for node in nodes:
        id_counter[0] += 1
        np_id = id_counter[0]
        # NCX requires navPoints referring to the same content target to share playOrder.
        if node.href not in play_order_by_href:
            play_order_by_href[node.href] = len(play_order_by_href) + 1
        play_order = play_order_by_href[node.href]
        label = escape(node.label.strip() or node.href)
        href = escape(node.href, quote=True)
        lines.append(f'{pad}<navPoint id="np-{np_id}" playOrder="{play_order}">')
        lines.append(f"{pad}  <navLabel><text>{label}</text></navLabel>")
        lines.append(f'{pad}  <content src="{href}" />')
        if node.children:
            lines.append(_render_ncx_points(node.children, id_counter, play_order_by_href, indent + 2))
        lines.append(f"{pad}</navPoint>")
    return "\n".join(lines)


def _toc_depth(nodes: list[TocNode]) -> int:
    if not nodes:
        return 1
    return 1 + max((_toc_depth(n.children) for n in nodes), default=0)


def _zip_info(arcname: str, compress_type: int = zipfile.ZIP_DEFLATED) -> zipfile.ZipInfo:
    zi = zipfile.ZipInfo(filename=arcname, date_time=FIXED_ZIP_TIME)
    zi.compress_type = compress_type
    zi.external_attr = 0o644 << 16
    return zi


def write_epub(
    output_path: pathlib.Path,
    metadata: EpubMetadata,
    chapters: list[EpubChapter],
    toc: list[TocNode],
    *,
    cover_path: pathlib.Path | None = None,
    extra_files: dict[str, tuple[bytes, str]] | None = None,
    embed_fonts: list[tuple[str, pathlib.Path]] | None = None,
) -> pathlib.Path:
    """Write a validated, deterministic EPUB 3.3 file to ``output_path``."""
    if not chapters:
        raise ValueError(f"Cannot write empty EPUB: {output_path}")

    output_path.parent.mkdir(parents=True, exist_ok=True)

    nav_body = (
        '<nav epub:type="toc" id="toc">\n'
        f"  <h1>{escape(metadata.title)}</h1>\n"
        f"{_render_nav_ol(toc, indent=2)}\n"
        "</nav>"
    )
    nav_xhtml = _wrap_xhtml("Table of Contents", metadata.language, nav_body, css_href="styles/reader.css")
    ET.fromstring(nav_xhtml.encode("utf-8"))

    counter = [0]
    play_order_by_href: dict[str, int] = {}
    ncx_xml = (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">\n'
        "  <head>\n"
        f'    <meta name="dtb:uid" content="{escape(metadata.identifier, quote=True)}" />\n'
        f'    <meta name="dtb:depth" content="{_toc_depth(toc)}" />\n'
        '    <meta name="dtb:totalPageCount" content="0" />\n'
        '    <meta name="dtb:maxPageNumber" content="0" />\n'
        "  </head>\n"
        f"  <docTitle><text>{escape(metadata.title)}</text></docTitle>\n"
        "  <navMap>\n"
        f"{_render_ncx_points(toc, counter, play_order_by_href, indent=4)}\n"
        "  </navMap>\n"
        "</ncx>\n"
    )
    ET.fromstring(ncx_xml.encode("utf-8"))

    manifest_items = [
        '    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav" />',
        '    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml" />',
        '    <item id="css" href="styles/reader.css" media-type="text/css" />',
    ]
    cover_arcname: str | None = None
    if cover_path is not None and cover_path.exists():
        cover_arcname = f"images/cover{cover_path.suffix.lower()}"
        manifest_items.append(
            f'    <item id="cover-image" href="{escape(cover_arcname, quote=True)}" '
            f'media-type="{_media_type(cover_path)}" properties="cover-image" />'
        )

    spine_items: list[str] = []
    rendered_chapters: list[tuple[str, bytes]] = []
    for idx, ch in enumerate(chapters, start=1):
        item_id = f"ch{idx:04d}"
        href = f"text/{ch.filename}"
        xhtml = _wrap_xhtml(ch.title, ch.lang or metadata.language, ch.body_xhtml)
        try:
            ET.fromstring(xhtml.encode("utf-8"))
        except ET.ParseError as err:
            raise ValueError(f"Invalid XHTML in {output_path.name}:{href}: {err}") from err
        rendered_chapters.append((f"OEBPS/{href}", xhtml.encode("utf-8")))
        manifest_items.append(
            f'    <item id="{item_id}" href="{escape(href, quote=True)}" media-type="application/xhtml+xml" />'
        )
        spine_items.append(f'    <itemref idref="{item_id}" />')

    if extra_files:
        for idx, (rel_href, (_, mime)) in enumerate(sorted(extra_files.items()), start=1):
            manifest_items.append(
                f'    <item id="extra{idx}" href="{escape(rel_href, quote=True)}" media-type="{escape(mime, quote=True)}" />'
            )

    css_text = READER_CSS
    embedded_font_entries: list[tuple[str, bytes]] = []
    if embed_fonts:
        font_rules: list[str] = []
        font_families: list[str] = []
        for idx, (family_name, font_path) in enumerate(embed_fonts, start=1):
            if not font_path.exists():
                continue
            rel_href = f"fonts/{font_path.name}"
            manifest_items.append(
                f'    <item id="font{idx}" href="{escape(rel_href, quote=True)}" media-type="{_media_type(font_path)}" />'
            )
            embedded_font_entries.append((f"OEBPS/{rel_href}", font_path.read_bytes()))
            font_rules.append(
                f'@font-face {{\n  font-family: "{family_name}";\n  src: url("../{rel_href}");\n  font-weight: normal;\n  font-style: normal;\n}}\n'
            )
            font_families.append(f'"{family_name}"')
        if font_rules:
            css_text = (
                '@charset "UTF-8";\n\n'
                + "\n".join(font_rules)
                + "\n"
                + READER_CSS.removeprefix('@charset "UTF-8";\n').replace(
                    'font-family: "Noto Serif", "Gentium Plus", Georgia, serif;',
                    f'font-family: {", ".join(font_families)}, "Noto Serif", Georgia, serif;',
                )
            )

    contrib_lines: list[str] = []
    if metadata.editor:
        contrib_lines.append(
            f'    <dc:contributor id="edt">{escape(metadata.editor)}</dc:contributor>\n'
            '    <meta refines="#edt" property="role" scheme="marc:relators">edt</meta>'
        )
    if metadata.translator:
        contrib_lines.append(
            f'    <dc:contributor id="trl">{escape(metadata.translator)}</dc:contributor>\n'
            '    <meta refines="#trl" property="role" scheme="marc:relators">trl</meta>'
        )
    desc_line = f"\n    <dc:description>{escape(metadata.description)}</dc:description>" if metadata.description else ""
    cover_meta = '\n    <meta name="cover" content="cover-image" />' if cover_arcname else ""

    opf_xml = (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="pub-id" '
        f'xml:lang="{escape(metadata.language)}">\n'
        '  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">\n'
        f'    <dc:identifier id="pub-id">{escape(metadata.identifier)}</dc:identifier>\n'
        f"    <dc:title>{escape(metadata.title)}</dc:title>\n"
        f"    <dc:creator>{escape(metadata.author)}</dc:creator>\n"
        f"    <dc:language>{escape(metadata.language)}</dc:language>\n"
        f"    <dc:rights>{escape(metadata.rights)}</dc:rights>\n"
        f'    <meta property="dcterms:modified">{MODIFIED_TIMESTAMP}</meta>\n'
        + ("\n".join(contrib_lines) + "\n" if contrib_lines else "")
        + (desc_line.lstrip("\n") + "\n" if desc_line else "")
        + (cover_meta.lstrip("\n") + "\n" if cover_meta else "")
        + "  </metadata>\n"
        "  <manifest>\n"
        + "\n".join(manifest_items)
        + "\n  </manifest>\n"
        '  <spine toc="ncx">\n'
        + "\n".join(spine_items)
        + "\n  </spine>\n"
        "</package>\n"
    )
    ET.fromstring(opf_xml.encode("utf-8"))

    container_xml = (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">\n'
        "  <rootfiles>\n"
        '    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml" />\n'
        "  </rootfiles>\n"
        "</container>\n"
    )

    with zipfile.ZipFile(output_path, "w") as zf:
        # EPUB spec: mimetype MUST be the first entry, uncompressed, with no extra field.
        zf.writestr(_zip_info("mimetype", zipfile.ZIP_STORED), b"application/epub+zip")
        zf.writestr(_zip_info("META-INF/container.xml"), container_xml.encode("utf-8"))
        zf.writestr(_zip_info("OEBPS/content.opf"), opf_xml.encode("utf-8"))
        zf.writestr(_zip_info("OEBPS/nav.xhtml"), nav_xhtml.encode("utf-8"))
        zf.writestr(_zip_info("OEBPS/toc.ncx"), ncx_xml.encode("utf-8"))
        zf.writestr(_zip_info("OEBPS/styles/reader.css"), css_text.encode("utf-8"))
        for arcname, font_bytes in embedded_font_entries:
            zf.writestr(_zip_info(arcname), font_bytes)
        if cover_arcname and cover_path is not None:
            zf.writestr(_zip_info(f"OEBPS/{cover_arcname}"), cover_path.read_bytes())
        for arcname, payload in rendered_chapters:
            zf.writestr(_zip_info(arcname), payload)
        if extra_files:
            for rel_href, (payload, _) in sorted(extra_files.items()):
                zf.writestr(_zip_info(f"OEBPS/{rel_href}"), payload)

    return output_path
