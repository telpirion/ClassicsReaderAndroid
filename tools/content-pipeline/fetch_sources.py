#!/usr/bin/env python3
"""Fetch upstream Perseus TEI XML sources (CC-BY-SA) into tools/content-pipeline/sources/."""

from __future__ import annotations

import gzip
import hashlib
import http.client
import json
import pathlib
import subprocess
import time
import urllib.error
import urllib.request
from datetime import datetime, timezone

PIPELINE_DIR = pathlib.Path(__file__).resolve().parent
REPO_ROOT = PIPELINE_DIR.parent.parent
SOURCES_DIR = PIPELINE_DIR / "sources"
MANIFEST_PATH = SOURCES_DIR / "MANIFEST.json"

GREEKLIT_BASE = "https://raw.githubusercontent.com/PerseusDL/canonical-greekLit/master/data"
PERSEUS_DL = "https://www.perseus.tufts.edu/hopper/dltext?doc="

SINGLE_DOWNLOADS: dict[str, list[str]] = {
    "allen_and_greenough.xml": [
        f"{PERSEUS_DL}Perseus%3Atext%3A1999.04.0001",
    ],
    "aristotle_politics_grc.xml": [
        f"{GREEKLIT_BASE}/tlg0086/tlg035/tlg0086.tlg035.perseus-grc2.xml",
        f"{GREEKLIT_BASE}/tlg0086/tlg035/tlg0086.tlg035.perseus-grc1.xml",
    ],
    "herodotus_grc.xml": [
        f"{GREEKLIT_BASE}/tlg0016/tlg001/tlg0016.tlg001.perseus-grc2.xml",
        f"{GREEKLIT_BASE}/tlg0016/tlg001/tlg0016.tlg001.perseus-grc1.xml",
    ],
    "plato_republic_grc.xml": [
        f"{GREEKLIT_BASE}/tlg0059/tlg030/tlg0059.tlg030.perseus-grc2.xml",
        f"{GREEKLIT_BASE}/tlg0059/tlg030/tlg0059.tlg030.perseus-grc1.xml",
    ],
}

# English translations previously tracked at 8bd755d before Phase 0 cleanup.
GIT_EXPORTS: dict[str, tuple[str, str]] = {
    "herodotus_eng.xml": ("8bd755d", "greekreader/src/main/res/raw/hdt_eng.xml"),
    "plato_republic_eng.xml": ("8bd755d", "greekreader/src/main/res/raw/plat_rep_eng.xml"),
}

USER_AGENT = "ClassicsReaderAndroid-ContentPipeline/1.0"


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def download_first(urls: list[str], dest: pathlib.Path, retries: int = 3) -> dict:
    last_err: Exception | None = None
    for url in urls:
        for attempt in range(retries):
            req = urllib.request.Request(
                url,
                headers={"User-Agent": USER_AGENT, "Accept-Encoding": "gzip"},
            )
            try:
                with urllib.request.urlopen(req, timeout=60) as resp:
                    raw = resp.read()
                    if resp.headers.get("Content-Encoding", "").lower() == "gzip":
                        data = gzip.decompress(raw)
                    else:
                        data = raw
                if not data.lstrip().startswith(b"<"):
                    raise ValueError(f"Non-XML response from {url} (starts with {data[:40]!r})")
                dest.parent.mkdir(parents=True, exist_ok=True)
                dest.write_bytes(data)
                return {
                    "source": url,
                    "sizeBytes": len(data),
                    "sha256": sha256_bytes(data),
                }
            except (urllib.error.URLError, http.client.HTTPException, OSError, ValueError) as err:
                last_err = err
                if attempt + 1 < retries:
                    time.sleep(1.5 * (attempt + 1))
    raise RuntimeError(f"Failed to download {dest.name}: {last_err}")


def main() -> None:
    SOURCES_DIR.mkdir(parents=True, exist_ok=True)
    records: dict[str, dict] = {}

    for rel, urls in SINGLE_DOWNLOADS.items():
        dest = SOURCES_DIR / rel
        if dest.exists() and dest.stat().st_size > 1000:
            data = dest.read_bytes()
            records[rel] = {"source": urls[0], "sizeBytes": len(data), "sha256": sha256_bytes(data), "cached": True}
            print(f"CACHED {rel} ({len(data):,} B)")
        else:
            rec = download_first(urls, dest)
            records[rel] = rec
            print(f"FETCH  {rel} ({rec['sizeBytes']:,} B) <- {rec['source']}")

    for i in range(1, 35):
        tlg = f"tlg{i:03d}"
        rel = f"lysias/tlg0540.{tlg}.xml"
        dest = SOURCES_DIR / rel
        urls = [
            f"{GREEKLIT_BASE}/tlg0540/{tlg}/tlg0540.{tlg}.perseus-grc2.xml",
            f"{GREEKLIT_BASE}/tlg0540/{tlg}/tlg0540.{tlg}.perseus-grc1.xml",
        ]
        if dest.exists() and dest.stat().st_size > 500:
            data = dest.read_bytes()
            records[rel] = {"source": urls[0], "sizeBytes": len(data), "sha256": sha256_bytes(data), "cached": True}
        else:
            rec = download_first(urls, dest)
            records[rel] = rec
    lys_count = sum(1 for k in records if k.startswith("lysias/"))
    lys_bytes = sum(records[k]["sizeBytes"] for k in records if k.startswith("lysias/"))
    print(f"OK     lysias ({lys_count} speeches, {lys_bytes:,} B)")

    for rel, (rev, git_path) in GIT_EXPORTS.items():
        dest = SOURCES_DIR / rel
        data = subprocess.check_output(["git", "-C", str(REPO_ROOT), "show", f"{rev}:{git_path}"])
        dest.write_bytes(data)
        records[rel] = {"source": f"git:{rev}:{git_path}", "sizeBytes": len(data), "sha256": sha256_bytes(data)}
        print(f"GIT    {rel} ({len(data):,} B) <- {rev}:{git_path}")

    manifest = {
        "fetchedAt": datetime.now(timezone.utc).isoformat(),
        "files": records,
    }
    MANIFEST_PATH.write_text(json.dumps(manifest, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(f"Wrote {MANIFEST_PATH} ({len(records)} files)")


if __name__ == "__main__":
    main()
