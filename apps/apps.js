(function () {
  "use strict";
  const grid = document.getElementById("appsGrid");
  if (!grid) return;
  const cards = Array.prototype.slice.call(grid.querySelectorAll(".app-card"));
  const search = document.getElementById("appSearch");
  const filters = Array.prototype.slice.call(document.querySelectorAll(".app-filter"));
  const empty = document.getElementById("appsEmpty");
  let activeCat = "";

  function apply() {
    const q = ((search && search.value) || "").trim().toLowerCase();
    let shown = 0;
    cards.forEach(function (card) {
      const name = card.getAttribute("data-name") || "";
      const cats = (card.getAttribute("data-cats") || "").split(" ");
      const matchQ = !q || name.indexOf(q) !== -1;
      const matchC = !activeCat || cats.indexOf(activeCat) !== -1;
      const ok = matchQ && matchC;
      if (ok) card.removeAttribute("hidden");
      else card.setAttribute("hidden", "");
      if (ok) shown++;
    });
    if (empty) {
      if (shown === 0) empty.removeAttribute("hidden");
      else empty.setAttribute("hidden", "");
    }
  }

  if (search) search.addEventListener("input", apply);
  filters.forEach(function (btn) {
    btn.addEventListener("click", function () {
      filters.forEach(function (b) { b.classList.remove("is-active"); });
      btn.classList.add("is-active");
      activeCat = btn.getAttribute("data-cat") || "";
      apply();
    });
  });
})();
