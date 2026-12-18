#!/usr/bin/env python3
"""Bundle ALOC question diagrams as local assets (idempotent).

Scans app/src/main/assets/alocpack/**/*.json, downloads every non-empty
``image`` URL into alocpack/images/{subject}_{year}_{id}.<ext>, and rewrites
only the ``image`` field to that relative asset path. Question text, options,
answers, ids and all other fields are left byte-for-byte untouched.

Usage: python scripts/fetch_aloc_images.py
"""

from __future__ import annotations

import json
import re
import time
import urllib.error
import urllib.request
from collections import Counter
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path
from urllib.parse import urlsplit

ROOT = Path(__file__).resolve().parents[1]
PACK = ROOT / "app" / "src" / "main" / "assets" / "alocpack"
IMAGES = PACK / "images"

MAGIC = {
    b"\x89PNG\r\n\x1a\n": ".png",
    b"\xff\xd8\xff": ".jpg",
    b"GIF87a": ".gif",
    b"GIF89a": ".gif",
    b"RIFF": ".webp",
}


def extension(url: str) -> str:
    suffix = Path(urlsplit(url).path).suffix.lower().lstrip(".")
    return suffix if suffix in {"png", "jpg", "jpeg", "gif", "webp"} else "png"


def valid_image(path: Path) -> bool:
    if not path.exists() or path.stat().st_size < 100:
        return False
    head = path.read_bytes()[:16]
    return any(head.startswith(magic) for magic in MAGIC)


def download(job: tuple[str, Path]) -> tuple[str, bool, str]:
    url, target = job
    if valid_image(target):
        return url, True, "cached"
    last = ""
    for attempt in range(3):
        try:
            request = urllib.request.Request(
                url, headers={"User-Agent": "Mozilla/5.0 (NaijaPrep offline pack builder)"}
            )
            with urllib.request.urlopen(request, timeout=30) as response:
                payload = response.read()
            if len(payload) < 100:
                raise ValueError("empty response")
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(payload)
            if not valid_image(target):
                target.unlink(missing_ok=True)
                raise ValueError("not a recognised image")
            return url, True, f"downloaded {len(payload)} bytes"
        except (urllib.error.URLError, OSError, ValueError) as exc:
            last = f"{type(exc).__name__}: {exc}"
            if attempt < 2:
                time.sleep(1.5 * (attempt + 1))
    return url, False, last


def main() -> None:
    IMAGES.mkdir(parents=True, exist_ok=True)
    files = sorted(p for p in PACK.rglob("*.json") if p.name != "manifest.json")
    jobs: dict[str, Path] = {}
    stats = Counter()

    for file in files:
        document = json.loads(file.read_text(encoding="utf-8"))
        subject, year = file.parent.name, file.stem
        for question in document.get("data", []):
            image = question.get("image")
            if image is None or not str(image).strip():
                stats["empty_image"] += 1
                continue
            url = str(image).strip()
            if not url.startswith(("http://", "https://")):
                stats["already_local"] += 1
                continue
            question_id = str(question.get("id", "unknown"))[:40]
            ext = extension(url)
            target = IMAGES / f"{subject}_{year}_{question_id}.{ext}"
            jobs[url] = target
            stats["remote_url"] += 1

    print(f"Scanned {len(files)} files: {stats['remote_url']} remote image URLs, "
          f"{stats['empty_image']} empty image fields, {stats['already_local']} already local.")

    failures: list[str] = []
    with ThreadPoolExecutor(max_workers=8) as pool:
        futures = [pool.submit(download, item) for item in jobs.items()]
        for future in as_completed(futures):
            url, ok, detail = future.result()
            if not ok:
                failures.append(f"{url} -> {detail}")

    # Rewrite only the quoted image value, preserving the original JSON formatting.
    rewritten = 0
    for file in files:
        original = file.read_text(encoding="utf-8")
        text = original
        for url, target in jobs.items():
            if ("\"" + url + "\"") in text and valid_image(target):
                text = text.replace("\"" + url + "\"", "\"" + target.relative_to(PACK).as_posix() + "\"")
        if text != original:
            file.write_text(text, encoding="utf-8")
            rewritten += 1

    print(f"Downloaded {sum(1 for p in jobs.values() if valid_image(p))}/{len(jobs)} images; "
          f"rewrote {rewritten} JSON files.")
    if failures:
        print(f"{len(failures)} FAILURES:")
        for line in failures[:20]:
            print(" ", line)
    else:
        print("No failures.")


if __name__ == "__main__":
    main()
