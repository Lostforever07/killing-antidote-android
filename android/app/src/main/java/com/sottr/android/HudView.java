package com.sottr.android;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RelativeLayout;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Customizable performance HUD overlay with independent metric toggles
 * (FPS, Frame Time ms, Frametime Graph, CPU %, CPU Temp, GPU %, RAM,
 * Battery Temp, Battery %), size, opacity, layout (horizontal/vertical),
 * and 6 screen positions.
 *
 * hud-honest-v1: FPS is ONLY the delta of the native present counter
 * (nativeHudStats[0], game DXGI presents) over a rolling 1 s window -
 * never the FPS cap, refresh rate, vsync/Choreographer, pacer loops or
 * arithmetic. Win-FG shows measured input [4] and measured successful
 * downstream output [5] from the SAME window (state [6]==2).
 */
public class HudView extends View {
    public static final String PREF_SHOW_FPS = "hud_show_fps";
    public static final String PREF_SHOW_MS = "hud_show_ms";
    public static final String PREF_SHOW_GRAPH = "hud_show_graph";
    public static final String PREF_SHOW_CPU = "hud_show_cpu";
    public static final String PREF_SHOW_CPU_TEMP = "hud_show_cpu_temp";
    public static final String PREF_SHOW_GPU = "hud_show_gpu";
    public static final String PREF_SHOW_RAM = "hud_show_ram";
    public static final String PREF_SHOW_BAT_TEMP = "hud_show_bat_temp";
    public static final String PREF_SHOW_BAT_PCT = "hud_show_bat_pct";
    public static final String PREF_SIZE_PCT = "hud_size_pct";
    public static final String PREF_OPACITY_PCT = "hud_opacity_pct";
    public static final String PREF_LOCATION = "hud_location";
    public static final String PREF_VERTICAL = "hud_vertical";

    // Locations: 0=TL, 1=TC, 2=TR, 3=BL, 4=BC, 5=BR
    public static final int LOC_TL = 0;
    public static final int LOC_TC = 1;
    public static final int LOC_TR = 2;
    public static final int LOC_BL = 3;
    public static final int LOC_BC = 4;
    public static final int LOC_BR = 5;

    private static final int GRAPH_SAMPLES = 44;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint graphStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint graphFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path graphPath = new Path();
    private final Path graphFillPath = new Path();
    private final RectF pill = new RectF();
    private final float[] fpsHistory = new float[GRAPH_SAMPLES];
    private int histCount = 0;

    private boolean running = false;
    private double fps = 0;
    private double frameMs = 0;
    private boolean hung = true;
    private boolean fgActive = false;
    private double fgInFps = 0, fgOutFps = 0;
    private final java.util.ArrayDeque<long[]> samples = new java.util.ArrayDeque<>();
    private int cpuPct = -1, gpuPct = -1, battPct = -1;
    private float battTemp = -1, cpuTemp = -1;
    private int ramMb = -1;

    private long lastPollMs = 0, lastCpuTicks = -1;
    private String gpuPath = null;
    private boolean gpuProbed = false;
    private String cpuTempPath = null;
    private boolean cpuTempProbed = false;

    // Configurable user preferences (no hard locks)
    private boolean showFps = true;
    private boolean showMs = false;
    private boolean showGraph = false;
    private boolean showCpu = true;
    private boolean showCpuTemp = false;
    private boolean showGpu = true;
    private boolean showRam = false;
    private boolean showBatTemp = true;
    private boolean showBatPct = false;
    private float sizeScale = 1.0f;
    private int opacityPct = 75;
    private int location = LOC_TR;
    private boolean vertical = false;

