package com.leha.museleha;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.Toast;
import android.widget.TextView;

import java.util.List;
import java.util.function.Consumer;

/**
 * Single-scale UI design system (1.9.7): programmatic UI, no androidx, no
 * layout XML. One token set for every screen (menu included — there is no
 * compact second scale): Menu-density scale on EVERY screen (Ha 25/12: other pages
 * compact like the Menu sheet, not Menu enlarged to them):
 * page margin 12dp, header 48dp, page title 16sp, section 10.5sp,
 * setting row min 44dp, icon box 30dp, row text 13.5sp,
 * secondary/subtext 9sp Inter Light pale grey (Ha 27/12:
 * "chữ phụ xám nhỏ thôi"), input/primary button 44dp, field label 12sp,
 * radio/touch min 44dp, card radius 16dp, button/input radius 12dp,
 * 4dp spacing unit. Light bg #F5F6FA / dark bg #0F1117 (existing palette,
 * see colour methods below). Every action is a vector icon + Vietnamese
 * label. Font (1.9.16): Inter Regular/Medium/SemiBold/Bold,
 * bundled subset Latin+Vietnamese (SIL OFL 1.1, see
 * android/FONT-LICENSE.txt + FONT-PROVENANCE.md), full Vietnamese
 * diacritics, with system fallback only if loading fails.
 */
public final class Ui {
    private Ui() {}

    // ---------- tokens (1.9.7, single scale — shared by all screens) ----------
    /** 4dp spacing unit; every gap/padding is a multiple of this. */
    public static final int SPACING_DP = 4;
    public static final int PAGE_MARGIN_DP = 12;
    public static final int HEADER_HEIGHT_DP = 48;
    public static final float PAGE_TITLE_SP = 16f;
    public static final float SECTION_SP = 10.5f;
    public static final int SETTING_ROW_MIN_DP = 44;
    /** Two-line row (title + secondary): 44dp clipped the secondary
     *  baseline/diacritics in 1.9.9; 52dp fits 13.5sp + 11.5sp lines. */
    public static final int TWO_LINE_ROW_MIN_DP = 52;
    public static final int ICON_BOX_DP = 30;
    public static final int ICON_GLYPH_DP = 17;
    public static final float ROW_TEXT_SP = 13.5f;
    /** Subtext (chữ phụ): 9sp Inter Light, pale grey. */
    public static final float SECONDARY_SP = 9f;
    public static final int INPUT_HEIGHT_DP = 44;
    public static final int PRIMARY_BUTTON_HEIGHT_DP = 44;
    public static final float FIELD_LABEL_SP = 12f;
    /** Minimum touch target for radios, checkboxes, pills, icon buttons. */
    public static final int TOUCH_MIN_DP = 44;
    public static final int RADIO_TOUCH_MIN_DP = TOUCH_MIN_DP;
    public static final int RADIUS_CARD = 16;
    public static final int RADIUS_BUTTON = 12;
    public static final int RADIUS_INPUT = 12;
    public static final int RADIUS_ICON = 10;
    public static final int RADIUS_PILL = 999;
    // Brand palette 1.9.16 (docs/brand/board-1): Navy #0A1A54,
    // Blue #0047D6 accent, Cyan #00B2EB sparing, Ink #101626,
    // bg #F6F7FA. Mono/warm/midnight user themes unchanged.
    public static final int BG_LIGHT = 0xFFF6F7FA;
    public static final int BG_DARK = 0xFF0D111C;
    public static final int SURFACE_LIGHT = 0xFFFFFFFF;
    public static final int SURFACE_DARK = 0xFF181E2E;
    public static final int ACCENT_LIGHT = 0xFF0047D6;
    public static final int ACCENT_DARK = 0xFF5B9BFF;
    public static final int TEXT_LIGHT = 0xFF101626;
    public static final int TEXT_DARK = 0xFFF0F4FA;
    public static final int MUTED_LIGHT = 0xFF6B7488;
    public static final int MUTED_DARK = 0xFFA3ADC0;
    /** Subtext grey: paler than muted (light) / dimmer (dark),
     *  so titles stand out. Light #8A93A6 on white, dark
     *  #8B96AC on #181E2E. */
    public static final int SUBTEXT_LIGHT = 0xFF8A93A6;
    public static final int SUBTEXT_DARK = 0xFF8B96AC;
    public static final int DIVIDER_LIGHT = 0xFFE4E8F0;
    public static final int DIVIDER_DARK = 0xFF2A3246;

    public static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    /**
     * Manual theme override ("themeMode": system/light/dark in Store
     * settings) on top of the system night mode. No AppCompat: Ui.night()
     * is the single source every colour reads, so flipping the override
     * and rebuilding the chrome re-themes in place — the WebView and its
     * draft are never touched.
     */
    // Short-lived cache: colour tokens call night() constantly while
    // building a screen, and Store settings are a JSON file. 750ms is
    // long enough to cover a build burst, short enough that a toggle in
    // another process is picked up on the next screen build.
    private static volatile String cachedThemeMode;
    private static volatile long cachedThemeAt;

