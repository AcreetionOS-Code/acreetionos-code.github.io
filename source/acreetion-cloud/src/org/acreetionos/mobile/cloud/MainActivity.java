package org.acreetionos.mobile.cloud;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup.LayoutParams;
import android.view.WindowInsets;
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
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import javax.xml.parsers.DocumentBuilderFactory;
import org.json.JSONObject;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** Acreetion Cloud 2.0: native Material 3 Nextcloud WebDAV files + cloud hub app. */
public final class MainActivity extends Activity {
    private static final String PREF_SERVER = "nc_server";
    private static final String PREF_USER = "nc_user";
    private static final String PREF_PASS = "nc_pass";
    private static final String DEFAULT_SERVER = "https://nextcloud.acreetionos.net";
    private static final int REQ_UPLOAD = 4101;

    private LinearLayout root, bottomNav;
    private TextView topTitle, topSubtitle;
    private FrameLayout content;
    private final View[] tabs = new View[3];
    private final FrameLayout[] navPills = new FrameLayout[3];
    private final ImageView[] navIcons = new ImageView[3];
    private final TextView[] navLabels = new TextView[3];
    private final String[] tabNames = {"Files", "Hub", "About"};
    private final int[] tabIcons = {R.drawable.ic_folder, R.drawable.ic_cloud, R.drawable.ic_about};
    private final String[] subtitles = {"Your Nextcloud files, natively", "Acreetion Cloud services", "About this app"};

    private LinearLayout filesHost;
    private LinearLayout statusHost;
    private boolean statusLoaded = false;
    private String server = "";
    private String user = "";
    private String password = "";
    private String currentPath = "";
    private boolean loggedIn = false;

    private static class Entry {
        String name, path, modified;
        boolean dir;
        long size;
    }

