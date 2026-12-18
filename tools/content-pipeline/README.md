# Classics Reader Offline Content Pipeline

Pure Python 3 standard-library pipeline (no `pip install` required) that produces:

- **EPUB 3.3 books** (`dist/{latin,greek}/books/{id}_{lang}.epub`) for all 9 Latin pairs and 7 Greek pairs (5 bundled + Herodotus & Plato's *Republic*), with stable canonical anchor IDs (`b{book}-c{ch}-s{sec}`, `b{book}-l{line}`, `b{book}-k{card}`).
- **EPUB 3.3 grammars** (`dist/greek/smyth.epub`, `dist/latin/allen_and_greenough.epub`) with nested TOC, HTML paradigm tables, resolved cross-chapter `§` links, and embedded `OEBPS/sections.json` jump indexes.
- **Pre-indexed SQLite dictionaries** (`dist/latin/lewis.db.gz`, `dist/greek/ml.db.gz`) compatible with Android API 24+ (B-tree indexes on `headword_normalized`, `betacode`, and `prefix3`, plus `toc_prefix` for 3-letter TOC browsing).
- **Catalog manifests** (`dist/{latin,greek}/catalog.json`) with byte sizes and SHA-256 digests.

All stored Greek polytonic text is normalized to **1-to-1 precomposed UTF-8 (Unicode NFC)** using standard *tonos* (not Greek Extended *oxia*), with zero Beta Code remaining.

## Usage

```bash
cd tools/content-pipeline
python3 fetch_sources.py     # downloads Perseus TEI XMLs into sources/ (gitignored)
python3 build_all.py         # updates repo XMLs/JSON, builds EPUBs + SQLite + catalogs, validates
python3 build_all.py --catalogs-only  # refreshes catalog.json (with GitHub Releases URLs) from dist/
python3 publish_release.py   # dry-run stages & verifies SHA-256 of remote EPUBs + manifests (--execute uploads via gh)
python3 -m unittest          # runs test_pipeline.py
```

If `epubcheck` is installed on `PATH` or extracted under `sources/epubcheck-*/epubcheck.jar` (with `java` available), `validate_outputs.py` runs it in addition to the built-in strict EPUB 3 validator.

## Attribution

Upstream texts, grammars, and lexica are sourced from the [Perseus Digital Library](https://www.perseus.tufts.edu/hopper/opensource) and [PerseusDL/canonical-greekLit](https://github.com/PerseusDL/canonical-greekLit) under Creative Commons Attribution-ShareAlike (CC BY-SA) licenses.
