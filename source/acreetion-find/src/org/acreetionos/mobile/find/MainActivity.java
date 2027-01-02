package org.acreetionos.mobile.find;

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

/** Acreetion Find 2.0: native Material 3 status/information app for the Acreetion Find My pilot. */
public final class MainActivity extends Activity {
    private LinearLayout root, bottomNav;
    private TextView topTitle, topSubtitle;
    private FrameLayout content;
    private final View[] tabs = new View[2];
    private final FrameLayout[] navPills = new FrameLayout[2];
    private final ImageView[] navIcons = new ImageView[2];
    private final TextView[] navLabels = new TextView[2];

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        UiTheme.apply(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UiTheme.c.bg);
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.VERTICAL);
        topBar.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 20), Ui.dp(this, 8));
        topTitle = Ui.text(this, "Find My", 28, UiTheme.c.onSurface, true);
        topBar.addView(topTitle);
        topSubtitle = Ui.text(this, "Private opt-in pilot status", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        stlp.topMargin = Ui.dp(this, 2);
        topBar.addView(topSubtitle, stlp);
        root.addView(topBar, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        tabs[0] = buildStatusTab();
        tabs[1] = buildAboutTab();
        for (int i = 0; i < 2; i++) {
            content.addView(tabs[i], new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            tabs[i].setVisibility(View.GONE);
        }

        bottomNav = new LinearLayout(this);
        bottomNav.setOrientation(LinearLayout.HORIZONTAL);
        bottomNav.setBackgroundColor(UiTheme.c.container);
        bottomNav.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        String[] names = {"Status", "About"};
        int[] icons = {R.drawable.ic_check_circle, R.drawable.ic_about};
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
        topTitle.setText(tab == 0 ? "Find My" : "About");
        topSubtitle.setText(tab == 0 ? "Pilot status and how enrollment works" : "About this app");
    }

    private View buildStatusTab() {
        Context c = this;
        ScrollView scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(UiTheme.c.bg);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout pad = new LinearLayout(c);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 26));
        scroll.addView(pad, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout status = Ui.card(c);
        status.setLayoutParams(cardLp(c));
        status.setBackground(Ui.rounded(UiTheme.c.secondaryContainer, 22, c));
        status.addView(Ui.text(c, "Status: pilot, not yet activated", 20, UiTheme.c.onSecondaryContainer, true));
        TextView nb = Ui.text(c, "No devices are enrolled.", 15, UiTheme.c.onSecondaryContainer, true);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        nlp.topMargin = Ui.dp(c, 6);
        status.addView(nb, nlp);
        TextView sb = Ui.text(c, "Find My is a private, opt-in pilot for Natalie only. It is not a public service.", 13, UiTheme.c.onSecondaryContainer, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(c, 6);
        status.addView(sb, slp);
        pad.addView(status);

        LinearLayout how = Ui.card(c);
        how.setLayoutParams(cardLp(c));
        how.addView(Ui.text(c, "How enrollment works", 17, UiTheme.c.onSurface, true));
        addBullet(c, how, "Enrollment is per-device and opt-in. Nothing is on by default.");
        addBullet(c, how, "Each device runs the free and open source Traccar Client app and is added by its owner, one device at a time.");
        addBullet(c, how, "Location from an enrolled device goes only to find.acreetionos.org (running the open source Traccar server, Apache License 2.0). It is not sent to Traccar, Google, Apple or any third party by this service.");
        addBullet(c, how, "A device that is not enrolled sends nothing here. Turning the client app off or removing the device stops it.");
        TextView traccar = Ui.tonalButton(c, "Traccar Client on F-Droid");
        traccar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl("https://f-droid.org/packages/org.traccar.client/"); }
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(c, 12);
        how.addView(traccar, tlp);
        pad.addView(how);

        LinearLayout act = Ui.card(c);
        act.setLayoutParams(cardLp(c));
        act.addView(Ui.text(c, "Activation", 17, UiTheme.c.onSurface, true));
        TextView ab = Ui.text(c, "The tracking server is installed but deliberately not open for use yet: no administrator account exists, the public Traccar interface is not switched on, and no device can be enrolled until Natalie personally creates the first administrator account. The first registered user on a new Traccar server automatically becomes its administrator, so that step is hers to do first, in person, before the pilot opens.", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(c, 8);
        act.addView(ab, alp);
        TextView site = Ui.textButton(c, "Open find.acreetionos.org", UiTheme.c.primary);
        site.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl("https://find.acreetionos.org/"); }
        });
        act.addView(site);
        pad.addView(act);
        return scroll;
    }

    private void addBullet(Context c, LinearLayout parent, String text) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        rlp.topMargin = Ui.dp(c, 8);
        row.setLayoutParams(rlp);
        TextView dot = Ui.text(c, "\u2022", 15, UiTheme.c.primary, true);
        row.addView(dot, new LinearLayout.LayoutParams(Ui.dp(c, 18), LayoutParams.WRAP_CONTENT));
        TextView body = Ui.text(c, text, 13, UiTheme.c.onSurfaceVariant, false);
        row.addView(body, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        parent.addView(row);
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
        hero.addView(Ui.iconView(c, R.drawable.ic_launcher_fg, UiTheme.c.primary, 52));
        TextView t = Ui.text(c, "Acreetion Find", 22, UiTheme.c.onSurface, true);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(c, 12);
        hero.addView(t, tlp);
        TextView v = Ui.text(c, "Version 2.0 (2) · Native Material 3 app", 13, UiTheme.c.primary, true);
        v.setGravity(Gravity.CENTER);
        hero.addView(v);
        TextView b = Ui.text(c, "A native Material 3 replacement for the old GeckoView Acreetion Find web-wrapper. It shows the real pilot status, enrollment rules and activation state of find.acreetionos.org. Find My is a private pilot and is not active yet; this app itself has no network permission, no WebView, no GeckoView, no Google services, no analytics and no ads.", 13, UiTheme.c.onSurfaceVariant, false);
        b.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(c, 12);
        hero.addView(b, blp);
        pad.addView(hero);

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
                openUrl("https://github.com/AcreetionOS-Code/acreetionos-code.github.io/tree/main/source/acreetion-find");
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
