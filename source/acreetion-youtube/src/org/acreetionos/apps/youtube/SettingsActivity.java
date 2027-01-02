package org.acreetionos.apps.youtube;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Settings: official YouTube Data API v3 key, YouTube OAuth account, region, SponsorBlock. */
public class SettingsActivity extends Activity {
    private EditText oauthIdBox;
    private EditText oauthSecretBox;
    private TextView oauthStatus;
    private TextView connectBtn;
    private TextView disconnectBtn;
    private AlertDialog oauthDialog;
    private volatile boolean oauthCancelled = false;
    private String oauthError = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setFitsSystemWindows(true);

        LinearLayout header = new LinearLayout(this);
        header.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 4));
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.button(this, "Back", false);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        header.addView(back);
        TextView title = Ui.text(this, "Settings", 18f, Ui.FG, true);
        title.setPadding(Ui.dp(this, 12), 0, 0, 0);
        header.addView(title);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 30));

        body.addView(Ui.text(this, "Official YouTube Data API v3 key", 15f, Ui.FG, true));
        body.addView(Ui.spacer(this, 4));
        body.addView(Ui.text(this, "Search, Popular and each channel's uploads use the official YouTube Data API v3 with your own Google API key. Enable “YouTube Data API v3” in Google Cloud Console and create an API key; paste it below. The key is stored only on this device.", 13f, Ui.MUTED, false));
        body.addView(Ui.spacer(this, 8));
        final EditText keyBox = new EditText(this);
        keyBox.setHint("AIza…");
        keyBox.setText(Store.apiKey(this));
        keyBox.setSingleLine(true);
        keyBox.setTextSize(14f);
        keyBox.setTextColor(Ui.FG);
        keyBox.setHintTextColor(Ui.MUTED);
        keyBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        keyBox.setBackground(Ui.roundStroke(this, Ui.CARD, Ui.CARD2, 10));
        keyBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        body.addView(keyBox);
        body.addView(Ui.spacer(this, 14));

        body.addView(Ui.text(this, "Region code", 15f, Ui.FG, true));
        body.addView(Ui.text(this, "Two-letter region for Popular, e.g. US, GB, CA.", 13f, Ui.MUTED, false));
        final EditText regionBox = new EditText(this);
        regionBox.setText(Store.region(this));
        regionBox.setSingleLine(true);
        regionBox.setTextSize(14f);
        regionBox.setTextColor(Ui.FG);
        regionBox.setInputType(InputType.TYPE_CLASS_TEXT);
        regionBox.setBackground(Ui.roundStroke(this, Ui.CARD, Ui.CARD2, 10));
        regionBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        body.addView(regionBox);
        body.addView(Ui.spacer(this, 18));

        // ---- YouTube account (subscriptions from YouTube's side) ----
        body.addView(Ui.text(this, "YouTube account subscriptions", 15f, Ui.FG, true));
        body.addView(Ui.spacer(this, 4));
        body.addView(Ui.text(this, "Connect your YouTube account to load your real subscription list from YouTube into the Subscriptions tab. This uses Google's OAuth 2.0 TV / limited-input device flow over HTTPS with read-only access (youtube.readonly). No Google Play services, no SDK, and the password is only entered on Google's page.\n\nCreate an OAuth client of type “TV and Limited Input devices” in Google Cloud Console, add your Google account as a test user on the OAuth consent screen, then paste its Client ID and Client secret below.", 13f, Ui.MUTED, false));
        body.addView(Ui.spacer(this, 8));
        oauthIdBox = new EditText(this);
        oauthIdBox.setHint("OAuth Client ID (…apps.googleusercontent.com)");
        oauthIdBox.setText(OAuth.clientId(this));
        oauthIdBox.setSingleLine(true);
        oauthIdBox.setTextSize(14f);
        oauthIdBox.setTextColor(Ui.FG);
        oauthIdBox.setHintTextColor(Ui.MUTED);
        oauthIdBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        oauthIdBox.setBackground(Ui.roundStroke(this, Ui.CARD, Ui.CARD2, 10));
        oauthIdBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        body.addView(oauthIdBox);
        body.addView(Ui.spacer(this, 6));
        oauthSecretBox = new EditText(this);
        oauthSecretBox.setHint("OAuth Client secret (GOCSPX-…)");
        oauthSecretBox.setText(OAuth.clientSecret(this));
        oauthSecretBox.setSingleLine(true);
        oauthSecretBox.setTextSize(14f);
        oauthSecretBox.setTextColor(Ui.FG);
        oauthSecretBox.setHintTextColor(Ui.MUTED);
        oauthSecretBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        oauthSecretBox.setBackground(Ui.roundStroke(this, Ui.CARD, Ui.CARD2, 10));
        oauthSecretBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        body.addView(oauthSecretBox);
        body.addView(Ui.spacer(this, 8));

        oauthStatus = Ui.text(this, "", 13f, Ui.MUTED, false);
        body.addView(oauthStatus);
        body.addView(Ui.spacer(this, 6));

        LinearLayout oauthRow = new LinearLayout(this);
        oauthRow.setOrientation(LinearLayout.HORIZONTAL);
        connectBtn = Ui.button(this, "Connect YouTube account", true);
        connectBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startOAuthConnect(); }
        });
        oauthRow.addView(connectBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        View oauthGap = new View(this);
        oauthRow.addView(oauthGap, new LinearLayout.LayoutParams(Ui.dp(this, 8), 1));
        disconnectBtn = Ui.button(this, "Disconnect", false);
        disconnectBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                OAuth.disconnect(SettingsActivity.this);
                updateOAuthStatus();
                Toast.makeText(SettingsActivity.this, "YouTube account disconnected", Toast.LENGTH_SHORT).show();
            }
        });
        oauthRow.addView(disconnectBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f));
        body.addView(oauthRow);
        body.addView(Ui.spacer(this, 18));

        final CheckBox sb = new CheckBox(this);
        sb.setText("Skip sponsor / intro / outro segments (SponsorBlock)");
        sb.setTextColor(Ui.FG);
        sb.setTextSize(14f);
        sb.setChecked(Store.sponsorBlock(this));
        body.addView(sb);
        body.addView(Ui.spacer(this, 18));

        TextView save = Ui.button(this, "Save", true);
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Store.setApiKey(SettingsActivity.this, keyBox.getText() == null ? "" : keyBox.getText().toString());
                Store.setRegion(SettingsActivity.this, regionBox.getText() == null ? "US" : regionBox.getText().toString());
                OAuth.setClient(SettingsActivity.this,
                        oauthIdBox.getText() == null ? "" : oauthIdBox.getText().toString(),
                        oauthSecretBox.getText() == null ? "" : oauthSecretBox.getText().toString());
                Store.setSponsorBlock(SettingsActivity.this, sb.isChecked());
                Toast.makeText(SettingsActivity.this, "Saved", Toast.LENGTH_SHORT).show();
                finish();
            }
        });
        body.addView(save);
        body.addView(Ui.spacer(this, 18));

        body.addView(Ui.text(this, "How this app works", 15f, Ui.FG, true));
        body.addView(Ui.spacer(this, 4));
        body.addView(Ui.text(this, "• Video discovery (Search, Popular, channel names, durations, view counts) comes from the official YouTube Data API v3 using your own key or connected account.\n\n• When your YouTube account is connected, the Subscriptions tab loads your real subscription list from YouTube and each channel's uploads through the official Data API (read-only). Local subscriptions can still be saved inside the app if you do not connect an account.\n\n• The official Data API does not provide playable video/audio streams. For native, ad-free playback the app resolves stream URLs with NewPipeExtractor and plays them in mpv with separate video + audio tracks — no WebView, no official YouTube app, no Google Play services, no ads.\n\n• Watch history is stored locally on this device. This is an unofficial personal client and is not affiliated with YouTube or Google.", 13f, Ui.MUTED, false));

        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        updateOAuthStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!OAuth.isConnected(this) && oauthDialog == null) {
            OAuth.DeviceCode pending = OAuth.pending(this);
            if (pending != null) {
                oauthError = null;
                oauthCancelled = false;
                Log.d("AcrOAuth", "resuming pending device flow");
                showDeviceDialog(pending);
                return;
            }
        }
        updateOAuthStatus();
    }

    private void updateOAuthStatus() {
        if (oauthStatus == null) return;
        boolean connected = OAuth.isConnected(this);
        if (connected) {
            oauthStatus.setText("Connected ✓ — your YouTube subscriptions will load in the Subscriptions tab.");
            oauthStatus.setTextColor(Ui.ACCENT);
        } else if (oauthError != null && !oauthError.isEmpty()) {
            oauthStatus.setText(oauthError);
            oauthStatus.setTextColor(Ui.RED);
        } else {
            oauthStatus.setText("Not connected — the Subscriptions tab uses locally saved subscriptions.");
            oauthStatus.setTextColor(Ui.MUTED);
        }
        if (disconnectBtn != null) {
            disconnectBtn.setVisibility(connected ? View.VISIBLE : View.GONE);
        }
    }

    private void startOAuthConnect() {
        final String id = oauthIdBox.getText() == null ? "" : oauthIdBox.getText().toString().trim();
        final String secret = oauthSecretBox.getText() == null ? "" : oauthSecretBox.getText().toString().trim();
        if (id.isEmpty()) {
            Toast.makeText(this, "Paste your Google OAuth Client ID first", Toast.LENGTH_SHORT).show();
            return;
        }
        OAuth.setClient(this, id, secret);
        OAuth.clearPending(this);
        oauthError = null;
        oauthCancelled = false;
        connectBtn.setEnabled(false);
        connectBtn.setAlpha(0.55f);
        oauthStatus.setText("Requesting Google device code…");
        oauthStatus.setTextColor(Ui.MUTED);
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final OAuth.DeviceCode d = OAuth.requestDeviceCode(SettingsActivity.this);
                    OAuth.savePending(SettingsActivity.this, d);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (isFinishing() || isDestroyed()) return;
                            showDeviceDialog(d);
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (isFinishing() || isDestroyed()) return;
                            resetConnectButton();
                            oauthError = "Could not start sign-in: "
                                    + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                            Log.e("AcrOAuth", "device code failed", e);
                            updateOAuthStatus();
                        }
                    });
                }
            }
        }).start();
    }

    private void resetConnectButton() {
        if (connectBtn != null) {
            connectBtn.setEnabled(true);
            connectBtn.setAlpha(1f);
        }
    }

    private void showDeviceDialog(final OAuth.DeviceCode d) {
        final String code = d.userCode;
        String msg = "1. Tap “Open device page” (or visit " + d.verificationUrl + " on any device).\n\n"
                + "2. Enter this code:\n\n" + code + "\n\n"
                + "3. Sign in to the Google account whose YouTube subscriptions you want and approve read-only access.\n\n"
                + "Waiting for approval…";
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("Connect YouTube account");
        b.setMessage(msg);
        b.setPositiveButton("Open device page", null);
        b.setNeutralButton("Copy code", null);
        b.setNegativeButton("Cancel", null);
        oauthDialog = b.create();
        oauthDialog.setCanceledOnTouchOutside(false);
        oauthDialog.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface dialog) {
                if (oauthDialog == null) return;
                oauthDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { openBrowser(d.verificationUrl); }
                });
                oauthDialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        try {
                            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("YouTube device code", code));
                            Toast.makeText(SettingsActivity.this, "Code copied: " + code, Toast.LENGTH_SHORT).show();
                        } catch (Throwable ignored) {}
                    }
                });
                oauthDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { cancelOAuth(); }
                });
            }
        });
        oauthDialog.setOnCancelListener(new DialogInterface.OnCancelListener() {
            @Override public void onCancel(DialogInterface dialog) { cancelOAuth(); }
        });
        oauthDialog.show();
        startDevicePoll(d);
    }

    private void openBrowser(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Throwable t) {
            Toast.makeText(this, "Could not open browser. Visit " + url + " manually.", Toast.LENGTH_LONG).show();
        }
    }

    private void cancelOAuth() {
        oauthCancelled = true;
        OAuth.clearPending(this);
        oauthError = null;
        AlertDialog d = oauthDialog;
        oauthDialog = null;
        if (d != null) {
            d.setOnCancelListener(null);
            d.dismiss();
        }
        resetConnectButton();
        updateOAuthStatus();
    }

    private void startDevicePoll(final OAuth.DeviceCode d) {
        new Thread(new Runnable() {
            @Override public void run() {
                long deadline = System.currentTimeMillis() + d.expiresIn * 1000L;
                long interval = Math.max(2, d.interval) * 1000L;
                while (!oauthCancelled && System.currentTimeMillis() < deadline) {
                    try {
                        Thread.sleep(interval);
                    } catch (InterruptedException e) {
                        return;
                    }
                    if (oauthCancelled) return;
                    final String[] err = new String[1];
                    int r = OAuth.pollDeviceToken(SettingsActivity.this, d, err);
                    if (r == 1) {
                        OAuth.clearPending(SettingsActivity.this);
                        oauthError = null;
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                if (isFinishing() || isDestroyed()) return;
                                AlertDialog dl = oauthDialog;
                                oauthDialog = null;
                                if (dl != null) {
                                    dl.setOnCancelListener(null);
                                    dl.dismiss();
                                }
                                resetConnectButton();
                                updateOAuthStatus();
                                Toast.makeText(SettingsActivity.this, "YouTube account connected", Toast.LENGTH_LONG).show();
                            }
                        });
                        return;
                    }
                    if (r == 3) {
                        Log.w("AcrOAuth", "transient poll error, retrying: " + err[0]);
                        continue;
                    }
                    if (r == 2) {
                        final String message = err[0] == null || err[0].isEmpty() ? "Sign-in failed" : err[0];
                        OAuth.clearPending(SettingsActivity.this);
                        oauthError = "Sign-in failed: " + message;
                        Log.e("AcrOAuth", "device poll failed: " + message);
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                if (isFinishing() || isDestroyed()) return;
                                AlertDialog dl = oauthDialog;
                                oauthDialog = null;
                                if (dl != null) {
                                    dl.setOnCancelListener(null);
                                    dl.dismiss();
                                }
                                resetConnectButton();
                                updateOAuthStatus();
                            }
                        });
                        return;
                    }
                }
                if (!oauthCancelled) {
                    OAuth.clearPending(SettingsActivity.this);
                    oauthError = "Sign-in code expired. Tap Connect to try again.";
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (isFinishing() || isDestroyed()) return;
                            AlertDialog dl = oauthDialog;
                            oauthDialog = null;
                            if (dl != null) {
                                dl.setOnCancelListener(null);
                                dl.dismiss();
                            }
                            resetConnectButton();
                            updateOAuthStatus();
                        }
                    });
                }
            }
        }).start();
    }
}
