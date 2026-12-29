package com.sottr.android;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * CODM-style draggable and collapsible floating touch-controls editor panel.
 * Shared by Launcher (pre-game) and SottrActivity (live in-game sidebar).
 */
final class TkaControlsEditorPanel {
    private static final float NUDGE_STEP = 0.005f;

    private TkaControlsEditorPanel() {}

    static LinearLayout attach(Context ctx, FrameLayout host, final TkaTouchView editor,
                               final Runnable onCancel, final Runnable onSave) {
        final float dens = ctx.getResources().getDisplayMetrics().density;
        final int panelW = Math.min(Math.round(320 * dens),
                ctx.getResources().getDisplayMetrics().widthPixels - Math.round(24 * dens));

        final LinearLayout panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Math.round(12 * dens), Math.round(8 * dens),
                Math.round(12 * dens), Math.round(10 * dens));
        panel.setBackground(pillBg(Color.argb(235, 18, 20, 26), Color.argb(145, 220, 56, 58), 14 * dens, dens));
        panel.setClickable(true);

        // ---- Draggable Header Row ----
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(Math.round(2 * dens), Math.round(2 * dens),
                Math.round(2 * dens), Math.round(4 * dens));

        TextView grip = new TextView(ctx);
        grip.setText("\u2261 ");
        grip.setTextColor(Color.rgb(228, 72, 74));
        grip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        grip.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(grip);

