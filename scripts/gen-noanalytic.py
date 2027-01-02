#!/usr/bin/env python3
"""Generate the no-analytics version of the AcreetionOS website.

Purpose: build the static tree served as noanalytic.acreetionos.org -- the
same pages as acreetionos.org with every analytics mechanism removed:
consent-init.js tags, direct GTM script tags, GTM noscript iframes, and the
analytics origins in Content-Security-Policy strings (meta CSPs and the
_headers file).

Custody note: this script is the one source of truth for the no-analytics
build. Its output is GENERATED, never hand-edited -- regenerate it after
any site change and deploy the fresh output.

Usage: python3 scripts/gen-noanalytic.py OUTPUT_DIR
"""

import os
import re
import shutil
import sys

CSP_TOKENS = [
    "https://www.googletagmanager.com",
    "https://www.google-analytics.com",
    "https://analytics.google.com",
    "https://cloudflareinsights.com",
    "https://static.cloudflareinsights.com",
    "https://analytics.ahrefs.com",
    # Clarity origins sit in the site CSP (added by the #723 CSP sync ahead
    # of the Clarity rollout, #810). Clarity loads from consent-init.js,
    # which this build deletes; the allowlist is the second lock, so strip
    # those origins here too.
    "https://www.clarity.ms",
    "https://*.clarity.ms",
    "https://c.bing.com",
]

CONSENT_TAG_RE = re.compile(
    r'<script[^>]*src="[^"]*consent-init\.js[^"]*"[^>]*>\s*</script>')
GTM_TAG_RE = re.compile(
    r'<script[^>]*src="https://www\.googletagmanager\.com/gtm\.js[^"]*"[^>]*>\s*</script>')
AHREFS_TAG_RE = re.compile(
    r'<script[^>]*src="https://analytics\.ahrefs\.com/analytics\.js[^"]*"[^>]*>\s*</script>')
NOSCRIPT_RE = re.compile(
    r'<noscript>\s*<iframe[^>]*src="https://www\.googletagmanager\.com/ns\.html[^"]*"[^>]*>\s*</iframe>\s*</noscript>')
# consent-init.js also unlocks the lazy stylesheets on DOMContentLoaded
# (link[data-acss] media="print" -> media="all"). This build removes
# consent-init.js, so make the same flip at build time or the pages render
# with no base CSS for screen.
LAZY_CSS_RE = re.compile(r' media="print" data-acss(?=>)')
# Clarity ships on main (#810) from consent-init.js only -- this build
# deletes consent-init.js, so the loader is gone. What must never be in an
# HTML file is a Clarity LOADER of its own (a src= attribute pointing at
# clarity -- the tag script or clarity.js). Prose about Clarity --
# analytics.html names the tag URL and the project in <code> -- is expected
# and fine, which is why this checks src= attributes, not the bare string.
CLARITY_LOADER_RE = re.compile(r'\bsrc\s*=\s*"[^"]*clarity', re.IGNORECASE)
# Self-check: only tag src/href attributes count as analytics CODE.
# Prose mentions (e.g. disclosure text in analytics.html) are expected.
OFFENDER_RE = re.compile(
    r'<(?:script|link|iframe|img|embed|source|track)\b[^>]*(?:src|href)\s*=\s*"[^"]*'
    r'(?:googletagmanager\.com|consent-init\.js|analytics\.ahrefs\.com|clarity)',
    re.IGNORECASE)

EXCLUDE_DIRS = {".git", ".beads"}


def strip_csp_tokens(text):
    """Remove CSP_TOKENS from CSP strings; return (new_text, tokens_removed)."""
    removed = 0
    out_lines = []
    for line in text.split("\n"):
        if "Content-Security-Policy" in line:
            for tok in CSP_TOKENS:
                removed += line.count(tok)
                line = line.replace(" " + tok, "").replace(tok + " ", "").replace(tok, "")
            line = re.sub(r"  +", " ", line)
        out_lines.append(line)
    return "\n".join(out_lines), removed


