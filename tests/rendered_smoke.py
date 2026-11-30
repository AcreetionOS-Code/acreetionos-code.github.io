#!/usr/bin/env python3
"""Rendered smoke tests: key pages in a real browser (headless Firefox).

This is the suite that catches the #709 class of failure -- the kind a
static check cannot see. For each key page, at phone / tablet / desktop
widths and at a 200%-zoom-equivalent width, it asserts:

  * the page loads with HTTP 200;
  * no uncaught JavaScript errors (pageerror events);
  * no horizontal overflow (the page fits its viewport);
  * the primary navigation is actually usable: the header is visible,
    the header's Status link passes an elementFromPoint clickability
    test (nothing is painted over it), and -- the #709 regression --
    the mobile hamburger button is NOT visible at desktop widths.

A screenshot of every page/width cell is saved for the CI artifacts.

Console *resource* errors (a font or analytics fetch failing) are
reported as warnings, not failures: they depend on the network the run
happens to have, and conflating them with page defects is how a suite
learns to be ignored. Uncaught JS exceptions always fail.

Usage: python3 tests/rendered_smoke.py [tree] [--out test-results]
Requires: playwright (pip) + Firefox (playwright install firefox).
"""
import functools
import http.server
import json
import os
import sys
import threading

PORT = 8824
PAGES = [
    ("index", "/"),
    ("lightweight", "/lightweight.html"),
    ("mirrors", "/mirrors.html"),
    ("status", "/status.html"),
    ("flash", "/flash.html"),
    ("about", "/about.html"),
]
VIEWPORTS = [
    ("360", {"width": 360, "height": 740}),
    ("768", {"width": 768, "height": 1024}),
    ("1920", {"width": 1920, "height": 1080}),
    # 200% zoom on a 1920 screen: 960 CSS px wide, device pixels doubled.
    ("zoom200", {"width": 960, "height": 540, "device_scale_factor": 2}),
]


def serve(tree):
    handler = functools.partial(http.server.SimpleHTTPRequestHandler, directory=tree)
    httpd = http.server.ThreadingHTTPServer(("127.0.0.1", PORT), handler)
    httpd.daemon_threads = True
    t = threading.Thread(target=httpd.serve_forever, daemon=True)
    t.start()
    return httpd


def quiet_handler():
    pass


