#!/usr/bin/env python3
"""Generate the daily AcreetionOS newsletter using AI and send via Gmail SMTP.

Scrapes ecosystem pages + news activity, sends to Worker API for AI analysis,
saves structured JSON to newsletters/ directory, and emails all subscribers.

Environment variables:
  EMAIL_ADDRESS      — Gmail address to send FROM (e.g. developers@acreetionos.org)
  EMAIL_APP_PASSWORD — Gmail App Password for the above account
  ADMIN_KEY          — SECRET_SAUCE admin key for Worker API
  WORKER_URL         — Base URL for Worker API (default: https://acreetionos.org/api)
  NEWSLETTER_DIR     — Directory for newsletter JSON files (default: newsletters)
"""

import json
import os
import re
import smtplib
import ssl
import sys
import time
from datetime import date, datetime, timezone
from email.mime.text import MIMEText
from email.utils import formataddr, formatdate
from urllib.request import Request, urlopen
from urllib.error import URLError

WORKER_URL = os.environ.get("WORKER_URL", "https://acreetionos.org/api")
NEWSLETTER_DIR = os.environ.get("NEWSLETTER_DIR", "newsletters")
REQUEST_TIMEOUT = int(os.environ.get("REQUEST_TIMEOUT", "90"))
EMAIL_ADDRESS = os.environ.get("EMAIL_ADDRESS", "")
EMAIL_PASSWORD = os.environ.get("EMAIL_APP_PASSWORD", "")
ADMIN_KEY = os.environ.get("ADMIN_KEY", "")

# How long a fact stays excluded after the newsletter offered it to the writer.
# The old generator had no memory: Dec 28-31 all led with the same v1.0-2026.12
# release because the feed kept offering it as "newest". A 7-day window forces
# the writer onto activity it has not already spent.
FACT_REUSE_WINDOW_DAYS = 7
# Prune the fact-history file so it cannot grow without bound.
FACT_HISTORY_KEEP_DAYS = 30
# Citations in the body must be internal links or a URL from the supplied fact
# list. The model was inventing URLs; this is the enforcement of "never invent".
ALLOWED_LINK_PREFIXES = (
    "https://acreetionos.org",
    "https://www.acreetionos.org",
    "https://blog.acreetionos.org",
)

# Discord's API rejects any message over 2000 characters.
DISCORD_MAX_CONTENT = 2000
# Message flag 64 = SUPPRESS_NOTIFICATIONS. Allowed on Execute Webhook.
DISCORD_SUPPRESS_NOTIFICATIONS = 64
# Cloudflare (in front of discord.com) blocks the default Python-urllib
# User-Agent with "error code: 1010" / HTTP 403, so send a real one.
DISCORD_USER_AGENT = ("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 "
                      "(KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36")

# Sources to scrape for ecosystem context
ECOSYSTEM_PAGES = [
    ("acreetionos.org", "https://acreetionos.org"),
    ("natalie.acreetionos.org", "https://natalie.acreetionos.org"),
    ("darren.acreetionos.org", "https://darren.acreetionos.org"),
    ("GitHub: AcreetionOS-Code", "https://github.com/AcreetionOS-Code"),
    ("GitHub: spivanatalie64", "https://github.com/spivanatalie64"),
    ("GitHub: cobra3282000", "https://github.com/cobra3282000"),
    ("GitLab: cobra3282000", "https://gitlab.acreetionos.org/cobra3282000"),
    ("GitLab: natalie", "https://gitlab.acreetionos.org/natalie"),
]


def fetch_text(url, timeout=None):
    req = Request(url, headers={"User-Agent": "AcreetionOS-Newsletter-Bot/1.0"})
    try:
        with urlopen(req, timeout=timeout or REQUEST_TIMEOUT) as resp:
            raw = resp.read()
            try:
                return raw.decode("utf-8", errors="replace")
            except Exception:
                return raw.decode("latin-1")
    except Exception as e:
        print(f"  Failed to fetch {url}: {e}", file=sys.stderr)
        return None


