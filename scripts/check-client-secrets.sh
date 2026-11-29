#!/usr/bin/env bash
set -euo pipefail
python3 - <<'PY'
from pathlib import Path
import re
import sys

roots = [Path("app/src/main"), Path("app/build.gradle.kts"), Path("backend/security-proxy/src")]
patterns = [
    ("private-key PEM", re.compile(r"-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----")),
    ("AWS access key", re.compile(r"\bAKIA[0-9A-Z]{16}\b")),
    ("Google API key", re.compile(r"\bAIza[0-9A-Za-z_-]{35}\b")),
    ("Stripe secret key", re.compile(r"\bsk_(?:live|test)_[0-9A-Za-z]{16,}\b")),
    ("GitHub personal token", re.compile(r"\bgh[pousr]_[A-Za-z0-9]{30,}\b")),
    ("Slack token", re.compile(r"\bxox[baprs]-[A-Za-z0-9-]{20,}\b")),
]
extensions = {".kt", ".java", ".xml", ".gradle", ".kts", ".properties", ".json", ".js"}
failures = []
for root in roots:
    files = [root] if root.is_file() else (root.rglob("*") if root.exists() else [])
    for path in files:
        if not path.is_file() or (path.suffix not in extensions and path.name != "AndroidManifest.xml"):
            continue
        try:
            lines = path.read_text(encoding="utf-8").splitlines()
        except (UnicodeDecodeError, OSError):
            continue
        for line_number, line in enumerate(lines, 1):
            for label, pattern in patterns:
                if pattern.search(line):
                    failures.append(f"{path}:{line_number}: possible {label}")
if failures:
    print("\n".join(failures), file=sys.stderr)
    raise SystemExit("Client source contains a value matching a private credential pattern.")
print("No obvious private credential patterns found in client source.")
PY
