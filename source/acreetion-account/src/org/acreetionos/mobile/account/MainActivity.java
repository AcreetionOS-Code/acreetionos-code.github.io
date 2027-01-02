package org.acreetionos.mobile.account;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup.LayoutParams;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;

/** Acreetion Account 2.0: native Material 3 account/OAuth client for account.acreetionos.org. */
public final class MainActivity extends Activity {
    private static final String BASE = "https://account.acreetionos.org";
    private static final String API = BASE + "/api/account";
    private static final String COOKIE_KEY = "acct_cookie";

    private LinearLayout root, bottomNav;
    private TextView topTitle, topSubtitle;
    private FrameLayout content;
    private final View[] tabs = new View[3];
    private final FrameLayout[] navPills = new FrameLayout[3];
    private final ImageView[] navIcons = new ImageView[3];
    private final TextView[] navLabels = new TextView[3];
    private final String[] tabNames = {"Account", "Services", "About"};
    private final int[] tabIcons = {R.drawable.ic_person, R.drawable.ic_list, R.drawable.ic_about};
    private final String[] subtitles = {"Sign in or create your Acreetion account", "OAuth 2.0 / OpenID Connect across services", "About this app"};

    private LinearLayout accountHost;
    private JSONObject user = null;
    private boolean registerMode = false;
    private boolean sessionChecked = false;
    private LinearLayout discoveryHost;
    private boolean discoveryLoaded = false;