def fetch_json(url, data=None, timeout=None, headers=None):
    req_headers = {"User-Agent": "AcreetionOS-Newsletter-Bot/1.0"}
    if headers:
        req_headers.update(headers)
    req = Request(url, data=data, headers=req_headers)
    if data:
        req.add_header("Content-Type", "application/json")
    try:
        with urlopen(req, timeout=timeout or REQUEST_TIMEOUT) as resp:
            return json.loads(resp.read())
    except URLError as e:
        print(f"  HTTP error: {e.status} {e.reason}", file=sys.stderr)
        raise
    except Exception as e:
        print(f"  Request failed: {e}", file=sys.stderr)
        raise


def strip_html(html):
    if not html:
        return ""
    text = re.sub(r"<[^>]+>", " ", html)
    text = re.sub(r"\s+", " ", text).strip()
    if len(text) > 3000:
        text = text[:3000] + "..."
    return text


def load_existing_list(newsletter_dir):
    list_path = os.path.join(newsletter_dir, "list.json")
    if os.path.exists(list_path):
        with open(list_path) as f:
            return json.load(f)
    return []


def save_list(newsletter_dir, entries):
    list_path = os.path.join(newsletter_dir, "list.json")
    seen = {}
    for e in entries:
        seen[e.get("filename", "")] = e
    entries = list(seen.values())
    entries.sort(key=lambda e: e.get("filename", ""), reverse=True)
    with open(list_path, "w") as f:
        json.dump(entries, f, indent=2)
    print(f"  list.json updated ({len(entries)} newsletters)")


def scrape_ecosystem():
    print("Scraping AcreetionOS ecosystem pages...")
    parts = []
    for name, url in ECOSYSTEM_PAGES:
        print(f"  Fetching {name}...")
        html = fetch_text(url, timeout=30)
        if html:
            text = strip_html(html)
            parts.append(f"=== {name} ===\n{text}")
        else:
            parts.append(f"=== {name} ===\n(Unavailable)")
    return "\n\n".join(parts)


def fetch_news_activity():
    print("Fetching news activity from Worker API...")
    try:
        return fetch_json(f"{WORKER_URL}/news")
    except Exception as e:
        print(f"Failed to fetch news: {e}", file=sys.stderr)
        return {"articles": [], "activity": []}


def fetch_subscribers():
    """Fetch subscriber list from Worker API using admin key.

    The Worker returns only CONFIRMED subscriptions (bead 7k8), but this side
    re-checks the flag anyway: if a backend ever regresses, an unconfirmed
    row still cannot cause a mail to somebody who never asked. Defense that
    costs one filter expression is not defense in depth theater — it is the
    difference between "someone misconfigures the Worker and the least-harm
    outcome is a quieter inbox" and the opposite."""
    if not ADMIN_KEY:
        print("No ADMIN_KEY set — skipping subscriber fetch", file=sys.stderr)
        return []
    try:
        req = Request(f"{WORKER_URL}/newsletter/subscribers")
        req.add_header("X-Admin-Key", ADMIN_KEY)
        req.add_header("User-Agent", "AcreetionOS-Newsletter-Bot/1.0")
        with urlopen(req, timeout=30) as resp:
            data = json.loads(resp.read())
            subs = data.get("subscribers", [])
            # Rows from the 7k8 Worker are already confirmed-only (the response
            # does not even carry a confirmed_at field). Rows WITH the field
            # present and NULL are unconfirmed: drop them.
            def mailable(s):
                return "confirmed_at" not in s or bool(s["confirmed_at"])
            confirmed = [s for s in subs if mailable(s)]
            dropped = len(subs) - len(confirmed)
            if dropped:
                print(f"{dropped} unconfirmed subscriber row(s) silently dropped", file=sys.stderr)
            if data.get("pending"):
                print(f"{data['pending']} subscriber row(s) waiting for confirmation (not mailable)", file=sys.stderr)
            return confirmed
    except Exception as e:
        print(f"Failed to fetch subscribers: {e}", file=sys.stderr)
        return []


