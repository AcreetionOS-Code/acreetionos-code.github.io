package org.acreetionos.mobile.support;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewGroup.LayoutParams;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Acreetion Support 2.0: native Material 3 client for support.acreetionos.org. */
public final class MainActivity extends Activity {
    private static final String[] TAB_NAMES = {"Report", "Follow up", "Help", "About"};
    private static final int[] TAB_ICONS = {R.drawable.ic_report, R.drawable.ic_followup,
            R.drawable.ic_help, R.drawable.ic_about};

    private LinearLayout root, bottomNav;
    private TextView topTitle, topSubtitle;
    private FrameLayout content;
    private final View[] tabViews = new View[4];
    private final LinearLayout[] navItems = new LinearLayout[4];
    private final FrameLayout[] navPills = new FrameLayout[4];
    private final ImageView[] navIcons = new ImageView[4];
    private final TextView[] navLabels = new TextView[4];
    private int currentTab = 0;

    private SharedPreferences prefs;
    private JSONObject config;
    private boolean configLoading = false;
    private JSONObject helpData;
    private boolean helpLoading = false;

    // Report tab
    private LinearLayout reportAnnouncements;
    private TextView reportExpectations, categoryPicker, reportStatus;
    private Ui.MaterialField reportName, reportEmail, reportEdition, reportVersion, reportTitle;
    private EditText reportDescription;
    private TextView modeInstalled, modeLive, reportSubmit;
    private Switch reportOptIn;
    private LinearLayout reportFormCard, reportSuccess;
    private String selectedCategory = "other";
    private String selectedCategoryLabel = "Other";
    private String selectedMode = "installed";
    private JSONArray categories;

    // Follow up tab
    private LinearLayout followupLookup, followupTicketBox;
    private Ui.MaterialField followupTicketId, followupEmail;
    private TextView followupStatus;
    private TextView ticketTitle, ticketMeta, ticketStatusPill, resolutionBox;
    private LinearLayout messagesList;
    private EditText replyInput;
    private TextView replySend;
    private String activeTicketId = "";
    private String activeToken = "";
    private String activeTicketStatus = "";
    private boolean followupBusy = false;

