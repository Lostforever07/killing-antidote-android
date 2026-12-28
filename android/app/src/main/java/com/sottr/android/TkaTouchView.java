package com.sottr.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Custom mobile shooter touch HUD for The Killing Antidote.
 * Renders crisp resolution-independent translucent metallic-glass vector icons
 * with built-in Xbox button badges (A, B, X, Y, LT, RT, RB, LS, RS, START, BACK, etc.),
 * wired directly to native Xbox 360 / XInput (nativeSetPad).
 * Left stick mirrors D-Pad ONLY when a menu cursor is active so walking in 3D
 * gameplay never triggers the weapon wheel or flashlight.
 */
final class TkaTouchView extends View implements TouchOverlay {
    static final String PREF_TKA_LAYOUT = "tka_hud_layout_v1";
    static final String PREF_TKA_OPACITY = "tka_hud_opacity_v1";

    // XInput button bitmasks (matches PadView.java / runtime/src/xinput.c)
    private static final int DPAD_UP    = 0x0001;
    private static final int DPAD_DOWN  = 0x0002;
    private static final int DPAD_LEFT  = 0x0004;
    private static final int DPAD_RIGHT = 0x0008;
    private static final int START      = 0x0010;
    private static final int BACK       = 0x0020;
    private static final int LS         = 0x0040;
    private static final int RS         = 0x0080;
    private static final int LB         = 0x0100;
    private static final int RB         = 0x0200;
    private static final int A          = 0x1000;
    private static final int B          = 0x2000;
    private static final int X          = 0x4000;
    private static final int Y          = 0x8000;
    private static final int LT         = 1 << 16;
    private static final int RT         = 1 << 17;

    // Icon types for crisp vector rendering
    private static final int IC_SPRINT   = 1;
    private static final int IC_CROUCH   = 2;
    private static final int IC_JUMP     = 3;
    private static final int IC_PAUSE    = 4;
    private static final int IC_WEAPONS  = 5;
    private static final int IC_LIGHT    = 6;
    private static final int IC_PHONE    = 7;
    private static final int IC_SHOULDER = 8;
    private static final int IC_AIM      = 9;
    private static final int IC_FIRE     = 10;
    private static final int IC_MELEE    = 11;
    private static final int IC_RELOAD   = 12;
    private static final int IC_INTERACT = 13;
    private static final int IC_HOLSTER  = 14;
    private static final int IC_DODGE    = 15;
    private static final int IC_INV      = 16;
    private static final int IC_GRENADE  = 17;

    // Normalized camera look sensitivity multipliers (paired with nativeLook 1.85f)
    private static final float LOOK_SENS_X = 1.35f;
    private static final float LOOK_SENS_Y = 1.15f;

    private static final class Btn {
        final String label;
        final String badge;
        final int badgeColor;
        final int iconType;
        final boolean isPill;
        final float defNx, defNy, defNw, defNh;
        float nx, ny, scale = 1.0f;
        final int padBits;
        final boolean dragLook;
        final RectF rect = new RectF();
        boolean pressed;

        Btn(String label, String badge, int badgeColor, int iconType, boolean isPill,
            float nx, float ny, float nw, float nh, int padBits, boolean dragLook) {
            this.label = label;
            this.badge = badge;
            this.badgeColor = badgeColor;
            this.iconType = iconType;
            this.isPill = isPill;
            this.defNx = this.nx = nx;
            this.defNy = this.ny = ny;
            this.defNw = nw;
            this.defNh = nh;
            this.padBits = padBits;
            this.dragLook = dragLook;
        }
    }

    private final List<Btn> buttons = new ArrayList<>();
    private final RectF stickRect = new RectF();
    private float stickNx = 0.142f, stickNy = 0.696f, stickScale = 1.0f;
    private float stickCx, stickCy, stickR;
    private float thumbX, thumbY;
    private int stickPtr = -1;
    private float lx, ly; // XInput left stick [-1..1], +ly = up
    private int stickDpadBits;

    // Active pointer tracking
    private final Map<Integer, Btn> ptrBtn = new HashMap<>();
    private final Map<Integer, float[]> ptrLook = new HashMap<>();
    private final Map<Integer, float[]> ptrTap = new HashMap<>(); // [startX, startY, movedFlag]
    private final Map<Integer, Long> ptrTapTime = new HashMap<>();
    private boolean hiddenForGamepad;

    // Editor state
    private boolean editMode;
    private float hudOpacity = 0.85f;
    private Btn editSelectedBtn;
    private boolean editSelectedStick;
    private float editDragDx, editDragDy;

    // Reusable paints & paths
    private final Paint glassBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glassStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint accentArcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgeBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgeTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knobPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selectPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmpRect = new RectF();
    private final Path tmpPath = new Path();