    private static class ApiResult {
        int code;
        String body;
        String error;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        UiTheme.apply(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UiTheme.c.bg);
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.VERTICAL);
        topBar.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 20), Ui.dp(this, 8));
        topTitle = Ui.text(this, "Acreetion Account", 28, UiTheme.c.onSurface, true);
        topBar.addView(topTitle);
        topSubtitle = Ui.text(this, subtitles[0], 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        stlp.topMargin = Ui.dp(this, 2);
        topBar.addView(topSubtitle, stlp);
        root.addView(topBar, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        tabs[0] = buildAccountTab();
        tabs[1] = buildServicesTab();
        tabs[2] = buildAboutTab();
        for (int i = 0; i < 3; i++) {
            content.addView(tabs[i], new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            tabs[i].setVisibility(View.GONE);
        }

        bottomNav = new LinearLayout(this);
        bottomNav.setOrientation(LinearLayout.HORIZONTAL);
        bottomNav.setBackgroundColor(UiTheme.c.container);
        bottomNav.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setClickable(true);
            item.setFocusable(true);
            item.setBackground(Ui.ripple(Ui.rounded(Color.TRANSPARENT, 0, this), 0x11000000));
            item.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 2));
            FrameLayout pill = new FrameLayout(this);
            pill.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 32)));
            ImageView icon = Ui.iconView(this, tabIcons[i], UiTheme.c.onSurfaceVariant, 24);
            pill.addView(icon, new FrameLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24), Gravity.CENTER));
            item.addView(pill);
            TextView label = Ui.text(this, tabNames[i], 12, UiTheme.c.onSurfaceVariant, false);
            label.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            llp.topMargin = Ui.dp(this, 2);
            item.addView(label, llp);
            item.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { switchTab(idx); }
            });
            bottomNav.addView(item, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            navPills[i] = pill;
            navIcons[i] = icon;
            navLabels[i] = label;
        }
        root.addView(bottomNav, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        setContentView(root);
        applyInsets();
        switchTab(0);
        checkSession();
    }

    private void applyInsets() {
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    v.setPadding(0, bars.top, 0, 0);
                    int bottomSafe = Math.max(bars.bottom, Ui.dp(MainActivity.this, 28));
                    bottomNav.setPadding(0, Ui.dp(MainActivity.this, 4), 0, Ui.dp(MainActivity.this, 4) + bottomSafe);
                    return insets;
                }
            });
            root.requestApplyInsets();
        } else {
            getWindow().setStatusBarColor(UiTheme.c.bg);
            getWindow().setNavigationBarColor(UiTheme.c.container);
        }
    }

    private void switchTab(int tab) {
        for (int i = 0; i < 3; i++) {
            tabs[i].setVisibility(i == tab ? View.VISIBLE : View.GONE);
            boolean sel = i == tab;
            navPills[i].setBackground(sel ? Ui.rounded(UiTheme.c.secondaryContainer, 16, this) : Ui.rounded(Color.TRANSPARENT, 16, this));
            navIcons[i].setColorFilter(sel ? UiTheme.c.onSecondaryContainer : UiTheme.c.onSurfaceVariant);
            navLabels[i].setTextColor(sel ? UiTheme.c.onSurface : UiTheme.c.onSurfaceVariant);
        }
        topTitle.setText(tab == 0 ? "Acreetion Account" : tabNames[tab]);
        topSubtitle.setText(subtitles[tab]);
    }

    // ---------- Network ----------

    private ApiResult request(String method, String path, JSONObject body) {
        ApiResult r = new ApiResult();
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(API + path).openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("Accept", "application/json");
            String cookie = SecureStore.get(this, COOKIE_KEY);
            if (!cookie.isEmpty()) conn.setRequestProperty("Cookie", cookie);
            if (body != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json");
                byte[] out = body.toString().getBytes(StandardCharsets.UTF_8);
                OutputStream os = conn.getOutputStream();
                os.write(out);
                os.close();
            }
            r.code = conn.getResponseCode();
            updateCookies(conn);
            InputStream is = r.code >= 200 && r.code < 400 ? conn.getInputStream() : conn.getErrorStream();
            StringBuilder sb = new StringBuilder();
            if (is != null) {
                BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
            }
            r.body = sb.toString();
            if (r.code < 200 || r.code >= 300) {
                JSONObject err = new JSONObject(r.body);
                r.error = err.optString("message", err.optString("error_description", err.optString("error", "Request failed (" + r.code + ")")));
            }
        } catch (Throwable t) {
            r.error = "Network error: " + t.getMessage();
        } finally {
            if (conn != null) conn.disconnect();
        }
        return r;
    }

    private void updateCookies(HttpURLConnection conn) {
        try {
            String existing = SecureStore.get(this, COOKIE_KEY);
            java.util.LinkedHashMap<String, String> jar = new java.util.LinkedHashMap<>();
            if (!existing.isEmpty()) {
                for (String part : existing.split(";")) {
                    String[] kv = part.trim().split("=", 2);
                    if (kv.length == 2) jar.put(kv[0], kv[1]);
                }
            }
            Map<String, List<String>> headers = conn.getHeaderFields();
            if (headers != null) {
                for (Map.Entry<String, List<String>> e : headers.entrySet()) {
                    if (e.getKey() != null && e.getKey().equalsIgnoreCase("Set-Cookie")) {
                        for (String sc : e.getValue()) {
                            String first = sc.split(";", 2)[0];
                            String[] kv = first.split("=", 2);
                            if (kv.length == 2) {
                                if (kv[1].isEmpty()) jar.remove(kv[0].trim());
                                else jar.put(kv[0].trim(), kv[1].trim());
                            }
                        }
                    }
                }
            }
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, String> e : jar.entrySet()) {
                if (sb.length() > 0) sb.append("; ");
                sb.append(e.getKey()).append("=").append(e.getValue());
            }
            SecureStore.put(this, COOKIE_KEY, sb.toString());
        } catch (Throwable ignored) {}
    }

    private JSONObject fetchJson(String url) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("Accept", "application/json");
            if (conn.getResponseCode() != 200) return null;
            BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            return new JSONObject(sb.toString());
        } catch (Throwable t) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private void checkSession() {
        new Thread(new Runnable() {
            @Override public void run() {
                final ApiResult r = request("GET", "/session", null);
                JSONObject u = null;
                if (r.code == 200) {
                    try {
                        JSONObject o = new JSONObject(r.body);
                        if (o.optBoolean("authenticated", false)) u = o.optJSONObject("user");
                    } catch (Throwable ignored) {}
                }
                final JSONObject fu = u;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        sessionChecked = true;
                        user = fu;
                        renderAccount();
                    }
                });
            }
        }).start();
    }

    // ---------- Account tab ----------

    private View buildAccountTab() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(UiTheme.c.bg);
        scroll.setVerticalScrollBarEnabled(false);
        accountHost = new LinearLayout(this);
        accountHost.setOrientation(LinearLayout.VERTICAL);
        accountHost.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 26));
        scroll.addView(accountHost, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        renderAccount();
        return scroll;
    }

    private void renderAccount() {
        if (accountHost == null) return;
        Context c = this;
        accountHost.removeAllViews();
        if (!sessionChecked && user == null) {
            LinearLayout loading = Ui.card(c);
            loading.addView(Ui.text(c, "Checking your session\u2026", 15, UiTheme.c.onSurfaceVariant, false));
            accountHost.addView(loading);
            return;
        }
        if (user != null) {
            renderProfile();
            return;
        }
        LinearLayout hero = Ui.card(c);
        hero.setBackground(Ui.rounded(UiTheme.c.secondaryContainer, 24, c));
        hero.addView(Ui.text(c, "One Acreetion account.", 22, UiTheme.c.onSecondaryContainer, true));
        hero.addView(Ui.text(c, "OAuth for every service.", 22, UiTheme.c.primary, true));
        TextView intro = Ui.text(c, "Sign in once; services connect with standard OAuth 2.0 / OpenID Connect. Built into the AcreetionOS Worker, with no third-party identity provider.", 13, UiTheme.c.onSecondaryContainer, false);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        ilp.topMargin = Ui.dp(c, 8);
        hero.addView(intro, ilp);
        accountHost.addView(hero);

        LinearLayout form = Ui.card(c);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        flp.topMargin = Ui.dp(c, 12);
        form.setLayoutParams(flp);
        LinearLayout switchRow = new LinearLayout(c);
        switchRow.setOrientation(LinearLayout.HORIZONTAL);
        final TextView loginChip = Ui.chip(c, "Sign in", !registerMode);
        final TextView registerChip = Ui.chip(c, "Create account", registerMode);
        loginChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { registerMode = false; renderAccount(); }
        });
        registerChip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { registerMode = true; renderAccount(); }
        });
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        c1.rightMargin = Ui.dp(c, 8);
        switchRow.addView(loginChip, c1);
        switchRow.addView(registerChip, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        form.addView(switchRow);

        final TextView error = Ui.text(c, "", 13, UiTheme.c.error, true);
        error.setVisibility(View.GONE);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        elp.topMargin = Ui.dp(c, 10);
        form.addView(error, elp);

        if (!registerMode) {
            final Ui.MaterialField id = Ui.field(c, "Email or username", "you@example.com", "", false);
            final Ui.MaterialField pw = Ui.field(c, "Password", "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022", "", true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(c, 12);
            form.addView(id, lp);
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            lp2.topMargin = Ui.dp(c, 12);
            form.addView(pw, lp2);
            final TextView submit = Ui.filledButton(c, "Sign in");
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            slp.topMargin = Ui.dp(c, 16);
            form.addView(submit, slp);
            submit.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    final String identifier = id.value();
                    final String password = pw.value();
                    if (identifier.isEmpty() || password.isEmpty()) {
                        error.setText("Enter your email/username and password.");
                        error.setVisibility(View.VISIBLE);
                        return;
                    }
                    submit.setEnabled(false);
                    submit.setText("Signing in\u2026");
                    new Thread(new Runnable() {
                        @Override public void run() {
                            try {
                                JSONObject body = new JSONObject();
                                body.put("identifier", identifier);
                                body.put("password", password);
                                final ApiResult r = request("POST", "/login", body);
                                runOnUiThread(new Runnable() {
                                    @Override public void run() {
                                        submit.setEnabled(true);
                                        submit.setText("Sign in");
                                        if (r.error != null) {
                                            error.setText(r.error);
                                            error.setVisibility(View.VISIBLE);
                                            return;
                                        }
                                        try {
                                            JSONObject o = new JSONObject(r.body);
                                            user = o.optJSONObject("user");
                                            if (user == null) user = new JSONObject();
                                            renderAccount();
                                            Toast.makeText(MainActivity.this, "Signed in", Toast.LENGTH_SHORT).show();
                                        } catch (Throwable t) {
                                            error.setText("Unexpected response from account server.");
                                            error.setVisibility(View.VISIBLE);
                                        }
                                    }
                                });
                            } catch (Throwable t) {
                                runOnUiThread(new Runnable() {
                                    @Override public void run() {
                                        submit.setEnabled(true);
                                        submit.setText("Sign in");
                                        error.setText("Could not sign in.");
                                        error.setVisibility(View.VISIBLE);
                                    }
                                });
                            }
                        }
                    }).start();
                }
            });
        } else {
            final Ui.MaterialField name = Ui.field(c, "Display name", "Natalie Spiva", "", false);
            final Ui.MaterialField username = Ui.field(c, "Username", "natalie", "", false);
            final Ui.MaterialField email = Ui.field(c, "Email", "you@example.com", "", false);
            final Ui.MaterialField pw = Ui.field(c, "Password (8+ characters)", "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022", "", true);
            Ui.MaterialField[] fields = {name, username, email, pw};
            for (int i = 0; i < fields.length; i++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                lp.topMargin = Ui.dp(c, 12);
                form.addView(fields[i], lp);
            }
            final TextView submit = Ui.filledButton(c, "Create account");
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            slp.topMargin = Ui.dp(c, 16);
            form.addView(submit, slp);
            submit.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    final String n = name.value(), u = username.value(), e = email.value(), p = pw.value();
                    if (n.isEmpty() || u.isEmpty() || e.isEmpty() || p.length() < 8) {
                        error.setText("Fill in every field; the password must be at least 8 characters.");
                        error.setVisibility(View.VISIBLE);
                        return;
                    }
                    submit.setEnabled(false);
                    submit.setText("Creating account\u2026");
                    new Thread(new Runnable() {
                        @Override public void run() {
                            try {
                                JSONObject body = new JSONObject();
                                body.put("name", n);
                                body.put("username", u);
                                body.put("email", e);
                                body.put("password", p);
                                final ApiResult r = request("POST", "/register", body);
                                runOnUiThread(new Runnable() {
                                    @Override public void run() {
                                        submit.setEnabled(true);
                                        submit.setText("Create account");
                                        if (r.error != null) {
                                            error.setText(r.error);
                                            error.setVisibility(View.VISIBLE);
                                            return;
                                        }
                                        try {
                                            JSONObject o = new JSONObject(r.body);
                                            user = o.optJSONObject("user");
                                            if (user == null) user = new JSONObject();
                                            registerMode = false;
                                            renderAccount();
                                            Toast.makeText(MainActivity.this, "Account created", Toast.LENGTH_SHORT).show();
                                        } catch (Throwable t) {
                                            error.setText("Unexpected response from account server.");
                                            error.setVisibility(View.VISIBLE);
                                        }
                                    }
                                });
                            } catch (Throwable t) {
                                runOnUiThread(new Runnable() {
                                    @Override public void run() {
                                        submit.setEnabled(true);
                                        submit.setText("Create account");
                                        error.setText("Could not create account.");
                                        error.setVisibility(View.VISIBLE);
                                    }
                                });
                            }
                        }
                    }).start();
                }
            });
        }
        accountHost.addView(form);
        return;
    }

    private void renderProfile() {
        Context c = this;
        LinearLayout hero = Ui.card(c);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(Ui.dp(c, 20), Ui.dp(c, 24), Ui.dp(c, 20), Ui.dp(c, 24));
        hero.addView(Ui.iconView(c, R.drawable.ic_launcher_fg, UiTheme.c.primary, 52));
        String display = user.optString("name", user.optString("username", "friend"));
        TextView welcome = Ui.text(c, "Welcome, " + display + ".", 22, UiTheme.c.onSurface, true);
        welcome.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        wlp.topMargin = Ui.dp(c, 12);
        hero.addView(welcome, wlp);
        String meta = "@" + user.optString("username", "") + " \u00b7 " + user.optString("email", "");
        TextView metaView = Ui.text(c, meta, 13, UiTheme.c.onSurfaceVariant, false);
        metaView.setGravity(Gravity.CENTER);
        hero.addView(metaView);
        accountHost.addView(hero);

        LinearLayout details = Ui.card(c);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.dp(c, 12);
        details.setLayoutParams(dlp);
        details.addView(Ui.text(c, "Account details", 17, UiTheme.c.onSurface, true));
        addKv(c, details, "Name", user.optString("name", "\u2014"));
        addKv(c, details, "Username", user.optString("username", "\u2014"));
        addKv(c, details, "Email", user.optString("email", "\u2014"));
        addKv(c, details, "Subject ID", user.optString("sub", "\u2014"));
        accountHost.addView(details);

        LinearLayout pwCard = Ui.card(c);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        plp.topMargin = Ui.dp(c, 12);
        pwCard.setLayoutParams(plp);
        pwCard.addView(Ui.text(c, "Change password", 17, UiTheme.c.onSurface, true));
        final Ui.MaterialField cur = Ui.field(c, "Current password", "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022", "", true);
        final Ui.MaterialField nw = Ui.field(c, "New password (8+ characters)", "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022", "", true);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(c, 12);
        pwCard.addView(cur, clp);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        nlp.topMargin = Ui.dp(c, 12);
        pwCard.addView(nw, nlp);
        final TextView status = Ui.text(c, "", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        stlp.topMargin = Ui.dp(c, 10);
        pwCard.addView(status, stlp);
        final TextView change = Ui.tonalButton(c, "Update password");
        LinearLayout.LayoutParams chlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        chlp.topMargin = Ui.dp(c, 12);
        pwCard.addView(change, chlp);
        change.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String a = cur.value(), b = nw.value();
                if (a.isEmpty() || b.length() < 8) {
                    status.setTextColor(UiTheme.c.error);
                    status.setText("Enter your current password and a new password of at least 8 characters.");
                    return;
                }
                change.setEnabled(false);
                status.setTextColor(UiTheme.c.onSurfaceVariant);
                status.setText("Updating\u2026");
                new Thread(new Runnable() {
                    @Override public void run() {
                        try {
                            JSONObject body = new JSONObject();
                            body.put("current_password", a);
                            body.put("new_password", b);
                            final ApiResult r = request("POST", "/password", body);
                            runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    change.setEnabled(true);
                                    if (r.error != null) {
                                        status.setTextColor(UiTheme.c.error);
                                        status.setText(r.error);
                                    } else {
                                        cur.input.setText("");
                                        nw.input.setText("");
                                        status.setTextColor(UiTheme.c.primary);
                                        status.setText("Password updated.");
                                    }
                                }
                            });
                        } catch (Throwable t) {
                            runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    change.setEnabled(true);
                                    status.setTextColor(UiTheme.c.error);
                                    status.setText("Could not update password.");
                                }
                            });
                        }
                    }
                }).start();
            }
        });
        accountHost.addView(pwCard);

        LinearLayout connected = Ui.card(c);
        LinearLayout.LayoutParams colp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        colp.topMargin = Ui.dp(c, 12);
        connected.setLayoutParams(colp);
        connected.addView(Ui.text(c, "Connected Acreetion services", 17, UiTheme.c.onSurface, true));
        TextView cb = Ui.text(c, "Use the same Acreetion account with services that support OAuth 2.0 / OpenID Connect. Each service\'s own app or website asks for your consent the first time you connect it.", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        cblp.topMargin = Ui.dp(c, 6);
        connected.addView(cb, cblp);
        LinearLayout svcRow = new LinearLayout(c);
        svcRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        srlp.topMargin = Ui.dp(c, 12);
        connected.addView(svcRow, srlp);
        String[][] svcs = {{"Cloud", "https://cloud.acreetionos.org/"}, {"Chat", "https://chat.acreetionos.org/"}, {"Music", "https://music.acreetionos.org/"}};
        for (int i = 0; i < svcs.length; i++) {
            final String url = svcs[i][1];
            TextView btn = Ui.tonalButton(c, svcs[i][0]);
            btn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openUrl(url); }
            });
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) blp.leftMargin = Ui.dp(c, 8);
            svcRow.addView(btn, blp);
        }
        accountHost.addView(connected);

        final TextView signOut = Ui.textButton(c, "Sign out of this app", UiTheme.c.error);
        LinearLayout.LayoutParams solp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        solp.topMargin = Ui.dp(c, 10);
        accountHost.addView(signOut, solp);
        signOut.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                signOut.setEnabled(false);
                new Thread(new Runnable() {
                    @Override public void run() {
                        request("POST", "/logout", new JSONObject());
                        SecureStore.put(MainActivity.this, COOKIE_KEY, "");
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                user = null;
                                registerMode = false;
                                renderAccount();
                                Toast.makeText(MainActivity.this, "Signed out", Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                }).start();
            }
        });
    }

    private void addKv(Context c, LinearLayout parent, String k, String v) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        rlp.topMargin = Ui.dp(c, 10);
        row.setLayoutParams(rlp);
        TextView key = Ui.text(c, k, 13, UiTheme.c.onSurfaceVariant, false);
        key.setLayoutParams(new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        row.addView(key);
        TextView val = Ui.text(c, v, 13, UiTheme.c.onSurface, true);
        val.setGravity(Gravity.END);
        row.addView(val, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.6f));
        parent.addView(row);
    }

    // ---------- Services tab ----------

    private View buildServicesTab() {
        Context c = this;
        ScrollView scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(UiTheme.c.bg);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout pad = new LinearLayout(c);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setPadding(Ui.dp(c, 16), Ui.dp(c, 4), Ui.dp(c, 16), Ui.dp(c, 26));
        scroll.addView(pad, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout hero = Ui.card(c);
        hero.setBackground(Ui.rounded(UiTheme.c.secondaryContainer, 24, c));
        hero.addView(Ui.text(c, "One login. OAuth for every service.", 20, UiTheme.c.onSecondaryContainer, true));
        TextView intro = Ui.text(c, "Acreetion Account is built directly into the AcreetionOS Worker: no third-party identity provider, no borrowed auth framework. Services connect with standard OAuth 2.0 / OpenID Connect.", 13, UiTheme.c.onSecondaryContainer, false);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        ilp.topMargin = Ui.dp(c, 8);
        hero.addView(intro, ilp);
        pad.addView(hero);

        LinearLayout dis = Ui.card(c);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.dp(c, 12);
        dis.setLayoutParams(dlp);
        dis.addView(Ui.text(c, "OpenID Connect discovery (live)", 17, UiTheme.c.onSurface, true));
        discoveryHost = new LinearLayout(c);
        discoveryHost.setOrientation(LinearLayout.VERTICAL);
        dis.addView(discoveryHost);
        final TextView loading = Ui.text(c, "Loading from account.acreetionos.org\u2026", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        llp.topMargin = Ui.dp(c, 8);
        discoveryHost.addView(loading, llp);
        TextView refresh = Ui.textButton(c, "Refresh", UiTheme.c.primary);
        refresh.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                discoveryLoaded = false;
                loadDiscovery();
            }
        });
        dis.addView(refresh);
        pad.addView(dis);
        loadDiscovery();

        LinearLayout sites = Ui.card(c);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(c, 12);
        sites.setLayoutParams(slp);
        sites.addView(Ui.text(c, "Acreetion services", 17, UiTheme.c.onSurface, true));
        String[][] list = {
                {"Acreetion Cloud", "https://cloud.acreetionos.org/"},
                {"Acreetion Chat", "https://chat.acreetionos.org/"},
                {"Acreetion Photos", "https://photos.acreetionos.org/"},
                {"Acreetion Music", "https://music.acreetionos.org/"},
                {"Acreetion Docs", "https://docs.acreetionos.org/"},
                {"Acreetion Guide", "https://guide.acreetionos.org/"},
                {"Acreetion Support", "https://support.acreetionos.org/"}
        };
        for (int i = 0; i < list.length; i++) {
            final String url = list[i][1];
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setClickable(true);
            row.setFocusable(true);
            row.setBackground(Ui.ripple(Ui.rounded(Color.TRANSPARENT, 12, c), 0x11000000));
            row.setPadding(Ui.dp(c, 4), Ui.dp(c, 10), Ui.dp(c, 4), Ui.dp(c, 10));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            if (i > 0) rlp.topMargin = Ui.dp(c, 2);
            row.setLayoutParams(rlp);
            TextView t = Ui.text(c, list[i][0], 15, UiTheme.c.onSurface, false);
            row.addView(t, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            row.addView(Ui.iconView(c, R.drawable.ic_chevron, UiTheme.c.onSurfaceVariant, 20));
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openUrl(url); }
            });
            sites.addView(row);
        }
        pad.addView(sites);
        return scroll;
    }

    private void loadDiscovery() {
        if (discoveryHost == null || discoveryLoaded) return;
        discoveryLoaded = true;
        new Thread(new Runnable() {
            @Override public void run() {
                final JSONObject cfg = fetchJson(BASE + "/api/account/.well-known/openid-configuration");
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (discoveryHost == null) return;
                        discoveryHost.removeAllViews();
                        if (cfg == null) {
                            TextView err = Ui.text(MainActivity.this, "Could not load discovery document. Check your connection and tap Refresh.", 13, UiTheme.c.error, false);
                            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                            lp.topMargin = Ui.dp(MainActivity.this, 8);
                            discoveryHost.addView(err, lp);
                            return;
                        }
                        addKv(MainActivity.this, discoveryHost, "Issuer", cfg.optString("issuer", "\u2014"));
                        addKv(MainActivity.this, discoveryHost, "Authorization", cfg.optString("authorization_endpoint", "\u2014"));
                        addKv(MainActivity.this, discoveryHost, "Token", cfg.optString("token_endpoint", "\u2014"));
                        addKv(MainActivity.this, discoveryHost, "UserInfo", cfg.optString("userinfo_endpoint", "\u2014"));
                        addKv(MainActivity.this, discoveryHost, "JWKS", cfg.optString("jwks_uri", "\u2014"));
                        org.json.JSONArray scopes = cfg.optJSONArray("scopes_supported");
                        StringBuilder sb = new StringBuilder();
                        if (scopes != null) {
                            for (int i = 0; i < scopes.length(); i++) {
                                if (i > 0) sb.append(", ");
                                sb.append(scopes.optString(i));
                            }
                        }
                        addKv(MainActivity.this, discoveryHost, "Scopes", sb.length() == 0 ? "\u2014" : sb.toString());
                        addKv(MainActivity.this, discoveryHost, "PKCE", cfg.optString("code_challenge_methods_supported", "\u2014"));
                    }
                });
            }
        }).start();
    }

    // ---------- About tab ----------

    private View buildAboutTab() {
        Context c = this;
        ScrollView scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(UiTheme.c.bg);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout pad = new LinearLayout(c);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setPadding(Ui.dp(c, 16), Ui.dp(c, 4), Ui.dp(c, 16), Ui.dp(c, 26));
        scroll.addView(pad, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout hero = Ui.card(c);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(Ui.dp(c, 20), Ui.dp(c, 24), Ui.dp(c, 20), Ui.dp(c, 24));
        hero.addView(Ui.iconView(c, R.drawable.ic_launcher_fg, UiTheme.c.primary, 52));
        TextView t = Ui.text(c, "Acreetion Account", 22, UiTheme.c.onSurface, true);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(c, 12);
        hero.addView(t, tlp);
        TextView v = Ui.text(c, "Version 2.0 (2) \u00b7 Native Material 3 app", 13, UiTheme.c.primary, true);
        v.setGravity(Gravity.CENTER);
        hero.addView(v);
        TextView b = Ui.text(c, "A native Material 3 replacement for the old 97 MB GeckoView Acreetion Account web wrapper. Sign in, create an account, view your profile, change your password and inspect the live OpenID Connect discovery document. No WebView, no GeckoView, no Google services, no analytics and no ads. Network access is limited to account.acreetionos.org and acreetionos.org; credentials stay in app-private storage protected by Android Keystore encryption.", 13, UiTheme.c.onSurfaceVariant, false);
        b.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(c, 12);
        hero.addView(b, blp);
        pad.addView(hero);

        LinearLayout appearance = Ui.card(c);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(c, 12);
        appearance.setLayoutParams(alp);
        appearance.addView(Ui.text(c, "Appearance", 17, UiTheme.c.onSurface, true));
        LinearLayout themeRow = new LinearLayout(c);
        themeRow.setOrientation(LinearLayout.HORIZONTAL);
        themeRow.setPadding(0, Ui.dp(c, 10), 0, 0);
        int mode = UiTheme.settings(c).getInt("theme_mode", 0);
        TextView system = Ui.chip(c, "System", mode == 0);
        TextView light = Ui.chip(c, "Light", mode == 1);
        TextView dark = Ui.chip(c, "Dark", mode == 2);
        system.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { setMode(0); } });
        light.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { setMode(1); } });
        dark.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { setMode(2); } });
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        c1.rightMargin = Ui.dp(c, 8);
        themeRow.addView(system, c1);
        LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        c2.rightMargin = Ui.dp(c, 8);
        themeRow.addView(light, c2);
        themeRow.addView(dark, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        appearance.addView(themeRow);
        LinearLayout dynRow = new LinearLayout(c);
        dynRow.setOrientation(LinearLayout.HORIZONTAL);
        dynRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams drlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        drlp.topMargin = Ui.dp(c, 14);
        appearance.addView(dynRow, drlp);
        LinearLayout dw = new LinearLayout(c);
        dw.setOrientation(LinearLayout.VERTICAL);
        dw.addView(Ui.text(c, "Dynamic color", 15, UiTheme.c.onSurface, false));
        dw.addView(Ui.text(c, "Use Material You wallpaper colours on Android 12+", 12, UiTheme.c.onSurfaceVariant, false));
        dynRow.addView(dw, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        Switch dyn = new Switch(c);
        dyn.setChecked(UiTheme.settings(c).getBoolean("dynamic_color", true));
        dyn.setEnabled(Build.VERSION.SDK_INT >= 31);
        if (Build.VERSION.SDK_INT < 31) dyn.setAlpha(0.45f);
        dyn.setThumbTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}}, new int[]{UiTheme.c.onPrimary, UiTheme.c.outline}));
        dyn.setTrackTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}}, new int[]{UiTheme.c.primary, UiTheme.c.outlineVariant}));
        dyn.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean isChecked) {
                UiTheme.settings(MainActivity.this).edit().putBoolean("dynamic_color", isChecked).apply();
                recreate();
            }
        });
        dynRow.addView(dyn);
        pad.addView(appearance);

        LinearLayout links = Ui.card(c);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        llp.topMargin = Ui.dp(c, 12);
        links.setLayoutParams(llp);
        links.addView(Ui.text(c, "Source and policies", 17, UiTheme.c.onSurface, true));
        TextView site = Ui.textButton(c, "Open account.acreetionos.org", UiTheme.c.primary);
        site.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl("https://account.acreetionos.org/"); }
        });
        links.addView(site);
        TextView src = Ui.textButton(c, "Source code on GitHub", UiTheme.c.primary);
        src.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl("https://github.com/AcreetionOS-Code/acreetionos-code.github.io/tree/main/source/acreetion-account"); }
        });
        links.addView(src);
        TextView priv = Ui.textButton(c, "Privacy policy", UiTheme.c.primary);
        priv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl("https://acreetionos.org/privacy.html"); }
        });
        links.addView(priv);
        pad.addView(links);
        return scroll;
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Throwable t) {
            Toast.makeText(this, "No browser available", Toast.LENGTH_SHORT).show();
        }
    }

    private void setMode(int mode) {
        UiTheme.settings(this).edit().putInt("theme_mode", mode).apply();
        recreate();
    }
}
