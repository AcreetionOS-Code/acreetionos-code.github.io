/* ai-assistant.js -- "Ask about AcreetionOS", the visitor Q&A feature
   for the AcreetionOS website. This is the FULL chat script: pages do
   not load it directly. ai-loader.js (the only widget code a page
   loads up front) fetches this file on demand when the visitor's
   stored choice is on, or when they click "Enable AI". While the
   choice is off this file is never fetched and none of this code runs.

   "Disable AI" is a real off: teardown() writes the off state to the
   cookie + localStorage, aborts any in-flight request, removes every
   listener this script added, removes its DOM, and hands the bar back
   to the loader stub. Later page loads are stub-only until the
   visitor clicks "Enable AI" again.

   Chats persist in the visitor's OWN browser (localStorage key
   acreetion_ai_chats, last 40 messages): they survive page loads and
   disable/enable cycles, and are restored when the panel opens. The
   site keeps nothing server-side -- the /ai-chat/ proxy is stateless
   and forwards only the recent turns of each request. "Delete Chats"
   in the panel wipes the stored conversation and the screen; that is
   the only way chats are erased. Disable does NOT erase them.

   Every bot message (the greeting included) ends with the
   human-support footer; for model replies the proxy appends it
   server-side and this script splits it back out to render it as its
   own linked block. Stored history is kept footer-free so footers
   never accumulate. Answers grounded in the AcreetionOS documentation
   database carry a sources list from the proxy, rendered as a
   "From the AcreetionOS documentation:" line under the answer.
   No API key exists in this file -- chat goes to the site's own
   /ai-chat/ proxy. */
