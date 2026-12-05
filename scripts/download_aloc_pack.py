#!/usr/bin/env python3
"""
Download the full ALOC JAMB UTME past-question pack into the Android app's assets.

Output: app/src/main/assets/alocpack/<subject>/<year>.json
Each file holds the raw ALOC `data` array so the app's existing
AlocApiService.parseAlocResponse() can map it into Room unchanged.

Tokens are NEVER stored in this script. Supply them via:
  - ALOC_ACCESS_TOKEN   (comma-separated for rotation), or
  - --token TOKEN       (repeatable)

Examples:
  python scripts/download_aloc_pack.py --dry-run
  python scripts/download_aloc_pack.py --token <your-token>
  ALOC_ACCESS_TOKEN=<t1>,<t2> python scripts/download_aloc_pack.py --force
"""

from __future__ import annotations

import argparse
import json
import os
import random
import sys
import time
from datetime import datetime, timezone
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import Request, urlopen

BASE_URL = "https://questions.aloc.com.ng/api/v2/m"
V1_BASE_URL = "https://dev.aloc.com.ng/api/v1"
V1_SUBJECT_SLUGS = {
    "english": "english-language",
    "literature": "literature-in-english",
    "agric": "agricultural-science",
}
MAX_V1_PAGES = 8
TOKEN_FILE = Path(__file__).with_name(".aloc_token")
# Strict JAMB core whitelist — all other subjects are excluded app-wide.
DEFAULT_SUBJECTS = ["english", "mathematics", "physics", "biology", "chemistry"]
DEFAULT_YEARS = list(range(2015, 2025))  # pinned 2015-2024 per project decision
# ALOC has no biology rows in the current decade; its archive ends at 2012.
LEGACY_BIOLOGY_YEARS = list(range(2001, 2015))
ENGLISH_TARGET = 60
OTHER_TARGET = 40
MAX_TOP_UP_CALLS = 3
THROTTLE_SECONDS = 1.20
RATE_LIMIT_COOLDOWN_SECONDS = 65
RETRY_ATTEMPTS = 3
AUTH_ERROR_CODES = {401, 403, 406, 429}
RETRYABLE_CODES = {500, 502, 503, 504}
USER_AGENT = "NaijaPrep-ALOC-Pack/1.0 (+offline question bundler)"


def log(msg: str) -> None:
    print(msg, flush=True)


class KeyRing:
    """Rotates through tokens when one is rejected or rate-limited."""

    def __init__(self, tokens: list[str]):
        self.tokens = list(dict.fromkeys(t.strip() for t in tokens if t.strip()))
        self.index = 0
        self.cooldown_until: dict[str, float] = {}

    def current(self) -> str | None:
        if not self.tokens:
            return None
        return self.tokens[self.index % len(self.tokens)]

    def rotate(self, seconds: int = 60) -> None:
        tok = self.current()
        if tok:
            self.cooldown_until[tok] = time.time() + seconds
        self.index += 1

    def retire(self) -> None:
        """Drop a key permanently once its credit quota is exhausted."""
        token = self.current()
        if token in self.tokens:
            self.tokens.remove(token)
        self.cooldown_until.pop(token, None)
        if self.index >= len(self.tokens):
            self.index = 0

    def any_ready(self) -> bool:
        now = time.time()
        return any(self.cooldown_until.get(t, 0) <= now for t in self.tokens)

    def wait_for_ready(self) -> None:
        """Block until at least one token is out of its rate-limit cooldown."""
        while not self.any_ready():
            wait = min(self.cooldown_until.values()) - time.time()
            if wait <= 0:
                break
            log(f"RATE LIMIT: waiting {int(wait) + 1}s before the next request...")
            time.sleep(wait + 1)


def aloc_get(token: str, subject: str, year: int, timeout: float) -> list[dict]:
    """One ALOC request; returns the `data` array. Raises on hard failure."""
    url = BASE_URL + "?" + urlencode(
        {"subject": subject, "year": year, "type": "utme"}
    )
    request = Request(
        url,
        headers={
            "AccessToken": token,
            "Accept": "application/json",
            "User-Agent": USER_AGENT,
        },
        method="GET",
    )
    last_error: Exception | None = None
    for attempt in range(1, RETRY_ATTEMPTS + 1):
        try:
            with urlopen(request, timeout=timeout) as response:
                payload = json.loads(response.read().decode("utf-8"))
            data = payload.get("data") if isinstance(payload, dict) else None
            if isinstance(data, dict):
                data = [data]
            return [x for x in (data or []) if isinstance(x, dict)]
        except HTTPError as exc:
            body = ""
            try:
                body = exc.read().decode("utf-8", "replace")[:300]
            except Exception:
                pass
            if exc.code in AUTH_ERROR_CODES:
                raise RuntimeError(f"AUTH_{exc.code}: {body}") from exc
            if exc.code in RETRYABLE_CODES and attempt < RETRY_ATTEMPTS:
                last_error = RuntimeError(f"HTTP_{exc.code}: {body}")
                time.sleep(0.5 * (2 ** (attempt - 1)) + random.uniform(0, 0.25))
                continue
            raise RuntimeError(f"HTTP_{exc.code}: {body}") from exc
        except (URLError, TimeoutError, OSError) as exc:
            last_error = exc
            if attempt < RETRY_ATTEMPTS:
                time.sleep(0.5 * (2 ** (attempt - 1)) + random.uniform(0, 0.25))
                continue
            raise RuntimeError(f"NETWORK: {exc}") from exc
    raise RuntimeError(f"FAILED: {last_error}")


