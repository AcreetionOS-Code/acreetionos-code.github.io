/* download-thanks.js -- Blast-off thank-you for ISO downloads (testing build).
 *
 * Wired by delegation: any plain left-click on a link whose href names an
 * edition ISO (.iso, .iso.torrent, .iso.meta4, magnet links carrying an ISO
 * name -- all contain ".iso") shows the thank-you overlay. The click is
 * NEVER intercepted: no preventDefault, no stopPropagation, no delay -- the
 * download proceeds exactly as before and the overlay appears alongside it.
 * That includes the Wayland gate: its download link only becomes clickable
 * after the acknowledgement, and clicking it is what fires this.
 *
 * Dismissal: close button, click on the backdrop, or Escape. Focus is never
 * moved or trapped. Reduced motion is handled in download-thanks.css.
 */
(function () {
  "use strict";

  /* The animated orbit GIF from the logo job. If it is ever missing, the
     <img> falls back once to the static still (the rocket parked in front
     of the planet, a frame of the same scene); under
     prefers-reduced-motion the still is used from the start, so the
     rocket is truly still (a GIF's own frames cannot be paused). */
  var ROCKET_GIF = "rocket-blastoff.gif";
  var ROCKET_FALLBACK = "rocket-still.png";
  var REDUCED = !!(window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches);

  var overlay = null;
  var rocketWrap = null;
  var rocketImg = null;
  var retried = false;

  function pickSrc() {
    return REDUCED ? ROCKET_FALLBACK : ROCKET_GIF;
  }

  function build() {
    overlay = document.createElement("div");
    overlay.className = "dl-thanks";
    overlay.hidden = true;
    overlay.setAttribute("role", "dialog");
    overlay.setAttribute("aria-label", "Thank you for downloading AcreetionOS");
    overlay.innerHTML =
      '<div class="dl-thanks-panel">' +
        '<button type="button" class="dl-thanks-close" aria-label="Close">&times;</button>' +
        '<div class="dl-thanks-rocket-wrap"><img class="dl-thanks-rocket" src="' + pickSrc() + '" alt="" width="600" height="600"></div>' +
        "<h2>Blast off -- and <b>thank you.</b></h2>" +
        "<p>Just by using AcreetionOS, you help this project more than you know. If you like it, tell your friends -- spreading it is how we get a free future. Not just free as in money, but a future where we don't have to entirely depend on Microsoft or Google.</p>" +
        "<p>We never ask for money, and we never will. We don't want your data. We do this for ourselves, and to extend it to others.</p>" +
        "<p>If you want to help us &ldquo;monetize&rdquo;: reach out to people on our behalf, or to organizations, and point them our way.</p>" +
        '<p class="dl-thanks-sign">-- The AcreetionOS Team</p>' +
      "</div>";
    var img = overlay.querySelector(".dl-thanks-rocket");
    rocketImg = img;
    img.addEventListener("error", function () {
      if (img.getAttribute("src") !== ROCKET_FALLBACK) img.src = ROCKET_FALLBACK;
    });
    overlay.querySelector(".dl-thanks-close").addEventListener("click", hide);
    overlay.addEventListener("click", function (e) {
      if (e.target === overlay) hide();
    });
    document.body.appendChild(overlay);
    rocketWrap = overlay.querySelector(".dl-thanks-rocket-wrap");
  }

  /* The overlay is built (and the rocket starts loading) as soon as this
     script runs -- NOT on first click. A download click makes the browser
     abort in-flight subresource loads (NS_BINDING_ABORTED), so a rocket
     that only starts fetching inside the click handler never arrives.
     Preloaded, it is cached and decoded before anyone clicks. As a belt
     to that brace, if the image still ended up broken, show() refetches
     it once the download has begun and the page is stable again. */
  function ensureRocket() {
    if (!rocketImg || retried) return;
    if (rocketImg.complete && rocketImg.naturalWidth === 0) {
      retried = true;
      setTimeout(function () {
        if (rocketImg.complete && rocketImg.naturalWidth === 0) {
          rocketImg.src = pickSrc();
        }
      }, 700);
    }
  }

  function show() {
    if (!overlay) build();
    retried = false;
    overlay.hidden = false;
    /* restart the launch animation on every download click */
    rocketWrap.classList.remove("dl-thanks-launch");
    void rocketWrap.offsetWidth;
    rocketWrap.classList.add("dl-thanks-launch");
    requestAnimationFrame(function () {
      overlay.classList.add("dl-thanks--show");
    });
    ensureRocket();
  }

  function hide() {
    if (!overlay || overlay.hidden) return;
    overlay.classList.remove("dl-thanks--show");
    overlay.hidden = true;
  }

  document.addEventListener("click", function (e) {
    if (e.button !== 0 || e.ctrlKey || e.metaKey || e.shiftKey || e.altKey) return;
    var t = e.target;
    var a = t && t.closest ? t.closest("a[href]") : null;
    if (!a) return;
    if (overlay && !overlay.hidden && overlay.contains(a)) return;
    var href = a.getAttribute("href") || "";
    if (href.toLowerCase().indexOf(".iso") === -1) return;
    show();
  });

  document.addEventListener("keydown", function (e) {
    if (e.key === "Escape") hide();
  });

  /* Eager build: preload the rocket (see ensureRocket). This script is
     deferred, so document.body already exists. */
  if (document.body) build();
  else document.addEventListener("DOMContentLoaded", build);
})();
