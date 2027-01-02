#!/usr/bin/env python3
"""Generate the AcreetionOS Apps directory and one page per app from the F-Droid repo index."""
import datetime
import html
import json
import os
import re
import shutil
import subprocess
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FDROID = sys.argv[1] if len(sys.argv) > 1 else "/data/data/com.termux/files/home/acreetion-fdroid-repo"
INDEX = os.path.join(FDROID, "repo", "index-v2.json")
ICON_SRC = os.path.join(FDROID, "repo", "icons")
FDROID_BASE = "https://fdroid.acreetionos.org/repo/"
RELEASE_BASE = "https://github.com/AcreetionOS-Code/acreetionos-code.github.io/releases/download/apps-2027-01/"
RELEASE_PACKAGES = {
    "org.acreetionos.apps.deepseek",
    "org.acreetionos.apps.followmyhealth",
    "org.acreetionos.apps.github",
    "org.acreetionos.gmsguard",
    "org.acreetionos.player",
    "org.acreetionos.apps.publicregistry",
    "org.acreetionos.tor",
    "org.acreetionos.apps.x",
}
SITE = "https://acreetionos.org"
TEMPLATE = open(os.path.join(ROOT, "analytics.html"), encoding="utf-8").read()

YOUTUBE_OVERRIDE = {
    "name": "Acreetion YouTube",
    "summary": "Native, ad-free YouTube client with official Data API discovery and real subscriptions",
    "description": (
        "Acreetion YouTube is the native AcreetionOS YouTube client, replacing the old web wrapper.\n\n"
        "It uses the official YouTube Data API v3 with your own API key for Search, Popular, channel uploads and video metadata. "
        "You can optionally connect your Google account with read-only access (youtube.readonly) using the TV / limited-input device flow to load your real YouTube subscription list. "
        "No Google Play services are used, and credentials stay on the device.\n\n"
        "Native ad-free playback resolves video and audio streams with NewPipeExtractor and plays them with bundled mpv/FFmpeg. "
        "The VLC-style player includes double-tap seek, swipe seeking, swipe volume and brightness, aspect ratio/zoom, 0.25x-3x speed, rotate, sleep timer, resume position, and SponsorBlock skipping.\n\n"
        "Version 2.0 is installed on the Pixel 10 and will be published to the Acreetion F-Droid repository at the next server sync.\n\n"
        "This is an unofficial personal client. It is not affiliated with or endorsed by YouTube or Google."
    ),
    "categories": ["Multimedia"],
    "license": "Unknown",
    "sdk_note": "Native 2.0 build",
    "download": False,
    "icon": "org.acreetionos.apps.youtube.1.png",
    "source": "",
    "override_version": ("2.0", 2),
}


def slug_for(pkg):
    s = pkg
    if s.startswith("org.acreetionos.apps."):
        s = s[len("org.acreetionos.apps."):]
    elif s.startswith("org.acreetionos."):
        s = s[len("org.acreetionos."):]
    return re.sub(r"[^a-z0-9]+", "-", s.lower()).strip("-")


def human_size(n):
    try:
        n = int(n)
    except Exception:
        return ""
    if n >= 1024 * 1024:
        return f"{n / (1024 * 1024):.1f} MB"
    if n >= 1024:
        return f"{n / 1024:.0f} KB"
    return f"{n} B"


def date_from_ms(ms):
    try:
        return datetime.datetime.fromtimestamp(int(ms) / 1000, datetime.timezone.utc).strftime("%Y-%m-%d")
    except Exception:
        return ""


def linkify(text):
    escaped = html.escape(text or "")
    # Link bare http(s) URLs after escaping.
    def repl(m):
        url = m.group(1)
        trailing = ""
        while url and url[-1] in ".,;:)":
            trailing = url[-1] + trailing
            url = url[:-1]
        return f'<a href="{url}" target="_blank" rel="noopener">{url}</a>{trailing}'
    return re.sub(r"(https?://[^\s<]+)", repl, escaped)


def paragraphs(text):
    text = (text or "").strip()
    if not text:
        return "<p>No description provided.</p>"
    out = []
    for block in re.split(r"\n\s*\n", text):
        block = block.strip()
        if not block:
            continue
        out.append("<p>" + linkify(block).replace("\n", "<br>") + "</p>")
    return "\n".join(out)


