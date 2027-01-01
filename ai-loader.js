/* ai-loader.js -- the ONLY "Ask about AcreetionOS" code a page loads
   up front. It is a minimal stub:

   - Stored choice OFF (the default): the stub renders just the small
     "Ask about AcreetionOS / Enable AI" bar, with its own tiny inline
     styles. The full chat script (ai-assistant.js) is NOT fetched, no
     panel DOM is built, no chat listeners exist, and zero /ai-chat/
     requests are made. Off means the code is not running.
   - Enable AI clicked (or the stored choice is on): the stub writes
     the choice to the cookie + localStorage, then loads
     ai-assistant.css and ai-assistant.js on demand; the full script
     builds the real bar/panel and removes this stub's bar.
   - Disable AI (inside the full script): the full script tears its
     DOM and listeners down completely and calls
     AcreetionAILoader.showOffBar(); the stub then removes the
     injected asset elements and shows the off bar again. Every later
     page load is stub-only until Enable AI is clicked again.

   The choice lives in BOTH a cookie (acreetion_ai, 1 year,
   SameSite=Lax) and localStorage, same as the full script uses. */
(function () {
  'use strict';

  var COOKIE = 'acreetion_ai';
  var LS_KEY = 'acreetion_ai';
  var VERSION = '20261130d';
  var injected = [];   // asset elements added for the full UI
  var barEl = null;

  // Asset base = this script's own directory, so subdirectory pages
  // that reference ../ai-loader.js load their siblings correctly.
  var base = '';
  var me = document.currentScript;
  if (me && me.src) base = me.src.replace(/ai-loader\.js(\?.*)?$/, '');

  var BAR_CSS =
    '#acai-stub-bar{position:fixed;left:18px;bottom:18px;z-index:1600;' +
    'display:flex;align-items:center;gap:10px;' +
    'background:rgba(18,28,22,.96);border:1px solid rgba(46,204,113,.25);' +
    'border-radius:999px;padding:6px 6px 6px 14px;' +
    'box-shadow:0 10px 30px rgba(0,0,0,.5);' +
    'font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,Oxygen,' +
    'Ubuntu,Cantarell,"Open Sans","Helvetica Neue",sans-serif;}' +
    '#acai-stub-bar .acai-stub-dot{width:8px;height:8px;border-radius:50%;' +
    'background:#9fb3a6;flex:none;}' +
    '#acai-stub-bar .acai-stub-label{color:#f2f5f2;font-size:.85rem;' +
    'font-weight:600;white-space:nowrap;}' +
    '#acai-stub-bar button{background:#2ecc71;color:#07130b;font:inherit;' +
    'font-weight:700;font-size:.85rem;border:0;border-radius:999px;' +
    'padding:9px 16px;min-height:40px;cursor:pointer;white-space:nowrap;' +
    'box-shadow:0 6px 20px rgba(46,204,113,.3);}' +
    '#acai-stub-bar button:hover{background:#4be389;}' +
    '#acai-stub-bar button:focus-visible{outline:2px solid #4be389;' +
    'outline-offset:2px;}' +
    '@media (max-width:480px){#acai-stub-bar{left:12px;bottom:12px;}}';

  function readOn() {
    var ls = null;
    try { ls = localStorage.getItem(LS_KEY); } catch (e) { /* ignore */ }
    var m = document.cookie.match(new RegExp('(?:^|; )' + COOKIE + '=([^;]*)'));
    var ck = m ? decodeURIComponent(m[1]) : null;
    return ck === 'on' || ls === 'on';
  }

  function writeOn() {
    document.cookie = COOKIE + '=on; path=/; max-age=31536000; SameSite=Lax';
    try { localStorage.setItem(LS_KEY, 'on'); } catch (e) { /* ignore */ }
  }

  function showOffBar() {
    // Drop the full UI's injected assets (stylesheet + script tags).
    for (var i = 0; i < injected.length; i++) {
      if (injected[i].parentNode) injected[i].parentNode.removeChild(injected[i]);
    }
    injected = [];
    if (!document.getElementById('acai-stub-style')) {
      var st = document.createElement('style');
      st.id = 'acai-stub-style';
      st.textContent = BAR_CSS;
      document.head.appendChild(st);
    }
    if (barEl && document.body.contains(barEl)) {
      barEl.style.display = '';
      return;
    }
    barEl = document.createElement('div');
    barEl.id = 'acai-stub-bar';
    var dot = document.createElement('span');
    dot.className = 'acai-stub-dot';
    dot.setAttribute('aria-hidden', 'true');
    barEl.appendChild(dot);
    var label = document.createElement('span');
    label.className = 'acai-stub-label';
    label.textContent = 'Ask about AcreetionOS';
    barEl.appendChild(label);
    var btn = document.createElement('button');
    btn.type = 'button';
    btn.textContent = 'Enable AI';
    btn.addEventListener('click', function () {
      writeOn();
      loadFull();
    });
    barEl.appendChild(btn);
    document.body.appendChild(barEl);
  }

  function loadFull() {
    if (barEl && barEl.parentNode) barEl.parentNode.removeChild(barEl);
    barEl = null;
    if (injected.length) return;
    var link = document.createElement('link');
    link.rel = 'stylesheet';
    link.href = base + 'ai-assistant.css?v=' + VERSION;
    document.head.appendChild(link);
    injected.push(link);
    var sc = document.createElement('script');
    sc.src = base + 'ai-assistant.js?v=' + VERSION;
    sc.defer = true;
    document.body.appendChild(sc);
    injected.push(sc);
  }

  window.AcreetionAILoader = { showOffBar: showOffBar };

  function init() {
    if (readOn()) { loadFull(); } else { showOffBar(); }
  }
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
