#!/usr/bin/env python3
"""Hourly projects poller: publish changelog-feed.json and community-stats.json.

Why this exists: the old poller lived outside this repo in a workspace that is
gone, so on 2026-12-02 both feeds froze and the changelog page went quiet. This
is the replacement and it is GitHub-only on purpose -- GitLab is retired and
must never come back into these feeds. It publishes the exact paths the
production Worker proxies from testing.acreetionos.org:
  /changelog-feed.json  and  /community-stats.json

Stdlib only: this runs from a systemd timer on the US server, and I am not
installing a Python package there just to poll the GitHub API.
"""
from __future__ import annotations

import argparse
import concurrent.futures
import json
import os
import re
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timedelta, timezone

API = "https://api.github.com"

# The three sources the site has always counted. GitLab is deliberately absent.
SOURCES = [
    ("github-org:AcreetionOS-Code", "org", "AcreetionOS-Code"),
    ("github-user:spivanatalie64", "user", "spivanatalie64"),
    ("github-user:cobra3282000", "user", "cobra3282000"),
]

# Only commits made by the project count as changelog entries. Forks bring in
# upstream authors (Richard Hughes, weblate, ...) and those are not our changes.
TEAM_RE = re.compile(
    r"spivanatalie64|cobra3282000|natalie|darren|acreetion", re.IGNORECASE
)

PER_REPO_KEEP = 5  # matches the old feed's last-5-per-repo shape, keeps the file bounded
GLOBAL_CAP = 250
OVERLAP = timedelta(hours=6)  # re-read a little before the last update so a slow hour is not lost
DEFAULT_LOOKBACK = timedelta(days=30)
MAX_COMMIT_PAGES = 2  # first 100 newest commits per repo is plenty when we keep 5


class GitHub:
    def __init__(self, token: str):
        if not token:
            raise SystemExit("GH_TOKEN/GITHUB_TOKEN is not set")
        self.token = token

    def request(self, path: str):
        url = path if path.startswith("http") else API + path
        for attempt in range(4):
            req = urllib.request.Request(
                url,
                headers={
                    "Authorization": f"Bearer {self.token}",
                    "Accept": "application/vnd.github+json",
                    "X-GitHub-Api-Version": "2022-11-28",
                    "User-Agent": "AcreetionOS-ProjectsPoller/1.0",
                },
            )
            try:
                with urllib.request.urlopen(req, timeout=30) as resp:
                    body = json.loads(resp.read().decode("utf-8"))
                    link = resp.headers.get("Link", "")
                    return body, link
            except urllib.error.HTTPError as e:
                if e.code in (403, 429, 502, 503) and attempt < 3:
                    # secondary rate limit / transient edge: back off, do not spin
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


def parse_ts(value: str | None) -> datetime:
    if not value:
        return datetime.now(timezone.utc)
    try:
        return datetime.fromisoformat(value.replace("Z", "+00:00"))
    except ValueError:
        return datetime.now(timezone.utc)


def categorize(repo: str, message: str) -> str:
    """Match the categories the old poller produced; order matters.

    Security first (so 'security layer' never lands in system), then edition
    (installer/ISO work), then package, then desktop, default system.
    """
    text = f"{repo} {message}".lower()
    if re.search(r"security|\bcve\b|vulnerab|hardening|ssl|tls", text):
        return "security"
    if re.search(r"\bcalamares\b|\binstaller\b|\biso\b|\bedition\b|release v\d", text):
        return "edition"
    if re.search(r"\bpackage\b|\bpackages\b|\bpkg\b|blacklist", text):
        return "package"
    if re.search(r"desktop|cinnamon|wallpaper|\bicon|panel|taskbar|theme|wayland|x11|gnome|plasma|greeter|\bgui\b", text):
        return "desktop"
    if re.search(r"kernel", text):
        return "kernel"
    return "system"


