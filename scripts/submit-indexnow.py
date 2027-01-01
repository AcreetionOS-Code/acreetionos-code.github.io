#!/usr/bin/env python3
"""
Submit acreetionos.org URLs to IndexNow (real-time indexing for
Bing/Seznam/Yandex/Naver) after a deploy.

Usage:
    python3 scripts/submit-indexnow.py            # submit all sitemap URLs
    python3 scripts/submit-indexnow.py https://acreetionos.org/faq.html ...
    python3 scripts/submit-indexnow.py --changed <before-sha> <after-sha>

Prereqs:
    - Key file hosted at https://acreetionos.org/<KEY>.txt (already in repo root)
    - Also mirrored at /.well-known/indexnow.txt

Notes:
    - HTTP 202 = accepted; 200 = ok; 403 = key not yet verifiable (key file
      must be live on the domain first); 429 = rate limited.
    - Crawl quota: every IndexNow submission counts against Bing's crawl
      budget, so only submit changed/added URLs, not the whole site on a
      schedule. The default (sitemap URLs) is fine right after a big launch.
"""

import json
import re
import subprocess
import sys
import urllib.error
import urllib.request

HOST = "acreetionos.org"
KEY = "2e369f12018dcc78a68d9ed417f3a8b4"
KEY_LOCATION = f"https://{HOST}/{KEY}.txt"
ENDPOINTS = [
    "https://api.indexnow.org/indexnow",
    "https://www.bing.com/indexnow",
    # Yandex's endpoint validates the key live and returns 202 on success —
    # a useful canary when Bing holds a negative cache from an early
    # submission (the site was pushed after the first ping, so Bing cached
    # a 404 for the key file; it re-validates on its own schedule).
    "https://yandex.com/indexnow",
]


def load_urls_from_sitemap():
    try:
        with open("sitemap.xml") as f:
            return re.findall(r"<loc>(https://acreetionos\.org/[^<]*)</loc>", f.read())
    except FileNotFoundError:
        return []


def changed_urls(before, after):
    """URLs whose page actually changed between two commits, or None.

    IndexNow exists to say "this specific thing changed". The workflow used to
    send the whole sitemap on every push — 20 pushes on 2027-01-01 meant ~5,200
    submissions for a dozen changed pages, and every one of those counts against
    Bing's crawl budget. Only files touched by the diff are mapped to URLs here,
    and only if the URL is in the current sitemap (so no orphan pages).

    None means "cannot tell" (workflow_dispatch, all-zero or unknown commit,
    shallow clone) — the caller falls back to the full sitemap rather than
    skipping the ping entirely.
    """
    known = load_urls_from_sitemap()
    if not known or not before or before == "0" * 40:
        return None
    try:
        probe = subprocess.run(["git", "cat-file", "-e", before + "^{commit}"],
                               capture_output=True)
        if probe.returncode != 0:
            return None
        diff = subprocess.run(
            ["git", "diff", "--name-only", "--diff-filter=ACMR", before, after],
            capture_output=True, text=True, check=True).stdout.splitlines()
    except Exception:
        return None

    # sitemap URL -> repo file. "/" and "/Reviews/" are index.html files.
    by_file = {}
    for u in known:
        rel = u.split(HOST, 1)[1].lstrip("/")
        if rel == "":
            rel = "index.html"
        if rel.endswith("/"):
            rel += "index.html"
        by_file.setdefault(rel, []).append(u)

    urls = set()
    for f in diff:
        urls.update(by_file.get(f, []))

    # A page can enter the sitemap through the generator without the page file
    # itself being in this diff (lastmod-only edits, renames) — catch <loc>
    # lines added to sitemap.xml in the same range too.
    try:
        sdiff = subprocess.run(["git", "diff", before, after, "--", "sitemap.xml"],
                               capture_output=True, text=True).stdout
        for line in sdiff.splitlines():
            if line.startswith("+") and "<loc>" in line:
                m = re.search(r"<loc>([^<]+)</loc>", line)
                if m and m.group(1) in known:
                    urls.add(m.group(1))
    except Exception:
        pass
    return urls


def submit(urls):
    payload = json.dumps({
        "host": HOST,
        "key": KEY,
        "keyLocation": KEY_LOCATION,
        "urlList": urls,
    }).encode()
    results = []
    for ep in ENDPOINTS:
        try:
            req = urllib.request.Request(
                ep, data=payload,
                headers={"Content-Type": "application/json; charset=utf-8"},
                method="POST",
            )
            with urllib.request.urlopen(req, timeout=15) as resp:
                print(f"  {ep} -> HTTP {resp.status}")
                results.append(True)
        except urllib.error.HTTPError as e:
            print(f"  {ep} -> HTTP {e.code}: {e.read().decode()[:120]}")
            results.append(False)
        except Exception as e:
            print(f"  {ep} -> ERROR: {e}")
            results.append(False)
    # Fail loudly if NO endpoint accepted — a silent miss means no re-crawl.
    # Note: a 403 here usually means Bing hasn't accepted the key yet (new
    # key file, or domain not yet verified in Bing Webmaster Tools). The
    # Ping IndexNow workflow retries on every push, so this resolves once
    # Bing's key-file crawl succeeds.
    if not any(results):
        print("IndexNow submission FAILED on all endpoints", file=sys.stderr)
        sys.exit(1)


if __name__ == "__main__":
    if len(sys.argv) >= 4 and sys.argv[1] == "--changed":
        urls = changed_urls(sys.argv[2], sys.argv[3])
        if urls is None:
            print("cannot compute changed URLs (unknown/unavailable commit) — submitting the full sitemap")
            urls = load_urls_from_sitemap()
        elif not urls:
            print("no changed URLs in this push — nothing to submit")
            sys.exit(0)
        else:
            urls = sorted(urls)
    elif len(sys.argv) > 1:
        urls = sys.argv[1:]
    else:
        urls = load_urls_from_sitemap()
    if not urls:
        print("no URLs (pass them as args or run from repo root)")
        sys.exit(1)
    print(f"submitting {len(urls)} URLs to IndexNow...")
    submit(urls)
