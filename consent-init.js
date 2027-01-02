  window.dataLayer = window.dataLayer || [];
  function gtag(){dataLayer.push(arguments);}
  gtag('consent', 'default', {ad_storage:'denied',analytics_storage:'denied',ad_user_data:'denied',ad_personalization:'denied',functionality_storage:'denied',personalization_storage:'denied',security_storage:'granted'});
  gtag('js', new Date());

document.addEventListener('DOMContentLoaded', function () {
  document.querySelectorAll('link[data-acss]').forEach(function (l) { l.media = 'all'; });
});

// --- Analytics opt-in gate (#718) ----------------------------------------
// Analytics on this site is OPT-IN. The Consent Mode v2 defaults above are
// denied, and they stay denied until a visitor chooses otherwise:
//   - No choice stored yet: show the opt-in prompt below and load NOTHING
//     (no GTM tag, zero analytics requests).
//   - Choice "granted": grant analytics_storage only, then load GTM once.
//   - Choice "declined": send the visitor to the no-analytics version of
//     this site (noanalytic.acreetionos.org, same page) -- unless they are
//     already on that host, so this can never redirect-loop.
//   - Global Privacy Control on: do nothing at all -- no prompt, no GTM, no
//     cookie, no redirect. GPC is an opt-out we honor (analytics.html §4), and
//     it overrides any stored choice, including an older "granted".
// The choice is remembered in one first-party cookie,
// acreetion-analytics-choice. On acreetionos.org (and its subdomains) the
// cookie is set for .acreetionos.org so the no-analytics version shares it;
// anywhere else it is host-only. It stores nothing but the choice itself.
(function () {
  var COOKIE_NAME = 'acreetion-analytics-choice';
  var GTM_SRC = 'https://www.googletagmanager.com/gtm.js?id=GTM-WW9RFH5B';
  var CLARITY_ID = 'zfm163rh20';
  var NOANALYTIC_HOST = 'noanalytic.acreetionos.org';
  var gtmStarted = false;
  var clarityStarted = false;

  function readChoice() {
    var parts = document.cookie ? document.cookie.split(';') : [];
    for (var i = 0; i < parts.length; i++) {
      var pair = parts[i].split('=');
      if (pair[0].replace(/^\s+|\s+$/g, '') === COOKIE_NAME) {
        return pair.slice(1).join('=').replace(/^\s+|\s+$/g, '');
      }
    }
    return null;
  }

  function setChoice(value) {
    var cookie = COOKIE_NAME + '=' + value + '; Path=/; Max-Age=31536000; SameSite=Lax';
    if (location.protocol === 'https:') cookie += '; Secure';
    var host = location.hostname;
    if (host === 'acreetionos.org' || host.slice(-('.acreetionos.org'.length)) === '.acreetionos.org') {
      cookie += '; Domain=.acreetionos.org';
    }
    document.cookie = cookie;
  }

  function goNoanalytic() {
    if (location.hostname === NOANALYTIC_HOST) return; // never redirect-loop
    location.href = 'https://' + NOANALYTIC_HOST + location.pathname + location.search;
  }

  function decline() {
    setChoice('declined');
    goNoanalytic();
  }

  // Load GTM exactly once, only ever after a grant. There is no retry: the
  // old first-party fallback was never implemented in the Worker (the path
  // only hit its catch-all), and retrying past a visitor's content blocker
  // was working against their choice anyway.
  // If the direct load fails, stay silent -- nothing on the page depends on GTM.
  function loadGTM() {
    if (gtmStarted) return;
    gtmStarted = true;
    var s = document.createElement('script');
    s.async = true;
    s.src = GTM_SRC;
    document.head.appendChild(s);
  }

  // Microsoft Clarity (heatmaps + session recordings), project zfm163rh20.
  // Loaded only after the same opt-in grant as GTM -- the tag is not on the
  // page and no request to clarity.ms happens before that. GPC never gets
  // here (the GPC check below returns before grant()); declined visitors
  // are on the no-analytics host, where consent-init.js does not exist.
  // What Clarity may not see (visitor-provided content on the AI chat,
  // translator and reader pages) is masked with data-clarity-mask="true";
  // input fields are masked by Clarity in every masking mode regardless.
  function loadClarity() {
    if (clarityStarted) return;
    clarityStarted = true;
    // Official Clarity tag snippet for project zfm163rh20.
    (function (c, l, a, r, i, t, y) {
      c[a] = c[a] || function () { (c[a].q = c[a].q || []).push(arguments); };
      t = l.createElement(r); t.async = 1; t.src = 'https://www.clarity.ms/tag/' + i;
      y = l.getElementsByTagName(r)[0]; y.parentNode.insertBefore(t, y);
    })(window, document, 'clarity', 'script', CLARITY_ID);
    // Consent API v2 (keys are case-sensitive): analytics granted -- that is
    // why we load at all; advertising storage always denied, so Microsoft's
    // ad cookies (MUID) are never consented to from this site.
    window.clarity('consentv2', { ad_Storage: 'denied', analytics_Storage: 'granted' });
  }

  function grant() {
    // ONLY analytics_storage is granted -- every other Consent Mode v2
    // category keeps the denied default set at the top of this file.
    gtag('consent', 'update', { analytics_storage: 'granted' });
    loadGTM();
    loadClarity();
  }

  // --- Opt-in prompt --------------------------------------------------------
  // Fixed banner at the bottom of the viewport, built with DOM methods and
  // styled through element.style (CSSOM) only -- no <style> element, no
  // style attributes. "No thanks" and the X button do exactly the same
  // thing: store a decline and go to the no-analytics version. The X never
  // grants anything and never merely dismisses the prompt.
  function showPrompt() {
    if (!document.body || document.getElementById('acreetion-analytics-prompt')) return;

    var banner = document.createElement('div');
    banner.setAttribute('role', 'dialog');
    banner.setAttribute('aria-label', 'Analytics opt-in');
    banner.id = 'acreetion-analytics-prompt';
    banner.style.position = 'fixed';
    banner.style.left = '0';
    banner.style.right = '0';
    banner.style.bottom = '0';
    banner.style.zIndex = '9999';
    banner.style.background = '#1a1a1a';
    banner.style.color = '#e5e5e5';
    banner.style.borderTop = '2px solid #2ecc71';
    banner.style.padding = '1rem 1.25rem';
    banner.style.fontFamily = 'sans-serif';
    banner.style.fontSize = '0.92rem';
    banner.style.lineHeight = '1.55';
    banner.style.boxShadow = '0 -4px 24px rgba(0,0,0,0.45)';

    var closeBtn = document.createElement('button');
    closeBtn.type = 'button';
    closeBtn.textContent = '\u00d7';
    closeBtn.setAttribute('aria-label', 'Close and go to the no-analytics version');
    closeBtn.style.position = 'absolute';
    closeBtn.style.top = '0.4rem';
    closeBtn.style.right = '0.7rem';
    closeBtn.style.background = 'transparent';
    closeBtn.style.border = 'none';
    closeBtn.style.color = '#e5e5e5';
    closeBtn.style.fontSize = '1.4rem';
    closeBtn.style.lineHeight = '1';
    closeBtn.style.cursor = 'pointer';
    closeBtn.addEventListener('click', decline);
    banner.appendChild(closeBtn);

    var text = document.createElement('p');
    text.style.margin = '0 0 0.5rem';
    text.appendChild(document.createTextNode('Analytics on AcreetionOS.org is opt-in. If you opt in, this site loads Google Tag Manager (container GTM-WW9RFH5B) from googletagmanager.com and Microsoft Clarity (project zfm163rh20) from clarity.ms. GTM loads one measurement tag: Ahrefs Web Analytics (aggregate, cookie-free); Clarity records heatmaps and session replays (input fields are always masked, ad storage stays denied). Nothing loads until you opt in. '));
    var disclosure = document.createElement('a');
    disclosure.href = '/analytics.html';
    disclosure.textContent = 'Analytics Disclosure';
    disclosure.style.color = '#2ecc71';
    text.appendChild(disclosure);
    banner.appendChild(text);

    var storage = document.createElement('p');
    storage.style.margin = '0 0 0.75rem';
    storage.textContent = 'Your choice is stored in one first-party cookie (acreetion-analytics-choice) for 12 months. It only remembers this choice; it is not used to identify or track you. Deleting the cookie resets the choice.';
    banner.appendChild(storage);

    var actions = document.createElement('div');

    var optInBtn = document.createElement('button');
    optInBtn.type = 'button';
    optInBtn.textContent = 'Opt in to analytics';
    optInBtn.style.background = '#2ecc71';
    optInBtn.style.color = '#000';
    optInBtn.style.border = 'none';
    optInBtn.style.borderRadius = '8px';
    optInBtn.style.padding = '0.6rem 1.2rem';
    optInBtn.style.fontWeight = '700';
    optInBtn.style.cursor = 'pointer';
    optInBtn.style.marginRight = '0.6rem';
    optInBtn.addEventListener('click', function () {
      setChoice('granted');
      grant();
      if (banner.parentNode) banner.parentNode.removeChild(banner);
    });
    actions.appendChild(optInBtn);

    var noBtn = document.createElement('button');
    noBtn.type = 'button';
    noBtn.textContent = 'No thanks';
    noBtn.style.background = 'transparent';
    noBtn.style.color = '#e5e5e5';
    noBtn.style.border = '1px solid #555';
    noBtn.style.borderRadius = '8px';
    noBtn.style.padding = '0.6rem 1.2rem';
    noBtn.style.cursor = 'pointer';
    noBtn.addEventListener('click', decline);
    actions.appendChild(noBtn);

    banner.appendChild(actions);
    document.body.appendChild(banner);
  }

  // GPC wins over the cookie and the prompt. A visitor whose browser sends
  // Global Privacy Control (Sec-GPC: 1 -> navigator.globalPrivacyControl)
  // has opted out; don't prompt them, don't set a cookie, don't move them off
  // the page, and never load GTM -- the denied defaults above stay denied.
  if (navigator.globalPrivacyControl === true) return;

  var choice = readChoice();
  if (choice === 'granted') {
    grant();
  } else if (choice === 'declined') {
    goNoanalytic();
  } else if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', showPrompt);
  } else {
    showPrompt();
  }
})();
