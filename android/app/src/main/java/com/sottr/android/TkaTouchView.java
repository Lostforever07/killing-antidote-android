package com.sottr.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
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
 * Renders the original sleek translucent silver-glass PNG sprites (tka_btn_*)
 * with compact color-coded Xbox button badges (A, B, X, Y, LT, RT, RB, LS, RS,
 * START, BACK, etc.) for clear menu and gameplay navigation.
 *
 * Pure native XInput (nativeSetPad):
 * - Left stick sends ONLY XInput Left Stick (lx, ly) so menus step 1 item at a time
 *   without double-skipping and 3D gameplay never triggers weapon wheel / flashlight.
 * - Right-side touch drag (and AIM/FIRE drag-look) drives XInput Right Stick (rx, ry)
 *   with deadzone-compensated velocity so walking + rotating camera work simultaneously.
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

    // PUBG / CODM / Blood Strike style touch-drag -> XInput Right Stick tuning
    // High base speed + live camera_sens_pct multiplier + precision curve + flick boost
    private static final float LOOK_VEL_X = 3.20f;
    private static final float LOOK_VEL_Y = 2.40f;
    private static final float RS_DEADZONE_FLOOR = 0.28f;
    private static final long  LOOK_IDLE_STOP_MS = 24L;
    private float cameraSens = 1.0f;

    private static final class Btn {
        final String label;
        final String badge;
        final int badgeColor;
        final int drawableRes;
        final float defNx, defNy, defNw, defNh;
        float nx, ny, scale = 1.0f;
        final int padBits;
        final boolean dragLook;
        Bitmap bmp;
        final RectF rect = new RectF();
        boolean pressed;

        Btn(String label, String badge, int badgeColor, int res,
            float nx, float ny, float nw, float nh, int padBits, boolean dragLook) {
            this.label = label;
            this.badge = badge;
            this.badgeColor = badgeColor;
            this.drawableRes = res;
            this.defNx = this.nx = nx;
            this.defNy = this.ny = ny;
            this.defNw = nw;
            this.defNh = nh;
            this.padBits = padBits;
            this.dragLook = dragLook;
        }
    }

    private final List<Btn> buttons = new ArrayList<>();
    private Bitmap stickBmp;
    private final RectF stickRect = new RectF();
    private float stickNx = 0.142f, stickNy = 0.696f, stickScale = 1.0f;
    private float stickCx, stickCy, stickR;
    private float thumbX, thumbY;
    private int stickPtr = -1;
    private float lx, ly; // XInput left stick [-1..1], +ly = up
    private float rx, ry; // XInput right stick [-1..1], +ry = up
    private long lastLookMoveMs;

    // Active pointer tracking
    private final Map<Integer, Btn> ptrBtn = new HashMap<>();
    private final Map<Integer, float[]> ptrLook = new HashMap<>(); // [prevX, prevY]
    private final Map<Integer, Long> ptrLookTime = new HashMap<>();
    private final Map<Integer, float[]> ptrTap = new HashMap<>();  // [startX, startY, movedFlag]
    private final Map<Integer, Long> ptrTapTime = new HashMap<>();
    private boolean hiddenForGamepad;

    // Editor state
    private boolean editMode;
    private float hudOpacity = 0.85f;
    private Btn editSelectedBtn;
    private boolean editSelectedStick;
    private float editDragDx, editDragDy;

    // Reusable paints & rects
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint pressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knobPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillAccentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgeBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badgeTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selectPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmpRect = new RectF();

    private final Runnable stopLookRunnable = new Runnable() {
        @Override public void run() {
            if (rx == 0f && ry == 0f) return;
            long elapsed = SystemClock.uptimeMillis() - lastLookMoveMs;
            if (elapsed >= LOOK_IDLE_STOP_MS || ptrLook.isEmpty()) {
                rx = 0f;
                ry = 0f;
                publishPad();
            } else {
                postDelayed(this, Math.max(8L, LOOK_IDLE_STOP_MS - elapsed));
            }
        }
    };

    TkaTouchView(Context ctx) {
        super(ctx);
        setFocusable(false);
        setClickable(false);

        pressPaint.setColor(Color.argb(90, 255, 68, 68));
        knobPaint.setColor(Color.argb(135, 255, 255, 255));

        pillBgPaint.setStyle(Paint.Style.FILL);
        pillStrokePaint.setStyle(Paint.Style.STROKE);
        pillStrokePaint.setStrokeWidth(2.4f);
        pillStrokePaint.setColor(Color.argb(185, 235, 238, 244));
        pillAccentPaint.setStyle(Paint.Style.FILL);
        pillAccentPaint.setColor(Color.argb(235, 235, 58, 58));

        pillTextPaint.setColor(Color.WHITE);
        pillTextPaint.setTextAlign(Paint.Align.CENTER);
        pillTextPaint.setFakeBoldText(true);
        pillTextPaint.setShadowLayer(2f, 0f, 1f, Color.argb(150, 0, 0, 0));

        badgeBgPaint.setStyle(Paint.Style.FILL);
        badgeBgPaint.setColor(Color.argb(215, 16, 18, 22));

        badgeTextPaint.setTextAlign(Paint.Align.CENTER);
        badgeTextPaint.setFakeBoldText(true);

        selectPaint.setStyle(Paint.Style.STROKE);
        selectPaint.setStrokeWidth(4f);
        selectPaint.setColor(Color.argb(235, 235, 185, 85));

        stickBmp = decode(ctx, R.drawable.tka_btn_stick);

        final int COL_A   = Color.rgb(110, 235, 130); // Xbox A green
        final int COL_B   = Color.rgb(255, 105, 105); // Xbox B red
        final int COL_X   = Color.rgb(105, 185, 255); // Xbox X blue
        final int COL_Y   = Color.rgb(255, 210, 95);  // Xbox Y yellow
        final int COL_NEU = Color.rgb(232, 236, 242); // Neutral white-silver

        // Original sleek silver-glass PNG layout + JUMP (Y) & PAUSE (START) pills + Xbox markers
        addBtn(ctx, "SPRINT",   "LS",      COL_NEU, R.drawable.tka_btn_sprint,     0.095f, 0.100f, 0.104f, 0.090f, LS,         false);
        addBtn(ctx, "CROUCH",   "RS",      COL_NEU, R.drawable.tka_btn_crouch,     0.208f, 0.100f, 0.104f, 0.090f, RS,         false);
        addBtn(ctx, "JUMP",     "Y",       COL_Y,   0,                             0.316f, 0.100f, 0.090f, 0.084f, Y,          false);
        addBtn(ctx, "PAUSE",    "START",   COL_NEU, 0,                             0.415f, 0.100f, 0.090f, 0.084f, START,      false);
        addBtn(ctx, "WEAPONS",  "D\u2192", COL_NEU, R.drawable.tka_btn_weapons,    0.524f, 0.103f, 0.088f, 0.153f, DPAD_RIGHT, false);
        addBtn(ctx, "LIGHT",    "D\u2193", COL_NEU, R.drawable.tka_btn_flashlight, 0.812f, 0.101f, 0.085f, 0.148f, DPAD_DOWN,  false);
        addBtn(ctx, "PHONE",    "LB+BK",   COL_NEU, R.drawable.tka_btn_phone,      0.932f, 0.101f, 0.085f, 0.148f, LB | BACK,  false);

        addBtn(ctx, "SHOULDER", "LB+RS",   COL_NEU, R.drawable.tka_btn_shoulder,   0.102f, 0.311f, 0.085f, 0.151f, LB | RS,    false);

        addBtn(ctx, "AIM",      "LT",      COL_NEU, R.drawable.tka_btn_aim,        0.868f, 0.294f, 0.101f, 0.180f, LT,         true);
        addBtn(ctx, "FIRE",     "RT",      COL_B,   R.drawable.tka_btn_fire,       0.735f, 0.462f, 0.137f, 0.241f, RT,         true);
        addBtn(ctx, "MELEE",    "RB",      COL_NEU, R.drawable.tka_btn_melee,      0.910f, 0.496f, 0.109f, 0.188f, RB,         false);
        addBtn(ctx, "RELOAD",   "X",       COL_X,   R.drawable.tka_btn_reload,     0.820f, 0.655f, 0.095f, 0.167f, X,          false);
        addBtn(ctx, "HOLSTER",  "LB+RB",   COL_NEU, R.drawable.tka_btn_holster,    0.755f, 0.808f, 0.091f, 0.161f, LB | RB,    false);
        addBtn(ctx, "DODGE",    "B",       COL_B,   R.drawable.tka_btn_dodge,      0.920f, 0.869f, 0.109f, 0.188f, B,          false);

        addBtn(ctx, "INTERACT", "A",       COL_A,   R.drawable.tka_btn_interact,   0.352f, 0.870f, 0.094f, 0.164f, A,          false);
        addBtn(ctx, "INV",      "BACK",    COL_NEU, R.drawable.tka_btn_inventory,  0.499f, 0.884f, 0.086f, 0.153f, BACK,       false);
        addBtn(ctx, "GRENADE",  "LB+RT",   COL_NEU, R.drawable.tka_btn_grenade,    0.632f, 0.884f, 0.088f, 0.153f, LB | RT,    false);

        loadCustom();
    }

    private void addBtn(Context ctx, String label, String badge, int badgeColor, int res,
                        float nx, float ny, float nw, float nh, int padBits, boolean dragLook) {
        Btn b = new Btn(label, badge, badgeColor, res, nx, ny, nw, nh, padBits, dragLook);
        if (res != 0) b.bmp = decode(ctx, res);
        buttons.add(b);
    }

    private static Bitmap decode(Context ctx, int res) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeResource(ctx.getResources(), res, o);
        } catch (Throwable ignored) {
            return null;
        }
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
        float sr = h * 0.195f * stickScale;
        stickCx = w * stickNx;
        stickCy = h * stickNy;
        stickR = sr;
        stickRect.set(stickCx - sr, stickCy - sr, stickCx + sr, stickCy + sr);
        thumbX = stickCx;
        thumbY = stickCy;

        for (Btn b : buttons) {
            float cx = w * b.nx;
            float cy = h * b.ny;
            float bw = w * b.defNw * b.scale;
            float bh = h * b.defNh * b.scale;
            if (b.bmp != null && b.bmp.getWidth() > 0 && b.bmp.getHeight() > 0) {
                float aspect = (float) b.bmp.getWidth() / (float) b.bmp.getHeight();
                if (aspect > 1.35f) {
                    // Wide pill (sprint/crouch)
                    bh = bw / aspect;
                } else {
                    float sz = Math.min(bw, bh);
                    bw = sz;
                    bh = sz;
                }
            }
            b.rect.set(cx - bw * 0.5f, cy - bh * 0.5f, cx + bw * 0.5f, cy + bh * 0.5f);
        }
        pillTextPaint.setTextSize(h * 0.026f);
        badgeTextPaint.setTextSize(h * 0.020f);
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        relayout(w, h);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (hiddenForGamepad && !editMode) return;
        float op = hudOpacity;
        int alpha = Math.round(255 * op);
        bmpPaint.setAlpha(alpha);

        // Original sleek silver-glass joystick sprite
        if (stickBmp != null) {
            canvas.drawBitmap(stickBmp, null, stickRect, bmpPaint);
        }
        if (stickPtr >= 0) {
            knobPaint.setAlpha(155);
            canvas.drawCircle(thumbX, thumbY, stickR * 0.34f, knobPaint);
        }
        if (editMode && editSelectedStick) {
            canvas.drawOval(stickRect, selectPaint);
        }

        // Draw all buttons (original PNG sprites or matching silver-glass pills) + Xbox badges
        for (Btn b : buttons) {
            if (b.bmp != null) {
                bmpPaint.setAlpha(b.pressed ? 255 : alpha);
                canvas.drawBitmap(b.bmp, null, b.rect, bmpPaint);
                if (b.pressed) {
                    float r = Math.min(b.rect.width(), b.rect.height()) * 0.46f;
                    canvas.drawCircle(b.rect.centerX(), b.rect.centerY(), r, pressPaint);
                }
            } else {
                // Sleek silver-glass pill matching tka_btn_sprint / tka_btn_crouch
                float rad = b.rect.height() * 0.28f;
                pillBgPaint.setShader(new LinearGradient(
                        b.rect.left, b.rect.top, b.rect.left, b.rect.bottom,
                        Color.argb(Math.round(195 * op), 208, 212, 218),
                        Color.argb(Math.round(205 * op), 148, 154, 162),
                        Shader.TileMode.CLAMP));
                canvas.drawRoundRect(b.rect, rad, rad, pillBgPaint);
                pillBgPaint.setShader(null);
                if (b.pressed) canvas.drawRoundRect(b.rect, rad, rad, pressPaint);
                pillStrokePaint.setAlpha(Math.round(190 * op));
                canvas.drawRoundRect(b.rect, rad, rad, pillStrokePaint);

                // Left vertical red accent bar (matches sprint/crouch PNG style)
                float barW = Math.max(3f, b.rect.height() * 0.055f);
                float barX = b.rect.left + b.rect.height() * 0.14f;
                float barPad = b.rect.height() * 0.22f;
                tmpRect.set(barX, b.rect.top + barPad, barX + barW, b.rect.bottom - barPad);
                pillAccentPaint.setAlpha(Math.round(230 * op));
                canvas.drawRoundRect(tmpRect, barW * 0.5f, barW * 0.5f, pillAccentPaint);

                pillTextPaint.setAlpha(Math.round(245 * op));
                float ty = b.rect.centerY() - (pillTextPaint.descent() + pillTextPaint.ascent()) * 0.5f;
                canvas.drawText(b.label, b.rect.centerX() + barW, ty, pillTextPaint);
            }

            // Compact color-coded Xbox badge pill at bottom edge (A, B, X, Y, LT, RT, START, BACK, etc.)
            if (b.badge != null && !b.badge.isEmpty()) {
                float bh = Math.max(18f, getHeight() * 0.027f);
                float tw = badgeTextPaint.measureText(b.badge);
                float bw = Math.max(bh * 1.15f, tw + bh * 0.65f);
                float cx = b.rect.centerX();
                float by = b.rect.bottom - bh * 0.18f;
                tmpRect.set(cx - bw * 0.5f, by - bh * 0.5f, cx + bw * 0.5f, by + bh * 0.5f);
                badgeBgPaint.setAlpha(Math.round(220 * op));
                canvas.drawRoundRect(tmpRect, bh * 0.45f, bh * 0.45f, badgeBgPaint);
                badgeTextPaint.setColor(b.badgeColor);
                badgeTextPaint.setAlpha(Math.round(250 * op));
                float bty = by - (badgeTextPaint.descent() + badgeTextPaint.ascent()) * 0.5f;
                canvas.drawText(b.badge, cx, bty, badgeTextPaint);
            }

            if (editMode && editSelectedBtn == b) {
                canvas.drawRect(b.rect, selectPaint);
            }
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
        int held = 0;
        for (Btn b : buttons) b.pressed = false;
        for (Btn b : ptrBtn.values()) {
            b.pressed = true;
            held |= b.padBits;
        }
        int lt = (held & LT) != 0 ? 255 : 0;
        int rt = (held & RT) != 0 ? 255 : 0;
        int ilx = (int) (Math.max(-1f, Math.min(1f, lx)) * 32767f);
        int ily = (int) (Math.max(-1f, Math.min(1f, ly)) * 32767f);
        int irx = (int) (Math.max(-1f, Math.min(1f, rx)) * 32767f);
        int iry = (int) (Math.max(-1f, Math.min(1f, ry)) * 32767f);
        try {
            SottrActivity.nativeSetPad(held & 0xFFFF, lt, rt, ilx, ily, irx, iry);
        } catch (Throwable ignored) { }
    }

    private void refreshCameraSens() {
        try {
            int pct = getContext().getSharedPreferences(Launcher.PREFS, Context.MODE_PRIVATE)
                    .getInt("camera_sens_pct", 100);
            cameraSens = Math.max(0.25f, Math.min(3.0f, pct / 100f));
        } catch (Throwable ignored) {
            cameraSens = 1.0f;
        }
    }

    private static float shapeLookCurve(float v) {
        float av = Math.abs(v);
        if (av < 0.012f) return 0f;
        // Gentle sub-linear micro-aim precision + fast-flick boost (PUBG/CODM feel)
        float curved = av <= 0.45f
                ? (float) Math.pow(av / 0.45f, 1.15f) * 0.55f
                : 0.55f + Math.min(1f, (av - 0.45f) / 0.55f) * 0.45f;
        float mapped = RS_DEADZONE_FLOOR + (1f - RS_DEADZONE_FLOOR) * Math.min(1f, curved);
        return v > 0f ? mapped : -mapped;
    }

    private void applyLookDelta(float dx, float dy, long dtMs, int w, int h) {
        if (w <= 0 || h <= 0) return;
        float dtSec = Math.max(0.008f, Math.min(0.040f, dtMs / 1000f));
        float normVx = (dx / (float) w) / dtSec;
        float normVy = (-dy / (float) h) / dtSec; // XInput +Y = look up
        float speed = (float) Math.hypot(normVx, normVy);
        // Subtle flick acceleration for quick 180-degree turns
        float accel = speed > 0.65f ? Math.min(1.65f, 1.0f + (speed - 0.65f) * 0.55f) : 1.0f;
        float vx = normVx * LOOK_VEL_X * cameraSens * accel;
        float vy = normVy * LOOK_VEL_Y * cameraSens * accel;
        rx = shapeLookCurve(Math.max(-1f, Math.min(1f, vx)));
        ry = shapeLookCurve(Math.max(-1f, Math.min(1f, vy)));
        lastLookMoveMs = SystemClock.uptimeMillis();
        removeCallbacks(stopLookRunnable);
        postDelayed(stopLookRunnable, LOOK_IDLE_STOP_MS);
        publishPad();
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

        // Pure XInput Left Stick only (no D-Pad mirroring -> 1 step per push in menus, zero weapon-wheel bleed)
        lx = maxD > 1f ? (dx / maxD) : 0f;
        ly = maxD > 1f ? (-dy / maxD) : 0f; // XInput +Y is up
        publishPad();
    }

    private void releaseStick() {
        stickPtr = -1;
        thumbX = stickCx;
        thumbY = stickCy;
        lx = 0f;
        ly = 0f;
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
        long now = SystemClock.uptimeMillis();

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
                        refreshCameraSens();
                        ptrLook.put(pid, new float[]{x, y});
                ptrLookTime.put(pid, now);
                    }
                    invalidate();
                    return true;
                }
                refreshCameraSens();
                ptrLook.put(pid, new float[]{x, y});
                ptrLookTime.put(pid, now);
                ptrTap.put(pid, new float[]{x, y, 0f});
                ptrTapTime.put(pid, now);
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
                        float dx = x - prev[0];
                        float dy = y - prev[1];
                        Long prevT = ptrLookTime.get(id);
                        long dtMs = prevT != null ? Math.max(8L, now - prevT) : 16L;
                        prev[0] = x;
                        prev[1] = y;
                        ptrLookTime.put(id, now);
                        if (Math.abs(dx) > 0.5f || Math.abs(dy) > 0.5f) {
                            applyLookDelta(dx, dy, dtMs, w, h);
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
                    boolean wasLook = ptrLook.remove(pid) != null;
                    ptrLookTime.remove(pid);
                    if (wasLook && ptrLook.isEmpty()) {
                        removeCallbacks(stopLookRunnable);
                        rx = 0f;
                        ry = 0f;
                        publishPad();
                    }
                    float[] tap = ptrTap.remove(pid);
                    Long t0 = ptrTapTime.remove(pid);
                    if (tap != null && tap[2] == 0f && t0 != null && w > 0 && h > 0
                            && (now - t0) < 350L) {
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
        removeCallbacks(stopLookRunnable);
        stickPtr = -1;
        thumbX = stickCx;
        thumbY = stickCy;
        lx = 0f;
        ly = 0f;
        rx = 0f;
        ry = 0f;
        ptrBtn.clear();
        ptrLook.clear();
        ptrLookTime.clear();
        ptrTap.clear();
        ptrTapTime.clear();
        publishPad();
        invalidate();
    }

    @Override public String stateName() {
        return hiddenForGamepad ? "hidden-gamepad" : "tka-hud-active";
    }
}