    private Runnable onTapListener;

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!running) return;
            update();
            handler.postDelayed(this, 500);
        }
    };

    public HudView(Context ctx) {
        super(ctx);
        setClickable(true);
        setFocusable(false);
        graphStroke.setStyle(Paint.Style.STROKE);
        graphStroke.setStrokeCap(Paint.Cap.ROUND);
        graphStroke.setStrokeJoin(Paint.Join.ROUND);
        graphFill.setStyle(Paint.Style.FILL);
        reloadConfig();
        setOnClickListener(v -> {
            if (onTapListener != null) onTapListener.run();
        });
    }

    public void setOnTapListener(Runnable r) {
        this.onTapListener = r;
    }

    public void reloadConfig() {
        SharedPreferences p = getContext().getSharedPreferences(Launcher.PREFS, Context.MODE_PRIVATE);
        showFps = p.getBoolean(PREF_SHOW_FPS, true);
        showMs = p.getBoolean(PREF_SHOW_MS, false);
        showGraph = p.getBoolean(PREF_SHOW_GRAPH, false);
        showCpu = p.getBoolean(PREF_SHOW_CPU, true);
        showCpuTemp = p.getBoolean(PREF_SHOW_CPU_TEMP, false);
        showGpu = p.getBoolean(PREF_SHOW_GPU, true);
        showRam = p.getBoolean(PREF_SHOW_RAM, false);
        showBatTemp = p.getBoolean(PREF_SHOW_BAT_TEMP, true);
        showBatPct = p.getBoolean(PREF_SHOW_BAT_PCT, false);
        int sz = Math.max(70, Math.min(160, p.getInt(PREF_SIZE_PCT, 100)));
        sizeScale = sz / 100f;
        opacityPct = Math.max(20, Math.min(100, p.getInt(PREF_OPACITY_PCT, 75)));
        location = Math.max(LOC_TL, Math.min(LOC_BR, p.getInt(PREF_LOCATION, LOC_TR)));
        vertical = p.getBoolean(PREF_VERTICAL, false);
        requestLayout();
        invalidate();
    }

    public static RelativeLayout.LayoutParams buildLayoutParams(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(Launcher.PREFS, Context.MODE_PRIVATE);
        int loc = Math.max(LOC_TL, Math.min(LOC_BR, p.getInt(PREF_LOCATION, LOC_TR)));
        float d = ctx.getResources().getDisplayMetrics().density;
        int mEdge = Math.round(10 * d);
        int mTop = Math.round(6 * d);
        RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        switch (loc) {
            case LOC_TL:
                lp.addRule(RelativeLayout.ALIGN_PARENT_TOP);
                lp.addRule(RelativeLayout.ALIGN_PARENT_LEFT);
                lp.topMargin = mTop;
                lp.leftMargin = mEdge;
                break;
            case LOC_TC:
                lp.addRule(RelativeLayout.ALIGN_PARENT_TOP);
                lp.addRule(RelativeLayout.CENTER_HORIZONTAL);
                lp.topMargin = mTop;
                break;
            case LOC_TR:
                lp.addRule(RelativeLayout.ALIGN_PARENT_TOP);
                lp.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
                lp.topMargin = mTop;
                lp.rightMargin = mEdge;
                break;
            case LOC_BL:
                lp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
                lp.addRule(RelativeLayout.ALIGN_PARENT_LEFT);
                lp.bottomMargin = mTop;
                lp.leftMargin = mEdge;
                break;
            case LOC_BC:
                lp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
                lp.addRule(RelativeLayout.CENTER_HORIZONTAL);
                lp.bottomMargin = mTop;
                break;
            case LOC_BR:
                lp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
                lp.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
                lp.bottomMargin = mTop;
                lp.rightMargin = mEdge;
                break;
        }
        return lp;
    }

    public String getQuickSummary() {
        String f = hung ? "0 FPS" : String.format(Locale.US, "%.0f FPS", Math.min(999, fps));
        String c = cpuPct >= 0 ? ("CPU " + cpuPct + "%") : "CPU --";
        String t = battTemp > 0 ? String.format(Locale.US, "BAT %.0f°C", battTemp) : "BAT --";
        return f + "  |  " + c + "  |  " + t;
    }

    public void start() {
        if (running) return;
        running = true;
        handler.post(poll);
    }

    public void stop() {
        running = false;
        handler.removeCallbacks(poll);
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    private float sdp(float v) {
        return v * getResources().getDisplayMetrics().density * sizeScale;
    }

    private static final class Entry {
        final String label;
        final String value;
        final int valueColor;
        Entry(String label, String value, int valueColor) {
            this.label = label;
            this.value = value;
            this.valueColor = valueColor;
        }
    }

    private List<Entry> buildEntries() {
        List<Entry> list = new ArrayList<>(9);
        if (showFps) {
            int col = hung ? Color.rgb(255, 86, 86)
                    : (fps >= 50 ? Color.rgb(112, 240, 148)
                    : (fps >= 30 ? Color.rgb(255, 206, 92) : Color.rgb(255, 102, 102)));
            String val;
            if (fgActive) {
                val = String.format(Locale.US, "%.0f>%.0f", Math.min(999, fgInFps), Math.min(999, fgOutFps));
            } else {
                val = String.format(Locale.US, "%.0f", Math.min(999, fps));
            }
            list.add(new Entry("FPS", val, col));
        }
        if (showMs) {
            String val = (!hung && frameMs > 0)
                    ? String.format(Locale.US, "%.1fms", Math.min(999.9, frameMs)) : "--ms";
            list.add(new Entry("FT", val, Color.rgb(235, 240, 248)));
        }
        if (showCpu) {
            list.add(new Entry("CPU", cpuPct >= 0 ? (cpuPct + "%") : "--%", Color.WHITE));
        }
        if (showCpuTemp) {
            int col = cpuTemp >= 78 ? Color.rgb(255, 96, 96)
                    : (cpuTemp >= 65 ? Color.rgb(255, 198, 92) : Color.WHITE);
            list.add(new Entry("CTMP", cpuTemp > 0 ? String.format(Locale.US, "%.0f°", cpuTemp) : "--°", col));
        }
        if (showGpu) {
            list.add(new Entry("GPU", gpuPct >= 0 ? (gpuPct + "%") : "--%", Color.WHITE));
        }
        if (showRam) {
            String val = ramMb >= 1024
                    ? String.format(Locale.US, "%.1fG", ramMb / 1024f)
                    : (ramMb > 0 ? (ramMb + "M") : "--");
            list.add(new Entry("RAM", val, Color.WHITE));
        }
        if (showBatTemp) {
            int col = battTemp >= 43 ? Color.rgb(255, 96, 96)
                    : (battTemp >= 39 ? Color.rgb(255, 206, 92) : Color.WHITE);
            list.add(new Entry("BAT", battTemp > 0 ? String.format(Locale.US, "%.0f°", battTemp) : "--°", col));
        }
        if (showBatPct) {
            list.add(new Entry("PWR", battPct >= 0 ? (battPct + "%") : "--%", Color.WHITE));
        }
        return list;
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        List<Entry> entries = buildEntries();
        boolean hasEntries = !entries.isEmpty();
        if (!hasEntries && !showGraph) {
            setMeasuredDimension(Math.round(sdp(44)), Math.round(sdp(20)));
            return;
        }
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        float padH = sdp(10);
        float padV = sdp(5);
        float graphW = sdp(72);
        float graphH = sdp(20);

        if (vertical) {
            float maxRowW = sdp(64);
            for (Entry e : entries) {
                float rw = measureLabel(e.label) + sdp(6) + measureVal(e.value);
                if (rw > maxRowW) maxRowW = rw;
            }
            if (showGraph && graphW > maxRowW) maxRowW = graphW;
            float rowH = sdp(15);
            float totalH = padV * 2 + entries.size() * rowH + (showGraph ? (graphH + (hasEntries ? sdp(5) : 0)) : 0);
            setMeasuredDimension(Math.round(maxRowW + padH * 2), Math.round(totalH));
        } else {
            float totalW = padH * 2;
            for (int i = 0; i < entries.size(); i++) {
                Entry e = entries.get(i);
                totalW += measureLabel(e.label) + sdp(3.5f) + measureVal(e.value);
                if (i < entries.size() - 1) totalW += sdp(9);
            }
            if (showGraph) {
                if (hasEntries) totalW += sdp(9);
                totalW += graphW;
            }
            float h = Math.max(sdp(22), showGraph ? (graphH + padV * 1.4f) : sdp(22));
            setMeasuredDimension(Math.round(totalW), Math.round(h));
        }
    }

    private float measureLabel(String s) {
        paint.setTextSize(sdp(7.5f));
        return paint.measureText(s);
    }

    private float measureVal(String s) {
        paint.setTextSize(sdp(10.5f));
        float minSlot = paint.measureText("99%");
        return Math.max(paint.measureText(s), minSlot);
    }

    private void update() {
        long now = SystemClock.elapsedRealtime();
        long[] st = null;
        try { st = SottrActivity.nativeHudStats(); } catch (Throwable ignored) { }
        long presents = (st != null && st.length >= 3) ? st[0] : 0;
        long ageMs = (st != null && st.length >= 3) ? st[2] : -1;
        int nativeGpu = (st != null && st.length >= 4) ? (int) st[3] : -1;

        hung = presents == 0 || ageMs < 0 || ageMs > 1000;
        boolean wasActive = fgActive;
        fgActive = st != null && st.length >= 7 && st[6] == 2;
        samples.addLast(new long[]{now, presents,
                fgActive ? st[4] : 0, fgActive ? st[5] : 0});
        while (samples.size() > 2) {
            java.util.Iterator<long[]> it = samples.iterator();
            it.next();
            if (it.next()[0] <= now - 1000) samples.removeFirst(); else break;
        }
        long[] base = samples.peekFirst();
        double dt = base != null ? (now - base[0]) / 1000.0 : 0;
        fps = 0; fgInFps = 0; fgOutFps = 0; frameMs = 0;
        if (!hung && dt >= 0.4 && presents >= base[1]) {
            fps = (presents - base[1]) / dt;
            if (fps > 0.1) frameMs = 1000.0 / fps;
            if (fgActive && st[4] >= base[2] && st[5] >= base[3] && base[2] > 0) {
                fgInFps = (st[4] - base[2]) / dt;
                fgOutFps = (st[5] - base[3]) / dt;
            }
        }
        if (hung) samples.clear();

        // Push sample into rolling graph history
        float sampleFps = hung ? 0f : (float) Math.min(120.0, fgActive ? fgOutFps : fps);
        if (histCount < GRAPH_SAMPLES) {
            fpsHistory[histCount++] = sampleFps;
        } else {
            System.arraycopy(fpsHistory, 1, fpsHistory, 0, GRAPH_SAMPLES - 1);
            fpsHistory[GRAPH_SAMPLES - 1] = sampleFps;
        }

        if (fgActive != wasActive) {
            samples.clear();
            requestLayout();
        }

        if (showCpu) updateCpu(now);
        if (showCpuTemp) cpuTemp = readCpuTemp();
        if (showGpu) gpuPct = nativeGpu >= 0 ? nativeGpu : readGpuSysfs();
        if (showRam) ramMb = readRamMb();
        if (showBatTemp || showBatPct) readBattery();
        lastPollMs = now;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        int bgAlpha = Math.round(235f * (opacityPct / 100f));
        int borderAlpha = Math.round(130f * (opacityPct / 100f));
        int textAlpha = Math.max(150, Math.round(255f * Math.min(1f, (opacityPct + 25f) / 100f)));

        float r = vertical ? sdp(10) : Math.min(h / 2f, sdp(12));
        pill.set(0.5f, 0.5f, w - 0.5f, h - 0.5f);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(bgAlpha, 12, 14, 20));
        c.drawRoundRect(pill, r, r, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, sdp(0.8f)));
        paint.setColor(Color.argb(borderAlpha, 220, 56, 58));
        c.drawRoundRect(pill, r, r, paint);
        paint.setStyle(Paint.Style.FILL);

        List<Entry> entries = buildEntries();
        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        paint.setTextAlign(Paint.Align.LEFT);

        if (entries.isEmpty() && !showGraph) {
            paint.setTextSize(sdp(8.5f));
            paint.setColor(Color.argb(textAlpha, 180, 186, 198));
            c.drawText("HUD", sdp(11), h / 2f + sdp(3), paint);
            return;
        }

        float padH = sdp(10);
        float padV = sdp(5);

        if (vertical) {
            float rowH = sdp(15);
            float y = padV + rowH * 0.72f;
            for (Entry e : entries) {
                paint.setTextSize(sdp(7.5f));
                paint.setColor(Color.argb(textAlpha, 150, 195, 235));
                c.drawText(e.label, padH, y, paint);

                paint.setTextSize(sdp(10.5f));
                paint.setColor(withAlpha(e.valueColor, textAlpha));
                float vw = paint.measureText(e.value);
                c.drawText(e.value, w - padH - vw, y, paint);
                y += rowH;
            }
            if (showGraph) {
                float gx = padH;
                float gw = w - padH * 2;
                float gh = sdp(20);
                float gy = h - padV - gh;
                drawGraph(c, gx, gy, gw, gh, textAlpha);
            }
        } else {
            float mid = h / 2f;
            float x = padH;
            for (int i = 0; i < entries.size(); i++) {
                Entry e = entries.get(i);
                paint.setTextSize(sdp(7.5f));
                paint.setColor(Color.argb(textAlpha, 150, 195, 235));
                c.drawText(e.label, x, mid + sdp(3.0f), paint);
                x += paint.measureText(e.label) + sdp(3.5f);

                paint.setTextSize(sdp(10.5f));
                paint.setColor(withAlpha(e.valueColor, textAlpha));
                c.drawText(e.value, x, mid + sdp(3.6f), paint);
                float slot = Math.max(paint.measureText(e.value), paint.measureText("99%"));
                x += slot;
                if (i < entries.size() - 1) x += sdp(9);
            }
            if (showGraph) {
                if (!entries.isEmpty()) x += sdp(9);
                float gh = Math.min(sdp(18), h - sdp(6));
                float gy = mid - gh / 2f;
                drawGraph(c, x, gy, sdp(72), gh, textAlpha);
            }
        }
    }

    private void drawGraph(Canvas c, float x, float y, float w, float h, int textAlpha) {
        // Subtle graph background well
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(Math.round(textAlpha * 0.22f), 255, 255, 255));
        c.drawRoundRect(x, y, x + w, y + h, sdp(4), sdp(4), paint);

        if (histCount < 2) return;
        float maxScale = 65f;
        for (int i = 0; i < histCount; i++) {
            if (fpsHistory[i] > maxScale) maxScale = fpsHistory[i];
        }
        float latest = fpsHistory[histCount - 1];
        int lineColor = latest >= 50f ? Color.rgb(112, 240, 148)
                : (latest >= 30f ? Color.rgb(255, 206, 92) : Color.rgb(255, 92, 92));

        graphPath.reset();
        graphFillPath.reset();
        float step = w / (float) (GRAPH_SAMPLES - 1);
        float startX = x + (GRAPH_SAMPLES - histCount) * step;
        for (int i = 0; i < histCount; i++) {
            float px = startX + i * step;
            float norm = Math.max(0f, Math.min(1f, fpsHistory[i] / maxScale));
            float py = y + h - Math.max(sdp(1.5f), norm * (h - sdp(3)));
            if (i == 0) {
                graphPath.moveTo(px, py);
                graphFillPath.moveTo(px, y + h);
                graphFillPath.lineTo(px, py);
            } else {
                graphPath.lineTo(px, py);
                graphFillPath.lineTo(px, py);
            }
            if (i == histCount - 1) {
                graphFillPath.lineTo(px, y + h);
                graphFillPath.close();
            }
        }
        graphFill.setColor(withAlpha(lineColor, Math.round(textAlpha * 0.26f)));
        c.drawPath(graphFillPath, graphFill);
        graphStroke.setColor(withAlpha(lineColor, textAlpha));
        graphStroke.setStrokeWidth(Math.max(1.2f, sdp(1.4f)));
        c.drawPath(graphPath, graphStroke);
    }

    private static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    /** Process CPU as % of total device capacity, from /proc/self/stat. */
    private void updateCpu(long now) {
        long ticks = -1;
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/self/stat"))) {
            String line = r.readLine();
            if (line != null) {
                int close = line.lastIndexOf(')');
                if (close >= 0) {
                    String[] f = line.substring(close + 2).split(" ");
                    if (f.length > 12) ticks = Long.parseLong(f[11]) + Long.parseLong(f[12]);
                }
            }
        } catch (Throwable ignored) { }
        if (ticks >= 0 && lastCpuTicks >= 0 && lastPollMs > 0 && now > lastPollMs) {
            int cores = Math.max(1, Runtime.getRuntime().availableProcessors());
            double pct = (ticks - lastCpuTicks) * 1000.0 / ((now - lastPollMs) * cores);
            cpuPct = (int) Math.max(0, Math.min(100, Math.round(pct)));
        }
        if (ticks >= 0) lastCpuTicks = ticks;
    }

    private void readBattery() {
        try {
            Intent i = getContext().registerReceiver(null,
                    new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (i != null) {
                int t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
                if (t > 0) battTemp = t / 10f;
                int lvl = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                if (lvl >= 0 && sc > 0) battPct = Math.round((lvl * 100f) / sc);
            }
        } catch (Throwable ignored) { }
    }

    private float readCpuTemp() {
        if (!cpuTempProbed) {
            cpuTempProbed = true;
            try {
                File dir = new File("/sys/class/thermal");
                File[] zones = dir.listFiles();
                if (zones != null) {
                    String fallback = null;
                    for (File z : zones) {
                        if (!z.getName().startsWith("thermal_zone")) continue;
                        String type = readSmall(new File(z, "type").getAbsolutePath());
                        String tempP = new File(z, "temp").getAbsolutePath();
                        float v = parseTemp(readSmall(tempP));
                        if (v < 15f || v > 115f) continue;
                        String tl = type != null ? type.toLowerCase(Locale.US) : "";
                        if (tl.contains("cpu") || tl.contains("mtktscpu") || tl.contains("soc")
                                || tl.contains("big") || tl.contains("ap_therm") || tl.contains("tsens")) {
                            cpuTempPath = tempP;
                            break;
                        }
                        if (fallback == null) fallback = tempP;
                    }
                    if (cpuTempPath == null) cpuTempPath = fallback;
                }
            } catch (Throwable ignored) { }
        }
        return cpuTempPath != null ? parseTemp(readSmall(cpuTempPath)) : -1f;
    }

    private static float parseTemp(String s) {
        if (s == null) return -1f;
        try {
            float v = Float.parseFloat(s.trim());
            if (v > 1000f) v /= 1000f;
            else if (v > 200f) v /= 10f;
            return (v >= 10f && v <= 120f) ? v : -1f;
        } catch (Throwable ignored) { return -1f; }
    }

    private int readRamMb() {
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/self/status"))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("VmRSS:")) {
                    String[] parts = line.trim().split("\\s+");
                    if (parts.length >= 2) {
                        long kb = Long.parseLong(parts[1]);
                        return (int) (kb / 1024L);
                    }
                }
            }
        } catch (Throwable ignored) { }
        return -1;
    }

    /** Fallback only: KGSL/devfreq sysfs (blocked on test device, native sampler is primary). */
    private int readGpuSysfs() {
        if (!gpuProbed) {
            gpuProbed = true;
            String[] candidates = {
                "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage",
                "/sys/class/kgsl/kgsl-3d0/devfreq/gpu_load",
                "/sys/class/kgsl/kgsl-3d0/gpu_load",
            };
            for (String p : candidates) {
                if (parsePct(readSmall(p)) >= 0) { gpuPath = p; break; }
            }
            if (gpuPath == null) {
                try {
                    File[] devfreq = new File("/sys/class/devfreq").listFiles();
                    if (devfreq != null) {
                        for (File f : devfreq) {
                            String n = f.getName().toLowerCase(Locale.US);
                            if (n.contains("gpu") || n.contains("kgsl") || n.contains("3d")) {
                                String p = new File(f, "load").getAbsolutePath();
                                if (parsePct(readSmall(p)) >= 0) { gpuPath = p; break; }
                            }
                        }
                    }
                } catch (Throwable ignored) { }
            }
        }
        return gpuPath != null ? parsePct(readSmall(gpuPath)) : -1;
    }

    private static int parsePct(String s) {
        if (s == null) return -1;
        try {
            int v = Integer.parseInt(s.trim().split("[\\s@%]")[0]);
            return (v >= 0 && v <= 100) ? v : -1;
        } catch (Throwable ignored) { return -1; }
    }

    private static String readSmall(String path) {
        try (BufferedReader r = new BufferedReader(new FileReader(path))) {
            return r.readLine();
        } catch (Throwable ignored) { return null; }
    }
}
