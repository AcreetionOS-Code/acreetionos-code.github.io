package org.acreetionos.mobile.chat;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewGroup.LayoutParams;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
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
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Acreetion Chat 2.0: native Material 3 Matrix client for matrix.acreetionos.org. */
public final class MainActivity extends Activity {
    private static final String PREF_SERVER = "mx_server";
    private static final String PREF_TOKEN = "mx_token";
    private static final String PREF_USER = "mx_user";

    private LinearLayout root, bottomNav;
    private TextView topTitle, topSubtitle;
    private FrameLayout content;
    private final View[] tabs = new View[2];
    private final FrameLayout[] navPills = new FrameLayout[2];
    private final ImageView[] navIcons = new ImageView[2];
    private final TextView[] navLabels = new TextView[2];

    private LinearLayout chatsHost;
    private TextView aboutAccount;
    private String homeserver = "";
    private String token = "";
    private String myUserId = "";
    private String currentRoomId = null;
    private String currentRoomName = null;
    private boolean inRoom = false;

    private static class ApiResult {
        int code;
        String body;
        String error;
    }

    private static class RoomItem {
        String id, name, preview;
        long ts;
        boolean encrypted;
        int unread;
    }

    private static class Msg {
        String sender, body, time;
        boolean own, encrypted;
        long ts;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        UiTheme.apply(this);
        homeserver = SecureStore.get(this, PREF_SERVER);
        token = SecureStore.get(this, PREF_TOKEN);
        myUserId = SecureStore.get(this, PREF_USER);
        if (homeserver.isEmpty()) homeserver = "https://matrix.acreetionos.org";

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UiTheme.c.bg);
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.VERTICAL);
        topBar.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 20), Ui.dp(this, 8));
        topTitle = Ui.text(this, "Acreetion Chat", 28, UiTheme.c.onSurface, true);
        topBar.addView(topTitle);
        topSubtitle = Ui.text(this, "Matrix chat on matrix.acreetionos.org", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        stlp.topMargin = Ui.dp(this, 2);
        topBar.addView(topSubtitle, stlp);
        root.addView(topBar, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        tabs[0] = buildChatsTab();
        tabs[1] = buildAboutTab();
        for (int i = 0; i < 2; i++) {
            content.addView(tabs[i], new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            tabs[i].setVisibility(View.GONE);
        }

        bottomNav = new LinearLayout(this);
        bottomNav.setOrientation(LinearLayout.HORIZONTAL);
        bottomNav.setBackgroundColor(UiTheme.c.container);
        bottomNav.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        String[] names = {"Chats", "About"};
        int[] icons = {R.drawable.ic_chat, R.drawable.ic_about};
        for (int i = 0; i < 2; i++) {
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
            ImageView icon = Ui.iconView(this, icons[i], UiTheme.c.onSurfaceVariant, 24);
            pill.addView(icon, new FrameLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24), Gravity.CENTER));
            item.addView(pill);
            TextView label = Ui.text(this, names[i], 12, UiTheme.c.onSurfaceVariant, false);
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
        renderChats();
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
        for (int i = 0; i < 2; i++) {
            tabs[i].setVisibility(i == tab ? View.VISIBLE : View.GONE);
            boolean sel = i == tab;
            navPills[i].setBackground(sel ? Ui.rounded(UiTheme.c.secondaryContainer, 16, this) : Ui.rounded(Color.TRANSPARENT, 16, this));
            navIcons[i].setColorFilter(sel ? UiTheme.c.onSecondaryContainer : UiTheme.c.onSurfaceVariant);
            navLabels[i].setTextColor(sel ? UiTheme.c.onSurface : UiTheme.c.onSurfaceVariant);
        }
        topTitle.setText(tab == 0 ? "Acreetion Chat" : "About");
        topSubtitle.setText(tab == 0 ? "Matrix chat on matrix.acreetionos.org" : "About this app");
        if (tab == 0 && !inRoom && token.isEmpty()) renderChats();
        if (tab == 1 && aboutAccount != null) updateAboutAccount();
    }

    // ---------- Network ----------

    private ApiResult request(String method, String url, JSONObject body) {
        ApiResult r = new ApiResult();
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(25000);
            conn.setRequestProperty("Accept", "application/json");
            if (!token.isEmpty()) conn.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json");
                OutputStream os = conn.getOutputStream();
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
                os.close();
            }
            r.code = conn.getResponseCode();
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
                try {
                    JSONObject err = new JSONObject(r.body);
                    r.error = err.optString("error", "Request failed (" + r.code + ")");
                } catch (Throwable t) {
                    r.error = "Request failed (" + r.code + ")";
                }
            }
        } catch (Throwable t) {
            r.error = "Network error: " + t.getMessage();
        } finally {
            if (conn != null) conn.disconnect();
        }
        return r;
    }

    // ---------- Chats tab ----------

    private View buildChatsTab() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(UiTheme.c.bg);
        scroll.setVerticalScrollBarEnabled(false);
        chatsHost = new LinearLayout(this);
        chatsHost.setOrientation(LinearLayout.VERTICAL);
        chatsHost.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 26));
        scroll.addView(chatsHost, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private void renderChats() {
        if (chatsHost == null) return;
        Context c = this;
        chatsHost.removeAllViews();
        currentRoomId = null;
        inRoom = false;
        if (token.isEmpty()) {
            renderLogin();
            return;
        }
        topTitle.setText("Chats");
        topSubtitle.setText("Signed in as " + myUserId);
        LinearLayout loading = Ui.card(c);
        loading.addView(Ui.text(c, "Loading rooms\u2026", 15, UiTheme.c.onSurfaceVariant, false));
        chatsHost.addView(loading);
        new Thread(new Runnable() {
            @Override public void run() {
                final ApiResult r = request("GET", homeserver + "/_matrix/client/v3/sync?timeout=0", null);
                final List<RoomItem> rooms = new ArrayList<>();
                if (r.error == null) {
                    try {
                        JSONObject o = new JSONObject(r.body);
                        JSONObject join = o.optJSONObject("rooms") == null ? null : o.optJSONObject("rooms").optJSONObject("join");
                        if (join != null) {
                            Iterator<String> it = join.keys();
                            while (it.hasNext()) {
                                String rid = it.next();
                                JSONObject room = join.optJSONObject(rid);
                                if (room == null) continue;
                                RoomItem item = new RoomItem();
                                item.id = rid;
                                JSONArray state = room.optJSONArray("state");
                                if (state != null) {
                                    for (int i = 0; i < state.length(); i++) {
                                        JSONObject ev = state.optJSONObject(i);
                                        if (ev == null) continue;
                                        String type = ev.optString("type");
                                        JSONObject con = ev.optJSONObject("content");
                                        if (con == null) continue;
                                        if ("m.room.name".equals(type)) {
                                            String n = con.optString("name", "");
                                            if (!n.isEmpty()) item.name = n;
                                        } else if ("m.room.encryption".equals(type)) {
                                            item.encrypted = true;
                                        }
                                    }
                                }
                                JSONObject timeline = room.optJSONObject("timeline");
                                if (timeline != null) {
                                    JSONArray evs = timeline.optJSONArray("events");
                                    if (evs != null) {
                                        for (int i = 0; i < evs.length(); i++) {
                                            JSONObject ev = evs.optJSONObject(i);
                                            if (ev == null) continue;
                                            String type = ev.optString("type");
                                            long ts = ev.optLong("origin_server_ts", 0);
                                            if ("m.room.message".equals(type)) {
                                                JSONObject con = ev.optJSONObject("content");
                                                String body = con == null ? "" : con.optString("body", "");
                                                if (!body.isEmpty()) {
                                                    item.preview = body;
                                                    item.ts = ts;
                                                }
                                            } else if ("m.room.encrypted".equals(type)) {
                                                item.preview = "Encrypted message";
                                                item.ts = ts;
                                            }
                                        }
                                    }
                                }
                                JSONObject unread = room.optJSONObject("unread_notifications");
                                if (unread != null) item.unread = unread.optInt("notification_count", 0);
                                if (item.name == null || item.name.isEmpty()) item.name = rid;
                                rooms.add(item);
                            }
                        }
                    } catch (Throwable t) {
                        // fall through with empty list
                    }
                    Collections.sort(rooms, new Comparator<RoomItem>() {
                        @Override public int compare(RoomItem a, RoomItem b) { return Long.compare(b.ts, a.ts); }
                    });
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (chatsHost == null) return;
                        if (inRoom) return;
                        showRooms(r, rooms);
                    }
                });
            }
        }).start();
    }

    private void showRooms(ApiResult r, List<RoomItem> rooms) {
        Context c = this;
        chatsHost.removeAllViews();
        if (r.error != null) {
            if (r.code == 401 || r.error.contains("M_UNKNOWN_TOKEN")) {
                signOutLocal();
                renderChats();
                return;
            }
            LinearLayout card = Ui.card(c);
            card.addView(Ui.text(c, "Could not load chats", 17, UiTheme.c.onSurface, true));
            TextView msg = Ui.text(c, r.error, 13, UiTheme.c.onSurfaceVariant, false);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            mlp.topMargin = Ui.dp(c, 6);
            card.addView(msg, mlp);
            TextView retry = Ui.tonalButton(c, "Retry");
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            rlp.topMargin = Ui.dp(c, 12);
            card.addView(retry, rlp);
            retry.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { renderChats(); }
            });
            chatsHost.addView(card);
            return;
        }
        LinearLayout header = new LinearLayout(c);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView who = Ui.text(c, "Signed in as " + myUserId, 12, UiTheme.c.onSurfaceVariant, false);
        header.addView(who, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        ImageButton refresh = Ui.iconButton(c, R.drawable.ic_refresh, UiTheme.c.primary, 40, "Refresh rooms", new View.OnClickListener() {
            @Override public void onClick(View v) { renderChats(); }
        });
        header.addView(refresh);
        chatsHost.addView(header);

        if (rooms.isEmpty()) {
            LinearLayout empty = Ui.card(c);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            elp.topMargin = Ui.dp(c, 10);
            empty.setLayoutParams(elp);
            empty.addView(Ui.text(c, "No rooms yet", 17, UiTheme.c.onSurface, true));
            TextView hint = Ui.text(c, "Rooms you join in Acreetion Chat or on chat.acreetionos.org appear here.", 13, UiTheme.c.onSurfaceVariant, false);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            hlp.topMargin = Ui.dp(c, 6);
            empty.addView(hint, hlp);
            TextView web = Ui.tonalButton(c, "Open Element Web instead");
            LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            wlp.topMargin = Ui.dp(c, 12);
            empty.addView(web, wlp);
            web.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openUrl("https://chat.acreetionos.org/"); }
            });
            chatsHost.addView(empty);
            return;
        }
        for (int i = 0; i < rooms.size(); i++) {
            final RoomItem room = rooms.get(i);
            LinearLayout card = new LinearLayout(c);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Ui.ripple(Ui.rounded(UiTheme.c.container, 20, c), 0x11000000));
            card.setPadding(Ui.dp(c, 16), Ui.dp(c, 13), Ui.dp(c, 16), Ui.dp(c, 13));
            card.setClickable(true);
            card.setFocusable(true);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            clp.topMargin = Ui.dp(c, i == 0 ? 8 : 8);
            card.setLayoutParams(clp);

            LinearLayout top = new LinearLayout(c);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = Ui.text(c, room.name, 16, UiTheme.c.onSurface, true);
            name.setLayoutParams(new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            top.addView(name);
            if (room.encrypted) {
                top.addView(Ui.iconView(c, R.drawable.ic_lock, UiTheme.c.onSurfaceVariant, 16));
            }
            if (room.ts > 0) {
                TextView time = Ui.text(c, formatListTime(room.ts), 11, UiTheme.c.onSurfaceVariant, false);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                tlp.leftMargin = Ui.dp(c, 6);
                top.addView(time, tlp);
            }
            card.addView(top);
            String preview = room.preview == null || room.preview.isEmpty() ? "No messages yet" : room.preview.replace('\n', ' ');
            TextView pv = Ui.text(c, Ui.ellipsize(preview, 120), 13, UiTheme.c.onSurfaceVariant, false);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            plp.topMargin = Ui.dp(c, 4);
            card.addView(pv, plp);
            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openRoom(room.id, room.name); }
            });
            chatsHost.addView(card);
        }
    }

    private void renderLogin() {
        Context c = this;
        chatsHost.removeAllViews();
        topTitle.setText("Acreetion Chat");
        topSubtitle.setText("Matrix chat on matrix.acreetionos.org");
        LinearLayout hero = Ui.card(c);
        hero.setBackground(Ui.rounded(UiTheme.c.secondaryContainer, 24, c));
        hero.addView(Ui.text(c, "Sign in to Acreetion Chat", 21, UiTheme.c.onSecondaryContainer, true));
        TextView intro = Ui.text(c, "Native Material 3 Matrix client for Acreetion's own homeserver at matrix.acreetionos.org. Read your rooms, view timelines and send messages without a browser engine.", 13, UiTheme.c.onSecondaryContainer, false);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        ilp.topMargin = Ui.dp(c, 8);
        hero.addView(intro, ilp);
        chatsHost.addView(hero);

        LinearLayout card = Ui.card(c);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(c, 12);
        card.setLayoutParams(clp);
        final Ui.MaterialField server = Ui.field(c, "Homeserver URL", "https://matrix.acreetionos.org", homeserver, false);
        final Ui.MaterialField user = Ui.field(c, "Username", "natalie", "", false);
        final Ui.MaterialField pass = Ui.field(c, "Password", "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022", "", true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(c, 12);
        card.addView(server, lp);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp2.topMargin = Ui.dp(c, 12);
        card.addView(user, lp2);
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp3.topMargin = Ui.dp(c, 12);
        card.addView(pass, lp3);
        final TextView error = Ui.text(c, "", 13, UiTheme.c.error, true);
        error.setVisibility(View.GONE);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        elp.topMargin = Ui.dp(c, 10);
        card.addView(error, elp);
        final TextView submit = Ui.filledButton(c, "Sign in");
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(c, 14);
        card.addView(submit, slp);
        submit.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String hs = server.value().replaceAll("/+$", "");
                final String u = user.value(), p = pass.value();
                if (hs.isEmpty() || u.isEmpty() || p.isEmpty()) {
                    error.setText("Enter the homeserver URL, username and password.");
                    error.setVisibility(View.VISIBLE);
                    return;
                }
                if (!hs.startsWith("https://") && !hs.startsWith("http://")) {
                    error.setText("Homeserver URL must start with https://");
                    error.setVisibility(View.VISIBLE);
                    return;
                }
                submit.setEnabled(false);
                submit.setText("Signing in\u2026");
                error.setVisibility(View.GONE);
                new Thread(new Runnable() {
                    @Override public void run() {
                        try {
                            JSONObject body = new JSONObject();
                            body.put("type", "m.login.password");
                            JSONObject ident = new JSONObject();
                            ident.put("type", "m.id.user");
                            ident.put("user", u);
                            body.put("identifier", ident);
                            body.put("password", p);
                            body.put("initial_device_display_name", "Acreetion Chat");
                            final ApiResult r = request("POST", hs + "/_matrix/client/v3/login", body);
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
                                        token = o.optString("access_token", "");
                                        myUserId = o.optString("user_id", u);
                                        homeserver = hs;
                                        SecureStore.put(MainActivity.this, PREF_SERVER, homeserver);
                                        SecureStore.put(MainActivity.this, PREF_TOKEN, token);
                                        SecureStore.put(MainActivity.this, PREF_USER, myUserId);
                                        if (token.isEmpty()) {
                                            error.setText("Homeserver returned no access token.");
                                            error.setVisibility(View.VISIBLE);
                                            return;
                                        }
                                        renderChats();
                                        updateAboutAccount();
                                    } catch (Throwable t) {
                                        error.setText("Unexpected response from homeserver.");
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
        chatsHost.addView(card);

        LinearLayout alt = Ui.card(c);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(c, 12);
        alt.setLayoutParams(alp);
        alt.addView(Ui.text(c, "Use Element Web instead", 16, UiTheme.c.onSurface, true));
        TextView altb = Ui.text(c, "If your account only uses single sign-on, sign in with the Element web client at chat.acreetionos.org, then come back with your password or an app password.", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams altpl = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        altpl.topMargin = Ui.dp(c, 4);
        alt.addView(altb, altpl);
        TextView open = Ui.textButton(c, "Open chat.acreetionos.org", UiTheme.c.primary);
        open.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl("https://chat.acreetionos.org/"); }
        });
        alt.addView(open);
        chatsHost.addView(alt);
    }

    // ---------- Room view ----------

    private void openRoom(String roomId, String roomName) {
        currentRoomId = roomId;
        currentRoomName = roomName;
        inRoom = true;
        topTitle.setText(roomName);
        topSubtitle.setText(homeserver.replace("https://", "") + " \u00b7 native timeline");
        loadRoom(false);
    }

    private void loadRoom(boolean keepInput) {
        Context c = this;
        chatsHost.removeAllViews();
        LinearLayout loading = Ui.card(c);
        loading.addView(Ui.text(c, "Loading messages\u2026", 15, UiTheme.c.onSurfaceVariant, false));
        chatsHost.addView(loading);
        final String rid = currentRoomId;
        new Thread(new Runnable() {
            @Override public void run() {
                final ApiResult r = request("GET", homeserver + "/_matrix/client/v3/rooms/" + URLEncoder.encode(rid) + "/messages?dir=b&limit=60", null);
                final List<Msg> msgs = new ArrayList<>();
                if (r.error == null) {
                    try {
                        JSONObject o = new JSONObject(r.body);
                        JSONArray chunk = o.optJSONArray("chunk");
                        if (chunk != null) {
                            for (int i = chunk.length() - 1; i >= 0; i--) {
                                JSONObject ev = chunk.optJSONObject(i);
                                if (ev == null) continue;
                                String type = ev.optString("type");
                                long ts = ev.optLong("origin_server_ts", 0);
                                String sender = ev.optString("sender", "");
                                if ("m.room.message".equals(type)) {
                                    JSONObject con = ev.optJSONObject("content");
                                    String body = con == null ? "" : con.optString("body", "");
                                    if (body.isEmpty()) continue;
                                    Msg m = new Msg();
                                    m.sender = sender;
                                    m.body = body;
                                    m.ts = ts;
                                    m.own = sender.equals(myUserId);
                                    m.time = formatTime(ts);
                                    msgs.add(m);
                                } else if ("m.room.encrypted".equals(type)) {
                                    Msg m = new Msg();
                                    m.sender = sender;
                                    m.encrypted = true;
                                    m.body = "Encrypted message \u2014 this native client cannot decrypt E2EE rooms yet.";
                                    m.ts = ts;
                                    m.own = sender.equals(myUserId);
                                    m.time = formatTime(ts);
                                    msgs.add(m);
                                }
                            }
                        }
                    } catch (Throwable ignored) {}
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        showRoom(r, msgs);
                    }
                });
            }
        }).start();
    }

    private void showRoom(ApiResult r, List<Msg> msgs) {
        Context c = this;
        chatsHost.removeAllViews();
        LinearLayout header = new LinearLayout(c);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton back = Ui.iconButton(c, R.drawable.ic_back, UiTheme.c.onSurface, 40, "Back to rooms", new View.OnClickListener() {
            @Override public void onClick(View v) {
                inRoom = false;
                currentRoomId = null;
                renderChats();
            }
        });
        header.addView(back);
        TextView title = Ui.text(c, currentRoomName == null ? "Room" : currentRoomName, 17, UiTheme.c.onSurface, true);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);
        ImageButton refresh = Ui.iconButton(c, R.drawable.ic_refresh, UiTheme.c.primary, 40, "Refresh messages", new View.OnClickListener() {
            @Override public void onClick(View v) { loadRoom(true); }
        });
        header.addView(refresh);
        chatsHost.addView(header);

        if (r.error != null) {
            LinearLayout card = Ui.card(c);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            clp.topMargin = Ui.dp(c, 10);
            card.setLayoutParams(clp);
            card.addView(Ui.text(c, "Could not load messages", 16, UiTheme.c.onSurface, true));
            TextView err = Ui.text(c, r.error, 13, UiTheme.c.onSurfaceVariant, false);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            elp.topMargin = Ui.dp(c, 6);
            card.addView(err, elp);
            chatsHost.addView(card);
        } else if (msgs.isEmpty()) {
            LinearLayout card = Ui.card(c);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            clp.topMargin = Ui.dp(c, 10);
            card.setLayoutParams(clp);
            card.addView(Ui.text(c, "No messages yet in this room.", 14, UiTheme.c.onSurfaceVariant, false));
            chatsHost.addView(card);
        } else {
            LinearLayout list = new LinearLayout(c);
            list.setOrientation(LinearLayout.VERTICAL);
            for (int i = 0; i < msgs.size(); i++) {
                Msg m = msgs.get(i);
                LinearLayout wrap = new LinearLayout(c);
                wrap.setOrientation(LinearLayout.VERTICAL);
                wrap.setGravity(m.own ? Gravity.END : Gravity.START);
                LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                wlp.topMargin = Ui.dp(c, 8);
                wrap.setLayoutParams(wlp);
                if (!m.own) {
                    TextView snd = Ui.text(c, displayName(m.sender), 11, UiTheme.c.primary, true);
                    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                    slp.leftMargin = Ui.dp(c, 4);
                    wrap.addView(snd, slp);
                }
                LinearLayout bubble = new LinearLayout(c);
                bubble.setOrientation(LinearLayout.VERTICAL);
                int bg = m.own ? UiTheme.c.primaryContainer : UiTheme.c.containerHigh;
                bubble.setBackground(Ui.rounded(bg, 16, c));
                bubble.setPadding(Ui.dp(c, 12), Ui.dp(c, 9), Ui.dp(c, 12), Ui.dp(c, 7));
                int maxW = (int) (getResources().getDisplayMetrics().widthPixels * 0.78f);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                blp.topMargin = Ui.dp(c, 2);
                bubble.setLayoutParams(blp);
                TextView body = Ui.text(c, m.body, 14, m.own ? UiTheme.c.onPrimaryContainer : UiTheme.c.onSurface, false);
                body.setMaxWidth(maxW);
                if (m.encrypted) body.setTypeface(Typeface.create("sans-serif-italic", Typeface.NORMAL));
                bubble.addView(body);
                TextView meta = Ui.text(c, m.time, 10, UiTheme.c.onSurfaceVariant, false);
                meta.setGravity(Gravity.END);
                LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                mlp.topMargin = Ui.dp(c, 2);
                bubble.addView(meta, mlp);
                wrap.addView(bubble);
                list.addView(wrap);
            }
            chatsHost.addView(list);
        }

        View divider = Ui.divider(c);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.dp(c, 16);
        chatsHost.addView(divider, dlp);

        LinearLayout sendRow = new LinearLayout(c);
        sendRow.setOrientation(LinearLayout.HORIZONTAL);
        sendRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        srlp.topMargin = Ui.dp(c, 10);
        sendRow.setLayoutParams(srlp);
        final EditText input = new EditText(c);
        input.setHint("Message");
        input.setSingleLine(false);
        input.setMaxLines(4);
        input.setTextSize(15);
        input.setTextColor(UiTheme.c.onSurface);
        input.setHintTextColor(UiTheme.c.onSurfaceVariant);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setPadding(Ui.dp(c, 14), Ui.dp(c, 11), Ui.dp(c, 14), Ui.dp(c, 11));
        input.setBackground(Ui.outlined(UiTheme.c.surface, UiTheme.c.outline, 22, 1, c));
        sendRow.addView(input, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        ImageButton send = Ui.iconButton(c, R.drawable.ic_send, UiTheme.c.onPrimary, 48, "Send message", null);
        send.setBackground(Ui.rippleOval(UiTheme.c.primary, 0x33FFFFFF, c));
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(Ui.dp(c, 48), Ui.dp(c, 48));
        sendLp.leftMargin = Ui.dp(c, 8);
        sendRow.addView(send, sendLp);
        chatsHost.addView(sendRow);

        send.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String text = input.getText().toString().trim();
                if (text.isEmpty() || token.isEmpty()) return;
                input.setText("");
                send.setEnabled(false);
                final String rid = currentRoomId;
                final String txn = "acr" + System.currentTimeMillis();
                final String senderString = myUserId;
                final long now = System.currentTimeMillis();
                new Thread(new Runnable() {
                    @Override public void run() {
                        try {
                            JSONObject body = new JSONObject();
                            body.put("msgtype", "m.text");
                            body.put("body", text);
                            final ApiResult r = request("PUT", homeserver + "/_matrix/client/v3/rooms/" + URLEncoder.encode(rid) + "/send/m.room.message/" + txn, body);
                            runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    send.setEnabled(true);
                                    if (r.error != null) {
                                        Toast.makeText(MainActivity.this, "Not sent: " + r.error, Toast.LENGTH_LONG).show();
                                        input.setText(text);
                                    } else {
                                        loadRoom(true);
                                    }
                                }
                            });
                        } catch (Throwable t) {
                            runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    send.setEnabled(true);
                                    Toast.makeText(MainActivity.this, "Could not send message", Toast.LENGTH_SHORT).show();
                                    input.setText(text);
                                }
                            });
                        }
                    }
                }).start();
            }
        });
    }

    private String displayName(String userId) {
        if (userId == null || userId.isEmpty()) return "Unknown";
        if (!userId.startsWith("@")) return userId;
        int colon = userId.indexOf(':');
        return colon > 1 ? userId.substring(1, colon) : userId.substring(1);
    }

    private String formatTime(long ts) {
        if (ts <= 0) return "";
        return new SimpleDateFormat("HH:mm", Locale.US).format(new Date(ts));
    }

    private String formatListTime(long ts) {
        if (ts <= 0) return "";
        long now = System.currentTimeMillis();
        if (Math.abs(now - ts) < 24L * 3600L * 1000L) return new SimpleDateFormat("HH:mm", Locale.US).format(new Date(ts));
        return new SimpleDateFormat("MMM d", Locale.US).format(new Date(ts));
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
        TextView t = Ui.text(c, "Acreetion Chat", 22, UiTheme.c.onSurface, true);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(c, 12);
        hero.addView(t, tlp);
        TextView v = Ui.text(c, "Version 2.0 (2) \u00b7 Native Material 3 app", 13, UiTheme.c.primary, true);
        v.setGravity(Gravity.CENTER);
        hero.addView(v);
        TextView b = Ui.text(c, "A native Material 3 replacement for the old 97 MB GeckoView Acreetion Chat web wrapper. It is a direct Matrix client for Acreetion's own homeserver at matrix.acreetionos.org: sign in, browse joined rooms, read room timelines and send messages. Honest limit: encrypted E2EE rooms are shown as encrypted placeholders -- this client does not decrypt Megolm yet; use Element Web for encrypted rooms. No WebView, no GeckoView, no Google services, no analytics and no ads.", 13, UiTheme.c.onSurfaceVariant, false);
        b.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(c, 12);
        hero.addView(b, blp);
        pad.addView(hero);

        LinearLayout acct = Ui.card(c);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(c, 12);
        acct.setLayoutParams(alp);
        acct.addView(Ui.text(c, "Account", 17, UiTheme.c.onSurface, true));
        aboutAccount = Ui.text(c, "", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams aalp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        aalp.topMargin = Ui.dp(c, 6);
        acct.addView(aboutAccount, aalp);
        final TextView signOut = Ui.tonalButton(c, "Sign out");
        LinearLayout.LayoutParams solp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        solp.topMargin = Ui.dp(c, 12);
        acct.addView(signOut, solp);
        signOut.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (token.isEmpty()) return;
                final String tok = token;
                signOut.setEnabled(false);
                new Thread(new Runnable() {
                    @Override public void run() {
                        try {
                            JSONObject body = new JSONObject();
                            request("POST", homeserver + "/_matrix/client/v3/logout", body);
                        } catch (Throwable ignored) {}
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                signOut.setEnabled(true);
                                signOutLocal();
                                updateAboutAccount();
                                inRoom = false;
                                currentRoomId = null;
                                renderChats();
                                switchTab(0);
                                Toast.makeText(MainActivity.this, "Signed out", Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                }).start();
            }
        });
        TextView web = Ui.textButton(c, "Open Element Web at chat.acreetionos.org", UiTheme.c.primary);
        web.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl("https://chat.acreetionos.org/"); }
        });
        acct.addView(web);
        pad.addView(acct);
        updateAboutAccount();

        LinearLayout appearance = Ui.card(c);
        LinearLayout.LayoutParams aplp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        aplp.topMargin = Ui.dp(c, 12);
        appearance.setLayoutParams(aplp);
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

        LinearLayout source = Ui.card(c);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(c, 12);
        source.setLayoutParams(slp);
        source.addView(Ui.text(c, "Source and privacy", 17, UiTheme.c.onSurface, true));
        TextView src = Ui.textButton(c, "Source code on GitHub", UiTheme.c.primary);
        src.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl("https://github.com/AcreetionOS-Code/acreetionos-code.github.io/tree/main/source/acreetion-chat"); }
        });
        source.addView(src);
        TextView priv = Ui.textButton(c, "Privacy policy", UiTheme.c.primary);
        priv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl("https://acreetionos.org/privacy.html"); }
        });
        source.addView(priv);
        pad.addView(source);
        return scroll;
    }

    private void updateAboutAccount() {
        if (aboutAccount == null) return;
        if (token.isEmpty()) {
            aboutAccount.setText("Not signed in. Sign in from the Chats tab with your Acreetion Matrix account on matrix.acreetionos.org.");
        } else {
            aboutAccount.setText("Signed in as " + myUserId + "\nHomeserver: " + homeserver + "\nAccess token is stored encrypted with Android Keystore.");
        }
    }

    private void signOutLocal() {
        token = "";
        myUserId = "";
        SecureStore.put(this, PREF_TOKEN, "");
        SecureStore.put(this, PREF_USER, "");
        inRoom = false;
        currentRoomId = null;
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
