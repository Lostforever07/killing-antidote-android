package com.sottr.android;

import android.app.AlertDialog;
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
import android.widget.ScrollView;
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

        final Button[] delKeyRef = new Button[1];
        Runnable syncSelection = () -> {
            syncing[0] = true;
            titleTv.setText("Selected: " + editor.getSelectedName());
            int pct = Math.round(editor.getSelectedScale() * 100f);
            sizeValTv.setText("Size " + pct + "%");
            sizeSeek.setProgress(Math.max(0, Math.min(110, pct - 55)));
            if (delKeyRef[0] != null) {
                boolean isCk = editor.isSelectedCustomKey();
                delKeyRef[0].setEnabled(isCk);
                delKeyRef[0].setAlpha(isCk ? 1.0f : 0.38f);
            }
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

        // Opacity row (5% .. 100%)
        final TextView opValTv = new TextView(ctx);
        opValTv.setTextColor(Color.rgb(210, 214, 222));
        opValTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        int initOp = Math.round(editor.getOpacity() * 100f);
        opValTv.setText("Opacity " + initOp + "%");
        final SeekBar opSeek = new SeekBar(ctx);
        opSeek.setMax(95); // 5% .. 100%
        opSeek.setProgress(Math.max(0, Math.min(95, initOp - 5)));
        opSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int v, boolean fromUser) {
                int pct = 5 + v;
                opValTv.setText("Opacity " + pct + "%");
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

        // Custom PC Key buttons row: + Add Key | Remove Key
        LinearLayout keyRow = new LinearLayout(ctx);
        keyRow.setOrientation(LinearLayout.HORIZONTAL);
        keyRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams krLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        krLp.topMargin = Math.round(7 * dens);

        Button addKeyBtn = actionBtn(ctx, "+ Add Key", false, dens);
        addKeyBtn.setOnClickListener(v -> showKeyPickerDialog(ctx, editor, dens));
        Button delKeyBtn = actionBtn(ctx, "Remove Key", false, dens);
        delKeyBtn.setOnClickListener(v -> editor.removeSelectedCustomKey());
        delKeyRef[0] = delKeyBtn;
        syncSelection.run();

        LinearLayout.LayoutParams klp1 = new LinearLayout.LayoutParams(0, Math.round(32 * dens), 1.15f);
        LinearLayout.LayoutParams klp2 = new LinearLayout.LayoutParams(0, Math.round(32 * dens), 1f);
        klp2.leftMargin = Math.round(6 * dens);
        keyRow.addView(addKeyBtn, klp1);
        keyRow.addView(delKeyBtn, klp2);
        body.addView(keyRow, krLp);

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
            opSeek.setProgress(80);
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
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(Math.round(88 * dens), ViewGroup.LayoutParams.WRAP_CONTENT);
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

    private static void showKeyPickerDialog(Context ctx, final TkaTouchView editor, float dens) {
        final String[][] rowLabels = {
                {"F1", "F2", "F3", "F4", "F5", "F6"},
                {"F7", "F8", "F9", "F10", "F11", "F12"},
                {"INS", "HOME", "END", "DEL", "PGUP", "PGDN"},
                {"~", "TAB", "ESC", "ENTER", "SPACE", "BKSP"},
                {"SHIFT", "CTRL", "ALT", "CAPS", "UP", "DOWN"},
                {"LEFT", "RIGHT", "-", "=", "[", "]"},
                {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
                {"Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"},
                {"A", "S", "D", "F", "G", "H", "J", "K", "L"},
                {"Z", "X", "C", "V", "B", "N", "M"}
        };
        final int[][] rowVks = {
                {0x70, 0x71, 0x72, 0x73, 0x74, 0x75},
                {0x76, 0x77, 0x78, 0x79, 0x7A, 0x7B},
                {0x2D, 0x24, 0x23, 0x2E, 0x21, 0x22},
                {0xC0, 0x09, 0x1B, 0x0D, 0x20, 0x08},
                {0x10, 0x11, 0x12, 0x14, 0x26, 0x28},
                {0x25, 0x27, 0xBD, 0xBB, 0xDB, 0xDD},
                {'1', '2', '3', '4', '5', '6', '7', '8', '9', '0'},
                {'Q', 'W', 'E', 'R', 'T', 'Y', 'U', 'I', 'O', 'P'},
                {'A', 'S', 'D', 'F', 'G', 'H', 'J', 'K', 'L'},
                {'Z', 'X', 'C', 'V', 'B', 'N', 'M'}
        };

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(10 * dens);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(Color.rgb(18, 20, 26));

        TextView hint = new TextView(ctx);
        hint.setText("Tap a PC key to add a touch button (drag & resize after adding):");
        hint.setTextColor(Color.rgb(190, 196, 208));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        hint.setPadding(0, 0, 0, Math.round(8 * dens));
        root.addView(hint);

        final AlertDialog[] dlgRef = new AlertDialog[1];
        int gap = Math.round(4 * dens);
        for (int r = 0; r < rowLabels.length; r++) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = Math.round(5 * dens);
            for (int c = 0; c < rowLabels[r].length; c++) {
                final String lbl = rowLabels[r][c];
                final int vk = rowVks[r][c];
                Button kb = actionBtn(ctx, lbl, r < 2, dens);
                kb.setTextSize(TypedValue.COMPLEX_UNIT_SP, rowLabels[r].length >= 9 ? 10 : 11);
                kb.setPadding(Math.round(2 * dens), 0, Math.round(2 * dens), 0);
                kb.setOnClickListener(v -> {
                    editor.addCustomKey(lbl, vk);
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                });
                LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                        0, Math.round(34 * dens), 1f);
                if (c > 0) klp.leftMargin = gap;
                row.addView(kb, klp);
            }
            root.addView(row, rlp);
        }

        ScrollView sv = new ScrollView(ctx);
        sv.addView(root);

        AlertDialog dlg = new AlertDialog.Builder(ctx, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Add PC Keyboard Button")
                .setView(sv)
                .setNegativeButton("Cancel", null)
                .create();
        dlgRef[0] = dlg;
        dlg.show();
    }

    private static GradientDrawable pillBg(int fill, int stroke, float rad, float dens) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(rad);
        d.setStroke(Math.max(1, Math.round(dens)), stroke);
        return d;
    }
}