def send_email_smtp(to_email, subject, body_text, unsubscribe_url=""):
    """Send an email via Gmail SMTP using App Password."""
    if not EMAIL_ADDRESS or not EMAIL_PASSWORD:
        print("EMAIL_ADDRESS or EMAIL_APP_PASSWORD not set — skipping email send", file=sys.stderr)
        return False

    html_parts = []
    for paragraph in body_text.strip().split("\n\n"):
        p = paragraph.strip()
        if p:
            html_parts.append(f"<p>{p.replace(chr(10), '<br>')}</p>")

    html_body = "<html><body style='font-family:Roboto,sans-serif;color:#e5e5e5;background:#121212;padding:20px;max-width:600px;margin:0 auto'>"
    html_body += "<div style='text-align:center;margin-bottom:20px'>"
    html_body += "<img src='https://acreetionos.org/acreetionoslogo.webp' alt='AcreetionOS' width='60' height='60' style='border-radius:12px'>"
    html_body += "</div>"
    html_body += "".join(html_parts)
    if unsubscribe_url:
        html_body += f"<p style='margin-top:30px;font-size:12px;color:#777'><a href='{unsubscribe_url}' style='color:#2ecc71'>Unsubscribe</a> from these emails.</p>"
    html_body += "</body></html>"

    msg = MIMEText(html_body, "html")
    msg["Subject"] = subject
    msg["From"] = formataddr(("AcreetionOS Newsletter", EMAIL_ADDRESS))
    msg["To"] = to_email
    msg["Date"] = formatdate(localtime=True)
    msg["List-Unsubscribe"] = f"<{unsubscribe_url}>" if unsubscribe_url else ""

    try:
        context = ssl.create_default_context()
        with smtplib.SMTP_SSL("smtp.gmail.com", 465, context=context) as server:
            server.login(EMAIL_ADDRESS, EMAIL_PASSWORD)
            server.sendmail(EMAIL_ADDRESS, [to_email], msg.as_string())
        return True
    except Exception as e:
        print(f"  Failed to send email to {to_email}: {e}", file=sys.stderr)
        return False


def fact_key(item):
    """Stable identity for a news/activity item across runs.

    URL is the one field every upstream source gives us and the one that does
    not change when the AI rewords a headline. Items without a link (some
    commit rows) fall back to type+repo+message so the same commit cannot be
    re-offered as "new" every day.
    """
    url = (item.get("url") or "").strip()
    if url:
        return url.split("#")[0]
    raw = "|".join(str(item.get(k, "")) for k in ("type", "repo", "message", "name"))
    return "nourl:" + raw[:200]


def build_fact_list(articles, activity):
    """Flatten /api/news into one deduped list of citable facts.

    Articles (curated headliners) come first, then raw activity. Duplicate
    URLs collapse so the model is never offered the same commit twice with two
    different wordings. Every fact carries its own URL so the validator can
    check that the written body only cites sources we actually handed it.
    """
    facts = []
    seen = set()
    for item in list(articles) + list(activity):
        key = fact_key(item)
        if not key or key in seen:
            continue
        seen.add(key)
        facts.append({
            "id": key,
            "kind": item.get("tag") or item.get("type") or "Activity",
            "title": item.get("title") or item.get("message") or item.get("name") or "",
            "desc": item.get("desc") or "",
            "repo": item.get("repo") or "",
            "author": item.get("author") or "",
            "date": item.get("date") or "",
            "url": item.get("url") or "",
            "source": item.get("source") or "",
        })
    return facts


def load_fact_history(newsletter_dir):
    path = os.path.join(newsletter_dir, "facts-used.json")
    if os.path.exists(path):
        try:
            with open(path, encoding="utf-8") as f:
                data = json.load(f)
            return data if isinstance(data, dict) else {}
        except Exception:
            return {}
    return {}


def save_fact_history(newsletter_dir, history):
    path = os.path.join(newsletter_dir, "facts-used.json")
    with open(path, "w", encoding="utf-8") as f:
        json.dump(history, f, indent=2, sort_keys=True)