def collect_repos(gh: GitHub):
    """Return (all_repos, per_source) from the three GitHub sources."""
    all_repos = {}
    per_source = {}
    for key, kind, ident in SOURCES:
        if kind == "org":
            path = f"/orgs/{ident}/repos?per_page=100&type=all"
        else:
            path = f"/users/{ident}/repos?per_page=100"
        repos = gh.paginate(path)
        per_source[key] = repos
        for r in repos:
            all_repos.setdefault(r["full_name"], r)
    return all_repos, per_source


def is_team_commit(commit: dict) -> bool:
    author = commit.get("author") or {}
    c = commit.get("commit", {}).get("author") or {}
    blob = " ".join(
        str(x or "")
        for x in (author.get("login"), c.get("name"), c.get("email"))
    )
    return bool(TEAM_RE.search(blob))


def fetch_repo_commits(gh: GitHub, repo: dict, since_iso: str, until_dt: datetime):
    full = repo["full_name"]
    # Forks (Floorp, fwupd, opencode...) have upstream authors most of the time;
    # query only the project's own authors there so one request still finds
    # Natalie's work on a fork without paging through upstream noise.
    if repo.get("fork"):
        commits = []
        for login in ("spivanatalie64", "cobra3282000"):
            q = urllib.parse.urlencode(
                {"since": since_iso, "per_page": 100, "author": login}
            )
            data, _ = gh.request(f"/repos/{full}/commits?{q}")
            if data:
                commits.extend(data)
    else:
        commits = []
        url = f"/repos/{full}/commits?" + urllib.parse.urlencode(
            {"since": since_iso, "per_page": 100}
        )
        for _ in range(MAX_COMMIT_PAGES):
            data, link = gh.request(url)
            if not data:
                break
            commits.extend(data)
            m = re.search(r'<([^>]+)>;\s*rel="next"', link)
            if not m:
                break
            url = m.group(1)

    out = []
    for c in commits or []:
        if not is_team_commit(c):
            continue
        commit = c.get("commit", {})
        author = commit.get("author") or {}
        date_raw = author.get("date") or ""
        try:
            date_dt = datetime.fromisoformat(date_raw.replace("Z", "+00:00"))
        except ValueError:
            continue
        if date_dt > until_dt + timedelta(minutes=5):
            continue
        message = (commit.get("message") or "").strip().splitlines()
        message = message[0] if message else ""
        name = commit.get("author", {}).get("name") or (c.get("author") or {}).get("login") or ""
        out.append({
            "sha": c.get("sha", "")[:12],
            "repo": repo.get("name") or full.split("/")[-1],
            "message": message[:240],
            "date": date_dt.date().isoformat(),
            "author": name,
            "url": c.get("html_url") or f"https://github.com/{full}/commit/{c.get('sha','')}",
            "category": categorize(repo.get("name") or "", message),
            "source": "GitHub",
            "_sort": date_dt.timestamp(),
        })
    return out


def build_changelog(gh: GitHub, existing: dict, now: datetime) -> dict:
    # Never carry GitLab entries forward -- the site is GitHub-only now.
    old_entries = [
        e for e in existing.get("entries", [])
        if e.get("source") != "GitLab"
        and "gitlab.acreetionos.org" not in (e.get("url") or "")
    ]
    last_updated = parse_ts(existing.get("updated"))
    since_dt = max(last_updated - OVERLAP, now - DEFAULT_LOOKBACK)
    since_iso = since_dt.strftime("%Y-%m-%dT%H:%M:%SZ")

    all_repos, _ = collect_repos(gh)
    active = [r for r in all_repos.values() if (r.get("pushed_at") or "") >= since_iso]

    fresh = []
    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as ex:
        futs = [ex.submit(fetch_repo_commits, gh, r, since_iso, now) for r in active]
        for fut in concurrent.futures.as_completed(futs):
            try:
                fresh.extend(fut.result())
            except Exception as e:  # one bad repo must not kill the whole feed
                print(f"warning: repo poll failed: {e}", file=sys.stderr)

    # sha dedupe: org and user mirrors of the same repo share commit shas
    by_sha = {}
    for e in old_entries + fresh:
        sha = e.get("sha") or ""
        if not sha:
            continue
        e.pop("_sort", None)
        by_sha[sha] = e

    entries = list(by_sha.values())
    # day granularity only in the output; sort by real date where known
    # (old entries only have YYYY-MM-DD, which sorts correctly as a prefix)
    entries.sort(key=lambda e: (e.get("date") or "", e.get("sha") or ""), reverse=True)

    # Keep the file bounded like the old poller did: newest 5 per repo,
    # then a global ceiling of 250.
    per_repo = {}
    pruned = []
    for e in entries:
        key = e.get("repo") or ""
        if per_repo.get(key, 0) >= PER_REPO_KEEP:
            continue
        per_repo[key] = per_repo.get(key, 0) + 1
        pruned.append(e)
    pruned = pruned[:GLOBAL_CAP]

    return {
        "entries": pruned,
        "count": len(pruned),
        "updated": now.isoformat(),
    }