    public static boolean night(Context ctx) {
        long now = System.currentTimeMillis();
        String mode = cachedThemeMode;
        if (mode == null || now - cachedThemeAt > 750) {
            mode = Store.settingString(ctx, "themeMode", "system");
            cachedThemeMode = mode;
            cachedThemeAt = now;
        }
        if ("dark".equals(mode) || "midnight".equals(mode)) return true;
        if ("light".equals(mode) || "mono".equals(mode)
                || "warm".equals(mode)) return false;
        return (ctx.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    /** Flip light/dark (persisted). Returns the new night state. */
    public static boolean toggleTheme(Context ctx) {
        boolean toDark = !night(ctx);
        Store.putSetting(ctx, "themeMode", toDark ? "dark" : "light");
        cachedThemeMode = toDark ? "dark" : "light";
        cachedThemeAt = System.currentTimeMillis();
        return toDark;
    }

    public static String themeMode(Context ctx) {
        night(ctx); // refresh cache
        return cachedThemeMode == null ? "system" : cachedThemeMode;
    }
    public static void setThemeMode(Context ctx, String mode) {
        Store.putSetting(ctx, "themeMode", mode);
        cachedThemeMode = mode;
        cachedThemeAt = System.currentTimeMillis();
    }
    public static String themeName(Context ctx) {
        switch (themeMode(ctx)) {
            case "light": return "Sáng";
            case "dark": return "Tối";
            case "mono": return "Mono";
            case "warm": return "Warm";
            case "midnight": return "Midnight";
            default: return "Hệ thống";
        }
    }
    private static boolean is(Context ctx, String m) {
        return m.equals(themeMode(ctx));
    }
    public static int accent(Context ctx) {
        if (is(ctx, "mono")) return 0xFF111111;
        if (is(ctx, "warm")) return 0xFFB3541E;
        if (is(ctx, "midnight")) return 0xFF7C9CFF;
        return night(ctx) ? 0xFF5B9BFF : 0xFF0047D6;
    }
    /** Selected account/tab: SOLID brand Blue cell, white text
     *  (Ha 27/12: pale selected bg was unreadable). Same in
     *  light/dark; white on #0047D6 = 7.31:1. */
    public static int selectedBg() { return 0xFF0047D6; }
    public static int accentSoft(Context ctx) {
        if (is(ctx, "mono")) return 0xFFE8E8E8;
        if (is(ctx, "warm")) return 0xFFF7E3D3;
        if (is(ctx, "midnight")) return 0xFF1B2748;
        return night(ctx) ? 0xFF1A2650 : 0xFFE8F0FF;
    }
    public static int bg(Context ctx) {
        if (is(ctx, "mono")) return 0xFFF4F4F4;
        if (is(ctx, "warm")) return 0xFFFAF3EA;
        if (is(ctx, "midnight")) return 0xFF070B18;
        return night(ctx) ? 0xFF0D111C : 0xFFF6F7FA;
    }
    public static int surface(Context ctx) {
        if (is(ctx, "mono")) return 0xFFFFFFFF;
        if (is(ctx, "warm")) return 0xFFFFFBF5;
        if (is(ctx, "midnight")) return 0xFF0E1528;
        return night(ctx) ? 0xFF181E2E : 0xFFFFFFFF;
    }
    public static int surfaceMuted(Context ctx) {
        if (is(ctx, "mono")) return 0xFFEDEDED;
        if (is(ctx, "warm")) return 0xFFF3E7D8;
        if (is(ctx, "midnight")) return 0xFF16203C;
        return night(ctx) ? 0xFF1F2739 : 0xFFEEF0F5;
    }
    public static int dividerColor(Context ctx) {
        if (is(ctx, "mono")) return 0xFFDDDDDD;
        if (is(ctx, "warm")) return 0xFFEBDCC8;
        if (is(ctx, "midnight")) return 0xFF22315C;
        return night(ctx) ? 0xFF2A3246 : 0xFFE4E8F0;
    }
    public static int text(Context ctx) {
        if (is(ctx, "mono")) return 0xFF111111;
        if (is(ctx, "warm")) return 0xFF2B1D12;
        if (is(ctx, "midnight")) return 0xFFEAF0FF;
        return night(ctx) ? 0xFFF0F4FA : 0xFF101626;
    }
    public static int muted(Context ctx) {
        if (is(ctx, "mono")) return 0xFF666666;
        if (is(ctx, "warm")) return 0xFF8A6F57;
        if (is(ctx, "midnight")) return 0xFF93A7D4;
        return night(ctx) ? MUTED_DARK : MUTED_LIGHT;
    }
    /** Pale grey for subtext only (icons/sections keep muted). */
    public static int subtextColor(Context ctx) {
        if (is(ctx, "mono")) return 0xFF8A8A8A;
        if (is(ctx, "warm")) return 0xFFA68B6E;
        if (is(ctx, "midnight")) return 0xFF7E90B8;
        return night(ctx) ? SUBTEXT_DARK : SUBTEXT_LIGHT;
    }
    public static int danger(Context ctx) { return night(ctx) ? 0xFFFF8A80 : 0xFFC62828; }
    public static int success(Context ctx) { return night(ctx) ? 0xFF69D58C : 0xFF1E8E4F; }
    public static int warning(Context ctx) { return night(ctx) ? 0xFFFFC46B : 0xFFB26A00; }
    /** Text on filled accent: white on light accent, near-black
     *  on the brighter dark-theme accent (contrast >= 6:1). */
    public static int onAccent(Context ctx) {
        return night(ctx) ? 0xFF0D111C : Color.WHITE;
    }

    // Back-compat names used across the app.
    public static int textColor(Context ctx) { return text(ctx); }
    public static int secondaryTextColor(Context ctx) { return muted(ctx); }
    public static int cardColor(Context ctx) { return surface(ctx); }

    /** Status/navigation bars follow the manual override, not just system. */
    public static void applyWindowChrome(Activity activity) {
        try {
            Window w = activity.getWindow();
            w.setStatusBarColor(bg(activity));
            w.setNavigationBarColor(bg(activity));
            int flags = w.getDecorView().getSystemUiVisibility();
            if (night(activity)) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            } else {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            w.getDecorView().setSystemUiVisibility(flags);
        } catch (Exception ignored) {
        }
    }

    public static int themeColor(Context ctx, int attr, int fallback) {
        TypedValue tv = new TypedValue();
        if (ctx.getTheme().resolveAttribute(attr, tv, true)) {
            if (tv.type >= TypedValue.TYPE_FIRST_COLOR_INT
                    && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                return tv.data;
            }
            if (tv.resourceId != 0) {
                try { return ctx.getColor(tv.resourceId); } catch (Exception ignored) {}
            }
        }
        return fallback;
    }

    // ---------- font ----------
    private static Typeface fontRegular;
    private static Typeface fontLight;
    private static Typeface fontMedium;
    private static Typeface fontSemibold;
    private static Typeface fontBold;
    private static boolean fontTried;

    private static void loadFonts(Context ctx) {
        if (fontTried) return;
        fontTried = true;
        try {
            fontRegular = ctx.getResources()
                    .getFont(R.font.inter_regular);
            fontLight = ctx.getResources()
                    .getFont(R.font.inter_light);
            fontMedium = ctx.getResources()
                    .getFont(R.font.inter_medium);
            fontSemibold = ctx.getResources()
                    .getFont(R.font.inter_semibold);
            fontBold = ctx.getResources()
                    .getFont(R.font.inter_bold);
        } catch (Exception ignored) {
            fontLight = null;
            fontRegular = null;
            fontMedium = null;
            fontSemibold = null;
            fontBold = null;
        }
    }

    /** Inter Regular (false) / SemiBold (true: headings). */
    public static Typeface font(Context ctx, boolean semibold) {
        loadFonts(ctx);
        Typeface f = semibold ? fontSemibold : fontRegular;
        if (f != null) return f;
        return semibold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
    }

    /** Inter Light: LEHA wordmark only. */
    public static Typeface fontLight(Context ctx) {
        loadFonts(ctx);
        return fontLight != null ? fontLight : font(ctx, false);
    }

    /** Inter Medium: row titles, values. */
    public static Typeface fontMedium(Context ctx) {
        loadFonts(ctx);
        return fontMedium != null ? fontMedium
                : font(ctx, true);
    }

    /**
     * Toast in Inter (Ha 27/12: font everywhere, no
     * system-font leftovers). Same signature as Toast.makeText
     * so call sites keep .show(). Custom view pill; falls back
     * to the system toast if the platform rejects it.
     */
    public static Toast toast(Context ctx, CharSequence text, int duration) {
        try {
            TextView tv = new TextView(ctx);
            tv.setText(text);
            tv.setTypeface(font(ctx, false));
            tv.setTextSize(ROW_TEXT_SP);
            tv.setTextColor(Color.WHITE);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(ctx, 16), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10));
            tv.setBackground(rounded(0xE6101626, dp(ctx, RADIUS_PILL)));
            tv.setMaxWidth(ctx.getResources().getDisplayMetrics().widthPixels
                    - dp(ctx, 48));
            Toast t = new Toast(ctx);
            t.setView(tv);
            t.setDuration(duration);
            t.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL,
                    0, dp(ctx, 72));
            return t;
        } catch (Exception e) {
            return Toast.makeText(ctx, text, duration);
        }
    }

    /**
     * Force Inter on every text-bearing view in a tree
     * (dialog/sheet content built outside Ui helpers included).
     * Bold views keep a bold weight; everything else Regular,
     * except views already carrying a bundled font.
     */
    public static void applyFont(Context ctx, View root) {
        if (root == null) return;
        if (root instanceof TextView) {
            TextView tv = (TextView) root;
            Typeface cur = tv.getTypeface();
            boolean bold = cur != null
                    && (cur.getStyle() & Typeface.BOLD) != 0;
            boolean bundled = cur == fontRegular || cur == fontLight
                    || cur == fontMedium || cur == fontSemibold
                    || cur == fontBold;
            if (!bundled) {
                tv.setTypeface(bold ? font(ctx, true) : font(ctx, false));
            }
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                applyFont(ctx, g.getChildAt(i));
            }
        }
    }

    /** Inter Bold: account names, token badge, numbers. */
    public static Typeface fontBold(Context ctx) {
        loadFonts(ctx);
        return fontBold != null ? fontBold : Typeface.DEFAULT_BOLD;
    }

    // ---------- shapes ----------
    public static GradientDrawable rounded(int color, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    public static GradientDrawable roundedTop(int color, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(color);
        d.setCornerRadii(new float[]{radiusPx, radiusPx, radiusPx, radiusPx,
                0, 0, 0, 0});
        return d;
    }

    public static GradientDrawable circle(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    public static GradientDrawable ring(Context ctx, int strokeColor, int strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(Color.TRANSPARENT);
        d.setStroke(dp(ctx, strokeDp), strokeColor);
        return d;
    }

    /** Bounded rounded-rect ripple, never an unbounded oval. */
    public static RippleDrawable boundedRipple(Context ctx, int baseColor, int radiusDp) {
        float r = dp(ctx, radiusDp);
        return new RippleDrawable(ColorStateList.valueOf(dividerColor(ctx)),
                rounded(baseColor, r), rounded(Color.WHITE, r));
    }

    private static RippleDrawable ripple(Context ctx, int baseColor, float radiusPx) {
        return new RippleDrawable(ColorStateList.valueOf(dividerColor(ctx)),
                rounded(baseColor, radiusPx), rounded(Color.WHITE, radiusPx));
    }

    // ---------- icons + labels ----------
    /** Vector icon (res/drawable/ic_*.xml) tinted, square sizeDp. */
    public static ImageView icon(Context ctx, int resId, int tint, int sizeDp) {
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(resId);
        iv.setColorFilter(tint);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int s = dp(ctx, sizeDp);
        iv.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        return iv;
    }

    public static ImageView icon(Context ctx, int resId, int tint) {
        return icon(ctx, resId, tint, ICON_GLYPH_DP);
    }

    /** Original MuseLEHA logo (script-M, original colours, never tinted).
     *  FIT_CENTER (contain, never crop/cover) + ~14% inset padding on
     *  every side so the mark is never clipped by its container/ring. */
    public static ImageView logo(Context ctx, int sizeDp) {
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(R.drawable.logo_final);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setAdjustViewBounds(false);
        int pad = Math.max(2, Math.round(dp(ctx, sizeDp) * 0.14f));
        iv.setPadding(pad, pad, pad, pad);
        iv.setContentDescription("MuseLEHA");
        int s = dp(ctx, sizeDp);
        iv.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        return iv;
    }

    /** Horizontal brand lockup (board 2): original script-M mark
     *  + Muse (navy/white) LEHA (blue/cyan), ~40dp tall. */
    public static LinearLayout brandHeader(Context ctx) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(ctx, PAGE_MARGIN_DP), dp(ctx, 2),
                dp(ctx, PAGE_MARGIN_DP), dp(ctx, 6));
        ImageView mark = new ImageView(ctx);
        mark.setImageResource(R.drawable.logo_foreground);
        mark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mark.setContentDescription("MuseLEHA");
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                dp(ctx, 52), dp(ctx, 36));
        mlp.setMargins(0, 0, dp(ctx, 8), 0);
        row.addView(mark, mlp);
        TextView muse = label(ctx, "Muse", 20f,
                night(ctx) ? 0xFFFFFFFF : 0xFF0A1A54, false);
        muse.setTypeface(fontBold(ctx));
        // Board v4: LEHA ~half size, baseline aligned with Muse.
        TextView leha = label(ctx, "LEHA", 10f,
                night(ctx) ? 0xFF00B2EB : 0xFF0047D6, false);
        leha.setTypeface(fontLight(ctx));
        row.addView(muse);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.gravity = Gravity.BOTTOM;
        llp.setMargins(dp(ctx, 1), 0, 0, dp(ctx, 1));
        row.addView(leha, llp);
        return row;
    }

    public static TextView label(Context ctx, String text, float sp, int color, boolean bold) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setTypeface(font(ctx, bold));
        // Tabular figures where the font supports them (Be
        // Vietnam Pro has no tnum; harmless no-op then).
        tv.setFontFeatureSettings("tnum");
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setIncludeFontPadding(true);
        return tv;
    }

    /**
     * Compact top-bar action: icon above a short Vietnamese label.
     * This replaces every glyph/text-only bar button.
     */
    public static LinearLayout iconButton(Context ctx, int resId, String label,
                                          int tint, View.OnClickListener click) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setMinimumWidth(Math.max(dp(ctx, TOUCH_MIN_DP), dp(ctx, 12) + (int) Math.ceil(label.length() * dp(ctx, 6))));
        box.setMinimumHeight(dp(ctx, TOUCH_MIN_DP));
        box.setPadding(dp(ctx, 4), dp(ctx, 4), dp(ctx, 4), dp(ctx, 3));
        box.setClickable(true);
        box.setFocusable(true);
        box.setContentDescription(label);
        box.setClipToOutline(true);
        box.setBackground(new RippleDrawable(
                ColorStateList.valueOf(dividerColor(ctx)),
                rounded(Color.TRANSPARENT, dp(ctx, RADIUS_BUTTON)),
                rounded(Color.WHITE, dp(ctx, RADIUS_BUTTON))));
        box.addView(icon(ctx, resId, tint, ICON_GLYPH_DP));
        TextView tv = label(ctx, label, SECTION_SP - 1f, tint, true);
        tv.setSingleLine(true);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, dp(ctx, 1), 0, 0);
        box.addView(tv);
        if (click != null) box.setOnClickListener(click);
        return box;
    }

    /** Horizontal icon + label button (primary filled / soft / danger). */
    public static LinearLayout iconLabelButton(Context ctx, int resId, String label,
                                               boolean primary, boolean danger,
                                               View.OnClickListener click) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER);
        box.setMinimumHeight(dp(ctx, TOUCH_MIN_DP));
        box.setPadding(dp(ctx, PAGE_MARGIN_DP), dp(ctx, SPACING_DP),
                dp(ctx, PAGE_MARGIN_DP), dp(ctx, SPACING_DP));
        box.setClickable(true);
        box.setFocusable(true);
        box.setContentDescription(label);
        int fg = primary ? onAccent(ctx)
                : danger ? danger(ctx) : accent(ctx);
        int base = primary ? (danger ? danger(ctx) : accent(ctx))
                : danger ? (night(ctx) ? 0xFF33202A : 0xFFFCE8E9)
                : accentSoft(ctx);
        if (primary && danger) fg = Color.WHITE;
        box.setClipToOutline(true);
        box.setBackground(ripple(ctx, base, dp(ctx, RADIUS_BUTTON)));
        box.setElevation(dp(ctx, Perf.elevationDp(Store.smoothMode(ctx), 1)));
        ImageView iv = icon(ctx, resId, fg, ICON_GLYPH_DP);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                dp(ctx, ICON_GLYPH_DP), dp(ctx, ICON_GLYPH_DP));
        ilp.setMargins(0, 0, dp(ctx, SPACING_DP), 0);
        iv.setLayoutParams(ilp);
        box.addView(iv);
        TextView tv = label(ctx, label, ROW_TEXT_SP, fg, true);
        tv.setSingleLine(true);
        tv.setGravity(Gravity.CENTER);
        tv.setTag("buttonLabel");
        box.addView(tv);
        if (click != null) box.setOnClickListener(click);
        return box;
    }

    /** Update the label of an iconLabelButton (e.g. date/time pickers). */
    public static void setButtonLabel(View button, String label) {
        if (button instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) button;
            for (int i = 0; i < g.getChildCount(); i++) {
                View child = g.getChildAt(i);
                if ("buttonLabel".equals(child.getTag())
                        && child instanceof TextView) {
                    ((TextView) child).setText(label);
                    button.setContentDescription(label);
                    return;
                }
            }
        }
    }

    /** Selectable pill: icon + label, filled when selected. */
    public static LinearLayout pill(Context ctx, int resId, String label,
                                    boolean selected, View.OnClickListener click) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setMinimumHeight(dp(ctx, TOUCH_MIN_DP));
        box.setPadding(dp(ctx, 12), dp(ctx, SPACING_DP * 2), dp(ctx, 12), dp(ctx, SPACING_DP * 2));
        box.setClickable(true);
        box.setFocusable(true);
        box.setContentDescription(label);
        int fg = selected ? onAccent(ctx) : text(ctx);
        box.setClipToOutline(true);
        box.setBackground(ripple(ctx,
                selected ? accent(ctx) : surfaceMuted(ctx), dp(ctx, RADIUS_PILL)));
        if (resId != 0) {
            ImageView iv = icon(ctx, resId, fg, ICON_GLYPH_DP - 4);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    dp(ctx, ICON_GLYPH_DP - 4), dp(ctx, ICON_GLYPH_DP - 4));
            ilp.setMargins(0, 0, dp(ctx, SPACING_DP * 2), 0);
            iv.setLayoutParams(ilp);
            box.addView(iv);
        }
        TextView tv = label(ctx, label, FIELD_LABEL_SP, fg, selected);
        tv.setSingleLine(true);
        box.addView(tv);
        if (click != null) box.setOnClickListener(click);
        return box;
    }

    /** Pill background for the tiny token badge. */
    public static android.graphics.drawable.Drawable pill(Context ctx, int color) {
        android.graphics.drawable.GradientDrawable d =
                new android.graphics.drawable.GradientDrawable();
        d.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        d.setCornerRadius(dp(ctx, 999));
        d.setColor(color);
        d.setStroke(dp(ctx, 1), surface(ctx));
        return d;
    }

    /** Red unread-conversation badge (Ha 27/12): count of
     *  chats with new messages, white Semibold on #E5484D,
     *  thin white ring. Null when count <= 0 (hidden). */
    public static TextView unreadBadge(Context ctx, int count) {
        if (!UnreadChats.visible(count)) return null;
        TextView tv = new TextView(ctx);
        tv.setText(UnreadChats.label(count));
        tv.setTextSize(9f);
        tv.setTypeface(font(ctx, true));
        tv.setTextColor(Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        tv.setMinWidth(dp(ctx, 18));
        tv.setMinHeight(dp(ctx, 18));
        tv.setPadding(dp(ctx, 4), 0, dp(ctx, 4), 0);
        GradientDrawable bg = rounded(UnreadChats.RED, dp(ctx, 999));
        bg.setStroke(Math.max(1, dp(ctx, 1)), Color.WHITE);
        tv.setBackground(bg);
        tv.setContentDescription(count + " cuộc trò chuyện chưa đọc");
        return tv;
    }

    /** Circular progress ring drawable (option 2 around avatar). */
    public static android.graphics.drawable.Drawable tokenRing(Context ctx, int color) {
        android.graphics.drawable.GradientDrawable track =
                new android.graphics.drawable.GradientDrawable();
        track.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        track.setColor(android.graphics.Color.TRANSPARENT);
        track.setStroke(dp(ctx, 2), 0x33808080);
        android.graphics.drawable.GradientDrawable arc =
                new android.graphics.drawable.GradientDrawable();
        arc.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        arc.setColor(android.graphics.Color.TRANSPARENT);
        arc.setStroke(dp(ctx, 2), color);
        android.graphics.drawable.ClipDrawable clip =
                new android.graphics.drawable.ClipDrawable(arc,
                        Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL);
        android.graphics.drawable.LayerDrawable layers =
                new android.graphics.drawable.LayerDrawable(
                        new android.graphics.drawable.Drawable[]{track, clip});
        layers.setId(0, android.R.id.background);
        layers.setId(1, android.R.id.progress);
        return layers;
    }

    // ---------- avatars ----------
    /** Coloured avatar circle with a centred initial. */
    public static TextView avatar(Context ctx, String text, int color, int sizeDp, float textSp) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(textSp);
        tv.setTypeface(font(ctx, true));
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(circle(color));
        int s = dp(ctx, sizeDp);
        tv.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        return tv;
    }

    private static final java.util.Map<String, Bitmap> AVATAR_CACHE =
            new java.util.HashMap<>();

    /** Circular-cropped bitmap, cached by path+mtime. */
    public static Bitmap circularBitmap(java.io.File file, int sizePx) {
        String key = file.getAbsolutePath() + "@" + file.lastModified() + ":" + sizePx;
        Bitmap cached = AVATAR_CACHE.get(key);
        if (cached != null) return cached;
        Bitmap src = BitmapFactory.decodeFile(file.getAbsolutePath());
        if (src == null) return null;
        Bitmap scaled = Bitmap.createScaledBitmap(src, sizePx, sizePx, true);
        Bitmap out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new BitmapShader(scaled, Shader.TileMode.CLAMP,
                Shader.TileMode.CLAMP));
        canvas.drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f, paint);
        if (AVATAR_CACHE.size() > 40) AVATAR_CACHE.clear();
        AVATAR_CACHE.put(key, out);
        return out;
    }

    /** Account avatar: custom photo when set, else Muse logo + colour ring. */
    public static View avatarView(Context ctx, Store.Account account,
                                  int sizeDp, float textSp) {
        java.io.File photo = Store.avatarFile(ctx, account.slot);
        int px = dp(ctx, sizeDp);
        if (photo.isFile() && photo.length() > 0) {
            Bitmap bmp = circularBitmap(photo, Math.max(px, 96));
            if (bmp != null) {
                ImageView iv = new ImageView(ctx);
                iv.setImageDrawable(new BitmapDrawable(ctx.getResources(), bmp));
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setLayoutParams(new LinearLayout.LayoutParams(px, px));
                iv.setContentDescription(account.displayName());
                return iv;
            }
        }
        // Default avatar: Muse logo mark inside the account colour ring.
        android.widget.FrameLayout frame = new android.widget.FrameLayout(ctx);
        frame.setLayoutParams(new LinearLayout.LayoutParams(px, px));
        View bg = new View(ctx);
        GradientDrawable bd = rounded(surface(ctx), px * 0.22f);
        bd.setStroke(dp(ctx, 2), account.color);
        bg.setBackground(bd);
        frame.addView(bg, new android.widget.FrameLayout.LayoutParams(px, px));
        ImageView mark = logo(ctx, Math.max(12, sizeDp - 8));
        mark.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                dp(ctx, Math.max(12, sizeDp - 8)), dp(ctx, Math.max(12, sizeDp - 8)), Gravity.CENTER));
        frame.addView(mark);
        frame.setContentDescription(account.displayName());
        return frame;
    }

    // ---------- grouped cards / rows ----------
    /** Group/section title: small accent glyph + 11sp uppercase label,
     *  aligned to the 16dp page margin. */
    public static LinearLayout groupTitle(Context ctx, int resId, String text) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(ctx, PAGE_MARGIN_DP), dp(ctx, SPACING_DP * 3),
                dp(ctx, PAGE_MARGIN_DP), dp(ctx, SPACING_DP));
        if (resId != 0) {
            ImageView iv = icon(ctx, resId, accent(ctx), ICON_GLYPH_DP - 4);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    dp(ctx, ICON_GLYPH_DP - 4), dp(ctx, ICON_GLYPH_DP - 4));
            ilp.setMargins(0, 0, dp(ctx, SPACING_DP * 2), 0);
            iv.setLayoutParams(ilp);
            box.addView(iv);
        }
        TextView tv = label(ctx, text.toUpperCase(), SECTION_SP, muted(ctx), true);
        tv.setLetterSpacing(0.08f);
        tv.setSingleLine(true);
        box.addView(tv);
        return box;
    }

    /** Field label above a form input: 12.5sp semibold, muted. */
    public static TextView fieldLabel(Context ctx, String text) {
        TextView tv = label(ctx, text, FIELD_LABEL_SP, muted(ctx), true);
        tv.setPadding(0, dp(ctx, SPACING_DP * 2), 0, dp(ctx, SPACING_DP / 2));
        tv.setSingleLine(true);
        return tv;
    }

    /** Page title label: 17sp semibold. */
    public static TextView pageTitle(Context ctx, String text) {
        TextView tv = label(ctx, text, PAGE_TITLE_SP, text(ctx), true);
        tv.setSingleLine(true);
        return tv;
    }

    /** Subtext label: 9sp Inter Light, pale grey, wraps. */
    public static TextView subtext(Context ctx, CharSequence text) {
        TextView tv = label(ctx, text == null ? "" : text.toString(),
                SECONDARY_SP, subtextColor(ctx), false);
        tv.setText(text);
        tv.setTypeface(fontLight(ctx));
        tv.setEllipsize(null);
        tv.setLineSpacing(0f, 1.08f);
        return tv;
    }

    /** Secondary/supporting label = subtext. */
    public static TextView secondaryLabel(Context ctx, String text) {
        return subtext(ctx, text);
    }

    /**
     * Token pair text (Ha 27/12): additional (first) BOLD and
     * prominent, weekly (second) Light pale grey, so the two
     * numbers are told apart at a glance. Single meter stays
     * bold. Pass null for a missing meter.
     */
    public static CharSequence tokenPair(Context ctx, String before,
            String additional, String middle, String weekly,
            String after) {
        android.text.SpannableStringBuilder b =
                new android.text.SpannableStringBuilder();
        if (before != null) b.append(before);
        if (additional != null) {
            int s = b.length(); b.append(additional);
            b.setSpan(new android.text.style.StyleSpan(
                    android.graphics.Typeface.BOLD), s, b.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            b.setSpan(new android.text.style.ForegroundColorSpan(
                    text(ctx)), s, b.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (additional != null && weekly != null && middle != null) {
            b.append(middle);
        }
        if (weekly != null) {
            int s = b.length(); b.append(weekly);
            boolean dual = additional != null;
            b.setSpan(new android.text.style.StyleSpan(dual
                    ? android.graphics.Typeface.NORMAL
                    : android.graphics.Typeface.BOLD), s, b.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            b.setSpan(new android.text.style.ForegroundColorSpan(
                    dual ? subtextColor(ctx) : text(ctx)), s, b.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (after != null) b.append(after);
        return b;
    }

    /** Back-compat section header (prefer groupTitle with an icon). */
    public static LinearLayout sectionTitle(Context ctx, String text) {
        return groupTitle(ctx, R.drawable.ic_list, text);
    }

    /**
     * Grouped card (1.9.7): one surface, radius 20dp, 16dp page margins;
     * rows inside are transparent and separated by divider() lines, so a
     * settings group reads as one card instead of stacked mini-cards.
     */
    public static LinearLayout card(Context ctx) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = rounded(surface(ctx),
                dp(ctx, RADIUS_CARD));
        cardBg.setStroke(Math.max(1, dp(ctx, 1)), dividerColor(ctx));
        box.setBackground(cardBg);
        box.setClipToOutline(true);
        box.setElevation(dp(ctx, Perf.elevationDp(Store.smoothMode(ctx), 1)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(ctx, PAGE_MARGIN_DP), 0, dp(ctx, PAGE_MARGIN_DP), 0);
        box.setLayoutParams(lp);
        return box;
    }

    /** Alias with the grouped-card name for new callers. */
    public static LinearLayout groupedCard(Context ctx) {
        return card(ctx);
    }

    /** Hairline divider inside a grouped card, inset past the icon box. */
    public static View divider(Context ctx) {
        View v = new View(ctx);
        v.setBackgroundColor(dividerColor(ctx));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, 1)));
        lp.setMargins(dp(ctx, PAGE_MARGIN_DP + ICON_BOX_DP + 8), 0,
                dp(ctx, PAGE_MARGIN_DP), 0);
        v.setLayoutParams(lp);
        return v;
    }

    /** Divider with a custom left inset (e.g. 16dp for icon-less rows). */
    public static View dividerInset(Context ctx, int leftDp) {
        View v = new View(ctx);
        v.setBackgroundColor(dividerColor(ctx));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, 1)));
        lp.setMargins(dp(ctx, leftDp), 0, dp(ctx, PAGE_MARGIN_DP), 0);
        v.setLayoutParams(lp);
        return v;
    }

    /**
     * Leading icon tile (1.9.15 serious professional menu):
     * neutral surface, monochrome line glyph, ONE accent colour
     * in the whole menu/settings system. No rotating colourful
     * tiles. Danger rows keep the danger tint only.
     */
    public static android.widget.FrameLayout iconTile(Context ctx, int resId,
                                                      int tint, int bgColor) {
        boolean dangerTile = tint == danger(ctx);
        if (!dangerTile) {
            tint = muted(ctx);
            bgColor = surfaceMuted(ctx);
        }
        android.widget.FrameLayout tile = new android.widget.FrameLayout(ctx);
        int tileDp = ICON_BOX_DP;
        int glyphDp = ICON_GLYPH_DP;
        int s = dp(ctx, tileDp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
        lp.setMargins(0, 0, dp(ctx, 8), 0);
        tile.setLayoutParams(lp);
        tile.setBackground(rounded(bgColor, dp(ctx, RADIUS_ICON)));
        ImageView iv = icon(ctx, resId, tint, glyphDp);
        iv.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                dp(ctx, glyphDp), dp(ctx, glyphDp), Gravity.CENTER));
        tile.addView(iv);
        return tile;
    }

    /**
     * One icon + label row: leading icon tile, title (+ optional sublabel),
     * trailing view right. Whole row clickable when listener given.
     */
    public static LinearLayout row(Context ctx, int resId, String title, CharSequence sub,
                                   View trailing, View.OnClickListener click) {
        return row(ctx, resId, title, sub, trailing, click, false);
    }

    public static LinearLayout row(Context ctx, int resId, String title, CharSequence sub,
                                   View trailing, View.OnClickListener click,
                                   boolean danger) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        boolean twoLine = sub != null && sub.length() > 0;
        row.setMinimumHeight(dp(ctx, twoLine
                ? TWO_LINE_ROW_MIN_DP : SETTING_ROW_MIN_DP));
        row.setPadding(dp(ctx, PAGE_MARGIN_DP), dp(ctx, 6),
                dp(ctx, PAGE_MARGIN_DP), dp(ctx, 6));
        row.setContentDescription(title);
        row.setClipToOutline(true);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        row.setLayoutParams(rlp);
        if (click != null) {
            row.setClickable(true);
            row.setFocusable(true);
            // Transparent inside the grouped card; ripple stays bounded.
            row.setBackground(boundedRipple(ctx, Color.TRANSPARENT, 0));
            row.setOnClickListener(click);
        }
        if (resId != 0) {
            row.addView(iconTile(ctx, resId,
                    danger ? danger(ctx) : accent(ctx),
                    danger ? (night(ctx) ? 0xFF33202A : 0xFFFCE8E9)
                            : accentSoft(ctx)));
        }
        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = label(ctx, title, ROW_TEXT_SP,
                danger ? danger(ctx) : text(ctx), true);
        t.setTypeface(fontMedium(ctx));
        // Titles wrap (max 2 lines), never ellipsize into unreadable
        // text in half-width menu cells (1.9.10 fix).
        t.setSingleLine(false);
        t.setMaxLines(2);
        t.setEllipsize(null);
        t.setLineSpacing(0f, 1.08f);
        texts.addView(t);
        if (twoLine) {
            TextView s = subtext(ctx, sub);
            s.setSingleLine(false);
            s.setMaxLines(2);
            s.setPadding(0, dp(ctx, SPACING_DP / 2), 0, 0);
            texts.addView(s);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (trailing != null) {
            boolean manyActions = trailing instanceof ViewGroup
                    && ((ViewGroup) trailing).getChildCount() > 2;
            if (!manyActions) {
                row.addView(trailing);
                return row;
            }
            // 3+ trailing actions must never squeeze the text
            // column (the broken profile-screen layout): text
            // gets the full first line, actions their own line
            // below, right-aligned, each >=44dp touch.
            LinearLayout column = new LinearLayout(ctx);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            column.addView(row);
            LinearLayout actions = new LinearLayout(ctx);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            actions.setPadding(dp(ctx, PAGE_MARGIN_DP), 0,
                    dp(ctx, SPACING_DP), dp(ctx, SPACING_DP));
            actions.addView(trailing);
            column.addView(actions);
            return column;
        }
        return row;
    }

    /** Back-compat row without icon (prefer the icon overload). */
    public static LinearLayout row(Context ctx, String title, CharSequence sub,
                                   View trailing, View.OnClickListener click) {
        return row(ctx, 0, title, sub, trailing, click);
    }

    /** Menu row: icon + label (+ sub), chevron unless a trailing is given. */
    public static LinearLayout menuRow(Context ctx, int resId, String title,
                                       CharSequence sub, View.OnClickListener click) {
        return row(ctx, resId, title, sub, valueChevron(ctx, null), click);
    }

    /** Value + chevron-icon trailing view for navigation rows. */
    public static LinearLayout valueChevron(Context ctx, String value) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        if (value != null && !value.isEmpty()) {
            TextView v = label(ctx, value, FIELD_LABEL_SP, text(ctx), true);
            v.setSingleLine(true);
            v.setMaxWidth(dp(ctx, 130));
            v.setPadding(dp(ctx, 12), dp(ctx, SPACING_DP), dp(ctx, 12), dp(ctx, SPACING_DP));
            v.setBackground(rounded(surfaceMuted(ctx), dp(ctx, RADIUS_PILL)));
            box.addView(v);
        }
        android.widget.FrameLayout chip = new android.widget.FrameLayout(ctx);
        chip.setBackground(rounded(surfaceMuted(ctx), dp(ctx, RADIUS_PILL)));
        ImageView chev = icon(ctx, R.drawable.ic_chevron_right, muted(ctx), ICON_GLYPH_DP - 4);
        chev.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                dp(ctx, ICON_GLYPH_DP - 4), dp(ctx, ICON_GLYPH_DP - 4), Gravity.CENTER));
        chip.addView(chev);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                dp(ctx, 28), dp(ctx, 28));
        lp.setMargins(dp(ctx, SPACING_DP), 0, 0, 0);
        chip.setLayoutParams(lp);
        box.addView(chip);
        return box;
    }

    /**
     * Switch with clearly distinguishable states: ON = filled accent track
     * + white thumb; OFF = mid-grey track (visible on both surfaces) +
     * light thumb. 48dp minimum touch height.
     */
    public static Switch toggle(Context ctx, boolean checked,
                                Consumer<Boolean> onChange) {
        Switch sw = new Switch(ctx);
        sw.setTypeface(font(ctx, false));
        sw.setChecked(checked);
        sw.setMinimumHeight(dp(ctx, TOUCH_MIN_DP));
        sw.setMinimumWidth(dp(ctx, 48));
        sw.setContentDescription(checked ? "Đang bật" : "Đang tắt");
        int[][] states = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(states,
                new int[]{Color.WHITE, night(ctx) ? 0xFFE8ECF2 : 0xFFFFFFFF}));
        sw.setTrackTintList(new ColorStateList(states,
                new int[]{accent(ctx), night(ctx) ? 0xFF55606E : 0xFF8A94A6}));
        if (onChange != null) {
            sw.setOnCheckedChangeListener((v, isChecked) -> {
                sw.setContentDescription(isChecked ? "Đang bật" : "Đang tắt");
                onChange.accept(isChecked);
            });
        }
        return sw;
    }

    /** Status pill: soft bg + coloured label (Đang bật/Đã kết nối…). */
    public static TextView statusPill(Context ctx, String text, boolean ok) {
        TextView v = label(ctx, text, SECONDARY_SP, ok ? success(ctx) : muted(ctx), true);
        v.setSingleLine(true);
        v.setPadding(dp(ctx, 12), dp(ctx, SPACING_DP), dp(ctx, 12), dp(ctx, SPACING_DP));
        v.setBackground(rounded(ok
                ? (night(ctx) ? 0xFF173325 : 0xFFE2F4E9)
                : surfaceMuted(ctx), dp(ctx, RADIUS_PILL)));
        return v;
    }

    /** Empty state: icon tile, title, sub, optional icon+label action. */
    public static LinearLayout emptyState(Context ctx, int resId, String title,
                                          String sub, String actionLabel,
                                          int actionIcon,
                                          View.OnClickListener action) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(ctx, PAGE_MARGIN_DP), dp(ctx, SPACING_DP * 4), dp(ctx, PAGE_MARGIN_DP), dp(ctx, SPACING_DP * 3));
        box.setBackground(rounded(surface(ctx), dp(ctx, RADIUS_CARD)));
        box.setElevation(dp(ctx, Perf.elevationDp(Store.smoothMode(ctx), 2)));
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.setMargins(dp(ctx, PAGE_MARGIN_DP), 0, dp(ctx, PAGE_MARGIN_DP), dp(ctx, SPACING_DP * 2));
        box.setLayoutParams(elp);
        android.widget.FrameLayout tile = iconTile(ctx, resId, accent(ctx),
                accentSoft(ctx));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                dp(ctx, 36), dp(ctx, 36));
        tlp.setMargins(0, 0, 0, dp(ctx, 8));
        tile.setLayoutParams(tlp);
        box.addView(tile);
        TextView t = label(ctx, title, ROW_TEXT_SP, text(ctx), true);
        t.setGravity(Gravity.CENTER);
        box.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView s = subtext(ctx, sub);
            s.setGravity(Gravity.CENTER);
            s.setPadding(0, dp(ctx, SPACING_DP), 0, 0);
            box.addView(s);
        }
        if (action != null && actionLabel != null) {
            View btn = iconLabelButton(ctx, actionIcon, actionLabel,
                    true, false, action);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(ctx, PRIMARY_BUTTON_HEIGHT_DP));
            blp.setMargins(0, dp(ctx, SPACING_DP * 2), 0, 0);
            btn.setLayoutParams(blp);
            box.addView(btn);
        }
        return box;
    }

    /** Style a text input: soft fill, radius 14, themed text/hint/font. */
    public static EditText styleInput(Context ctx, EditText input) {
        input.setBackground(rounded(surfaceMuted(ctx), dp(ctx, RADIUS_INPUT)));
        input.setMinimumHeight(dp(ctx, INPUT_HEIGHT_DP));
        input.setTextColor(text(ctx));
        input.setHintTextColor(muted(ctx));
        input.setTypeface(font(ctx, false));
        input.setTextSize(ROW_TEXT_SP);
        input.setPadding(dp(ctx, PAGE_MARGIN_DP), dp(ctx, 8), dp(ctx, PAGE_MARGIN_DP), dp(ctx, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(ctx, SPACING_DP), 0, dp(ctx, SPACING_DP));
        input.setLayoutParams(lp);
        return input;
    }

    // ---------- sheets / dialogs (icon + label actions only) ----------
    /** One sheet action: icon + label. dismiss=false keeps the sheet open. */
    public static final class Action {
        public final int icon;
        public final String label;
        public final boolean primary;
        public final boolean danger;
        public final boolean dismiss;
        public final Runnable run;

        public Action(int icon, String label, boolean primary, boolean danger,
                      Runnable run) {
            this(icon, label, primary, danger, true, run);
        }

        public Action(int icon, String label, boolean primary, boolean danger,
                      boolean dismiss, Runnable run) {
            this.icon = icon;
            this.label = label;
            this.primary = primary;
            this.danger = danger;
            this.dismiss = dismiss;
            this.run = run;
        }
    }

    public static Action primary(int icon, String label, Runnable run) {
        return new Action(icon, label, true, false, run);
    }

    public static Action dangerAction(int icon, String label, Runnable run) {
        return new Action(icon, label, true, true, run);
    }

    public static Action cancelAction() {
        return new Action(R.drawable.ic_x, "Huỷ", false, false, null);
    }

    /**
     * Bottom-sheet-style dialog: icon + title header, optional message and
     * content, then icon+label action buttons. Replaces text-only
     * AlertDialog buttons and PopupMenu everywhere in the owned UI.
     */
    public static AlertDialog sheet(Context ctx, int titleIcon, String title,
                                    String message, View content,
                                    List<Action> actions) {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(roundedTop(bg(ctx), dp(ctx, RADIUS_CARD)));
        root.setPadding(dp(ctx, PAGE_MARGIN_DP), dp(ctx, 8),
                dp(ctx, PAGE_MARGIN_DP), dp(ctx, PAGE_MARGIN_DP));

        View grabber = new View(ctx);
        grabber.setBackground(rounded(dividerColor(ctx), dp(ctx, RADIUS_PILL)));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                dp(ctx, 40), dp(ctx, 4));
        glp.gravity = Gravity.CENTER_HORIZONTAL;
        glp.setMargins(0, 0, 0, dp(ctx, 8));
        grabber.setLayoutParams(glp);
        root.addView(grabber);

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        if (titleIcon != 0) header.addView(iconTile(ctx, titleIcon,
                accent(ctx), accentSoft(ctx)));
        TextView t = label(ctx, title, PAGE_TITLE_SP, text(ctx), true);
        t.setMaxLines(2);
        header.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(header);

        if (message != null && !message.isEmpty()) {
            TextView m = subtext(ctx, message);
            m.setTextSize(10f); // sheet description: a touch above 9sp subtext
            m.setEllipsize(null);
            m.setPadding(0, dp(ctx, SPACING_DP * 2), 0, 0);
            m.setLineSpacing(dp(ctx, 3), 1f);
            root.addView(m);
        }
        if (content != null) {
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.setMargins(0, dp(ctx, SPACING_DP * 2), 0, 0);
            if (content instanceof ScrollView) {
                // Cap scrollable sheet content so the header and the
                // icon+label actions always stay on screen.
                int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
                int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
                try {
                    content.measure(
                            View.MeasureSpec.makeMeasureSpec(
                                    Math.max(0, screenW - dp(ctx, PAGE_MARGIN_DP * 2)),
                                    View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(0,
                                    View.MeasureSpec.UNSPECIFIED));
                    int wanted = content.getMeasuredHeight();
                    int cap = (int) (screenH * 0.92f);
                    if (wanted > cap) clp.height = cap;
                } catch (Exception ignored) {
                    clp.height = (int) (screenH * 0.92f);
                }
            }
            content.setLayoutParams(clp);
            root.addView(content);
        }

        final AlertDialog dialog = new AlertDialog.Builder(ctx)
                .setView(root)
                .create();

        if (actions != null && !actions.isEmpty()) {
            LinearLayout actionBox = new LinearLayout(ctx);
            actionBox.setOrientation(actions.size() > 2
                    ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            actionBox.setPadding(0, dp(ctx, SPACING_DP * 2), 0, 0);
            for (int i = 0; i < actions.size(); i++) {
                final Action a = actions.get(i);
                View btn = iconLabelButton(ctx, a.icon, a.label,
                        a.primary, a.danger, v -> {
                            if (a.dismiss) dialog.dismiss();
                            if (a.run != null) a.run.run();
                        });
                LinearLayout.LayoutParams blp;
                if (actions.size() > 2) {
                    blp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            dp(ctx, PRIMARY_BUTTON_HEIGHT_DP));
                    if (i > 0) blp.setMargins(0, dp(ctx, SPACING_DP * 2), 0, 0);
                } else {
                    blp = new LinearLayout.LayoutParams(0,
                            dp(ctx, PRIMARY_BUTTON_HEIGHT_DP), 1f);
                    if (i > 0) blp.setMargins(dp(ctx, SPACING_DP * 2), 0, 0, 0);
                }
                btn.setLayoutParams(blp);
                actionBox.addView(btn);
            }
            root.addView(actionBox);
        }

        applyFont(ctx, root);
        dialog.show();
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(
                    Color.TRANSPARENT));
            android.view.WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lp.gravity = Gravity.BOTTOM;
            w.setAttributes(lp);
        }
        return dialog;
    }

    /** Confirm sheet: danger/primary icon+label + Huỷ. */
    public static AlertDialog confirm(Context ctx, int icon, String title,
                                      String message, int okIcon, String okLabel,
                                      boolean danger, Runnable onOk) {
        return sheet(ctx, icon, title, message, null,
                java.util.Arrays.asList(cancelAction(),
                        danger ? dangerAction(okIcon, okLabel, onOk)
                                : primary(okIcon, okLabel, onOk)));
    }

    /**
     * Choice sheet (replaces setItems/setSingleChoiceItems): icon+label
     * rows in a card, check icon on the selected row.
     */
    public static AlertDialog choiceSheet(Context ctx, int titleIcon, String title,
                                          String[] labels, int[] icons,
                                          int checkedIndex,
                                          Consumer<Integer> onPick) {
        LinearLayout card = card(ctx);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        card.setLayoutParams(cardLp);
        card.setElevation(0);
        final AlertDialog[] holder = new AlertDialog[1];
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            if (i > 0) card.addView(divider(ctx));
            View trailing = index == checkedIndex
                    ? icon(ctx, R.drawable.ic_check, accent(ctx), 20)
                    : valueChevron(ctx, null);
            int rowIcon = icons != null && i < icons.length && icons[i] != 0
                    ? icons[i] : R.drawable.ic_chevron_right;
            card.addView(row(ctx, rowIcon, labels[i], null, trailing, v -> {
                if (holder[0] != null) holder[0].dismiss();
                onPick.accept(index);
            }));
        }
        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(card);
        holder[0] = sheet(ctx, titleIcon, title, null, scroll,
                java.util.Collections.singletonList(
                        new Action(R.drawable.ic_x, "Đóng", false, false, null)));
        return holder[0];
    }

    /**
     * Colour swatch grid (1.9.17, Ha 27/12): real colour discs with
     * the exact hex, small name under each, selected = dark ring +
     * white check. Tap picks immediately and closes. 5 columns so
     * 15 colours fit one screen without scrolling.
     */
    public static AlertDialog colorSheet(Context ctx, String title,
                                         int[] colors, String[] names,
                                         int selectedIndex,
                                         Consumer<Integer> onPick) {
        LinearLayout grid = new LinearLayout(ctx);
        grid.setOrientation(LinearLayout.VERTICAL);
        final AlertDialog[] holder = new AlertDialog[1];
        int cols = 5;
        for (int r = 0; r * cols < colors.length; r++) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < cols; c++) {
                int i = r * cols + c;
                LinearLayout cell = new LinearLayout(ctx);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(0, dp(ctx, 6), 0, dp(ctx, 6));
                if (i < colors.length) {
                    final int index = i;
                    boolean sel = i == selectedIndex;
                    android.widget.FrameLayout disc =
                            new android.widget.FrameLayout(ctx);
                    GradientDrawable bg = new GradientDrawable();
                    bg.setShape(GradientDrawable.OVAL);
                    bg.setColor(colors[i]);
                    bg.setStroke(dp(ctx, sel ? 3 : 1),
                            sel ? text(ctx) : dividerColor(ctx));
                    disc.setBackground(bg);
                    disc.setLayoutParams(new LinearLayout.LayoutParams(
                            dp(ctx, 48), dp(ctx, 48)));
                    if (sel) {
                        ImageView check = icon(ctx, R.drawable.ic_check,
                                Color.WHITE, 22);
                        check.setLayoutParams(
                                new android.widget.FrameLayout.LayoutParams(
                                        dp(ctx, 22), dp(ctx, 22),
                                        Gravity.CENTER));
                        disc.addView(check);
                    }
                    cell.addView(disc);
                    TextView n = label(ctx,
                            names != null && i < names.length
                                    ? names[i] : "", 10f,
                            sel ? text(ctx) : muted(ctx), sel);
                    n.setGravity(Gravity.CENTER);
                    n.setSingleLine(true);
                    n.setPadding(0, dp(ctx, 4), 0, 0);
                    cell.addView(n);
                    cell.setClickable(true);
                    cell.setFocusable(true);
                    cell.setContentDescription(names != null
                            && i < names.length ? names[i] : "Màu");
                    cell.setOnClickListener(v -> {
                        if (holder[0] != null) holder[0].dismiss();
                        onPick.accept(index);
                    });
                }
                row.addView(cell, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
            grid.addView(row);
        }
        holder[0] = sheet(ctx, R.drawable.ic_palette, title, null, grid,
                java.util.Collections.singletonList(
                        new Action(R.drawable.ic_x, "Đóng", false, false, null)));
        return holder[0];
    }
}
