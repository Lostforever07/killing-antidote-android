package com.sottr.android;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Custom mobile shooter touch HUD for The Killing Antidote.
 * Uses the user's sliced translucent metallic-glass button sprites at their exact
 * layout positions, mapped 1-to-1 to the PC KB&M controls with multi-touch drag-to-aim
 * on open screen, Aim, and Fire buttons.
 */
final class TkaTouchView extends View implements TouchOverlay {
    private static final int KIND_KEY = 0;
    private static final int KIND_MOUSE = 1;

    // Mobile-game camera look sensitivity multipliers (paired with nativeLook 1.85f)
    private static final float LOOK_SENS_X = 1.35f;
    private static final float LOOK_SENS_Y = 1.15f;

    // Windows Virtual-Key codes
    private static final int VK_TAB     = 0x09;
    private static final int VK_SHIFT   = 0x10;
    private static final int VK_CONTROL = 0x11;
    private static final int VK_SPACE   = 0x20;
    private static final int VK_1       = 0x31;
    private static final int VK_2       = 0x32;
    private static final int VK_A       = 0x41;
    private static final int VK_C       = 0x43;
    private static final int VK_D       = 0x44;
    private static final int VK_E       = 0x45;
    private static final int VK_F       = 0x46;
    private static final int VK_I       = 0x49;
    private static final int VK_R       = 0x52;
    private static final int VK_S       = 0x53;
    private static final int VK_T       = 0x54;
    private static final int VK_W       = 0x57;
    private static final int VK_X       = 0x58;

    private static final class Btn {
        final String label;
        final int drawableRes;
        final float nx, ny, nw, nh; // normalized center & size (0..1)
        final int kind;             // KIND_KEY or KIND_MOUSE
        final int code;             // VK_* or mouse btn (1=LMB, 2=RMB)
        final boolean dragLook;     // allow camera rotation while holding this button
        Bitmap bmp;
        final RectF rect = new RectF();
        boolean pressed;

        Btn(String label, int res, float nx, float ny, float nw, float nh, int kind, int code, boolean dragLook) {
            this.label = label;
            this.drawableRes = res;
            this.nx = nx;
            this.ny = ny;
            this.nw = nw;
            this.nh = nh;
            this.kind = kind;
            this.code = code;
            this.dragLook = dragLook;
        }
    }

    private final List<Btn> buttons = new ArrayList<>();
    private Bitmap stickBmp;
    private final RectF stickRect = new RectF();
    private float stickCx, stickCy, stickR;
    private float thumbX, thumbY;
    private int stickPtr = -1;
    private boolean keyW, keyA, keyS, keyD;

