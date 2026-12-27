// Wiki search + guide generation for wiki.html.
// Why this is readable instead of the old one-liner: the AI-down fallback is
// what people actually see when the free models are busy, and it has to show
// the Arch Wiki article cleanly — not dump raw wikitext into marked.parse().

var searchCache = {};
var WIKI_API_URL = "https://iso.acreetionos.org:8448/wikiapi.php";
var WIKI_BASE = "https://wiki.archlinux.org/title/";
// How much clean article text goes into the AI prompt. The old code sent
// 3000 chars of raw wikitext, which wasted most of it on templates/categories
// and cut off mid-word; clean text plus a word-boundary cut fixes both.
var GUIDE_CONTEXT_CHARS = 3000;

var input = document.getElementById("search-input"),
    btn = document.getElementById("search-btn"),
    results = document.getElementById("results"),
    modal = document.getElementById("wiki-modal"),
    progressArea = document.getElementById("progress-area"),
    contentArea = document.getElementById("content-area"),
    modalTitle = document.getElementById("modal-title-result"),
    modalBody = document.getElementById("modal-body"),
    modalLink = document.getElementById("modal-link"),
    rawBtn = document.getElementById("show-raw-btn"),
    rawBox = document.getElementById("raw-source"),
    rawText = document.getElementById("raw-source-text"),
    BAR = document.getElementById("progress-bar"),
    PSTEP = document.getElementById("progress-steps"),
    PREV = document.getElementById("preview-area");

// Kept for the open guide so "Show raw source" has something to toggle after
// the article fetch finishes. Reset on every produceGuide() call.
var currentRawSource = "";

