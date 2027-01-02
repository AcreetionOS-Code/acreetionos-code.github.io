#!/usr/bin/env python3
"""
Generate sitemap.xml for acreetionos.org.

Includes:
  - every indexable static HTML page at the repo root
  - all video review pages and the reviews directory
  - all static wiki guides
  - every daily newsletter archive page and the newsletter archive index

Usage:
    python3 scripts/gen-sitemap.py
"""

import glob
import os
import re
import subprocess

BASE = "https://acreetionos.org"
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

# Crawl hints only. Membership of the sitemap is decided by what is on disk
# (see discover_root_pages) — this list only says how often we expect a page to
# change. It used to be the membership list too, and that is exactly how
# announcement-2026-12.html, gitlab-migration.html, projects.html, reader.html
# and private-browsing-myths.html ended up served but unlisted.
PAGE_HINTS = {
    "/": ("daily", "1.0"),
    "/about.html": ("monthly", "0.8"),
    "/announcement-2026-11.html": ("monthly", "0.9"),
    "/beginner.html": ("monthly", "0.8"),
    "/blog.html": ("daily", "0.9"),
    "/changelog.html": ("weekly", "0.8"),
    "/community-reviews.html": ("monthly", "0.8"),
    "/community.html": ("monthly", "0.7"),
    "/compare.html": ("monthly", "0.8"),
    "/contact.html": ("yearly", "0.4"),
    "/contributors.html": ("monthly", "0.7"),
    "/docs.html": ("monthly", "0.8"),
    "/faq.html": ("monthly", "0.8"),
    "/features.html": ("monthly", "0.8"),
    "/flash.html": ("monthly", "0.9"),
    "/governance.html": ("monthly", "0.6"),
    "/immutable.html": ("monthly", "0.7"),
    "/lightweight.html": ("monthly", "0.8"),
    "/mirrors.html": ("weekly", "0.8"),
    "/newsletter.html": ("weekly", "0.7"),
    "/analytics.html": ("yearly", "0.4"),
    "/privacy.html": ("yearly", "0.4"),
    "/app-terms.html": ("yearly", "0.4"),
    "/security.html": ("yearly", "0.4"),
    "/private-browsing-myths.html": ("monthly", "0.6"),
    "/how-it-works.html": ("monthly", "0.6"),
    "/requirements.html": ("monthly", "0.7"),
    "/status.html": ("daily", "0.6"),
    "/translator.html": ("monthly", "0.7"),
    "/unofficial.html": ("monthly", "0.6"),
    "/announcement-2026-12.html": ("monthly", "0.9"),
    "/gitlab-migration.html": ("monthly", "0.6"),
    "/projects.html": ("monthly", "0.7"),
    "/reader.html": ("monthly", "0.6"),
}
DEFAULT_HINT = ("monthly", "0.6")

# Root files that are served but are not standalone documents.
# 404.html is an error page; carousel.html is an include fragment with no
# <html> wrapper. Both would be noise in the sitemap.
NEVER_LIST = {"404.html", "carousel.html"}

# Video review pages. /Reviews/index.html is deliberately absent: its canonical
# link is /Reviews/ and listing both is a duplicate.
REVIEW_PAGES = [
    ("/Reviews/", "Reviews/index.html", "weekly", "0.7"),
    ("/Reviews/DjYcoqAfz7w.html", "Reviews/DjYcoqAfz7w.html", "monthly", "0.6"),
    ("/Reviews/IRwD-U4uVPo.html", "Reviews/IRwD-U4uVPo.html", "monthly", "0.6"),
    ("/Reviews/UUKP5SS9m9M.html", "Reviews/UUKP5SS9m9M.html", "monthly", "0.6"),
    ("/Reviews/xCvXtSuNHRw.html", "Reviews/xCvXtSuNHRw.html", "monthly", "0.6"),
]


def is_indexable(html):
    """Should this file be advertised to crawlers?

    A page that tells crawlers to leave (noindex) or bounces the visitor
    elsewhere with a meta refresh (the download/donate/install stubs) will not
    rank and would just dilute the sitemap. Checking the file instead of
    keeping a skip list means a page converted to a redirect stops being
    listed without anyone having to remember this file.
    """
    if re.search(r'<meta[^>]+http-equiv=["\']refresh["\']', html, re.I):
        return False
    if re.search(r'<meta[^>]+name=["\']robots["\'][^>]+noindex', html, re.I):
        return False
    # Fragments (carousel.html) have no closing </html>.
    return "</html>" in html.lower()


def discover_root_pages():
    """Every indexable *.html at the repo root, as sitemap paths."""
    paths = []
    for name in sorted(os.listdir(ROOT)):
        if not name.endswith(".html") or name in NEVER_LIST:
            continue
        with open(os.path.join(ROOT, name), encoding="utf-8", errors="ignore") as f:
            if not is_indexable(f.read()):
                continue
        paths.append("/" if name == "index.html" else "/" + name)
    return paths


