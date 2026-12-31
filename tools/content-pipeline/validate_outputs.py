#!/usr/bin/env python3
"""Validate generated EPUB 3.3 archives (plus optional epubcheck) and SQLite dictionaries."""

from __future__ import annotations

import concurrent.futures
import gzip
import json
import pathlib
import posixpath
import re
import shutil
import sqlite3
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET
import zipfile

from beta_code import count_non_nfc_chars
from works_catalog import DIST_DIR, SOURCES_DIR

OPF_NS = "http://www.idpf.org/2007/opf"
CONTAINER_NS = "urn:oasis:names:tc:opendocument:xmlns:container"
HTML_NUM_ENTITY_RE = re.compile(r"&#x?[0-9a-fA-F]+;")
BETA_CODE_ARTIFACT_RE = re.compile(r"[*][)(/\\=+|]*[A-Za-z]|[A-Za-z][)(/\\=+|]{1,3}[A-Za-z]?")
RAW_ENTITY_RE = re.compile(r"&(?!amp;|lt;|gt;|quot;|apos;|#)[A-Za-z][A-Za-z0-9._-]*;")


def validate_epub(epub_path: pathlib.Path, *, check_nfc: bool = True) -> list[str]:
    errors: list[str] = []
    with zipfile.ZipFile(epub_path, "r") as zf:
        infos = zf.infolist()
        if not infos or infos[0].filename != "mimetype":
            errors.append("mimetype must be the first ZIP entry")
        else:
            if infos[0].compress_type != zipfile.ZIP_STORED:
                errors.append("mimetype must be uncompressed (ZIP_STORED)")
            if zf.read("mimetype") != b"application/epub+zip":
                errors.append("mimetype payload must be exact 'application/epub+zip'")

        names = set(zf.namelist())
        if "META-INF/container.xml" not in names:
            return errors + ["missing META-INF/container.xml"]

        container = ET.fromstring(zf.read("META-INF/container.xml"))
        rf = container.find(f".//{{{CONTAINER_NS}}}rootfile")
        if rf is None or not rf.attrib.get("full-path"):
            return errors + ["missing rootfile in container.xml"]
        opf_path = rf.attrib["full-path"]
        if opf_path not in names:
            return errors + [f"missing OPF {opf_path}"]
        opf_dir = posixpath.dirname(opf_path)

        opf = ET.fromstring(zf.read(opf_path))
        manifest: dict[str, tuple[str, str]] = {}
        for item in opf.findall(f".//{{{OPF_NS}}}manifest/{{{OPF_NS}}}item"):
            iid = item.attrib.get("id", "")
            href = item.attrib.get("href", "")
            mtype = item.attrib.get("media-type", "")
            full = posixpath.normpath(posixpath.join(opf_dir, href))
            if full not in names:
                errors.append(f"manifest item '{iid}' missing in ZIP: {full}")
            manifest[iid] = (full, mtype)

        spine_refs = [
            ir.attrib.get("idref", "")
            for ir in opf.findall(f".//{{{OPF_NS}}}spine/{{{OPF_NS}}}itemref")
        ]
        if not spine_refs:
            errors.append("empty spine")
        for ref in spine_refs:
            if ref not in manifest:
                errors.append(f"spine idref '{ref}' not in manifest")

        # Parse all XHTML docs, collect IDs, verify no duplicate IDs or broken internal links.
        ids_by_file: dict[str, set[str]] = {}
        links_to_check: list[tuple[str, str]] = []
        for full, mtype in manifest.values():
            if mtype != "application/xhtml+xml" or full not in names:
                continue
            text = zf.read(full).decode("utf-8")
            if check_nfc:
                non_nfc = count_non_nfc_chars(text)
                if non_nfc > 0:
                    errors.append(f"{full} contains {non_nfc} non-NFC code points")
            if RAW_ENTITY_RE.search(text):
                errors.append(f"{full} contains unresolved named XML entity")
            try:
                doc = ET.fromstring(text.encode("utf-8"))
            except ET.ParseError as err:
                errors.append(f"{full} invalid XHTML: {err}")
                continue
            if epub_path.name.endswith("_grc.epub") and full.startswith("OEBPS/text/"):
                body_el = doc.find(".//{http://www.w3.org/1999/xhtml}body")
                if body_el is not None:
                    # Check body text outside headings for leaked Perseus Beta Code.
                    for p_el in body_el.iter("{http://www.w3.org/1999/xhtml}p"):
                        p_txt = "".join(p_el.itertext())
                        if BETA_CODE_ARTIFACT_RE.search(p_txt):
                            errors.append(f"{full} contains leaked Beta Code: {p_txt[:80]!r}")
                            break
            doc_ids: set[str] = set()
            for el in doc.iter():
                eid = el.attrib.get("id")
                if eid:
                    if eid in doc_ids:
                        errors.append(f"{full} duplicate id='{eid}'")
                    doc_ids.add(eid)
                href = el.attrib.get("href")
                if href and not href.startswith(("http://", "https://", "mailto:")):
                    links_to_check.append((full, href))
            ids_by_file[full] = doc_ids

        for src_file, href in links_to_check:
            path_part, _, frag = href.partition("#")
            target = src_file if not path_part else posixpath.normpath(posixpath.join(posixpath.dirname(src_file), path_part))
            if target not in names:
                errors.append(f"{src_file} broken link href='{href}' -> {target}")
            elif frag and target in ids_by_file and frag not in ids_by_file[target]:
                errors.append(f"{src_file} broken anchor href='{href}'")

        # Check grammar sections.json if embedded.
        sec_path = posixpath.normpath(posixpath.join(opf_dir, "sections.json"))
        if sec_path in names:
            sec_map = json.loads(zf.read(sec_path).decode("utf-8"))
            if not sec_map:
                errors.append("sections.json is empty")
            for k, v in sec_map.items():
                p_part, _, frag = v.partition("#")
                target = posixpath.normpath(posixpath.join(opf_dir, p_part))
                if target not in ids_by_file or (frag and frag not in ids_by_file[target]):
                    errors.append(f"sections.json['{k}']='{v}' does not resolve")

    return errors