        final TextView titleTv = new TextView(ctx);
        titleTv.setText("Selected: " + editor.getSelectedName());
        titleTv.setTextColor(Color.rgb(242, 244, 248));
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setSingleLine(true);
        header.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView collapseBtn = new TextView(ctx);
        collapseBtn.setText("Hide \u25B4");
        collapseBtn.setTextColor(Color.rgb(225, 228, 234));
        collapseBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        collapseBtn.setTypeface(Typeface.DEFAULT_BOLD);
        collapseBtn.setPadding(Math.round(10 * dens), Math.round(4 * dens),
                Math.round(10 * dens), Math.round(4 * dens));
        collapseBtn.setBackground(pillBg(Color.argb(180, 34, 38, 46), Color.argb(90, 255, 255, 255), 8 * dens, dens));
        header.addView(collapseBtn);
        panel.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- Collapsible Body ----
        final LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, Math.round(6 * dens), 0, 0);

        // Size row
        final TextView sizeValTv = new TextView(ctx);
        sizeValTv.setTextColor(Color.rgb(210, 214, 222));
        sizeValTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        final SeekBar sizeSeek = new SeekBar(ctx);
        sizeSeek.setMax(110); // 55% .. 165%
        final boolean[] syncing = {false};

        Runnable syncSelection = () -> {
            syncing[0] = true;
            titleTv.setText("Selected: " + editor.getSelectedName());
            int pct = Math.round(editor.getSelectedScale() * 100f);
            sizeValTv.setText("Size " + pct + "%");
            sizeSeek.setProgress(Math.max(0, Math.min(110, pct - 55)));
            syncing[0] = false;
        };
        syncSelection.run();
        editor.setOnSelectionChangedListener(syncSelection);

        sizeSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int v, boolean fromUser) {
                if (syncing[0] || !fromUser) return;
                int pct = 55 + v;
                sizeValTv.setText("Size " + pct + "%");
                editor.setSelectedScale(pct / 100f);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        body.addView(sliderRow(ctx, sizeValTv, sizeSeek, dens));

        // Opacity row
        final TextView opValTv = new TextView(ctx);
        opValTv.setTextColor(Color.rgb(210, 214, 222));
        opValTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        int initOp = Math.round(editor.getOpacity() * 100f);
        opValTv.setText("Alpha " + initOp + "%");
        final SeekBar opSeek = new SeekBar(ctx);
        opSeek.setMax(80); // 20% .. 100%
        opSeek.setProgress(Math.max(0, Math.min(80, initOp - 20)));
        opSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int v, boolean fromUser) {
                int pct = 20 + v;
                opValTv.setText("Alpha " + pct + "%");
                editor.setOpacity(pct / 100f);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        body.addView(sliderRow(ctx, opValTv, opSeek, dens));

        // Fine-nudge D-pad row
        LinearLayout nudgeRow = new LinearLayout(ctx);
        nudgeRow.setOrientation(LinearLayout.HORIZONTAL);
        nudgeRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams nrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nrLp.topMargin = Math.round(6 * dens);

        TextView nudgeLbl = new TextView(ctx);
        nudgeLbl.setText("Nudge");
        nudgeLbl.setTextColor(Color.rgb(175, 180, 190));
        nudgeLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        nudgeRow.addView(nudgeLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button bLeft = actionBtn(ctx, "\u25C2", false, dens);
        Button bUp = actionBtn(ctx, "\u25B4", false, dens);
        Button bDown = actionBtn(ctx, "\u25BE", false, dens);
        Button bRight = actionBtn(ctx, "\u25B8", false, dens);
        bLeft.setOnClickListener(v -> editor.nudgeSelected(-NUDGE_STEP, 0f));
        bUp.setOnClickListener(v -> editor.nudgeSelected(0f, -NUDGE_STEP));
        bDown.setOnClickListener(v -> editor.nudgeSelected(0f, NUDGE_STEP));
        bRight.setOnClickListener(v -> editor.nudgeSelected(NUDGE_STEP, 0f));
        int nm = Math.round(3 * dens);
        for (Button nb : new Button[]{bLeft, bUp, bDown, bRight}) {
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    Math.round(40 * dens), Math.round(30 * dens));
            blp.leftMargin = nm;
            nudgeRow.addView(nb, blp);
        }
        body.addView(nudgeRow, nrLp);

        // Action buttons row: Reset | Cancel | Save
        LinearLayout actRow = new LinearLayout(ctx);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        actRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arLp.topMargin = Math.round(8 * dens);

        Button resetBtn = actionBtn(ctx, "Reset", false, dens);
        resetBtn.setOnClickListener(v -> {
            editor.resetCustom();
            opSeek.setProgress(65);
            syncSelection.run();
        });
        Button cancelBtn = actionBtn(ctx, "Cancel", false, dens);
        cancelBtn.setOnClickListener(v -> {
            if (onCancel != null) onCancel.run();
        });
        Button saveBtn = actionBtn(ctx, "Save", true, dens);
        saveBtn.setOnClickListener(v -> {
            editor.saveCustom();
            if (onSave != null) onSave.run();
        });

        int gap = Math.round(6 * dens);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, Math.round(34 * dens), 1f);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, Math.round(34 * dens), 1f);
        lp2.leftMargin = gap;
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(0, Math.round(34 * dens), 1.15f);
        lp3.leftMargin = gap;
        actRow.addView(resetBtn, lp1);
        actRow.addView(cancelBtn, lp2);
        actRow.addView(saveBtn, lp3);
        body.addView(actRow, arLp);

        panel.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Collapse / Expand toggle
        collapseBtn.setOnClickListener(v -> {
            boolean show = body.getVisibility() != View.VISIBLE;
            body.setVisibility(show ? View.VISIBLE : View.GONE);
            collapseBtn.setText(show ? "Hide \u25B4" : "Edit \u25BE");
        });

        // Position centered-top initially (below top button row so nothing is blocked)
        final FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                panelW, ViewGroup.LayoutParams.WRAP_CONTENT);
        int sw = ctx.getResources().getDisplayMetrics().widthPixels;
        plp.leftMargin = Math.max(Math.round(12 * dens), (sw - panelW) / 2);
        plp.topMargin = Math.round(58 * dens);
        host.addView(panel, plp);

        // Drag header to move panel anywhere on screen
        header.setOnTouchListener(new View.OnTouchListener() {
            float downRawX, downRawY;
            int startLeft, startTop;
            @Override public boolean onTouch(View v, MotionEvent ev) {
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = ev.getRawX();
                        downRawY = ev.getRawY();
                        startLeft = plp.leftMargin;
                        startTop = plp.topMargin;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        int maxL = Math.max(0, host.getWidth() - panel.getWidth());
                        int maxT = Math.max(0, host.getHeight() - panel.getHeight());
                        plp.leftMargin = Math.max(0, Math.min(maxL, startLeft + Math.round(ev.getRawX() - downRawX)));
                        plp.topMargin = Math.max(0, Math.min(maxT, startTop + Math.round(ev.getRawY() - downRawY)));
                        panel.setLayoutParams(plp);
                        return true;
                    }
                    default:
                        return false;
                }
            }
        });

        return panel;
    }

    private static LinearLayout sliderRow(Context ctx, TextView label, SeekBar seek, float dens) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(Math.round(78 * dens), ViewGroup.LayoutParams.WRAP_CONTENT);
        row.addView(label, llp);
        row.addView(seek, new LinearLayout.LayoutParams(0, Math.round(30 * dens), 1f));
        return row;
    }

    private static Button actionBtn(Context ctx, CharSequence text, boolean primary, float dens) {
        Button b = new Button(ctx);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(Math.round(6 * dens), 0, Math.round(6 * dens), 0);
        b.setBackground(pillBg(
                primary ? Color.argb(230, 198, 42, 46) : Color.argb(200, 38, 42, 52),
                primary ? Color.argb(200, 255, 110, 112) : Color.argb(90, 255, 255, 255),
                8 * dens, dens));
        return b;
    }

    private static GradientDrawable pillBg(int fill, int stroke, float rad, float dens) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(rad);
        d.setStroke(Math.max(1, Math.round(dens)), stroke);
        return d;
    }
}
