package org.acreetionos.mobile.call;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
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
import android.view.ViewGroup;
import android.view.ViewGroup.LayoutParams;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Locale;

/** Acreetion Call 2.0: native Material 3 room-name/link helper for public Jitsi rooms. */
public final class MainActivity extends Activity {
    private static final String JITSI_BASE = "https://jitsi.acreetionos.org/";
    private static final String JITSI_ALIAS = "https://meet.acreetionos.org/";
    private static final String[] ADJ = {"calm", "bright", "quiet", "swift", "green", "golden", "kind", "clear", "brave", "gentle", "silver", "sunny"};
    private static final String[] NOUN = {"river", "meadow", "harbor", "forest", "lantern", "bridge", "garden", "comet", "valley", "island", "signal", "cloud"};

    private LinearLayout root, bottomNav;
    private TextView topTitle, topSubtitle;
    private FrameLayout content;
    private final View[] tabs = new View[2];
    private final LinearLayout[] navItems = new LinearLayout[2];
    private final FrameLayout[] navPills = new FrameLayout[2];
    private final ImageView[] navIcons = new ImageView[2];
    private final TextView[] navLabels = new TextView[2];
    private int currentTab = 0;

    private Ui.MaterialField roomField;
    private TextView linkText;
    private LinearLayout resultCard;
    private String currentLink = "";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        UiTheme.apply(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UiTheme.c.bg);
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.VERTICAL);
        topBar.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 20), Ui.dp(this, 8));
        topTitle = Ui.text(this, "Calls", 28, UiTheme.c.onSurface, true);
        topBar.addView(topTitle);
        topSubtitle = Ui.text(this, "Start or join a video call room", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        stlp.topMargin = Ui.dp(this, 2);
        topBar.addView(topSubtitle, stlp);
        root.addView(topBar, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        tabs[0] = buildCallTab();
        tabs[1] = buildAboutTab();
        for (int i = 0; i < 2; i++) {
            content.addView(tabs[i], new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            tabs[i].setVisibility(View.GONE);
        }

        bottomNav = new LinearLayout(this);
        bottomNav.setOrientation(LinearLayout.HORIZONTAL);
        bottomNav.setBackgroundColor(UiTheme.c.container);
        bottomNav.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        String[] names = {"Call", "About"};
        int[] icons = {R.drawable.ic_followup, R.drawable.ic_about};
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
            navItems[i] = item;
            navPills[i] = pill;
            navIcons[i] = icon;
            navLabels[i] = label;
        }
        root.addView(bottomNav, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        setContentView(root);
        applyInsets();
        switchTab(0);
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
        currentTab = tab;
        for (int i = 0; i < 2; i++) {
            tabs[i].setVisibility(i == tab ? View.VISIBLE : View.GONE);
            boolean sel = i == tab;
            navPills[i].setBackground(sel ? Ui.rounded(UiTheme.c.secondaryContainer, 16, this) : Ui.rounded(Color.TRANSPARENT, 16, this));
            navIcons[i].setColorFilter(sel ? UiTheme.c.onSecondaryContainer : UiTheme.c.onSurfaceVariant);
            navLabels[i].setTextColor(sel ? UiTheme.c.onSurface : UiTheme.c.onSurfaceVariant);
        }
        topTitle.setText(tab == 0 ? "Calls" : "About");
        topSubtitle.setText(tab == 0 ? "Start or join a video call room" : "Where calls run and privacy");
    }

    private View buildCallTab() {
        Context c = this;
        ScrollView scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(UiTheme.c.bg);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout pad = new LinearLayout(c);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 26));
        scroll.addView(pad, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout card = Ui.card(c);
        card.setLayoutParams(cardLp(c));
        card.addView(Ui.text(c, "Start a call.", 24, UiTheme.c.onSurface, true));
        card.addView(Ui.text(c, "Share the link.", 24, UiTheme.c.primary, true));
        TextView body = Ui.text(c, "Pick a room name — or let this app make one up for you — and you get a shareable link. Anyone with the link can join the call from a browser, with no account. Rooms run on Acreetion's own Jitsi server.", 14, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(c, 8);
        card.addView(body, blp);

        roomField = Ui.field(c, "Room name", "e.g. calm-river-4821", "", false);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        rlp.topMargin = Ui.dp(c, 12);
        card.addView(roomField, rlp);
        LinearLayout nameButtons = new LinearLayout(c);
        nameButtons.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams nblp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        nblp.topMargin = Ui.dp(c, 10);
        card.addView(nameButtons, nblp);
        TextView makeUp = Ui.tonalButton(c, "Make one up");
        makeUp.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                roomField.input.setText(randomRoom());
                resultCard.setVisibility(View.GONE);
                currentLink = "";
            }
        });
        nameButtons.addView(makeUp, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        TextView getLink = Ui.filledButton(c, "Get my link");
        LinearLayout.LayoutParams gllp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        gllp.leftMargin = Ui.dp(c, 8);
        nameButtons.addView(getLink, gllp);
        getLink.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { makeLink(); }
        });
        pad.addView(card);

        resultCard = Ui.card(c);
        resultCard.setLayoutParams(cardLp(c));
        resultCard.setVisibility(View.GONE);
        resultCard.addView(Ui.text(c, "Your room link", 17, UiTheme.c.onSurface, true));
        TextView hint = Ui.text(c, "Share it with the people you want on the call:", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        hlp.topMargin = Ui.dp(c, 4);
        resultCard.addView(hint, hlp);
        linkText = Ui.text(c, "", 15, UiTheme.c.primary, true);
        linkText.setTextIsSelectable(true);
        linkText.setBackground(Ui.rounded(UiTheme.c.surface, 12, c));
        linkText.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10));
        LinearLayout.LayoutParams ltlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        ltlp.topMargin = Ui.dp(c, 10);
        resultCard.addView(linkText, ltlp);
        TextView join = Ui.filledButton(c, "Join the call \u2192");
        LinearLayout.LayoutParams jlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        jlp.topMargin = Ui.dp(c, 12);
        resultCard.addView(join, jlp);
        join.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl(currentLink); }
        });
        LinearLayout shareRow = new LinearLayout(c);
        shareRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        srlp.topMargin = Ui.dp(c, 8);
        resultCard.addView(shareRow, srlp);
        TextView copy = Ui.tonalButton(c, "Copy link");
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { copyLink(); }
        });
        shareRow.addView(copy, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        TextView share = Ui.tonalButton(c, "Share link");
        share.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { shareLink(); }
        });
        LinearLayout.LayoutParams shlp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        shlp.leftMargin = Ui.dp(c, 8);
        shareRow.addView(share, shlp);
        pad.addView(resultCard);

        LinearLayout honesty = Ui.card(c);
        honesty.setLayoutParams(cardLp(c));
        honesty.addView(Ui.text(c, "Where the call actually runs", 17, UiTheme.c.onSurface, true));
        TextView hb = Ui.text(c, "Rooms run on Acreetion's own Jitsi server at jitsi.acreetionos.org (also reachable as meet.acreetionos.org), hosted on the Acreetion US server. Calls no longer go to meet.jit.si or Jitsi / 8x8; the server runs the open-source Jitsi stack (Apache 2.0) under Acreetion's control. When you tap Join the call, your browser opens the room on Acreetion's server, with no account needed.\n\nPick a room name that is hard to guess if you want the call to stay between the people you invite: anyone who knows or guesses the room name on Acreetion's server can try to join it.\n\nThis app is plain native code. It sets no cookies, runs no analytics, loads nothing from third-party servers and collects nothing about you. The room-name generator and link builder run entirely on your phone. Nothing leaves your device until you tap Join, Copy or Share.", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams hblp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        hblp.topMargin = Ui.dp(c, 8);
        honesty.addView(hb, hblp);
        TextView site = Ui.textButton(c, "Open meet.acreetionos.org", UiTheme.c.primary);
        site.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl("https://meet.acreetionos.org/"); }
        });
        honesty.addView(site);
        pad.addView(honesty);
        return scroll;
    }

    private View buildAboutTab() {
        Context c = this;
        ScrollView scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(UiTheme.c.bg);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout pad = new LinearLayout(c);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 26));
        scroll.addView(pad, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout hero = Ui.card(c);
        hero.setLayoutParams(cardLp(c));
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(Ui.dp(c, 20), Ui.dp(c, 24), Ui.dp(c, 20), Ui.dp(c, 24));
        hero.addView(Ui.iconView(c, R.drawable.ic_followup, UiTheme.c.primary, 52));
        TextView t = Ui.text(c, "Acreetion Call", 22, UiTheme.c.onSurface, true);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(c, 12);
        hero.addView(t, tlp);
        TextView v = Ui.text(c, "Version 2.1 (3) · Native Material 3 app", 13, UiTheme.c.primary, true);
        v.setGravity(Gravity.CENTER);
        hero.addView(v);
        TextView b = Ui.text(c, "A native replacement for the old GeckoView Acreetion Call web wrapper: room-name generator, link builder, copy/share and browser handoff to Acreetion's own Jitsi instance at jitsi.acreetionos.org. No WebView, no GeckoView, no Google services, no analytics, no ads and no permissions.", 13, UiTheme.c.onSurfaceVariant, false);
        b.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(c, 12);
        hero.addView(b, blp);
        pad.addView(hero);

        LinearLayout free = Ui.card(c);
        free.setLayoutParams(cardLp(c));
        free.addView(Ui.text(c, "Free and honest", 17, UiTheme.c.onSurface, true));
        TextView fb = Ui.text(c, "Acreetion Call is free, and rooms on Acreetion's own Jitsi server are free to use. Acreetion takes no money for this — no paid tier, no tip jar, no sponsors, no ads — and your data is never sold. Calls now run on Acreetion's own Jitsi server at jitsi.acreetionos.org (meet.acreetionos.org), on the Acreetion US server — not on meet.jit.si or Jitsi / 8x8.", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams fblp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        fblp.topMargin = Ui.dp(c, 8);
        free.addView(fb, fblp);
        pad.addView(free);

        LinearLayout appearance = Ui.card(c);
        appearance.setLayoutParams(cardLp(c));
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
        source.setLayoutParams(cardLp(c));
        source.addView(Ui.text(c, "Source", 17, UiTheme.c.onSurface, true));
        TextView src = Ui.textButton(c, "Source code on GitHub", UiTheme.c.primary);
        src.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                openUrl("https://github.com/AcreetionOS-Code/acreetionos-code.github.io/tree/main/source/acreetion-call");
            }
        });
        source.addView(src);
        pad.addView(source);
        return scroll;
    }

    private LinearLayout.LayoutParams cardLp(Context c) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dp(c, 16), Ui.dp(c, 6), Ui.dp(c, 16), Ui.dp(c, 6));
        return lp;
    }

    private String randomRoom() {
        int a = (int) (Math.random() * ADJ.length);
        int n = (int) (Math.random() * NOUN.length);
        int num = 1000 + (int) (Math.random() * 9000);
        return ADJ[a] + "-" + NOUN[n] + "-" + num;
    }

    private void makeLink() {
        String raw = roomField.value();
        raw = raw.trim();
        if (raw.startsWith(JITSI_BASE)) raw = raw.substring(JITSI_BASE.length());
        else if (raw.startsWith(JITSI_ALIAS)) raw = raw.substring(JITSI_ALIAS.length());
        if (raw.startsWith("meet.jit.si/")) raw = raw.substring("meet.jit.si/".length());
        raw = raw.replaceAll("\\s+", "-").replaceAll("[^A-Za-z0-9_-]", "");
        if (raw.length() < 3) {
            roomField.setErrorText("Enter a room name of at least 3 letters/digits");
            return;
        }
        if (raw.length() > 80) raw = raw.substring(0, 80);
        roomField.input.setText(raw);
        currentLink = JITSI_BASE + raw;
        linkText.setText(currentLink);
        resultCard.setVisibility(View.VISIBLE);
    }

    private void copyLink() {
        if (currentLink.isEmpty()) return;
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("Acreetion Call link", currentLink));
            Toast.makeText(this, "Link copied", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, "Could not copy link", Toast.LENGTH_SHORT).show();
        }
    }

    private void shareLink() {
        if (currentLink.isEmpty()) return;
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, currentLink);
            startActivity(Intent.createChooser(send, "Share call link"));
        } catch (Throwable t) {
            Toast.makeText(this, "No app available to share with", Toast.LENGTH_SHORT).show();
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
}
