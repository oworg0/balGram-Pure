#!/usr/bin/env python3
import hashlib
import sys

if len(sys.argv) != 2:
    print("Usage: python tools/hash_badge_id.py <telegram_id>", file=sys.stderr)
    raise SystemExit(1)

peer_id = sys.argv[1].strip()
print(hashlib.sha256(f"balgram_pure_badge_v1:{peer_id}".encode("utf-8")).hexdigest()[:16])
