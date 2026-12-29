package com.sottr.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * Polished GameHub-style floating in-game sidebar for The Killing Antidote.
 * Two pages inside one sleek dark-obsidian + crimson overlay:
 *   1) Quick Menu: Live telemetry pill, Resume, Edit Touch Controls,
 *      Touch Controls switch, Camera Sensitivity slider, Performance HUD
 *      (opens Page 2), and Exit to Launcher.
 *   2) Performance HUD Configurator: Master ON/OFF switch, 9 independent
 *      metric toggles (zero hard locks), Horizontal/Vertical mode, Size,
 *      Opacity, and 6-position screen grid.
 */
public final class TkaSidebarOverlay {

    public interface Host {
        boolean isTouchEnabled();
        void onToggleTouch();
        void onEditTouchControls();
        boolean isHudEnabled();
        void onSetHudEnabled(boolean enabled);
        void onHudConfigChanged();
        String getLiveTelemetrySummary();
        void onClose();
        void onExitToLauncher();
    }

    private final Context ctx;
    private final Host host;
    private final SharedPreferences prefs;
    private final float dens;

    private final FrameLayout backdrop;
    private final LinearLayout mainPage;
    private final LinearLayout hudPage;

    private TextView telemetryTv;
    private PillSwitch touchSwitch;
    private TextView hudBadgeTv;
    private PillSwitch hudMasterSwitch;
    private final View[] locButtons = new View[6];
    private TextView horizBtn, vertBtn;

    public TkaSidebarOverlay(Context ctx, Host host) {
        this.ctx = ctx;
        this.host = host;
        this.prefs = ctx.getSharedPreferences(Launcher.PREFS, Context.MODE_PRIVATE);
        this.dens = ctx.getResources().getDisplayMetrics().density;

        backdrop = new FrameLayout(ctx);
        backdrop.setBackgroundColor(Color.argb(138, 4, 6, 10));
        backdrop.setClickable(true);
        backdrop.setOnClickListener(v -> host.onClose());

        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int cardW = Math.min(dp(316), Math.round(screenW * 0.46f));

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.argb(246, 13, 15, 21));
        cardBg.setCornerRadius(dp(18));
        cardBg.setStroke(Math.max(1, dp(1)), Color.argb(115, 218, 54, 58));
        card.setBackground(cardBg);

