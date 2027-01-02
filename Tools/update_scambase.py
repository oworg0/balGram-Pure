#!/usr/bin/env python3
"""Fetch, merge, and validate the @GID_ScamBase JSON index (scambase.json).

Restored from git history (commit f3cf69be) with offline schema validation and
atomic UTF-8 writes. Contains no credentials or hardcoded secrets.

Default zero-argument usage matches .github/workflows/update-scambase.yml:
    python Tools/update_scambase.py

Offline checks:
    python3 Tools/update_scambase.py --validate-only scambase.json
    python3 Tools/update_scambase.py --self-test
"""

from __future__ import annotations

import argparse
import html
import json
import os
import re
import sys
import tempfile
import urllib.parse
import urllib.request
from pathlib import Path

CHANNEL = "GID_ScamBase"
BASE_URL = f"https://t.me/s/{CHANNEL}"
OUTPUT_PATH = Path("scambase.json")
MAX_PAGES = 5  # ~100 most recent posts per run
REQUEST_TIMEOUT_SECONDS = 20
MAX_RESPONSE_BYTES = 10 * 1024 * 1024  # 10 MiB safety cap per fetched page

USER_AGENT = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
    "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
)

# Match Telegram user_id (typically 6-12 digits, often preceded by id / ID / tg).
ID_PATTERNS = [
    re.compile(
        r"(?:user[\s_-]*id|tg[\s_-]*id|\bid\b)\s*[:=\-#]?\s*(\d{6,12})",
        re.IGNORECASE,
    ),
    re.compile(r"(?<!\d)(\d{7,12})(?!\d)"),
]

POST_BLOCK_RE = re.compile(
    r'data-post="' + re.escape(CHANNEL) + r'/(\d+)".*?'
    r'<div class="tgme_widget_message_text[^"]*"[^>]*>(.*?)</div>',
    re.DOTALL,
)
TAG_RE = re.compile(r"<[^>]+>")
POSITIVE_INT_RE = re.compile(r"^[1-9]\d*$")
REASON_KEYWORDS = ("причина", "reason", "скам", "scam", "мошен", "описание")


def fetch_html(url: str) -> str:
    parsed = urllib.parse.urlparse(url)
    if parsed.scheme != "https" or not parsed.netloc:
        raise ValueError(f"Refusing non-HTTPS URL: {url}")
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(req, timeout=REQUEST_TIMEOUT_SECONDS) as resp:
        data = resp.read(MAX_RESPONSE_BYTES + 1)
        if len(data) > MAX_RESPONSE_BYTES:
            raise ValueError(f"Response exceeded {MAX_RESPONSE_BYTES} bytes for {url}")
        return data.decode("utf-8", errors="replace")


def clean_text(raw_html: str) -> str:
    text = raw_html.replace("<br/>", "\n").replace("<br>", "\n")
    text = TAG_RE.sub("", text)
    text = html.unescape(text)
    return text.strip()


def extract_reason(text: str, user_id: str) -> str:
    lines = [line.strip() for line in text.splitlines() if line.strip()]
    for line in lines:
        low = line.lower()
        if any(keyword in low for keyword in REASON_KEYWORDS):
            cleaned = re.sub(r"^[\s\-•*]+", "", line)
            return cleaned[:160]
    for line in lines:
        if user_id not in line and len(line) > 3:
            return line[:160]
    return f"@{CHANNEL}"


def parse_page(page_html: str) -> tuple[dict[str, str], int | None]:
    found: dict[str, str] = {}
    min_post_id: int | None = None

    for post_id_str, raw_msg in POST_BLOCK_RE.findall(page_html):
        post_id = int(post_id_str)
        if min_post_id is None or post_id < min_post_id:
            min_post_id = post_id

        text = clean_text(raw_msg)
        if not text:
            continue

        matched_ids: list[str] = []
        for pattern in ID_PATTERNS:
            hits = pattern.findall(text)
            if hits:
                matched_ids.extend(hits)
                break

        for uid in dict.fromkeys(matched_ids):
            if uid == post_id_str or not POSITIVE_INT_RE.match(uid):
                continue
            found[uid] = extract_reason(text, uid)

    return found, min_post_id


def validate_schema(data: object) -> list[str]:
    """Validate scambase.json against GidScamBaseManager's expected map format.

    Expected schema: JSON object mapping positive numeric Telegram user ID
    strings (e.g., "123456789") to string reason descriptions.
    Empty object "{}" is allowed to match workflow bootstrap state.
    """
    errors: list[str] = []
    if not isinstance(data, dict):
        return [f"Root must be a JSON object, got {type(data).__name__}"]

    for key, value in data.items():
        if not isinstance(key, str) or not POSITIVE_INT_RE.match(key):
            errors.append(f"Invalid user ID key: {key!r} (expected positive decimal string)")
        if not isinstance(value, str):
            errors.append(
                f"Invalid reason value for key {key!r}: expected str, got {type(value).__name__}"
            )
        elif "\x00" in value:
            errors.append(f"Reason for key {key!r} contains NUL byte")
        elif len(value) > 512:
            errors.append(f"Reason for key {key!r} exceeds 512 chars ({len(value)})")
        if len(errors) >= 20:
            errors.append("...stopped after 20 schema errors")
            break
    return errors


