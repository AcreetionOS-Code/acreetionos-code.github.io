#!/usr/bin/env python3
"""Build the site and run the full test suite. One command, locally
and in CI:

    python3 scripts/run-tests.py                # everything
    python3 scripts/run-tests.py --skip-rendered  # static suites only

Steps: build (scripts/build.py) -> link integrity -> chrome contract ->
sitemap consistency -> rendered browser tests. Every suite's results
land in test-results/ as JSON, plus a plain-language summary.md that
the GitHub workflow posts on the pull request and uploads as an
artifact. Exit code is 1 if any suite fails -- that is what makes the
CI check red. A red run on the current site means the pipeline found
something real; read the summary before assuming the pipeline broke.
"""
import argparse
import json
import os
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RESULTS = os.path.join(ROOT, "test-results")


def run_suite(name, argv):
    proc = subprocess.run(argv, cwd=ROOT, capture_output=True, text=True)
    sys.stdout.write(proc.stdout)
    if proc.stderr:
        sys.stderr.write(proc.stderr)
    result = None
    json_path = os.path.join(RESULTS, f"{name}.json")
    if os.path.isfile(json_path):
        with open(json_path) as f:
            result = json.load(f)
    return proc.returncode, result


def fmt_failures(suite, result, limit=40):
    lines = []
    if not result:
        return [f"- {suite}: suite did not produce results (crashed?)"]
    for f in result.get("failures", [])[:limit]:
        if suite == "links":
            lines.append(f"- `{f['page']}` links to `{f['target']}` -- {f['detail']}")
        elif suite == "chrome":
            lines.append(f"- `{f['page']}` -- {'; '.join(f['problems'])}")
        elif suite == "sitemap":
            lines.append(f"- {f['check']}: `{f['target']}`")
        elif suite == "rendered":
            lines.append(f"- `{f['page']}` @ {f['viewport']} -- {f['check']}: {f['detail']}")
    extra = len(result.get("failures", [])) - limit
    if extra > 0:
        lines.append(f"- ... and {extra} more (full list in the test-results artifact)")
    return lines or ["- none"]


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--skip-rendered", action="store_true",
                    help="skip the browser suite (no Playwright needed)")
    args = ap.parse_args()
    os.makedirs(RESULTS, exist_ok=True)
    py = sys.executable

    print("== build ==")
    proc = subprocess.run([py, os.path.join(ROOT, "scripts", "build.py")], cwd=ROOT,
                          capture_output=True, text=True)
    sys.stdout.write(proc.stdout)
    if proc.returncode != 0:
        sys.stderr.write(proc.stderr)
        print("BUILD FAILED")
        return 1
    tree = os.path.join(ROOT, "_site")

    suites = [
        ("links", [py, "tests/check_links.py", tree, "--json", os.path.join(RESULTS, "links.json")]),
        ("chrome", [py, "tests/check_chrome.py", tree, "--json", os.path.join(RESULTS, "chrome.json")]),
        ("sitemap", [py, "tests/check_sitemap.py", tree, "--json", os.path.join(RESULTS, "sitemap.json")]),
    ]
    if not args.skip_rendered:
        suites.append(("rendered", [py, "tests/rendered_smoke.py", tree,
                                    "--out", RESULTS, "--json", os.path.join(RESULTS, "rendered.json")]))

    outcomes = {}
    for name, argv in suites:
        print(f"== {name} ==")
        rc, result = run_suite(name, argv)
        outcomes[name] = (rc, result)

    overall = all(rc == 0 for rc, _ in outcomes.values())

    lines = []
    lines.append("# Site test results")
    lines.append("")
    lines.append(f"**Overall: {'PASS' if overall else 'FAIL'}** -- "
                 f"{sum(1 for rc, _ in outcomes.values() if rc == 0)}/{len(outcomes)} suites passed.")
    lines.append("")
    lines.append("| Suite | Result | Detail |")
    lines.append("|---|---|---|")
    for name, (rc, result) in outcomes.items():
        detail = ""
        if result:
            if name == "links":
                detail = f"{result['refs_internal']} internal links across {result['pages_scanned']} pages, {len(result['failures'])} unresolved"
            elif name == "chrome":
                detail = (f"mode `{result['mode']}`: {result['pages_passed']}/{result['pages_total']} pages pass, "
                          f"{len(result['allowlisted_deviations'])} allowlisted deviations, {len(result['failures'])} failures")
            elif name == "sitemap":
                detail = (f"{result['sitemap_urls_own_host']} sitemap URLs, {len(result['dead_entries'])} dead, "
                          f"{len(result['pages_missing_from_sitemap'])} pages missing")
            elif name == "rendered":
                detail = f"{result['cells_total']} page/width cells, {len(result['failures'])} failures"
        lines.append(f"| {name} | {'PASS' if rc == 0 else 'FAIL'} | {detail} |")
    lines.append("")
    for name, (rc, result) in outcomes.items():
        if rc != 0:
            lines.append(f"## Failures -- {name}")
            lines.extend(fmt_failures(name, result))
            lines.append("")
    chrome = outcomes.get("chrome", (0, None))[1]
    if chrome and chrome.get("allowlisted_deviations"):
        lines.append("## Known deviations (allowlisted, with reasons)")
        for d in chrome["allowlisted_deviations"][:25]:
            lines.append(f"- `{d['page']}` -- {d['reason']}")
        if len(chrome["allowlisted_deviations"]) > 25:
            lines.append(f"- ... and {len(chrome['allowlisted_deviations']) - 25} more (see chrome.json in the artifact)")
        lines.append("")
    lines.append("Screenshots and full JSON results are in the `site-ci-results` artifact on the Actions run.")
    lines.append("Reproduce locally: `python3 scripts/run-tests.py`")
    lines.append("")
    with open(os.path.join(RESULTS, "summary.md"), "w") as f:
        f.write("\n".join(lines))

    print("== summary ==")
    print("\n".join(lines))
    return 0 if overall else 1


if __name__ == "__main__":
    sys.exit(main())