    private static class DavResult {
        int code;
        String xml;
        String error;
        boolean authError;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        UiTheme.apply(this);
        server = SecureStore.get(this, PREF_SERVER);
        user = SecureStore.get(this, PREF_USER);
        password = SecureStore.get(this, PREF_PASS);
        if (server.isEmpty()) server = "https://nextcloud.acreetionos.org";
        loggedIn = !user.isEmpty() && !password.isEmpty();

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UiTheme.c.bg);
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.VERTICAL);
        topBar.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 20), Ui.dp(this, 8));
        topTitle = Ui.text(this, "Acreetion Cloud", 28, UiTheme.c.onSurface, true);
        topBar.addView(topTitle);
        topSubtitle = Ui.text(this, subtitles[0], 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        stlp.topMargin = Ui.dp(this, 2);
        topBar.addView(topSubtitle, stlp);
        root.addView(topBar, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        tabs[0] = buildFilesTab();
        tabs[1] = buildHubTab();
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
        renderFiles();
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
        topTitle.setText(tab == 0 ? "Acreetion Cloud" : tabNames[tab]);
        topSubtitle.setText(subtitles[tab]);
        if (tab == 1 && !statusLoaded) loadServerStatus();
    }

    // ---------- WebDAV helpers ----------

    private String authHeader() {
        return "Basic " + Base64.encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
    }

    private String encodePath(String path) {
        if (path == null || path.isEmpty()) return "";
        String[] parts = path.split("/");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty()) continue;
            if (sb.length() > 0) sb.append('/');
            sb.append(Uri.encode(parts[i]));
        }
        return sb.toString();
    }

    private String davUrl(String path) {
        String base = server.replaceAll("/+$", "");
        String userEnc = Uri.encode(user);
        String p = encodePath(path);
        return base + "/remote.php/dav/files/" + userEnc + "/" + (p.isEmpty() ? "" : p + "/");
    }

    private DavResult propfind(String path, boolean depthOne, boolean withBody) {
        DavResult res = new DavResult();
        HttpURLConnection conn = null;
        try {
            String url = davUrl(path);
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("PROPFIND");
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(30000);
            conn.setRequestProperty("Authorization", authHeader());
            conn.setRequestProperty("Depth", depthOne ? "1" : "0");
            conn.setRequestProperty("Accept", "application/xml, text/xml, */*");
            if (withBody) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/xml; charset=utf-8");
                String prop = "<?xml version=\"1.0\" encoding=\"utf-8\"?><d:propfind xmlns:d=\"DAV:\"><d:prop><d:resourcetype/><d:getcontentlength/><d:getlastmodified/></d:prop></d:propfind>";
                OutputStream os = conn.getOutputStream();
                os.write(prop.getBytes(StandardCharsets.UTF_8));
                os.close();
            }
            res.code = conn.getResponseCode();
            if (res.code == 401 || res.code == 403) res.authError = true;
            InputStream is = res.code >= 200 && res.code < 400 ? conn.getInputStream() : conn.getErrorStream();
            StringBuilder sb = new StringBuilder();
            if (is != null) {
                BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
            }
            res.xml = sb.toString();
            if (res.code != 207 && res.code != 200) {
                res.error = res.code == 401 ? "Wrong username or password (or app password required)." : "Nextcloud returned HTTP " + res.code;
            }
        } catch (Throwable t) {
            res.error = "Network error: " + t.getMessage();
        } finally {
            if (conn != null) conn.disconnect();
        }
        return res;
    }

    private List<Entry> parseEntries(String xml, String current) {
        List<Entry> list = new ArrayList<>();
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            Document doc = f.newDocumentBuilder().parse(new java.io.ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
            NodeList responses = doc.getElementsByTagNameNS("DAV:", "response");
            String prefix = "/remote.php/dav/files/" + user;
            String cur = current == null ? "" : current.replaceAll("^/+|/+$", "");
            for (int i = 0; i < responses.getLength(); i++) {
                Element resp = (Element) responses.item(i);
                String href = "";
                NodeList hrefs = resp.getElementsByTagNameNS("DAV:", "href");
                if (hrefs.getLength() > 0) href = hrefs.item(0).getTextContent();
                String decoded;
                try {
                    decoded = Uri.decode(Uri.parse(href).getPath());
                } catch (Throwable t) {
                    decoded = Uri.decode(href);
                }
                String rel = decoded;
                if (rel.startsWith(prefix)) rel = rel.substring(prefix.length());
                rel = rel.replaceAll("^/+|/+$", "");
                if (rel.isEmpty()) continue;
                if (!cur.isEmpty() && rel.equals(cur)) continue;
                if (cur.isEmpty() && rel.contains("/")) continue;
                if (!cur.isEmpty() && !rel.startsWith(cur + "/")) continue;
                String name = rel.substring(rel.lastIndexOf('/') + 1);
                if (name.isEmpty()) continue;
                Entry e = new Entry();
                e.name = name;
                e.path = rel;
                NodeList cols = resp.getElementsByTagNameNS("DAV:", "collection");
                e.dir = cols.getLength() > 0;
                NodeList sizes = resp.getElementsByTagNameNS("DAV:", "getcontentlength");
                if (sizes.getLength() > 0) {
                    try { e.size = Long.parseLong(sizes.item(0).getTextContent().trim()); } catch (Throwable ignored) {}
                }
                NodeList mods = resp.getElementsByTagNameNS("DAV:", "getlastmodified");
                if (mods.getLength() > 0) e.modified = mods.item(0).getTextContent();
                list.add(e);
            }
        } catch (Throwable ignored) {}
        Collections.sort(list, new Comparator<Entry>() {
            @Override public int compare(Entry a, Entry b) {
                if (a.dir != b.dir) return a.dir ? -1 : 1;
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        return list;
    }

    // ---------- Files tab ----------

    private View buildFilesTab() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(UiTheme.c.bg);
        scroll.setVerticalScrollBarEnabled(false);
        filesHost = new LinearLayout(this);
        filesHost.setOrientation(LinearLayout.VERTICAL);
        filesHost.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 26));
        scroll.addView(filesHost, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private void renderFiles() {
        if (filesHost == null) return;
        Context c = this;
        filesHost.removeAllViews();
        if (!loggedIn) {
            renderLogin();
            return;
        }
        topTitle.setText(currentPath.isEmpty() ? "Files" : currentPath.substring(currentPath.lastIndexOf('/') + 1));
        topSubtitle.setText("/" + currentPath);
        LinearLayout loading = Ui.card(c);
        loading.addView(Ui.text(c, "Loading files\u2026", 15, UiTheme.c.onSurfaceVariant, false));
        filesHost.addView(loading);
        final String path = currentPath;
        new Thread(new Runnable() {
            @Override public void run() {
                final DavResult r = propfind(path, true, true);
                final List<Entry> entries = r.error == null ? parseEntries(r.xml, path) : new ArrayList<Entry>();
                runOnUiThread(new Runnable() {
                    @Override public void run() { showFiles(r, entries); }
                });
            }
        }).start();
    }

    private void renderLogin() {
        Context c = this;
        filesHost.removeAllViews();
        topTitle.setText("Acreetion Cloud");
        topSubtitle.setText("Your Nextcloud files, natively");
        LinearLayout hero = Ui.card(c);
        hero.setBackground(Ui.rounded(UiTheme.c.secondaryContainer, 24, c));
        hero.addView(Ui.text(c, "Your files, natively.", 22, UiTheme.c.onSecondaryContainer, true));
        TextView intro = Ui.text(c, "Connect directly to your own Nextcloud on Acreetion's server with WebDAV. Browse folders, download files, upload from your phone. No browser engine and no third-party server.", 13, UiTheme.c.onSecondaryContainer, false);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        ilp.topMargin = Ui.dp(c, 8);
        hero.addView(intro, ilp);
        filesHost.addView(hero);

        LinearLayout card = Ui.card(c);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(c, 12);
        card.setLayoutParams(clp);
        final Ui.MaterialField srv = Ui.field(c, "Nextcloud server URL", "https://nextcloud.acreetionos.org", server, false);
        final Ui.MaterialField usr = Ui.field(c, "Username", "natalie", "", false);
        final Ui.MaterialField pwd = Ui.field(c, "Password or app password", "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022", "", true);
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
                    error.setText("Enter the server URL, username and password or app password.");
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
                        String oldS = server, oldU = user, oldP = password;
                        server = s; user = u; password = p;
                        final DavResult r = propfind("", false, true);
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                connect.setEnabled(true);
                                connect.setText("Connect");
                                if (r.error != null) {
                                    server = oldS; user = oldU; password = oldP;
                                    error.setText(r.error);
                                    error.setVisibility(View.VISIBLE);
                                    return;
                                }
                                loggedIn = true;
                                currentPath = "";
                                SecureStore.put(MainActivity.this, PREF_SERVER, server);
                                SecureStore.put(MainActivity.this, PREF_USER, user);
                                SecureStore.put(MainActivity.this, PREF_PASS, password);
                                renderFiles();
                            }
                        });
                    }
                }).start();
            }
        });
        filesHost.addView(card);

        LinearLayout help = Ui.card(c);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        hlp.topMargin = Ui.dp(c, 12);
        help.setLayoutParams(hlp);
        help.addView(Ui.text(c, "Using an app password", 17, UiTheme.c.onSurface, true));
        TextView hb = Ui.text(c, "Your Nextcloud password works over HTTPS, or create a dedicated app password in Nextcloud under Settings \u2192 Security \u2192 Devices & sessions. Credentials are stored encrypted with Android Keystore on this phone and are sent only to the server you enter.", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams hblp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        hblp.topMargin = Ui.dp(c, 6);
        help.addView(hb, hblp);
        TextView open = Ui.textButton(c, "Open Nextcloud in browser", UiTheme.c.primary);
        open.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl("https://cloud.acreetionos.org/"); }
        });
        help.addView(open);
        filesHost.addView(help);
    }

    private void showFiles(DavResult r, List<Entry> entries) {
        Context c = this;
        filesHost.removeAllViews();
        topTitle.setText(currentPath.isEmpty() ? "Files" : currentPath.substring(currentPath.lastIndexOf('/') + 1));
        topSubtitle.setText("/" + currentPath);
        if (r.error != null) {
            if (r.authError) {
                loggedIn = false;
                SecureStore.put(this, PREF_PASS, "");
                renderLogin();
                Toast.makeText(this, "Nextcloud sign-in failed; please reconnect.", Toast.LENGTH_LONG).show();
                return;
            }
            LinearLayout card = Ui.card(c);
            card.addView(Ui.text(c, "Could not load this folder", 17, UiTheme.c.onSurface, true));
            TextView msg = Ui.text(c, r.error, 13, UiTheme.c.onSurfaceVariant, false);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            mlp.topMargin = Ui.dp(c, 6);
            card.addView(msg, mlp);
            TextView retry = Ui.tonalButton(c, "Retry");
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            rlp.topMargin = Ui.dp(c, 12);
            card.addView(retry, rlp);
            retry.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { renderFiles(); }
            });
            filesHost.addView(card);
            return;
        }
        LinearLayout bar = new LinearLayout(c);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        if (!currentPath.isEmpty()) {
            ImageButton up = Ui.iconButton(c, R.drawable.ic_back, UiTheme.c.onSurface, 40, "Up one folder", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    int idx = currentPath.lastIndexOf('/');
                    currentPath = idx <= 0 ? "" : currentPath.substring(0, idx);
                    renderFiles();
                }
            });
            bar.addView(up);
        }
        TextView pathView = Ui.text(c, "/" + currentPath, 13, UiTheme.c.onSurfaceVariant, false);
        pathView.setLayoutParams(new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        pathView.setPadding(Ui.dp(c, 8), 0, 0, 0);
        bar.addView(pathView);
        ImageButton upload = Ui.iconButton(c, R.drawable.ic_upload, UiTheme.c.primary, 40, "Upload a file", new View.OnClickListener() {
            @Override public void onClick(View v) { pickUpload(); }
        });
        bar.addView(upload);
        ImageButton refresh = Ui.iconButton(c, R.drawable.ic_refresh, UiTheme.c.primary, 40, "Refresh", new View.OnClickListener() {
            @Override public void onClick(View v) { renderFiles(); }
        });
        bar.addView(refresh);
        filesHost.addView(bar);

        if (entries.isEmpty()) {
            LinearLayout empty = Ui.card(c);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            elp.topMargin = Ui.dp(c, 10);
            empty.setLayoutParams(elp);
            empty.addView(Ui.text(c, "This folder is empty", 16, UiTheme.c.onSurface, true));
            TextView hint = Ui.text(c, "Tap the upload button above to add a file from your phone.", 13, UiTheme.c.onSurfaceVariant, false);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            hlp.topMargin = Ui.dp(c, 4);
            empty.addView(hint, hlp);
            filesHost.addView(empty);
            return;
        }
        for (int i = 0; i < entries.size(); i++) {
            final Entry e = entries.get(i);
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Ui.ripple(Ui.rounded(UiTheme.c.container, 16, c), 0x11000000));
            row.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10));
            row.setClickable(true);
            row.setFocusable(true);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            rlp.topMargin = Ui.dp(c, 8);
            row.setLayoutParams(rlp);
            row.addView(Ui.iconView(c, e.dir ? R.drawable.ic_folder : R.drawable.ic_file, e.dir ? UiTheme.c.primary : UiTheme.c.onSurfaceVariant, 26));
            LinearLayout col = new LinearLayout(c);
            col.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
            clp.leftMargin = Ui.dp(c, 12);
            col.setLayoutParams(clp);
            col.addView(Ui.text(c, e.name, 15, UiTheme.c.onSurface, false));
            String meta = e.dir ? "Folder" : humanSize(e.size);
            if (e.modified != null && !e.modified.isEmpty()) meta += " \u00b7 " + shortDate(e.modified);
            col.addView(Ui.text(c, meta, 12, UiTheme.c.onSurfaceVariant, false));
            row.addView(col);
            if (!e.dir) row.addView(Ui.iconView(c, R.drawable.ic_download, UiTheme.c.onSurfaceVariant, 20));
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (e.dir) {
                        currentPath = e.path;
                        renderFiles();
                    } else {
                        downloadFile(e);
                    }
                }
            });
            filesHost.addView(row);
        }
    }

    private void downloadFile(Entry e) {
        try {
            DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            String url = davUrl(e.path).replaceAll("/+$", "");
            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(url));
            req.addRequestHeader("Authorization", authHeader());
            req.setTitle(e.name);
            req.setDescription("Acreetion Cloud download");
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            String sub = "Acreetion Cloud/" + (e.path.contains("/") ? e.path.substring(0, e.path.lastIndexOf('/') + 1) : "");
            req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, sub + e.name);
            dm.enqueue(req);
            Toast.makeText(this, "Download started: " + e.name, Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, "Could not start download: " + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void pickUpload() {
        if (!loggedIn) return;
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQ_UPLOAD);
        } catch (Throwable t) {
            Toast.makeText(this, "No file picker available", Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_UPLOAD || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        String fileName = "upload.bin";
        try {
            Cursor cur = getContentResolver().query(uri, null, null, null, null);
            if (cur != null) {
                if (cur.moveToFirst()) {
                    int idx = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (idx >= 0) fileName = cur.getString(idx);
                }
                cur.close();
            }
        } catch (Throwable ignored) {}
        final String finalName = fileName;
        final String target = (currentPath.isEmpty() ? "" : currentPath + "/") + finalName;
        Toast.makeText(this, "Uploading " + finalName + "\u2026", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override public void run() {
                HttpURLConnection conn = null;
                try {
                    conn = (HttpURLConnection) new URL(davUrl(target).replaceAll("/+$", "")).openConnection();
                    conn.setRequestMethod("PUT");
                    conn.setConnectTimeout(20000);
                    conn.setReadTimeout(60000);
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Authorization", authHeader());
                    conn.setRequestProperty("Content-Type", "application/octet-stream");
                    InputStream in = getContentResolver().openInputStream(uri);
                    OutputStream out = conn.getOutputStream();
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    out.close();
                    in.close();
                    final int code = conn.getResponseCode();
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            Toast.makeText(MainActivity.this, code >= 200 && code < 300 ? "Uploaded " + finalName : "Upload failed (HTTP " + code + ")", Toast.LENGTH_SHORT).show();
                            if (code >= 200 && code < 300) renderFiles();
                        }
                    });
                } catch (Throwable t) {
                    final String errMsg = t.getMessage() == null ? t.toString() : t.getMessage();
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            Toast.makeText(MainActivity.this, "Upload failed: " + errMsg, Toast.LENGTH_LONG).show();
                        }
                    });
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }
        }).start();
    }

    private String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024L * 1024L) return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
    }

    private String shortDate(String raw) {
        try {
            SimpleDateFormat in = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US);
            Date d = in.parse(raw.trim());
            return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(d);
        } catch (Throwable t) {
            return raw.length() > 16 ? raw.substring(0, 16) : raw;
        }
    }

    // ---------- Hub tab ----------

    private View buildHubTab() {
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
        hero.addView(Ui.text(c, "Your cloud, on your side of the internet.", 20, UiTheme.c.onSecondaryContainer, true));
        TextView intro = Ui.text(c, "Acreetion Cloud is the front door to a Nextcloud that Acreetion runs on its own server. One sign-in gets you files, photos, calendar, contacts, notes, tasks, mail and office documents. Free forever, no ads, no tracking.", 13, UiTheme.c.onSecondaryContainer, false);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        ilp.topMargin = Ui.dp(c, 8);
        hero.addView(intro, ilp);
        pad.addView(hero);

        LinearLayout status = Ui.card(c);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(c, 12);
        status.setLayoutParams(slp);
        status.addView(Ui.text(c, "Nextcloud server status", 17, UiTheme.c.onSurface, true));
        statusHost = new LinearLayout(c);
        statusHost.setOrientation(LinearLayout.VERTICAL);
        status.addView(statusHost);
        TextView loading = Ui.text(c, "Checking nextcloud.acreetionos.org\u2026", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        llp.topMargin = Ui.dp(c, 8);
        statusHost.addView(loading, llp);
        TextView refresh = Ui.textButton(c, "Refresh", UiTheme.c.primary);
        refresh.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { statusLoaded = false; loadServerStatus(); }
        });
        status.addView(refresh);
        pad.addView(status);

        LinearLayout services = Ui.card(c);
        LinearLayout.LayoutParams svlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        svlp.topMargin = Ui.dp(c, 12);
        services.setLayoutParams(svlp);
        services.addView(Ui.text(c, "Cloud apps", 17, UiTheme.c.onSurface, true));
        String[][] apps = {
                {"Files", "https://nextcloud.acreetionos.org/apps/files/"},
                {"Photos", "https://nextcloud.acreetionos.org/apps/photos/"},
                {"Calendar", "https://nextcloud.acreetionos.org/apps/calendar/"},
                {"Contacts", "https://nextcloud.acreetionos.org/apps/contacts/"},
                {"Notes", "https://nextcloud.acreetionos.org/apps/notes/"},
                {"Tasks", "https://nextcloud.acreetionos.org/apps/tasks/"},
                {"Mail", "https://nextcloud.acreetionos.org/apps/mail/"},
                {"Office", "https://nextcloud.acreetionos.org/apps/richdocuments/index"}
        };
        for (int i = 0; i < apps.length; i++) {
            final String url = apps[i][1];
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
            TextView t = Ui.text(c, apps[i][0], 15, UiTheme.c.onSurface, false);
            row.addView(t, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            row.addView(Ui.iconView(c, R.drawable.ic_chevron, UiTheme.c.onSurfaceVariant, 20));
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openUrl(url); }
            });
            services.addView(row);
        }
        TextView hub = Ui.textButton(c, "Open cloud.acreetionos.org", UiTheme.c.primary);
        hub.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl("https://cloud.acreetionos.org/"); }
        });
        services.addView(hub);
        pad.addView(services);
        return scroll;
    }

    private void loadServerStatus() {
        if (statusHost == null || statusLoaded) return;
        statusLoaded = true;
        new Thread(new Runnable() {
            @Override public void run() {
                HttpURLConnection conn = null;
                String result = null;
                boolean ok = false;
                String product = "Nextcloud";
                String version = "";
                boolean maintenance = false;
                try {
                    conn = (HttpURLConnection) new URL("https://nextcloud.acreetionos.org/status.php").openConnection();
                    conn.setConnectTimeout(12000);
                    conn.setReadTimeout(15000);
                    if (conn.getResponseCode() == 200) {
                        BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                        StringBuilder sb = new StringBuilder();
                        String line;
                        while ((line = br.readLine()) != null) sb.append(line);
                        br.close();
                        JSONObject o = new JSONObject(sb.toString());
                        ok = true;
                        maintenance = o.optBoolean("maintenance", false);
                        product = o.optString("productname", "Nextcloud");
                        version = o.optString("versionstring", o.optString("version", ""));
                    } else {
                        result = "HTTP " + conn.getResponseCode();
                    }
                } catch (Throwable t) {
                    result = t.getMessage();
                } finally {
                    if (conn != null) conn.disconnect();
                }
                final boolean fok = ok, fm = maintenance;
                final String fprod = product, fver = version, fresult = result;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (statusHost == null) return;
                        statusHost.removeAllViews();
                        if (!fok) {
                            TextView err = Ui.text(MainActivity.this, "Could not reach status.php: " + fresult, 13, UiTheme.c.error, false);
                            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                            lp.topMargin = Ui.dp(MainActivity.this, 8);
                            statusHost.addView(err, lp);
                            return;
                        }
                        addKv(MainActivity.this, statusHost, "Server", "nextcloud.acreetionos.org");
                        addKv(MainActivity.this, statusHost, "Product", fprod + " " + fver);
                        addKv(MainActivity.this, statusHost, "Service", fm ? "Maintenance mode" : "Online");
                    }
                });
            }
        }).start();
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
        row.addView(val, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.4f));
        parent.addView(row);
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
        TextView t = Ui.text(c, "Acreetion Cloud", 22, UiTheme.c.onSurface, true);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(c, 12);
        hero.addView(t, tlp);
        TextView v = Ui.text(c, "Version 2.0 (2) \u00b7 Native Material 3 app", 13, UiTheme.c.primary, true);
        v.setGravity(Gravity.CENTER);
        hero.addView(v);
        TextView b = Ui.text(c, "A native Material 3 replacement for the old 97 MB GeckoView Acreetion Cloud web wrapper: a direct Nextcloud WebDAV file browser with folder navigation, file downloads, uploads from your phone, hub links and a live server status check. No WebView, no GeckoView, no Google services, no analytics and no ads. Credentials are stored encrypted with Android Keystore and sent only to the server you choose.", 13, UiTheme.c.onSurfaceVariant, false);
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
        TextView info = Ui.text(c, loggedIn ? ("Connected as " + user + " on " + server) : "Not connected. Connect from the Files tab with your Nextcloud username and password or app password.", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        ilp.topMargin = Ui.dp(c, 6);
        acct.addView(info, ilp);
        final TextView signOut = Ui.tonalButton(c, "Disconnect and clear saved credentials");
        LinearLayout.LayoutParams solp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        solp.topMargin = Ui.dp(c, 12);
        acct.addView(signOut, solp);
        signOut.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                SecureStore.put(MainActivity.this, PREF_PASS, "");
                SecureStore.put(MainActivity.this, PREF_USER, "");
                password = ""; user = ""; loggedIn = false; currentPath = "";
                info.setText("Not connected. Connect from the Files tab with your Nextcloud username and password or app password.");
                renderFiles();
                Toast.makeText(MainActivity.this, "Saved credentials cleared", Toast.LENGTH_SHORT).show();
            }
        });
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
            @Override public void onClick(View v) { openUrl("https://github.com/AcreetionOS-Code/acreetionos-code.github.io/tree/main/source/acreetion-cloud"); }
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
