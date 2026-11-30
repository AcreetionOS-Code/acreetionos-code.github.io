/* editions-carousel.js -- Homepage editions carousel for AcreetionOS.
   Scroll-snap model: no transforms anywhere (a transformed track made
   Firefox band the heading font). No auto-advance: slides move only when
   the visitor asks (buttons, dots, arrow keys, native swipe/scroll). */
(function () {
  var root = document.getElementById('editions-carousel');
  if (!root) return;
  var viewport = root.querySelector('.ed-viewport');
  var slides = Array.prototype.slice.call(root.querySelectorAll('.ed-slide'));
  var dots = Array.prototype.slice.call(root.querySelectorAll('.ed-dot'));
  var prev = root.querySelector('.ed-btn-prev');
  var next = root.querySelector('.ed-btn-next');
  var status = root.querySelector('.ed-status');
  var reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)');
  var idx = 0, ticking = false;

  function render() {
    slides.forEach(function (s, i) {
      var active = i === idx;
      s.setAttribute('aria-hidden', active ? 'false' : 'true');
      s.querySelectorAll('a, button').forEach(function (el) {
        if (active) { el.removeAttribute('tabindex'); } else { el.setAttribute('tabindex', '-1'); }
      });
    });
    dots.forEach(function (d, i) {
      if (i === idx) { d.setAttribute('aria-current', 'true'); } else { d.removeAttribute('aria-current'); }
    });
    var name = slides[idx].getAttribute('data-name') || ('slide ' + (idx + 1));
    if (status) status.textContent = 'Edition ' + (idx + 1) + ' of ' + slides.length + ': ' + name;
  }
  function go(n) {
    idx = (n + slides.length) % slides.length;
    viewport.scrollTo({ left: idx * viewport.clientWidth, behavior: reduceMotion.matches ? 'auto' : 'smooth' });
    render();
  }

  prev.addEventListener('click', function () { go(idx - 1); });
  next.addEventListener('click', function () { go(idx + 1); });
  dots.forEach(function (d, i) { d.addEventListener('click', function () { go(i); }); });

  /* Keep the dots/aria in sync when the visitor swipes or scrolls natively */
  viewport.addEventListener('scroll', function () {
    if (ticking) return;
    ticking = true;
    window.requestAnimationFrame(function () {
      ticking = false;
      var n = Math.round(viewport.scrollLeft / viewport.clientWidth);
      if (n !== idx && n >= 0 && n < slides.length) { idx = n; render(); }
    });
  }, { passive: true });

  root.addEventListener('keydown', function (e) {
    if (e.key === 'ArrowLeft') { go(idx - 1); e.preventDefault(); }
    else if (e.key === 'ArrowRight') { go(idx + 1); e.preventDefault(); }
    else if (e.key === 'Home') { go(0); e.preventDefault(); }
    else if (e.key === 'End') { go(slides.length - 1); e.preventDefault(); }
  });

  render();
})();
