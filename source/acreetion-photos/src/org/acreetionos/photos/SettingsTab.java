package org.acreetionos.photos;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup.LayoutParams;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
/** Settings tab: Immich account, device permission, Material You appearance and about. */
public final class SettingsTab extends ScrollView {
    private final MainActivity host;
    private final ImmichClient client;
    private final SharedPreferences prefs;

    private TextView accountBadge;
    private TextView accountBody;
    private Ui.MaterialField serverField;
    private Ui.MaterialField keyField;
    private TextView saveButton;
    private TextView disconnectButton;
    private TextView openServerButton;
    private boolean saving = false;

    private TextView deviceBadge;
    private TextView deviceBody;
    private TextView permissionButton;

    private TextView chipSystem, chipLight, chipDark;
    private Switch dynamicSwitch;

    public SettingsTab(MainActivity a) {
        super(a);
        this.host = a;
        this.client = new ImmichClient(a);
        this.prefs = UiTheme.settings(a);
        setFillViewport(true);
        setBackgroundColor(UiTheme.c.bg);
        setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 28));

        buildAccountCard(a, content);
        buildDeviceCard(a, content);
        buildAppearanceCard(a, content);
        buildAboutCard(a, content);

        addView(content, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private void addCard(Context c, LinearLayout parent, LinearLayout card) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dp(c, 16), Ui.dp(c, 6), Ui.dp(c, 16), Ui.dp(c, 6));
        card.setLayoutParams(lp);
        parent.addView(card);
    }

    private TextView cardTitle(Context c, String s) {
        TextView t = Ui.text(c, s, 17, UiTheme.c.onSurface, true);
        return t;
    }

    private TextView badge(Context c, String s) {
        TextView t = Ui.text(c, s, 12, UiTheme.c.onPrimaryContainer, true);
        t.setBackground(Ui.rounded(UiTheme.c.primaryContainer, 12, c));
        t.setPadding(Ui.dp(c, 10), Ui.dp(c, 4), Ui.dp(c, 10), Ui.dp(c, 4));
        return t;
    }

    private void buildAccountCard(Context c, LinearLayout parent) {
        LinearLayout card = Ui.card(c);
        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.iconView(c, R.drawable.ic_cloud, UiTheme.c.primary, 26));
        TextView title = cardTitle(c, "Immich account");
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Ui.dp(c, 8);
        head.addView(title, tlp);
        accountBadge = badge(c, "Not connected");
        head.addView(accountBadge);
        card.addView(head);

        accountBody = Ui.text(c, "", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(c, 8);
        card.addView(accountBody, blp);

        serverField = Ui.field(c, "Server address", "https://photos.example.com", "", false);
        serverField.input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(c, 10);
        card.addView(serverField, slp);

        keyField = Ui.field(c, "API key", "Paste an API key from Immich", "", true);
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        klp.topMargin = Ui.dp(c, 10);
        card.addView(keyField, klp);

        saveButton = Ui.filledButton(c, "Connect");
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        sblp.topMargin = Ui.dp(c, 12);
        card.addView(saveButton, sblp);
        saveButton.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { saveAccount(); }
        });

        LinearLayout links = new LinearLayout(c);
        links.setOrientation(LinearLayout.HORIZONTAL);
        links.setGravity(Gravity.CENTER_VERTICAL);
        disconnectButton = Ui.textButton(c, "Disconnect", UiTheme.c.error);
        openServerButton = Ui.textButton(c, "Open server", UiTheme.c.primary);
        links.addView(disconnectButton);
        links.addView(openServerButton);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        llp.topMargin = Ui.dp(c, 4);
        card.addView(links, llp);
        disconnectButton.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                client.disconnect();
                refresh();
                Toast.makeText(getContext(), "Disconnected from Immich", Toast.LENGTH_SHORT).show();
                host.onCloudCredentialsChanged();
            }
        });
        openServerButton.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                if (!client.isConnected()) return;
                try {
                    getContext().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(client.server())));
                } catch (Throwable t) {
                    Toast.makeText(getContext(), "No browser available", Toast.LENGTH_SHORT).show();
                }
            }
        });

        addCard(c, parent, card);
    }

    private void saveAccount() {
        if (saving) return;
        final String server = serverField.value();
        String key = keyField.value();
        if (server.isEmpty()) {
            Toast.makeText(getContext(), "Enter your Immich server address", Toast.LENGTH_SHORT).show();
            return;
        }
        if (key.isEmpty() && client.isConnected()) {
            if (ImmichClient.normalizeServer(server).equals(ImmichClient.normalizeServer(client.server()))) {
                refresh();
                Toast.makeText(getContext(), "Already connected to this server", Toast.LENGTH_SHORT).show();
                return;
            }
            Toast.makeText(getContext(), "Enter the API key for the new server", Toast.LENGTH_SHORT).show();
            return;
        }
        if (key.isEmpty()) {
            Toast.makeText(getContext(), "Paste an Immich API key", Toast.LENGTH_SHORT).show();
            return;
        }
        final String enteredKey = key;
        saving = true;
        saveButton.setEnabled(false);
        saveButton.setText("Connecting\u2026");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    ImmichClient.verify(server, enteredKey);
                    client.save(server, enteredKey);
                    host.runOnUiThread(new Runnable() {
                        @Override public void run() {
                            saving = false;
                            saveButton.setEnabled(true);
                            saveButton.setText("Save changes");
                            keyField.input.setText("");
                            refresh();
                            Toast.makeText(getContext(), "Immich connected", Toast.LENGTH_SHORT).show();
                            host.onCloudCredentialsChanged();
                        }
                    });
                } catch (final Throwable t) {
                    host.runOnUiThread(new Runnable() {
                        @Override public void run() {
                            saving = false;
                            saveButton.setEnabled(true);
                            saveButton.setText(client.isConnected() ? "Save changes" : "Connect");
                            Toast.makeText(getContext(), t.getMessage() == null ? "Could not connect" : t.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        }).start();
    }

    private void buildDeviceCard(Context c, LinearLayout parent) {
        LinearLayout card = Ui.card(c);
        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.iconView(c, R.drawable.ic_photo, UiTheme.c.primary, 26));
        TextView title = cardTitle(c, "Device library");
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Ui.dp(c, 8);
        head.addView(title, tlp);
        deviceBadge = badge(c, "Not granted");
        head.addView(deviceBadge);
        card.addView(head);
        deviceBody = Ui.text(c, "", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(c, 8);
        card.addView(deviceBody, blp);
        permissionButton = Ui.tonalButton(c, "Allow access");
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        pblp.topMargin = Ui.dp(c, 12);
        card.addView(permissionButton, pblp);
        permissionButton.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { onPermissionButton(); }
        });
        addCard(c, parent, card);
    }

    private void onPermissionButton() {
        Context c = getContext();
        if (MediaStoreLoader.hasAnyPermission(c) && !MediaStoreLoader.isPartial(c)) {
            try {
                Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + c.getPackageName()));
                c.startActivity(i);
            } catch (Throwable t) {
                Toast.makeText(c, "Open Android Settings to manage Photos permissions", Toast.LENGTH_LONG).show();
            }
        } else {
            host.requestMediaPermission();
        }
    }

    private void buildAppearanceCard(Context c, LinearLayout parent) {
        LinearLayout card = Ui.card(c);
        card.addView(cardTitle(c, "Appearance"));

        TextView themeLabel = Ui.text(c, "Theme", 13, UiTheme.c.onSurfaceVariant, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(c, 12);
        card.addView(themeLabel, tlp);

        LinearLayout chips = new LinearLayout(c);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(c, 8);
        chips.setLayoutParams(clp);
        chipSystem = Ui.chip(c, "System", false);
        chipLight = Ui.chip(c, "Light", false);
        chipDark = Ui.chip(c, "Dark", false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Ui.dp(c, 8);
        chips.addView(chipSystem, lp);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp2.rightMargin = Ui.dp(c, 8);
        chips.addView(chipLight, lp2);
        chips.addView(chipDark, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        chipSystem.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { setThemeMode(0); }
        });
        chipLight.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { setThemeMode(1); }
        });
        chipDark.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { setThemeMode(2); }
        });
        card.addView(chips);

        LinearLayout dynRow = new LinearLayout(c);
        dynRow.setOrientation(LinearLayout.HORIZONTAL);
        dynRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.dp(c, 16);
        dynRow.setLayoutParams(dlp);
        LinearLayout dynWords = new LinearLayout(c);
        dynWords.setOrientation(LinearLayout.VERTICAL);
        TextView dynTitle = Ui.text(c, "Dynamic color", 15, UiTheme.c.onSurface, false);
        dynWords.addView(dynTitle);
        TextView dynSub = Ui.text(c, "Use Material You wallpaper colours on Android 12+", 12, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams dslp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        dslp.topMargin = Ui.dp(c, 2);
        dynWords.addView(dynSub, dslp);
        dynRow.addView(dynWords, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        dynamicSwitch = new Switch(c);
        dynamicSwitch.setChecked(prefs.getBoolean("dynamic_color", true));
        dynamicSwitch.setEnabled(Build.VERSION.SDK_INT >= 31);
        if (Build.VERSION.SDK_INT < 31) dynamicSwitch.setAlpha(0.45f);
        dynamicSwitch.setThumbTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{UiTheme.c.onPrimary, UiTheme.c.outline}));
        dynamicSwitch.setTrackTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{UiTheme.c.primary, UiTheme.c.outlineVariant}));
        dynamicSwitch.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                prefs.edit().putBoolean("dynamic_color", isChecked).apply();
                host.recreate();
            }
        });
        dynRow.addView(dynamicSwitch);
        card.addView(dynRow);
        addCard(c, parent, card);
    }

    private void setThemeMode(int mode) {
        prefs.edit().putInt("theme_mode", mode).apply();
        host.recreate();
    }

    private void buildAboutCard(Context c, LinearLayout parent) {
        LinearLayout card = Ui.card(c);
        card.addView(cardTitle(c, "About Acreetion Photos"));
        TextView version = Ui.text(c, "Version 1.7 (8) \u00B7 Native Android app", 13, UiTheme.c.primary, true);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        vlp.topMargin = Ui.dp(c, 6);
        card.addView(version, vlp);
        TextView body = Ui.text(c, "A native Material gallery for the photos on this phone and your own Immich server. Built directly on the Android SDK -- no GeckoView, no embedded browser, no Google services and no Google sign-in.", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(c, 8);
        card.addView(body, blp);
        TextView privacy = Ui.text(c, "Your photos stay yours: the device library never leaves the phone unless you choose Upload, and Immich requests go only to the server you enter. The Immich API key is encrypted with Android Keystore.", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        plp.topMargin = Ui.dp(c, 8);
        card.addView(privacy, plp);

        LinearLayout links = new LinearLayout(c);
        links.setOrientation(LinearLayout.HORIZONTAL);
        links.setGravity(Gravity.CENTER_VERTICAL);
        TextView network = Ui.textButton(c, "Acreetion network", UiTheme.c.primary);
        TextView source = Ui.textButton(c, "Source code", UiTheme.c.primary);
        links.addView(network);
        links.addView(source);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        llp.topMargin = Ui.dp(c, 6);
        card.addView(links, llp);
        network.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { openUrl("https://acreetionos.org/network.html"); }
        });
        source.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { openUrl("https://github.com/AcreetionOS-Code/acreetionos-code.github.io/tree/main/source/acreetion-photos"); }
        });
        addCard(c, parent, card);
    }

    private void openUrl(String url) {
        try {
            getContext().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Throwable t) {
            Toast.makeText(getContext(), "No browser available", Toast.LENGTH_SHORT).show();
        }
    }

    public void refresh() {
        if (client == null) return;
        client.reload();
        boolean connected = client.isConnected();
        if (connected) {
            accountBadge.setText("Connected");
            accountBadge.setTextColor(UiTheme.c.onPrimaryContainer);
            accountBadge.setBackground(Ui.rounded(UiTheme.c.primaryContainer, 12, getContext()));
            String hostLabel = client.server().replaceFirst("^https?://", "");
            accountBody.setText("Connected to " + hostLabel + " via " + client.source() + ". The API key is encrypted with Android Keystore.");
            if (!serverField.input.hasFocus()) serverField.input.setText(client.server());
            keyField.input.setHint("Saved key \u2014 enter a new key to replace it");
            saveButton.setText("Save changes");
            disconnectButton.setVisibility(VISIBLE);
            openServerButton.setVisibility(VISIBLE);
        } else {
            accountBadge.setText("Not connected");
            accountBadge.setTextColor(UiTheme.c.onSurfaceVariant);
            accountBadge.setBackground(Ui.rounded(UiTheme.c.containerHigh, 12, getContext()));
            accountBody.setText("Add your own Immich server address and an API key. Photos talks to it directly and natively.");
            keyField.input.setHint("Paste an API key from Immich");
            saveButton.setText("Connect");
            disconnectButton.setVisibility(GONE);
            openServerButton.setVisibility(GONE);
        }

        boolean any = MediaStoreLoader.hasAnyPermission(getContext());
        boolean partial = MediaStoreLoader.isPartial(getContext());
        if (!any) {
            deviceBadge.setText("Not granted");
            deviceBadge.setTextColor(UiTheme.c.onSurfaceVariant);
            deviceBadge.setBackground(Ui.rounded(UiTheme.c.containerHigh, 12, getContext()));
            deviceBody.setText("Acreetion Photos cannot show the device library until Android grants access to photos and videos.");
            permissionButton.setText("Allow access");
        } else if (partial) {
            deviceBadge.setText("Selected only");
            deviceBadge.setTextColor(UiTheme.c.onPrimaryContainer);
            deviceBadge.setBackground(Ui.rounded(UiTheme.c.primaryContainer, 12, getContext()));
            deviceBody.setText("Only the photos and videos you selected are visible. You can add or change the selection at any time.");
            permissionButton.setText("Manage selected photos");
        } else {
            deviceBadge.setText("Full access");
            deviceBadge.setTextColor(UiTheme.c.onPrimaryContainer);
            deviceBadge.setBackground(Ui.rounded(UiTheme.c.primaryContainer, 12, getContext()));
            deviceBody.setText("Acreetion Photos can read the photos and videos on this phone. They stay on the device unless you choose Upload.");
            permissionButton.setText("Manage app permissions");
        }

        int mode = prefs.getInt("theme_mode", 0);
        Ui.setChipStyle(chipSystem, getContext(), mode == 0);
        Ui.setChipStyle(chipLight, getContext(), mode == 1);
        Ui.setChipStyle(chipDark, getContext(), mode == 2);
        dynamicSwitch.setChecked(prefs.getBoolean("dynamic_color", true));
    }
}