def v1_get(token: str, path: str, params: dict | None = None, timeout: float = 30.0) -> dict:
    """One dev/v1 request using the MCP server's X-API-Key auth."""
    url = V1_BASE_URL + path
    if params:
        url += "?" + urlencode({k: v for k, v in params.items() if v is not None})
    request = Request(
        url,
        headers={
            "X-API-Key": token,
            "Accept": "application/json",
            "X-Client-Type": "mcp",
            "X-Is-Agent": "true",
            "User-Agent": USER_AGENT,
        },
        method="GET",
    )
    last_error: Exception | None = None
    for attempt in range(1, RETRY_ATTEMPTS + 1):
        try:
            with urlopen(request, timeout=timeout) as response:
                return json.loads(response.read().decode("utf-8"))
        except HTTPError as exc:
            body = ""
            try:
                body = exc.read().decode("utf-8", "replace")[:250]
            except Exception:
                pass
            if exc.code in AUTH_ERROR_CODES:
                raise RuntimeError(f"AUTH_{exc.code}: {body}") from exc
            last_error = RuntimeError(f"HTTP_{exc.code}: {body}")
            if attempt < RETRY_ATTEMPTS:
                time.sleep(0.5 * (2 ** (attempt - 1)) + random.uniform(0, 0.25))
                continue
            raise last_error from exc
        except (URLError, TimeoutError, OSError) as exc:
            last_error = exc
            if attempt < RETRY_ATTEMPTS:
                time.sleep(0.5 * (2 ** (attempt - 1)) + random.uniform(0, 0.25))
                continue
            raise RuntimeError(f"NETWORK: {exc}") from exc
    raise RuntimeError(f"FAILED: {last_error}")


def v1_coverage(token: str, timeout: float) -> dict[str, set[int]]:
    """JAMB subject slug -> set of years with questions (0 credits)."""
    payload = v1_get(token, "/coverage", timeout=timeout)
    result: dict[str, set[int]] = {}
    bodies = ((payload.get("data") or {}).get("examBodies") or [])
    for body in bodies:
        if str(body.get("slug", "")).lower() != "jamb":
            continue
        for subject in body.get("subjects") or []:
            slug = str(subject.get("slug", "")).strip()
            lo, hi = int(subject.get("minYear") or 0), int(subject.get("maxYear") or 0)
            if slug and hi >= lo:
                result[slug] = set(range(lo, hi + 1))
    return result


def v1_to_v2(item: dict, subject: str, year: int) -> dict:
    """Adapt a v1 question into the v2 shape parseAlocResponse() consumes."""
    options = item.get("options") or {}
    answer = str(item.get("correctAnswer") or "").strip().lower()[:1]
    if answer not in ("a", "b", "c", "d"):
        answer = "a"
    image = item.get("imageUrl")
    if not isinstance(image, str) or image.strip().lower() in ("", "null"):
        image = None
    question = str(item.get("text") or "").strip()
    return {
        "id": str(item.get("id") or "").strip() or f"v1_{subject}_{year}_{item.get('questionNumber', 0)}",
        "question": question,
        "option": {k: str(options.get(k.upper()) or options.get(k) or "").strip() for k in "abcd"},
        "answer": answer,
        "solution": str(item.get("solution") or "").strip() if isinstance(item.get("solution"), str) else "",
        "image": image,
        "examyear": str(item.get("year") or year),
        "subject": subject,
        "section": str(item.get("section") or "").strip() if isinstance(item.get("section"), str) else "",
    }