def git_is_shallow():
    out = subprocess.run(
        ["git", "rev-parse", "--is-shallow-repository"],
        cwd=ROOT, capture_output=True, text=True,
    )
    return out.returncode == 0 and out.stdout.strip() == "true"


SHALLOW = git_is_shallow()


def page_lastmod(relpath):
    """Real lastmod for a file, or None.

    The old version stamped date.today() on every URL on every build. A sitemap
    where all 258 URLs claim to have changed today, every day, is a lie and
    crawlers learn to ignore lastmod because of it. Git knows when the file
    actually last changed.

    None means "unknown" — the caller then omits <lastmod>. That is valid
    per the sitemaps.org spec, and a guessed date is worse than no date.
    In a shallow clone every file appears to have been last touched by the
    single grafted commit, so we refuse to answer at all there instead of
    emitting 258 fake-identical dates. intelligence-sync.yml checks out with
    fetch-depth: 0 so this path is not taken in CI.
    """
    if SHALLOW:
        return None
    out = subprocess.run(
        ["git", "log", "-1", "--format=%cs", "--", relpath],
        cwd=ROOT, capture_output=True, text=True,
    )
    if out.returncode != 0:
        return None
    stamp = out.stdout.strip()
    return stamp or None


def entry(url_path, file_relpath, freq, prio):
    lastmod = page_lastmod(file_relpath)
    # lastmod is optional in the schema, so drop the element rather than
    # write a date we cannot back up.
    lastmod_line = f"\n    <lastmod>{lastmod}</lastmod>" if lastmod else ""
    return f"""  <url>
    <loc>{BASE}{url_path}</loc>{lastmod_line}
    <changefreq>{freq}</changefreq>
    <priority>{prio}</priority>
  </url>"""


def main():
    entries = []

    # 1. Static pages at the repo root. Discovered from disk so a new page
    # ships in the sitemap on the build that ships the page.
    for path in discover_root_pages():
        rel = "index.html" if path == "/" else path.lstrip("/")
        freq, prio = PAGE_HINTS.get(path, DEFAULT_HINT)
        entries.append(entry(path, rel, freq, prio))

    # 1b. App directory hub and individual app pages.
    if os.path.exists(os.path.join(ROOT, "apps", "index.html")):
        entries.append(entry("/apps/", os.path.join("apps", "index.html"), "weekly", "0.7"))
    for app_page in sorted(glob.glob(os.path.join(ROOT, "apps", "*", "index.html"))):
        slug = os.path.basename(os.path.dirname(app_page))
        entries.append(entry(
            f"/apps/{slug}/",
            os.path.join("apps", slug, "index.html"),
            "monthly", "0.6",
        ))

    # 2. Reviews directory & video review pages.
    for path, rel, freq, prio in REVIEW_PAGES:
        if os.path.exists(os.path.join(ROOT, rel)):
            entries.append(entry(path, rel, freq, prio))

    # 3. Wiki Guides (static, crawlable). gen-wiki-guides.py rewrites these
    # every sync, but git only moves the lastmod when the content actually
    # differs, which is the point.
    for g in sorted(glob.glob(os.path.join(ROOT, "wiki-guides", "*.html"))):
        rel = os.path.join("wiki-guides", os.path.basename(g))
        if os.path.basename(g) == "index.html":
            entries.append(entry("/wiki-guides/index.html", rel, "weekly", "0.7"))
        else:
            entries.append(entry("/wiki-guides/" + os.path.basename(g), rel, "monthly", "0.7"))

    # 4. Newsletter archive pages.
    for a in sorted(glob.glob(os.path.join(ROOT, "newsletter-archive", "2026-*.html"))):
        rel = os.path.join("newsletter-archive", os.path.basename(a))
        entries.append(entry("/newsletter-archive/" + os.path.basename(a), rel, "yearly", "0.5"))

    # 5. Newsletter archive index.
    entries.append(entry(
        "/newsletter-archive/index.html",
        os.path.join("newsletter-archive", "index.html"),
        "daily", "0.8",
    ))

    xml = f"""<?xml version="1.0" encoding="UTF-8"?>
<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">
{chr(10).join(entries)}
</urlset>
"""

    out_file = os.path.join(ROOT, "sitemap.xml")
    with open(out_file, "w", encoding="utf-8") as f:
        f.write(xml)

    missing = [p for p in PAGE_HINTS if p not in discover_root_pages()]
    print(f"Generated sitemap.xml with {len(entries)} URLs at {out_file}")
    if SHALLOW:
        print("WARNING: shallow clone — lastmod omitted (run with fetch-depth: 0)")
    if missing:
        print("Hints for pages that are not indexable on disk: " + ", ".join(missing))


if __name__ == "__main__":
    main()