        // Top crimson accent bar
        View accentBar = new View(ctx);
        GradientDrawable abBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.rgb(218, 44, 52), Color.argb(60, 218, 44, 52)});
        abBg.setCornerRadii(new float[]{dp(18), dp(18), dp(18), dp(18), 0, 0, 0, 0});
        accentBar.setBackground(abBg);
        card.addView(accentBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));

        FrameLayout pageHost = new FrameLayout(ctx);
        mainPage = buildMainPage();
        hudPage = buildHudPage();
        hudPage.setVisibility(View.GONE);
        pageHost.addView(mainPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pageHost.addView(hudPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        card.addView(pageHost, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                cardW, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.LEFT);
        int m = dp(10);
        clp.setMargins(m, m, m, m);
        backdrop.addView(card, clp);
        backdrop.setVisibility(View.GONE);
    }

    public View getRoot() {
        return backdrop;
    }

    public boolean isOpen() {
        return backdrop.getVisibility() == View.VISIBLE;
    }

    public boolean handleBackInside() {
        if (hudPage.getVisibility() == View.VISIBLE) {
            showMainPage();
            return true;
        }
        return false;
    }

    public void show() {
        showMainPage();
        refresh();
        backdrop.setVisibility(View.VISIBLE);
        backdrop.bringToFront();
    }

    public void showHudPageDirect() {
        refresh();
        mainPage.setVisibility(View.GONE);
        hudPage.setVisibility(View.VISIBLE);
        backdrop.setVisibility(View.VISIBLE);
        backdrop.bringToFront();
    }

    public void hide() {
        backdrop.setVisibility(View.GONE);
    }

    public void refresh() {
        if (telemetryTv != null) {
            telemetryTv.setText(host.getLiveTelemetrySummary());
        }
        if (touchSwitch != null) {
            touchSwitch.setChecked(host.isTouchEnabled());
        }
        boolean hudOn = host.isHudEnabled();
        if (hudBadgeTv != null) {
            hudBadgeTv.setText(hudOn ? "ON" : "OFF");
            hudBadgeTv.setTextColor(hudOn ? Color.rgb(112, 240, 148) : Color.rgb(156, 162, 174));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(hudOn ? Color.argb(46, 112, 240, 148) : Color.argb(40, 160, 166, 178));
            bg.setCornerRadius(dp(9));
            hudBadgeTv.setBackground(bg);
        }
        if (hudMasterSwitch != null) {
            hudMasterSwitch.setChecked(hudOn);
        }
        refreshHudLayoutControls();
    }

    private void showMainPage() {
        hudPage.setVisibility(View.GONE);
        mainPage.setVisibility(View.VISIBLE);
        refresh();
    }

    private void showHudPage() {
        mainPage.setVisibility(View.GONE);
        hudPage.setVisibility(View.VISIBLE);
        refresh();
    }

    private LinearLayout buildMainPage() {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(12), dp(14), dp(12));

        // Header row: title + close X
        LinearLayout hdrRow = new LinearLayout(ctx);
        hdrRow.setOrientation(LinearLayout.HORIZONTAL);
        hdrRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(ctx);
        title.setText("THE KILLING ANTIDOTE");
        title.setTextColor(Color.rgb(245, 247, 252));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLetterSpacing(0.08f);
        titleCol.addView(title);

        telemetryTv = new TextView(ctx);
        telemetryTv.setText("60 FPS  |  CPU --  |  BAT --");
        telemetryTv.setTextColor(Color.rgb(156, 184, 212));
        telemetryTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        telemetryTv.setTypeface(Typeface.MONOSPACE);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(2);
        titleCol.addView(telemetryTv, tlp);
        hdrRow.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView closeX = new TextView(ctx);
        closeX.setText("X");
        closeX.setTextColor(Color.rgb(198, 204, 216));
        closeX.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        closeX.setTypeface(Typeface.DEFAULT_BOLD);
        closeX.setGravity(Gravity.CENTER);
        closeX.setBackground(pillBg(Color.argb(170, 34, 38, 48), Color.argb(65, 255, 255, 255), 14));
        closeX.setOnClickListener(v -> host.onClose());
        hdrRow.addView(closeX, new LinearLayout.LayoutParams(dp(28), dp(28)));

        LinearLayout.LayoutParams hrlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hrlp.bottomMargin = dp(10);
        root.addView(hdrRow, hrlp);

        // Primary Resume button
        TextView resumeBtn = new TextView(ctx);
        resumeBtn.setText("Resume Game");
        resumeBtn.setTextColor(Color.WHITE);
        resumeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        resumeBtn.setTypeface(Typeface.DEFAULT_BOLD);
        resumeBtn.setGravity(Gravity.CENTER);
        GradientDrawable rBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.rgb(210, 42, 48), Color.rgb(172, 28, 36)});
        rBg.setCornerRadius(dp(11));
        resumeBtn.setBackground(rBg);
        resumeBtn.setOnClickListener(v -> host.onClose());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        rlp.bottomMargin = dp(10);
        root.addView(resumeBtn, rlp);

        // Scrollable middle section
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        list.addView(sectionLabel("CONTROLS"));

        // Edit Touch Controls row
        list.addView(actionRow("Edit Touch Controls", "Move, resize & adjust opacity", ">",
                v -> host.onEditTouchControls()));

        // Touch Controls pill switch row
        LinearLayout touchRow = cardRow();
        LinearLayout tTextCol = new LinearLayout(ctx);
        tTextCol.setOrientation(LinearLayout.VERTICAL);
        tTextCol.addView(rowTitle("Touch Controls"));
        tTextCol.addView(rowSub("Show on-screen buttons"));
        touchRow.addView(tTextCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        touchSwitch = new PillSwitch(ctx);
        touchRow.addView(touchSwitch, new LinearLayout.LayoutParams(dp(42), dp(22)));
        touchRow.setOnClickListener(v -> {
            host.onToggleTouch();
            refresh();
        });
        list.addView(touchRow, rowMargin(7));

        // Camera Sensitivity card
        list.addView(buildSensitivityCard(), rowMargin(10));

        list.addView(sectionLabel("OVERLAY"));

        // Performance HUD -> opens full Page 2 configurator
        LinearLayout hudRow = cardRow();
        LinearLayout hTextCol = new LinearLayout(ctx);
        hTextCol.setOrientation(LinearLayout.VERTICAL);
        hTextCol.addView(rowTitle("Performance HUD"));
        hTextCol.addView(rowSub("Metrics, graph, size, opacity & position"));
        hudRow.addView(hTextCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        hudBadgeTv = new TextView(ctx);
        hudBadgeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        hudBadgeTv.setTypeface(Typeface.DEFAULT_BOLD);
        hudBadgeTv.setPadding(dp(8), dp(2), dp(8), dp(2));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.rightMargin = dp(6);
        hudRow.addView(hudBadgeTv, blp);

        TextView chev = new TextView(ctx);
        chev.setText(">");
        chev.setTextColor(Color.rgb(160, 168, 182));
        chev.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        chev.setTypeface(Typeface.DEFAULT_BOLD);
        hudRow.addView(chev);
        hudRow.setOnClickListener(v -> showHudPage());
        list.addView(hudRow, rowMargin(8));

        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Footer Exit to Launcher button
        TextView exitBtn = new TextView(ctx);
        exitBtn.setText("Exit to Launcher");
        exitBtn.setTextColor(Color.rgb(248, 156, 158));
        exitBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        exitBtn.setTypeface(Typeface.DEFAULT_BOLD);
        exitBtn.setGravity(Gravity.CENTER);
        exitBtn.setBackground(pillBg(Color.argb(115, 72, 20, 24), Color.argb(120, 218, 54, 58), 10));
        exitBtn.setOnClickListener(v -> host.onExitToLauncher());
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(34));
        elp.topMargin = dp(8);
        root.addView(exitBtn, elp);

        return root;
    }

    private LinearLayout buildHudPage() {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(12), dp(14), dp(12));

        // Header with Back button
        LinearLayout hdr = new LinearLayout(ctx);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);

        TextView backBtn = new TextView(ctx);
        backBtn.setText("< Back");
        backBtn.setTextColor(Color.rgb(235, 238, 245));
        backBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        backBtn.setTypeface(Typeface.DEFAULT_BOLD);
        backBtn.setPadding(dp(10), dp(5), dp(10), dp(5));
        backBtn.setBackground(pillBg(Color.argb(185, 32, 36, 46), Color.argb(65, 255, 255, 255), 9));
        backBtn.setOnClickListener(v -> showMainPage());
        LinearLayout.LayoutParams bklp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bklp.rightMargin = dp(10);
        hdr.addView(backBtn, bklp);

        TextView title = new TextView(ctx);
        title.setText("PERFORMANCE HUD");
        title.setTextColor(Color.rgb(245, 247, 252));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLetterSpacing(0.06f);
        hdr.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = dp(10);
        root.addView(hdr, hlp);

        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);

        // Master ON/OFF toggle
        LinearLayout masterRow = cardRow();
        LinearLayout mCol = new LinearLayout(ctx);
        mCol.setOrientation(LinearLayout.VERTICAL);
        mCol.addView(rowTitle("Show Performance HUD"));
        mCol.addView(rowSub("Toggle overlay on or off"));
        masterRow.addView(mCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        hudMasterSwitch = new PillSwitch(ctx);
        masterRow.addView(hudMasterSwitch, new LinearLayout.LayoutParams(dp(42), dp(22)));
        masterRow.setOnClickListener(v -> {
            boolean next = !host.isHudEnabled();
            host.onSetHudEnabled(next);
            refresh();
        });
        body.addView(masterRow, rowMargin(10));

        // Independent metric chips (2 columns, zero hard locks)
        body.addView(sectionLabel("METRICS (TAP TO TOGGLE)"));
        String[][] metrics = {
                {HudView.PREF_SHOW_FPS, "FPS", "1"},
                {HudView.PREF_SHOW_MS, "Frame Time (ms)", "0"},
                {HudView.PREF_SHOW_GRAPH, "FPS Graph", "0"},
                {HudView.PREF_SHOW_CPU, "CPU Usage %", "1"},
                {HudView.PREF_SHOW_CPU_TEMP, "CPU Temp", "0"},
                {HudView.PREF_SHOW_GPU, "GPU Usage %", "1"},
                {HudView.PREF_SHOW_RAM, "RAM Usage", "0"},
                {HudView.PREF_SHOW_BAT_TEMP, "Battery Temp", "1"},
                {HudView.PREF_SHOW_BAT_PCT, "Battery %", "0"},
        };
        for (int i = 0; i < metrics.length; i += 2) {
            LinearLayout pair = new LinearLayout(ctx);
            pair.setOrientation(LinearLayout.HORIZONTAL);
            pair.addView(metricChip(metrics[i][0], metrics[i][1], "1".equals(metrics[i][2])),
                    chipLp(i + 1 < metrics.length ? dp(6) : 0));
            if (i + 1 < metrics.length) {
                pair.addView(metricChip(metrics[i + 1][0], metrics[i + 1][1], "1".equals(metrics[i + 1][2])),
                        chipLp(0));
            } else {
                pair.addView(new View(ctx), chipLp(0));
            }
            body.addView(pair, rowMargin(6));
        }

        // Appearance: Layout, Size, Opacity
        body.addView(sectionLabel("APPEARANCE"));

        LinearLayout modeRow = new LinearLayout(ctx);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        horizBtn = segBtn("Horizontal", v -> {
            prefs.edit().putBoolean(HudView.PREF_VERTICAL, false).apply();
            host.onHudConfigChanged();
            refreshHudLayoutControls();
        });
        vertBtn = segBtn("Vertical", v -> {
            prefs.edit().putBoolean(HudView.PREF_VERTICAL, true).apply();
            host.onHudConfigChanged();
            refreshHudLayoutControls();
        });
        modeRow.addView(horizBtn, chipLp(dp(6)));
        modeRow.addView(vertBtn, chipLp(0));
        body.addView(modeRow, rowMargin(8));

        // Size slider (70% .. 160%)
        body.addView(hudSliderCard("HUD Size", HudView.PREF_SIZE_PCT, 70, 160, 100), rowMargin(7));

        // Opacity slider (20% .. 100%)
        body.addView(hudSliderCard("HUD Opacity", HudView.PREF_OPACITY_PCT, 20, 100, 75), rowMargin(10));

        // Position 3x2 grid
        body.addView(sectionLabel("POSITION"));
        String[] locLabels = {"Top Left", "Top Center", "Top Right", "Bottom Left", "Bottom Center", "Bottom Right"};
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < 3; c++) {
                final int idx = r * 3 + c;
                TextView btn = new TextView(ctx);
                btn.setText(locLabels[idx]);
                btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
                btn.setTypeface(Typeface.DEFAULT_BOLD);
                btn.setGravity(Gravity.CENTER);
                btn.setPadding(dp(4), dp(8), dp(4), dp(8));
                btn.setOnClickListener(v -> {
                    prefs.edit().putInt(HudView.PREF_LOCATION, idx).apply();
                    host.onHudConfigChanged();
                    refreshHudLayoutControls();
                });
                locButtons[idx] = btn;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (c < 2) lp.rightMargin = dp(5);
                row.addView(btn, lp);
            }
            body.addView(row, rowMargin(5));
        }

        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private void refreshHudLayoutControls() {
        boolean isVert = prefs.getBoolean(HudView.PREF_VERTICAL, false);
        if (horizBtn != null) styleChoiceBtn(horizBtn, !isVert);
        if (vertBtn != null) styleChoiceBtn(vertBtn, isVert);
        int loc = prefs.getInt(HudView.PREF_LOCATION, HudView.LOC_TR);
        for (int i = 0; i < locButtons.length; i++) {
            if (locButtons[i] instanceof TextView) {
                styleChoiceBtn((TextView) locButtons[i], i == loc);
            }
        }
    }

    private void styleChoiceBtn(TextView tv, boolean active) {
        tv.setTextColor(active ? Color.WHITE : Color.rgb(172, 178, 192));
        tv.setBackground(pillBg(
                active ? Color.argb(215, 198, 42, 48) : Color.argb(175, 26, 30, 39),
                active ? Color.argb(180, 255, 130, 132) : Color.argb(48, 255, 255, 255),
                9));
    }

    private TextView segBtn(String label, View.OnClickListener click) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(8), dp(8), dp(8), dp(8));
        tv.setOnClickListener(click);
        return tv;
    }

    private LinearLayout metricChip(final String prefKey, String label, final boolean defVal) {
        final LinearLayout chip = new LinearLayout(ctx);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(10), dp(8), dp(8), dp(8));

        final View dot = new View(ctx);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(7), dp(7));
        dlp.rightMargin = dp(7);
        chip.addView(dot, dlp);

        final TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setSingleLine(true);
        chip.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Runnable paintChip = () -> {
            boolean on = prefs.getBoolean(prefKey, defVal);
            chip.setBackground(pillBg(
                    on ? Color.argb(185, 62, 22, 26) : Color.argb(165, 24, 28, 37),
                    on ? Color.argb(185, 224, 62, 66) : Color.argb(45, 255, 255, 255),
                    9));
            GradientDrawable db = new GradientDrawable();
            db.setShape(GradientDrawable.OVAL);
            db.setColor(on ? Color.rgb(112, 240, 148) : Color.rgb(92, 98, 112));
            dot.setBackground(db);
            tv.setTextColor(on ? Color.rgb(245, 247, 252) : Color.rgb(156, 162, 176));
        };
        paintChip.run();
        chip.setOnClickListener(v -> {
            boolean next = !prefs.getBoolean(prefKey, defVal);
            prefs.edit().putBoolean(prefKey, next).apply();
            paintChip.run();
            host.onHudConfigChanged();
        });
        return chip;
    }

    private LinearLayout hudSliderCard(String title, final String prefKey,
                                       final int minVal, int maxVal, int defVal) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(11), dp(8), dp(11), dp(6));
        box.setBackground(pillBg(Color.argb(175, 24, 28, 37), Color.argb(45, 255, 255, 255), 10));

        int cur = Math.max(minVal, Math.min(maxVal, prefs.getInt(prefKey, defVal)));
        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        TextView lbl = new TextView(ctx);
        lbl.setText(title);
        lbl.setTextColor(Color.rgb(228, 232, 240));
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        lbl.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(lbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView valTv = new TextView(ctx);
        valTv.setText(cur + "%");
        valTv.setTextColor(Color.rgb(240, 110, 114));
        valTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        valTv.setTypeface(Typeface.MONOSPACE);
        top.addView(valTv);
        box.addView(top);

        SeekBar sb = styledSeekBar(maxVal - minVal, cur - minVal);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean fromUser) {
                int pct = minVal + v;
                valTv.setText(pct + "%");
                if (fromUser) {
                    prefs.edit().putInt(prefKey, pct).apply();
                    host.onHudConfigChanged();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        box.addView(sb);
        return box;
    }

    private LinearLayout buildSensitivityCard() {
        int curSens = Math.max(25, Math.min(300, prefs.getInt("camera_sens_pct", 100)));
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(11), dp(8), dp(11), dp(6));
        box.setBackground(pillBg(Color.argb(175, 24, 28, 37), Color.argb(45, 255, 255, 255), 10));

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        TextView lbl = new TextView(ctx);
        lbl.setText("Camera Sensitivity");
        lbl.setTextColor(Color.rgb(228, 232, 240));
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        lbl.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(lbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView valTv = new TextView(ctx);
        valTv.setText(curSens + "%");
        valTv.setTextColor(Color.rgb(240, 110, 114));
        valTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        valTv.setTypeface(Typeface.MONOSPACE);
        top.addView(valTv);
        box.addView(top);

        SeekBar sb = styledSeekBar(275, curSens - 25);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean fromUser) {
                int pct = 25 + v;
                valTv.setText(pct + "%");
                if (fromUser) prefs.edit().putInt("camera_sens_pct", pct).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        box.addView(sb);
        return box;
    }

    private SeekBar styledSeekBar(int max, int progress) {
        SeekBar sb = new SeekBar(ctx);
        sb.setMax(max);
        sb.setProgress(Math.max(0, Math.min(max, progress)));
        sb.setProgressTintList(ColorStateList.valueOf(Color.rgb(220, 56, 60)));
        sb.setThumbTintList(ColorStateList.valueOf(Color.rgb(248, 248, 252)));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(Color.argb(90, 140, 148, 165)));
        return sb;
    }

    private LinearLayout actionRow(String title, String sub, String tail, View.OnClickListener click) {
        LinearLayout row = cardRow();
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(rowTitle(title));
        col.addView(rowSub(sub));
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView t = new TextView(ctx);
        t.setText(tail);
        t.setTextColor(Color.rgb(160, 168, 182));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(t);
        row.setOnClickListener(click);
        row.setLayoutParams(rowMargin(7));
        return row;
    }

    private LinearLayout cardRow() {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(9), dp(12), dp(9));
        row.setBackground(pillBg(Color.argb(175, 24, 28, 37), Color.argb(45, 255, 255, 255), 10));
        return row;
    }

    private TextView sectionLabel(String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.rgb(138, 146, 162));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setLetterSpacing(0.10f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(2);
        lp.bottomMargin = dp(5);
        tv.setLayoutParams(lp);
        return tv;
    }

    private TextView rowTitle(String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.rgb(238, 241, 247));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private TextView rowSub(String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(Color.rgb(142, 149, 164));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        return tv;
    }

    private LinearLayout.LayoutParams rowMargin(int bottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(bottomDp);
        return lp;
    }

    private LinearLayout.LayoutParams chipLp(int rightMarginPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = rightMarginPx;
        return lp;
    }

    private GradientDrawable pillBg(int fill, int stroke, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        d.setStroke(Math.max(1, Math.round(dens * 0.9f)), stroke);
        return d;
    }

    private int dp(float v) {
        return Math.round(v * dens);
    }

    /** Compact custom pill toggle switch (crimson ON, charcoal OFF). */
    private static final class PillSwitch extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean checked = false;

        PillSwitch(Context ctx) {
            super(ctx);
        }

        void setChecked(boolean on) {
            if (checked != on) {
                checked = on;
                invalidate();
            }
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float r = h / 2f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(checked ? Color.rgb(214, 48, 54) : Color.rgb(58, 63, 76));
            c.drawRoundRect(0, 0, w, h, r, r, p);
            float pad = h * 0.14f;
            float kr = r - pad;
            float cx = checked ? (w - r) : r;
            p.setColor(Color.WHITE);
            c.drawCircle(cx, r, kr, p);
        }
    }
}