def validate_dictionary(gz_path: pathlib.Path, *, is_greek: bool) -> list[str]:
    errors: list[str] = []
    with tempfile.TemporaryDirectory() as td:
        db_path = pathlib.Path(td) / "dict.db"
        with gzip.open(gz_path, "rb") as gz:
            db_path.write_bytes(gz.read())
        conn = sqlite3.connect(db_path)
        try:
            res = conn.execute("PRAGMA integrity_check").fetchone()
            if res != ("ok",):
                errors.append(f"integrity_check failed: {res}")
            n_entries = conn.execute("SELECT COUNT(*) FROM entries").fetchone()[0]
            n_toc = conn.execute("SELECT COUNT(*) FROM toc_prefix").fetchone()[0]
            toc_sum = conn.execute("SELECT SUM(entry_count) FROM toc_prefix").fetchone()[0]
            if n_entries < 1000:
                errors.append(f"unexpectedly low entry count: {n_entries}")
            if n_toc < 100:
                errors.append(f"unexpectedly low toc_prefix count: {n_toc}")
            if toc_sum != n_entries:
                errors.append(f"toc_prefix sum {toc_sum} != entries {n_entries}")

            # Verify sample lookup & NFC on headwords.
            probe = "λογ" if is_greek else "fac"
            hi = probe[:-1] + chr(ord(probe[-1]) + 1)
            hits = conn.execute(
                "SELECT headword FROM entries WHERE headword_normalized >= ? AND headword_normalized < ? LIMIT 5",
                (probe, hi),
            ).fetchall()
            if not hits:
                errors.append(f"prefix query '{probe}' returned 0 hits")

            bad_nfc = 0
            bad_artifacts = 0
            for (hw, body) in conn.execute("SELECT headword, body_html FROM entries"):
                bad_nfc += count_non_nfc_chars(hw) + count_non_nfc_chars(body)
                if is_greek:
                    stripped = HTML_NUM_ENTITY_RE.sub("", body)
                    if (
                        "failing on lembuf" in stripped
                        or "#skipped" in stripped
                        or "#skirred" in stripped
                        or "#" in stripped
                        or "\\" in stripped
                    ):
                        bad_artifacts += 1
            if bad_nfc > 0:
                errors.append(f"dictionary contains {bad_nfc} non-NFC code points")
            if bad_artifacts > 0:
                errors.append(f"dictionary contains {bad_artifacts} entries with unresolved upstream artifacts")
        finally:
            conn.close()
    return errors


def find_epubcheck_cmd() -> list[str] | None:
    """Return command prefix to invoke EPUBCheck (PATH binary or local jar in sources/)."""
    binary = shutil.which("epubcheck")
    if binary:
        return [binary]
    java_bin = shutil.which("java")
    if java_bin and SOURCES_DIR.exists():
        jars = sorted(SOURCES_DIR.glob("epubcheck-*/epubcheck.jar"), reverse=True)
        if jars:
            return [java_bin, "-jar", str(jars[0])]
    return None


def main() -> int:
    total_errors = 0
    epubcheck_cmd = find_epubcheck_cmd()
    epubs = sorted(DIST_DIR.rglob("*.epub"))

    def _check_one(ep: pathlib.Path) -> tuple[pathlib.Path, list[str], str]:
        errs = validate_epub(ep)
        if errs or not epubcheck_cmd:
            return (ep, errs, "")
        proc = subprocess.run(epubcheck_cmd + ["-q", str(ep)], capture_output=True, text=True)
        if proc.returncode != 0:
            msg = (proc.stderr.strip() or proc.stdout.strip())[:240]
            return (ep, [], msg or f"epubcheck exited {proc.returncode}")
        return (ep, [], "")

    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as ex:
        for ep, errs, ec_err in ex.map(_check_one, epubs):
            if errs:
                print(f"FAIL   {ep.relative_to(DIST_DIR)}: {errs[:5]}")
                total_errors += len(errs)
            elif ec_err:
                print(f"FAIL   epubcheck {ep.relative_to(DIST_DIR)}: {ec_err}")
                total_errors += 1
            else:
                print(f"VALID  {ep.relative_to(DIST_DIR)}")

    for app, fname, is_greek in [("latin", "lewis.db.gz", False), ("greek", "ml.db.gz", True)]:
        gz = DIST_DIR / app / fname
        if not gz.exists():
            print(f"FAIL   missing {gz}")
            total_errors += 1
            continue
        errs = validate_dictionary(gz, is_greek=is_greek)
        if errs:
            print(f"FAIL   {app}/{fname}: {errs}")
            total_errors += len(errs)
        else:
            print(f"VALID  {app}/{fname}")

    if epubcheck_cmd:
        print(f"OK     epubcheck verified {len(epubs)} EPUBs via {' '.join(epubcheck_cmd)}")
    else:
        print("NOTE   epubcheck not found on PATH or sources/; ran built-in strict EPUB 3 validator only.")
    return 1 if total_errors else 0


if __name__ == "__main__":
    sys.exit(main())
