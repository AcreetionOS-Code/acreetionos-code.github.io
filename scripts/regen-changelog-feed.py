#!/usr/bin/env python3
"""Regenerate changelog-feed.json (and community-stats.json) from GitHub.

Why this exists: the repo-committed changelog-feed.json is the Worker's
last-resort fallback for /api/changelog (index.js handleChangelog fetches
it from raw.githubusercontent.com / jsDelivr when the live GitHub API
yields nothing), and /changelog-feed.json + /community-stats.json are
served from the committed files. The hourly poller from issue #736
(scripts/projects-poller.py) publishes to the testing origin on ssh-us;
this script keeps the committed copies fresh from GitHub Actions so the
fallback never goes stale again. GitHub-only -- GitLab is retired and
must never come back into these feeds.

Changelog enumeration mirrors index.js handleChangelog exactly:
  - sources: org AcreetionOS-Code, then user spivanatalie64
  - repos: ?per_page=30&sort=pushed, top 8 per source
  - commits: ?per_page=10 per repo
  - entry: sha (12 chars), repo (repo name), message (first line,
    trimmed; empty and "Merge..." messages skipped), date (commit author
    date, else committer date, YYYY-MM-DD), author (commit author name,
    else ""), url (commit html_url), category (categorizeCommit below,
    a faithful port of the Worker's), source "GitHub"
  - deduped by sha (first occurrence wins), sorted by date descending
  - the file keeps the full enumerated list (no 50-entry cap; the cap is
    a live-endpoint concern in the Worker, not a file convention)

community-stats.json mirrors scripts/projects-poller.py build_stats:
full repo lists for the org plus spivanatalie64 and cobra3282000 (the
three sources the committed file has always counted), same field shape,
same totals/per_source/team_detail computation, latest_release null.
Org members come from the org members API; if that returns an empty
list (a repo-scoped token cannot always list membership), the member
list already recorded in the existing file is kept, exactly like the
poller does -- numbers are never invented.

Stdlib only. Token from GH_TOKEN or GITHUB_TOKEN (the workflow passes
the automatic GITHUB_TOKEN). Runs standalone:

  GH_TOKEN=... python3 scripts/regen-changelog-feed.py [--no-stats]
"""
from __future__ import annotations

import argparse
import json
import os
import re
import sys
import tempfile
import time
import urllib.error
import urllib.request
from datetime import datetime, timezone

API = "https://api.github.com"
GH_ORG = "AcreetionOS-Code"
GH_USER = "spivanatalie64"

# Sources for community-stats.json: the three accounts the committed
# file counts (see its per_source keys). The changelog itself uses only
# the org + GH_USER, matching the Worker.
STATS_SOURCES = [
    ("github-org:AcreetionOS-Code", "org", "AcreetionOS-Code"),
    ("github-user:spivanatalie64", "user", "spivanatalie64"),
    ("github-user:cobra3282000", "user", "cobra3282000"),
]


class GitHub:
    def __init__(self, token: str):
        self.token = token

    def request(self, path: str):
        url = path if path.startswith("http") else API + path
        headers = {
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "AcreetionOS-FeedRegen/1.0",
        }
        if self.token:
            headers["Authorization"] = f"Bearer {self.token}"
        for attempt in range(4):
            req = urllib.request.Request(url, headers=headers)
            try:
                with urllib.request.urlopen(req, timeout=30) as resp:
                    body = json.loads(resp.read().decode("utf-8"))
                    link = resp.headers.get("Link", "")
                    return body, link
            except urllib.error.HTTPError as e:
                if e.code in (403, 429, 502, 503) and attempt < 3:
                    time.sleep(2 ** attempt * 2)
                    continue
                if e.code == 404:
                    return None, ""
                raise
            except (urllib.error.URLError, TimeoutError):
                if attempt < 3:
                    time.sleep(2 ** attempt)
                    continue
                raise SystemExit(f"GitHub request failed: {url}")

    def paginate(self, path: str, max_pages: int = 10):
        out = []
        url = path
        pages = 0
        while url and pages < max_pages:
            data, link = self.request(url)
            if data is None:
                break
            if isinstance(data, list):
                out.extend(data)
            else:
                out.append(data)
            m = re.search(r'<([^>]+)>;\s*rel="next"', link)
            url = m.group(1) if m else None
            pages += 1
        return out