def build_stats(gh: GitHub, existing: dict, now: datetime) -> dict:
    all_repos, per_source = collect_repos(gh)

    repos_out = []
    totals = {"repos": 0, "stars": 0, "forks": 0, "open_issues": 0, "members": 0}
    per_source_out = {}
    for key, kind, ident in SOURCES:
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

    # Members: org members plus the two project accounts, same as the old feed.
    org_members = gh.paginate("/orgs/AcreetionOS-Code/members?per_page=100") or []
    org_member_logins = sorted(
        m["login"] for m in org_members if isinstance(m, dict) and m.get("login")
    )
    if not org_member_logins:
        # The fine-grained PAT on the server cannot list org membership
        # (returns an empty list instead of an error). Keep the membership
        # the previous file already knew about rather than dropping people.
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


def write_json(path: str, data: dict, keep_owner_of: bool = True):
    """Atomic write; keep the existing file's owner when run as root.

    The testing web root is owned by natalie-ai and served by nginx. Running
    the timer as root is fine for writing, but leaving root-owned files in
    there causes confusion later, so mirror the existing file/dir owner.
    """
    directory = os.path.dirname(os.path.abspath(path))
    os.makedirs(directory, exist_ok=True)
    fd, tmp = tempfile.mkstemp(prefix=".poller-", dir=directory)
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as f:
            json.dump(data, f, indent=1)
            f.write("\n")
        os.chmod(tmp, 0o644)
        if keep_owner_of and os.geteuid() == 0:
            ref = path if os.path.exists(path) else directory
            st = os.stat(ref)
            try:
                os.chown(tmp, st.st_uid, st.st_gid)
            except OSError:
                pass
        os.replace(tmp, path)
    finally:
        if os.path.exists(tmp):
            os.unlink(tmp)


def main():
    ap = argparse.ArgumentParser()
    repo_root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    ap.add_argument("--changelog", default=os.path.join(repo_root, "changelog-feed.json"))
    ap.add_argument("--stats", default=os.path.join(repo_root, "community-stats.json"))
    ap.add_argument("--no-stats", action="store_true")
    args = ap.parse_args()

    token = os.environ.get("GH_TOKEN") or os.environ.get("GITHUB_TOKEN") or ""
    gh = GitHub(token)
    now = datetime.now(timezone.utc)

    existing = {}
    if os.path.exists(args.changelog):
        try:
            with open(args.changelog, encoding="utf-8") as f:
                existing = json.load(f)
        except (OSError, json.JSONDecodeError):
            existing = {}

    changelog = build_changelog(gh, existing, now)
    write_json(args.changelog, changelog)
    print(f"changelog: {changelog['count']} entries, updated {changelog['updated']}")

    if not args.no_stats:
        existing_stats = {}
        if os.path.exists(args.stats):
            try:
                with open(args.stats, encoding="utf-8") as f:
                    existing_stats = json.load(f)
            except (OSError, json.JSONDecodeError):
                existing_stats = {}
        stats = build_stats(gh, existing_stats, now)
        write_json(args.stats, stats)
        print(
            f"stats: {stats['totals']['repos']} repos, "
            f"{stats['totals']['members']} members, updated {stats['updated']}"
        )


if __name__ == "__main__":
    main()