def prune_fact_history(history, today, keep_days=FACT_HISTORY_KEEP_DAYS):
    cutoff = today.toordinal() - keep_days
    out = {}
    for key, used_on in history.items():
        try:
            if date.fromisoformat(str(used_on)[:10]).toordinal() >= cutoff:
                out[key] = used_on
        except Exception:
            out[key] = used_on
    return out


def select_fresh_facts(facts, history, today, window_days=FACT_REUSE_WINDOW_DAYS, limit=12):
    """Exclude facts already offered within the reuse window, then cap the list."""
    fresh = []
    for fact in facts:
        used_on = history.get(fact["id"])
        if used_on:
            try:
                used_date = date.fromisoformat(str(used_on)[:10])
                if (today - used_date).days < window_days:
                    continue
            except ValueError:
                pass
        fresh.append(fact)
    return fresh[:limit]


def render_facts(facts):
    """Numbered fact list — the only source material the writer is given."""
    lines = []
    for i, fact in enumerate(facts, 1):
        title = " ".join(fact["title"].split())
        desc = " ".join(fact["desc"].split())
        bits = [f"[F{i}] ({fact['kind']}) {title}"]
        if fact.get("repo"):
            bits.append(f"repo={fact['repo']}")
        if fact.get("author"):
            bits.append(f"by {fact['author']}")
        if fact.get("date"):
            bits.append(f"date={fact['date']}")
        if desc:
            bits.append(f"detail: {desc}")
        if fact.get("url"):
            bits.append(f"url: {fact['url']}")
        lines.append(" | ".join(bits))
    return "\n".join(lines)


def validate_content(content, facts):
    """Reject output that cites a source not in the supplied fact list.

    The prompt says "never invent facts", but the model still did. This is the
    enforcement: every URL in the body must be an internal acreetionos.org
    link (rule 4 asks for those) or a URL that was in the fact list we handed
    it. A URL from nowhere means the paragraph is not grounded.
    """
    allowed = {fact["url"].rstrip(".,)") for fact in facts if fact.get("url")}
    urls = re.findall(r"https?://[^\s\)\]\>\"']+", content)
    for raw in urls:
        url = raw.rstrip(".,);:")
        if url.startswith(ALLOWED_LINK_PREFIXES):
            continue
        if url in allowed:
            continue
        return False, f"unverifiable URL not in fact list: {url}"
    if not urls:
        # A newsletter with zero links is either the deterministic fallback or
        # the model ignoring rule 4; treat the fallback path separately, and
        # reject a supposed AI response that cited nothing at all.
        return False, "no citations found in generated body"
    return True, ""


def build_fallback_digest(facts, date_display):
    """Deterministic, no-AI digest used only if the writer will not stay grounded."""
    lines = [f"What actually changed in AcreetionOS on {date_display}:"]
    for fact in facts[:6]:
        title = " ".join(fact["title"].split())
        if not title:
            continue
        desc = " ".join(fact["desc"].split())
        line = f"- {title}"
        if desc:
            line += f": {desc}"
        if fact.get("url"):
            line += f" ({fact['url']})"
        lines.append(line)
    lines.append("Full details: https://acreetionos.org/newsletter.html")
    return "\n".join(lines)


