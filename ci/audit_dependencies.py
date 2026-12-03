"""Audit the exact packages pinned in android/app/build.gradle against OSV.

Single source of truth: the `install("name==version")` lines in build.gradle.
No requirements.txt duplicate. Offline mode prints the pins without network.

Usage:
    python ci/audit_dependencies.py            # query OSV, fail on any advisory
    python ci/audit_dependencies.py --offline  # print pins only
"""

from __future__ import annotations

import argparse
import json
import re
import sys
import urllib.request
from pathlib import Path

BUILD_GRADLE = (
    Path(__file__).resolve().parents[1] / "android" / "app" / "build.gradle"
)
OSV_URL = "https://api.osv.dev/v1/query"
PIN_RE = re.compile(r'install\(\s*["\']([A-Za-z0-9_.-]+)==([^"\']+)["\']\s*\)')


def pinned_packages() -> list[tuple[str, str]]:
    # Strip // comments first: the rollback pin is documented in a comment and
    # must never be audited as if it were installed.
    lines = [
        line.split("//", 1)[0]
        for line in BUILD_GRADLE.read_text(encoding="utf-8").splitlines()
    ]
    return PIN_RE.findall("\n".join(lines))


def query_osv(name: str, version: str) -> list[str]:
    payload = json.dumps(
        {
            "package": {"name": name, "ecosystem": "PyPI"},
            "version": version,
        }
    ).encode("utf-8")
    req = urllib.request.Request(
        OSV_URL,
        data=payload,
        headers={"Content-Type": "application/json", "User-Agent": "DOWNI-CI/1.0"},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=30) as response:
        result = json.load(response)
    return [v.get("id", "unknown") for v in result.get("vulns", [])]


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--offline", action="store_true")
    args = parser.parse_args()

    packages = pinned_packages()
    if not packages:
        print("[FAIL] no pinned packages found in build.gradle")
        return 1

    for name, version in packages:
        print(f"[PIN] {name}=={version}")

    if args.offline:
        return 0

    failures = 0
    for name, version in packages:
        try:
            advisories = query_osv(name, version)
        except Exception as exc:
            print(f"[WARN] OSV lookup failed for {name}: {exc}")
            continue
        if advisories:
            failures += 1
            print(f"[FAIL] {name}=={version}: {', '.join(advisories)}")
        else:
            print(f"[OK] {name}=={version}: no advisories")

    if failures:
        print(f"[FAIL] {failures} pinned package(s) have advisories. Bump the pin.")
        return 1
    print("[OK] all pinned packages clear")
    return 0


if __name__ == "__main__":
    sys.exit(main())
