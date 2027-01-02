package org.acreetionos.mobile.music;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup.LayoutParams;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

/** Acreetion Music 2.0: native Material 3 Subsonic/OpenSubsonic client for Acreetion's Navidrome. */
public final class MainActivity extends Activity {
    private static final String PREF_SERVER = "music_server";
    private static final String PREF_USER = "music_user";
    private static final String PREF_PASS = "music_pass";

    private LinearLayout root, bottomNav;
    private TextView topTitle, topSubtitle;
    private FrameLayout content;
    private final View[] tabs = new View[3];
    private final FrameLayout[] navPills = new FrameLayout[3];
    private final ImageView[] navIcons = new ImageView[3];
    private final TextView[] navLabels = new TextView[3];
    private final String[] tabNames = {"Home", "Albums", "About"};
    private final int[] tabIcons = {R.drawable.ic_home, R.drawable.ic_music, R.drawable.ic_about};
    private final String[] subtitles = {"Recently added and frequent albums", "Your whole music library", "About this app"};

    private LinearLayout homeHost, albumsHost;
    private TextView aboutAccount;
    private boolean homeLoaded = false;
    private boolean albumsLoaded = false;
    private boolean inAlbum = false;
    private String server = "";
    private String user = "";
    private String password = "";
    private boolean loggedIn = false;
    private List<Album> allAlbums = new ArrayList<>();
    private List<Album> recentAlbums = new ArrayList<>();
    private List<Album> frequentAlbums = new ArrayList<>();

    // Player
    private LinearLayout playerBar;
    private TextView playerTitle, playerArtist, playerTime;
    private ImageButton playPause;
    private SeekBar seekBar;
    private MediaPlayer player;
    private boolean playing = false;
    private boolean prepared = false;
    private final List<Song> queue = new ArrayList<>();
    private int queueIndex = -1;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable progressTick = new Runnable() {
        @Override public void run() {
            if (player != null && prepared) {
                try {
                    int pos = player.getCurrentPosition();
                    int dur = player.getDuration();
                    if (dur > 0) {
                        seekBar.setMax(dur);
                        seekBar.setProgress(pos);
                        playerTime.setText(formatDuration(pos / 1000) + " / " + formatDuration(dur / 1000));
                    }
                } catch (Throwable ignored) {}
                handler.postDelayed(this, 500);
            }
        }
    };

    private static class Album {
        String id, name, artist, year;
        int songCount;
    }

    private static class Song {
        String id, title, artist, album, albumId;
        int duration, track;
    }

