/* pill-nav.js -- Floating pill navigation behavior (dropdowns, mobile panel,
   scroll condense) + the "Why the redesign?" bubble popover. */
(function () {
  "use strict";

  var topBar = document.querySelector(".pill-top");
  if (topBar) {
    var onScroll = function () {
      var sc = window.scrollY > 40;
      topBar.classList.toggle("scrolled", sc);
      /* Publish the same condense state for components that move
         with the pill (e.g. the search strip, search-strip.css). */
      document.documentElement.classList.toggle("nav-scrolled", sc);
    };
    window.addEventListener("scroll", onScroll, { passive: true });
    onScroll();
  }

  /* ----- dropdowns ----- */
  var dds = Array.prototype.slice.call(document.querySelectorAll(".pill-dd"));
  function closeDd(d) {
    d.classList.remove("open");
    d.querySelector(".pill-dd-btn").setAttribute("aria-expanded", "false");
  }
  function closeAllDd(except) {
    dds.forEach(function (d) { if (d !== except) closeDd(d); });
  }
  dds.forEach(function (d) {
    var btn = d.querySelector(".pill-dd-btn");
    var links = d.querySelectorAll(".pill-dd-menu a");
    btn.addEventListener("click", function (e) {
      e.stopPropagation();
      var open = d.classList.toggle("open");
      btn.setAttribute("aria-expanded", open ? "true" : "false");
      closeAllDd(d);
    });
    btn.addEventListener("keydown", function (e) {
      if (e.key === "ArrowDown" && links.length) {
        e.preventDefault();
        if (!d.classList.contains("open")) {
          d.classList.add("open");
          btn.setAttribute("aria-expanded", "true");
          closeAllDd(d);
        }
        links[0].focus();
      }
    });
    d.addEventListener("keydown", function (e) {
      if (e.key === "Escape") { closeDd(d); btn.focus(); }
      if (e.key === "Tab") { closeDd(d); }
    });
  });
  document.addEventListener("click", function () { closeAllDd(null); });

  /* ----- mobile panel ----- */
  var menuBtn = document.getElementById("pillMenuBtn");
  var panel = document.getElementById("pillMobilePanel");
  function closeMobile() {
    if (!panel) return;
    panel.classList.remove("open");
    if (menuBtn) menuBtn.setAttribute("aria-expanded", "false");
  }
  if (menuBtn && panel) {
    menuBtn.addEventListener("click", function (e) {
      e.stopPropagation();
      var open = panel.classList.toggle("open");
      menuBtn.setAttribute("aria-expanded", open ? "true" : "false");
    });
    panel.addEventListener("click", function (e) {
      if (e.target.closest("a")) closeMobile();
    });
  }

  /* ----- "Why the redesign?" bubble ----- */
  var bubble = document.getElementById("why-bubble");
  var pop = document.getElementById("why-popover");
  var closeBtn = document.getElementById("why-close");
  function openWhy() {
    if (!pop) return;
    pop.hidden = false;
    bubble.setAttribute("aria-expanded", "true");
    if (closeBtn) closeBtn.focus();
  }
  function closeWhy() {
    if (!pop) return;
    pop.hidden = true;
    bubble.setAttribute("aria-expanded", "false");
    bubble.focus();
  }
  if (bubble && pop) {
    bubble.addEventListener("click", function (e) {
      e.stopPropagation();
      if (pop.hidden) openWhy(); else closeWhy();
    });
    if (closeBtn) closeBtn.addEventListener("click", closeWhy);
    document.addEventListener("click", function (e) {
      if (!pop.hidden && !pop.contains(e.target) && e.target !== bubble) {
        pop.hidden = true;
        bubble.setAttribute("aria-expanded", "false");
      }
    });
  }

  document.addEventListener("keydown", function (e) {
    if (e.key === "Escape") {
      closeAllDd(null);
      closeMobile();
      if (pop && !pop.hidden) closeWhy();
    }
  });
})();