(function () {
  'use strict';

  var COOKIE = 'acreetion_ai';
  var LS_KEY = 'acreetion_ai';
  var CHATS_KEY = 'acreetion_ai_chats';
  var API = '/ai-chat/chat';
  var MAX_CHARS = 1000;
  var HISTORY_TURNS = 6;      // turns forwarded to the proxy per request
  var MAX_STORED = 40;        // messages kept in the visitor's browser
  var MAX_STORED_BYTES = 65536;
  var PRIVACY_TEXT = 'When AI is enabled, your messages are sent to this site\u2019s AI service (which uses Cloudflare Workers AI free models) to answer you. When it\u2019s disabled, nothing is sent anywhere.';
  var STORAGE_TEXT = 'Your chats are stored only in your own browser. We don\u2019t keep anything on our side.';
  var DISCLAIMER_TEXT = 'A quick disclaimer: AI isn\u2019t perfect. But the way this one is set up, it should do pretty well.';
  var GREETING = 'Hi! I am here to help you with the basic entry to AcreetionOS <3';
  var UNAVAILABLE = 'Ask about AcreetionOS is unavailable right now.';
  var FOOTER_TEXT = 'Want in-person support? Head to https://discord.acreetionos.org for our Discord, or email natalie@acreetionos.org or darren@acreetionos.org.';

  var enabled = false;
  var destroyed = false;
  var stored = loadStored();  // [{role, content, sources?}] footer-free
  var reqSeq = 0;
  var inFlight = null;
  var deleteArmTimer = null;
  var els = {};

  function getCookie(name) {
    var m = document.cookie.match(new RegExp('(?:^|; )' + name + '=([^;]*)'));
    return m ? decodeURIComponent(m[1]) : null;
  }
  function writeStores(on) {
    var v = on ? 'on' : 'off';
    document.cookie = COOKIE + '=' + v + '; path=/; max-age=31536000; SameSite=Lax';
    try { localStorage.setItem(LS_KEY, v); } catch (e) { /* cookie still carries it */ }
  }
  function readState() {
    var ls = null;
    try { ls = localStorage.getItem(LS_KEY); } catch (e) { /* ignore */ }
    return getCookie(COOKIE) === 'on' || ls === 'on';
  }

  function loadStored() {
    try {
      var raw = localStorage.getItem(CHATS_KEY);
      if (!raw) return [];
      var arr = JSON.parse(raw);
      if (!Array.isArray(arr)) return [];
      return arr.filter(function (m) {
        return m && (m.role === 'user' || m.role === 'assistant') &&
          typeof m.content === 'string' && m.content;
      }).slice(-MAX_STORED);
    } catch (e) {
      return [];
    }
  }
  function saveStored() {
    try {
      while (stored.length > 1 &&
             JSON.stringify(stored).length > MAX_STORED_BYTES) {
        stored.shift();
      }
      localStorage.setItem(CHATS_KEY, JSON.stringify(stored));
    } catch (e) { /* storage full/blocked: chat still works unstored */ }
  }

  function el(tag, cls, text) {
    var n = document.createElement(tag);
    if (cls) n.className = cls;
    if (text != null) n.textContent = text;
    return n;
  }

  function renderBar() {
    els.bar.innerHTML = '';
    var dot = el('span', 'acai-dot on');
    dot.setAttribute('aria-hidden', 'true');
    els.bar.appendChild(dot);
    els.bar.appendChild(el('span', 'acai-label', 'Ask about AcreetionOS'));
    var open = el('button', 'acai-btn', 'Chat');
    open.type = 'button';
    open.addEventListener('click', function () { togglePanel(); });
    els.bar.appendChild(open);
    var dis = el('button', 'acai-btn-ghost', 'Disable AI');
    dis.type = 'button';
    dis.addEventListener('click', teardown);
    els.bar.appendChild(dis);
  }

  function togglePanel() {
    if (!enabled || destroyed) return;
    if (els.panel.hidden) { openPanel(); } else { els.panel.hidden = true; }
  }

  function openPanel() {
    els.panel.hidden = false;
    if (!els.messages.hasChildNodes()) {
      if (stored.length) {
        renderStored();
      } else {
        addBotMsg(GREETING, null);
      }
    }
    els.input.focus();
  }

  function renderStored() {
    for (var i = 0; i < stored.length; i++) {
      var m = stored[i];
      if (m.role === 'user') addMsg('user', m.content);
      else addBotMsg(m.content, m.sources || null);
    }
  }

  /* Disable AI: a real, complete off. Stored chats are NOT erased --
     they belong to the visitor and wait in their browser; only the
     "Delete Chats" button erases them. */
  function teardown() {
    if (destroyed) return;
    destroyed = true;
    enabled = false;
    writeStores(false);
    reqSeq++; // invalidate any in-flight request callbacks
    if (inFlight) {
      try { inFlight.abort(); } catch (e) { /* ignore */ }
      inFlight = null;
    }
    if (deleteArmTimer) { clearTimeout(deleteArmTimer); deleteArmTimer = null; }
    document.removeEventListener('keydown', onKeydown);
    if (els.root && els.root.parentNode) {
      els.root.parentNode.removeChild(els.root);
    }
    els = {};
    if (window.AcreetionAILoader && window.AcreetionAILoader.showOffBar) {
      window.AcreetionAILoader.showOffBar();
    }
  }

  function addMsg(kind, text) {
    var m = el('div', 'acai-msg ' + kind, text);
    els.messages.appendChild(m);
    els.messages.scrollTop = els.messages.scrollHeight;
    return m;
  }

  function stripFooter(text) {
    var t = text.replace(/\s+$/, '');
    if (t.slice(-FOOTER_TEXT.length) === FOOTER_TEXT) {
      return t.slice(0, t.length - FOOTER_TEXT.length).replace(/\s+$/, '');
    }
    return null; // no trailing footer
  }

  function footerEl() {
    var f = el('div', 'acai-msg-footer');
    f.appendChild(document.createTextNode('Want in-person support? Head to '));
    var discord = el('a', null, 'https://discord.acreetionos.org');
    discord.href = 'https://discord.acreetionos.org';
    discord.target = '_blank';
    discord.rel = 'noopener';
    f.appendChild(discord);
    f.appendChild(document.createTextNode(' for our Discord, or email '));
    var m1 = el('a', null, 'natalie@acreetionos.org');
    m1.href = 'mailto:natalie@acreetionos.org';
    f.appendChild(m1);
    f.appendChild(document.createTextNode(' or '));
    var m2 = el('a', null, 'darren@acreetionos.org');
    m2.href = 'mailto:darren@acreetionos.org';
    f.appendChild(m2);
    f.appendChild(document.createTextNode('.'));
    return f;
  }

  function sourcesEl(sources) {
    var s = el('div', 'acai-sources');
    s.appendChild(document.createTextNode('From the AcreetionOS documentation: '));
    var seen = {};
    var first = true;
    for (var i = 0; i < sources.length; i++) {
      var src = sources[i];
      if (!src || !src.title || !src.url || seen[src.url]) continue;
      seen[src.url] = true;
      if (!first) s.appendChild(document.createTextNode(' \u00b7 '));
      first = false;
      var a = el('a', null, src.title);
      a.href = src.url;
      a.target = '_blank';
      a.rel = 'noopener';
      s.appendChild(a);
    }
    return first ? null : s; // null when nothing usable
  }

  function addBotMsg(text, sources) {
    var m = el('div', 'acai-msg bot');
    m.appendChild(document.createTextNode(text));
    if (sources && sources.length) {
      var s = sourcesEl(sources);
      if (s) m.appendChild(s);
    }
    m.appendChild(footerEl());
    els.messages.appendChild(m);
    els.messages.scrollTop = els.messages.scrollHeight;
    return m;
  }

  function send(text) {
    var seq = reqSeq;
    addMsg('user', text);
    els.typing.hidden = false;
    els.send.disabled = true;
    var payload = stored.slice(-(HISTORY_TURNS - 1)).map(function (m) {
      return { role: m.role, content: m.content };
    });
    payload.push({ role: 'user', content: text });
    var ctrl = ('AbortController' in window) ? new AbortController() : null;
    inFlight = ctrl;
    fetch(API, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ messages: payload }),
      signal: ctrl ? ctrl.signal : undefined
    }).then(function (resp) {
      return resp.json().catch(function () { return {}; }).then(function (data) {
        return { ok: resp.ok, data: data };
      });
    }).then(function (r) {
      if (seq !== reqSeq || destroyed || !enabled) return; // torn down mid-flight: stay silent
      inFlight = null;
      els.typing.hidden = true;
      els.send.disabled = false;
      if (r.ok && r.data && r.data.reply) {
        var clean = stripFooter(r.data.reply);
        var body = clean === null ? r.data.reply : clean;
        var sources = (r.data.sources && r.data.sources.length) ? r.data.sources : null;
        var botEntry = { role: 'assistant', content: body };
        if (sources) botEntry.sources = sources;
        stored = stored.concat([
          { role: 'user', content: text }, botEntry
        ]).slice(-MAX_STORED);
        saveStored();
        addBotMsg(body, sources);
      } else {
        addMsg('err', (r.data && r.data.message) || UNAVAILABLE);
      }
    }).catch(function () {
      if (seq !== reqSeq || destroyed || !enabled) return;
      inFlight = null;
      els.typing.hidden = true;
      els.send.disabled = false;
      addMsg('err', UNAVAILABLE);
    });
  }

  function armDelete(btn) {
    btn.textContent = 'Delete chats? Confirm';
    btn.classList.add('danger');
    btn.dataset.armed = '1';
    deleteArmTimer = setTimeout(function () { disarmDelete(btn); }, 3500);
  }
  function disarmDelete(btn) {
    if (deleteArmTimer) { clearTimeout(deleteArmTimer); deleteArmTimer = null; }
    btn.textContent = 'Delete Chats';
    btn.classList.remove('danger');
    delete btn.dataset.armed;
  }
  function deleteChats(btn) {
    try { localStorage.removeItem(CHATS_KEY); } catch (e) { /* ignore */ }
    stored = [];
    els.messages.innerHTML = '';
    disarmDelete(btn);
    addBotMsg(GREETING, null);
  }

  function onKeydown(ev) {
    if (ev.key === 'Escape' && enabled && !destroyed && els.panel && !els.panel.hidden) {
      els.panel.hidden = true;
    }
  }

  function build() {
    // Safety: this script should only ever run while the choice is on.
    if (!readState()) {
      destroyed = true;
      if (window.AcreetionAILoader && window.AcreetionAILoader.showOffBar) {
        window.AcreetionAILoader.showOffBar();
      }
      return;
    }
    enabled = true;

    var stub = document.getElementById('acai-stub-bar');
    if (stub && stub.parentNode) stub.parentNode.removeChild(stub);

    var root = el('div');
    root.id = 'acai-root';
    els.root = root;

    els.bar = el('div');
    els.bar.id = 'acai-bar';
    root.appendChild(els.bar);

    els.panel = el('section');
    els.panel.id = 'acai-panel';
    els.panel.hidden = true;
    els.panel.setAttribute('aria-label', 'Ask about AcreetionOS');

    var head = el('div', 'acai-head');
    var title = el('span', 'acai-title');
    var tdot = el('span', 'acai-dot on');
    tdot.setAttribute('aria-hidden', 'true');
    title.appendChild(tdot);
    title.appendChild(document.createTextNode('Ask about AcreetionOS'));
    head.appendChild(title);
    var headBtns = el('span', 'acai-head-btns');
    var disBtn = el('button', 'acai-btn-ghost sm', 'Disable AI');
    disBtn.type = 'button';
    disBtn.addEventListener('click', teardown);
    headBtns.appendChild(disBtn);
    var closeBtn = el('button', 'acai-close', '\u00d7');
    closeBtn.type = 'button';
    closeBtn.setAttribute('aria-label', 'Close');
    closeBtn.addEventListener('click', function () { els.panel.hidden = true; });
    headBtns.appendChild(closeBtn);
    head.appendChild(headBtns);
    els.panel.appendChild(head);

    els.panel.appendChild(el('div', 'acai-privacy', PRIVACY_TEXT));
    els.panel.appendChild(el('div', 'acai-privacy acai-storage', STORAGE_TEXT));
    els.panel.appendChild(el('div', 'acai-disclaimer', DISCLAIMER_TEXT));

    var actions = el('div', 'acai-actions');
    var delBtn = el('button', 'acai-btn-ghost sm', 'Delete Chats');
    delBtn.type = 'button';
    delBtn.addEventListener('click', function () {
      if (delBtn.dataset.armed) { deleteChats(delBtn); } else { armDelete(delBtn); }
    });
    actions.appendChild(delBtn);
    els.panel.appendChild(actions);

    els.messages = el('div');
    els.messages.id = 'acai-messages';
    // Chat questions and answers are visitor content: keep them out of
    // Microsoft Clarity session recordings (analytics is opt-in anyway, but
    // if a visitor did opt in the replay must not show what they asked).
    els.messages.setAttribute('data-clarity-mask', 'true');
    els.messages.setAttribute('aria-live', 'polite');
    els.panel.appendChild(els.messages);

    els.typing = el('div', 'acai-typing');
    els.typing.innerHTML = 'Thinking <span>.</span><span>.</span><span>.</span>';
    els.typing.hidden = true;
    els.panel.appendChild(els.typing);

    var form = el('form');
    form.id = 'acai-form';
    els.input = el('input');
    els.input.id = 'acai-input';
    els.input.type = 'text';
    els.input.maxLength = MAX_CHARS;
    els.input.placeholder = 'Ask about AcreetionOS\u2026';
    els.input.setAttribute('aria-label', 'Ask about AcreetionOS');
    els.input.autocomplete = 'off';
    form.appendChild(els.input);
    els.send = el('button', 'acai-btn', 'Send');
    els.send.id = 'acai-send';
    els.send.type = 'submit';
    form.appendChild(els.send);
    form.addEventListener('submit', function (ev) {
      ev.preventDefault();
      if (!enabled || destroyed) return;
      var text = els.input.value.trim();
      if (!text) return;
      els.input.value = '';
      send(text);
    });
    els.panel.appendChild(form);

    root.appendChild(els.panel);
    document.body.appendChild(root);

    document.addEventListener('keydown', onKeydown);
    renderBar();
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', build);
  } else {
    build();
  }
})();