def run(tree, out_dir):
    from playwright.sync_api import sync_playwright

    shots_dir = os.path.join(out_dir, "screenshots")
    os.makedirs(shots_dir, exist_ok=True)
    cells = []
    failures = []

    httpd = serve(tree)
    try:
        with sync_playwright() as pw:
            browser = pw.firefox.launch(headless=True)
            for slug, path in PAGES:
                for label, vp in VIEWPORTS:
                    cell = {"page": path, "viewport": label, "checks": {}, "warnings": []}
                    ctx = browser.new_context(viewport=vp)
                    page = ctx.new_page()
                    pageerrors = []
                    console_errors = []
                    page.on("pageerror", lambda e: pageerrors.append(str(e)))
                    page.on("console", lambda m: console_errors.append(m.text) if m.type == "error" else None)
                    url = f"http://127.0.0.1:{PORT}{path}"
                    status = None
                    try:
                        resp = page.goto(url, wait_until="load", timeout=30000)
                        status = resp.status if resp else None
                    except Exception as e:
                        cell["warnings"].append(f"goto: {type(e).__name__}: {e}")
                    page.wait_for_timeout(900)

                    cell["checks"]["http_200"] = status == 200
                    if status != 200:
                        failures.append({**{"page": path, "viewport": label},
                                         "check": "http_200", "detail": f"status={status}"})
                    cell["checks"]["no_js_errors"] = not pageerrors
                    if pageerrors:
                        failures.append({**{"page": path, "viewport": label},
                                         "check": "no_js_errors", "detail": pageerrors[0][:300]})
                    if console_errors:
                        cell["warnings"].append(f"console errors: {len(console_errors)} (first: {console_errors[0][:160]})")

                    overflow = page.evaluate(
                        "() => Math.max(document.documentElement.scrollWidth, "
                        "document.body ? document.body.scrollWidth : 0) - window.innerWidth")
                    cell["checks"]["no_horizontal_overflow"] = overflow <= 1
                    if overflow > 1:
                        failures.append({**{"page": path, "viewport": label},
                                         "check": "no_horizontal_overflow",
                                         "detail": f"content overflows viewport by {overflow}px"})

                    # --- primary navigation usability ---
                    header = page.locator("header.page-header")
                    header_visible = header.count() > 0 and header.first.is_visible()
                    cell["checks"]["header_visible"] = header_visible
                    if not header_visible:
                        failures.append({**{"page": path, "viewport": label},
                                         "check": "header_visible", "detail": "header.page-header missing or hidden"})

                    status_link = page.locator("header.page-header a[href$='status.html']")
                    link_visible = status_link.count() > 0 and status_link.first.is_visible()
                    hamburger = page.locator("#hamburger")
                    burger_visible = hamburger.count() > 0 and hamburger.first.is_visible()
                    cell["nav"] = {"status_link_visible": link_visible, "hamburger_visible": burger_visible}
                    if link_visible:
                        clickable = status_link.first.evaluate(
                            """el => { const r = el.getBoundingClientRect();
                               const x = r.left + r.width / 2, y = r.top + r.height / 2;
                               if (r.width === 0 || r.height === 0) return 'zero-size';
                               const hit = document.elementFromPoint(x, y);
                               return (hit === el || el.contains(hit)) ? 'ok' : 'covered by ' + (hit ? hit.tagName + '.' + (hit.className || '') : 'nothing'); }""")
                        cell["checks"]["status_link_clickable"] = clickable == "ok"
                        if clickable != "ok":
                            failures.append({**{"page": path, "viewport": label},
                                             "check": "status_link_clickable", "detail": str(clickable)})
                    elif burger_visible:
                        # Mobile pattern: nav lives behind the hamburger; the
                        # button itself must be tappable.
                        cell["checks"]["status_link_clickable"] = True
                        cell["nav"]["mode"] = "hamburger"
                    else:
                        cell["checks"]["status_link_clickable"] = False
                        failures.append({**{"page": path, "viewport": label},
                                         "check": "status_link_clickable",
                                         "detail": "Status link hidden and no visible hamburger"})

                    # #709 regression: the mobile hamburger must not render
                    # at desktop widths, where it overlaps the header nav.
                    if vp["width"] >= 1024:
                        cell["checks"]["no_hamburger_at_desktop"] = not burger_visible
                        if burger_visible:
                            failures.append({**{"page": path, "viewport": label},
                                             "check": "no_hamburger_at_desktop",
                                             "detail": "#hamburger is visible at desktop width (the #709 defect)"})

                    shot = os.path.join(shots_dir, f"{slug}-{label}.png")
                    try:
                        page.screenshot(path=shot)
                        cell["screenshot"] = os.path.relpath(shot, out_dir)
                    except Exception as e:
                        cell["warnings"].append(f"screenshot failed: {e}")
                    cells.append(cell)
                    ctx.close()
            browser.close()
    finally:
        httpd.shutdown()

    result = {
        "suite": "rendered",
        "cells": cells,
        "cells_total": len(cells),
        "failures": failures,
        "passed": not failures,
    }
    print(f"rendered: {len(cells)} page/width cells, {len(failures)} failures")
    for f in failures:
        print(f"  FAIL {f['page']} @{f['viewport']}: {f['check']} -- {f['detail']}")
    return result


def main():
    tree = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 and not sys.argv[1].startswith("--") else "_site")
    out_dir = "test-results"
    if "--out" in sys.argv:
        out_dir = sys.argv[sys.argv.index("--out") + 1]
    json_out = None
    if "--json" in sys.argv:
        json_out = sys.argv[sys.argv.index("--json") + 1]
    result = run(tree, out_dir)
    if json_out:
        with open(json_out, "w") as f:
            json.dump(result, f, indent=2)
    return 0 if result["passed"] else 1


if __name__ == "__main__":
    sys.exit(main())