    // Active pointer tracking
    private final Map<Integer, Btn> ptrBtn = new HashMap<>();
    private final Map<Integer, float[]> ptrLook = new HashMap<>();
    private boolean hiddenForGamepad;

    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint pressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knobPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    TkaTouchView(Context ctx) {
        super(ctx);
        setFocusable(false);
        setClickable(false);

        pressPaint.setColor(Color.argb(90, 255, 68, 68));
        knobPaint.setColor(Color.argb(135, 255, 255, 255));
        pillBgPaint.setColor(Color.argb(150, 175, 180, 186));
        pillStrokePaint.setStyle(Paint.Style.STROKE);
        pillStrokePaint.setStrokeWidth(3f);
        pillStrokePaint.setColor(Color.argb(210, 230, 60, 60));
        pillTextPaint.setColor(Color.WHITE);
        pillTextPaint.setTextAlign(Paint.Align.CENTER);
        pillTextPaint.setFakeBoldText(true);

        stickBmp = decode(ctx, R.drawable.tka_btn_stick);

        // Exact layout from the user's custom HUD + Jump (Space) pill next to Crouch
        addBtn(ctx, "SPRINT",   R.drawable.tka_btn_sprint,     0.100f, 0.104f, 0.107f, 0.093f, KIND_KEY,   VK_SHIFT,   false);
        addBtn(ctx, "CROUCH",   R.drawable.tka_btn_crouch,     0.219f, 0.104f, 0.107f, 0.093f, KIND_KEY,   VK_C,       false);
        addBtn(ctx, "JUMP",     0,                             0.338f, 0.104f, 0.096f, 0.088f, KIND_KEY,   VK_SPACE,   false);
        addBtn(ctx, "WEAPONS",  R.drawable.tka_btn_weapons,    0.501f, 0.103f, 0.088f, 0.153f, KIND_KEY,   VK_1,       false);
        addBtn(ctx, "LIGHT",    R.drawable.tka_btn_flashlight, 0.812f, 0.101f, 0.085f, 0.148f, KIND_KEY,   VK_F,       false);
        addBtn(ctx, "PHONE",    R.drawable.tka_btn_phone,      0.932f, 0.101f, 0.085f, 0.148f, KIND_KEY,   VK_I,       false);
        addBtn(ctx, "SHOULDER", R.drawable.tka_btn_shoulder,   0.102f, 0.311f, 0.085f, 0.151f, KIND_KEY,   VK_T,       false);
        addBtn(ctx, "AIM",      R.drawable.tka_btn_aim,        0.868f, 0.294f, 0.101f, 0.180f, KIND_MOUSE, 2,          true);
        addBtn(ctx, "FIRE",     R.drawable.tka_btn_fire,       0.735f, 0.462f, 0.137f, 0.241f, KIND_MOUSE, 1,          true);
        addBtn(ctx, "MELEE",    R.drawable.tka_btn_melee,      0.910f, 0.496f, 0.109f, 0.188f, KIND_MOUSE, 2,          false);
        addBtn(ctx, "RELOAD",   R.drawable.tka_btn_reload,     0.820f, 0.655f, 0.095f, 0.167f, KIND_KEY,   VK_R,       false);
        addBtn(ctx, "INTERACT", R.drawable.tka_btn_interact,   0.352f, 0.870f, 0.094f, 0.164f, KIND_KEY,   VK_E,       false);
        addBtn(ctx, "HOLSTER",  R.drawable.tka_btn_holster,    0.755f, 0.808f, 0.091f, 0.161f, KIND_KEY,   VK_X,       false);
        addBtn(ctx, "DODGE",    R.drawable.tka_btn_dodge,      0.920f, 0.869f, 0.109f, 0.188f, KIND_KEY,   VK_CONTROL, false);
        addBtn(ctx, "INV",      R.drawable.tka_btn_inventory,  0.499f, 0.884f, 0.086f, 0.153f, KIND_KEY,   VK_TAB,     false);
        addBtn(ctx, "GRENADE",  R.drawable.tka_btn_grenade,    0.632f, 0.884f, 0.088f, 0.153f, KIND_KEY,   VK_2,       false);
    }