    TkaTouchView(Context ctx) {
        super(ctx);
        setFocusable(false);
        setClickable(false);

        glassBgPaint.setStyle(Paint.Style.FILL);
        glassBgPaint.setColor(Color.argb(145, 20, 22, 27));

        glassStrokePaint.setStyle(Paint.Style.STROKE);
        glassStrokePaint.setStrokeWidth(2.6f);
        glassStrokePaint.setColor(Color.argb(165, 225, 232, 240));

        accentArcPaint.setStyle(Paint.Style.STROKE);
        accentArcPaint.setStrokeWidth(3.4f);
        accentArcPaint.setStrokeCap(Paint.Cap.ROUND);
        accentArcPaint.setColor(Color.argb(220, 232, 58, 58));

        pressPaint.setStyle(Paint.Style.FILL);
        pressPaint.setColor(Color.argb(95, 235, 62, 62));

        iconFillPaint.setStyle(Paint.Style.FILL);
        iconFillPaint.setColor(Color.WHITE);

        iconStrokePaint.setStyle(Paint.Style.STROKE);
        iconStrokePaint.setStrokeCap(Paint.Cap.ROUND);
        iconStrokePaint.setStrokeJoin(Paint.Join.ROUND);
        iconStrokePaint.setColor(Color.WHITE);

        pillTextPaint.setColor(Color.WHITE);
        pillTextPaint.setTextAlign(Paint.Align.CENTER);
        pillTextPaint.setFakeBoldText(true);

        badgeBgPaint.setStyle(Paint.Style.FILL);
        badgeBgPaint.setColor(Color.argb(215, 14, 16, 20));

        badgeTextPaint.setTextAlign(Paint.Align.CENTER);
        badgeTextPaint.setFakeBoldText(true);

        knobPaint.setStyle(Paint.Style.FILL);
        knobPaint.setColor(Color.argb(140, 255, 255, 255));

        selectPaint.setStyle(Paint.Style.STROKE);
        selectPaint.setStrokeWidth(4f);
        selectPaint.setColor(Color.argb(235, 235, 185, 85));

        final int COL_A   = Color.rgb(110, 235, 130); // Xbox A green
        final int COL_B   = Color.rgb(255, 105, 105); // Xbox B red
        final int COL_X   = Color.rgb(105, 185, 255); // Xbox X blue
        final int COL_Y   = Color.rgb(255, 210, 95);  // Xbox Y yellow
        final int COL_NEU = Color.rgb(230, 235, 242); // Neutral white-silver

        // Top row pills & utility buttons
        addBtn("SPRINT",   "LS",    COL_NEU, IC_SPRINT,   true,  0.095f, 0.098f, 0.098f, 0.086f, LS,         false);
        addBtn("CROUCH",   "RS",    COL_NEU, IC_CROUCH,   true,  0.205f, 0.098f, 0.098f, 0.086f, RS,         false);
        addBtn("JUMP",     "Y",     COL_Y,   IC_JUMP,     true,  0.315f, 0.098f, 0.096f, 0.086f, Y,          false);
        addBtn("PAUSE",    "START", COL_NEU, IC_PAUSE,    true,  0.422f, 0.098f, 0.090f, 0.082f, START,      false);
        addBtn("WEAPONS",  "D\u2192", COL_NEU, IC_WEAPONS, false, 0.535f, 0.105f, 0.085f, 0.145f, DPAD_RIGHT, false);
        addBtn("LIGHT",    "D\u2193", COL_NEU, IC_LIGHT,   false, 0.812f, 0.105f, 0.082f, 0.140f, DPAD_DOWN,  false);
        addBtn("PHONE",    "LB+BK", COL_NEU, IC_PHONE,    false, 0.930f, 0.105f, 0.082f, 0.140f, LB | BACK,  false);

        // Left side shoulder swap
        addBtn("SHOULDER", "LB+RS", COL_NEU, IC_SHOULDER, false, 0.098f, 0.305f, 0.082f, 0.140f, LB | RS,    false);

        // Right combat cluster
        addBtn("AIM",      "LT",    COL_NEU, IC_AIM,      false, 0.868f, 0.294f, 0.096f, 0.172f, LT,         true);
        addBtn("FIRE",     "RT",    COL_B,   IC_FIRE,     false, 0.735f, 0.462f, 0.128f, 0.225f, RT,         true);
        addBtn("MELEE",    "RB",    COL_NEU, IC_MELEE,    false, 0.910f, 0.496f, 0.102f, 0.178f, RB,         false);
        addBtn("RELOAD",   "X",     COL_X,   IC_RELOAD,   false, 0.820f, 0.655f, 0.090f, 0.158f, X,          false);
        addBtn("HOLSTER",  "LB+RB", COL_NEU, IC_HOLSTER,  false, 0.755f, 0.812f, 0.086f, 0.150f, LB | RB,    false);
        addBtn("DODGE",    "B",     COL_B,   IC_DODGE,    false, 0.918f, 0.865f, 0.102f, 0.178f, B,          false);

        // Bottom row
        addBtn("INTERACT", "A",     COL_A,   IC_INTERACT, false, 0.352f, 0.868f, 0.090f, 0.158f, A,          false);
        addBtn("INV",      "BACK",  COL_NEU, IC_INV,      false, 0.498f, 0.878f, 0.084f, 0.148f, BACK,       false);
        addBtn("GRENADE",  "LB+RT", COL_NEU, IC_GRENADE,  false, 0.630f, 0.878f, 0.084f, 0.148f, LB | RT,    false);

        loadCustom();
    }

