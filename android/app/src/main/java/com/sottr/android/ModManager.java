package com.sottr.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.util.Log;

import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry;
import org.apache.commons.compress.archivers.sevenz.SevenZFile;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Unreal Engine .pak Mod Manager for The Killing Antidote.
 *
 * Uses zero-copy external storage at /storage/emulated/0/TheKillingAntidote/Mods/
 * (mapped directly to C:\Game\TheKillingAntidote\Content\Paks\~mods in k32_file.c).
 *
 * Features:
 * - Automatically detects .pak / .pak.disabled files dropped directly in Mods/
 * - Supports importing standalone .pak files or .zip / .7z / .rar archives
 * - Multi-variant picker (VariantOption) when an archive contains multiple
 *   outfit/color/body variant folders with .pak files
 * - Zero-copy in-place enable/disable via .pak <-> .pak.disabled renaming
 * - Load-order prefixing (01_, 02_, ...) and clean delete
 */
final class ModManager {
    private static final String TAG = "TKAModManager";
    static final String PREF_MOD_ORDER = "tka_mod_order_v1";
    private static final String DISABLED_SUFFIX = ".disabled";

    static final class ModEntry {
        final String id;        // base pak name without .disabled (e.g. "MyOutfit_P.pak")
        final String name;      // human-readable display name
        final boolean enabled;
        final int fileCount;    // 1 for .pak, or 3 if paired with .ucas/.utoc
        final long totalBytes;

        ModEntry(String id, String name, boolean enabled, int fileCount, long totalBytes) {
            this.id = id;
            this.name = name;
            this.enabled = enabled;
            this.fileCount = fileCount;
            this.totalBytes = totalBytes;
        }
    }

    static final class VariantOption {
        final String prefix;
        final String label;
        final int fileCount;

        VariantOption(String prefix, String label, int fileCount) {
            this.prefix = prefix;
            this.label = label;
            this.fileCount = fileCount;
        }
    }

    static final class ArchiveInspection {
        final File tempFile;
        final String displayName;
        final String kind; // "pak", "zip", "7z", "rar"
        final List<VariantOption> variants;

        ArchiveInspection(File tempFile, String displayName, String kind, List<VariantOption> variants) {
            this.tempFile = tempFile;
            this.displayName = displayName;
            this.kind = kind;
            this.variants = variants;
        }

        void cleanup() {
            if (tempFile != null && tempFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tempFile.delete();
            }
        }
    }

    /** Returns the user-accessible Mods/ directory (/storage/emulated/0/TheKillingAntidote/Mods). */
    static File modsRoot(Context ctx) {
        boolean extOk = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager();
        if (extOk) {
            File ext = new File(Environment.getExternalStorageDirectory(), "TheKillingAntidote/Mods");
            if (ext.exists() || ext.mkdirs()) return ext;
        }
        File fallback = new File(ctx.getFilesDir(), "mods");
        if (!fallback.exists()) fallback.mkdirs();
        return fallback;
    }

    private static boolean isPakFile(String name) {
        if (name == null) return false;
        String l = name.toLowerCase(Locale.ROOT);
        return l.endsWith(".pak") || l.endsWith(".pak" + DISABLED_SUFFIX);
    }

    private static boolean isCompanionFile(String name) {
        if (name == null) return false;
        String l = name.toLowerCase(Locale.ROOT);
        return l.endsWith(".ucas") || l.endsWith(".utoc")
                || l.endsWith(".ucas" + DISABLED_SUFFIX) || l.endsWith(".utoc" + DISABLED_SUFFIX);
    }

    private static boolean isUeModAsset(String name) {
        return isPakFile(name) || isCompanionFile(name);
    }

    private static String stripDisabled(String name) {
        if (name.toLowerCase(Locale.ROOT).endsWith(DISABLED_SUFFIX)) {
            return name.substring(0, name.length() - DISABLED_SUFFIX.length());
        }
        return name;
    }

    private static String stemOfPak(String pakName) {
        String clean = stripDisabled(pakName);
        if (clean.toLowerCase(Locale.ROOT).endsWith(".pak")) {
            return clean.substring(0, clean.length() - 4);
        }
        return clean;
    }