    private void addBtn(Context ctx, String label, int res, float nx, float ny, float nw, float nh,
                        int kind, int code, boolean dragLook) {
        Btn b = new Btn(label, res, nx, ny, nw, nh, kind, code, dragLook);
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

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;

        // Joystick rect (keep aspect square based on height)
        float sr = h * 0.19f;
        stickCx = w * 0.142f;
        stickCy = h * 0.696f;
        stickR = sr;
        stickRect.set(stickCx - sr, stickCy - sr, stickCx + sr, stickCy + sr);
        thumbX = stickCx;
        thumbY = stickCy;

        for (Btn b : buttons) {
            float cx = w * b.nx;
            float cy = h * b.ny;
            float bh = h * b.nh;
            float bw = (b.bmp != null && b.bmp.getHeight() > 0)
                    ? bh * (b.bmp.getWidth() / (float) b.bmp.getHeight())
                    : w * b.nw;
            b.rect.set(cx - bw * 0.5f, cy - bh * 0.5f, cx + bw * 0.5f, cy + bh * 0.5f);
        }
        pillTextPaint.setTextSize(h * 0.032f);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (hiddenForGamepad) return;

        // Draw joystick
        if (stickBmp != null) {
            bmpPaint.setAlpha(stickPtr >= 0 ? 235 : 195);
            canvas.drawBitmap(stickBmp, null, stickRect, bmpPaint);
        }
        if (stickPtr >= 0) {
            canvas.drawCircle(thumbX, thumbY, stickR * 0.30f, knobPaint);
        }

        // Draw buttons
        for (Btn b : buttons) {
            if (b.bmp != null) {
                bmpPaint.setAlpha(b.pressed ? 255 : 210);
                canvas.drawBitmap(b.bmp, null, b.rect, bmpPaint);
                if (b.pressed) {
                    canvas.drawOval(b.rect, pressPaint);
                }
            } else {
                // Clean matching glass pill for JUMP (Space)
                float rad = b.rect.height() * 0.32f;
                pillBgPaint.setAlpha(b.pressed ? 225 : 155);
                canvas.drawRoundRect(b.rect, rad, rad, pillBgPaint);
                canvas.drawRoundRect(b.rect, rad, rad, pillStrokePaint);
                if (b.pressed) canvas.drawRoundRect(b.rect, rad, rad, pressPaint);
                float ty = b.rect.centerY() - (pillTextPaint.descent() + pillTextPaint.ascent()) * 0.5f;
                canvas.drawText(b.label, b.rect.centerX(), ty, pillTextPaint);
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

    private void emitButton(Btn b, boolean down) {
        b.pressed = down;
        try {
            if (b.kind == KIND_MOUSE) {
                SottrActivity.nativeMouseButton(b.code, down);
            } else {
                SottrActivity.nativeKey(b.code, down);
            }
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

        float nx = maxD > 1f ? (dx / maxD) : 0f;
        float ny = maxD > 1f ? (dy / maxD) : 0f;
        final float dead = 0.24f;
        setMoveKey(VK_W, ny < -dead, 0);
        setMoveKey(VK_S, ny >  dead, 1);
        setMoveKey(VK_A, nx < -dead, 2);
        setMoveKey(VK_D, nx >  dead, 3);
    }

    private void setMoveKey(int vk, boolean want, int slot) {
        boolean cur = (slot == 0) ? keyW : (slot == 1 ? keyS : (slot == 2 ? keyA : keyD));
        if (cur == want) return;
        if (slot == 0) keyW = want;
        else if (slot == 1) keyS = want;
        else if (slot == 2) keyA = want;
        else keyD = want;
        try { SottrActivity.nativeKey(vk, want); } catch (Throwable ignored) { }
    }

    private void releaseStick() {
        stickPtr = -1;
        thumbX = stickCx;
        thumbY = stickCy;
        setMoveKey(VK_W, false, 0);
        setMoveKey(VK_S, false, 1);
        setMoveKey(VK_A, false, 2);
        setMoveKey(VK_D, false, 3);
    }

    @Override public boolean onTouchEvent(MotionEvent ev) {
        if (hiddenForGamepad) return false;
        int action = ev.getActionMasked();
        int idx = ev.getActionIndex();
        int pid = ev.getPointerId(idx);

        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                float x = ev.getX(idx), y = ev.getY(idx);
                // 1. Check joystick zone
                if (stickPtr < 0 && Math.hypot(x - stickCx, y - stickCy) <= stickR * 1.15f) {
                    stickPtr = pid;
                    updateStick(x, y);
                    invalidate();
                    return true;
                }
                // 2. Check buttons
                Btn hit = hitTest(x, y);
                if (hit != null) {
                    ptrBtn.put(pid, hit);
                    emitButton(hit, true);
                    if (hit.dragLook) {
                        ptrLook.put(pid, new float[]{ x, y });
                    }
                    invalidate();
                    return true;
                }
                // 3. Open screen drag -> smooth mobile camera rotation
                ptrLook.put(pid, new float[]{ x, y });
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                int w = Math.max(1, getWidth());
                int h = Math.max(1, getHeight());
                boolean dirty = false;
                for (int i = 0; i < ev.getPointerCount(); i++) {
                    int id = ev.getPointerId(i);
                    float x = ev.getX(i), y = ev.getY(i);
                    if (id == stickPtr) {
                        updateStick(x, y);
                        dirty = true;
                    }
                    float[] last = ptrLook.get(id);
                    if (last != null) {
                        float dx = (x - last[0]) / (float) w * LOOK_SENS_X;
                        float dy = (y - last[1]) / (float) h * LOOK_SENS_Y;
                        last[0] = x;
                        last[1] = y;
                        if (Math.abs(dx) > 0.0001f || Math.abs(dy) > 0.0001f) {
                            try { SottrActivity.nativeLook(dx, dy); } catch (Throwable ignored) { }
                        }
                    }
                }
                if (dirty) invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (action == MotionEvent.ACTION_CANCEL) {
                    clearInput("cancel");
                    return true;
                }
                if (pid == stickPtr) {
                    releaseStick();
                }
                Btn b = ptrBtn.remove(pid);
                if (b != null) {
                    emitButton(b, false);
                }
                ptrLook.remove(pid);
                invalidate();
                return true;
            }
            default:
                return false;
        }
    }

    @Override public void setHiddenForGamepad(boolean hidden, String why) {
        if (hiddenForGamepad == hidden) return;
        hiddenForGamepad = hidden;
        if (hidden) clearInput("gamepad-" + why);
        setVisibility(hidden ? View.GONE : View.VISIBLE);
        invalidate();
    }

    @Override public void clearInput(String why) {
        releaseStick();
        for (Btn b : buttons) {
            if (b.pressed) emitButton(b, false);
        }
        ptrBtn.clear();
        ptrLook.clear();
        invalidate();
    }

    @Override public String stateName() {
        return "tka-hud";
    }
}