def generate_newsletter(date_str, date_display, filename):
    """Generate today's newsletter. Returns the newsletter dict, or None on AI failure.

    Never writes placeholder content — if the AI chain is down we return None and
    the caller exits non-zero, so the run is visible as failed and the next run
    retries instead of committing a fake "not available" newsletter.
    """
    if not ADMIN_KEY:
        # Loud, up-front, and unambiguous: an empty ADMIN_KEY sends
        # X-Admin-Key: "" to the Worker, which routes the call down the browser
        # reCAPTCHA path and 400s it three times before we learn anything.
        print(
            "ADMIN_KEY is NOT set — /api/chat will reject this run as a browser "
            "client (fix: map ADMIN_KEY: ${{ secrets.ADMIN_KEY }} in the workflow step).",
            file=sys.stderr,
        )
    news = fetch_news_activity()
    articles = news.get("articles", [])
    activity = news.get("activity", [])
    today = date.fromisoformat(date_str)

    # Build a deduped, citable fact list and drop anything offered recently.
    # The old code fed the raw scrape dump + /api/news text to the model and
    # asked it to pick a headline; that is how it invented details and kept
    # repeating the same release. Only these facts are given to the writer now.
    facts_all = build_fact_list(articles, activity)
    if not facts_all:
        print("No news facts available — refusing to generate an empty newsletter.", file=sys.stderr)
        return None
    history = load_fact_history(NEWSLETTER_DIR)
    facts = select_fresh_facts(facts_all, history, today)
    if not facts:
        print("Every fact is within the reuse window — falling back to the full list.", file=sys.stderr)
        facts = facts_all[:12]
    facts_text = render_facts(facts)

    print("Generating newsletter with AI...")
    system_prompt = (
        "You are the AcreetionOS newsletter writer. You write like a real "
        "open-source project communicator: specific, honest, and interesting. "
        "RULES:\n"
        "1. LEAD WITH THE HOOK. The first sentence must be the single most "
        "interesting thing that happened today (a release, a fix, a milestone, "
        "a community win). Never start with 'Dear community' or 'We're excited'.\n"
        "2. TITLE = REAL TOPIC. The subject line must name the actual news, e.g. "
        "'AcreetionOS CI now publishes ISOs automatically' or 'geocode-glib conflict "
        "resolved in acreetionos + acreetionos-xlibre'. Not 'Daily Update'.\n"
        "3. STRUCTURE: hook (1-2 sentences), 2-3 short sections with plain-text "
        "headers (Development / Community / Tip of the day), each 2-3 sentences. "
        "Total 250-400 words. Plain text, no markdown, no bullet lists.\n"
        "4. INCLUDE 2-3 INTERNAL LINKS naturally in the text: the homepage "
        "https://acreetionos.org/, the changelog https://acreetionos.org/changelog.html, "
        "docs https://acreetionos.org/docs.html, wiki https://acreetionos.org/wiki.html, "
        "or download https://acreetionos.org/flash.html. Only link where it makes sense.\n"
        "5. USE ONLY THE FACTS LIST. Every project claim, version, package name, "
        "username and URL must come from the numbered [F1]..[Fn] facts you are "
        "given. Never invent a fact, version, package or URL, and never cite a "
        "URL outside that list plus the internal links in rule 4.\n"
        "6. ONE VOICE: warm, competent, a little playful. No corporate filler."
    )
    user_prompt = (
        f"Write today's AcreetionOS newsletter for {date_display}.\n\n"
        f"Facts — the ONLY permitted source material:\n\n{facts_text}\n\n"
        f"Pick the ONE most interesting fact above and lead with it. Then cover "
        f"community news and one practical tip. Follow all rules from the system "
        f"prompt, and cite only URLs that appear in the facts or rule 4."
    )

    content = None
    last_ungrounded = None
    for attempt in range(3):
        try:
            # Same AI endpoint as the wiki (/api/chat) — server-to-server
            # calls authenticate with X-Admin-Key and skip reCAPTCHA.
            ai_response = fetch_json(
                f"{WORKER_URL}/chat",
                data=json.dumps({
                    "messages": [
                        {"role": "system", "content": system_prompt},
                        {"role": "user", "content": user_prompt},
                    ],
                    "max_tokens": 4096,
                }).encode(),
                timeout=180,
                headers={"X-Admin-Key": ADMIN_KEY},
            )
            candidate = (ai_response.get("content", "") or "").strip()
            if not candidate:
                raise ValueError("Empty AI response")
            ok, problem = validate_content(candidate, facts)
            if not ok:
                # Keep the last ungrounded attempt so we can tell "AI is down"
                # (retry the next run) from "AI keeps inventing" (fall back to
                # a deterministic digest built from the verified facts).
                last_ungrounded = candidate
                raise ValueError(problem)
            content = candidate
            break
        except Exception as e:
            print(f"AI generation attempt {attempt + 1} failed ({e})", file=sys.stderr)
            if attempt < 2:
                time.sleep(5)

    if not content:
        if last_ungrounded is not None and facts:
            print("AI output failed grounding checks after 3 attempts — writing deterministic digest from verified facts.", file=sys.stderr)
            content = build_fallback_digest(facts, date_display)
        else:
            print("AI generation failed after 3 attempts — not writing a placeholder newsletter.", file=sys.stderr)
            return None

    newsletter = {
        "subject": f"Daily AcreetionOS Update -- {date_display}",
        "date_display": date_display,
        "body": content,
    }

    with open(filename, "w") as f:
        json.dump(newsletter, f, indent=2)
    print(f"Saved: {filename}")

    entries = load_existing_list(NEWSLETTER_DIR)
    entries.append({
        "filename": f"{date_str}.json",
        "subject": newsletter["subject"],
        "date_display": date_display,
    })
    save_list(NEWSLETTER_DIR, entries)

    # Remember the facts we offered the writer so tomorrow's run moves on
    # instead of leading with the same release again. Pruned to stay bounded.
    today_iso = today.isoformat()
    for fact in facts:
        history[fact["id"]] = today_iso
    history = prune_fact_history(history, today)
    save_fact_history(NEWSLETTER_DIR, history)

    return newsletter