def fetch_subject_year_v1(
    keyring: KeyRing,
    subject: str,
    year: int,
    timeout: float,
    calls_made: int,
    coverage: dict[str, set[int]] | None = None,
) -> tuple[list[dict], int, str | None]:
    """Page through dev/v1 /questions until 60/40 unique questions are gathered."""
    v1_slug = V1_SUBJECT_SLUGS.get(subject, subject)
    if coverage is not None and v1_slug in coverage and year not in coverage[v1_slug]:
        return [], calls_made, "NO_COVERAGE"

    target = target_for(subject)
    unique: dict[str, dict] = {}
    cursor = None
    last_error: str | None = None

    for _ in range(MAX_V1_PAGES):
        keyring.wait_for_ready()
        token = keyring.current()
        if token is None:
            return list(unique.values()), calls_made, "NO_TOKEN"
        try:
            if calls_made > 0:
                time.sleep(THROTTLE_SECONDS)
            payload = v1_get(
                token,
                "/questions",
                {
                    "subject": v1_slug,
                    "examType": "jamb",
                    "year": year,
                    **({"cursor": cursor} if cursor else {}),
                },
                timeout,
            )
            calls_made += 1
            items = payload.get("data") or []
            for item in items:
                if not isinstance(item, dict):
                    continue
                raw_id = str(item.get("id") or "").strip()
                if raw_id:
                    unique.setdefault(raw_id, v1_to_v2(item, subject, year))
            if len(unique) >= target or not items:
                break
            pagination = payload.get("pagination") or {}
            cursor = pagination.get("nextCursor") if pagination.get("hasMore") else None
            if not cursor:
                break
        except RuntimeError as exc:
            message = str(exc)
            last_error = message
            if "quota_exceeded" in message.lower():
                log("KEY RETIRED: credit quota exhausted, rotating permanently")
                keyring.retire()
                continue
            if message.startswith("AUTH_") or "429" in message:
                keyring.rotate(RATE_LIMIT_COOLDOWN_SECONDS)
                continue
            break

    return list(unique.values()), calls_made, last_error


def target_for(subject: str) -> int:
    return ENGLISH_TARGET if subject == "english" else OTHER_TARGET


