#!/usr/bin/env python3
"""Run the full offline Classics Reader content pipeline and emit catalog.json manifests."""

from __future__ import annotations

import argparse
import hashlib
import json
import pathlib
import sys

from build_dictionaries import build_all_dictionaries
from build_epubs import build_all_books
from build_grammars import build_all_grammars
from prepare_repo_xmls import main as prepare_repo_xmls
from validate_outputs import main as validate_all
from works_catalog import DIST_DIR, WorkSpec

CATALOG_VERSION = 1


def _sha256(path: pathlib.Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def _file_entry(path: pathlib.Path, app_dir: pathlib.Path) -> dict:
    return {
        "file": path.relative_to(app_dir).as_posix(),
        "sizeBytes": path.stat().st_size,
        "sha256": _sha256(path),
    }


def write_catalogs(
    books: list[tuple[WorkSpec, pathlib.Path, pathlib.Path]],
    grammars: dict[str, tuple[pathlib.Path, int, int]],
    dictionaries: dict[str, tuple[pathlib.Path, int, int, int]],
) -> None:
    by_app: dict[str, list[dict]] = {"latin": [], "greek": []}
    for spec, src_epub, eng_epub in books:
        app_dir = DIST_DIR / spec.app
        by_app[spec.app].append(
            {
                "id": spec.id,
                "version": 1,
                "bundled": spec.bundled,
                "workType": spec.work_type,
                "title": spec.title,
                "author": spec.author,
                "englishTitle": spec.english_title,
                "englishAuthor": spec.english_author,
                "editor": spec.editor,
                "translator": spec.translator,
                "cover": spec.cover.name,
                "sourceLang": spec.source_lang,
                "original": _file_entry(src_epub, app_dir),
                "translation": _file_entry(eng_epub, app_dir),
            }
        )

    for app in ("latin", "greek"):
        app_dir = DIST_DIR / app
        catalog: dict = {
            "catalogVersion": CATALOG_VERSION,
            "app": app,
            "works": by_app[app],
        }
        if app in grammars:
            g_path, n_ch, n_sec = grammars[app]
            catalog["grammar"] = {
                **_file_entry(g_path, app_dir),
                "chapters": n_ch,
                "indexedSections": n_sec,
            }
        if app in dictionaries:
            d_path, n_entries, n_prefix, raw_b = dictionaries[app]
            catalog["dictionary"] = {
                **_file_entry(d_path, app_dir),
                "uncompressedBytes": raw_b,
                "entryCount": n_entries,
                "prefixCount": n_prefix,
            }
        out_path = app_dir / "catalog.json"
        out_path.write_text(json.dumps(catalog, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        print(f"CAT    {app}/catalog.json ({len(by_app[app])} works)")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--skip-prepare", action="store_true", help="Skip updating repo raw XML/JSON files from sources/")
    parser.add_argument("--skip-validate", action="store_true", help="Skip output validation")
    args = parser.parse_args()

    if not args.skip_prepare:
        prepare_repo_xmls()
    books = build_all_books()
    grammars = build_all_grammars()
    dictionaries = build_all_dictionaries()
    write_catalogs(books, grammars, dictionaries)

    if not args.skip_validate:
        return validate_all()
    return 0


if __name__ == "__main__":
    sys.exit(main())