    private void addBtn(String label, String badge, int badgeColor, int iconType, boolean isPill,
                        float nx, float ny, float nw, float nh, int padBits, boolean dragLook) {
        buttons.add(new Btn(label, badge, badgeColor, iconType, isPill, nx, ny, nw, nh, padBits, dragLook));
    }

    void setEditMode(boolean on) {
        editMode = on;
        if (on) {
            hiddenForGamepad = false;
            setVisibility(VISIBLE);
        }
        invalidate();
    }

    float getOpacity() { return hudOpacity; }

    void setOpacity(float op) {
        hudOpacity = Math.max(0.20f, Math.min(1.0f, op));
        invalidate();
    }

    void adjustSelectedSize(float mult) {
        if (editSelectedStick) {
            stickScale = Math.max(0.55f, Math.min(1.65f, stickScale * mult));
        } else if (editSelectedBtn != null) {
            editSelectedBtn.scale = Math.max(0.55f, Math.min(1.65f, editSelectedBtn.scale * mult));
        } else {
            stickScale = Math.max(0.55f, Math.min(1.65f, stickScale * mult));
            for (Btn b : buttons) b.scale = Math.max(0.55f, Math.min(1.65f, b.scale * mult));
        }
        relayout(getWidth(), getHeight());
        invalidate();
    }

    void resetCustom() {
        stickNx = 0.142f; stickNy = 0.696f; stickScale = 1.0f;
        for (Btn b : buttons) {
            b.nx = b.defNx;
            b.ny = b.defNy;
            b.scale = 1.0f;
        }
        hudOpacity = 0.85f;
        relayout(getWidth(), getHeight());
        invalidate();
    }

