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
    - Streamed, not batched: one URL per request, paced by STREAM_DELAY.
      Bing Webmaster Tools flags a site whose pings arrive as one urlList
      batch ("IndexNow is in batch mode", Moderate) — streaming is the
      documented shape and is what their rate limiter expects (#801).
"""

import re
import subprocess
import sys
import time
import urllib.error
import urllib.parse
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

# Streaming: one URL per HTTP request, and wait this long between URLs so
# every endpoint gets at most 1 request/second. A urlList batch POST looks
# like a scrape to Bing and delays indexing — its Webmaster Tools
# "Recommendations" panel reports "IndexNow is in batch mode" (#801). The
# pacing is per URL: each endpoint is hit once per URL, so 1s here = 1
# request/sec to each of the three endpoints.
STREAM_DELAY = 1.0

# A 429 in a paced stream is transient, not a dead URL — retry the same URL
# with a linear backoff before giving up on it.
MAX_ATTEMPTS = 3
BACKOFF_SECONDS = 5.0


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


def submit_one(endpoint, url):
    """Stream one URL to one endpoint. Returns (accepted, detail).

    The documented single-URL form — GET .../indexnow?url=…&key=…&keyLocation=…
    — instead of a urlList POST, so Bing sees individual submissions as
    changes occur rather than a batch. A 429 is retried with a linear backoff:
    dropping the URL on the first rate-limit reply means it sits un-crawled
    until the next push happens to touch it again.
    """
    query = urllib.parse.urlencode({
        "url": url,
        "key": KEY,
        "keyLocation": KEY_LOCATION,
    })
    request_url = f"{endpoint}?{query}"
    for attempt in range(1, MAX_ATTEMPTS + 1):
        try:
            with urllib.request.urlopen(request_url, timeout=15) as resp:
                return True, f"HTTP {resp.status}"
        except urllib.error.HTTPError as e:
            # 403 here usually means Bing hasn't accepted the key yet (new key
            # file, or domain not verified in Bing Webmaster Tools) — it
            # re-validates on its own schedule; it is not a URL problem.
            if e.code == 429 and attempt < MAX_ATTEMPTS:
                wait = BACKOFF_SECONDS * attempt
                print(f"    429 from {endpoint} — retrying in {wait:.0f}s")
                time.sleep(wait)
                continue
            detail = e.read().decode(errors="replace")[:120]
            return False, f"HTTP {e.code}: {detail}"
        except Exception as e:
            return False, f"ERROR: {e}"
    return False, "ERROR: retries exhausted"


def submit(urls):
    """Stream the URL list: one request per URL per endpoint, paced.

    Replaces the old single urlList POST. A URL counts as delivered if ANY
    endpoint accepted it (that is how the 403 negative-cache case stayed
    green before — Yandex accepts the key live while Bing catches up). One
    URL failing everywhere does not stop the rest of the stream, but it does
    fail the run: a silent miss means no re-crawl for that page.
    """
    missed = []
    for index, url in enumerate(urls, 1):
        accepted = False
        outcomes = []
        for endpoint in ENDPOINTS:
            ok, detail = submit_one(endpoint, url)
            accepted = accepted or ok
            host = urllib.parse.urlparse(endpoint).hostname
            outcomes.append(f"{host} {detail}")
        line = f"  [{index}/{len(urls)}] {url} -> " + ", ".join(outcomes)
        if accepted:
            print(line)
        else:
            print(f"{line}  [FAILED everywhere]", file=sys.stderr)
            missed.append(url)
        # Space out the stream per endpoint — the delay is between URLs, and
        # each endpoint gets exactly one request per URL.
        if index < len(urls):
            time.sleep(STREAM_DELAY)
    if missed:
        print("IndexNow submission FAILED: accepted by no endpoint: "
              + ", ".join(missed), file=sys.stderr)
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
    print(f"streaming {len(urls)} URL(s) to IndexNow — one request per URL...")
    submit(urls)
