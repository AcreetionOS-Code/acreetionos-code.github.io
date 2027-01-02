package org.acreetionos.mobile.account;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared Material 3 style primitives built from the platform SDK. */
public final class Ui {
    private Ui() {}

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static Drawable rounded(int color, float radiusDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static Drawable outlined(int fill, int strokeColor, float radiusDp, float strokeDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        g.setStroke(dp(c, strokeDp), strokeColor);
        return g;
    }

    public static Drawable oval(int color, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    public static Drawable ripple(Drawable content, int rippleColor) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, null);
    }

    public static Drawable rippleOval(int fill, int rippleColor, Context c) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), oval(fill, c), null);
    }

    public static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setLineSpacing(dp(c, 2), 1f);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(rounded(UiTheme.c.container, 24, c));
        int p = dp(c, 18);
        l.setPadding(p, p, p, p);
        return l;
    }

    public static TextView filledButton(Context c, String label) {
        TextView b = text(c, label, 14, UiTheme.c.onPrimary, true);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(c, 48));
        b.setPadding(dp(c, 24), dp(c, 12), dp(c, 24), dp(c, 12));
        b.setClickable(true);
        b.setFocusable(true);
        b.setBackground(ripple(rounded(UiTheme.c.primary, 24, c), 0x33FFFFFF));
        return b;
    }

    public static TextView tonalButton(Context c, String label) {
        TextView b = text(c, label, 14, UiTheme.c.onSecondaryContainer, true);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(c, 48));
        b.setPadding(dp(c, 22), dp(c, 12), dp(c, 22), dp(c, 12));
        b.setClickable(true);
        b.setFocusable(true);
        b.setBackground(ripple(rounded(UiTheme.c.secondaryContainer, 24, c), 0x22000000));
        return b;
    }

    public static TextView textButton(Context c, String label, int color) {
        TextView b = text(c, label, 14, color, true);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(c, 40));
        b.setPadding(dp(c, 12), dp(c, 8), dp(c, 12), dp(c, 8));
        b.setClickable(true);
        b.setFocusable(true);
        b.setBackground(ripple(rounded(Color.TRANSPARENT, 20, c), 0x22000000));
        return b;
    }

    public static TextView chip(Context c, String label, boolean selected) {
        TextView b = text(c, label, 13, selected ? UiTheme.c.onSecondaryContainer : UiTheme.c.onSurfaceVariant, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 8));
        b.setClickable(true);
        b.setFocusable(true);
        // The ripple's content shape is refreshed when selection changes.
        setChipStyle(b, c, selected);
        return b;
    }

    public static void setChipStyle(TextView b, Context c, boolean selected) {
        Drawable content = selected
                ? rounded(UiTheme.c.secondaryContainer, 18, c)
                : outlined(Color.TRANSPARENT, UiTheme.c.outlineVariant, 18, 1, c);
        b.setBackground(ripple(content, 0x22000000));
        b.setTextColor(selected ? UiTheme.c.onSecondaryContainer : UiTheme.c.onSurfaceVariant);
    }

    public static ImageButton iconButton(Context c, int iconRes, int tint, int sizeDp, String desc, View.OnClickListener l) {
        ImageButton b = new ImageButton(c);
        b.setImageResource(iconRes);
        b.setColorFilter(tint);
        b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int pad = dp(c, 12);
        b.setPadding(pad, pad, pad, pad);
        b.setBackground(rippleOval(Color.TRANSPARENT, 0x22000000, c));
        b.setContentDescription(desc);
        b.setOnClickListener(l);
        b.setLayoutParams(new ViewGroup.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return b;
    }

    public static ImageView iconView(Context c, int iconRes, int tint, int sizeDp) {
        ImageView v = new ImageView(c);
        v.setImageResource(iconRes);
        v.setColorFilter(tint);
        v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        v.setLayoutParams(new ViewGroup.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return v;
    }

    public static View spacer(Context c, int heightDp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, heightDp)));
        return v;
    }

    public static View hSpacer(Context c, int widthDp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, widthDp), 1));
        return v;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(UiTheme.c.outlineVariant);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 0.7f))));
        return v;
    }

    public static class MaterialField extends LinearLayout {
        public final EditText input;

        public MaterialField(Context c, String label, String hint, String value, boolean password) {
            super(c);
            setOrientation(VERTICAL);
            setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView lab = text(c, label, 12, UiTheme.c.onSurfaceVariant, true);
            addView(lab);
            input = new EditText(c);
            input.setHint(hint);
            if (value != null) input.setText(value);
            input.setSingleLine(true);
            input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            input.setTextColor(UiTheme.c.onSurface);
            input.setHintTextColor(UiTheme.c.onSurfaceVariant);
            input.setIncludeFontPadding(false);
            input.setPadding(dp(c, 14), dp(c, 13), dp(c, 14), dp(c, 13));
            if (password) {
                input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            } else {
                input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            }
            input.setBackground(outlined(UiTheme.c.surface,
                    UiTheme.c.outline, 12, 1, c));
            input.setOnFocusChangeListener(new OnFocusChangeListener() {
                @Override public void onFocusChange(View v, boolean hasFocus) {
                    input.setBackground(outlined(UiTheme.c.surface,
                            hasFocus ? UiTheme.c.primary : UiTheme.c.outline,
                            12, hasFocus ? 2 : 1, c));
                }
            });
            LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(c, 6);
            addView(input, lp);
        }

        public String value() {
            return input.getText() == null ? "" : input.getText().toString().trim();
        }

        public void setErrorText(String s) {
            input.setError(s);
        }
    }

    public static MaterialField field(Context c, String label, String hint, String value, boolean password) {
        return new MaterialField(c, label, hint, value, password);
    }

    public static void setMargins(View v, int l, int t, int r, int b) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) lp).setMargins(l, t, r, b);
        }
    }

    public static void setTopMargin(View v, int top) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) lp).topMargin = top;
        }
    }

    public static FrameLayout.LayoutParams matchWrap() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static String ellipsize(String s, int max) {
        if (s == null) return "";
        if (s.length() <= max) return s;
        return s.substring(0, Math.max(0, max - 1)) + "\u2026";
    }

    public static boolean empty(String s) {
        return s == null || TextUtils.isEmpty(s.trim());
    }
}
