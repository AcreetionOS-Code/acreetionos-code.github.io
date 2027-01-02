package org.acreetionos.mobile.account;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;

/** Material 3 colour scheme, theme preference and window chrome. */
public final class UiTheme {
    public static final class Palette {
        public int bg, surface, container, containerHigh, containerHighest;
        public int onSurface, onSurfaceVariant, outline, outlineVariant;
        public int primary, onPrimary, primaryContainer, onPrimaryContainer;
        public int secondary, onSecondary, secondaryContainer, onSecondaryContainer;
        public int error, onError, errorContainer, onErrorContainer;
        public int scrim, black, white;
    }

    public static Palette c = new Palette();
    public static boolean dynamicUsed = false;

    private UiTheme() {}

    public static SharedPreferences settings(Context ctx) {
        return ctx.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    public static boolean isNight(Context ctx) {
        int mode = settings(ctx).getInt("theme_mode", 0);
        if (mode == 1) return false;
        if (mode == 2) return true;
        int uiMode = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return uiMode == Configuration.UI_MODE_NIGHT_YES;
    }

    private static int sysColor(Context ctx, String name, int fallback) {
        int id = ctx.getResources().getIdentifier(name, "color", "android");
        if (id == 0) return fallback;
        try {
            return ctx.getColor(id);
        } catch (Throwable t) {
            return fallback;
        }
    }

    public static void apply(Activity a) {
        boolean night = isNight(a);
        boolean dynamic = settings(a).getBoolean("dynamic_color", true);
        Palette p = new Palette();
        dynamicUsed = false;
        if (Build.VERSION.SDK_INT >= 31 && dynamic) {
            String a1 = night ? "system_accent1_200" : "system_accent1_600";
            String a1c = night ? "system_accent1_800" : "system_accent1_0";
            String a1pc = night ? "system_accent1_700" : "system_accent1_100";
            String a1opc = night ? "system_accent1_100" : "system_accent1_900";
            String a2 = night ? "system_accent2_200" : "system_accent2_600";
            String a2c = night ? "system_accent2_800" : "system_accent2_100";
            String a2pc = night ? "system_accent2_700" : "system_accent2_100";
            String a2opc = night ? "system_accent2_100" : "system_accent2_900";
            String n0 = night ? "system_neutral1_900" : "system_neutral1_50";
            String n1 = night ? "system_neutral1_800" : "system_neutral1_100";
            String n2 = night ? "system_neutral1_700" : "system_neutral1_200";
            String n3 = night ? "system_neutral1_600" : "system_neutral1_300";
            String on = night ? "system_neutral1_50" : "system_neutral1_900";
            String onVar = night ? "system_neutral1_200" : "system_neutral1_700";
            String out = night ? "system_neutral1_500" : "system_neutral1_500";
            String outVar = night ? "system_neutral1_600" : "system_neutral1_300";
            int probe = sysColor(a, "system_accent1_600", 0);
            if (probe != 0) {
                dynamicUsed = true;
                p.primary = sysColor(a, a1, 0xFF6750A4);
                p.onPrimary = sysColor(a, a1c, 0xFFFFFFFF);
                p.primaryContainer = sysColor(a, a1pc, 0xFFEADDFF);
                p.onPrimaryContainer = sysColor(a, a1opc, 0xFF21005D);
                p.secondary = sysColor(a, a2, 0xFF625B71);
                p.onSecondary = sysColor(a, a2c, 0xFFFFFFFF);
                p.secondaryContainer = sysColor(a, a2pc, 0xFFE8DEF8);
                p.onSecondaryContainer = sysColor(a, a2opc, 0xFF1D192B);
                p.bg = sysColor(a, n0, night ? 0xFF141218 : 0xFFFEF7FF);
                p.surface = p.bg;
                p.container = sysColor(a, n1, night ? 0xFF211F26 : 0xFFF3EDF7);
                p.containerHigh = sysColor(a, n2, night ? 0xFF2B2930 : 0xFFECE6F0);
                p.containerHighest = sysColor(a, n3, night ? 0xFF36343B : 0xFFE6E0E9);
                p.onSurface = sysColor(a, on, night ? 0xFFE6E0E9 : 0xFF1D1B20);
                p.onSurfaceVariant = sysColor(a, onVar, night ? 0xFFCAC4D0 : 0xFF49454F);
                p.outline = sysColor(a, out, 0xFF79747E);
                p.outlineVariant = sysColor(a, outVar, night ? 0xFF49454F : 0xFFCAC4D0);
            }
        }
        if (!dynamicUsed) {
            if (night) {
                p.bg = 0xFF141218;
                p.surface = 0xFF141218;
                p.container = 0xFF211F26;
                p.containerHigh = 0xFF2B2930;
                p.containerHighest = 0xFF36343B;
                p.onSurface = 0xFFE6E0E9;
                p.onSurfaceVariant = 0xFFCAC4D0;
                p.outline = 0xFF938F99;
                p.outlineVariant = 0xFF49454F;
                p.primary = 0xFFD0BCFF;
                p.onPrimary = 0xFF381E72;
                p.primaryContainer = 0xFF4F378B;
                p.onPrimaryContainer = 0xFFEADDFF;
                p.secondary = 0xFFCCC2DC;
                p.onSecondary = 0xFF332D41;
                p.secondaryContainer = 0xFF4A4458;
                p.onSecondaryContainer = 0xFFE8DEF8;
            } else {
                p.bg = 0xFFFEF7FF;
                p.surface = 0xFFFEF7FF;
                p.container = 0xFFF3EDF7;
                p.containerHigh = 0xFFECE6F0;
                p.containerHighest = 0xFFE6E0E9;
                p.onSurface = 0xFF1D1B20;
                p.onSurfaceVariant = 0xFF49454F;
                p.outline = 0xFF79747E;
                p.outlineVariant = 0xFFCAC4D0;
                p.primary = 0xFF6750A4;
                p.onPrimary = 0xFFFFFFFF;
                p.primaryContainer = 0xFFEADDFF;
                p.onPrimaryContainer = 0xFF21005D;
                p.secondary = 0xFF625B71;
                p.onSecondary = 0xFFFFFFFF;
                p.secondaryContainer = 0xFFE8DEF8;
                p.onSecondaryContainer = 0xFF1D192B;
            }
        }
        p.error = night ? 0xFFF2B8B5 : 0xFFB3261E;
        p.onError = night ? 0xFF601410 : 0xFFFFFFFF;
        p.errorContainer = night ? 0xFF8C1D18 : 0xFFF9DEDC;
        p.onErrorContainer = night ? 0xFFF9DEDC : 0xFF410E0B;
        p.scrim = 0x99000000;
        p.black = 0xFF000000;
        p.white = 0xFFFFFFFF;
        c = p;

        Window w = a.getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            w.setNavigationBarContrastEnforced(false);
            w.setStatusBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                w.setDecorFitsSystemWindows(false);
            } catch (Throwable ignored) {}
        }
        w.setBackgroundDrawable(new ColorDrawable(p.bg));
        setLightSystemBars(a, !night);
    }

    public static void setLightSystemBars(Activity a, boolean lightIcons) {
        Window w = a.getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                WindowInsetsController ctl = w.getInsetsController();
                if (ctl != null) {
                    int appearance = lightIcons ? WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS : 0;
                    ctl.setSystemBarsAppearance(appearance,
                            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                }
            } catch (Throwable ignored) {}
        } else {
            View decor = w.getDecorView();
            int flags = decor.getSystemUiVisibility();
            if (lightIcons) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            } else {
                flags &= ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
            }
            decor.setSystemUiVisibility(flags);
        }
    }

    private static int dpPx(Context c, float dp) {
        return Math.round(dp * c.getResources().getDisplayMetrics().density);
    }

    /** Edge-to-edge with status/navigation bar insets applied as padding to the root view. */
    public static void edgeToEdge(Activity a, View root, boolean lightSystemBars) {
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                            | WindowInsets.Type.displayCutout());
                    v.setPadding(0, bars.top, 0, Math.max(bars.bottom, dpPx(v.getContext(), 28)));
                    return insets;
                }
            });
            root.requestApplyInsets();
        } else {
            a.getWindow().setStatusBarColor(c.bg);
            a.getWindow().setNavigationBarColor(c.bg);
        }
    }
}
