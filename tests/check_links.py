#!/usr/bin/env python3
"""Internal link integrity for the built site tree.

Every internal href/src/action in every HTML page must resolve to a file
in the built tree. A link that points at a page that is not there is how
dead navigation ships -- this check reads the whole tree the way a
visitor's browser would follow it.

Resolution follows GitHub Pages behaviour: an exact file, a directory's
index.html, or (for extensionless paths) the same path with .html added.

Usage: python3 tests/check_links.py [tree] [--json out.json]
Exit code 1 if any internal link does not resolve.
"""
import json
import os
import re
import sys
from html.parser import HTMLParser
from urllib.parse import unquote, urlsplit

ATTRS = ("href", "src", "action", "poster")
SCHEME_RE = re.compile(r"^[a-zA-Z][a-zA-Z0-9+.-]*:")


class LinkCollector(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.refs = []

    def handle_starttag(self, tag, attrs):
        for name, value in attrs:
            if name in ATTRS and value:
                self.refs.append(value.strip())

    handle_startendtag = handle_starttag


def resolve(tree, page_dir, raw):
    """Return (ok, how) for an internal reference."""
    path = unquote(urlsplit(raw).path)
    if not path:
        return True, "same-page"
    if path.startswith("/"):
        target = os.path.join(tree, path.lstrip("/"))
    else:
        target = os.path.normpath(os.path.join(tree, page_dir, path))
    if os.path.isfile(target):
        return True, "file"
    if os.path.isdir(target):
        if os.path.isfile(os.path.join(target, "index.html")):
            return True, "dir-index"
        return False, "directory without index.html"
    if os.path.isfile(target + ".html"):
        return True, "extensionless->.html"
    return False, "missing"


def main():
    tree = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 and not sys.argv[1].startswith("--") else "_site")
    json_out = None
    if "--json" in sys.argv:
        json_out = sys.argv[sys.argv.index("--json") + 1]

    pages = []
    for root, dirs, files in os.walk(tree):
        dirs[:] = sorted(dirs)
        for name in sorted(files):
            if name.endswith(".html"):
                pages.append(os.path.join(root, name))

    failures = []
    total_refs = internal_refs = ext_how = 0
    for page in pages:
        rel_page = os.path.relpath(page, tree)
        page_dir = os.path.dirname(rel_page)
        parser = LinkCollector()
        with open(page, encoding="utf-8", errors="ignore") as f:
            parser.feed(f.read())
        for raw in parser.refs:
            total_refs += 1
            if raw.startswith("#"):
                continue
            if SCHEME_RE.match(raw) or raw.startswith("//"):
                continue
            internal_refs += 1
            ok, how = resolve(tree, page_dir, raw)
            if how == "extensionless->.html":
                ext_how += 1
            if not ok:
                failures.append({"page": rel_page, "target": raw, "detail": how})

    result = {
        "suite": "links",
        "pages_scanned": len(pages),
        "refs_total": total_refs,
        "refs_internal": internal_refs,
        "extensionless_resolutions": ext_how,
        "failures": failures,
        "passed": not failures,
    }
    print(f"links: {len(pages)} pages, {internal_refs} internal refs, "
          f"{len(failures)} unresolved")
    for f in failures[:60]:
        print(f"  FAIL {f['page']} -> {f['target']} ({f['detail']})")
    if len(failures) > 60:
        print(f"  ... and {len(failures) - 60} more (see JSON)")
    if json_out:
        with open(json_out, "w") as f:
            json.dump(result, f, indent=2)
    return 0 if not failures else 1


if __name__ == "__main__":
    sys.exit(main())