def send_to_subscribers(newsletter):
    """Email the newsletter to all subscribers. Only runs when SEND_EMAIL=1."""
    if not (EMAIL_ADDRESS and EMAIL_PASSWORD):
        print("EMAIL_ADDRESS/EMAIL_APP_PASSWORD not set — skipping email delivery. Set these in environment to send.")
        return False
    content = newsletter.get("body", "")
    print("Fetching subscribers...")
    subscribers = fetch_subscribers()
    if not subscribers:
        print("No subscribers to email")
        return False
    print(f"Sending newsletter to {len(subscribers)} subscribers via Gmail SMTP...")
    success_count = 0
    for sub in subscribers:
        email = sub.get("email", "")
        token = sub.get("unsubscribe_token", "")
        unsubscribe_url = f"https://acreetionos.org/api/newsletter/unsubscribe?email={email}&token={token}" if email and token else ""
        if email:
            ok = send_email_smtp(email, newsletter["subject"], content, unsubscribe_url)
            if ok:
                success_count += 1
            print(f"  {'OK' if ok else 'FAIL'} {email}")
        time.sleep(0.5)
    print(f"Sent {success_count}/{len(subscribers)} emails successfully")
    return True



def post_to_discord(newsletter):
    """Post a newsletter summary to the Discord webhook (no subscription needed).

    Uses the same incoming webhook as the n8n Discord nodes — the community
    channel people are already in. Never fails the run: Discord being down
    must not block email delivery.
    """
    webhook = os.environ.get("DISCORD_WEBHOOK_URL", "")
    if not webhook:
        print("No DISCORD_WEBHOOK_URL — skipping Discord push", file=sys.stderr)
        return False
    subject = newsletter.get("subject", "AcreetionOS Update")
    body = newsletter.get("body", "")
    # First 3 paragraphs as the Discord snippet
    paras = [p.strip() for p in body.split("\n\n") if p.strip()]
    snippet = "\n\n".join(paras[:3])
    date_display = newsletter.get("date_display", "")
    header = f"📬 **{subject}**\n\n"
    footer = ("\n\nRead the full newsletter: https://acreetionos.org/newsletter.html "
              "| Archive: https://acreetionos.org/newsletter-archive/")
    # Discord rejects content over 2000 chars with a 400, and the header and
    # footer are added on top of the snippet — so cap the assembled message,
    # not the snippet alone, or a long subject tips it over.
    budget = DISCORD_MAX_CONTENT - len(header) - len(footer) - 1
    if len(snippet) > budget:
        snippet = snippet[:budget] + "…"
    payload = {
        "content": f"{header}{snippet}{footer}",
        "username": "AcreetionOS Bot",
        # Never let AI-generated body text turn into an @everyone ping.
        "allowed_mentions": {"parse": []},
        # SUPPRESS_NOTIFICATIONS — the newsletter is posted into the channel and
        # nothing more. Documented as settable on Execute Webhook alongside
        # SUPPRESS_EMBEDS. The newsletter must never buzz anyone's phone.
        "flags": DISCORD_SUPPRESS_NOTIFICATIONS,
    }
    try:
        req = Request(webhook, data=json.dumps(payload).encode(),
                      headers={"Content-Type": "application/json",
                               # Discord sits behind Cloudflare, which answers
                               # Python's default User-Agent with
                               # "error code: 1010" and a 403. That was the real
                               # cause of the long-standing push failures.
                               "User-Agent": DISCORD_USER_AGENT})
        with urlopen(req, timeout=15) as resp:
            if resp.status not in (200, 204):
                print(f"Discord push: HTTP {resp.status}", file=sys.stderr)
                return False
            print(f"Discord push sent ({date_display})")
            return True
    except Exception as e:
        print(f"Discord push failed (non-fatal): {e}", file=sys.stderr)
        return False


