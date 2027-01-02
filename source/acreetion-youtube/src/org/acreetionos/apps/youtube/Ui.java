package org.acreetionos.apps.youtube;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Tiny Material-ish UI helpers so the app stays dependency-light and native. */
public class Ui {
    public static final int BG = 0xFF0B0B0D;
    public static final int CARD = 0xFF17191D;
    public static final int CARD2 = 0xFF242830;
    public static final int FG = 0xFFF2F3F5;
    public static final int MUTED = 0xFFA9B0BA;
    public static final int ACCENT = 0xFF3DDC97;
    public static final int ACCENT_DARK = 0xFF062D17;
    public static final int RED = 0xFFFF4D4D;

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable round(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static GradientDrawable roundStroke(Context c, int color, int stroke, float radiusDp) {
        GradientDrawable g = round(c, color, radiusDp);
        g.setStroke(dp(c, 1), stroke);
        return g;
    }

    public static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setLineSpacing(0, 1.12f);
        return t;
    }

    public static TextView button(Context c, String label, boolean primary) {
        TextView b = text(c, label, 15f, primary ? ACCENT_DARK : FG, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        b.setMinHeight(dp(c, 46));
        b.setClickable(true);
        b.setFocusable(true);
        b.setBackground(round(c, primary ? ACCENT : CARD2, 10));
        return b;
    }

    public static View spacer(Context c, int heightDp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(c, heightDp)));
        return v;
    }

    /** Add a YouTube-style video card to a vertical LinearLayout. */
    public static void addVideoCard(Activity activity, LinearLayout parent, final Video v, final View.OnClickListener onClick) {
        if (activity == null || parent == null || v == null) return;
        final Context c = activity;
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 12));
        card.setBackground(round(c, CARD, 12));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = dp(c, 10);
        card.setLayoutParams(clp);
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(onClick);

        int screenW = c.getResources().getDisplayMetrics().widthPixels - dp(c, 48);
        if (screenW < dp(c, 160)) screenW = dp(c, 160);
        int thumbH = Math.round(screenW * 9f / 16f);

        android.widget.FrameLayout frame = new android.widget.FrameLayout(c);
        frame.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, thumbH));
        frame.setBackground(round(c, CARD2, 8));

        ImageView iv = new ImageView(c);
        iv.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(iv);
        ImgLoader.load(iv, v.id);

        if (v.durationText != null && !v.durationText.isEmpty()) {
            TextView dur = text(c, v.durationText, 12f, Color.WHITE, true);
            dur.setPadding(dp(c, 6), dp(c, 2), dp(c, 6), dp(c, 2));
            dur.setBackground(round(c, 0xCC000000, 5));
            android.widget.FrameLayout.LayoutParams dlp = new android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT);
            dlp.gravity = Gravity.BOTTOM | Gravity.END;
            dlp.setMargins(0, 0, dp(c, 6), dp(c, 6));
            frame.addView(dur, dlp);
        }
        card.addView(frame);
        card.addView(spacer(c, 8));

        TextView title = text(c, v.title == null || v.title.isEmpty() ? "Untitled" : v.title, 15.5f, FG, true);
        title.setMaxLines(2);
        card.addView(title);
        card.addView(spacer(c, 4));

        StringBuilder meta = new StringBuilder();
        if (v.channel != null && !v.channel.isEmpty()) meta.append(v.channel);
        if (v.views >= 0) {
            if (meta.length() > 0) meta.append("  •  ");
            meta.append(YouTubeApi.formatCount(v.views)).append(" views");
        }
        if (meta.length() > 0) {
            TextView m = text(c, meta.toString(), 12.5f, MUTED, false);
            m.setMaxLines(1);
            card.addView(m);
        }
        if (v.description != null && !v.description.trim().isEmpty()) {
            String raw = v.description.trim();
            try {
                android.text.Spanned sp = android.text.Html.fromHtml(raw, android.text.Html.FROM_HTML_MODE_LEGACY);
                raw = sp == null ? raw : sp.toString();
            } catch (Throwable ignored) {}
            String d = raw.trim().replace('\n', ' ');
            if (d.length() > 120) d = d.substring(0, 120) + "…";
            TextView ds = text(c, d, 12f, MUTED, false);
            ds.setMaxLines(2);
            ds.setPadding(0, dp(c, 4), 0, 0);
            card.addView(ds);
        }
        parent.addView(card);
    }

    /** Add a channel row (for the official YouTube subscriptions list). */
    public static void addChannelCard(android.app.Activity activity, LinearLayout parent, final YouTubeApi.Channel ch, final View.OnClickListener onClick) {
        if (activity == null || parent == null || ch == null) return;
        final Context c = activity;
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        row.setBackground(round(c, CARD, 12));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(c, 8);
        row.setLayoutParams(rlp);
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(onClick);
        ImageView iv = new ImageView(c);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 54), dp(c, 54)));
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackground(round(c, CARD2, 27));
        ImgLoader.loadUrl(iv, ch.thumbUrl);
        row.addView(iv);
        TextView name = text(c, ch.name == null || ch.name.isEmpty() ? ch.id : ch.name, 15.5f, FG, true);
        name.setPadding(dp(c, 12), 0, 0, 0);
        name.setMaxLines(2);
        row.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView arrow = text(c, "›", 22f, MUTED, false);
        row.addView(arrow);
        parent.addView(row);
    }
}
