#!/usr/bin/env python3
"""Site-chrome contract: every standard page carries the same header/nav.

The contract is data-driven (tests/chrome-contract.json). The active
mode asserts what a standard page must include -- and, after the
redesign, what it must no longer contain anywhere (no #hamburger /
#sidebar remnants). Pages that legitimately deviate are listed, with
reasons, in tests/chrome-allowlist.txt; anything else that deviates is
a failure named by page and by the exact requirement it misses.

Usage: python3 tests/check_chrome.py [tree] [--json out.json]
Exit code 1 on any non-allowlisted deviation or allowlist error.
"""
import fnmatch
import json
import os
import sys
from html.parser import HTMLParser

HERE = os.path.dirname(os.path.abspath(__file__))


class PageScan(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.elements = []      # (tag, attrs-dict)
        self.stylesheets = []   # href values of <link rel=stylesheet>
        self.scripts = []       # src values of <script src>

    def handle_starttag(self, tag, attrs):
        a = dict(attrs)
        self.elements.append((tag, a))
        if tag == "link" and "stylesheet" in (a.get("rel") or "") and a.get("href"):
            self.stylesheets.append(a["href"])
        if tag == "script" and a.get("src"):
            self.scripts.append(a["src"])

    handle_startendtag = handle_starttag


def selector_matches(selector, elements):
    """Tiny selector support: tag, .class, #id, tag.class."""
    for tag, a in elements:
        if selector.startswith("#"):
            if a.get("id") == selector[1:]:
                return True
        elif selector.startswith("."):
            if selector[1:] in (a.get("class") or "").split():
                return True
        elif "." in selector:
            t, c = selector.split(".", 1)
            if tag == t and c in (a.get("class") or "").split():
                return True
        elif tag == selector:
            return True
    return False


def check_requirement(req, scan):
    t = req["type"]
    if t == "stylesheet":
        return any(req["href_contains"] in h for h in scan.stylesheets)
    if t == "script":
        return any(req["src_contains"] in s for s in scan.scripts)
    if t == "element":
        return selector_matches(req["selector"], scan.elements)
    raise ValueError(f"unknown requirement type: {t}")


def load_allowlist(path):
    entries = []  # (pattern, reason)
    errors = []
    with open(path, encoding="utf-8") as f:
        for i, line in enumerate(f, 1):
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            if "|" not in line:
                errors.append(f"allowlist line {i} has no reason: {line!r}")
                continue
            pattern, reason = [p.strip() for p in line.split("|", 1)]
            if not pattern or not reason:
                errors.append(f"allowlist line {i} is incomplete: {line!r}")
                continue
            entries.append((pattern, reason))
    return entries, errors


def main():
    tree = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 and not sys.argv[1].startswith("--") else "_site")
    json_out = None
    if "--json" in sys.argv:
        json_out = sys.argv[sys.argv.index("--json") + 1]

    with open(os.path.join(HERE, "chrome-contract.json"), encoding="utf-8") as f:
        contract = json.load(f)
    mode_name = contract["active_mode"]
    mode = contract["modes"][mode_name]

    allowlist, errors = load_allowlist(os.path.join(HERE, "chrome-allowlist.txt"))

    pages = []
    for root, dirs, files in os.walk(tree):
        dirs[:] = sorted(dirs)
        for name in sorted(files):
            if name.endswith(".html"):
                pages.append(os.path.relpath(os.path.join(root, name), tree))

    failures = []
    allowlisted = []
    passed = 0
    for rel in pages:
        reason = None
        for pattern, r in allowlist:
            if fnmatch.fnmatch(rel, pattern):
                reason = r
                break
        scan = PageScan()
        with open(os.path.join(tree, rel), encoding="utf-8", errors="ignore") as f:
            scan.feed(f.read())
        problems = []
        for req in mode.get("require", []):
            if not check_requirement(req, scan):
                problems.append(f"missing: {req['label']}")
        for req in mode.get("forbid", []):
            if check_requirement(req, scan):
                problems.append(f"forbidden present: {req['label']}")
        if problems and reason:
            allowlisted.append({"page": rel, "reason": reason, "problems": problems})
        elif problems:
            failures.append({"page": rel, "problems": problems})
        else:
            passed += 1

    result = {
        "suite": "chrome",
        "mode": mode_name,
        "pages_total": len(pages),
        "pages_passed": passed,
        "allowlisted_deviations": allowlisted,
        "failures": failures,
        "config_errors": errors,
        "passed": not failures and not errors,
    }
    print(f"chrome[{mode_name}]: {len(pages)} pages, {passed} pass, "
          f"{len(allowlisted)} allowlisted deviations, {len(failures)} failures")
    for e in errors:
        print(f"  CONFIG ERROR {e}")
    for f in failures:
        print(f"  FAIL {f['page']}: {'; '.join(f['problems'])}")
    if json_out:
        with open(json_out, "w") as fh:
            json.dump(result, fh, indent=2)
    return 0 if result["passed"] else 1


if __name__ == "__main__":
    sys.exit(main())