def fetch_subject_year(
    keyring: KeyRing, subject: str, year: int, timeout: float, calls_made: int
) -> tuple[list[dict], int, str | None]:
    """Fetch until target unique-id count reached or top-up budget exhausted."""
    unique: dict[str, dict] = {}
    target = target_for(subject)
    last_error: str | None = None

    for _ in range(MAX_TOP_UP_CALLS):
        keyring.wait_for_ready()
        token = keyring.current()
        if token is None:
            return list(unique.values()), calls_made, "NO_TOKEN"
        try:
            if calls_made > 0:
                time.sleep(THROTTLE_SECONDS)
            items = aloc_get(token, subject, year, timeout)
            calls_made += 1
            for item in items:
                raw_id = item.get("id")
                key = str(raw_id).strip() if raw_id not in (None, "") else json.dumps(
                    item.get("question", ""), sort_keys=True
                )
                unique.setdefault(key, item)
            if len(unique) >= target:
                break
            if not items:
                break
        except RuntimeError as exc:
            message = str(exc)
            if "quota_exceeded" in message.lower():
                keyring.retire()
                last_error = message
                continue
            if message.startswith("AUTH_") or "429" in message:
                keyring.rotate(RATE_LIMIT_COOLDOWN_SECONDS)
                last_error = message
                continue
            last_error = message
            if "HTTP_404" in message:
                break
            # network/5xx already retried inside aloc_get; stop this cell.
            break

    return list(unique.values()), calls_made, last_error


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--api", choices=("v2", "v1"), default="v2",
                        help="v2 = questions.aloc.com.ng (AccessToken); v1 = dev.aloc.com.ng (X-API-Key)")
    parser.add_argument("--token", action="append", default=[], help="ALOC AccessToken (repeatable)")
    parser.add_argument("--subjects", default=",".join(DEFAULT_SUBJECTS))
    parser.add_argument("--years", default=",".join(str(y) for y in DEFAULT_YEARS))
    parser.add_argument("--out", default="app/src/main/assets/alocpack")
    parser.add_argument("--timeout", type=float, default=30.0)
    parser.add_argument("--force", action="store_true", help="re-download files that already exist")
    parser.add_argument("--max-calls", type=int, default=0, help="safety cap on total API calls (0 = unlimited)")
    parser.add_argument("--dry-run", action="store_true", help="show the plan, make no requests")
    parser.add_argument(
        "--biology-legacy",
        action="store_true",
        help="fetch biology across 2001-2014 instead of the current 10-year window",
    )
    args = parser.parse_args()

    subjects = [s.strip().lower() for s in args.subjects.split(",") if s.strip()]
    years = [int(y) for y in args.years.split(",") if y.strip()]
    if args.biology_legacy:
        subjects = ["biology"]
        years = LEGACY_BIOLOGY_YEARS
    out_dir = Path(args.out)

    tokens = list(args.token)
    env_tokens = os.environ.get("ALOC_ACCESS_TOKEN", "")
    tokens.extend(env_tokens.split(","))
    if TOKEN_FILE.exists():
        file_tokens = [
            part.strip()
            for line in TOKEN_FILE.read_text(encoding="utf-8").splitlines()
            if line.strip() and not line.lstrip().startswith("#")
            for part in line.split(",")
            if part.strip()
        ]
        tokens.extend(file_tokens)
        log(f"Loaded {len(file_tokens)} token(s) from {TOKEN_FILE.name}")
    keyring = KeyRing(tokens)

    planned = len(subjects) * len(years)
    log(f"PLAN: {planned} subject-year cells, subjects={subjects}")
    log(f"      years={years[0]}..{years[-1]} ({len(years)} years)")
    log(f"      targets: english={ENGLISH_TARGET}, others={OTHER_TARGET}")
    log(f"      output: {out_dir.resolve()}")
    log(f"      tokens available: {len(keyring.tokens)}")
    if args.dry_run:
        log("DRY RUN — no requests made.")
        return 0
    if not keyring.tokens:
        log("ERROR: no token. Set ALOC_ACCESS_TOKEN or pass --token.")
        return 2

    coverage: dict[str, set[int]] | None = None
    if args.api == "v1":
        try:
            coverage = v1_coverage(keyring.current() or "", args.timeout)
            log(f"Coverage loaded: {len(coverage)} JAMB subjects (cells without data will be skipped)")
        except RuntimeError as exc:
            log(f"WARN: could not load v1 coverage ({exc}); will attempt every cell")
            coverage = None

    total_calls = 0
    succeeded = 0
    skipped = 0
    failed: list[str] = []
    manifest: dict = {
        "generatedAt": datetime.now(timezone.utc).isoformat(),
        "source": V1_BASE_URL if args.api == "v1" else BASE_URL,
        "api": args.api,
        "years": years,
        "subjects": subjects,
        "cells": [],
    }

    for subject in subjects:
        subject_dir = out_dir / subject
        subject_dir.mkdir(parents=True, exist_ok=True)
        for year in years:
            dest = subject_dir / f"{year}.json"
            if dest.exists() and not args.force:
                skipped += 1
                log(f"SKIP  {subject}/{year} (already on disk)")
                try:
                    existing = json.loads(dest.read_text(encoding="utf-8"))
                    manifest["cells"].append({
                        "subject": subject,
                        "year": year,
                        "count": int(existing.get("count", 0)),
                        "file": f"{subject}/{year}.json",
                    })
                except Exception:
                    pass
                continue
            if args.max_calls and total_calls >= args.max_calls:
                log(f"STOP  call cap {args.max_calls} reached")
                break

            if args.api == "v1":
                items, total_calls, error = fetch_subject_year_v1(
                    keyring, subject, year, args.timeout, total_calls, coverage
                )
            else:
                items, total_calls, error = fetch_subject_year(
                    keyring, subject, year, args.timeout, total_calls
                )
            count = len(items)
            if error == "NO_COVERAGE":
                skipped += 1
                log(f"SKIP  {subject}/{year} (no data on ALOC for this year)")
                continue
            if count == 0:
                failed.append(f"{subject}/{year}: {error or 'empty response'}")
                log(f"FAIL  {subject}/{year} — {error or 'empty response'}")
                continue

            record = {
                "subject": subject,
                "year": year,
                "fetchedAt": datetime.now(timezone.utc).isoformat(),
                "count": count,
                "data": items,
            }
            dest.write_text(
                json.dumps(record, ensure_ascii=False, indent=1), encoding="utf-8"
            )
            succeeded += 1
            manifest["cells"].append(
                {"subject": subject, "year": year, "count": count, "file": f"{subject}/{year}.json"}
            )
            note = f" (last warning: {error})" if error else ""
            log(f"OK    {subject}/{year}: {count} unique questions{note}")

    # Merge with any existing pack so a subject-specific run does not erase
    # the cells downloaded by earlier runs.
    manifest_path = out_dir / "manifest.json"
    if manifest_path.exists():
        try:
            prior = json.loads(manifest_path.read_text(encoding="utf-8"))
            by_file = {c.get("file"): c for c in (prior.get("cells") or [])}
            by_file.update({c.get("file"): c for c in manifest["cells"]})
            manifest["cells"] = sorted(
                by_file.values(),
                key=lambda c: (str(c.get("subject", "")), -(int(c.get("year") or 0))),
            )
            for key in ("years", "subjects"):
                combined = set(prior.get(key) or []) | set(manifest.get(key) or [])
                manifest[key] = sorted(combined)
        except Exception as exc:
            log(f"WARN: could not merge existing manifest ({exc})")

    manifest["totalCells"] = len(manifest["cells"])
    manifest["succeeded"] = succeeded
    manifest["skipped"] = skipped
    manifest["failed"] = failed
    manifest_path.write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8"
    )

    log("")
    log(f"DONE  ok={succeeded} skipped={skipped} failed={len(failed)} calls={total_calls}")
    if failed:
        log("FAILURES:")
        for line in failed:
            log(f"  - {line}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
