// clarity.js — single injection point for Microsoft Clarity (#674)
// Project: zfm163rh20 — heatmaps & session replay, consent-gated.
//
// Why this file exists: the GTM-tag route needs access to the
// GTM-WW9RFH5B container UI, which we do not have in the build
// environment. Per the approach comment on #674, this shared loader is
// the fallback: ONE file holds the Clarity snippet; pages only carry a
// one-line <script src="clarity.js"> reference (added next to the
// existing GTM / Ahrefs tags, and emitted by scripts/gen-wiki-guides.py
// and scripts/gen-newsletter-archive.py for generated pages).
//
// Guarantees enforced here (analytics.html, #668):
//   * Clarity is NOT loaded — no request to clarity.ms at all — until
//     analytics consent is granted. There is no "cookieless mode"
//     load: the tag simply is not on the page before consent.
//   * Global Privacy Control: if navigator.globalPrivacyControl is
//     true, Clarity NEVER loads, even if a grant is later observed.
//   * ad_Storage is ALWAYS 'denied' when talking to Clarity's Consent
//     API v2, so Microsoft advertising cookies (MUID, per Microsoft's
//     CMP Integration Guide: written only when ad_Storage is granted)
//     are never consented to from this site. No ads, ever.
//   * If consent is withdrawn after load, we call
//     window.clarity('consent', false) — Microsoft's documented call
//     to erase Clarity cookies — and send consentv2 denied.
//
// How a grant reaches this loader (no consent banner exists on this
// site yet — see analytics.html §5; these are the hooks a banner/CMP
// or a gtag consent update uses):
//   1. gtag('consent', 'update', { analytics_storage: 'granted' })
//      — observed by wrapping window.dataLayer.push.
//   2. window.dispatchEvent(new Event('acreetion:consent-granted'))
//      (denial: 'acreetion:consent-denied').
//   3. A stored choice: localStorage 'acreetion-consent' === 'granted'
//      (this loader stores it when it observes a grant, and clears it
//      when it observes a denial).
//
// Microsoft references (learn.microsoft.com/clarity):
//   * Consent API v2: window.clarity('consentv2', { ad_Storage,
//     analytics_Storage }) — keys are case-sensitive.
//   * Cookies: _clck / _clsk are set only after analytics_Storage is
//     granted. They are documented honestly in analytics.html §3 —
//     Clarity is NOT cookie-free and this file does not pretend it is.
(function () {
  'use strict';

  var PROJECT_ID = 'zfm163rh20';
  var STORAGE_KEY = 'acreetion-consent';
  var loaded = false;
  var denied = false;

  // Hard opt-out: Global Privacy Control wins over everything.
  if (navigator.globalPrivacyControl === true) {
    return;
  }

  function storedChoice() {
    try {
      return window.localStorage.getItem(STORAGE_KEY);
    } catch (e) {
      return null;
    }
  }

  function storeChoice(value) {
    try {
      if (value) window.localStorage.setItem(STORAGE_KEY, value);
      else window.localStorage.removeItem(STORAGE_KEY);
    } catch (e) { /* storage unavailable — session-only consent */ }
  }

  function loadClarity() {
    if (loaded || denied) return;
    if (navigator.globalPrivacyControl === true) return;
    loaded = true;

    // Official Microsoft Clarity snippet for project zfm163rh20
    // (as provided on issue #674).
    (function (c, l, a, r, i, t, y) {
      c[a] = c[a] || function () { (c[a].q = c[a].q || []).push(arguments); };
      t = l.createElement(r); t.async = 1; t.src = 'https://www.clarity.ms/tag/' + i;
      y = l.getElementsByTagName(r)[0]; y.parentNode.insertBefore(t, y);
    })(window, document, 'clarity', 'script', PROJECT_ID);

    // Consent API v2: analytics granted (that is why we are loading),
    // advertising storage denied — always.
    window.clarity('consentv2', {
      ad_Storage: 'denied',
      analytics_Storage: 'granted'
    });
  }

  function grant() {
    if (navigator.globalPrivacyControl === true) return;
    denied = false;
    storeChoice('granted');
    loadClarity();
  }

  function deny() {
    denied = true;
    storeChoice(null);
    if (loaded && typeof window.clarity === 'function') {
      // Documented: erases Clarity cookies and restarts Clarity in
      // no-consent mode; consentv2 denied stops further collection.
      window.clarity('consentv2', {
        ad_Storage: 'denied',
        analytics_Storage: 'denied'
      });
      window.clarity('consent', false);
    }
  }

  // Hook 1: gtag Consent Mode v2 updates travel through dataLayer.
  window.dataLayer = window.dataLayer || [];
  var originalPush = window.dataLayer.push;
  window.dataLayer.push = function () {
    for (var i = 0; i < arguments.length; i++) {
      var entry = arguments[i];
      // gtag pushes `arguments` objects: [0]='consent', [1]='update',
      // [2]={ analytics_storage: 'granted' | 'denied', ... }
      if (entry && entry[0] === 'consent' && entry[1] === 'update' && entry[2]) {
        if (entry[2].analytics_storage === 'granted') grant();
        else if (entry[2].analytics_storage === 'denied') deny();
      }
    }
    return originalPush.apply(window.dataLayer, arguments);
  };

  // Hook 2: explicit site events (what a future banner/CMP dispatches).
  window.addEventListener('acreetion:consent-granted', grant);
  window.addEventListener('acreetion:consent-denied', deny);

  // Hook 3: a previously stored grant.
  if (storedChoice() === 'granted') {
    grant();
  }
})();