def meta_head(html_text, title, description, canonical, keywords):
    desc = (description or "").replace('"', "&quot;").replace("\n", " ")
    if len(desc) > 300:
        desc = desc[:297] + "..."
    t = html.escape(title)
    kw = html.escape(keywords)
    # Replace title
    html_text = re.sub(r"<title>.*?</title>", f"<title>{t}</title>", html_text, count=1, flags=re.S)
    # description / keywords meta
    html_text = re.sub(r'<meta name="description" content="[^"]*">',
                       f'<meta name="description" content="{desc}">', html_text, count=1)
    html_text = re.sub(r'<meta name="keywords" content="[^"]*">',
                       f'<meta name="keywords" content="{kw}">', html_text, count=1)
    # canonical + og/twitter urls/titles/descriptions
    html_text = re.sub(r'<link rel="canonical" href="[^"]*">',
                       f'<link rel="canonical" href="{canonical}">', html_text, count=1)
    html_text = re.sub(r'<meta property="og:url" content="[^"]*" >',
                       f'<meta property="og:url" content="{canonical}" >', html_text, count=1)
    html_text = re.sub(r'<meta property="og:title" content="[^"]*" >',
                       f'<meta property="og:title" content="{t}" >', html_text, count=1)
    html_text = re.sub(r'<meta property="og:description" content="[^"]*" >',
                       f'<meta property="og:description" content="{desc}" >', html_text, count=1)
    html_text = re.sub(r'<meta name="twitter:url" content="[^"]*" >',
                       f'<meta name="twitter:url" content="{canonical}" >', html_text, count=1)
    html_text = re.sub(r'<meta name="twitter:title" content="[^"]*" >',
                       f'<meta name="twitter:title" content="{t}" >', html_text, count=1)
    html_text = re.sub(r'<meta name="twitter:description" content="[^"]*" >',
                       f'<meta name="twitter:description" content="{desc}" >', html_text, count=1)
    return html_text


def build_page(title, description, url_path, main_html, keywords="AcreetionOS apps, Android, F-Droid, privacy", extra_script=""):
    s = meta_head(TEMPLATE, title, description, SITE + url_path, keywords)
    s = s.replace("<head>", '<head>\n<base href="/">', 1)
    s = s.replace("</head>", '  <link rel="stylesheet" href="/apps/apps.css">\n</head>', 1)
    m = re.search(r'      <div class="wrap">\s*<main id="main-content">.*?</main>', s, re.S)
    assert m, "main block not found"
    block = m.group(0)
    wrap_prefix = block[:block.find('<main id="main-content">')]
    s = s[:m.start()] + wrap_prefix + '<main id="main-content">\n' + main_html + '        </main>' + s[m.end():]
    if extra_script:
        s = s.replace("</body>", extra_script + "\n</body>", 1)
    return s


MASTER_ICONS = {
    "adapter": "adapter-512.png",
    "calendar": "calendar-512.png",
    "cloud": "cloud-512.png",
    "contacts": "contacts-512.png",
    "docs": "docs-512.png",
    "launcher": "launcher-512.png",
    "launcher-legacy": "launcher-legacy-512.png",
    "messages": "messages-512.png",
    "phone": "phone-512.png",
    "photos": "photos-512.png",
    "postdrip": "postdrip-512.png",
    "services": "services-512.png",
    "tty": "tty-512.png",
    "tube": "tube-512.png",
    "view3d": "view3d-512.png",
    "watch": "watch-512.png",
}


def make_fallback_icon(dest_svg, name):
    tail = name
    if tail.lower().startswith("acreetion "):
        tail = tail[len("acreetion "):]
    elif tail.lower().startswith("postdrip"):
        tail = "Postdrip"
    letters = ""
    for word in re.split(r"\s+", tail.strip()):
        if word:
            letters += word[0].upper()
        if len(letters) >= 2:
            break
    if not letters:
        letters = "A"
    letters = html.escape(letters[:2])
    svg = f"""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 192 192" width="192" height="192" role="img" aria-label="{html.escape(name)}">
<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#2b2042"/><stop offset="1" stop-color="#141020"/></linearGradient></defs>
<rect width="192" height="192" rx="44" fill="url(#g)"/>
<circle cx="96" cy="96" r="72" fill="none" stroke="#3ddc97" stroke-width="5" opacity=".55"/>
<text x="96" y="125" font-family="Roboto,Arial,sans-serif" font-size="68" font-weight="800" text-anchor="middle" fill="#f2f3f5">{letters}</text>
</svg>
"""
    with open(dest_svg, "w", encoding="utf-8") as f:
        f.write(svg)


