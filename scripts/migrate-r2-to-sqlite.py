#!/usr/bin/env python3
"""One-shot copy of the R2 subscriber/provider store into acreetionos-db (#760).

Why this exists: the Worker's sqlite backend (DB_BACKEND=sqlite) was rolled
back to R2 on 2026-12-01, and whatever R2 still holds has to be in the SQLite
file BEFORE DB_BACKEND is flipped — otherwise the site's public provider list
and the newsletter subscriber list would look empty. This copies; it does not
delete the R2 objects. The mail queue only exists in SQLite (enqueueMail is a
no-op on R2), so SQLite is the backend that actually delivers mail.

Run with `npm`-free stdlib only, from CI where CLOUDFLARE_API_TOKEN lives:

  CLOUDFLARE_API_TOKEN, CLOUDFLARE_ACCOUNT_ID  — read the acreetionos-hosting bucket
  DB_API_BASE, DB_API_TOKEN                     — write the db shim
  --delete-probe                                — also remove the diagnosis probe
                                                  row (newsletter-probe@acreetionos.org)
                                                  from R2, per the issue note

Idempotent: every write is an upsert keyed on the same identity the Worker
uses (email for subscribers, id for providers), so a re-run overwrites instead
of duplicating.
"""
import argparse
import json
import os
import secrets
import sys
import urllib.error
import urllib.parse
import urllib.request

BUCKET = "acreetionos-hosting"
PROBE_EMAIL = "newsletter-probe@acreetionos.org"
SUB_PREFIXES = {"subscriber-": "hosting", "nl-subscriber-": "newsletter"}


def cf_list(account, token, prefix):
    """Every object key under prefix, following the R2 cursor."""
    keys = []
    cursor = None
    while True:
        q = {"prefix": prefix, "per_page": "1000"}
        if cursor:
            q["cursor"] = cursor
        url = f"https://api.cloudflare.com/client/v4/accounts/{account}/r2/buckets/{BUCKET}/objects?{urllib.parse.urlencode(q)}"
        req = urllib.request.Request(url, headers={"Authorization": "Bearer " + token})
        with urllib.request.urlopen(req, timeout=30) as r:
            data = json.load(r)
        if not data.get("success"):
            raise RuntimeError(f"R2 list failed: {data.get('errors')}")
        keys.extend(o["key"] for o in data.get("result") or [])
        info = data.get("result_info") or {}
        if not info.get("is_truncated") or not info.get("cursor"):
            break
        cursor = info["cursor"]
    return keys


def cf_get(account, token, key):
    url = f"https://api.cloudflare.com/client/v4/accounts/{account}/r2/buckets/{BUCKET}/objects/{urllib.parse.quote(key)}"
    req = urllib.request.Request(url, headers={"Authorization": "Bearer " + token})
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.load(r)


def cf_delete(account, token, key):
    url = f"https://api.cloudflare.com/client/v4/accounts/{account}/r2/buckets/{BUCKET}/objects/{urllib.parse.quote(key)}"
    req = urllib.request.Request(url, method="DELETE", headers={"Authorization": "Bearer " + token})
    with urllib.request.urlopen(req, timeout=30) as r:
        return r.status < 300


def db_put(base, token, path, payload):
    req = urllib.request.Request(
        base.rstrip("/") + path,
        method="PUT",
        data=json.dumps(payload).encode(),
        headers={"Authorization": "Bearer " + token, "Content-Type": "application/json"},
    )
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.load(r) if r.status != 204 else None


def db_get(base, token, path):
    req = urllib.request.Request(
        base.rstrip("/") + path,
        headers={"Authorization": "Bearer " + token},
    )
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.load(r)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--delete-probe", action="store_true",
                    help="delete the newsletter-probe@acreetionos.org row from R2 after copying")
    args = ap.parse_args()

    account = os.environ.get("CLOUDFLARE_ACCOUNT_ID", "")
    cf_token = os.environ.get("CLOUDFLARE_API_TOKEN", "")
    base = os.environ.get("DB_API_BASE", "")
    db_token = os.environ.get("DB_API_TOKEN", "")
    missing = [k for k, v in {
        "CLOUDFLARE_ACCOUNT_ID": account, "CLOUDFLARE_API_TOKEN": cf_token,
        "DB_API_BASE": base, "DB_API_TOKEN": db_token,
    }.items() if not v]
    if missing:
        print("missing env: " + ", ".join(missing), file=sys.stderr)
        return 2

    copied_subs, skipped, probe_keys = 0, 0, []
    for prefix, default_list in SUB_PREFIXES.items():
        for key in cf_list(account, cf_token, prefix):
            rec = cf_get(account, cf_token, key)
            email = str(rec.get("email") or "").strip().lower()
            if not email:
                print(f"skip {key}: no email in record")
                skipped += 1
                continue
            if email == PROBE_EMAIL:
                probe_keys.append(key)
                print(f"skip {key}: diagnosis probe row")
                skipped += 1
                continue
            row = {
                "list": rec.get("list") or default_list,
                "email": email,
                "org": rec.get("org") or "",
                "subscribed": rec.get("subscribed") or "",
                # Old pre-double-opt-in rows have no token; db-api requires one.
                # A fresh token makes the row valid and still unmailable until
                # it is confirmed (confirmed_at stays null).
                "unsubscribe_token": rec.get("unsubscribe_token") or secrets.token_hex(24),
                "confirmed_at": rec.get("confirmed_at"),
            }
            db_put(base, db_token, "/subscribers", row)
            copied_subs += 1
            print(f"subscriber {row['list']} {email} confirmed={'yes' if row['confirmed_at'] else 'no'}")

    copied_prov = 0
    for key in cf_list(account, cf_token, "provider-"):
        rec = cf_get(account, cf_token, key)
        if not rec.get("id"):
            print(f"skip {key}: no id in record")
            skipped += 1
            continue
        db_put(base, db_token, "/providers", rec)
        copied_prov += 1
        print(f"provider {rec['id']} {rec.get('name') or ''}")

    if args.delete_probe:
        for key in probe_keys:
            if cf_delete(account, cf_token, key):
                print(f"deleted probe row from R2: {key}")

    # Read back so the run proves what the store holds instead of trusting PUTs.
    for lst in ("newsletter", "hosting"):
        s = db_get(base, db_token, f"/subscribers?list={lst}").get("subscribers", [])
        confirmed = [x for x in s if x.get("confirmed_at")]
        print(f"sqlite {lst}: {len(s)} rows, {len(confirmed)} confirmed")
    prov = db_get(base, db_token, "/providers?limit=1000").get("providers", [])
    print(f"sqlite providers: {len(prov)} rows")
    print(f"done: copied {copied_subs} subscribers, {copied_prov} providers, skipped {skipped}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
