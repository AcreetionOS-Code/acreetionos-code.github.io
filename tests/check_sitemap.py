#!/usr/bin/env python3
"""Sitemap consistency, in both directions.

1. Every URL in sitemap.xml (for this site's own host) must resolve to a
   file in the built tree -- a sitemap that advertises dead pages is how
   broken structure stays invisible.
2. Every indexable page in the tree must appear in sitemap.xml -- a page
   the sitemap forgot is a page search engines (and audits) miss.

Not indexable, by stated rule (and reported, never silent): the 404
page, meta-refresh redirect stubs (they point elsewhere), the headless
carousel fragment, and the frontend dev wrapper. Sitemap entries for
other hosts (the docs/wiki/iso subdomains in sitemap_index.xml) are
counted and skipped -- they are not this tree's pages.

Usage: python3 tests/check_sitemap.py [tree] [--json out.json]
Exit code 1 on any mismatch.
"""
import json
import os
import sys
import xml.etree.ElementTree as ET
from urllib.parse import unquote, urlsplit

SITE_HOSTS = {"acreetionos.org", "www.acreetionos.org"}
NEVER_INDEXABLE = {
    "404.html": "error page",
    "carousel.html": "headless fragment",
    "frontend/index.html": "frontend dev wrapper, not a public page",
}


def resolve(tree, url_path):
    path = unquote(url_path)
    if path in ("", "/"):
        return os.path.isfile(os.path.join(tree, "index.html"))
    target = os.path.join(tree, path.lstrip("/"))
    if os.path.isfile(target):
        return True
    if os.path.isdir(target):
        return os.path.isfile(os.path.join(target, "index.html"))
    return os.path.isfile(target + ".html")


def url_to_relpath(url_path):
    path = unquote(url_path)
    if path in ("", "/"):
        return "index.html"
    return path.lstrip("/")


def is_redirect_stub(tree, rel):
    try:
        with open(os.path.join(tree, rel), encoding="utf-8", errors="ignore") as f:
            head = f.read(4096).lower()
        return 'http-equiv="refresh"' in head or "http-equiv='refresh'" in head
    except OSError:
        return False


def main():
    tree = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 and not sys.argv[1].startswith("--") else "_site")
    json_out = None
    if "--json" in sys.argv:
        json_out = sys.argv[sys.argv.index("--json") + 1]

    sm_path = os.path.join(tree, "sitemap.xml")
    if not os.path.isfile(sm_path):
        print("sitemap: sitemap.xml MISSING from tree")
        return 1
    root = ET.parse(sm_path).getroot()
    locs = []
    for el in root.iter():
        if el.tag.endswith("loc") and el.text:
            locs.append(el.text.strip())

    own, foreign = [], 0
    for loc in locs:
        parts = urlsplit(loc)
        if parts.netloc in SITE_HOSTS:
            own.append((loc, parts.path))
        else:
            foreign += 1

    dead_entries = []
    listed = set()
    for loc, path in own:
        listed.add(url_to_relpath(path))
        if not resolve(tree, path):
            dead_entries.append(loc)

    pages = []
    for r, dirs, files in os.walk(tree):
        dirs[:] = sorted(dirs)
        for name in sorted(files):
            if name.endswith(".html"):
                pages.append(os.path.relpath(os.path.join(r, name), tree))

    missing = []
    excluded = []
    for rel in pages:
        if rel in NEVER_INDEXABLE:
            excluded.append({"page": rel, "reason": NEVER_INDEXABLE[rel]})
            continue
        if is_redirect_stub(tree, rel):
            excluded.append({"page": rel, "reason": "meta-refresh redirect stub"})
            continue
        if rel not in listed:
            missing.append(rel)

    failures = (
        [{"check": "sitemap entry resolves", "target": u} for u in dead_entries]
        + [{"check": "page listed in sitemap", "target": p} for p in missing]
    )
    result = {
        "suite": "sitemap",
        "sitemap_urls_total": len(locs),
        "sitemap_urls_own_host": len(own),
        "sitemap_urls_other_hosts_skipped": foreign,
        "dead_entries": dead_entries,
        "pages_total": len(pages),
        "pages_excluded_from_indexing": excluded,
        "pages_missing_from_sitemap": missing,
        "failures": failures,
        "passed": not failures,
    }
    print(f"sitemap: {len(locs)} URLs ({len(own)} own host, {foreign} other hosts skipped), "
          f"{len(dead_entries)} dead entries, {len(missing)} pages missing, "
          f"{len(excluded)} pages excluded by rule")
    for u in dead_entries:
        print(f"  FAIL sitemap entry has no file: {u}")
    for p in missing:
        print(f"  FAIL page not in sitemap: {p}")
    if json_out:
        with open(json_out, "w") as f:
            json.dump(result, f, indent=2)
    return 0 if not failures else 1


if __name__ == "__main__":
    sys.exit(main())
