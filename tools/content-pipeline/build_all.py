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

CATALOG_VERSION = 2
DEFAULT_BASE_URL = "https://github.com/telpirion/ClassicsReaderAndroid/releases/download/catalog-v1"


def _sha256(path: pathlib.Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def _file_entry(
    path: pathlib.Path,
    app_dir: pathlib.Path,
    *,
    base_url: str | None = None,
    flat_urls: bool = True,
) -> dict:
    rel = path.relative_to(app_dir).as_posix()
    entry: dict = {
        "file": rel,
        "sizeBytes": path.stat().st_size,
        "sha256": _sha256(path),
    }
    if base_url:
        suffix = path.name if flat_urls else rel
        entry["url"] = f"{base_url.rstrip('/')}/{suffix}"
    return entry


def write_catalogs(
    books: list[tuple[WorkSpec, pathlib.Path, pathlib.Path]],
    grammars: dict[str, tuple[pathlib.Path, int, int]],
    dictionaries: dict[str, tuple[pathlib.Path, int, int, int]],
    *,
    base_url: str = DEFAULT_BASE_URL,
    flat_urls: bool = True,
    dist_dir: pathlib.Path = DIST_DIR,
) -> None:
    by_app: dict[str, list[dict]] = {"latin": [], "greek": []}
    for spec, src_epub, eng_epub in books:
        app_dir = dist_dir / spec.app
        file_base = None if spec.bundled else base_url
        entry: dict = {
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
            "original": _file_entry(src_epub, app_dir, base_url=file_base, flat_urls=flat_urls),
            "translation": _file_entry(eng_epub, app_dir, base_url=file_base, flat_urls=flat_urls),
        }
        if spec.description:
            entry["description"] = spec.description
        by_app[spec.app].append(entry)

    for app in ("latin", "greek"):
        app_dir = dist_dir / app
        catalog: dict = {
            "catalogVersion": CATALOG_VERSION,
            "app": app,
            "baseUrl": base_url.rstrip("/"),
            "flatAssets": flat_urls,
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


def _load_existing_outputs() -> tuple[
    list[tuple[WorkSpec, pathlib.Path, pathlib.Path]],
    dict[str, tuple[pathlib.Path, int, int]],
    dict[str, tuple[pathlib.Path, int, int, int]],
]:
    from works_catalog import WORKS

    books: list[tuple[WorkSpec, pathlib.Path, pathlib.Path]] = []
    for spec in WORKS:
        app_dir = DIST_DIR / spec.app / "books"
        src = app_dir / f"{spec.id}_{spec.source_lang}.epub"
        eng = app_dir / f"{spec.id}_en.epub"
        if not src.exists() or not eng.exists():
            raise FileNotFoundError(f"Missing built EPUB for {spec.id}: {src} / {eng}")
        books.append((spec, src, eng))

    grammars: dict[str, tuple[pathlib.Path, int, int]] = {}
    dictionaries: dict[str, tuple[pathlib.Path, int, int, int]] = {}
    for app in ("latin", "greek"):
        cat_path = DIST_DIR / app / "catalog.json"
        if cat_path.exists():
            existing = json.loads(cat_path.read_text(encoding="utf-8"))
            if "grammar" in existing:
                g = existing["grammar"]
                grammars[app] = (DIST_DIR / app / g["file"], int(g["chapters"]), int(g["indexedSections"]))
            if "dictionary" in existing:
                d = existing["dictionary"]
                dictionaries[app] = (
                    DIST_DIR / app / d["file"],
                    int(d["entryCount"]),
                    int(d["prefixCount"]),
                    int(d["uncompressedBytes"]),
                )
    return books, grammars, dictionaries


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--skip-prepare", action="store_true", help="Skip updating repo raw XML/JSON files from sources/")
    parser.add_argument("--skip-validate", action="store_true", help="Skip output validation")
    parser.add_argument("--catalogs-only", action="store_true", help="Regenerate catalog.json files from existing dist/ outputs")
    parser.add_argument("--base-url", default=DEFAULT_BASE_URL, help="HTTPS base URL for downloadable remote EPUBs")
    parser.add_argument("--nested-urls", action="store_true", help="Preserve relative subdirectories in remote URLs (for R2/GCS/Pages)")
    args = parser.parse_args()

    if args.catalogs_only:
        books, grammars, dictionaries = _load_existing_outputs()
    else:
        if not args.skip_prepare:
            prepare_repo_xmls()
        books = build_all_books()
        grammars = build_all_grammars()
        dictionaries = build_all_dictionaries()
    write_catalogs(books, grammars, dictionaries, base_url=args.base_url, flat_urls=not args.nested_urls)

    if not args.skip_validate and not args.catalogs_only:
        return validate_all()
    return 0


if __name__ == "__main__":
    sys.exit(main())