    private static String niceName(String pakId) {
        String s = stemOfPak(pakId);
        // Strip leading numeric load-order prefix like "01_"
        if (s.length() > 3 && Character.isDigit(s.charAt(0)) && Character.isDigit(s.charAt(1)) && s.charAt(2) == '_') {
            s = s.substring(3);
        }
        return s.replace('_', ' ');
    }

    /** Scans Mods/ directly (recognizes both app-imported and manually-dropped .pak files). */
    static List<ModEntry> list(Context ctx, SharedPreferences prefs) {
        File dir = modsRoot(ctx);
        File[] files = dir.listFiles();
        if (files == null || files.length == 0) return new ArrayList<>();

        Map<String, ModEntry> byId = new LinkedHashMap<>();
        // Sort alphabetically first for deterministic order
        Arrays.sort(files, Comparator.comparing(f -> f.getName().toLowerCase(Locale.ROOT)));

        for (File f : files) {
            if (!f.isFile()) continue;
            String fn = f.getName();
            if (!isPakFile(fn)) continue;
            boolean enabled = !fn.toLowerCase(Locale.ROOT).endsWith(DISABLED_SUFFIX);
            String id = stripDisabled(fn);
            String stem = stemOfPak(id);

            int count = 1;
            long bytes = f.length();
            for (String ext : new String[]{ ".ucas", ".utoc" }) {
                File c1 = new File(dir, stem + ext);
                File c2 = new File(dir, stem + ext + DISABLED_SUFFIX);
                if (c1.isFile()) { count++; bytes += c1.length(); }
                else if (c2.isFile()) { count++; bytes += c2.length(); }
            }
            byId.put(id, new ModEntry(id, niceName(id), enabled, count, bytes));
        }

        // Apply saved ordering if present
        String savedOrder = prefs != null ? prefs.getString(PREF_MOD_ORDER, "") : "";
        List<ModEntry> ordered = new ArrayList<>();
        if (savedOrder != null && !savedOrder.isEmpty()) {
            for (String id : savedOrder.split("\n")) {
                ModEntry e = byId.remove(id);
                if (e != null) ordered.add(e);
            }
        }
        ordered.addAll(byId.values());
        return ordered;
    }