    // Help tab
    private LinearLayout helpList;
    private TextView helpStatus;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        UiTheme.apply(this);
        prefs = getSharedPreferences("support_native", MODE_PRIVATE);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UiTheme.c.bg);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.VERTICAL);
        topBar.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 20), Ui.dp(this, 8));
        topTitle = Ui.text(this, "Support", 28, UiTheme.c.onSurface, true);
        topBar.addView(topTitle);
        topSubtitle = Ui.text(this, "", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        stlp.topMargin = Ui.dp(this, 2);
        topBar.addView(topSubtitle, stlp);
        root.addView(topBar, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        tabViews[0] = buildReportView();
        tabViews[1] = buildFollowupView();
        tabViews[2] = buildHelpView();
        tabViews[3] = buildAboutView();
        for (int i = 0; i < 4; i++) {
            content.addView(tabViews[i], new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            tabViews[i].setVisibility(View.GONE);
        }

        bottomNav = new LinearLayout(this);
        bottomNav.setOrientation(LinearLayout.HORIZONTAL);
        bottomNav.setBackgroundColor(UiTheme.c.container);
        bottomNav.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        for (int i = 0; i < 4; i++) {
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
            ImageView icon = Ui.iconView(this, TAB_ICONS[i], UiTheme.c.onSurfaceVariant, 24);
            pill.addView(icon, new FrameLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24), Gravity.CENTER));
            item.addView(pill);
            TextView label = Ui.text(this, TAB_NAMES[i], 12, UiTheme.c.onSurfaceVariant, false);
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
        loadConfig();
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
        for (int i = 0; i < 4; i++) {
            tabViews[i].setVisibility(i == tab ? View.VISIBLE : View.GONE);
            boolean sel = i == tab;
            navPills[i].setBackground(sel ? Ui.rounded(UiTheme.c.secondaryContainer, 16, this)
                    : Ui.rounded(Color.TRANSPARENT, 16, this));
            navIcons[i].setColorFilter(sel ? UiTheme.c.onSecondaryContainer : UiTheme.c.onSurfaceVariant);
            navLabels[i].setTextColor(sel ? UiTheme.c.onSurface : UiTheme.c.onSurfaceVariant);
            navLabels[i].setTypeface(Typeface.create(sel ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        }
        topTitle.setText(TAB_NAMES[tab]);
        if (tab == 0) topSubtitle.setText("File a report or problem with AcreetionOS");
        else if (tab == 1) topSubtitle.setText("Check a ticket or reply to the team");
        else if (tab == 2) topSubtitle.setText("Published help articles");
        else topSubtitle.setText("About this app");
        if (tab == 2 && helpData == null && !helpLoading) loadHelp();
    }

    // ------------------------------------------------------------------
    // Report tab
    // ------------------------------------------------------------------

    private View buildReportView() {
        Context c = this;
        ScrollView scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(UiTheme.c.bg);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout pad = new LinearLayout(c);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 26));
        scroll.addView(pad, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        reportAnnouncements = new LinearLayout(c);
        reportAnnouncements.setOrientation(LinearLayout.VERTICAL);
        pad.addView(reportAnnouncements, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        reportFormCard = Ui.card(c);
        reportFormCard.setLayoutParams(cardLp(c));
        reportFormCard.addView(Ui.text(c, "Submit a report", 22, UiTheme.c.onSurface, true));
        reportExpectations = Ui.text(c, "AcreetionOS is a volunteer project. Tell us what happened and what you expected — one message is enough.", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        elp.topMargin = Ui.dp(c, 8);
        reportFormCard.addView(reportExpectations, elp);

        LinearLayout nameEmail = new LinearLayout(c);
        nameEmail.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams nelp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        nelp.topMargin = Ui.dp(c, 10);
        reportFormCard.addView(nameEmail, nelp);
        reportName = Ui.field(c, "Your name (optional)", "Name", "", false);
        nameEmail.addView(reportName);
        reportEmail = Ui.field(c, "Reply email (required)", "you@example.com", prefs.getString("last_email", ""), false);
        reportEmail.input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        LinearLayout.LayoutParams melp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        melp.topMargin = Ui.dp(c, 10);
        nameEmail.addView(reportEmail, melp);

        TextView catLabel = Ui.text(c, "Category", 12, UiTheme.c.onSurfaceVariant, true);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        clp.topMargin = Ui.dp(c, 12);
        reportFormCard.addView(catLabel, clp);
        categoryPicker = Ui.text(c, "Other", 15, UiTheme.c.onSurface, false);
        categoryPicker.setGravity(Gravity.CENTER_VERTICAL);
        categoryPicker.setPadding(Ui.dp(c, 14), Ui.dp(c, 13), Ui.dp(c, 14), Ui.dp(c, 13));
        categoryPicker.setBackground(Ui.outlined(UiTheme.c.surface, UiTheme.c.outline, 12, 1, c));
        categoryPicker.setClickable(true);
        Drawable chev = getResources().getDrawable(R.drawable.ic_chevron, getTheme()).mutate();
        chev.setTint(UiTheme.c.onSurfaceVariant);
        chev.setBounds(0, 0, Ui.dp(c, 20), Ui.dp(c, 20));
        categoryPicker.setCompoundDrawables(null, null, chev, null);
        categoryPicker.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseCategory(); }
        });
        LinearLayout.LayoutParams cplp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        cplp.topMargin = Ui.dp(c, 6);
        reportFormCard.addView(categoryPicker, cplp);

        reportEdition = Ui.field(c, "Edition", "Cinnamon X11, GNOME, Phone…", "", false);
        LinearLayout.LayoutParams edlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        edlp.topMargin = Ui.dp(c, 10);
        reportFormCard.addView(reportEdition, edlp);
        reportVersion = Ui.field(c, "Version / ISO date", "1.0-2026.12", "", false);
        LinearLayout.LayoutParams verlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        verlp.topMargin = Ui.dp(c, 10);
        reportFormCard.addView(reportVersion, verlp);

        TextView modeLabel = Ui.text(c, "Live session or installed?", 12, UiTheme.c.onSurfaceVariant, true);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        mlp.topMargin = Ui.dp(c, 12);
        reportFormCard.addView(modeLabel, mlp);
        LinearLayout modeRow = new LinearLayout(c);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mrlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        mrlp.topMargin = Ui.dp(c, 6);
        reportFormCard.addView(modeRow, mrlp);
        modeInstalled = Ui.chip(c, "Installed", true);
        modeLive = Ui.chip(c, "Live session", false);
        modeInstalled.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { selectedMode = "installed"; updateModeChips(); }
        });
        modeLive.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { selectedMode = "live"; updateModeChips(); }
        });
        LinearLayout.LayoutParams m1 = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        m1.rightMargin = Ui.dp(c, 8);
        modeRow.addView(modeInstalled, m1);
        modeRow.addView(modeLive, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        reportTitle = Ui.field(c, "Short title", "One-line summary", "", false);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(c, 12);
        reportFormCard.addView(reportTitle, tlp);

        TextView descLabel = Ui.text(c, "What happened? What did you expect?", 12, UiTheme.c.onSurfaceVariant, true);
        LinearLayout.LayoutParams dllp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        dllp.topMargin = Ui.dp(c, 12);
        reportFormCard.addView(descLabel, dllp);
        reportDescription = new EditText(c);
        reportDescription.setHint("Describe the problem, the steps and any error message");
        reportDescription.setTextSize(15);
        reportDescription.setTextColor(UiTheme.c.onSurface);
        reportDescription.setHintTextColor(UiTheme.c.onSurfaceVariant);
        reportDescription.setGravity(Gravity.TOP);
        reportDescription.setMinLines(5);
        reportDescription.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        reportDescription.setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 12));
        reportDescription.setBackground(Ui.outlined(UiTheme.c.surface, UiTheme.c.outline, 12, 1, c));
        LinearLayout.LayoutParams rdlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, Ui.dp(c, 140));
        rdlp.topMargin = Ui.dp(c, 6);
        reportFormCard.addView(reportDescription, rdlp);

        LinearLayout optRow = new LinearLayout(c);
        optRow.setOrientation(LinearLayout.HORIZONTAL);
        optRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams orlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        orlp.topMargin = Ui.dp(c, 12);
        reportFormCard.addView(optRow, orlp);
        TextView optText = Ui.text(c, "Email me AcreetionOS announcements (optional, off by default)", 13, UiTheme.c.onSurfaceVariant, false);
        optRow.addView(optText, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        reportOptIn = new Switch(c);
        reportOptIn.setThumbTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}}, new int[]{UiTheme.c.onPrimary, UiTheme.c.outline}));
        reportOptIn.setTrackTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}}, new int[]{UiTheme.c.primary, UiTheme.c.outlineVariant}));
        optRow.addView(reportOptIn);

        reportStatus = Ui.text(c, "", 13, UiTheme.c.error, false);
        reportStatus.setVisibility(View.GONE);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(c, 10);
        reportFormCard.addView(reportStatus, slp);

        reportSubmit = Ui.filledButton(c, "File report");
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        sblp.topMargin = Ui.dp(c, 12);
        reportFormCard.addView(reportSubmit, sblp);
        reportSubmit.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { submitReport(); }
        });

        TextView privacy = Ui.text(c, "We only keep what you type here. No tracking, no analytics. Support replies always go to your reply email.", 12, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        plp.topMargin = Ui.dp(c, 12);
        reportFormCard.addView(privacy, plp);
        pad.addView(reportFormCard);

        reportSuccess = Ui.card(c);
        reportSuccess.setLayoutParams(cardLp(c));
        reportSuccess.setVisibility(View.GONE);
        pad.addView(reportSuccess);
        return scroll;
    }

    private LinearLayout.LayoutParams cardLp(Context c) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dp(c, 16), Ui.dp(c, 6), Ui.dp(c, 16), Ui.dp(c, 6));
        return lp;
    }

    private void updateModeChips() {
        Ui.setChipStyle(modeInstalled, this, "installed".equals(selectedMode));
        Ui.setChipStyle(modeLive, this, "live".equals(selectedMode));
    }

    private void chooseCategory() {
        if (categories == null || categories.length() == 0) {
            Toast.makeText(this, "Categories are still loading", Toast.LENGTH_SHORT).show();
            return;
        }
        final List<String> labels = new ArrayList<String>();
        final List<String> slugs = new ArrayList<String>();
        int checked = 0;
        for (int i = 0; i < categories.length(); i++) {
            JSONObject o = categories.optJSONObject(i);
            if (o == null) continue;
            String slug = o.optString("slug", "");
            String label = o.optString("label", slug);
            if (slug.equals(selectedCategory)) checked = labels.size();
            labels.add(label);
            slugs.add(slug);
        }
        final String[] arr = labels.toArray(new String[0]);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Category")
                .setSingleChoiceItems(arr, checked, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        selectedCategory = slugs.get(which);
                        selectedCategoryLabel = arr[which];
                        categoryPicker.setText(selectedCategoryLabel);
                        d.dismiss();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void loadConfig() {
        if (config != null || configLoading) return;
        configLoading = true;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final JSONObject json = SupportApi.config();
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            configLoading = false;
                            config = json;
                            applyConfig();
                        }
                    });
                } catch (final Throwable t) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() { configLoading = false; }
                    });
                }
            }
        }, "AcrSupportConfig").start();
    }

    private void applyConfig() {
        if (config == null) return;
        String expectations = config.optString("expectations", "");
        if (!expectations.isEmpty()) reportExpectations.setText(expectations);
        categories = config.optJSONArray("categories");
        if (categories != null && categories.length() > 0) {
            boolean found = false;
            for (int i = 0; i < categories.length(); i++) {
                JSONObject o = categories.optJSONObject(i);
                if (o != null && selectedCategory.equals(o.optString("slug"))) {
                    selectedCategoryLabel = o.optString("label", selectedCategory);
                    found = true;
                }
            }
            if (!found) {
                JSONObject first = categories.optJSONObject(0);
                if (first != null) {
                    selectedCategory = first.optString("slug", "other");
                    selectedCategoryLabel = first.optString("label", "Other");
                }
            }
            categoryPicker.setText(selectedCategoryLabel);
        }
        reportAnnouncements.removeAllViews();
        JSONArray ann = config.optJSONArray("announcements");
        if (ann != null) {
            for (int i = 0; i < ann.length(); i++) {
                JSONObject o = ann.optJSONObject(i);
                if (o == null) continue;
                LinearLayout card = Ui.card(MainActivity.this);
                card.setLayoutParams(cardLp(MainActivity.this));
                card.setBackground(Ui.rounded(UiTheme.c.secondaryContainer, 22, MainActivity.this));
                card.addView(Ui.text(MainActivity.this, o.optString("title", "Announcement"), 15, UiTheme.c.onSecondaryContainer, true));
                TextView body = Ui.text(MainActivity.this, o.optString("body", ""), 13, UiTheme.c.onSecondaryContainer, false);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                blp.topMargin = Ui.dp(MainActivity.this, 6);
                card.addView(body, blp);
                reportAnnouncements.addView(card);
            }
        }
    }

    private void submitReport() {
        final String email = reportEmail.value();
        final String title = reportTitle.value();
        final String desc = reportDescription.getText().toString().trim();
        if (email.isEmpty() || !email.contains("@")) {
            reportEmail.setErrorText("Enter a reply email");
            return;
        }
        if (title.isEmpty()) {
            reportTitle.setErrorText("Enter a short title");
            return;
        }
        if (desc.isEmpty()) {
            Toast.makeText(this, "Describe what happened", Toast.LENGTH_SHORT).show();
            return;
        }
        reportStatus.setVisibility(View.GONE);
        reportSubmit.setEnabled(false);
        reportSubmit.setText("Filing report…");
        try {
            JSONObject body = new JSONObject();
            body.put("name", reportName.value());
            body.put("email", email);
            body.put("category", selectedCategory);
            body.put("edition", reportEdition.value());
            body.put("version", reportVersion.value());
            body.put("mode", selectedMode);
            body.put("title", title);
            body.put("description", desc);
            body.put("website", "");
            body.put("optIn", reportOptIn.isChecked());
            new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        final JSONObject res = SupportApi.submitReport(body);
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                reportSubmit.setEnabled(true);
                                reportSubmit.setText("File report");
                                prefs.edit().putString("last_email", email).apply();
                                showReportSuccess(res, email);
                            }
                        });
                    } catch (final Throwable t) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                reportSubmit.setEnabled(true);
                                reportSubmit.setText("File report");
                                reportStatus.setText(t.getMessage() == null ? "Could not file report" : t.getMessage());
                                reportStatus.setVisibility(View.VISIBLE);
                            }
                        });
                    }
                }
            }, "AcrSupportSubmit").start();
        } catch (Throwable t) {
            reportSubmit.setEnabled(true);
            reportSubmit.setText("File report");
            reportStatus.setText("Could not prepare report: " + t.getMessage());
            reportStatus.setVisibility(View.VISIBLE);
        }
    }

    private void showReportSuccess(JSONObject res, final String email) {
        reportFormCard.setVisibility(View.GONE);
        reportSuccess.setVisibility(View.VISIBLE);
        reportSuccess.removeAllViews();
        Context c = this;
        reportSuccess.setGravity(Gravity.CENTER_HORIZONTAL);
        reportSuccess.setPadding(Ui.dp(c, 20), Ui.dp(c, 24), Ui.dp(c, 20), Ui.dp(c, 24));
        reportSuccess.addView(Ui.iconView(c, R.drawable.ic_check_circle, UiTheme.c.primary, 56));
        TextView t = Ui.text(c, "Report filed", 22, UiTheme.c.onSurface, true);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(c, 12);
        reportSuccess.addView(t, tlp);
        String ticketId = res.optString("ticketId", res.optString("ticket_id", ""));
        String cubicle = res.optString("cubiclePath", res.optString("cubicle_path", ""));
        String note = res.optString("note", "");
        String msg = "Your ticket number is " + ticketId + ".\nKeep it — you will need it and your email address to follow up.";
        if (!cubicle.isEmpty()) msg += "\nFiled in " + cubicle + ".";
        if (!note.isEmpty()) msg += "\n" + note;
        TextView body = Ui.text(c, msg, 14, UiTheme.c.onSurfaceVariant, false);
        body.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        blp.topMargin = Ui.dp(c, 10);
        reportSuccess.addView(body, blp);
        if (!ticketId.isEmpty()) {
            final String ftid = ticketId;
            TextView follow = Ui.tonalButton(c, "Follow this ticket");
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            flp.topMargin = Ui.dp(c, 18);
            reportSuccess.addView(follow, flp);
            follow.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    followupTicketId.input.setText(ftid);
                    followupEmail.input.setText(email);
                    switchTab(1);
                    lookupFollowup();
                }
            });
        }
        TextView again = Ui.filledButton(c, "File another report");
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(c, 10);
        reportSuccess.addView(again, alp);
        again.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                reportSuccess.setVisibility(View.GONE);
                reportFormCard.setVisibility(View.VISIBLE);
                reportTitle.input.setText("");
                reportDescription.setText("");
            }
        });
    }

    // ------------------------------------------------------------------
    // Follow up tab
    // ------------------------------------------------------------------

    private View buildFollowupView() {
        Context c = this;
        ScrollView scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(UiTheme.c.bg);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout pad = new LinearLayout(c);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 26));
        scroll.addView(pad, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        followupLookup = Ui.card(c);
        followupLookup.setLayoutParams(cardLp(c));
        followupLookup.addView(Ui.text(c, "Follow up on a ticket", 21, UiTheme.c.onSurface, true));
        TextView sub = Ui.text(c, "Enter the ticket number and the email you used when filing the report.", 13, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(c, 8);
        followupLookup.addView(sub, slp);
        followupTicketId = Ui.field(c, "Ticket number", "e.g. ACR-12345", prefs.getString("last_ticket", ""), false);
        LinearLayout.LayoutParams tidlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tidlp.topMargin = Ui.dp(c, 10);
        followupLookup.addView(followupTicketId, tidlp);
        followupEmail = Ui.field(c, "Reply email", "you@example.com", prefs.getString("last_email", ""), false);
        followupEmail.input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        LinearLayout.LayoutParams felp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        felp.topMargin = Ui.dp(c, 10);
        followupLookup.addView(followupEmail, felp);
        followupStatus = Ui.text(c, "", 13, UiTheme.c.error, false);
        followupStatus.setVisibility(View.GONE);
        LinearLayout.LayoutParams fslp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        fslp.topMargin = Ui.dp(c, 10);
        followupLookup.addView(followupStatus, fslp);
        TextView lookup = Ui.filledButton(c, "Look up ticket");
        LinearLayout.LayoutParams lklp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lklp.topMargin = Ui.dp(c, 12);
        followupLookup.addView(lookup, lklp);
        lookup.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { lookupFollowup(); }
        });
        pad.addView(followupLookup);

        followupTicketBox = new LinearLayout(c);
        followupTicketBox.setOrientation(LinearLayout.VERTICAL);
        followupTicketBox.setVisibility(View.GONE);
        pad.addView(followupTicketBox, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout header = Ui.card(c);
        header.setLayoutParams(cardLp(c));
        ticketTitle = Ui.text(c, "", 20, UiTheme.c.onSurface, true);
        header.addView(ticketTitle);
        LinearLayout metaRow = new LinearLayout(c);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mrlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        mrlp.topMargin = Ui.dp(c, 8);
        header.addView(metaRow, mrlp);
        ticketStatusPill = Ui.text(c, "", 12, UiTheme.c.onPrimaryContainer, true);
        ticketStatusPill.setBackground(Ui.rounded(UiTheme.c.primaryContainer, 12, c));
        ticketStatusPill.setPadding(Ui.dp(c, 10), Ui.dp(c, 4), Ui.dp(c, 10), Ui.dp(c, 4));
        metaRow.addView(ticketStatusPill);
        ticketMeta = Ui.text(c, "", 12, UiTheme.c.onSurfaceVariant, false);
        LinearLayout.LayoutParams tmlp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        tmlp.leftMargin = Ui.dp(c, 10);
        metaRow.addView(ticketMeta, tmlp);
        followupTicketBox.addView(header);

        resolutionBox = Ui.text(c, "", 13, UiTheme.c.onSurface, false);
        resolutionBox.setPadding(Ui.dp(c, 16), Ui.dp(c, 10), Ui.dp(c, 16), Ui.dp(c, 10));
        resolutionBox.setBackground(Ui.rounded(UiTheme.c.container, 18, c));
        resolutionBox.setVisibility(View.GONE);
        followupTicketBox.addView(resolutionBox, cardLp(c));

        messagesList = new LinearLayout(c);
        messagesList.setOrientation(LinearLayout.VERTICAL);
        messagesList.setPadding(Ui.dp(c, 16), 0, Ui.dp(c, 16), 0);
        followupTicketBox.addView(messagesList, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout replyCard = Ui.card(c);
        replyCard.setLayoutParams(cardLp(c));
        replyCard.addView(Ui.text(c, "Reply to support", 15, UiTheme.c.onSurface, true));
        replyInput = new EditText(c);
        replyInput.setHint("Write a message…");
        replyInput.setTextSize(15);
        replyInput.setTextColor(UiTheme.c.onSurface);
        replyInput.setHintTextColor(UiTheme.c.onSurfaceVariant);
        replyInput.setMinLines(2);
        replyInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        replyInput.setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 12));
        replyInput.setBackground(Ui.outlined(UiTheme.c.surface, UiTheme.c.outline, 12, 1, c));
        LinearLayout.LayoutParams rilp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        rilp.topMargin = Ui.dp(c, 8);
        replyCard.addView(replyInput, rilp);
        LinearLayout replyRow = new LinearLayout(c);
        replyRow.setOrientation(LinearLayout.HORIZONTAL);
        replyRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rrlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        rrlp.topMargin = Ui.dp(c, 10);
        replyCard.addView(replyRow, rrlp);
        TextView another = Ui.textButton(c, "Look up another", UiTheme.c.onSurfaceVariant);
        another.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showLookupAgain(); }
        });
        replyRow.addView(another, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        replySend = Ui.filledButton(c, "Send reply");
        replySend.setPadding(Ui.dp(c, 18), Ui.dp(c, 12), Ui.dp(c, 18), Ui.dp(c, 12));
        replyRow.addView(replySend);
        replySend.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sendReply(); }
        });
        followupTicketBox.addView(replyCard);
        return scroll;
    }

    private void showLookupAgain() {
        activeTicketId = "";
        activeToken = "";
        activeTicketStatus = "";
        followupTicketBox.setVisibility(View.GONE);
        followupLookup.setVisibility(View.VISIBLE);
        switchTab(1);
    }

    private void lookupFollowup() {
        if (followupBusy) return;
        final String ticket = followupTicketId.value().toUpperCase(Locale.US);
        final String email = followupEmail.value();
        if (ticket.isEmpty()) {
            followupTicketId.setErrorText("Enter the ticket number");
            return;
        }
        if (email.isEmpty() || !email.contains("@")) {
            followupEmail.setErrorText("Enter the email you used");
            return;
        }
        followupBusy = true;
        followupStatus.setVisibility(View.GONE);
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final JSONObject req = SupportApi.followupRequest(ticket, email);
                    final String token = req.optString("token", "");
                    if (token.isEmpty()) throw new Exception("Support did not return a follow-up token");
                    final JSONObject data = SupportApi.followupGet(ticket, token);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            followupBusy = false;
                            activeTicketId = ticket;
                            activeToken = token;
                            prefs.edit().putString("last_email", email).putString("last_ticket", ticket).apply();
                            renderTicket(data);
                        }
                    });
                } catch (final Throwable t) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            followupBusy = false;
                            followupStatus.setText(t.getMessage() == null ? "Could not look up ticket" : t.getMessage());
                            followupStatus.setVisibility(View.VISIBLE);
                        }
                    });
                }
            }
        }, "AcrSupportLookup").start();
    }

    private void renderTicket(JSONObject data) {
        Context c = this;
        JSONObject ticket = data.optJSONObject("ticket");
        if (ticket == null) ticket = data;
        activeTicketStatus = ticket.optString("status", "");
        ticketTitle.setText(ticket.optString("title", "Ticket"));
        ticketStatusPill.setText(activeTicketStatus.isEmpty() ? "Open" : activeTicketStatus);
        String path = ticket.optString("cubicle_path", ticket.optString("cubiclePath", ""));
        ticketMeta.setText(Ui.empty(path) ? "" : path);
        followupLookup.setVisibility(View.GONE);
        followupTicketBox.setVisibility(View.VISIBLE);

        messagesList.removeAllViews();
        JSONArray messages = data.optJSONArray("messages");
        if (messages == null) messages = ticket.optJSONArray("messages");
        if (messages != null) {
            for (int i = 0; i < messages.length(); i++) {
                JSONObject m = messages.optJSONObject(i);
                if (m == null) continue;
                String direction = m.optString("direction", "inbound");
                String body = m.optString("body", "");
                String created = m.optString("created_at", "");
                boolean out = direction.toLowerCase(Locale.US).startsWith("out");
                LinearLayout bubble = new LinearLayout(c);
                bubble.setOrientation(LinearLayout.VERTICAL);
                bubble.setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 14), Ui.dp(c, 10));
                bubble.setBackground(Ui.rounded(out ? UiTheme.c.primaryContainer : UiTheme.c.container, 18, c));
                TextView who = Ui.text(c, out ? "You" : "Support", 12, out ? UiTheme.c.onPrimaryContainer : UiTheme.c.onSurfaceVariant, true);
                bubble.addView(who);
                TextView msg = Ui.text(c, body, 14, out ? UiTheme.c.onPrimaryContainer : UiTheme.c.onSurface, false);
                LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                mlp.topMargin = Ui.dp(c, 4);
                bubble.addView(msg, mlp);
                if (!created.isEmpty()) {
                    TextView time = Ui.text(c, prettyDate(created), 11, out ? UiTheme.c.onPrimaryContainer : UiTheme.c.onSurfaceVariant, false);
                    LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                    tlp.topMargin = Ui.dp(c, 5);
                    bubble.addView(time, tlp);
                }
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                blp.setMargins(0, Ui.dp(c, 4), 0, Ui.dp(c, 4));
                messagesList.addView(bubble, blp);
            }
        }

        boolean resolved = "Resolved".equalsIgnoreCase(activeTicketStatus);
        if (resolved) {
            resolutionBox.setVisibility(View.VISIBLE);
            resolutionBox.setText("Support marked this ticket Resolved. Was your problem resolved?");
            resolutionBox.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { askResolution(); }
            });
        } else {
            resolutionBox.setVisibility(View.GONE);
        }
        // Make the ticket box visible for small screens.
        ((ScrollView) tabViews[1]).scrollTo(0, 0);
    }

    private String prettyDate(String iso) {
        try {
            return iso.replace("T", " ").replace("Z", " UTC");
        } catch (Throwable t) {
            return iso;
        }
    }

    private void sendReply() {
        if (followupBusy || activeTicketId.isEmpty() || activeToken.isEmpty()) return;
        final String body = replyInput.getText().toString().trim();
        if (body.isEmpty()) {
            Toast.makeText(this, "Write a reply first", Toast.LENGTH_SHORT).show();
            return;
        }
        followupBusy = true;
        replySend.setEnabled(false);
        replySend.setText("Sending…");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final JSONObject res = SupportApi.followupPost(activeTicketId, activeToken, body);
                    final String newToken = res.optString("newToken", res.optString("token", activeToken));
                    final JSONObject data = SupportApi.followupGet(activeTicketId, newToken);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            followupBusy = false;
                            replySend.setEnabled(true);
                            replySend.setText("Send reply");
                            activeToken = newToken;
                            replyInput.setText("");
                            renderTicket(data);
                        }
                    });
                } catch (final Throwable t) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            followupBusy = false;
                            replySend.setEnabled(true);
                            replySend.setText("Send reply");
                            Toast.makeText(MainActivity.this, t.getMessage() == null ? "Reply failed" : t.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        }, "AcrSupportReply").start();
    }

    private void askResolution() {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Was this resolved?")
                .setMessage("Let the AcreetionOS team know whether the problem is fixed.")
                .setPositiveButton("Yes, resolved", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) { setResolution(true); }
                })
                .setNegativeButton("Not yet", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) { setResolution(false); }
                })
                .setNeutralButton("Cancel", null)
                .show();
    }

    private void setResolution(final boolean resolved) {
        if (followupBusy || activeTicketId.isEmpty()) return;
        followupBusy = true;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final JSONObject res = SupportApi.setResolution(activeTicketId, activeToken, resolved);
                    final String newToken = res.optString("newToken", activeToken);
                    final JSONObject data = SupportApi.followupGet(activeTicketId, newToken);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            followupBusy = false;
                            activeToken = newToken;
                            renderTicket(data);
                            Toast.makeText(MainActivity.this, resolved ? "Marked resolved" : "Sent back to support", Toast.LENGTH_SHORT).show();
                        }
                    });
                } catch (final Throwable t) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            followupBusy = false;
                            Toast.makeText(MainActivity.this, t.getMessage() == null ? "Could not update ticket" : t.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        }, "AcrSupportResolution").start();
    }

    // ------------------------------------------------------------------
    // Help tab
    // ------------------------------------------------------------------

    private View buildHelpView() {
        Context c = this;
        ScrollView scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(UiTheme.c.bg);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout pad = new LinearLayout(c);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 26));
        scroll.addView(pad, new ScrollView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(c, 20), Ui.dp(c, 6), Ui.dp(c, 12), Ui.dp(c, 4));
        TextView title = Ui.text(c, "Help articles", 20, UiTheme.c.onSurface, true);
        head.addView(title, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        head.addView(Ui.iconButton(c, R.drawable.ic_refresh, UiTheme.c.onSurfaceVariant, 44, "Refresh help",
                new View.OnClickListener() {
                    @Override public void onClick(View v) { helpData = null; loadHelp(); }
                }));
        pad.addView(head, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        helpStatus = Ui.text(c, "Loading help…", 13, UiTheme.c.onSurfaceVariant, false);
        helpStatus.setGravity(Gravity.CENTER);
        helpStatus.setPadding(Ui.dp(c, 20), Ui.dp(c, 24), Ui.dp(c, 20), Ui.dp(c, 24));
        pad.addView(helpStatus, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        helpList = new LinearLayout(c);
        helpList.setOrientation(LinearLayout.VERTICAL);
        pad.addView(helpList, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private void loadHelp() {
        if (helpLoading) return;
        helpLoading = true;
        helpStatus.setVisibility(View.VISIBLE);
        helpStatus.setText("Loading help…");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final JSONObject json = SupportApi.help();
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            helpLoading = false;
                            helpData = json;
                            renderHelp();
                        }
                    });
                } catch (final Throwable t) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            helpLoading = false;
                            helpStatus.setVisibility(View.VISIBLE);
                            helpStatus.setText(t.getMessage() == null ? "Could not load help" : t.getMessage());
                        }
                    });
                }
            }
        }, "AcrSupportHelp").start();
    }

    private void renderHelp() {
        helpList.removeAllViews();
        JSONArray articles = helpData == null ? null : helpData.optJSONArray("articles");
        if (articles == null || articles.length() == 0) {
            helpStatus.setVisibility(View.VISIBLE);
            helpStatus.setText("No published help articles yet.");
            return;
        }
        helpStatus.setVisibility(View.GONE);
        for (int i = 0; i < articles.length(); i++) {
            JSONObject a = articles.optJSONObject(i);
            if (a == null) continue;
            LinearLayout card = Ui.card(this);
            card.setLayoutParams(cardLp(this));
            card.addView(Ui.text(this, a.optString("title", "Help"), 17, UiTheme.c.onSurface, true));
            TextView body = Ui.text(this, a.optString("body", ""), 14, UiTheme.c.onSurfaceVariant, false);
            body.setLineSpacing(Ui.dp(this, 3), 1.15f);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            blp.topMargin = Ui.dp(this, 8);
            card.addView(body, blp);
            helpList.addView(card);
        }
    }

    // ------------------------------------------------------------------
    // About tab
    // ------------------------------------------------------------------

    private View buildAboutView() {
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
        TextView t = Ui.text(c, "Acreetion Support", 22, UiTheme.c.onSurface, true);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(c, 12);
        hero.addView(t, tlp);
        TextView v = Ui.text(c, "Version 2.0 (3) · Native Material 3 app", 13, UiTheme.c.primary, true);
        v.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        vlp.topMargin = Ui.dp(c, 4);
        hero.addView(v, vlp);
        TextView b = Ui.text(c, "File support reports, follow your tickets, reply to the team and read published help directly on support.acreetionos.org. This replaces the old GeckoView web wrapper: no WebView, no GeckoView, no Google services, no analytics and no ads.", 13, UiTheme.c.onSurfaceVariant, false);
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
        SharedPreferences settings = UiTheme.settings(c);
        int mode = settings.getInt("theme_mode", 0);
        TextView system = Ui.chip(c, "System", mode == 0);
        TextView light = Ui.chip(c, "Light", mode == 1);
        TextView dark = Ui.chip(c, "Dark", mode == 2);
        system.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setThemeMode(0); }
        });
        light.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setThemeMode(1); }
        });
        dark.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setThemeMode(2); }
        });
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
        LinearLayout dynWords = new LinearLayout(c);
        dynWords.setOrientation(LinearLayout.VERTICAL);
        dynWords.addView(Ui.text(c, "Dynamic color", 15, UiTheme.c.onSurface, false));
        dynWords.addView(Ui.text(c, "Use Material You wallpaper colours on Android 12+", 12, UiTheme.c.onSurfaceVariant, false));
        dynRow.addView(dynWords, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        Switch dyn = new Switch(c);
        dyn.setChecked(settings.getBoolean("dynamic_color", true));
        dyn.setEnabled(Build.VERSION.SDK_INT >= 31);
        if (Build.VERSION.SDK_INT < 31) dyn.setAlpha(0.45f);
        dyn.setThumbTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}}, new int[]{UiTheme.c.onPrimary, UiTheme.c.outline}));
        dyn.setTrackTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}}, new int[]{UiTheme.c.primary, UiTheme.c.outlineVariant}));
        dyn.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                UiTheme.settings(MainActivity.this).edit().putBoolean("dynamic_color", isChecked).apply();
                recreate();
            }
        });
        dynRow.addView(dyn);
        pad.addView(appearance);

        LinearLayout links = Ui.card(c);
        links.setLayoutParams(cardLp(c));
        links.addView(Ui.text(c, "Service & source", 17, UiTheme.c.onSurface, true));
        TextView site = Ui.textButton(c, "Open support.acreetionos.org", UiTheme.c.primary);
        site.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openUrl("https://support.acreetionos.org/"); }
        });
        links.addView(site);
        TextView source = Ui.textButton(c, "Source code", UiTheme.c.primary);
        source.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                openUrl("https://github.com/AcreetionOS-Code/acreetionos-code.github.io/tree/main/source/acreetion-support");
            }
        });
        links.addView(source);
        String discord = config == null ? "" : config.optString("discordUrl", "");
        if (!discord.isEmpty()) {
            TextView d = Ui.textButton(c, "Community Discord", UiTheme.c.primary);
            d.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openUrl(discord); }
            });
            links.addView(d);
        }
        pad.addView(links);
        return scroll;
    }

    private void setThemeMode(int mode) {
        UiTheme.settings(this).edit().putInt("theme_mode", mode).apply();
        recreate();
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Throwable t) {
            Toast.makeText(this, "No browser available", Toast.LENGTH_SHORT).show();
        }
    }
}
