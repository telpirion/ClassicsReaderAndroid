#!/usr/bin/env python3
"""Stage and optionally upload remote EPUBs and catalog manifests to a GitHub Release."""

from __future__ import annotations

import argparse
import hashlib
import json
import pathlib
import shutil
import subprocess
import sys
import tempfile

from works_catalog import DIST_DIR

DEFAULT_REPO = "telpirion/ClassicsReaderAndroid"
DEFAULT_TAG = "catalog-v1"
DEFAULT_TITLE = "Classics Reader Downloadable Catalog (v1)"


def _sha256(path: pathlib.Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def collect_release_files(staging_dir: pathlib.Path) -> list[pathlib.Path]:
    staged: list[pathlib.Path] = []
    for app in ("latin", "greek"):
        app_dir = DIST_DIR / app
        cat_src = app_dir / "catalog.json"
        if not cat_src.exists():
            raise FileNotFoundError(f"Missing {cat_src}; run build_all.py first.")
        catalog = json.loads(cat_src.read_text(encoding="utf-8"))
        for work in catalog.get("works", []):
            if work.get("bundled", True):
                continue
            for key in ("original", "translation"):
                entry = work[key]
                src = app_dir / entry["file"]
                if not src.exists():
                    raise FileNotFoundError(f"Missing remote EPUB {src}")
                actual_size = src.stat().st_size
                actual_sha = _sha256(src)
                if actual_size != int(entry["sizeBytes"]):
                    raise ValueError(f"Size mismatch for {src}: {actual_size} != {entry['sizeBytes']}")
                if actual_sha != entry["sha256"]:
                    raise ValueError(f"SHA-256 mismatch for {src}: {actual_sha} != {entry['sha256']}")
                dst = staging_dir / src.name
                shutil.copy2(src, dst)
                staged.append(dst)
        cat_dst = staging_dir / f"{app}-catalog.json"
        shutil.copy2(cat_src, cat_dst)
        staged.append(cat_dst)
    return sorted(staged, key=lambda p: p.name)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", default=DEFAULT_REPO, help="GitHub owner/repo")
    parser.add_argument("--tag", default=DEFAULT_TAG, help="Release tag name")
    parser.add_argument("--title", default=DEFAULT_TITLE, help="Release title (used on create)")
    parser.add_argument("--execute", action="store_true", help="Upload assets via `gh` (default is dry-run)")
    args = parser.parse_args()

    with tempfile.TemporaryDirectory() as td:
        staged = collect_release_files(pathlib.Path(td))
        total_bytes = sum(p.stat().st_size for p in staged)
        print(f"Verified {len(staged)} release assets ({total_bytes / 1e6:.2f} MB total):")
        for p in staged:
            print(f"  - {p.name} ({p.stat().st_size:,} B)")

        if not args.execute:
            print(f"\nDry run. Re-run with --execute to publish to {args.repo} tag '{args.tag}'.")
            return 0

        view = subprocess.run(
            ["gh", "release", "view", args.tag, "--repo", args.repo],
            capture_output=True,
            text=True,
        )
        if view.returncode == 0:
            cmd = ["gh", "release", "upload", args.tag, "--repo", args.repo, "--clobber", *(str(p) for p in staged)]
        else:
            notes = (
                "Downloadable EPUB 3.3 book pairs and catalog manifests for Latin Reader and Greek Reader.\n\n"
                "Texts are sourced from the Perseus Digital Library and PerseusDL/canonical-greekLit under "
                "Creative Commons Attribution-ShareAlike (CC BY-SA) licenses."
            )
            cmd = [
                "gh", "release", "create", args.tag,
                "--repo", args.repo,
                "--title", args.title,
                "--notes", notes,
                "--latest=false",
                *(str(p) for p in staged),
            ]
        print("Running:", " ".join(cmd[:8]), f"... ({len(staged)} files)")
        return subprocess.run(cmd).returncode


if __name__ == "__main__":
    sys.exit(main())
