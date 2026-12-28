package com.sottr.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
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
 * Uses the user's sliced translucent metallic-glass button sprites at their exact
 * layout positions, wired directly to native Xbox 360 / XInput (nativeSetPad)
 * so both Main Menu/Options navigation and gameplay work natively, plus
 * normalized drag-to-aim and silent open-screen tap-to-click.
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

    // Normalized camera look sensitivity multipliers (paired with nativeLook 1.85f)
    private static final float LOOK_SENS_X = 1.35f;
    private static final float LOOK_SENS_Y = 1.15f;

    private static final class Btn {
        final String label;
        final int drawableRes;
        final float defNx, defNy, defNw, defNh;
        float nx, ny, scale = 1.0f;
        final int padBits;          // XInput bitmask (can combine LB + button chords)
        final boolean dragLook;     // allow camera rotation while holding this button
        Bitmap bmp;
        final RectF rect = new RectF();
        boolean pressed;

        Btn(String label, int res, float nx, float ny, float nw, float nh, int padBits, boolean dragLook) {
            this.label = label;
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

    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint pressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knobPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selectPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    TkaTouchView(Context ctx) {
        super(ctx);
        setFocusable(false);
        setClickable(false);

        pressPaint.setColor(Color.argb(90, 255, 68, 68));
        knobPaint.setColor(Color.argb(135, 255, 255, 255));
        pillBgPaint.setColor(Color.argb(195, 24, 26, 30));
        pillStrokePaint.setStyle(Paint.Style.STROKE);
        pillStrokePaint.setStrokeWidth(3f);
        pillStrokePaint.setColor(Color.argb(210, 230, 60, 60));
        pillTextPaint.setColor(Color.WHITE);
        pillTextPaint.setTextAlign(Paint.Align.CENTER);
        pillTextPaint.setFakeBoldText(true);
        selectPaint.setStyle(Paint.Style.STROKE);
        selectPaint.setStrokeWidth(4f);
        selectPaint.setColor(Color.argb(235, 235, 185, 85));

        stickBmp = decode(ctx, R.drawable.tka_btn_stick);

        // Exact layout from the user's custom HUD wired to The Killing Antidote native Xbox XInput
        addBtn(ctx, "SPRINT",   R.drawable.tka_btn_sprint,     0.100f, 0.104f, 0.107f, 0.093f, LS,           false);
        addBtn(ctx, "CROUCH",   R.drawable.tka_btn_crouch,     0.219f, 0.104f, 0.107f, 0.093f, RS,           false);
        addBtn(ctx, "JUMP",     0,                             0.338f, 0.104f, 0.096f, 0.088f, Y,            false);
        addBtn(ctx, "WEAPONS",  R.drawable.tka_btn_weapons,    0.501f, 0.103f, 0.088f, 0.153f, DPAD_RIGHT,   false);
        addBtn(ctx, "LIGHT",    R.drawable.tka_btn_flashlight, 0.812f, 0.101f, 0.085f, 0.148f, DPAD_UP,      false);
        addBtn(ctx, "PHONE",    R.drawable.tka_btn_phone,      0.932f, 0.101f, 0.085f, 0.148f, LB | BACK,    false);
        addBtn(ctx, "SHOULDER", R.drawable.tka_btn_shoulder,   0.102f, 0.311f, 0.085f, 0.151f, LB | RS,      false);
        addBtn(ctx, "AIM",      R.drawable.tka_btn_aim,        0.868f, 0.294f, 0.101f, 0.180f, LT,           true);
        addBtn(ctx, "FIRE",     R.drawable.tka_btn_fire,       0.735f, 0.462f, 0.137f, 0.241f, RT,           true);
        addBtn(ctx, "MELEE",    R.drawable.tka_btn_melee,      0.910f, 0.496f, 0.109f, 0.188f, RB,           false);
        addBtn(ctx, "RELOAD",   R.drawable.tka_btn_reload,     0.820f, 0.655f, 0.095f, 0.167f, X,            false);
        addBtn(ctx, "INTERACT", R.drawable.tka_btn_interact,   0.352f, 0.870f, 0.094f, 0.164f, A,            false);
        addBtn(ctx, "HOLSTER",  R.drawable.tka_btn_holster,    0.755f, 0.808f, 0.091f, 0.161f, LB | RB,      false);
        addBtn(ctx, "DODGE",    R.drawable.tka_btn_dodge,      0.920f, 0.869f, 0.109f, 0.188f, B,            false);
        addBtn(ctx, "INV",      R.drawable.tka_btn_inventory,  0.499f, 0.884f, 0.086f, 0.153f, BACK,         false);
        addBtn(ctx, "GRENADE",  R.drawable.tka_btn_grenade,    0.632f, 0.884f, 0.088f, 0.153f, LB | RT,      false);

        loadCustom();
    }

    private void addBtn(Context ctx, String label, int res, float nx, float ny, float nw, float nh,
                        int padBits, boolean dragLook) {
        Btn b = new Btn(label, res, nx, ny, nw, nh, padBits, dragLook);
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
        float sr = h * 0.19f * stickScale;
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
            float bw = (b.bmp != null && b.bmp.getHeight() > 0)
                    ? bh * (b.bmp.getWidth() / (float) b.bmp.getHeight())
                    : w * b.defNw * b.scale;
            b.rect.set(cx - bw * 0.5f, cy - bh * 0.5f, cx + bw * 0.5f, cy + bh * 0.5f);
        }
        pillTextPaint.setTextSize(h * 0.032f);
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        relayout(w, h);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (hiddenForGamepad && !editMode) return;
        int baseAlpha = Math.round(255 * hudOpacity);

        // Draw joystick
        if (stickBmp != null) {
            bmpPaint.setAlpha(stickPtr >= 0 ? 245 : Math.max(45, Math.round(baseAlpha * 0.92f)));
            canvas.drawBitmap(stickBmp, null, stickRect, bmpPaint);
        }
        if (stickPtr >= 0) {
            canvas.drawCircle(thumbX, thumbY, stickR * 0.30f, knobPaint);
        }
        if (editMode && editSelectedStick) {
            canvas.drawOval(stickRect, selectPaint);
        }

        // Draw buttons
        for (Btn b : buttons) {
            if (b.bmp != null) {
                bmpPaint.setAlpha(b.pressed ? 255 : baseAlpha);
                canvas.drawBitmap(b.bmp, null, b.rect, bmpPaint);
                if (b.pressed) {
                    canvas.drawOval(b.rect, pressPaint);
                }
            } else {
                // Clean matching glass pill for JUMP (Y)
                float rad = b.rect.height() * 0.32f;
                pillBgPaint.setAlpha(b.pressed ? 225 : Math.round(175 * hudOpacity));
                canvas.drawRoundRect(b.rect, rad, rad, pillBgPaint);
                canvas.drawRoundRect(b.rect, rad, rad, pillStrokePaint);
                if (b.pressed) canvas.drawRoundRect(b.rect, rad, rad, pressPaint);
                float ty = b.rect.centerY() - (pillTextPaint.descent() + pillTextPaint.ascent()) * 0.5f;
                canvas.drawText(b.label, b.rect.centerX(), ty, pillTextPaint);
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

        // Also mirror D-pad past 0.55 so left stick smoothly navigates Main Menu & Options
        int sb = 0;
        if (ly >  0.55f) sb |= DPAD_UP;
        if (ly < -0.55f) sb |= DPAD_DOWN;
        if (lx < -0.55f) sb |= DPAD_LEFT;
        if (lx >  0.55f) sb |= DPAD_RIGHT;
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