VECTOR_ICONS = {
    "org.acreetionos.player": "res/drawable/ic_launcher.xml",
    "org.acreetionos.gmsguard": "res/drawable/ic_gmsguard.xml",
    "org.acreetionos.tor": "res/drawable/ic_launcher.xml",
}
ADAPTIVE_RING_ICONS = {
    "org.acreetionos.eclipse": "res/drawable/ic_ring.xml",
    "org.acreetionos.eclipse.icons": "res/drawable/ic_ring.xml",
}


def aapt2_env():
    env = os.environ.copy()
    lib = "/data/data/com.termux/files/usr/tmp/libfix/root/data/data/com.termux/files/usr/lib"
    if os.path.isdir(lib):
        env["LD_LIBRARY_PATH"] = lib + (":" + env.get("LD_LIBRARY_PATH", "") if env.get("LD_LIBRARY_PATH") else "")
    return env


def extract_apk_png_icon(apk, icons_out, pkg):
    """Extract the highest-density mipmap/ic_launcher PNG from an APK."""
    try:
        out = subprocess.run(["aapt2", "dump", "resources", apk], capture_output=True, text=True, env=aapt2_env()).stdout
    except Exception:
        out = ""
    rank = {"mdpi": 1, "hdpi": 2, "xhdpi": 3, "xxhdpi": 4, "xxxhdpi": 5, "anydpi": 0, "anydpi-v26": 0, "anydpi-v33": 0}
    best = None
    for m in re.finditer(r"    resource 0x[0-9a-f]+ (?:mipmap|drawable)/ic_launcher\n((?:      .*\n)+)", out):
        block = m.group(1)
        for em in re.finditer(r"\(([^)]+)\) \(file\) (\S+) type=(\w+)", block):
            dens, path, typ = em.group(1), em.group(2), em.group(3)
            if typ != "PNG":
                continue
            score = rank.get(dens, 0.5)
            if best is None or score > best[0]:
                best = (score, path)
    if best is None:
        return None
    try:
        with zipfile.ZipFile(apk) as z:
            data = z.read(best[1])
        dest = pkg + ".png"
        with open(os.path.join(icons_out, dest), "wb") as f:
            f.write(data)
        return dest
    except Exception:
        return None


def parse_vector_paths(apk, xml_path, fallback_color="#3ddc97"):
    try:
        out = subprocess.run(["aapt2", "dump", "xmltree", apk, "--file", xml_path],
                             capture_output=True, text=True, env=aapt2_env()).stdout
    except Exception:
        out = ""
    vw = re.search(r"viewportWidth\([^)]*\)=([0-9.]+)", out)
    vh = re.search(r"viewportHeight\([^)]*\)=([0-9.]+)", out)
    w = vw.group(1) if vw else "48"
    h = vh.group(1) if vh else "48"
    paths = []
    chunks = re.split(r"\n      E: path", out)
    for block in chunks[1:]:
        fc = re.search(r"fillColor\([^)]*\)=([^\n]+)", block)
        pd = re.search(r'pathData\([^)]*\)="([^"]+)"', block)
        if not pd:
            continue
        color = fc.group(1).strip() if fc else fallback_color
        if color.startswith("#"):
            if len(color) == 9:
                color = "#" + color[3:]
        else:
            color = fallback_color
        fill_type = re.search(r"fillType\([^)]*\)=(\d+)", block)
        rule = ' fill-rule="evenodd"' if fill_type and fill_type.group(1) == "1" else ""
        paths.append(f'<path d="{html.escape(pd.group(1))}" fill="{html.escape(color)}"{rule}/>')
    return w, h, "".join(paths)


def make_vector_svg(dest_svg, apk, xml_path):
    w, h, paths = parse_vector_paths(apk, xml_path)
    if not paths:
        return False
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}" width="192" height="192">{paths}</svg>\n'
    with open(dest_svg, "w", encoding="utf-8") as f:
        f.write(svg)
    return True


def make_ring_icon_svg(dest_svg, apk, xml_path):
    w, h, paths = parse_vector_paths(apk, xml_path, fallback_color="#3ddc97")
    if not paths:
        return False
    # 108dp adaptive canvas, center the 24dp ring at 3x.
    svg = ('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="192" height="192">'
           '<rect width="108" height="108" fill="#141218"/>'
           f'<g transform="translate(18,18) scale(3)">{paths}</g></svg>\n')
    with open(dest_svg, "w", encoding="utf-8") as f:
        f.write(svg)
    return True


