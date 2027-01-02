(async function () {
  "use strict";
  const API = "/api/account";
  const $ = (id) => document.getElementById(id);
  const authPanel = $("auth-panel");
  const dashboard = $("dashboard");
  const returnNote = $("return-note");
  const formError = $("form-error");
  const params = new URLSearchParams(location.search);
  const next = params.get("return") || "";

  if (next) {
    returnNote.hidden = false;
    returnNote.textContent = "Sign in or create an account to continue to the app that sent you here.";
  }

  function showError(msg) {
    formError.hidden = false;
    formError.textContent = msg || "Something went wrong.";
  }
  function clearError() { formError.hidden = true; formError.textContent = ""; }

  async function api(path, options = {}) {
    const opts = { credentials: "same-origin", ...options };
    opts.headers = { "Accept": "application/json", ...(options.body ? { "Content-Type": "application/json" } : {}), ...(options.headers || {}) };
    const res = await fetch(API + path, opts);
    let data = {};
    try { data = await res.json(); } catch {}
    if (!res.ok) {
      const err = new Error(data.message || data.error_description || data.error || ("Request failed (" + res.status + ")"));
      err.status = res.status;
      throw err;
    }
    return data;
  }

  function setTab(which) {
    const login = which !== "register";
    $("tab-login").classList.toggle("active", login);
    $("tab-register").classList.toggle("active", !login);
    $("tab-login").setAttribute("aria-selected", String(login));
    $("tab-register").setAttribute("aria-selected", String(!login));
    $("login-form").hidden = !login;
    $("register-form").hidden = login;
    clearError();
  }
  $("tab-login").addEventListener("click", () => setTab("login"));
  $("tab-register").addEventListener("click", () => setTab("register"));

  function showDashboard(user) {
    authPanel.hidden = true;
    dashboard.hidden = false;
    $("acct-name").textContent = user.name || user.username || "";
    $("acct-username").textContent = user.username || "";
    $("acct-email").textContent = user.email || "";
    $("acct-sub").textContent = user.sub || "";
    $("welcome-name").textContent = "Welcome, " + (user.name || user.username || "friend") + ".";
    $("welcome-meta").textContent = "@" + (user.username || "") + " · " + (user.email || "");
  }
  function showAuth() {
    authPanel.hidden = false;
    dashboard.hidden = true;
  }

  function finishLogin(user) {
    if (next && next.startsWith("/") && !next.startsWith("//")) {
      location.assign(next);
      return;
    }
    showDashboard(user);
  }

  async function checkSession() {
    try {
      const data = await api("/session");
      if (data.authenticated && data.user) showDashboard(data.user);
      else showAuth();
    } catch { showAuth(); }
  }

  $("login-form").addEventListener("submit", async (e) => {
    e.preventDefault(); clearError();
    const btn = e.target.querySelector("button[type=submit]");
    btn.disabled = true;
    try {
      const data = await api("/login", { method: "POST", body: JSON.stringify({ identifier: $("login-id").value.trim(), password: $("login-password").value }) });
      $("login-password").value = "";
      finishLogin(data.user);
    } catch (err) { showError(err.message); }
    finally { btn.disabled = false; }
  });

  $("register-form").addEventListener("submit", async (e) => {
    e.preventDefault(); clearError();
    const btn = e.target.querySelector("button[type=submit]");
    btn.disabled = true;
    try {
      const data = await api("/register", { method: "POST", body: JSON.stringify({
        name: $("reg-name").value.trim(),
        username: $("reg-username").value.trim(),
        email: $("reg-email").value.trim(),
        password: $("reg-password").value,
      }) });
      $("reg-password").value = "";
      finishLogin(data.user);
    } catch (err) { showError(err.message); }
    finally { btn.disabled = false; }
  });

  $("logout-btn").addEventListener("click", async () => {
    try { await api("/logout", { method: "POST", body: "{}" }); } catch {}
    showAuth();
    setTab("login");
  });

  $("password-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const msg = $("pw-msg"); msg.hidden = true;
    const btn = e.target.querySelector("button[type=submit]");
    btn.disabled = true;
    try {
      await api("/password", { method: "POST", body: JSON.stringify({ current_password: $("pw-current").value, new_password: $("pw-new").value }) });
      $("pw-current").value = ""; $("pw-new").value = "";
      msg.hidden = false; msg.textContent = "Password updated.";
    } catch (err) {
      msg.hidden = false; msg.classList.add("error"); msg.textContent = err.message;
    } finally { btn.disabled = false; }
  });

  checkSession();
})();