def load_existing(output_path: Path) -> dict[str, str]:
    if not output_path.exists():
        return {}
    try:
        data = json.loads(output_path.read_text(encoding="utf-8-sig"))
    except Exception as exc:
        print(f"Warning: failed to read existing {output_path}: {exc}", file=sys.stderr)
        return {}

    errors = validate_schema(data)
    if errors:
        print(
            f"Warning: existing {output_path} failed schema check ({errors[0]}); coercing valid entries",
            file=sys.stderr,
        )
    if not isinstance(data, dict):
        return {}

    coerced: dict[str, str] = {}
    for key, value in data.items():
        key_str = str(key).strip()
        if POSITIVE_INT_RE.match(key_str) and isinstance(value, str):
            coerced[key_str] = value
    return coerced


def write_json_atomic(output_path: Path, data: dict[str, str]) -> None:
    output_path.parent.mkdir(parents=True, exist_ok=True)
    payload = json.dumps(data, ensure_ascii=False, indent=2) + "\n"
    fd, tmp_name = tempfile.mkstemp(
        prefix=f".{output_path.name}.",
        suffix=".tmp",
        dir=str(output_path.parent),
    )
    try:
        with os.fdopen(fd, "w", encoding="utf-8", newline="\n") as fh:
            fh.write(payload)
        os.replace(tmp_name, output_path)
    except Exception:
        try:
            os.unlink(tmp_name)
        except OSError:
            pass
        raise


def validate_file(path: Path) -> int:
    if not path.is_file():
        print(f"Error: file not found: {path}", file=sys.stderr)
        return 1
    try:
        data = json.loads(path.read_text(encoding="utf-8-sig"))
    except Exception as exc:
        print(f"Error: invalid JSON in {path}: {exc}", file=sys.stderr)
        return 1
    errors = validate_schema(data)
    if errors:
        for err in errors:
            print(f"Schema error: {err}", file=sys.stderr)
        return 1
    assert isinstance(data, dict)
    print(f"OK: {path} valid ({len(data)} entries)")
    return 0


def run_self_test() -> int:
    sample_html = (
        '<div data-post="GID_ScamBase/42">'
        '<div class="tgme_widget_message_text js-message_text">'
        "User ID: 123456789<br/>Причина: тест мошенничества"
        "</div></div>"
        '<div data-post="GID_ScamBase/41">'
        '<div class="tgme_widget_message_text">'
        "987654321<br/>Scam test &amp; note"
        "</div></div>"
    )
    found, min_post_id = parse_page(sample_html)
    assert min_post_id == 41, f"Unexpected min_post_id={min_post_id}"
    assert found.get("123456789") == "Причина: тест мошенничества", found
    assert found.get("987654321") == "Scam test & note", found
    assert validate_schema({}) == []
    assert validate_schema(found) == []
    assert validate_schema(["123456789"]), "List root should fail schema validation"
    assert validate_schema({"0": "bad"}), "Zero user ID should fail"
    assert validate_schema({"abc": "bad"}), "Non-numeric user ID should fail"
    assert validate_schema({"123456": 123}), "Non-string reason should fail"
    print("OK: update_scambase.py self-test passed")
    return 0


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Fetch, merge, and validate @GID_ScamBase scambase.json"
    )
    parser.add_argument(
        "--output",
        type=Path,
        default=OUTPUT_PATH,
        help="Path to output JSON file (default: scambase.json)",
    )
    parser.add_argument(
        "--max-pages",
        type=int,
        default=MAX_PAGES,
        help=f"Maximum channel history pages to fetch (default: {MAX_PAGES})",
    )
    parser.add_argument(
        "--validate-only",
        type=Path,
        default=None,
        help="Validate an existing scambase JSON file offline and exit",
    )
    parser.add_argument(
        "--self-test",
        action="store_true",
        help="Run offline parser and schema self-tests and exit",
    )
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    if args.self_test:
        return run_self_test()
    if args.validate_only is not None:
        return validate_file(args.validate_only)
    if args.max_pages < 1:
        print("Error: --max-pages must be >= 1", file=sys.stderr)
        return 2

    db = load_existing(args.output)
    before_count = len(db)

    url = BASE_URL
    for _ in range(args.max_pages):
        try:
            page_html = fetch_html(url)
        except Exception as exc:
            print(f"Warning: failed to fetch {url}: {exc}", file=sys.stderr)
            break

        found, min_post_id = parse_page(page_html)
        default_reason = f"@{CHANNEL}"
        for uid, reason in found.items():
            if uid not in db or (db[uid] == default_reason and reason != default_reason):
                db[uid] = reason

        if not min_post_id or min_post_id <= 1:
            break
        url = f"{BASE_URL}?before={min_post_id}"

    sorted_db = dict(sorted(db.items(), key=lambda item: int(item[0])))
    errors = validate_schema(sorted_db)
    if errors:
        for err in errors:
            print(f"Schema error before write: {err}", file=sys.stderr)
        return 1

    write_json_atomic(args.output, sorted_db)
    print(f"Done: total={len(sorted_db)} (added={len(sorted_db) - before_count})")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