def load_posted_state(newsletter_dir):
    """Map date -> timestamp for newsletters already pushed to Discord.

    The repeat bug: every 6-hourly intelligence-sync run loaded today's
    already-generated newsletter and posted it again (4-5 identical posts a
    day). Persisting "this date was posted" makes the code refuse a second
    push even if a workflow is re-run or a webhook env var creeps back in.
    """
    path = os.path.join(newsletter_dir, "posted.json")
    if os.path.exists(path):
        try:
            with open(path, encoding="utf-8") as f:
                data = json.load(f)
            return data if isinstance(data, dict) else {}
        except Exception:
            return {}
    return {}


def save_posted_state(newsletter_dir, posted):
    path = os.path.join(newsletter_dir, "posted.json")
    with open(path, "w", encoding="utf-8") as f:
        json.dump(posted, f, indent=2, sort_keys=True)


def main():
    today = date.today()
    date_str = today.strftime("%Y-%m-%d")
    date_display = today.strftime("%B %d, %Y")
    filename = os.path.join(NEWSLETTER_DIR, f"{date_str}.json")

    os.makedirs(NEWSLETTER_DIR, exist_ok=True)

    # SEND_EMAIL=1 is the "daily delivery" mode (send-newsletter.yml).
    # Without it we only build the file, never email (intelligence-sync.yml).
    send_email = os.environ.get("SEND_EMAIL", "0") == "1"

    newsletter = None
    if os.path.exists(filename):
        print(f"Newsletter already exists: {filename}")
        try:
            with open(filename, encoding="utf-8") as f:
                newsletter = json.load(f)
        except Exception as e:
            print(f"Failed to read existing newsletter: {e}", file=sys.stderr)
            newsletter = None
    else:
        newsletter = generate_newsletter(date_str, date_display, filename)
        if newsletter is None:
            # AI is down — fail the workflow so the next scheduled run retries.
            sys.exit(1)

    # Push to Discord (#upland) — reaches the community without them
    # subscribing to email. At most ONCE per date: only send-newsletter.yml
    # sets DISCORD_WEBHOOK_URL (intelligence-sync no longer does), and the
    # posted marker is the belt to that suspenders so a re-run cannot duplicate.
    posted = load_posted_state(NEWSLETTER_DIR)
    if newsletter and os.environ.get("DISCORD_WEBHOOK_URL"):
        if date_str in posted:
            print(f"Discord: already posted {date_str} — skipping")
        elif post_to_discord(newsletter):
            posted[date_str] = datetime.now(timezone.utc).isoformat()
            save_posted_state(NEWSLETTER_DIR, posted)

    if send_email:
        if newsletter:
            send_to_subscribers(newsletter)
    else:
        print("SEND_EMAIL not set — skipping email delivery.")


if __name__ == "__main__":
    main()
