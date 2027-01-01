/* rocket-stage.js -- Live choreography for .rocket-stage (testing build).
 *
 * The rocket is Natalie's pixel-exact cutout (rocket-cutout.png) as a plain
 * <img>. This script only ever sets transform / opacity / z-index on it --
 * the artwork itself is never redrawn, filtered, or re-rendered.
 *
 * One seamless 5.6s loop (fractions of the stage; planet center .5/.479,
 * orbit ellipse rx .371 ry .121, tilt -6deg -- the scene the baked GIF used):
 *   0.00-0.80s  entry: swings in from off-stage left into the orbit
 *   0.80-3.10s  orbit: one 260deg sweep; behind the planet for the back
 *               half (z-index swap + depth scaling: smaller behind, larger
 *               in front), arriving at front-center
 *   3.10-4.00s  hover: a gentle bob in front of the planet
 *   4.00-5.15s  approach: scales up toward the viewer, accelerating
 *   5.15-5.60s  fade: rocket dissolves out; the loop restarts invisible
 *               (entry fades in), so there is no jump cut.
 *
 * prefers-reduced-motion: no animation at all -- every stage renders the
 * static front pose (rocket in front of the planet). Off-screen stages are
 * paused via IntersectionObserver. window.RocketStage.restart(el) replays
 * a stage from the top (used by the download-thank-you overlay).
 */
(function () {
  "use strict";

  var T = 5.6; // loop seconds
  var PCX = 0.5, PCY = 230 / 480;
  var RX = 178 / 480, RY = 58 / 480, TILT = -6 * Math.PI / 180;
  var REDUCED = window.matchMedia
    ? window.matchMedia("(prefers-reduced-motion: reduce)")
    : { matches: false, addEventListener: null };

  function orbit(deg) {
    var th = deg * Math.PI / 180;
    var ex = RX * Math.cos(th), ey = RY * Math.sin(th);
    var ct = Math.cos(TILT), st = Math.sin(TILT);
    return {
      x: PCX + ex * ct - ey * st,
      y: PCY + ex * st + ey * ct,
      d: Math.sin(th)
    };
  }
  function smoother(u) { return u - Math.sin(2 * Math.PI * u) / (2 * Math.PI); }
  function lerp(a, b, u) { return a + (b - a) * u; }

  var FRONT = orbit(450); // front-center hover point

  function pose(t) {
    var x, y, s, o = 1, behind = false, p, u, e;
    if (t < 0.8) {
      u = t / 0.8; e = 1 - (1 - u) * (1 - u);
      p = orbit(190);
      var mt = 1 - e;
      x = mt * mt * -0.0958 + 2 * mt * e * 0.1083 + e * e * p.x;
      y = mt * mt * 0.20 + 2 * mt * e * 0.175 + e * e * p.y;
      s = lerp(60 / 138, (104 + 34 * p.d) / 138, e);
      o = Math.min(1, t / 0.3);
    } else if (t < 3.1) {
      u = (t - 0.8) / 2.3;
      p = orbit(190 + 260 * smoother(u));
      x = p.x; y = p.y;
      s = (104 + 34 * p.d) / 138;
      behind = p.d < 0;
    } else if (t < 4.0) {
      var ph = 2 * Math.PI * (t - 3.1) / 0.9;
      x = FRONT.x;
      y = FRONT.y + (4.5 / 480) * Math.sin(ph);
      s = 1 + (3 / 138) * Math.sin(ph);
    } else if (t < 5.15) {
      u = (t - 4.0) / 1.15; e = Math.pow(u, 2.2);
      x = lerp(FRONT.x, 0.5, e);
      y = lerp(FRONT.y, 0.525, e);
      s = lerp(1, 404 / 138, e);
    } else {
      x = 0.5; y = 0.525; s = 404 / 138;
      o = 1 - (t - 5.15) / 0.45;
    }
    return { x: x, y: y, s: s, o: o, behind: behind };
  }

  function apply(st, p) {
    var w = st.el.clientWidth, h = st.el.clientHeight;
    st.rocket.style.transform =
      "translate(-50%,-50%) translate(" +
      ((p.x - 0.5) * w).toFixed(1) + "px," + ((p.y - 0.5) * h).toFixed(1) +
      "px) scale(" + p.s.toFixed(4) + ")";
    st.rocket.style.opacity = p.o.toFixed(3);
    st.rocket.style.zIndex = p.behind ? 1 : 3;
  }
  function applyStatic(st) {
    apply(st, { x: FRONT.x, y: FRONT.y, s: 1, o: 1, behind: false });
  }

  var stages = [];
  var rafId = null;

  function tick(now) {
    for (var i = 0; i < stages.length; i++) {
      var st = stages[i];
      if (!st.visible || st.statik) continue;
      apply(st, pose(((now - st.start) / 1000) % T));
    }
    rafId = requestAnimationFrame(tick);
  }
  function ensureLoop() {
    if (rafId === null && !REDUCED.matches) rafId = requestAnimationFrame(tick);
  }

  var io = "IntersectionObserver" in window
    ? new IntersectionObserver(function (entries) {
        entries.forEach(function (en) {
          var st = find(en.target);
          if (st) st.visible = en.isIntersecting;
        });
      }, { rootMargin: "80px" })
    : null;

  function find(el) {
    for (var i = 0; i < stages.length; i++) if (stages[i].el === el) return stages[i];
    return null;
  }

  function init(el) {
    if (!el || find(el)) return;
    var rocket = el.querySelector(".rs-rocket");
    if (!rocket) return;
    rocket.style.left = "50%";
    rocket.style.top = "50%";
    var st = { el: el, rocket: rocket, start: performance.now(), visible: true, statik: false };
    stages.push(st);
    if (io) io.observe(el);
    if (REDUCED.matches) { st.statik = true; applyStatic(st); }
    ensureLoop();
  }

  function initAll(root) {
    (root || document).querySelectorAll(".rocket-stage").forEach(init);
  }

  function restart(el) {
    var st = find(el);
    if (!st) { init(el); return; }
    st.start = performance.now();
    if (REDUCED.matches) { st.statik = true; applyStatic(st); }
  }

  if (REDUCED.addEventListener) {
    REDUCED.addEventListener("change", function () {
      stages.forEach(function (st) {
        if (REDUCED.matches) { st.statik = true; applyStatic(st); }
        else { st.statik = false; st.start = performance.now(); }
      });
      if (REDUCED.matches && rafId !== null) { cancelAnimationFrame(rafId); rafId = null; }
      ensureLoop();
    });
  }

  /* Preload the cutout so a stage built later (the thank-you overlay) is
     instant; the <img> tags themselves also start this fetch at parse. */
  var pre = new Image();
  pre.src = "rocket-cutout.png";

  window.RocketStage = { init: init, restart: restart };

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", function () { initAll(); });
  } else {
    initAll();
  }
  if ("MutationObserver" in window) {
    new MutationObserver(function (muts) {
      muts.forEach(function (m) {
        m.addedNodes.forEach(function (n) {
          if (n.nodeType !== 1) return;
          if (n.classList && n.classList.contains("rocket-stage")) init(n);
          if (n.querySelectorAll) initAll(n);
        });
      });
    }).observe(document.documentElement, { childList: true, subtree: true });
  }
})();
