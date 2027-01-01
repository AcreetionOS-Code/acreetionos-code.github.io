  window.dataLayer = window.dataLayer || [];
  function gtag(){dataLayer.push(arguments);}
  gtag('consent', 'default', {ad_storage:'denied',analytics_storage:'denied',ad_user_data:'denied',ad_personalization:'denied',functionality_storage:'denied',personalization_storage:'denied',security_storage:'granted'});
  gtag('js', new Date());

document.addEventListener('DOMContentLoaded', function () {
  document.querySelectorAll('link[data-acss]').forEach(function (l) { l.media = 'all'; });
});

// --- GTM fallback route -------------------------------------------------
// Primary route is the direct googletagmanager.com tag in each page. If a
// visitor's content blocker stops that load, retry the same container
// script through a first-party route on this origin (/lib/tag.js, proxied
// by nginx) so Tag Manager still initializes. If that route also fails,
// stay silent: no console spam, no page behavior depends on GTM.
(function () {
  var FALLBACK_SRC = '/lib/tag.js';
  var fallbackStarted = false;

  function gtmReady() {
    if (window.google_tag_manager) return true;
    var dl = window.dataLayer || [];
    for (var i = 0; i < dl.length; i++) {
      if (dl[i] && typeof dl[i] === 'object' && 'gtm.start' in dl[i]) return true;
    }
    return false;
  }

  function loadFallback() {
    if (fallbackStarted || gtmReady()) return;
    fallbackStarted = true;
    var s = document.createElement('script');
    s.async = true;
    s.src = FALLBACK_SRC;
    s.onerror = function () { /* both routes blocked: degrade silently */ };
    document.head.appendChild(s);
  }

  document.addEventListener('DOMContentLoaded', function () {
    // Fast path: if the direct tag errors after this listener is attached,
    // fall back immediately instead of waiting for the watchdog.
    var direct = document.querySelector('script[src*="googletagmanager.com/gtm.js"]');
    if (direct) direct.addEventListener('error', loadFallback);
    // Watchdog: some blocks never surface an error event on the element
    // (the failure may also predate this listener), so re-check whether
    // GTM initialized. loadFallback() no-ops once GTM is ready or once a
    // fallback attempt has started.
    setTimeout(loadFallback, 3000);
    setTimeout(loadFallback, 6000);
  });
})();
