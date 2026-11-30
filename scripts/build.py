#!/usr/bin/env python3
"""Assemble the deployable site tree, deterministically.

Copies the repository's site files into an output directory (default
``_site/``) in sorted order, byte for byte. This is the one assembly step
that staging (testing.acreetionos.org) and production both come from --
instead of ad-hoc copies made by hand, the same build runs everywhere:

    python3 scripts/build.py                 # repo root -> _site/
    python3 scripts/build.py --out /tmp/tree # custom output directory

Only non-site material is excluded (VCS metadata, CI config, the issue
tracker database, node modules, build/test output). Everything else --
every page, stylesheet, script, image and data file -- is copied exactly
as it lives in the repo, so what the test suite checks is what ships.
"""
import argparse
import os
import shutil
import sys

EXCLUDE_DIRS = {
    ".git",
    ".github",
    ".beads",
    "node_modules",
    "_site",
    "test-results",
    "__pycache__",
}
EXCLUDE_FILES = {
    ".gitignore",
}


def build(source, out):
    source = os.path.abspath(source)
    out = os.path.abspath(out)
    if out == source or out.startswith(source + os.sep) and os.path.basename(out) != "_site":
        # Building into a subdirectory of the source is fine only for the
        # conventional output names; refuse anything that could eat the repo.
        if os.path.basename(out) not in ("_site", "test-results"):
            raise SystemExit(f"refusing to build into {out}: inside the source tree")
    if os.path.isdir(out):
        shutil.rmtree(out)
    copied = 0
    total_bytes = 0
    for root, dirs, files in os.walk(source):
        dirs[:] = sorted(d for d in dirs if d not in EXCLUDE_DIRS)
        rel_root = os.path.relpath(root, source)
        for name in sorted(files):
            if name in EXCLUDE_FILES:
                continue
            src = os.path.join(root, name)
            rel = name if rel_root == "." else os.path.join(rel_root, name)
            dest = os.path.join(out, rel)
            os.makedirs(os.path.dirname(dest), exist_ok=True)
            shutil.copyfile(src, dest)
            copied += 1
            total_bytes += os.path.getsize(dest)
    return copied, total_bytes


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--source", default=os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                    help="source tree (default: the repo root, parent of scripts/)")
    ap.add_argument("--out", default=None,
                    help="output directory (default: <source>/_site)")
    args = ap.parse_args()
    out = args.out or os.path.join(os.path.abspath(args.source), "_site")
    copied, total = build(args.source, out)
    print(f"build: {copied} files, {total} bytes -> {out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