    void saveCustom() {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.US, "STICK=%.4f,%.4f,%.3f;", stickNx, stickNy, stickScale));
        for (Btn b : buttons) {
            sb.append(String.format(Locale.US, "%s=%.4f,%.4f,%.3f;", b.label, b.nx, b.ny, b.scale));
        }
        getContext().getSharedPreferences(Launcher.PREFS, Context.MODE_PRIVATE).edit()
                .putString(PREF_TKA_LAYOUT, sb.toString())
                .putFloat(PREF_TKA_OPACITY, hudOpacity)
                .apply();
    }

    static void clearSaved(SharedPreferences.Editor e) {
        e.remove(PREF_TKA_LAYOUT).remove(PREF_TKA_OPACITY);
    }

    private void loadCustom() {
        try {
            SharedPreferences p = getContext().getSharedPreferences(Launcher.PREFS, Context.MODE_PRIVATE);
            hudOpacity = Math.max(0.20f, Math.min(1.0f, p.getFloat(PREF_TKA_OPACITY, 0.85f)));
            String raw = p.getString(PREF_TKA_LAYOUT, "");
            if (raw == null || raw.isEmpty()) return;
            for (String entry : raw.split(";")) {
                int eq = entry.indexOf('=');
                if (eq <= 0) continue;
                String k = entry.substring(0, eq);
                String[] vals = entry.substring(eq + 1).split(",");
                if (vals.length < 3) continue;
                float x = Float.parseFloat(vals[0]);
                float y = Float.parseFloat(vals[1]);
                float sc = Math.max(0.55f, Math.min(1.65f, Float.parseFloat(vals[2])));
                if ("STICK".equals(k)) {
                    stickNx = x; stickNy = y; stickScale = sc;
                } else {
                    for (Btn b : buttons) {
                        if (b.label.equals(k)) { b.nx = x; b.ny = y; b.scale = sc; break; }
                    }
                }
            }
        } catch (Throwable ignored) { }
    }

    private void relayout(int w, int h) {
        if (w <= 0 || h <= 0) return;
        float sr = h * 0.185f * stickScale;
        stickCx = w * stickNx;
        stickCy = h * stickNy;
        stickR = sr;
        stickRect.set(stickCx - sr, stickCy - sr, stickCx + sr, stickCy + sr);
        thumbX = stickCx;
        thumbY = stickCy;

        for (Btn b : buttons) {
            float cx = w * b.nx;
            float cy = h * b.ny;
            float bh = h * b.defNh * b.scale;
            float bw = b.isPill ? (w * b.defNw * b.scale) : bh;
            b.rect.set(cx - bw * 0.5f, cy - bh * 0.5f, cx + bw * 0.5f, cy + bh * 0.5f);
        }
        pillTextPaint.setTextSize(h * 0.028f);
        badgeTextPaint.setTextSize(h * 0.020f);
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        relayout(w, h);
    }

    private static boolean isMenuCursorActive() {
        try {
            return (SottrActivity.nativeInputContext() & 1) != 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        if (hiddenForGamepad && !editMode) return;
        float op = hudOpacity;
        int alphaBg = Math.round(135 * op);
        int alphaStroke = Math.round(175 * op);
        int alphaIcon = Math.round(235 * op);

        // Draw clean metallic-glass joystick
        glassBgPaint.setAlpha(stickPtr >= 0 ? Math.min(200, alphaBg + 40) : alphaBg);
        canvas.drawCircle(stickCx, stickCy, stickR, glassBgPaint);
        glassStrokePaint.setAlpha(alphaStroke);
        canvas.drawCircle(stickCx, stickCy, stickR, glassStrokePaint);
        accentArcPaint.setAlpha(Math.round(215 * op));
        tmpRect.set(stickCx - stickR, stickCy - stickR, stickCx + stickR, stickCy + stickR);
        canvas.drawArc(tmpRect, -25f, 115f, false, accentArcPaint);

        // Directional chevrons on joystick
        iconStrokePaint.setAlpha(Math.round(155 * op));
        iconStrokePaint.setStrokeWidth(Math.max(2.2f, stickR * 0.032f));
        float chOff = stickR * 0.72f;
        float chSz = stickR * 0.11f;
        drawChevron(canvas, stickCx, stickCy - chOff, 0f, -chSz);
        drawChevron(canvas, stickCx, stickCy + chOff, 0f,  chSz);
        drawChevron(canvas, stickCx - chOff, stickCy, -chSz, 0f);
        drawChevron(canvas, stickCx + chOff, stickCy,  chSz, 0f);

        // Inner thumb knob
        float knobR = stickR * 0.34f;
        knobPaint.setAlpha(stickPtr >= 0 ? 185 : Math.round(95 * op));
        canvas.drawCircle(thumbX, thumbY, knobR, knobPaint);
        glassStrokePaint.setAlpha(Math.round(195 * op));
        canvas.drawCircle(thumbX, thumbY, knobR, glassStrokePaint);

        if (editMode && editSelectedStick) {
            canvas.drawOval(stickRect, selectPaint);
        }

        // Draw all control buttons with crisp vector icons + Xbox badge pills
        for (Btn b : buttons) {
            drawButton(canvas, b, alphaBg, alphaStroke, alphaIcon, op);
            if (editMode && editSelectedBtn == b) {
                canvas.drawRect(b.rect, selectPaint);
            }
        }
    }

    private void drawChevron(Canvas c, float cx, float cy, float dx, float dy) {
        tmpPath.reset();
        if (dy != 0f) {
            tmpPath.moveTo(cx - Math.abs(dy), cy - dy * 0.45f);
            tmpPath.lineTo(cx, cy + dy * 0.55f);
            tmpPath.lineTo(cx + Math.abs(dy), cy - dy * 0.45f);
        } else {
            tmpPath.moveTo(cx - dx * 0.45f, cy - Math.abs(dx));
            tmpPath.lineTo(cx + dx * 0.55f, cy);
            tmpPath.lineTo(cx - dx * 0.45f, cy + Math.abs(dx));
        }
        c.drawPath(tmpPath, iconStrokePaint);
    }

    private void drawButton(Canvas canvas, Btn b, int alphaBg, int alphaStroke, int alphaIcon, float op) {
        float cx = b.rect.centerX();
        float cy = b.rect.centerY();
        float r = Math.min(b.rect.width(), b.rect.height()) * 0.5f;

        glassBgPaint.setAlpha(b.pressed ? Math.min(220, alphaBg + 55) : alphaBg);
        glassStrokePaint.setAlpha(b.pressed ? 245 : alphaStroke);
        accentArcPaint.setAlpha(b.pressed ? 255 : Math.round(205 * op));

        if (b.isPill) {
            float rad = b.rect.height() * 0.34f;
            canvas.drawRoundRect(b.rect, rad, rad, glassBgPaint);
            if (b.pressed) canvas.drawRoundRect(b.rect, rad, rad, pressPaint);
            canvas.drawRoundRect(b.rect, rad, rad,
                    (b.iconType == IC_JUMP || b.iconType == IC_PAUSE) ? accentArcPaint : glassStrokePaint);

            // Pill text (slightly shifted up to leave room for badge)
            pillTextPaint.setAlpha(alphaIcon);
            float ty = cy - r * 0.08f - (pillTextPaint.descent() + pillTextPaint.ascent()) * 0.5f;
            canvas.drawText(b.label, cx, ty, pillTextPaint);
        } else {
            canvas.drawCircle(cx, cy, r, glassBgPaint);
            if (b.pressed) canvas.drawCircle(cx, cy, r, pressPaint);
            canvas.drawCircle(cx, cy, r, glassStrokePaint);
            tmpRect.set(cx - r, cy - r, cx + r, cy + r);
            canvas.drawArc(tmpRect, 15f, 75f, false, accentArcPaint);

            // Draw crisp vector icon centered slightly above badge
            drawVectorIcon(canvas, b.iconType, cx, cy - r * 0.08f, r * 0.50f, alphaIcon);
        }

        // Draw miniature Xbox button badge pill at bottom edge (e.g., A, B, X, Y, LT, RT, START)
        if (b.badge != null && !b.badge.isEmpty()) {
            float bh = Math.max(18f, getHeight() * 0.028f);
            float tw = badgeTextPaint.measureText(b.badge);
            float bw = Math.max(bh * 1.15f, tw + bh * 0.65f);
            float by = b.rect.bottom - bh * 0.28f;
            tmpRect.set(cx - bw * 0.5f, by - bh * 0.5f, cx + bw * 0.5f, by + bh * 0.5f);
            badgeBgPaint.setAlpha(Math.round(225 * op));
            canvas.drawRoundRect(tmpRect, bh * 0.45f, bh * 0.45f, badgeBgPaint);
            badgeTextPaint.setColor(b.badgeColor);
            badgeTextPaint.setAlpha(Math.round(250 * op));
            float bty = by - (badgeTextPaint.descent() + badgeTextPaint.ascent()) * 0.5f;
            canvas.drawText(b.badge, cx, bty, badgeTextPaint);
        }
    }

    private void drawVectorIcon(Canvas c, int type, float cx, float cy, float s, int alpha) {
        iconFillPaint.setAlpha(alpha);
        iconStrokePaint.setAlpha(alpha);
        iconStrokePaint.setStrokeWidth(Math.max(2.4f, s * 0.14f));

        switch (type) {
            case IC_AIM: {
                // Crisp crosshair
                c.drawCircle(cx, cy, s * 0.68f, iconStrokePaint);
                c.drawLine(cx - s, cy, cx - s * 0.35f, cy, iconStrokePaint);
                c.drawLine(cx + s * 0.35f, cy, cx + s, cy, iconStrokePaint);
                c.drawLine(cx, cy - s, cx, cy - s * 0.35f, iconStrokePaint);
                c.drawLine(cx, cy + s * 0.35f, cx, cy + s, iconStrokePaint);
                c.drawCircle(cx, cy, s * 0.12f, iconFillPaint);
                break;
            }
            case IC_FIRE: {
                // Sleek pistol silhouette + muzzle flash
                tmpPath.reset();
                tmpPath.moveTo(cx - s * 0.78f, cy - s * 0.25f);
                tmpPath.lineTo(cx + s * 0.45f, cy - s * 0.25f);
                tmpPath.lineTo(cx + s * 0.45f, cy + s * 0.08f);
                tmpPath.lineTo(cx - s * 0.22f, cy + s * 0.08f);
                tmpPath.lineTo(cx - s * 0.45f, cy + s * 0.68f);
                tmpPath.lineTo(cx - s * 0.78f, cy + s * 0.62f);
                tmpPath.lineTo(cx - s * 0.60f, cy + s * 0.05f);
                tmpPath.lineTo(cx - s * 0.78f, cy + s * 0.05f);
                tmpPath.close();
                c.drawPath(tmpPath, iconFillPaint);
                // Muzzle rays
                c.drawLine(cx + s * 0.60f, cy - s * 0.10f, cx + s * 0.92f, cy - s * 0.10f, iconStrokePaint);
                c.drawLine(cx + s * 0.58f, cy - s * 0.28f, cx + s * 0.85f, cy - s * 0.50f, iconStrokePaint);
                c.drawLine(cx + s * 0.58f, cy + s * 0.08f, cx + s * 0.85f, cy + s * 0.30f, iconStrokePaint);
                break;
            }
            case IC_MELEE: {
                // Raised fist icon
                tmpRect.set(cx - s * 0.55f, cy - s * 0.45f, cx + s * 0.55f, cy + s * 0.35f);
                c.drawRoundRect(tmpRect, s * 0.22f, s * 0.22f, iconStrokePaint);
                c.drawLine(cx - s * 0.20f, cy - s * 0.45f, cx - s * 0.20f, cy - s * 0.02f, iconStrokePaint);
                c.drawLine(cx + s * 0.15f, cy - s * 0.45f, cx + s * 0.15f, cy - s * 0.02f, iconStrokePaint);
                c.drawLine(cx - s * 0.32f, cy + s * 0.35f, cx - s * 0.32f, cy + s * 0.72f, iconStrokePaint);
                c.drawLine(cx + s * 0.32f, cy + s * 0.35f, cx + s * 0.32f, cy + s * 0.72f, iconStrokePaint);
                break;
            }
            case IC_RELOAD: {
                // Circular reload arrow + 2 bullets
                tmpRect.set(cx - s * 0.78f, cy - s * 0.78f, cx + s * 0.78f, cy + s * 0.78f);
                c.drawArc(tmpRect, -130f, 275f, false, iconStrokePaint);
                c.drawLine(cx + s * 0.58f, cy - s * 0.58f, cx + s * 0.86f, cy - s * 0.48f, iconStrokePaint);
                c.drawLine(cx + s * 0.58f, cy - s * 0.58f, cx + s * 0.50f, cy - s * 0.88f, iconStrokePaint);
                c.drawLine(cx - s * 0.20f, cy - s * 0.28f, cx - s * 0.20f, cy + s * 0.32f, iconStrokePaint);
                c.drawLine(cx + s * 0.20f, cy - s * 0.28f, cx + s * 0.20f, cy + s * 0.32f, iconStrokePaint);
                break;
            }
            case IC_INTERACT: {
                // Open door / interact icon
                tmpRect.set(cx - s * 0.55f, cy - s * 0.75f, cx + s * 0.55f, cy + s * 0.75f);
                c.drawRect(tmpRect, iconStrokePaint);
                c.drawLine(cx + s * 0.15f, cy - s * 0.75f, cx + s * 0.15f, cy + s * 0.75f, iconStrokePaint);
                c.drawCircle(cx - s * 0.08f, cy + s * 0.05f, s * 0.10f, iconFillPaint);
                break;
            }
            case IC_DODGE: {
                // Dashing figure + speed lines
                c.drawCircle(cx + s * 0.25f, cy - s * 0.55f, s * 0.20f, iconFillPaint);
                c.drawLine(cx + s * 0.15f, cy - s * 0.30f, cx - s * 0.12f, cy + s * 0.20f, iconStrokePaint);
                c.drawLine(cx - s * 0.12f, cy + s * 0.20f, cx + s * 0.42f, cy + s * 0.65f, iconStrokePaint);
                c.drawLine(cx - s * 0.12f, cy + s * 0.20f, cx - s * 0.58f, cy + s * 0.65f, iconStrokePaint);
                c.drawLine(cx - s * 0.78f, cy - s * 0.18f, cx - s * 0.35f, cy - s * 0.18f, iconStrokePaint);
                c.drawLine(cx - s * 0.85f, cy + s * 0.10f, cx - s * 0.45f, cy + s * 0.10f, iconStrokePaint);
                break;
            }
            case IC_INV: {
                // Backpack icon
                tmpRect.set(cx - s * 0.56f, cy - s * 0.45f, cx + s * 0.56f, cy + s * 0.72f);
                c.drawRoundRect(tmpRect, s * 0.24f, s * 0.24f, iconStrokePaint);
                tmpRect.set(cx - s * 0.26f, cy - s * 0.75f, cx + s * 0.26f, cy - s * 0.42f);
                c.drawArc(tmpRect, 180f, 180f, false, iconStrokePaint);
                tmpRect.set(cx - s * 0.34f, cy + s * 0.05f, cx + s * 0.34f, cy + s * 0.48f);
                c.drawRoundRect(tmpRect, s * 0.10f, s * 0.10f, iconStrokePaint);
                break;
            }
            case IC_GRENADE: {
                // Grenade icon
                tmpRect.set(cx - s * 0.45f, cy - s * 0.28f, cx + s * 0.45f, cy + s * 0.74f);
                c.drawOval(tmpRect, iconStrokePaint);
                c.drawLine(cx - s * 0.42f, cy + s * 0.22f, cx + s * 0.42f, cy + s * 0.22f, iconStrokePaint);
                c.drawLine(cx, cy - s * 0.28f, cx, cy + s * 0.72f, iconStrokePaint);
                c.drawLine(cx, cy - s * 0.28f, cx, cy - s * 0.65f, iconStrokePaint);
                c.drawLine(cx - s * 0.22f, cy - s * 0.65f, cx + s * 0.35f, cy - s * 0.65f, iconStrokePaint);
                break;
            }
            case IC_HOLSTER: {
                // Pistol + down arrow
                c.drawLine(cx - s * 0.58f, cy - s * 0.32f, cx + s * 0.22f, cy - s * 0.32f, iconStrokePaint);
                c.drawLine(cx - s * 0.42f, cy - s * 0.32f, cx - s * 0.58f, cy + s * 0.28f, iconStrokePaint);
                c.drawLine(cx + s * 0.42f, cy - s * 0.42f, cx + s * 0.42f, cy + s * 0.58f, iconStrokePaint);
                c.drawLine(cx + s * 0.18f, cy + s * 0.34f, cx + s * 0.42f, cy + s * 0.60f, iconStrokePaint);
                c.drawLine(cx + s * 0.66f, cy + s * 0.34f, cx + s * 0.42f, cy + s * 0.60f, iconStrokePaint);
                break;
            }
            case IC_LIGHT: {
                // Flashlight + rays
                c.drawLine(cx - s * 0.58f, cy + s * 0.52f, cx + s * 0.18f, cy - s * 0.24f, iconStrokePaint);
                c.drawLine(cx + s * 0.02f, cy - s * 0.42f, cx + s * 0.36f, cy - s * 0.08f, iconStrokePaint);
                c.drawLine(cx + s * 0.32f, cy - s * 0.48f, cx + s * 0.68f, cy - s * 0.72f, iconStrokePaint);
                c.drawLine(cx + s * 0.46f, cy - s * 0.24f, cx + s * 0.80f, cy - s * 0.32f, iconStrokePaint);
                break;
            }
            case IC_PHONE: {
                // Smartphone icon
                tmpRect.set(cx - s * 0.42f, cy - s * 0.72f, cx + s * 0.42f, cy + s * 0.72f);
                c.drawRoundRect(tmpRect, s * 0.14f, s * 0.14f, iconStrokePaint);
                c.drawCircle(cx, cy + s * 0.48f, s * 0.08f, iconFillPaint);
                break;
            }
            case IC_WEAPONS: {
                // Weapon swap icon
                c.drawLine(cx - s * 0.58f, cy - s * 0.15f, cx + s * 0.58f, cy - s * 0.15f, iconStrokePaint);
                c.drawLine(cx - s * 0.38f, cy - s * 0.15f, cx - s * 0.52f, cy + s * 0.42f, iconStrokePaint);
                c.drawLine(cx + s * 0.30f, cy - s * 0.52f, cx + s * 0.58f, cy - s * 0.52f, iconStrokePaint);
                c.drawLine(cx - s * 0.58f, cy + s * 0.58f, cx + s * 0.58f, cy + s * 0.58f, iconStrokePaint);
                break;
            }
            case IC_SHOULDER: {
                // Left-right camera swap arrows
                c.drawLine(cx - s * 0.68f, cy - s * 0.22f, cx + s * 0.68f, cy - s * 0.22f, iconStrokePaint);
                c.drawLine(cx + s * 0.40f, cy - s * 0.48f, cx + s * 0.68f, cy - s * 0.22f, iconStrokePaint);
                c.drawLine(cx + s * 0.40f, cy + s * 0.04f, cx + s * 0.68f, cy - s * 0.22f, iconStrokePaint);
                c.drawLine(cx - s * 0.68f, cy + s * 0.34f, cx + s * 0.68f, cy + s * 0.34f, iconStrokePaint);
                c.drawLine(cx - s * 0.40f, cy + s * 0.08f, cx - s * 0.68f, cy + s * 0.34f, iconStrokePaint);
                c.drawLine(cx - s * 0.40f, cy + s * 0.60f, cx - s * 0.68f, cy + s * 0.34f, iconStrokePaint);
                break;
            }
            default:
                break;
        }
    }

    private Btn hitTest(float x, float y) {
        for (int i = buttons.size() - 1; i >= 0; i--) {
            Btn b = buttons.get(i);
            float pad = Math.min(b.rect.width(), b.rect.height()) * 0.08f;
            if (x >= b.rect.left - pad && x <= b.rect.right + pad
                    && y >= b.rect.top - pad && y <= b.rect.bottom + pad) {
                return b;
            }
        }
        return null;
    }

    private void publishPad() {
        int held = stickDpadBits;
        for (Btn b : buttons) b.pressed = false;
        for (Btn b : ptrBtn.values()) {
            b.pressed = true;
            held |= b.padBits;
        }
        int lt = (held & LT) != 0 ? 255 : 0;
        int rt = (held & RT) != 0 ? 255 : 0;
        int ilx = (int) (Math.max(-1f, Math.min(1f, lx)) * 32767f);
        int ily = (int) (Math.max(-1f, Math.min(1f, ly)) * 32767f);
        try {
            SottrActivity.nativeSetPad(held & 0xFFFF, lt, rt, ilx, ily, 0, 0);
        } catch (Throwable ignored) { }
    }

    private void updateStick(float x, float y) {
        float dx = x - stickCx;
        float dy = y - stickCy;
        float dist = (float) Math.hypot(dx, dy);
        float maxD = stickR * 0.65f;
        if (dist > maxD && dist > 1f) {
            dx = dx * (maxD / dist);
            dy = dy * (maxD / dist);
        }
        thumbX = stickCx + dx;
        thumbY = stickCy + dy;

        lx = maxD > 1f ? (dx / maxD) : 0f;
        ly = maxD > 1f ? (-dy / maxD) : 0f; // XInput +Y is up

        // Mirror D-Pad ONLY when menu/cursor is active so walking in 3D never opens weapon wheel / flashlight
        int sb = 0;
        if (isMenuCursorActive()) {
            if (ly >  0.55f) sb |= DPAD_UP;
            if (ly < -0.55f) sb |= DPAD_DOWN;
            if (lx < -0.55f) sb |= DPAD_LEFT;
            if (lx >  0.55f) sb |= DPAD_RIGHT;
        }
        stickDpadBits = sb;
        publishPad();
    }

    private void releaseStick() {
        stickPtr = -1;
        thumbX = stickCx;
        thumbY = stickCy;
        lx = 0f;
        ly = 0f;
        stickDpadBits = 0;
        publishPad();
    }

    private boolean handleEditTouch(MotionEvent ev) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return true;
        float x = ev.getX(), y = ev.getY();
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                Btn hit = hitTest(x, y);
                if (hit != null) {
                    editSelectedBtn = hit;
                    editSelectedStick = false;
                    editDragDx = hit.rect.centerX() - x;
                    editDragDy = hit.rect.centerY() - y;
                } else if (Math.hypot(x - stickCx, y - stickCy) <= stickR * 1.15f) {
                    editSelectedBtn = null;
                    editSelectedStick = true;
                    editDragDx = stickCx - x;
                    editDragDy = stickCy - y;
                } else {
                    editSelectedBtn = null;
                    editSelectedStick = false;
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                float cx = Math.max(w * 0.04f, Math.min(w * 0.96f, x + editDragDx));
                float cy = Math.max(h * 0.08f, Math.min(h * 0.94f, y + editDragDy));
                if (editSelectedStick) {
                    stickNx = cx / w;
                    stickNy = cy / h;
                    relayout(w, h);
                    invalidate();
                } else if (editSelectedBtn != null) {
                    editSelectedBtn.nx = cx / w;
                    editSelectedBtn.ny = cy / h;
                    relayout(w, h);
                    invalidate();
                }
                return true;
            }
            default:
                return true;
        }
    }

    @Override public boolean onTouchEvent(MotionEvent ev) {
        if (editMode) return handleEditTouch(ev);
        if (hiddenForGamepad) return false;
        int action = ev.getActionMasked();
        int idx = ev.getActionIndex();
        int pid = ev.getPointerId(idx);
        int w = getWidth(), h = getHeight();
        float tapSlop = Math.max(20f, h * 0.028f);

        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                float x = ev.getX(idx), y = ev.getY(idx);
                if (stickPtr < 0 && Math.hypot(x - stickCx, y - stickCy) <= stickR * 1.25f) {
                    stickPtr = pid;
                    updateStick(x, y);
                    invalidate();
                    return true;
                }
                Btn hit = hitTest(x, y);
                if (hit != null) {
                    ptrBtn.put(pid, hit);
                    publishPad();
                    if (hit.dragLook) {
                        ptrLook.put(pid, new float[]{x, y});
                    }
                    invalidate();
                    return true;
                }
                ptrLook.put(pid, new float[]{x, y});
                ptrTap.put(pid, new float[]{x, y, 0f});
                ptrTapTime.put(pid, SystemClock.uptimeMillis());
                return true;
            }

            case MotionEvent.ACTION_MOVE: {
                int count = ev.getPointerCount();
                boolean needDraw = false;
                for (int i = 0; i < count; i++) {
                    int id = ev.getPointerId(i);
                    float x = ev.getX(i), y = ev.getY(i);
                    float[] tap = ptrTap.get(id);
                    if (tap != null && tap[2] == 0f) {
                        if (Math.hypot(x - tap[0], y - tap[1]) > tapSlop) {
                            tap[2] = 1f;
                        }
                    }
                    if (id == stickPtr) {
                        updateStick(x, y);
                        needDraw = true;
                    } else if (ptrLook.containsKey(id) && w > 0 && h > 0) {
                        float[] prev = ptrLook.get(id);
                        float dx = ((x - prev[0]) / (float) w) * LOOK_SENS_X;
                        float dy = ((y - prev[1]) / (float) h) * LOOK_SENS_Y;
                        prev[0] = x;
                        prev[1] = y;
                        if (Math.abs(dx) > 0.0002f || Math.abs(dy) > 0.0002f) {
                            try { SottrActivity.nativeLook(dx, dy); } catch (Throwable ignored) { }
                        }
                    }
                }
                if (needDraw) invalidate();
                return true;
            }

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (action == MotionEvent.ACTION_CANCEL) {
                    clearInput("cancel");
                } else {
                    if (pid == stickPtr) releaseStick();
                    if (ptrBtn.remove(pid) != null) publishPad();
                    ptrLook.remove(pid);
                    float[] tap = ptrTap.remove(pid);
                    Long t0 = ptrTapTime.remove(pid);
                    if (tap != null && tap[2] == 0f && t0 != null && w > 0 && h > 0
                            && (SystemClock.uptimeMillis() - t0) < 350L) {
                        float nx = Math.max(0f, Math.min(1f, ev.getX(idx) / (float) w));
                        float ny = Math.max(0f, Math.min(1f, ev.getY(idx) / (float) h));
                        try { SottrActivity.nativeTap(nx, ny); } catch (Throwable ignored) { }
                    }
                }
                invalidate();
                return true;
            }
        }
        return true;
    }

    @Override public void setHiddenForGamepad(boolean hidden, String why) {
        if (editMode) return;
        hiddenForGamepad = hidden;
        setVisibility(hidden ? GONE : VISIBLE);
        if (hidden) clearInput(why);
    }

    @Override public void clearInput(String why) {
        stickPtr = -1;
        thumbX = stickCx;
        thumbY = stickCy;
        lx = 0f;
        ly = 0f;
        stickDpadBits = 0;
        ptrBtn.clear();
        ptrLook.clear();
        ptrTap.clear();
        ptrTapTime.clear();
        publishPad();
        invalidate();
    }

    @Override public String stateName() {
        return hiddenForGamepad ? "hidden-gamepad" : "tka-hud-active";
    }
}