def resolve_icon(pkg, slug, name, meta, icons_out, apk):
    """Copy a real icon from the F-Droid repo when present, otherwise make a branded SVG fallback."""
    icon_meta = meta.get("icon", {}).get("en-US") if isinstance(meta.get("icon"), dict) else None
    candidates = []
    if isinstance(icon_meta, dict) and icon_meta.get("name"):
        nm = icon_meta["name"]
        candidates.append(os.path.join(FDROID, "repo", nm.lstrip("/")))
        candidates.append(os.path.join(ICON_SRC, os.path.basename(nm)))
    for fn in sorted(os.listdir(ICON_SRC)):
        if fn.startswith(pkg + ".") and fn.endswith(".png"):
            candidates.append(os.path.join(ICON_SRC, fn))
    for src in candidates:
        if os.path.exists(src):
            dest = pkg + ".png"
            shutil.copy2(src, os.path.join(icons_out, dest))
            return dest
    if apk and os.path.exists(apk):
        png = extract_apk_png_icon(apk, icons_out, pkg)
        if png:
            return png
        if pkg in VECTOR_ICONS:
            dest = pkg + ".svg"
            if make_vector_svg(os.path.join(icons_out, dest), apk, VECTOR_ICONS[pkg]):
                return dest
        if pkg in ADAPTIVE_RING_ICONS:
            dest = pkg + ".svg"
            if make_ring_icon_svg(os.path.join(icons_out, dest), apk, ADAPTIVE_RING_ICONS[pkg]):
                return dest
    master = MASTER_ICONS.get(slug)
    if master:
        src = os.path.join(FDROID, "icons", master)
        if os.path.exists(src):
            dest = pkg + ".png"
            shutil.copy2(src, os.path.join(icons_out, dest))
            return dest
    dest = pkg + ".svg"
    make_fallback_icon(os.path.join(icons_out, dest), name)
    return dest