def categorize_commit(message: str) -> str:
    """Faithful port of categorizeCommit() in index.js (message only)."""
    msg = message.lower()
    if "cve-" in msg or "security" in msg or "vuln" in msg or "patch" in msg:
        return "security"
    if "kernel" in msg or "linux-" in msg or "nvidia" in msg or "mesa" in msg or "gpu" in msg:
        return "kernel"
    if "cinnamon" in msg or "theme" in msg or "desktop" in msg or "panel" in msg or "layout" in msg:
        return "desktop"
    if "package" in msg or "aur" in msg or "pamac" in msg or "firefox" in msg or "libreoffice" in msg:
        return "package"
    if "iso" in msg or "edition" in msg or "build" in msg or "release" in msg or "version" in msg:
        return "edition"
    return "system"


def build_changelog(gh: GitHub, now: datetime) -> dict:
    """Mirror handleChangelog's enumeration in index.js exactly."""
    entries = []
    seen = set()
    sources = [("orgs", GH_ORG), ("users", GH_USER)]
    for kind, slug in sources:
        repos, _ = gh.request(f"/{kind}/{slug}/repos?per_page=30&sort=pushed")
        if not isinstance(repos, list):
            continue
        for repo in repos[:8]:
            commits, _ = gh.request(
                f"/repos/{repo['full_name']}/commits?per_page=10"
            )
            if not isinstance(commits, list):
                continue
            for c in commits:
                sha = (c.get("sha") or "")[:12]
                if not sha or sha in seen:
                    continue
                seen.add(sha)
                commit = c.get("commit") or {}
                msg = (commit.get("message") or "").split("\n")[0].strip()
                if not msg or msg.startswith("Merge"):
                    continue
                author = commit.get("author") or {}
                committer = commit.get("committer") or {}
                when = author.get("date") or committer.get("date") or ""
                entries.append({
                    "sha": sha,
                    "repo": repo.get("name") or "",
                    "message": msg,
                    "date": when[:10],
                    "author": author.get("name") or "",
                    "url": c.get("html_url") or "",
                    "category": categorize_commit(msg),
                    "source": "GitHub",
                })
    # Worker: entries.sort((a, b) => b.date.localeCompare(a.date)) --
    # plain descending string sort on YYYY-MM-DD, stable.
    entries.sort(key=lambda e: e.get("date") or "", reverse=True)
    return {
        "entries": entries,
        "count": len(entries),
        "updated": now.isoformat(),
    }


def collect_stats_repos(gh: GitHub):
    all_repos = {}
    per_source = {}
    for key, kind, ident in STATS_SOURCES:
        if kind == "org":
            path = f"/orgs/{ident}/repos?per_page=100&type=all"
        else:
            path = f"/users/{ident}/repos?per_page=100"
        repos = gh.paginate(path)
        per_source[key] = repos
        for r in repos:
            all_repos.setdefault(r["full_name"], r)
    return all_repos, per_source


