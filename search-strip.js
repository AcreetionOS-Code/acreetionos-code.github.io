/* search-strip.js -- Engine dropdown for the web-search bar.
   The bar is a plain web-search box: one input, one dropdown listing
   Qwant / Google / DuckDuckGo, one Search button. The picked engine is
   kept in localStorage (key "acreetion_search_engine") so it sticks
   across pages, and submitting opens that engine's results for the
   query, URL-encoded. Qwant is the default (and the form's native
   HTML action, so the bar still searches Qwant with JS off). */
(function () {
  "use strict";

  var ENGINES = {
    qwant: "https://www.qwant.com/?q=",
    google: "https://www.google.com/search?q=",
    duckduckgo: "https://duckduckgo.com/?q="
  };
  var KEY = "acreetion_search_engine";

  var form = document.querySelector(".search-strip .search-form");
  if (!form) return;
  var input = form.querySelector(".search-input");
  var select = form.querySelector(".engine-select");
  if (!select) return;

  try {
    var saved = localStorage.getItem(KEY);
    if (saved && ENGINES[saved]) select.value = saved;
  } catch (e) { /* storage unavailable -- keep the Qwant default */ }

  select.addEventListener("change", function () {
    try { localStorage.setItem(KEY, select.value); } catch (e) { /* ignore */ }
  });

  form.addEventListener("submit", function (e) {
    e.preventDefault();
    var q = input ? input.value.trim() : "";
    if (!q) { if (input) input.focus(); return; }
    var base = ENGINES[select.value] || ENGINES.qwant;
    window.open(base + encodeURIComponent(q), "_blank");
  });
})();