    private static void saveOrder(SharedPreferences prefs, List<ModEntry> list) {
        if (prefs == null) return;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(list.get(i).id);
        }
        prefs.edit().putString(PREF_MOD_ORDER, sb.toString()).apply();
    }

    /** Zero-copy in-place enable/disable toggle (.pak <-> .pak.disabled). */
    static void setEnabled(Context ctx, SharedPreferences prefs, String id, boolean enable) {
        File dir = modsRoot(ctx);
        String stem = stemOfPak(id);
        String[] exts = { ".pak", ".ucas", ".utoc" };
        for (String ext : exts) {
            File active = new File(dir, stem + ext);
            File disabled = new File(dir, stem + ext + DISABLED_SUFFIX);
            if (enable && disabled.isFile()) {
                //noinspection ResultOfMethodCallIgnored
                disabled.renameTo(active);
            } else if (!enable && active.isFile()) {
                //noinspection ResultOfMethodCallIgnored
                active.renameTo(disabled);
            }
        }
    }

    /** Backward-compatible overload used by Launcher.java. */
    static void setEnabled(SharedPreferences prefs, String id, boolean enable) {
        File dir = new File(Environment.getExternalStorageDirectory(), "TheKillingAntidote/Mods");
        if (!dir.isDirectory()) return;
        String stem = stemOfPak(id);
        for (String ext : new String[]{ ".pak", ".ucas", ".utoc" }) {
            File active = new File(dir, stem + ext);
            File disabled = new File(dir, stem + ext + DISABLED_SUFFIX);
            if (enable && disabled.isFile()) disabled.renameTo(active);
            else if (!enable && active.isFile()) active.renameTo(disabled);
        }
    }

    static void move(Context ctx, SharedPreferences prefs, String id, int delta) {
        List<ModEntry> list = list(ctx, prefs);
        int idx = -1;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id.equals(id)) { idx = i; break; }
        }
        int target = idx + delta;
        if (idx < 0 || target < 0 || target >= list.size()) return;
        Collections.swap(list, idx, target);
        saveOrder(prefs, list);
    }

    static void remove(Context ctx, SharedPreferences prefs, String id) {
        File dir = modsRoot(ctx);
        String stem = stemOfPak(id);
        for (String ext : new String[]{ ".pak", ".ucas", ".utoc" }) {
            File a = new File(dir, stem + ext);
            File d = new File(dir, stem + ext + DISABLED_SUFFIX);
            if (a.isFile()) a.delete();
            if (d.isFile()) d.delete();
        }
        List<ModEntry> list = list(ctx, prefs);
        saveOrder(prefs, list);
    }

    static String homeBadgeText(Context ctx, SharedPreferences prefs) {
        List<ModEntry> list = list(ctx, prefs);
        int active = 0;
        for (ModEntry m : list) if (m.enabled) active++;
        if (list.isEmpty()) return "0 mods";
        return active + "/" + list.size() + " active";
    }

    static String summaryText(Context ctx, SharedPreferences prefs) {
        List<ModEntry> list = list(ctx, prefs);
        int active = 0;
        for (ModEntry m : list) if (m.enabled) active++;
        return active + " active / " + list.size() + " installed (.pak)";
    }

    static String diagSummary(Context ctx, SharedPreferences prefs) {
        File dir = modsRoot(ctx);
        List<ModEntry> list = list(ctx, prefs);
        int active = 0;
        for (ModEntry m : list) if (m.enabled) active++;
        return "dir=" + dir.getAbsolutePath() + " active=" + active + " total=" + list.size();
    }

    /** Returns the path to Mods/ for W64_MODSDIR so k32_file.c maps ~mods directly here. */
    static String getEnabledModDirsEnv(Context ctx, SharedPreferences prefs) {
        return modsRoot(ctx).getAbsolutePath();
    }

    /* ---------------- Archive & Direct .pak Inspection / Import ---------------- */

    private static String queryDisplayName(Context ctx, Uri uri) {
        try (Cursor c = ctx.getContentResolver().query(uri, new String[]{ OpenableColumns.DISPLAY_NAME }, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null && !n.trim().isEmpty()) return n.trim();
            }
        } catch (Exception ignored) { }
        String seg = uri.getLastPathSegment();
        return seg != null ? seg : "mod.pak";
    }

    private static String detectKind(String name, File f) {
        String l = name.toLowerCase(Locale.ROOT);
        if (l.endsWith(".pak")) return "pak";
        if (l.endsWith(".zip")) return "zip";
        if (l.endsWith(".7z")) return "7z";
        if (l.endsWith(".rar")) return "rar";
        byte[] hdr = new byte[8];
        try (FileInputStream fis = new FileInputStream(f)) {
            int n = fis.read(hdr);
            if (n >= 4 && hdr[0] == 'P' && hdr[1] == 'K') return "zip";
            if (n >= 6 && hdr[0] == 0x37 && hdr[1] == 0x7A && hdr[2] == (byte) 0xBC && hdr[3] == (byte) 0xAF) return "7z";
            if (n >= 4 && hdr[0] == 'R' && hdr[1] == 'a' && hdr[2] == 'r' && hdr[3] == '!') return "rar";
        } catch (Exception ignored) { }
        return "zip";
    }

    static ArchiveInspection inspectArchive(Context ctx, Uri uri) throws IOException {
        String name = queryDisplayName(ctx, uri);
        File tmp = File.createTempFile("tka_mod_", ".tmp", ctx.getCacheDir());
        try (InputStream is = ctx.getContentResolver().openInputStream(uri);
             OutputStream os = new FileOutputStream(tmp)) {
            if (is == null) throw new IOException("Cannot open selected file");
            byte[] buf = new byte[65536];
            int n;
            while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
        }
        String kind = detectKind(name, tmp);
        if ("pak".equals(kind)) {
            List<VariantOption> v = Collections.singletonList(new VariantOption("", name, 1));
            return new ArchiveInspection(tmp, name, "pak", v);
        }
        List<String> paths = listArchiveEntries(tmp, kind);
        List<VariantOption> variants = detectPakVariants(paths);
        return new ArchiveInspection(tmp, name, kind, variants);
    }

    private static List<String> listArchiveEntries(File file, String kind) throws IOException {
        List<String> out = new ArrayList<>();
        if ("zip".equals(kind)) {
            try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(file)))) {
                ZipEntry e;
                while ((e = zis.getNextEntry()) != null) {
                    if (!e.isDirectory()) out.add(e.getName().replace('\\', '/'));
                }
            }
        } else if ("7z".equals(kind)) {
            try (SevenZFile sz = SevenZFile.builder().setFile(file).get()) {
                SevenZArchiveEntry e;
                while ((e = sz.getNextEntry()) != null) {
                    if (!e.isDirectory()) out.add(e.getName().replace('\\', '/'));
                }
            }
        } else if ("rar".equals(kind)) {
            // Use bundled arcana / junrar via reflection if present
            listRarEntries(file, out);
        }
        return out;
    }

    private static void listRarEntries(File file, List<String> out) throws IOException {
        try {
            Class<?> arcClass = Class.forName("io.github.realburst.arcana.Arcana");
            Method m = arcClass.getMethod("list", File.class);
            Object res = m.invoke(null, file);
            if (res instanceof List<?>) {
                for (Object o : (List<?>) res) out.add(String.valueOf(o).replace('\\', '/'));
            }
        } catch (Throwable t) {
            throw new IOException("RAR inspection requires .zip/.7z/.pak format (" + t.getMessage() + ")");
        }
    }

    /** Groups .pak files by parent folder to offer a multi-variant picker when 2+ variant folders exist. */
    private static List<VariantOption> detectPakVariants(List<String> entries) {
        Map<String, Integer> folderCounts = new LinkedHashMap<>();
        for (String p : entries) {
            String clean = p.startsWith("/") ? p.substring(1) : p;
            String low = clean.toLowerCase(Locale.ROOT);
            if (!low.endsWith(".pak")) continue;
            int slash = clean.lastIndexOf('/');
            String parent = slash >= 0 ? clean.substring(0, slash + 1) : "";
            Integer cur = folderCounts.get(parent);
            folderCounts.put(parent, cur == null ? 1 : cur + 1);
        }
        List<VariantOption> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : folderCounts.entrySet()) {
            String pref = e.getKey();
            String label = pref.isEmpty() ? "Default (.pak)" : pref.substring(0, pref.length() - 1);
            out.add(new VariantOption(pref, label + " (" + e.getValue() + " pak)", e.getValue()));
        }
        return out;
    }

    static ModEntry importInspectedArchive(Context ctx, SharedPreferences prefs,
                                           ArchiveInspection insp, String chosenPrefix, String customName) throws IOException {
        File destDir = modsRoot(ctx);
        if (!destDir.exists()) destDir.mkdirs();

        String lastPakId = null;
        int extracted = 0;
        long bytes = 0;

        if ("pak".equals(insp.kind)) {
            String fname = sanitizeFilename(insp.displayName);
            if (!fname.toLowerCase(Locale.ROOT).endsWith(".pak")) fname = fname + ".pak";
            File out = new File(destDir, fname);
            copyFile(insp.tempFile, out);
            lastPakId = fname;
            extracted = 1;
            bytes = out.length();
        } else if ("zip".equals(insp.kind)) {
            try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(insp.tempFile)))) {
                ZipEntry e;
                byte[] buf = new byte[65536];
                while ((e = zis.getNextEntry()) != null) {
                    if (e.isDirectory()) continue;
                    String p = e.getName().replace('\\', '/');
                    if (p.startsWith("/")) p = p.substring(1);
                    if (chosenPrefix != null && !chosenPrefix.isEmpty() && !p.startsWith(chosenPrefix)) continue;
                    String base = baseName(p);
                    if (!isUeModAsset(base)) continue;
                    File out = new File(destDir, sanitizeFilename(base));
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        int n;
                        while ((n = zis.read(buf)) > 0) fos.write(buf, 0, n);
                    }
                    extracted++;
                    bytes += out.length();
                    if (isPakFile(base)) lastPakId = out.getName();
                }
            }
        } else if ("7z".equals(insp.kind)) {
            try (SevenZFile sz = SevenZFile.builder().setFile(insp.tempFile).get()) {
                SevenZArchiveEntry e;
                byte[] buf = new byte[65536];
                while ((e = sz.getNextEntry()) != null) {
                    if (e.isDirectory()) continue;
                    String p = e.getName().replace('\\', '/');
                    if (p.startsWith("/")) p = p.substring(1);
                    if (chosenPrefix != null && !chosenPrefix.isEmpty() && !p.startsWith(chosenPrefix)) continue;
                    String base = baseName(p);
                    if (!isUeModAsset(base)) continue;
                    File out = new File(destDir, sanitizeFilename(base));
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        int n;
                        while ((n = sz.read(buf)) > 0) fos.write(buf, 0, n);
                    }
                    extracted++;
                    bytes += out.length();
                    if (isPakFile(base)) lastPakId = out.getName();
                }
            }
        } else {
            throw new IOException("Unsupported archive format: " + insp.kind + " (use .pak, .zip, or .7z)");
        }

        if (extracted == 0 || lastPakId == null) {
            throw new IOException("No Unreal Engine .pak files found in archive");
        }
        String label = (customName != null && !customName.trim().isEmpty()) ? customName.trim() : niceName(lastPakId);
        return new ModEntry(lastPakId, label, true, extracted, bytes);
    }

    /** Imports .pak/.ucas/.utoc files from a picked folder directly into Mods/. */
    static ModEntry importFolder(Context ctx, SharedPreferences prefs, Uri treeUri) throws IOException {
        File destDir = modsRoot(ctx);
        if (!destDir.exists()) destDir.mkdirs();

        String docId = DocumentsContract.getTreeDocumentId(treeUri);
        int[] count = { 0 };
        long[] bytes = { 0 };
        String[] lastPak = { null };
        importDocTreeRec(ctx, treeUri, docId, destDir, count, bytes, lastPak, 0);
        if (count[0] == 0 || lastPak[0] == null) {
            throw new IOException("No .pak files found in selected folder");
        }
        return new ModEntry(lastPak[0], niceName(lastPak[0]), true, count[0], bytes[0]);
    }

    private static void importDocTreeRec(Context ctx, Uri treeUri, String parentDocId, File destDir,
                                         int[] count, long[] bytes, String[] lastPak, int depth) throws IOException {
        if (depth > 6) return;
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId);
        String[] cols = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };
        try (Cursor c = ctx.getContentResolver().query(children, cols, null, null, null)) {
            if (c == null) return;
            while (c.moveToNext()) {
                String id = c.getString(0);
                String name = c.getString(1);
                String mime = c.getString(2);
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    importDocTreeRec(ctx, treeUri, id, destDir, count, bytes, lastPak, depth + 1);
                } else if (isUeModAsset(name)) {
                    Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id);
                    File out = new File(destDir, sanitizeFilename(name));
                    try (InputStream is = ctx.getContentResolver().openInputStream(docUri);
                         OutputStream os = new FileOutputStream(out)) {
                        if (is == null) continue;
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
                    }
                    count[0]++;
                    bytes[0] += out.length();
                    if (isPakFile(name)) lastPak[0] = out.getName();
                }
            }
        }
    }

    private static String baseName(String p) {
        int s = p.lastIndexOf('/');
        return s >= 0 ? p.substring(s + 1) : p;
    }

    private static String sanitizeFilename(String name) {
        return name.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private static void copyFile(File src, File dst) throws IOException {
        try (InputStream is = new FileInputStream(src);
             OutputStream os = new FileOutputStream(dst)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
        }
    }
}