function escHtml(value) {
  return (value || "").replace(/&/g, "&amp;").replace(/</g, "&lt;")
    .replace(/>/g, "&gt;").replace(/"/g, "&quot;").replace(/'/g, "&#39;");
}

function setBar(percent) {
  BAR.style.transform = "scaleX(" + (percent / 100) + ")";
}

function setStep(text, state) {
  if (state === "progress") {
    PSTEP.innerHTML = '<div style="color:var(--acreetion-green);font-size:.85rem"><span style="display:inline-block;width:16px;height:16px;border:2px solid var(--acreetion-box-border);border-top-color:var(--acreetion-green);border-radius:50%;animation:spin .7s linear infinite;vertical-align:middle;margin-right:6px"></span> ' + text + "</div>";
  } else if (state === "done") {
    PSTEP.innerHTML = '<div style="color:var(--acreetion-green);font-size:.85rem"><span style="color:var(--acreetion-green);font-weight:700;margin-right:6px">\u2713</span> ' + text + "</div>";
  } else {
    PSTEP.innerHTML = '<div style="color:#666;font-size:.85rem"><span style="margin-right:6px">\u25CB</span> ' + text + "</div>";
  }
}

// Walk a parsed DOM node and return readable text. Block elements get
// newlines so "Related articles /Privacy /Profile on RAM" does not become one
// mashed string, and reference markers/edit links are skipped — that is noise
// both in the AI prompt and in the fallback.
function nodeText(node) {
  if (node.nodeType === 3) return node.nodeValue || "";
  if (node.nodeType !== 1) return "";
  var tag = node.tagName.toLowerCase();
  if (tag === "script" || tag === "style" || tag === "noscript" || tag === "svg") return "";
  if (tag === "sup" && /(^|\s)reference(\s|$)/.test(node.className || "")) return "";
  if (node.classList && (node.classList.contains("mw-editsection") || node.classList.contains("noprint"))) return "";
  var text = "";
  for (var i = 0; i < node.childNodes.length; i++) text += nodeText(node.childNodes[i]);
  if (/^(p|div|li|tr|h[1-6]|pre|blockquote|dt|dd|table)$/.test(tag)) return "\n" + text + "\n";
  return text;
}

function htmlToText(html) {
  if (!html) return "";
  var doc = new DOMParser().parseFromString(String(html), "text/html");
  var text = nodeText(doc.body);
  return text.replace(/[ \t]+/g, " ").replace(/ *\n */g, "\n")
    .replace(/\n{3,}/g, "\n\n").trim();
}

// The AI context has to stop eventually, but not in the middle of a word.
function truncateText(text, max) {
  if (!text || text.length <= max) return text || "";
  var cut = text.slice(0, max);
  var space = cut.lastIndexOf(" ");
  if (space > max * 0.7) cut = cut.slice(0, space);
  return cut.replace(/[.,;:\s]+$/, "") + "\n\n[...]";
}

// Last-resort cleaner for the worker proxy fallback, which only returns
// wikitext. Strips the templates/categories that made the raw fallback
// unreadable when the parse endpoint is unreachable.
function wikitextToText(wikitext) {
  if (!wikitext) return "";
  var s = String(wikitext);
  s = s.replace(/<!--[\s\S]*?-->/g, " ");
  // Templates nest ({{App|...|{{AUR|...}}}}), so peel innermost first.
  var prev;
  do {
    prev = s;
    s = s.replace(/\{\{[^{}]*\}\}/g, " ");
  } while (s !== prev);
  s = s.replace(/\[\[(?:Category|File|Image|Media):[^\]]*\]\]/gi, " ");
  s = s.replace(/\[\[([^\]|]+)\|([^\]]+)\]\]/g, "$2");
  s = s.replace(/\[\[([^\]]+)\]\]/g, "$1");
  s = s.replace(/\[(https?:\/\/\S+)\s+([^\]]+)\]/g, "$2 ($1)");
  s = s.replace(/\[(https?:\/\/\S+)\]/g, "$1");
  s = s.replace(/^\s*={1,6}\s*(.*?)\s*={1,6}\s*$/gm, "$1");
  s = s.replace(/'''?/g, "");
  s = s.replace(/<\/?[a-zA-Z][^>]*>/g, "");
  s = s.replace(/[ \t]+/g, " ").replace(/ *\n */g, "\n").replace(/\n{3,}/g, "\n\n");
  return s.trim();
}

// Only http(s), same-article anchors and Arch Wiki relative paths survive.
// Everything else (javascript:, data:, vbscript:) is dropped.
function safeWikiUrl(value) {
  var v = String(value || "").trim();
  if (!v) return "";
  if (/^(javascript|vbscript|data):/i.test(v)) return "";
  if (v.charAt(0) === "#") return v;
  if (v.indexOf("//") === 0) return "https:" + v;
  if (v.charAt(0) === "/") return "https://wiki.archlinux.org" + v;
  if (/^https?:\/\//i.test(v)) return v;
  return "";
}

var WIKI_TAGS = {
  a: 1, p: 1, br: 1, b: 1, strong: 1, i: 1, em: 1, u: 1, s: 1, del: 1, ins: 1,
  code: 1, pre: 1, kbd: 1, samp: 1, var: 1, ul: 1, ol: 1, li: 1, dl: 1, dt: 1, dd: 1,
  h1: 1, h2: 1, h3: 1, h4: 1, h5: 1, h6: 1, blockquote: 1, table: 1, thead: 1,
  tbody: 1, tfoot: 1, tr: 1, td: 1, th: 1, caption: 1, colgroup: 1, col: 1, hr: 1,
  img: 1, sub: 1, sup: 1, div: 1, span: 1, figure: 1, figcaption: 1, abbr: 1,
  cite: 1, q: 1, small: 1, center: 1
};
var WIKI_ATTRS = {
  href: 1, src: 1, alt: 1, title: 1, colspan: 1, rowspan: 1, scope: 1,
  headers: 1, start: 1, reversed: 1, type: 1, value: 1, width: 1, height: 1,
  align: 1
};

// Arch Wiki's rendered HTML is trusted-ish but still third-party input going
// into innerHTML: allowlist the tags/attributes we want, strip the rest.
function sanitizeWikiHtml(html) {
  if (!html) return "";
  var doc = new DOMParser().parseFromString(String(html), "text/html");
  var bad = doc.body.querySelectorAll("script,style,link,meta,iframe,frame,object,embed,form,input,button,select,textarea,noscript,canvas,svg,math,video,audio,source,track");
  for (var b = bad.length - 1; b >= 0; b--) bad[b].remove();

  var nodes = doc.body.querySelectorAll("*");
  for (var i = 0; i < nodes.length; i++) {
    var el = nodes[i];
    if (!el.parentNode) continue;
    var tag = el.tagName.toLowerCase();
    if (!WIKI_TAGS[tag]) {
      // Unknown wrapper: keep its content, drop the tag.
      var parent = el.parentNode;
      while (el.firstChild) parent.insertBefore(el.firstChild, el);
      parent.removeChild(el);
      continue;
    }
    var attrs = Array.prototype.slice.call(el.attributes);
    for (var a = 0; a < attrs.length; a++) {
      var name = attrs[a].name.toLowerCase();
      var val = attrs[a].value;
      if (!WIKI_ATTRS[name] || name.indexOf("on") === 0) {
        el.removeAttribute(attrs[a].name);
        continue;
      }
      if (name === "href" || name === "src") {
        var safe = safeWikiUrl(val);
        if (safe) el.setAttribute(name, safe);
        else el.removeAttribute(name);
      }
    }
    if (tag === "a") {
      el.setAttribute("target", "_blank");
      el.setAttribute("rel", "noopener noreferrer");
    }
    if (tag === "img") el.setAttribute("loading", "lazy");
  }
  return doc.body.innerHTML;
}

// Sanitizer for AI Markdown output. Same idea as above, but Markdown can
// also produce tables/h1-h6, and the model must never inject scripts.
function sanitizeGuideHtml(html) {
  var holder = document.createElement("div");
  holder.innerHTML = html;
  var bad = holder.querySelectorAll("script,iframe,object,embed,link,meta,style,form,input,button,textarea,select");
  for (var b = bad.length - 1; b >= 0; b--) bad[b].remove();
  var all = holder.querySelectorAll("*");
  for (var i = 0; i < all.length; i++) {
    var attrs = Array.prototype.slice.call(all[i].attributes);
    for (var j = 0; j < attrs.length; j++) {
      var name = attrs[j].name;
      if (name.indexOf("on") === 0 || /javascript:/i.test(attrs[j].value)) {
        all[i].removeAttribute(name);
      }
    }
  }
  return holder.innerHTML;
}

// One parse request returns both the rendered HTML (for the fallback) and the
// wikitext (for Show raw source). formatversion=2 returns wikitext as a plain
// string; older MediaWiki returns {"*": "..."}.
async function fetchArticle(topic) {
  var api = WIKI_API_URL + "?action=parse&page=" + encodeURIComponent(topic) +
    "&prop=text%7Cwikitext&disableeditsection=1&disabletoc=1&format=json&formatversion=2&origin=*";
  try {
    var res = await fetch(api);
    if (res.ok) {
      var data = await res.json();
      var parsed = data && data.parse;
      if (parsed && (parsed.text || parsed.wikitext)) {
        var wt = parsed.wikitext || "";
        if (wt && typeof wt === "object") wt = wt["*"] || "";
        return { html: parsed.text || "", wikitext: wt };
      }
    }
  } catch (e) {}

  // Worker proxy fallback. It only returns wikitext, so the caller cleans it
  // with wikitextToText() when there is no rendered HTML.
  try {
    var res2 = await fetch("/api/wikisearch?title=" + encodeURIComponent(topic));
    if (res2.ok) {
      var data2 = await res2.json();
      if (data2 && data2.parse) {
        var wt2 = data2.parse.wikitext;
        if (wt2 && typeof wt2 === "object") wt2 = wt2["*"] || "";
        if (wt2) return { html: "", wikitext: wt2 };
      }
      var pages = data2 && data2.query && data2.query.pages;
      var first = pages ? Object.values(pages)[0] : null;
      if (first && first.extract) return { html: "", wikitext: first.extract };
    }
  } catch (e) {}
  return { html: "", wikitext: "" };
}

function renderFallback(article) {
  var notice = '<p class="wiki-fallback-notice">AI guide unavailable right now — showing the Arch Wiki article instead. Try the guide again later, or read the full page on Arch Wiki.</p>';
  var clean = sanitizeWikiHtml(article.html || "");
  if (clean) {
    modalBody.innerHTML = notice + '<div class="wiki-fallback">' + clean + "</div>";
    return true;
  }
  var text = wikitextToText(article.wikitext || "");
  if (text) {
    modalBody.innerHTML = notice + '<pre class="wiki-fallback-source"></pre>';
    modalBody.querySelector("pre").textContent = text;
    return true;
  }
  return false;
}

document.getElementById("modal-close").addEventListener("click", function () {
  modal.classList.remove("show");
  document.body.style.overflow = "";
});

async function fetchSearch(query) {
  var endpoints = [
    WIKI_API_URL + "?action=query&list=search&format=json&origin=*&srsearch=" + encodeURIComponent(query),
    "/api/wikisearch?q=" + encodeURIComponent(query)
  ];
  for (var i = 0; i < endpoints.length; i++) {
    try {
      var res = await fetch(endpoints[i]);
      if (!res.ok) continue;
      var data = await res.json();
      if (data && data.query && Array.isArray(data.query.search)) return data.query.search;
    } catch (e) {}
  }
  return null;
}

async function doSearch(term) {
  if (!term) return;
  results.style.display = "block";
  if (searchCache[term]) {
    renderResults(searchCache[term]);
    return;
  }
  results.innerHTML = '<div style="padding:2rem;color:var(--acreetion-green);font-family:var(--font-mono);font-size:.85rem">Searching...</div>';
  var hits = await fetchSearch(term);
  if (!hits) {
    results.innerHTML = '<div style="padding:1.5rem;color:#e74c3c;font-size:.9rem">Failed to reach Wiki.</div>';
    return;
  }
  searchCache[term] = hits;
  renderResults(hits);
}

function renderResults(hits) {
  results.innerHTML = "";
  if (!hits.length) {
    results.innerHTML = '<div style="padding:1.5rem;color:#e74c3c;font-size:.9rem">No results found.</div>';
    return;
  }
  hits.forEach(function (hit) {
    var item = document.createElement("div");
    item.className = "item";
    // MediaWiki snippets contain <span class="searchmatch"> HTML; decode it to
    // text before escaping so users never see literal markup.
    var snippet = htmlToText(hit.snippet || "").replace(/\s+/g, " ");
    item.innerHTML = "<h4>" + escHtml(hit.title) + "</h4><p>" + escHtml(snippet) + '...</p><div class="src">wiki.archlinux.org</div>';
    item.addEventListener("click", function () { produceGuide(hit.title); });
    results.appendChild(item);
  });
}

btn.addEventListener("click", function () { doSearch(input.value); });
input.addEventListener("keydown", function (e) {
  if (e.key === "Enter") doSearch(input.value);
});

// Only the popular-topic chips have data-q. Binding every .quick a used to
// cancel navigation on the "Ready-made guides" links and call produceGuide(null).
document.querySelectorAll(".quick a[data-q]").forEach(function (link) {
  link.addEventListener("click", function (e) {
    e.preventDefault();
    var q = this.getAttribute("data-q");
    input.value = q;
    results.style.display = "block";
    results.innerHTML = '<div style="padding:1.5rem;color:var(--acreetion-text);font-size:.85rem">Generating guide for <strong>' + escHtml(q) + "</strong>...</div>";
    produceGuide(q);
  });
});

// One listener, module scope. The old code re-added this inside produceGuide()
// on every run, so clicks stacked listeners and the preview lived inside
// #progress-area (display:none once #content-area shows), making the button dead.
rawBtn.addEventListener("click", function () {
  if (!rawBox) return;
  var opening = rawBox.hidden || rawBox.style.display === "none";
  if (opening) {
    rawText.textContent = currentRawSource || "Raw source is unavailable for this article.";
    rawBox.hidden = false;
    rawBtn.textContent = "Hide raw source";
  } else {
    rawBox.hidden = true;
    rawBtn.textContent = "Show raw source";
  }
});

async function produceGuide(topic) {
  currentRawSource = "";
  if (rawBox) rawBox.hidden = true;
  if (rawText) rawText.textContent = "";
  rawBtn.textContent = "Show raw source";

  modal.classList.add("show");
  document.body.style.overflow = "hidden";
  progressArea.style.display = "block";
  contentArea.style.display = "none";
  PREV.style.display = "none";
  setBar(0);
  setStep("Fetching Wiki article", "progress");
  setBar(20);

  var articleLink = WIKI_BASE + encodeURIComponent(String(topic).replace(/ /g, "_"));
  modalLink.href = articleLink;

  var article = { html: "", wikitext: "" };
  try { article = await fetchArticle(topic); } catch (e) {}
  currentRawSource = article.wikitext || "";

  var contextText = article.html ? htmlToText(article.html) : wikitextToText(article.wikitext || "");
  setStep("Fetching Wiki article", "done");
  setBar(40);
  setStep("Analyzing technical content", "progress");
  if (contextText) {
    PREV.style.display = "block";
    PREV.textContent = contextText.slice(0, 500) + (contextText.length > 500 ? "\n\n[...]" : "");
  }
  await new Promise(function (r) { setTimeout(r, 100); });
  setStep("Analyzing technical content", "done");
  setBar(55);
  setStep("Generating guide (free AI models can take up to a minute)", "progress");
  setBar(70);

  var prompt = "You are a patient Linux teacher for beginners on AcreetionOS (Cinnamon Desktop, Arch-based). Write clear step-by-step guides in plain English. GUI first, terminal as \"(Advanced)\".\n\n"
    + "## Topic: " + topic + "\n\n"
    + "## Technical Context\n" + truncateText(contextText, GUIDE_CONTEXT_CHARS) + "\n\n"
    + "## Format\n1. **What is this?**\n2. **What you need**\n3. **Step-by-step**\n4. **Troubleshooting**\n\n"
    + "Markdown only.";

  var guide = null;
  try {
    var res = await fetch("/api/chat", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ messages: [{ role: "user", content: prompt }], max_tokens: 1024 })
    });
    var raw = await res.text();
    if (res.ok) {
      try {
        var data = JSON.parse(raw);
        raw = data.choices?.[0]?.message?.content || data.content || data.reasoning_content || raw;
      } catch (e) {}
      raw = raw.replace(/<think>[\s\S]*?<\/think>/gi, "").trim();
      if (raw && raw.length > 30) guide = raw;
    }
  } catch (e) {}

  setStep("Generating guide", "done");
  setBar(100);
  await new Promise(function (r) { setTimeout(r, 300); });
  progressArea.style.display = "none";
  contentArea.style.display = "block";

  if (guide) {
    modalTitle.innerText = topic;
    modalBody.innerHTML = sanitizeGuideHtml(marked.parse(guide));
  } else if (renderFallback(article)) {
    modalTitle.innerText = topic + " (Arch Wiki)";
  } else {
    modalTitle.innerText = "Error";
    modalBody.innerHTML = '<p style="color:#e74c3c">Failed to load this article.</p><button id="retry-btn" style="background:var(--acreetion-green);color:#000;border:none;padding:.4rem 1rem;border-radius:6px;cursor:pointer;margin-left:.5rem;font-weight:700">Try Again</button>';
    document.getElementById("retry-btn").addEventListener("click", function () { produceGuide(topic); });
  }
}