def build_stats(gh: GitHub, existing: dict, now: datetime) -> dict:
    """Mirror build_stats() in scripts/projects-poller.py."""
    _, per_source = collect_stats_repos(gh)

    repos_out = []
    totals = {"repos": 0, "stars": 0, "forks": 0, "open_issues": 0, "members": 0}
    per_source_out = {}
    for key, kind, ident in STATS_SOURCES:
        reps = per_source.get(key, [])
        stars = sum(int(r.get("stargazers_count") or 0) for r in reps)
        forks = sum(int(r.get("forks_count") or 0) for r in reps)
        issues = sum(int(r.get("open_issues_count") or 0) for r in reps)
        per_source_out[key] = {"repos": len(reps), "stars": stars, "issues": issues}
        totals["repos"] += len(reps)
        totals["stars"] += stars
        totals["forks"] += forks
        totals["open_issues"] += issues
        for r in reps:
            repos_out.append({
                "name": r.get("name"),
                "description": r.get("description") or "",
                "url": r.get("html_url"),
                "stars": int(r.get("stargazers_count") or 0),
                "forks": int(r.get("forks_count") or 0),
                "issues": int(r.get("open_issues_count") or 0),
                "language": r.get("language"),
            })
    repos_out.sort(key=lambda r: (r["name"] or "").lower())

    org_members = gh.paginate("/orgs/AcreetionOS-Code/members?per_page=100") or []
    org_member_logins = sorted(
        m["login"] for m in org_members if isinstance(m, dict) and m.get("login")
    )
    if not org_member_logins:
        # A repo-scoped token cannot always list org membership (may
        # return an empty list instead of an error). Keep the membership
        # the previous file already knew about rather than dropping
        # people -- same fallback as scripts/projects-poller.py.
        prev = ((existing.get("team_detail") or {}).get("github_org_members") or [])
        org_member_logins = sorted(str(x) for x in prev if x)
    logins = set(org_member_logins)
    logins.update(["spivanatalie64", "cobra3282000"])
    members = []
    for login in sorted(logins):
        user, _ = gh.request(f"/users/{login}")
        if isinstance(user, dict):
            members.append({
                "login": user.get("login", login),
                "avatar": user.get("avatar_url"),
                "url": user.get("html_url"),
            })
    totals["members"] = len(members)

    return {
        "repos": repos_out,
        "members": members,
        "totals": totals,
        "per_source": per_source_out,
        "team_detail": {
            "github_org_members": org_member_logins,
            "github_accounts": ["spivanatalie64", "cobra3282000"],
            "unique_people": sorted(logins),
        },
        "latest_release": None,
        "updated": now.isoformat(),
    }


def write_json(path: str, data: dict):
    """Atomic write, same shape as the poller (indent=1 + newline)."""
    directory = os.path.dirname(os.path.abspath(path))
    os.makedirs(directory, exist_ok=True)
    fd, tmp = tempfile.mkstemp(prefix=".regen-", dir=directory)
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as f:
            json.dump(data, f, indent=1)
            f.write("\n")
        os.replace(tmp, path)
    finally:
        if os.path.exists(tmp):
            os.unlink(tmp)


def load_json(path: str) -> dict:
    if os.path.exists(path):
        try:
            with open(path, encoding="utf-8") as f:
                return json.load(f)
        except (OSError, json.JSONDecodeError):
            return {}
    return {}


def main():
    ap = argparse.ArgumentParser()
    repo_root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    ap.add_argument("--changelog", default=os.path.join(repo_root, "changelog-feed.json"))
    ap.add_argument("--stats", default=os.path.join(repo_root, "community-stats.json"))
    ap.add_argument("--no-stats", action="store_true")
    args = ap.parse_args()

    token = os.environ.get("GH_TOKEN") or os.environ.get("GITHUB_TOKEN") or ""
    if not token:
        print("warning: no GH_TOKEN/GITHUB_TOKEN set; using unauthenticated "
              "GitHub API (rate limits are much lower)", file=sys.stderr)
    gh = GitHub(token)
    now = datetime.now(timezone.utc)

    changelog = build_changelog(gh, now)
    write_json(args.changelog, changelog)
    print(f"changelog: {changelog['count']} entries, updated {changelog['updated']}")

    if not args.no_stats:
        stats = build_stats(gh, load_json(args.stats), now)
        write_json(args.stats, stats)
        print(
            f"stats: {stats['totals']['repos']} repos, "
            f"{stats['totals']['members']} members, updated {stats['updated']}"
        )


if __name__ == "__main__":
    main()