    private static class SubResult {
        JSONObject response;
        String error;
        boolean authError;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        UiTheme.apply(this);
        server = SecureStore.get(this, PREF_SERVER);
        user = SecureStore.get(this, PREF_USER);
        password = SecureStore.get(this, PREF_PASS);
        if (server.isEmpty()) server = "https://music.acreetionos.org";
        loggedIn = !user.isEmpty() && !password.isEmpty();

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UiTheme.c.bg);
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.VERTICAL);
        topBar.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 20), Ui.dp(this, 8));
        topTitle = Ui.text(this, "Acreetion Music", 28, UiTheme.c.onSurface, true);
        topBar.addView(topTitle);
        topSubtitle = Ui.text(this, subtitles[0], 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        stlp.topMargin = Ui.dp(this, 2);
        topBar.addView(topSubtitle, stlp);
        root.addView(topBar, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        tabs[0] = buildHomeTab();
        tabs[1] = buildAlbumsTab();
        tabs[2] = buildAboutTab();
        for (int i = 0; i < 3; i++) {
            content.addView(tabs[i], new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            tabs[i].setVisibility(View.GONE);
        }

        playerBar = buildPlayerBar();
        playerBar.setVisibility(View.GONE);
        root.addView(playerBar, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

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
        renderHome();
        updateAbout();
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
        inAlbum = false;
        for (int i = 0; i < 3; i++) {
            tabs[i].setVisibility(i == tab ? View.VISIBLE : View.GONE);
            boolean sel = i == tab;
            navPills[i].setBackground(sel ? Ui.rounded(UiTheme.c.secondaryContainer, 16, this) : Ui.rounded(Color.TRANSPARENT, 16, this));
            navIcons[i].setColorFilter(sel ? UiTheme.c.onSecondaryContainer : UiTheme.c.onSurfaceVariant);
            navLabels[i].setTextColor(sel ? UiTheme.c.onSurface : UiTheme.c.onSurfaceVariant);
        }
        topTitle.setText(tab == 0 ? "Acreetion Music" : tabNames[tab]);
        topSubtitle.setText(subtitles[tab]);
        if (tab == 0 && !homeLoaded) renderHome();
        if (tab == 1 && !albumsLoaded) renderAlbums();
        if (tab == 2) updateAbout();
    }

    // ---------- Subsonic API ----------

    private String md5(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] b = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private String authQuery(String extra) {
        String salt = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String token = md5(password + salt);
        StringBuilder sb = new StringBuilder();
        sb.append("u=").append(enc(user));
        sb.append("&t=").append(token);
        sb.append("&s=").append(salt);
        sb.append("&v=1.16.1&c=AcreetionMusic&f=json");
        if (extra != null && !extra.isEmpty()) sb.append('&').append(extra);
        return sb.toString();
    }

    private String enc(String s) {
        try { return URLEncoder.encode(s == null ? "" : s, "UTF-8"); } catch (Throwable t) { return ""; }
    }

    private String restBase() {
        String b = server.replaceAll("/+$", "");
        if (b.endsWith("/rest")) return b;
        return b + "/rest";
    }

    private SubResult api(String endpoint, String extra) {
        SubResult res = new SubResult();
        HttpURLConnection conn = null;
        try {
            String url = restBase() + "/" + endpoint + "?" + authQuery(extra);
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(25000);
            conn.setRequestProperty("Accept", "application/json");
            int code = conn.getResponseCode();
            InputStream is = code >= 200 && code < 400 ? conn.getInputStream() : conn.getErrorStream();
            StringBuilder sb = new StringBuilder();
            if (is != null) {
                BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
            }
            if (code < 200 || code >= 400) {
                res.error = "Server returned HTTP " + code;
                return res;
            }
            JSONObject o = new JSONObject(sb.toString());
            JSONObject sr = o.optJSONObject("subsonic-response");
            if (sr == null) {
                res.error = "Unexpected response from server";
                return res;
            }
            if (!"ok".equalsIgnoreCase(sr.optString("status", ""))) {
                JSONObject err = sr.optJSONObject("error");
                int ec = err == null ? -1 : err.optInt("code", -1);
                res.authError = ec == 40 || ec == 41 || ec == 50;
                res.error = err == null ? "Request failed" : err.optString("message", "Request failed");
                return res;
            }
            res.response = sr;
        } catch (Throwable t) {
            res.error = "Network error: " + t.getMessage();
        } finally {
            if (conn != null) conn.disconnect();
        }
        return res;
    }

    private List<Album> parseAlbums(SubResult r) {
        List<Album> list = new ArrayList<>();
        if (r.error != null || r.response == null) return list;
        try {
            JSONObject al = r.response.optJSONObject("albumList2");
            JSONArray arr = al == null ? null : al.optJSONArray("album");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject a = arr.optJSONObject(i);
                    if (a == null) continue;
                    Album album = new Album();
                    album.id = a.optString("id");
                    album.name = a.optString("name", "Untitled album");
                    album.artist = a.optString("artist", "Unknown artist");
                    album.year = a.optString("year", "");
                    album.songCount = a.optInt("songCount", 0);
                    list.add(album);
                }
            }
        } catch (Throwable ignored) {}
        return list;
    }

    // ---------- Home tab ----------

    private View buildHomeTab() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(UiTheme.c.bg);
        scroll.setVerticalScrollBarEnabled(false);
        homeHost = new LinearLayout(this);
        homeHost.setOrientation(LinearLayout.VERTICAL);
        homeHost.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 26));
        scroll.addView(homeHost, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private void renderHome() {
        if (homeHost == null) return;
        Context c = this;
        homeHost.removeAllViews();
        inAlbum = false;
        if (loggedIn) {
            topTitle.setText("Acreetion Music");
            topSubtitle.setText("Streaming from " + server.replace("https://", ""));
            LinearLayout loading = Ui.card(c);
            loading.addView(Ui.text(c, "Loading your music\u2026", 15, UiTheme.c.onSurfaceVariant, false));
            homeHost.addView(loading);
            homeLoaded = true;
            new Thread(new Runnable() {
                @Override public void run() {
                    final SubResult ping = api("ping", null);
                    if (ping.error != null && ping.authError) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                loggedIn = false;
                                SecureStore.put(MainActivity.this, PREF_PASS, "");
                                renderHome();
                                Toast.makeText(MainActivity.this, "Music sign-in failed; please reconnect.", Toast.LENGTH_LONG).show();
                            }
                        });
                        return;
                    }
                    final SubResult recentRes = api("getAlbumList2", "type=recent&size=12");
                    final SubResult frequentRes = api("getAlbumList2", "type=frequent&size=12");
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            recentAlbums = parseAlbums(recentRes);
                            frequentAlbums = parseAlbums(frequentRes);
                            showHome(ping.error);
                        }
                    });
                }
            }).start();
            return;
        }
        renderLogin();
    }

    private void renderLogin() {
        Context c = this;
        homeHost.removeAllViews();
        topTitle.setText("Acreetion Music");
        topSubtitle.setText("Streaming from your own Navidrome");
        LinearLayout hero = Ui.card(c);
        hero.setBackground(Ui.rounded(UiTheme.c.secondaryContainer, 24, c));
        hero.addView(Ui.text(c, "Your music, streaming natively.", 21, UiTheme.c.onSecondaryContainer, true));
        TextView intro = Ui.text(c, "Connect to Acreetion Music \u2014 our own Navidrome server \u2014 over the Subsonic API. Browse albums, open track lists and play directly in the app. No browser engine and no third-party music service.", 13, UiTheme.c.onSecondaryContainer, false);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        ilp.topMargin = Ui.dp(c, 8);
        hero.addView(intro, ilp);
        homeHost.addView(hero);

        LinearLayout card = Ui.card(c);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(c, 12);
        card.setLayoutParams(clp);
        final Ui.MaterialField srv = Ui.field(c, "Music server URL", "https://music.acreetionos.org", server, false);
        final Ui.MaterialField usr = Ui.field(c, "Username", "natalie", "", false);
        final Ui.MaterialField pwd = Ui.field(c, "Password", "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022", "", true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(c, 12);
        card.addView(srv, lp);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp2.topMargin = Ui.dp(c, 12);
        card.addView(usr, lp2);
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp3.topMargin = Ui.dp(c, 12);
        card.addView(pwd, lp3);
        final TextView error = Ui.text(c, "", 13, UiTheme.c.error, true);
        error.setVisibility(View.GONE);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        elp.topMargin = Ui.dp(c, 10);
        card.addView(error, elp);
        final TextView connect = Ui.filledButton(c, "Connect");
        LinearLayout.LayoutParams conlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        conlp.topMargin = Ui.dp(c, 14);
        card.addView(connect, conlp);
        connect.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String s = srv.value().replaceAll("/+$", "");
                final String u = usr.value(), p = pwd.value();
                if (s.isEmpty() || u.isEmpty() || p.isEmpty()) {
                    error.setText("Enter the server URL, username and password.");
                    error.setVisibility(View.VISIBLE);
                    return;
                }
                if (!s.startsWith("https://") && !s.startsWith("http://")) {
                    error.setText("Server URL must start with https://");
                    error.setVisibility(View.VISIBLE);
                    return;
                }
                connect.setEnabled(false);
                connect.setText("Connecting\u2026");
                error.setVisibility(View.GONE);
                new Thread(new Runnable() {
                    @Override public void run() {
                        String os = server, ou = user, op = password;
                        server = s; user = u; password = p;
                        final SubResult r = api("ping", null);
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                connect.setEnabled(true);
                                connect.setText("Connect");
                                if (r.error != null) {
                                    server = os; user = ou; password = op;
                                    error.setText(r.error);
                                    error.setVisibility(View.VISIBLE);
                                    return;
                                }
                                loggedIn = true;
                                homeLoaded = false;
                                albumsLoaded = false;
                                SecureStore.put(MainActivity.this, PREF_SERVER, server);
                                SecureStore.put(MainActivity.this, PREF_USER, user);
                                SecureStore.put(MainActivity.this, PREF_PASS, password);
                                updateAbout();
                                renderHome();
                            }
                        });
                    }
                }).start();
            }
        });
        homeHost.addView(card);

        LinearLayout help = Ui.card(c);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        hlp.topMargin = Ui.dp(c, 12);
        help.setLayoutParams(hlp);
        help.addView(Ui.text(c, "About your account", 17, UiTheme.c.onSurface, true));
        TextView hb = Ui.text(c, "Use the username and password for your Acreetion Music library (Navidrome). Credentials stay on this phone encrypted with Android Keystore and are sent only to the server you enter. The app talks to the standard Subsonic/OpenSubsonic API under /rest.", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams hblp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        hblp.topMargin = Ui.dp(c, 6);
        help.addView(hb, hblp);
        TextView open = Ui.textButton(c, "Open music.acreetionos.org in browser", UiTheme.c.primary);
        open.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl("https://music.acreetionos.org/"); }
        });
        help.addView(open);
        homeHost.addView(help);
    }

    private void showHome(String error) {
        Context c = this;
        homeHost.removeAllViews();
        if (error != null) {
            LinearLayout card = Ui.card(c);
            card.addView(Ui.text(c, "Could not load your library", 17, UiTheme.c.onSurface, true));
            TextView msg = Ui.text(c, error, 13, UiTheme.c.onSurfaceVariant, false);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            mlp.topMargin = Ui.dp(c, 6);
            card.addView(msg, mlp);
            TextView retry = Ui.tonalButton(c, "Retry");
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            rlp.topMargin = Ui.dp(c, 12);
            card.addView(retry, rlp);
            retry.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { homeLoaded = false; renderHome(); }
            });
            homeHost.addView(card);
            return;
        }
        LinearLayout header = new LinearLayout(c);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView who = Ui.text(c, "Signed in as " + user, 12, UiTheme.c.onSurfaceVariant, false);
        header.addView(who, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        ImageButton refresh = Ui.iconButton(c, R.drawable.ic_refresh, UiTheme.c.primary, 40, "Refresh home", new View.OnClickListener() {
            @Override public void onClick(View v) { homeLoaded = false; renderHome(); }
        });
        header.addView(refresh);
        homeHost.addView(header);

        addAlbumSection("Recently added", recentAlbums, true);
        addAlbumSection("Most played", frequentAlbums, false);
    }

    private void addAlbumSection(String title, List<Album> albums, boolean first) {
        Context c = this;
        TextView h = Ui.text(c, title, 18, UiTheme.c.onSurface, true);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        hlp.topMargin = Ui.dp(c, first ? 8 : 20);
        homeHost.addView(h, hlp);
        if (albums.isEmpty()) {
            TextView none = Ui.text(c, "Nothing here yet.", 13, UiTheme.c.onSurfaceVariant, false);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            nlp.topMargin = Ui.dp(c, 6);
            homeHost.addView(none, nlp);
            return;
        }
        for (int i = 0; i < albums.size(); i++) {
            homeHost.addView(albumCard(albums.get(i), i > 0 ? 8 : 6), new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }
    }

    private View albumCard(final Album album, int topMarginDp) {
        Context c = this;
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(Ui.ripple(Ui.rounded(UiTheme.c.container, 18, c), 0x11000000));
        card.setPadding(Ui.dp(c, 14), Ui.dp(c, 11), Ui.dp(c, 14), Ui.dp(c, 11));
        card.setClickable(true);
        card.setFocusable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(c, topMarginDp);
        card.setLayoutParams(lp);
        ImageView icon = Ui.iconView(c, R.drawable.ic_music, UiTheme.c.primary, 28);
        card.addView(icon);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = Ui.dp(c, 12);
        col.setLayoutParams(clp);
        col.addView(Ui.text(c, album.name, 15, UiTheme.c.onSurface, true));
        String meta = album.artist + (album.songCount > 0 ? " \u00b7 " + album.songCount + " songs" : "") + (album.year == null || album.year.isEmpty() ? "" : " \u00b7 " + album.year);
        col.addView(Ui.text(c, meta, 12, UiTheme.c.onSurfaceVariant, false));
        card.addView(col);
        card.addView(Ui.iconView(c, R.drawable.ic_chevron, UiTheme.c.onSurfaceVariant, 20));
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openAlbum(album); }
        });
        return card;
    }

    // ---------- Albums tab ----------

    private View buildAlbumsTab() {
        Context c = this;
        LinearLayout wrap = new LinearLayout(c);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setBackgroundColor(UiTheme.c.bg);
        ScrollView scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(UiTheme.c.bg);
        scroll.setVerticalScrollBarEnabled(false);
        albumsHost = new LinearLayout(c);
        albumsHost.setOrientation(LinearLayout.VERTICAL);
        albumsHost.setPadding(Ui.dp(c, 16), Ui.dp(c, 4), Ui.dp(c, 16), Ui.dp(c, 26));
        scroll.addView(albumsHost, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        wrap.addView(scroll, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        return wrap;
    }

    private void renderAlbums() {
        if (albumsHost == null) return;
        Context c = this;
        albumsHost.removeAllViews();
        inAlbum = false;
        if (!loggedIn) {
            LinearLayout card = Ui.card(c);
            card.addView(Ui.text(c, "Not connected", 17, UiTheme.c.onSurface, true));
            TextView hint = Ui.text(c, "Connect to Acreetion Music from the Home tab to browse your albums.", 13, UiTheme.c.onSurfaceVariant, false);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            hlp.topMargin = Ui.dp(c, 6);
            card.addView(hint, hlp);
            TextView go = Ui.tonalButton(c, "Go to Home");
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            glp.topMargin = Ui.dp(c, 12);
            card.addView(go, glp);
            go.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { switchTab(0); }
            });
            albumsHost.addView(card);
            return;
        }
        if (allAlbums.isEmpty()) {
            LinearLayout loading = Ui.card(c);
            loading.addView(Ui.text(c, "Loading albums\u2026", 15, UiTheme.c.onSurfaceVariant, false));
            albumsHost.addView(loading);
            albumsLoaded = true;
            new Thread(new Runnable() {
                @Override public void run() {
                    final SubResult r = api("getAlbumList2", "type=alphabeticalByName&size=500&offset=0");
                    final List<Album> list = parseAlbums(r);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            allAlbums = list;
                            albumsLoaded = true;
                            if (inAlbum) return;
                            showAlbumsList("");
                        }
                    });
                }
            }).start();
        } else {
            showAlbumsList("");
        }
    }

    private void showAlbumsList(String filter) {
        Context c = this;
        albumsHost.removeAllViews();
        LinearLayout header = new LinearLayout(c);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView count = Ui.text(c, allAlbums.size() + " albums", 12, UiTheme.c.onSurfaceVariant, false);
        count.setLayoutParams(new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        header.addView(count);
        ImageButton refresh = Ui.iconButton(c, R.drawable.ic_refresh, UiTheme.c.primary, 40, "Refresh albums", new View.OnClickListener() {
            @Override public void onClick(View v) {
                allAlbums = new ArrayList<>();
                albumsLoaded = false;
                renderAlbums();
            }
        });
        header.addView(refresh);
        albumsHost.addView(header);

        final EditText search = new EditText(c);
        search.setHint("Filter albums");
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setTextColor(UiTheme.c.onSurface);
        search.setHintTextColor(UiTheme.c.onSurfaceVariant);
        search.setPadding(Ui.dp(c, 14), Ui.dp(c, 11), Ui.dp(c, 14), Ui.dp(c, 11));
        search.setBackground(Ui.outlined(UiTheme.c.surface, UiTheme.c.outline, 22, 1, c));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(c, 6);
        slp.bottomMargin = Ui.dp(c, 4);
        albumsHost.addView(search, slp);
        final LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        albumsHost.addView(list, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        fillAlbumList(list, filter);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                fillAlbumList(list, s == null ? "" : s.toString());
            }
        });
    }

    private void fillAlbumList(LinearLayout list, String filter) {
        Context c = this;
        list.removeAllViews();
        String q = filter == null ? "" : filter.trim().toLowerCase(Locale.US);
        int shown = 0;
        for (int i = 0; i < allAlbums.size(); i++) {
            Album a = allAlbums.get(i);
            if (!q.isEmpty() && !(a.name + " " + a.artist).toLowerCase(Locale.US).contains(q)) continue;
            list.addView(albumCard(a, shown == 0 ? 6 : 8));
            shown++;
            if (shown >= 300) break;
        }
        if (shown == 0) {
            TextView none = Ui.text(c, "No albums match.", 13, UiTheme.c.onSurfaceVariant, false);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            nlp.topMargin = Ui.dp(c, 12);
            list.addView(none, nlp);
        }
    }

    // ---------- Album detail ----------

    private void openAlbum(Album album) {
        inAlbum = true;
        final Context c = this;
        topTitle.setText(album.name);
        topSubtitle.setText(album.artist);
        albumsHost.removeAllViews();
        LinearLayout loading = Ui.card(c);
        loading.addView(Ui.text(c, "Loading track list\u2026", 15, UiTheme.c.onSurfaceVariant, false));
        albumsHost.addView(loading);
        new Thread(new Runnable() {
            @Override public void run() {
                final SubResult r = api("getAlbum", "id=" + enc(album.id));
                final List<Song> songs = new ArrayList<>();
                if (r.error == null && r.response != null) {
                    try {
                        JSONObject al = r.response.optJSONObject("album");
                        JSONArray arr = al == null ? null : al.optJSONArray("song");
                        if (arr != null) {
                            for (int i = 0; i < arr.length(); i++) {
                                JSONObject s = arr.optJSONObject(i);
                                if (s == null) continue;
                                Song song = new Song();
                                song.id = s.optString("id");
                                song.title = s.optString("title", "Untitled");
                                song.artist = s.optString("artist", album.artist);
                                song.album = s.optString("album", album.name);
                                song.albumId = s.optString("albumId", album.id);
                                song.duration = s.optInt("duration", 0);
                                song.track = s.optInt("track", i + 1);
                                songs.add(song);
                            }
                        }
                    } catch (Throwable ignored) {}
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() { showAlbum(r.error, album, songs); }
                });
            }
        }).start();
    }

    private void showAlbum(String error, final Album album, final List<Song> songs) {
        Context c = this;
        albumsHost.removeAllViews();
        LinearLayout header = new LinearLayout(c);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton back = Ui.iconButton(c, R.drawable.ic_back, UiTheme.c.onSurface, 40, "Back to albums", new View.OnClickListener() {
            @Override public void onClick(View v) {
                inAlbum = false;
                topTitle.setText("Albums");
                topSubtitle.setText(subtitles[1]);
                if (allAlbums.isEmpty()) renderAlbums(); else showAlbumsList("");
            }
        });
        header.addView(back);
        TextView title = Ui.text(c, album.name, 17, UiTheme.c.onSurface, true);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);
        albumsHost.addView(header);

        if (error != null) {
            LinearLayout card = Ui.card(c);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            clp.topMargin = Ui.dp(c, 10);
            card.setLayoutParams(clp);
            card.addView(Ui.text(c, "Could not load this album", 16, UiTheme.c.onSurface, true));
            TextView msg = Ui.text(c, error, 13, UiTheme.c.onSurfaceVariant, false);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            mlp.topMargin = Ui.dp(c, 6);
            card.addView(msg, mlp);
            albumsHost.addView(card);
            return;
        }
        LinearLayout info = Ui.card(c);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        ilp.topMargin = Ui.dp(c, 10);
        info.setLayoutParams(ilp);
        info.addView(Ui.text(c, album.name, 19, UiTheme.c.onSurface, true));
        String meta = album.artist + (album.year == null || album.year.isEmpty() ? "" : " \u00b7 " + album.year) + (songs.isEmpty() ? "" : " \u00b7 " + songs.size() + " tracks");
        TextView mv = Ui.text(c, meta, 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        mlp.topMargin = Ui.dp(c, 4);
        info.addView(mv, mlp);
        if (!songs.isEmpty()) {
            TextView playAll = Ui.filledButton(c, "Play album");
            LinearLayout.LayoutParams palp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            palp.topMargin = Ui.dp(c, 12);
            info.addView(playAll, palp);
            playAll.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { playQueue(songs, 0); }
            });
        }
        albumsHost.addView(info);

        for (int i = 0; i < songs.size(); i++) {
            final int idx = i;
            final Song s = songs.get(i);
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Ui.ripple(Ui.rounded(UiTheme.c.container, 16, c), 0x11000000));
            row.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10));
            row.setClickable(true);
            row.setFocusable(true);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            rlp.topMargin = Ui.dp(c, i == 0 ? 10 : 8);
            row.setLayoutParams(rlp);
            TextView track = Ui.text(c, String.format(Locale.US, "%02d", s.track), 12, UiTheme.c.onSurfaceVariant, false);
            track.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(c, 30), LayoutParams.WRAP_CONTENT));
            row.addView(track);
            LinearLayout col = new LinearLayout(c);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setLayoutParams(new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            col.addView(Ui.text(c, s.title, 15, UiTheme.c.onSurface, false));
            col.addView(Ui.text(c, s.artist, 12, UiTheme.c.onSurfaceVariant, false));
            row.addView(col);
            row.addView(Ui.text(c, formatDuration(s.duration), 12, UiTheme.c.onSurfaceVariant, false));
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { playQueue(songs, idx); }
            });
            albumsHost.addView(row);
        }
    }

    // ---------- Player ----------

    private LinearLayout buildPlayerBar() {
        Context c = this;
        LinearLayout bar = new LinearLayout(c);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackground(Ui.rounded(UiTheme.c.containerHigh, 0, c));
        bar.setPadding(Ui.dp(c, 16), Ui.dp(c, 10), Ui.dp(c, 16), Ui.dp(c, 10));
        LinearLayout top = new LinearLayout(c);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout info = new LinearLayout(c);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setLayoutParams(new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        playerTitle = Ui.text(c, "", 14, UiTheme.c.onSurface, true);
        playerArtist = Ui.text(c, "", 12, UiTheme.c.onSurfaceVariant, false);
        info.addView(playerTitle);
        info.addView(playerArtist);
        top.addView(info);
        ImageButton prev = Ui.iconButton(c, R.drawable.ic_prev, UiTheme.c.onSurface, 40, "Previous track", new View.OnClickListener() {
            @Override public void onClick(View v) { previousTrack(); }
        });
        top.addView(prev);
        playPause = Ui.iconButton(c, R.drawable.ic_play, UiTheme.c.onPrimary, 44, "Play or pause", new View.OnClickListener() {
            @Override public void onClick(View v) { togglePlay(); }
        });
        playPause.setBackground(Ui.rippleOval(UiTheme.c.primary, 0x33FFFFFF, c));
        top.addView(playPause);
        ImageButton next = Ui.iconButton(c, R.drawable.ic_next, UiTheme.c.onSurface, 40, "Next track", new View.OnClickListener() {
            @Override public void onClick(View v) { nextTrack(); }
        });
        top.addView(next);
        bar.addView(top);
        seekBar = new SeekBar(c);
        seekBar.setMax(1000);
        seekBar.setProgressTintList(ColorStateList.valueOf(UiTheme.c.primary));
        seekBar.setThumbTintList(ColorStateList.valueOf(UiTheme.c.primary));
        seekBar.setProgressBackgroundTintList(ColorStateList.valueOf(UiTheme.c.outlineVariant));
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {}
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {
                if (player != null && prepared) {
                    try { player.seekTo(sb.getProgress()); } catch (Throwable ignored) {}
                }
            }
        });
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        sblp.topMargin = Ui.dp(c, 4);
        bar.addView(seekBar, sblp);
        playerTime = Ui.text(c, "0:00 / 0:00", 11, UiTheme.c.onSurfaceVariant, false);
        playerTime.setGravity(Gravity.END);
        bar.addView(playerTime);
        return bar;
    }

    private void playQueue(List<Song> songs, int index) {
        queue.clear();
        queue.addAll(songs);
        queueIndex = Math.max(0, Math.min(index, queue.size() - 1));
        if (queue.isEmpty()) return;
        startSong(queueIndex);
    }

    private void startSong(int index) {
        if (index < 0 || index >= queue.size()) return;
        queueIndex = index;
        final Song s = queue.get(index);
        releasePlayer();
        playerBar.setVisibility(View.VISIBLE);
        playerTitle.setText(s.title);
        playerArtist.setText(s.artist);
        playerTime.setText("0:00 / " + formatDuration(s.duration));
        seekBar.setProgress(0);
        playPause.setImageResource(R.drawable.ic_play);
        playing = false;
        prepared = false;
        try {
            String url = restBase() + "/stream?" + authQuery("id=" + enc(s.id));
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            player.setDataSource(url);
            player.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer mp) {
                    prepared = true;
                    if (mp.getDuration() > 0) {
                        seekBar.setMax(mp.getDuration());
                        playerTime.setText("0:00 / " + formatDuration(mp.getDuration() / 1000));
                    }
                    mp.start();
                    playing = true;
                    playPause.setImageResource(R.drawable.ic_pause);
                    handler.removeCallbacks(progressTick);
                    handler.post(progressTick);
                }
            });
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer mp) {
                    playing = false;
                    playPause.setImageResource(R.drawable.ic_play);
                    if (queueIndex + 1 < queue.size()) {
                        startSong(queueIndex + 1);
                    } else {
                        handler.removeCallbacks(progressTick);
                    }
                }
            });
            player.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer mp, int what, int extra) {
                    playing = false;
                    prepared = false;
                    playPause.setImageResource(R.drawable.ic_play);
                    Toast.makeText(MainActivity.this, "Could not play this track.", Toast.LENGTH_SHORT).show();
                    return true;
                }
            });
            player.prepareAsync();
        } catch (Throwable t) {
            Toast.makeText(this, "Could not start playback: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void togglePlay() {
        if (player == null || !prepared) return;
        try {
            if (playing) {
                player.pause();
                playing = false;
                playPause.setImageResource(R.drawable.ic_play);
            } else {
                player.start();
                playing = true;
                playPause.setImageResource(R.drawable.ic_pause);
            }
        } catch (Throwable ignored) {}
    }

    private void nextTrack() {
        if (queue.isEmpty()) return;
        startSong((queueIndex + 1) % queue.size());
    }

    private void previousTrack() {
        if (queue.isEmpty()) return;
        if (player != null && prepared) {
            try {
                if (player.getCurrentPosition() > 3000) {
                    player.seekTo(0);
                    return;
                }
            } catch (Throwable ignored) {}
        }
        startSong((queueIndex - 1 + queue.size()) % queue.size());
    }

    private void releasePlayer() {
        handler.removeCallbacks(progressTick);
        if (player != null) {
            try { player.stop(); } catch (Throwable ignored) {}
            try { player.release(); } catch (Throwable ignored) {}
            player = null;
        }
        playing = false;
        prepared = false;
    }

    private String formatDuration(int sec) {
        if (sec <= 0) return "0:00";
        int m = sec / 60, s = sec % 60;
        if (m >= 60) return String.format(Locale.US, "%d:%02d:%02d", m / 60, m % 60, s);
        return String.format(Locale.US, "%d:%02d", m, s);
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
        TextView t = Ui.text(c, "Acreetion Music", 22, UiTheme.c.onSurface, true);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(c, 12);
        hero.addView(t, tlp);
        TextView v = Ui.text(c, "Version 2.0 (2) \u00b7 Native Material 3 app", 13, UiTheme.c.primary, true);
        v.setGravity(Gravity.CENTER);
        hero.addView(v);
        TextView b = Ui.text(c, "A native Material 3 replacement for the old 97 MB GeckoView Acreetion Music web wrapper. It is a direct Subsonic/OpenSubsonic client for Acreetion's own Navidrome server: connect with your music account, browse recently added and most played albums, search your album list and play tracks with native streaming controls. Honest limits: playback runs inside the app with no background service or notification controls; there is no download/offline cache, no playlist editing, no equaliser and no video. No WebView, no GeckoView, no Google services, no analytics and no ads. Credentials are stored encrypted with Android Keystore and sent only to the server you enter.", 13, UiTheme.c.onSurfaceVariant, false);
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
        final TextView signOut = Ui.tonalButton(c, "Disconnect and clear saved credentials");
        LinearLayout.LayoutParams solp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        solp.topMargin = Ui.dp(c, 12);
        acct.addView(signOut, solp);
        signOut.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                releasePlayer();
                playerBar.setVisibility(View.GONE);
                queue.clear(); queueIndex = -1;
                SecureStore.put(MainActivity.this, PREF_PASS, "");
                SecureStore.put(MainActivity.this, PREF_USER, "");
                password = ""; user = ""; loggedIn = false;
                allAlbums = new ArrayList<>(); recentAlbums = new ArrayList<>(); frequentAlbums = new ArrayList<>();
                homeLoaded = false; albumsLoaded = false;
                updateAbout();
                renderHome();
                switchTab(0);
                Toast.makeText(MainActivity.this, "Saved credentials cleared", Toast.LENGTH_SHORT).show();
            }
        });
        TextView web = Ui.textButton(c, "Open music.acreetionos.org", UiTheme.c.primary);
        web.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl("https://music.acreetionos.org/"); }
        });
        acct.addView(web);
        pad.addView(acct);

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
            @Override public void onClick(View v) { openUrl("https://github.com/AcreetionOS-Code/acreetionos-code.github.io/tree/main/source/acreetion-music"); }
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

    private void updateAbout() {
        if (aboutAccount == null) return;
        if (loggedIn) {
            aboutAccount.setText("Connected as " + user + " on " + server + "\nPassword is stored encrypted with Android Keystore.");
        } else {
            aboutAccount.setText("Not connected. Connect from the Home tab with your Acreetion Music username and password.");
        }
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

    @Override protected void onDestroy() {
        super.onDestroy();
        releasePlayer();
    }
}
