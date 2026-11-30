/* rocket-gif.js -- Support for the rocket GIF logo spots (testing build).
 *
 * Two jobs:
 *
 * 1. prefers-reduced-motion: swap every img.rocket-gif to its static still
 *    (data-still -- the rocket parked in front of the planet, a frame of
 *    the GIF's own scene). A GIF's frames cannot be paused, so the still
 *    is the only way to make the logo truly rest. Follows live changes of
 *    the OS setting in both directions.
 *
 * 2. Homepage hero alignment: the hero logo must sit DIRECTLY above the
 *    "A" in the "AcreetionOS" headline, with the LEFT side of the GIF
 *    lined up with the LEFT side of the A. The headline is centered text,
 *    so the A sits left of page center by a font-dependent amount that
 *    CSS cannot know -- so this measures the A glyph's rendered left
 *    edge with the Range API and shifts the logo box so its own left
 *    edge matches it exactly. Recomputed on init, on window load, when
 *    fonts are ready, and on resize.
 */
(function () {
  "use strict";

  var mq = window.matchMedia
    ? window.matchMedia("(prefers-reduced-motion: reduce)")
    : null;

  function applyMotionPref() {
    var reduced = !!(mq && mq.matches);
    document.querySelectorAll("img.rocket-gif").forEach(function (img) {
      var still = img.getAttribute("data-still");
      if (!still) return;
      if (!img.dataset.gifSrc) img.dataset.gifSrc = img.getAttribute("src");
      var want = reduced ? still : img.dataset.gifSrc;
      if (img.getAttribute("src") !== want) img.setAttribute("src", want);
    });
  }

  function alignHero() {
    var img = document.querySelector(".hero-logo--aligned");
    var h1 = document.querySelector(".hero-title");
    if (!img || !h1) return;
    img.style.position = "relative";
    img.style.left = "0px";
    var node = null;
    for (var i = 0; i < h1.childNodes.length; i++) {
      var n = h1.childNodes[i];
      if (n.nodeType === 3 && n.textContent.trim()) { node = n; break; }
    }
    if (!node) return;
    var range = document.createRange();
    range.setStart(node, 0);
    range.setEnd(node, 1);
    var a = range.getBoundingClientRect();
    var r = img.getBoundingClientRect();
    var dx = a.left - r.left;
    img.style.left = dx.toFixed(1) + "px";
  }

  function alignSoon() { requestAnimationFrame(alignHero); }

  if (mq && mq.addEventListener) mq.addEventListener("change", applyMotionPref);
  applyMotionPref();
  alignSoon();
  window.addEventListener("load", alignSoon);
  window.addEventListener("resize", alignSoon);
  if (document.fonts && document.fonts.ready) document.fonts.ready.then(alignSoon);
})();
