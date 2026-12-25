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
import android.widget.TextView;

import java.util.List;
import java.util.function.Consumer;

/**
 * Master UI design system: programmatic UI, no androidx, no layout
 * XML. ONE token set for every owned screen — settings, schedule,
 * add-account sheet and menu all build from the colours, radii,
 * spacing and Inter sizes below (pageHeader/contentColumn/sheet/
 * card/row), never screen-local values. Light bg #F5F6FA / dark bg
 * #0F1117, soft elevation, no hard grey borders.
 * Every action is a vector icon + Vietnamese label; text-only buttons and
 * glyph buttons are not part of this system. Font: Inter Regular/SemiBold/Bold (bundled unmodified, SIL OFL 1.1,
 * full Vietnamese diacritics) with system fallback if loading fails.
 */
public final class Ui {
    private Ui() {}

    /**
     * Compact menu mode: set only while building the main Menu sheet
     * (AccountActivity.showMenu) so its 30 icon+label items fit one
     * page without scrolling — smaller Inter text, tighter rows,
     * group titles and sheet chrome. Every other screen keeps the
     * standard Master UI sizes. Reset right after the sheet is built.
     */
    public static boolean compactMenu;

    // ---------- tokens (shared: settings/schedule/add/menu) ----------
    public static final int RADIUS_CARD = 23;
    public static final int RADIUS_ROW = 20;
    public static final int RADIUS_SHEET = 26;
    public static final int RADIUS_TILE = 13;
    public static final int RADIUS_BUTTON = 14;
    public static final int RADIUS_PILL = 999;
    public static final int SPACE_XS = 4;
    public static final int SPACE_SM = 8;
    public static final int SPACE_MD = 12;
    public static final int SPACE_LG = 16;
    public static final int SPACE_XL = 20;
    public static final int PAGE_BOTTOM = 24;
    public static final float TEXT_TITLE = 18f;
    public static final float TEXT_ROW = 15f;
    public static final float TEXT_SUB = 12f;
    public static final float TEXT_GROUP = 12.5f;
    // Compact menu (one page, smaller than standard rows).
    public static final int COMPACT_ROW_DP = 32;
    public static final int COMPACT_TILE_DP = 22;
    public static final float COMPACT_TEXT = 11f;
    public static final float COMPACT_GROUP_TEXT = 10f;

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
        return night(ctx) ? 0xFF2BB3BE : 0xFF0E7C86;
    }
    public static int accentSoft(Context ctx) {
        if (is(ctx, "mono")) return 0xFFE8E8E8;
        if (is(ctx, "warm")) return 0xFFF7E3D3;
        if (is(ctx, "midnight")) return 0xFF1B2748;
        return night(ctx) ? 0xFF15323A : 0xFFE1F2F3;
    }
    public static int bg(Context ctx) {
        if (is(ctx, "mono")) return 0xFFF4F4F4;
        if (is(ctx, "warm")) return 0xFFFAF3EA;
        if (is(ctx, "midnight")) return 0xFF070B18;
        return night(ctx) ? 0xFF0F1117 : 0xFFF5F6FA;
    }
    public static int surface(Context ctx) {
        if (is(ctx, "mono")) return 0xFFFFFFFF;
        if (is(ctx, "warm")) return 0xFFFFFBF5;
        if (is(ctx, "midnight")) return 0xFF0E1528;
        return night(ctx) ? 0xFF171B24 : 0xFFFFFFFF;
    }
    public static int surfaceMuted(Context ctx) {
        if (is(ctx, "mono")) return 0xFFEDEDED;
        if (is(ctx, "warm")) return 0xFFF3E7D8;
        if (is(ctx, "midnight")) return 0xFF16203C;
        return night(ctx) ? 0xFF202633 : 0xFFECEEF4;
    }
    public static int dividerColor(Context ctx) {
        if (is(ctx, "mono")) return 0xFFDDDDDD;
        if (is(ctx, "warm")) return 0xFFEBDCC8;
        if (is(ctx, "midnight")) return 0xFF22315C;
        return night(ctx) ? 0xFF262D3B : 0xFFE8EAF1;
    }
    public static int text(Context ctx) {
        if (is(ctx, "mono")) return 0xFF111111;
        if (is(ctx, "warm")) return 0xFF2B1D12;
        if (is(ctx, "midnight")) return 0xFFEAF0FF;
        return night(ctx) ? 0xFFF2F5FA : 0xFF141A24;
    }
    public static int muted(Context ctx) {
        if (is(ctx, "mono")) return 0xFF666666;
        if (is(ctx, "warm")) return 0xFF8A6F57;
        if (is(ctx, "midnight")) return 0xFF93A7D4;
        return night(ctx) ? 0xFF9AA7B8 : 0xFF66707E;
    }
    public static int danger(Context ctx) { return night(ctx) ? 0xFFFF8A80 : 0xFFC62828; }
    public static int success(Context ctx) { return night(ctx) ? 0xFF69D58C : 0xFF1E8E4F; }
    public static int warning(Context ctx) { return night(ctx) ? 0xFFFFC46B : 0xFFB26A00; }
    public static int onAccent(Context ctx) { return Color.WHITE; }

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
    private static Typeface fontSemibold;
    private static Typeface fontBold;
    private static boolean fontTried;

    private static void loadFonts(Context ctx) {
        if (fontTried) return;
        fontTried = true;
        try {
            fontRegular = ctx.getResources().getFont(R.font.inter_regular);
            fontSemibold = ctx.getResources().getFont(R.font.inter_semibold);
            fontBold = ctx.getResources().getFont(R.font.inter_bold);
        } catch (Exception ignored) {
            fontRegular = null;
            fontSemibold = null;
            fontBold = null;
        }
    }

    /** Inter Regular (false) / SemiBold (true: headings, row titles). */
    public static Typeface font(Context ctx, boolean semibold) {
        loadFonts(ctx);
        Typeface f = semibold ? fontSemibold : fontRegular;
        if (f != null) return f;
        return semibold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
    }

    /** Inter Bold: Muse account names, token badge, key numbers. */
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
        return icon(ctx, resId, tint, 22);
    }

    /** Final MuseLEHA logo (option 5, font 5) (own colours, never tinted).
     *  1.8.9: FIT_CENTER + inset padding so the full-bleed square mark
     *  is never clipped by its container/ring at any size. */
    public static ImageView logo(Context ctx, int sizeDp) {
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(R.drawable.logo_final);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setAdjustViewBounds(false);
        int pad = Math.max(2, dp(ctx, sizeDp) / 8);
        iv.setPadding(pad, pad, pad, pad);
        iv.setContentDescription("MuseLEHA");
        int s = dp(ctx, sizeDp);
        iv.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        return iv;
    }

    public static TextView label(Context ctx, String text, float sp, int color, boolean bold) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setTypeface(font(ctx, bold));
        tv.setEllipsize(TextUtils.TruncateAt.END);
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
        box.setMinimumWidth(Math.max(dp(ctx, 46), dp(ctx, 10) + (int) Math.ceil(label.length() * dp(ctx, 6))));
        box.setPadding(dp(ctx, 4), dp(ctx, 4), dp(ctx, 4), dp(ctx, 3));
        box.setClickable(true);
        box.setFocusable(true);
        box.setContentDescription(label);
        box.setClipToOutline(true);
        box.setBackground(new RippleDrawable(
                ColorStateList.valueOf(dividerColor(ctx)),
                rounded(Color.TRANSPARENT, dp(ctx, RADIUS_BUTTON)),
                rounded(Color.WHITE, dp(ctx, RADIUS_BUTTON))));
        box.addView(icon(ctx, resId, tint, 21));
        TextView tv = label(ctx, label, 9.5f, tint, true);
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
        box.setMinimumHeight(dp(ctx, compactMenu ? 34 : 48));
        box.setPadding(dp(ctx, compactMenu ? 12 : 16), dp(ctx, compactMenu ? 5 : 8),
                dp(ctx, compactMenu ? 12 : 16), dp(ctx, compactMenu ? 5 : 8));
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
        ImageView iv = icon(ctx, resId, fg, 19);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                dp(ctx, 19), dp(ctx, 19));
        ilp.setMargins(0, 0, dp(ctx, 8), 0);
        iv.setLayoutParams(ilp);
        box.addView(iv);
        TextView tv = label(ctx, label, compactMenu ? 12.5f : 14.5f, fg, true);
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
        box.setPadding(dp(ctx, 12), dp(ctx, 7), dp(ctx, 14), dp(ctx, 7));
        box.setClickable(true);
        box.setFocusable(true);
        box.setContentDescription(label);
        int fg = selected ? onAccent(ctx) : text(ctx);
        box.setClipToOutline(true);
        box.setBackground(ripple(ctx,
                selected ? accent(ctx) : surfaceMuted(ctx), dp(ctx, RADIUS_PILL)));
        if (resId != 0) {
            ImageView iv = icon(ctx, resId, fg, 16);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    dp(ctx, 16), dp(ctx, 16));
            ilp.setMargins(0, 0, dp(ctx, 6), 0);
            iv.setLayoutParams(ilp);
            box.addView(iv);
        }
        TextView tv = label(ctx, label, 13, fg, selected);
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

    // ---------- shared page chrome (settings/schedule/add/menu) ----------
    /** Scrolling page column with the shared bottom spacing. */
    public static LinearLayout contentColumn(Context ctx) {
        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, 0, dp(ctx, PAGE_BOTTOM));
        return content;
    }

    /**
     * Page header: leading icon tile (or avatar view), Inter Bold
     * title + muted sublabel, optional trailing view. Settings,
     * schedule and general-settings screens all use this so their
     * headers cannot drift apart; sheets (add/menu) use sheet(),
     * which reads the same tokens.
     */
    public static LinearLayout pageHeader(Context ctx, View leading,
                                          String title, String sub,
                                          View trailing) {
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(ctx, SPACE_LG), dp(ctx, 10),
                dp(ctx, SPACE_SM), dp(ctx, SPACE_XS));
        if (leading != null) header.addView(leading);
        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = label(ctx, title, TEXT_TITLE, text(ctx), true);
        t.setTypeface(fontBold(ctx)); // Muse names always Inter Bold
        t.setSingleLine(true);
        t.setTag("pageTitle");
        texts.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView s = label(ctx, sub, TEXT_SUB, muted(ctx), false);
            s.setSingleLine(true);
            texts.addView(s);
        }
        header.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (trailing != null) header.addView(trailing);
        return header;
    }

    /** Tiny token badge (weekly or "+additional"), Inter Bold pill. */
    public static TextView tokenBadge(Context ctx, String text, int pct) {
        TextView badge = new TextView(ctx);
        badge.setText(text);
        badge.setTextSize(8.5f);
        badge.setMinWidth(dp(ctx, 26));
        badge.setTypeface(fontBold(ctx));
        badge.setTextColor(Color.WHITE);
        badge.setGravity(Gravity.CENTER);
        badge.setSingleLine(true);
        badge.setPadding(dp(ctx, 3), 0, dp(ctx, 3), 0);
        badge.setBackground(pill(ctx, TokenUsage.levelColor(pct)));
        return badge;
    }

    // ---------- grouped cards / rows ----------
    /** Group title: small accent icon + uppercase Vietnamese label. */
    public static LinearLayout groupTitle(Context ctx, int resId, String text) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(ctx, compactMenu ? 4 : SPACE_XL), dp(ctx, compactMenu ? 4 : 22),
                dp(ctx, compactMenu ? 4 : SPACE_LG), dp(ctx, compactMenu ? 0 : 10));
        if (resId != 0) {
            android.widget.FrameLayout chip = iconTile(ctx, resId,
                    accent(ctx), accentSoft(ctx));
            int chipDp = compactMenu ? 14 : 28;
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    dp(ctx, chipDp), dp(ctx, chipDp));
            ilp.setMargins(0, 0, dp(ctx, compactMenu ? 6 : 9), 0);
            chip.setLayoutParams(ilp);
            box.addView(chip);
        }
        TextView tv = label(ctx, text.toUpperCase(),
                compactMenu ? COMPACT_GROUP_TEXT : TEXT_GROUP, text(ctx), true);
        tv.setLetterSpacing(0.08f);
        tv.setSingleLine(true);
        box.addView(tv);
        return box;
    }

    /** Back-compat section header (prefer groupTitle with an icon). */
    public static LinearLayout sectionTitle(Context ctx, String text) {
        return groupTitle(ctx, R.drawable.ic_list, text);
    }

    /**
     * Group container (Master UI 1.7.1): transparent; each row inside is
     * its own radius-20 card with soft shadow and 8dp spacing, so lists
     * never read as plain divider tables.
     */
    public static LinearLayout card(Context ctx) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setClipToOutline(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(ctx, SPACE_LG), 0, dp(ctx, SPACE_LG), 0);
        box.setLayoutParams(lp);
        return box;
    }

    /** Spacer only — Master UI lists use card spacing, not divider lines. */
    public static View divider(Context ctx) {
        View v = new View(ctx);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 2)));
        return v;
    }

    /** Leading icon in a soft rounded tile, as used by menu/settings rows. */
    private static final int[][] TILE_PALETTE_LIGHT = {
            {0xFF0E7C86, 0xFFE1F2F3}, {0xFF5B5BD6, 0xFFE9E9FB},
            {0xFF1E8E4F, 0xFFE2F4E9}, {0xFFB26A00, 0xFFFFF1DC},
            {0xFFC2185B, 0xFFFCE4EC}, {0xFF1565C0, 0xFFE3F0FB}};
    private static final int[][] TILE_PALETTE_DARK = {
            {0xFF2BB3BE, 0xFF15323A}, {0xFF9D9DF2, 0xFF26264A},
            {0xFF69D58C, 0xFF173325}, {0xFFFFC46B, 0xFF3A2E14},
            {0xFFF48FB1, 0xFF3A1E2A}, {0xFF82B4E8, 0xFF1B2E45}};

    public static android.widget.FrameLayout iconTile(Context ctx, int resId,
                                                      int tint, int bgColor) {
        // Master UI: soft coloured tile, colour rotates by icon so lists
        // scan by colour; explicit danger tint keeps its own colours.
        if (tint == accent(ctx) && bgColor == accentSoft(ctx) && resId != 0) {
            int[][] pal = night(ctx) ? TILE_PALETTE_DARK : TILE_PALETTE_LIGHT;
            int[] pair = pal[Math.abs(resId) % pal.length];
            tint = pair[0]; bgColor = pair[1];
        }
        android.widget.FrameLayout tile = new android.widget.FrameLayout(ctx);
        int tileDp = compactMenu ? COMPACT_TILE_DP : 40;
        int glyphDp = compactMenu ? 14 : 20;
        int s = dp(ctx, tileDp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
        lp.setMargins(0, 0, dp(ctx, compactMenu ? 6 : SPACE_MD), 0);
        tile.setLayoutParams(lp);
        tile.setBackground(rounded(bgColor, dp(ctx, compactMenu ? 8 : RADIUS_TILE)));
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
    public static LinearLayout row(Context ctx, int resId, String title, String sub,
                                   View trailing, View.OnClickListener click) {
        return row(ctx, resId, title, sub, trailing, click, false);
    }

    public static LinearLayout row(Context ctx, int resId, String title, String sub,
                                   View trailing, View.OnClickListener click,
                                   boolean danger) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(ctx, compactMenu ? COMPACT_ROW_DP : 62));
        if (compactMenu) {
            row.setPadding(dp(ctx, 5), dp(ctx, 1), dp(ctx, 5), dp(ctx, 1));
        } else {
            row.setPadding(dp(ctx, 14), dp(ctx, 11), dp(ctx, 14), dp(ctx, 11));
        }
        row.setContentDescription(title);
        row.setClipToOutline(true);
        row.setElevation(dp(ctx, Perf.elevationDp(Store.smoothMode(ctx), 2)));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.setMargins(0, 0, 0, dp(ctx, compactMenu ? 3 : SPACE_SM));
        row.setLayoutParams(rlp);
        if (click != null) {
            row.setClickable(true);
            row.setFocusable(true);
            row.setBackground(boundedRipple(ctx, surface(ctx),
                    compactMenu ? 11 : RADIUS_ROW));
            row.setOnClickListener(click);
        } else {
            row.setBackground(rounded(surface(ctx),
                    dp(ctx, compactMenu ? 11 : RADIUS_ROW)));
        }
        if (resId != 0) {
            row.addView(iconTile(ctx, resId,
                    danger ? danger(ctx) : accent(ctx),
                    danger ? (night(ctx) ? 0xFF33202A : 0xFFFCE8E9)
                            : accentSoft(ctx)));
        }
        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = label(ctx, title, compactMenu ? COMPACT_TEXT : TEXT_ROW,
                danger ? danger(ctx) : text(ctx), true);
        // Compact menu: short label may wrap to 2 lines in its half
        // cell; the sublabel is dropped (state/destination live in
        // the label itself) so every row stays one compact height.
        t.setSingleLine(!compactMenu);
        if (compactMenu) t.setMaxLines(2);
        texts.addView(t);
        if (!compactMenu && sub != null && !sub.isEmpty()) {
            TextView s = label(ctx, sub, TEXT_SUB, muted(ctx), false);
            s.setSingleLine(true);
            s.setPadding(0, dp(ctx, 2), 0, 0);
            texts.addView(s);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (trailing != null) row.addView(trailing);
        return row;
    }

    /** Back-compat row without icon (prefer the icon overload). */
    public static LinearLayout row(Context ctx, String title, String sub,
                                   View trailing, View.OnClickListener click) {
        return row(ctx, 0, title, sub, trailing, click);
    }

    /** Menu row: icon + label (+ sub), chevron unless a trailing is given. */
    public static LinearLayout menuRow(Context ctx, int resId, String title,
                                       String sub, View.OnClickListener click) {
        return row(ctx, resId, title, sub, valueChevron(ctx, null), click);
    }

    /** Value + chevron-icon trailing view for navigation rows. */
    public static LinearLayout valueChevron(Context ctx, String value) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        if (value != null && !value.isEmpty()) {
            TextView v = label(ctx, value, 12.5f, accent(ctx), true);
            v.setSingleLine(true);
            v.setMaxWidth(dp(ctx, 130));
            v.setPadding(dp(ctx, 10), dp(ctx, 4), dp(ctx, 10), dp(ctx, 4));
            v.setBackground(rounded(accentSoft(ctx), dp(ctx, RADIUS_PILL)));
            box.addView(v);
        }
        android.widget.FrameLayout chip = new android.widget.FrameLayout(ctx);
        chip.setBackground(rounded(surfaceMuted(ctx), dp(ctx, RADIUS_PILL)));
        ImageView chev = icon(ctx, R.drawable.ic_chevron_right, muted(ctx), 16);
        chev.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                dp(ctx, 16), dp(ctx, 16), Gravity.CENTER));
        chip.addView(chev);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                dp(ctx, 28), dp(ctx, 28));
        lp.setMargins(dp(ctx, 8), 0, 0, 0);
        chip.setLayoutParams(lp);
        box.addView(chip);
        return box;
    }

    public static Switch toggle(Context ctx, boolean checked,
                                Consumer<Boolean> onChange) {
        Switch sw = new Switch(ctx);
        sw.setChecked(checked);
        int[][] states = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(states,
                new int[]{Color.WHITE, night(ctx) ? 0xFF8A979D : 0xFFFAFAFA}));
        sw.setTrackTintList(new ColorStateList(states,
                new int[]{accent(ctx), night(ctx) ? 0xFF3A454B : 0xFFCFD8DB}));
        if (onChange != null) {
            sw.setOnCheckedChangeListener((v, isChecked) -> onChange.accept(isChecked));
        }
        return sw;
    }

    /** Status pill: soft bg + coloured label (Đang bật/Đã kết nối…). */
    public static TextView statusPill(Context ctx, String text, boolean ok) {
        TextView v = label(ctx, text, 12, ok ? success(ctx) : muted(ctx), true);
        v.setSingleLine(true);
        v.setPadding(dp(ctx, 10), dp(ctx, 4), dp(ctx, 10), dp(ctx, 4));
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
        box.setPadding(dp(ctx, 32), dp(ctx, 28), dp(ctx, 32), dp(ctx, 20));
        box.setBackground(rounded(surface(ctx), dp(ctx, RADIUS_CARD)));
        box.setElevation(dp(ctx, Perf.elevationDp(Store.smoothMode(ctx), 2)));
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.setMargins(0, 0, 0, dp(ctx, 8));
        box.setLayoutParams(elp);
        android.widget.FrameLayout tile = iconTile(ctx, resId, accent(ctx),
                accentSoft(ctx));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                dp(ctx, 52), dp(ctx, 52));
        tlp.setMargins(0, 0, 0, dp(ctx, 12));
        tile.setLayoutParams(tlp);
        box.addView(tile);
        TextView t = label(ctx, title, 15.5f, text(ctx), true);
        t.setGravity(Gravity.CENTER);
        box.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView s = label(ctx, sub, 13, muted(ctx), false);
            s.setGravity(Gravity.CENTER);
            s.setPadding(0, dp(ctx, 5), 0, 0);
            box.addView(s);
        }
        if (action != null && actionLabel != null) {
            View btn = iconLabelButton(ctx, actionIcon, actionLabel,
                    true, false, action);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(ctx, 48));
            blp.setMargins(0, dp(ctx, 16), 0, 0);
            btn.setLayoutParams(blp);
            box.addView(btn);
        }
        return box;
    }

    /** Style a text input: soft fill, radius 14, themed text/hint/font. */
    public static EditText styleInput(Context ctx, EditText input) {
        input.setBackground(rounded(surfaceMuted(ctx), dp(ctx, RADIUS_BUTTON)));
        input.setTextColor(text(ctx));
        input.setHintTextColor(muted(ctx));
        input.setTypeface(font(ctx, false));
        input.setTextSize(TEXT_ROW);
        input.setPadding(dp(ctx, 14), dp(ctx, SPACE_MD),
                dp(ctx, 14), dp(ctx, SPACE_MD));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(ctx, SPACE_SM), 0, dp(ctx, SPACE_SM));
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
        root.setBackground(roundedTop(bg(ctx), dp(ctx, RADIUS_SHEET)));
        root.setPadding(dp(ctx, compactMenu ? 10 : SPACE_XL), dp(ctx, compactMenu ? 4 : 10),
                dp(ctx, compactMenu ? 10 : SPACE_XL), dp(ctx, compactMenu ? 8 : 18));

        View grabber = new View(ctx);
        grabber.setBackground(rounded(dividerColor(ctx), dp(ctx, RADIUS_PILL)));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                dp(ctx, 40), dp(ctx, 4));
        glp.gravity = Gravity.CENTER_HORIZONTAL;
        glp.setMargins(0, 0, 0, dp(ctx, compactMenu ? 4 : 14));
        grabber.setLayoutParams(glp);
        root.addView(grabber);

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        if (titleIcon != 0) header.addView(iconTile(ctx, titleIcon,
                accent(ctx), accentSoft(ctx)));
        TextView t = label(ctx, title, compactMenu ? 14.5f : 17.5f, text(ctx), true);
        t.setTypeface(fontBold(ctx));
        t.setMaxLines(2);
        header.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(header);

        if (message != null && !message.isEmpty()) {
            TextView m = label(ctx, message, 13, muted(ctx), false);
            m.setEllipsize(null);
            m.setPadding(0, dp(ctx, 8), 0, 0);
            m.setLineSpacing(dp(ctx, 3), 1f);
            root.addView(m);
        }
        if (content != null) {
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.setMargins(0, dp(ctx, 8), 0, 0);
            if (content instanceof ScrollView) {
                // Cap scrollable sheet content so the header and the
                // icon+label actions always stay on screen.
                int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
                int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
                try {
                    content.measure(
                            View.MeasureSpec.makeMeasureSpec(
                                    Math.max(0, screenW - dp(ctx, 40)),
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
            actionBox.setPadding(0, dp(ctx, compactMenu ? 6 : SPACE_LG), 0, 0);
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
                            dp(ctx, compactMenu ? 36 : 50));
                    if (i > 0) blp.setMargins(0, dp(ctx, 10), 0, 0);
                } else {
                    blp = new LinearLayout.LayoutParams(0,
                            dp(ctx, compactMenu ? 36 : 50), 1f);
                    if (i > 0) blp.setMargins(dp(ctx, 10), 0, 0, 0);
                }
                btn.setLayoutParams(blp);
                actionBox.addView(btn);
            }
            root.addView(actionBox);
        }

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
}