def main():
    data = json.load(open(INDEX, encoding="utf-8"))
    packages = data["packages"]
    apps_dir = os.path.join(ROOT, "apps")
    icons_out = os.path.join(apps_dir, "icons")
    os.makedirs(icons_out, exist_ok=True)

    apps = []
    used_slugs = set()
    for pkg, rec in packages.items():
        meta = rec.get("metadata", {})
        versions = rec.get("versions", {})
        # Latest version by versionCode, then added time.
        best = None
        for h, v in versions.items():
            vc = v.get("manifest", {}).get("versionCode", 0)
            added = v.get("added", 0)
            key = (vc, added)
            if best is None or key > best[0]:
                best = (key, h, v)
        if best is None:
            continue
        v = best[2]
        man = v.get("manifest", {})
        slug = slug_for(pkg)
        name_pre = (meta.get("name") or {}).get("en-US") or pkg
        apk_path = os.path.join(FDROID, "repo", v.get("file", {}).get("name", "").lstrip("/"))
        icon_name = resolve_icon(pkg, slug, name_pre, meta, icons_out, apk_path)

        name = (meta.get("name") or {}).get("en-US") or pkg
        summary = (meta.get("summary") or {}).get("en-US") or ""
        description = (meta.get("description") or {}).get("en-US") or summary
        categories = meta.get("categories") or []
        license_name = meta.get("license") or "Unknown"
        source = meta.get("sourceCode") or ""
        issue = meta.get("issueTracker") or ""
        website = meta.get("website") or ""
        author = meta.get("author") or ""
        version_name = man.get("versionName", "")
        version_code = man.get("versionCode", "")
        size = v.get("file", {}).get("size")
        size_text = human_size(size)
        apk_name = os.path.basename(v.get("file", {}).get("name", ""))
        download = FDROID_BASE + apk_name if apk_name else ""
        from_release = False
        if pkg in RELEASE_PACKAGES and apk_name:
            download = RELEASE_BASE + apk_name
            from_release = True
        last_updated = date_from_ms(meta.get("lastUpdated") or v.get("added"))
        perms = []
        for p in man.get("usesPermission", []) or []:
            pn = p.get("name") if isinstance(p, dict) else None
            if pn:
                if pn.startswith("android.permission."):
                    pn = pn[len("android.permission."):]
                perms.append(pn)
        slug = slug_for(pkg)
        if slug in used_slugs:
            slug = slug_for(pkg) + "-" + str(version_code)
        used_slugs.add(slug)

        if slug == "youtube":
            ov = YOUTUBE_OVERRIDE
            name = ov["name"]
            summary = ov["summary"]
            description = ov["description"]
            categories = ov["categories"]
            license_name = ov["license"]
            source = ov["source"]
            version_name, version_code = ov["override_version"]
            download = RELEASE_BASE + "AcreetionYouTube-2.0.apk"
            from_release = True
            size_text = "33 MB"
            apk_name = "AcreetionYouTube-2.0.apk"
            last_updated = "2027-01-01"
            perms = ["INTERNET", "ACCESS_NETWORK_STATE"]

        apps.append({
            "pkg": pkg, "slug": slug, "name": name, "summary": summary, "description": description,
            "categories": categories, "license": license_name, "source": source, "issue": issue,
            "website": website, "author": author, "version_name": version_name, "version_code": version_code,
            "size_text": size_text, "download": download, "apk_name": apk_name, "icon": icon_name,
            "last_updated": last_updated, "perms": perms, "from_release": from_release,
        })

    apps.sort(key=lambda a: a["name"].lower())

    # ---- individual app pages ----
    for a in apps:
        name = a["name"]
        summary = a["summary"]
        cats = "".join(f'<span class="chip">{html.escape(c)}</span>' for c in a["categories"])
        ver = html.escape(str(a["version_name"])) + (f" ({a['version_code']})" if a["version_code"] != "" else "")
        if a["download"]:
            dl = f'<a class="btn" href="{html.escape(a["download"])}">Download APK ({html.escape(a["size_text"])})</a>'
            if a.get("from_release"):
                install_note = ("This direct download is hosted on the AcreetionOS GitHub release while the live F-Droid index finishes syncing. "
                                f'Once synced it will also be available from the Acreetion F-Droid repository <a href="{FDROID_BASE}">{FDROID_BASE}</a>.')
            else:
                install_note = ("Direct downloads come from the AcreetionOS F-Droid repository "
                                f'<a href="{FDROID_BASE}">{FDROID_BASE}</a>. Add that repo in F-Droid or Acreetion Store for updates.')
        else:
            dl = f'<a class="btn" href="{FDROID_BASE}">Acreetion F-Droid repo</a>'
            install_note = ("This build is installed on the Pixel 10. "
                            f'The repository lives at <a href="{FDROID_BASE}">{FDROID_BASE}</a>.')
        src_html = f'<a href="{html.escape(a["source"])}" target="_blank" rel="noopener">{html.escape(a["source"])}</a>' if a["source"] else "Not listed"
        issue_html = f'<a href="{html.escape(a["issue"])}" target="_blank" rel="noopener">{html.escape(a["issue"])}</a>' if a["issue"] else "Not listed"
        site_html = f'<a href="{html.escape(a["website"])}" target="_blank" rel="noopener">{html.escape(a["website"])}</a>' if a["website"] else ""
        meta_rows = [
            ("Package", f'<code>{html.escape(a["pkg"])}</code>'),
            ("Version", ver),
            ("Updated", html.escape(a["last_updated"]) or "Unknown"),
            ("Size", html.escape(a["size_text"]) or "—"),
            ("License", html.escape(str(a["license"]))),
        ]
        if a["author"]:
            meta_rows.insert(1, ("Author", html.escape(str(a["author"]))))
        if src_html != "Not listed":
            meta_rows.append(("Source code", src_html))
        if issue_html != "Not listed":
            meta_rows.append(("Issue tracker", issue_html))
        if site_html:
            meta_rows.append(("Website", site_html))
        details = "".join(f"<dt>{k}</dt><dd>{v}</dd>" for k, v in meta_rows)
        perms_html = ""
        if a["perms"]:
            perm_items = "".join(f"<li><code>{html.escape(p)}</code></li>" for p in a["perms"])
            perms_html = f'<div class="card"><h2>Permissions requested</h2><ul class="perm-list">{perm_items}</ul></div>'
        main_html = f'''        <div class="app-hero">
          <img class="app-icon-lg" src="/apps/icons/{html.escape(a["icon"])}" alt="{html.escape(name)} icon" width="160" height="160">
          <div class="app-hero-text">
            <p class="app-kicker">AcreetionOS App</p>
            <h1>{html.escape(name)}</h1>
            <p class="app-summary">{html.escape(summary)}</p>
            <div class="app-chips">{cats}</div>
            <div class="app-actions">{dl}<a class="btn btn-ghost" href="/apps/">All apps</a></div>
            <p class="meta">Package <code>{html.escape(a["pkg"])}</code></p>
          </div>
        </div>

        <div class="card">
          <h2>About {html.escape(name)}</h2>
          {paragraphs(a["description"])}
        </div>

        <div class="app-two-col">
          <div class="card">
            <h2>App details</h2>
            <dl class="kv">{details}</dl>
          </div>
          <div class="card">
            <h2>Install and updates</h2>
            <p>{install_note}</p>
            <p>All apps work with your own accounts and your own servers. Nothing is preconfigured with someone else's accounts, and none of the apps require Google Play services.</p>
            <p><a href="/apps/">Browse all AcreetionOS apps</a> &middot; <a href="/privacy.html">Privacy Policy</a> &middot; <a href="/app-terms.html">App Terms</a></p>
          </div>
        </div>

        {perms_html}
'''
        page = build_page(f"{name} — AcreetionOS", summary, f"/apps/{a['slug']}/", main_html,
                          keywords=f"{name}, AcreetionOS, Android app, F-Droid, {', '.join(a['categories'])}")
        d = os.path.join(apps_dir, a["slug"])
        os.makedirs(d, exist_ok=True)
        with open(os.path.join(d, "index.html"), "w", encoding="utf-8") as f:
            f.write(page)

    # ---- hub page ----
    cats = sorted({c for a in apps for c in a["categories"]})
    chips = "".join(f'<button class="chip app-filter" data-cat="{html.escape(c)}">{html.escape(c)}</button>' for c in cats)
    cards = []
    for a in apps:
        cats_arr = html.escape(" ".join(a["categories"]))
        cards.append(
            f'<a class="app-card" href="/apps/{a["slug"]}/" data-name="{html.escape((a["name"] + " " + a["summary"] + " " + a["pkg"]).lower())}" data-cats="{cats_arr}">'
            f'<img src="/apps/icons/{html.escape(a["icon"])}" alt="" width="64" height="64" loading="lazy">'
            f'<span class="app-card-body"><strong>{html.escape(a["name"])}</strong>'
            f'<span class="app-card-summary">{html.escape(a["summary"])}</span>'
            f'<span class="app-card-meta">v{html.escape(str(a["version_name"]))} &middot; {html.escape(a["categories"][0] if a["categories"] else "App")}</span></span></a>'
        )
    hub_main = f'''        <div class="apps-hero">
          <h1>AcreetionOS <span>Apps</span></h1>
          <p>Native, private, de-Googled apps for your phone. Built as personal replacements for stock Google apps and shared because people asked. Every app uses your own accounts and your own servers, with no ads and no Google Play services.</p>
          <p class="meta">{len(apps)} apps &middot; <a href="{FDROID_BASE}">Acreetion F-Droid repo</a> &middot; <a href="/app-terms.html">App Terms</a></p>
        </div>
        <div class="apps-tools">
          <input id="appSearch" type="search" placeholder="Search apps..." aria-label="Search apps">
        </div>
        <div class="apps-filters" id="appFilters">
          <button class="chip app-filter is-active" data-cat="">All</button>
          {chips}
        </div>
        <div class="apps-grid" id="appsGrid">
          {chr(10).join(cards)}
        </div>
        <div class="card" id="appsEmpty" hidden>
          <p>No apps match your search.</p>
        </div>
        <div class="card">
          <h2>Install address for F-Droid</h2>
          <p>Add the AcreetionOS repository to F-Droid or Acreetion Store:</p>
          <p><code>{FDROID_BASE}</code></p>
          <p>These apps were built as personal replacements for the stock Google apps (to get off Google Mobile Services tracking) and made public because people asked. You use them with <strong>your own accounts and your own servers</strong>: no app is preconfigured with the developer's server or accounts, and nothing routes through them.</p>
          <p><a href="/privacy.html">Privacy Policy</a> &middot; <a href="/app-terms.html">App Terms</a> &middot; <a href="https://terms.acreetionos.org/">Website Terms</a></p>
        </div>
'''
    hub = build_page("Apps — AcreetionOS", "AcreetionOS apps: native, private, de-Googled Android apps including YouTube, Player, Camera, Keyboard, Launcher, Mail, Maps, Messages and more.",
                     "/apps/", hub_main, keywords="AcreetionOS apps, Android apps, F-Droid, de-Googled, privacy apps",
                     extra_script='  <script src="/apps/apps.js" defer></script>')
    with open(os.path.join(apps_dir, "index.html"), "w", encoding="utf-8") as f:
        f.write(hub)
    print(f"Generated {len(apps)} app pages + hub in {apps_dir}")


if __name__ == "__main__":
    main()