def main():
    if len(sys.argv) != 2:
        print("usage: python3 scripts/gen-noanalytic.py OUTPUT_DIR", file=sys.stderr)
        return 2
    src_root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    out_root = os.path.abspath(sys.argv[1])

    if os.path.exists(out_root):
        shutil.rmtree(out_root)
    shutil.copytree(src_root, out_root,
                    ignore=shutil.ignore_patterns(*EXCLUDE_DIRS))

    counts = {"consent_tags": 0, "gtm_tags": 0, "noscript_iframes": 0,
              "ahrefs_tags": 0, "lazy_css": 0, "csp_tokens": 0, "csp_files": 0}
    html_files = 0

    for root, _dirs, files in os.walk(out_root):
        for name in files:
            path = os.path.join(root, name)
            if name.endswith(".html"):
                html_files += 1
                text = open(path, encoding="utf-8").read()
                if CLARITY_LOADER_RE.search(text):
                    print("FAIL: Clarity loader found in %s -- Clarity loads "
                          "only from consent-init.js (deleted in this build); "
                          "refusing to generate." % path, file=sys.stderr)
                    return 1
                text, n = CONSENT_TAG_RE.subn("", text)
                counts["consent_tags"] += n
                text, n = GTM_TAG_RE.subn("", text)
                counts["gtm_tags"] += n
                text, n = NOSCRIPT_RE.subn("", text)
                counts["noscript_iframes"] += n
                # Direct Ahrefs tags: generated subpages (wiki-guides/,
                # newsletter-archive/) load Ahrefs with a plain script tag
                # rather than through GTM, so strip those too -- the
                # no-analytics version must not load Ahrefs at all.
                text, n = AHREFS_TAG_RE.subn("", text)
                counts["ahrefs_tags"] += n
                text, n = LAZY_CSS_RE.subn("", text)
                counts["lazy_css"] += n
                text, n = strip_csp_tokens(text)
                if n:
                    counts["csp_tokens"] += n
                    counts["csp_files"] += 1
                open(path, "w", encoding="utf-8").write(text)
            elif name in ("consent-init.js", "gtm.js"):
                # The loader scripts themselves have no place in the
                # no-analytics build.
                os.remove(path)

    headers_path = os.path.join(out_root, "_headers")
    if os.path.exists(headers_path):
        text = open(headers_path, encoding="utf-8").read()
        text, n = strip_csp_tokens(text)
        counts["csp_tokens"] += n
        if n:
            counts["csp_files"] += 1
        open(headers_path, "w", encoding="utf-8").write(text)

    # Self-check: no analytics CODE (tag src/href) may survive.
    offenders = []
    for root, _dirs, files in os.walk(out_root):
        for name in files:
            if name.endswith(".html"):
                path = os.path.join(root, name)
                for lineno, line in enumerate(
                        open(path, encoding="utf-8"), start=1):
                    if OFFENDER_RE.search(line):
                        offenders.append("%s:%d: %s" % (path, lineno, line.strip()))
    if offenders:
        print("FAIL: analytics code markers remain in generated output:",
              file=sys.stderr)
        for o in offenders:
            print("  " + o, file=sys.stderr)
        return 1

    print("noanalytic generation complete -> %s" % out_root)
    print("  HTML files processed:      %d" % html_files)
    print("  consent-init tags removed: %d" % counts["consent_tags"])
    print("  GTM script tags removed:   %d" % counts["gtm_tags"])
    print("  GTM noscript iframes removed: %d" % counts["noscript_iframes"])
    print("  Ahrefs script tags removed: %d" % counts["ahrefs_tags"])
    print("  lazy CSS links unlocked:    %d" % counts["lazy_css"])
    print("  CSP tokens stripped:       %d (in %d files)"
          % (counts["csp_tokens"], counts["csp_files"]))
    print("  self-check: no analytics code markers remain")
    return 0


if __name__ == "__main__":
    sys.exit(main())
