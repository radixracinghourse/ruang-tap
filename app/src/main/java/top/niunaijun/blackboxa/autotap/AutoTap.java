package top.niunaijun.blackboxa.autotap;

import android.app.Application;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;
import android.webkit.WebView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Runs inside the target app's own process: looks for a button by its text in
 * the app's windows and taps it. It only sees this app, and only while the app
 * is on screen.
 */
public final class AutoTap {
    static final String TAG = "AutoTap";
    private static final int MAX_NODES = 3000;
    private static final int MAX_RECORDED = 600;
    private static AutoTap instance;

    private static final class Hit {
        final View root; final float x, y; final String text; final View clickable;
        Hit(View root, float x, float y, String text, View clickable) {
            this.root = root; this.x = x; this.y = y; this.text = text; this.clickable = clickable;
        }
    }

    private final Application app;
    private final File hostFiles;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<String> recorded = new LinkedHashSet<>();
    private final SimpleDateFormat clock = new SimpleDateFormat("HH:mm:ss", Locale.ROOT);
    private TapConfig config;
    private List<String> words = new ArrayList<>();
    private long configStamp = -1;
    private long foundAt = 0, lastTap = 0;
    private int budget;

    private AutoTap(Application app, File hostFiles) { this.app = app; this.hostFiles = hostFiles; }

    /** Before the app builds its network client. */
    public static void prepare(String packageName, File hostFiles) {
        try {
            TapConfig c = TapConfig.load(hostFiles);
            if (!c.record || !c.matchesPackage(packageName)) return;
            NetWatch.install();
            try (FileOutputStream out = new FileOutputStream(TapConfig.pidFile(hostFiles))) {
                out.write(String.valueOf(android.os.Process.myPid()).getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable t) {
            Log.w(TAG, "prepare failed", t);
        }
    }

    public static synchronized void start(Application app, File hostFiles) {
        if (instance != null || app == null || hostFiles == null) return;
        if (!TapConfig.load(hostFiles).matchesPackage(app.getPackageName())) return;
        instance = new AutoTap(app, hostFiles);
        instance.main.post(instance.loop);
        Log.i(TAG, "attached to " + app.getPackageName());
    }

    private final Runnable loop = new Runnable() {
        @Override public void run() {
            int next = 1000;
            try {
                reloadConfig();
                if (config.enabled || config.record) { next = config.intervalMs; tick(); }
            } catch (Throwable t) {
                Log.w(TAG, "tick failed", t); // never take the target app down
            }
            main.postDelayed(this, next);
        }
    };

    private void reloadConfig() {
        long stamp = TapConfig.file(hostFiles).lastModified();
        if (config != null && stamp == configStamp) return;
        configStamp = stamp;
        config = TapConfig.load(hostFiles);
        words = config.wordList();
        if (!config.record) recorded.clear();
    }

    private void tick() {
        long now = SystemClock.uptimeMillis();
        List<View> roots = windowRoots();
        int before = recorded.size();
        Hit hit = null;
        budget = MAX_NODES;
        for (int i = roots.size() - 1; i >= 0; i--) { // newest window first
            View root = roots.get(i);
            if (root == null || !root.isShown() || root.getWindowVisibility() != View.VISIBLE) continue;
            Hit h = scan(root, root);
            if (hit == null) hit = h;
        }
        if (config.record && recorded.size() != before) saveRecording();
        if (!config.enabled || hit == null) { foundAt = 0; return; }
        if (foundAt == 0) foundAt = now;
        if (now - foundAt < config.delayMs || now - lastTap < config.cooldownMs) return;
        lastTap = now;
        foundAt = 0;
        tap(hit);
    }

    @SuppressWarnings("unchecked")
    private static List<View> windowRoots() {
        try {
            Class<?> c = Class.forName("android.view.WindowManagerGlobal");
            Object g = c.getMethod("getInstance").invoke(null);
            java.lang.reflect.Field f = c.getDeclaredField("mViews");
            f.setAccessible(true);
            return new ArrayList<>((List<View>) f.get(g));
        } catch (Throwable t) {
            Log.w(TAG, "cannot list windows: " + t);
            return new ArrayList<>();
        }
    }

    /** State of form fields and buttons, without what was typed. */
    private void noteState(View v) {
        if (!config.record || !(v instanceof TextView)) return;
        TextView t = (TextView) v;
        String s = null;
        if (v instanceof android.widget.EditText) {
            s = "[isian] " + (t.getText().length() == 0 ? "KOSONG, tulisan yang terlihat hanya contoh" : "terisi " + t.getText().length() + " huruf");
        } else if (v.isClickable() && t.getText().length() > 0 && t.getText().length() < 40) {
            s = "[tombol] " + t.getText() + ": " + (v.isEnabled() ? "aktif" : "NONAKTIF")
                    + (v.hasOnClickListeners() ? "" : ", TANPA aksi") + (v.isPressed() ? ", sedang ditekan" : "");
        }
        if (s != null && states.add(s)) Log.i(TAG, s);
    }

    private final Set<String> states = new LinkedHashSet<>();

    private Hit scan(View root, View v) {
        if (budget-- <= 0 || v.getVisibility() != View.VISIBLE || v.getAlpha() < 0.05f) return null;
        Hit hit = null;
        CharSequence text = v instanceof TextView ? ((TextView) v).getText() : null;
        CharSequence desc = v.getContentDescription();
        note(v instanceof android.widget.EditText ? null : text); note(desc);
        noteState(v);
        if (v.isEnabled() && (TapConfig.matches(text, words) || TapConfig.matches(desc, words))) {
            Rect r = new Rect();
            if (v.getGlobalVisibleRect(r) && r.width() > 2 && r.height() > 2) {
                String label = String.valueOf(text != null && text.length() > 0 ? text : desc);
                hit = new Hit(root, r.exactCenterX(), r.exactCenterY(), label, clickableParent(v));
            }
        }
        if (v instanceof WebView) {
            note("[WebView: teks di dalamnya tidak terbaca]");
        } else if (!(v instanceof TextView)) {
            Hit h = scanVirtual(root, v);
            if (hit == null) hit = h;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = g.getChildCount() - 1; i >= 0; i--) {
                Hit h = scan(root, g.getChildAt(i));
                if (hit == null) hit = h;
            }
        }
        return hit;
    }

    private static View clickableParent(View v) {
        View cur = v;
        for (int i = 0; i < 5 && cur != null; i++) {
            if (cur.isClickable()) return cur.isEnabled() ? cur : null;
            cur = cur.getParent() instanceof View ? (View) cur.getParent() : null;
        }
        return null;
    }

    // ---- Jetpack Compose and other self-drawn screens -------------------

    private static Method childIdMethod;

    private Hit scanVirtual(View root, View host) {
        String name = host.getClass().getName();
        if (name.contains("FlutterView") || name.contains("FlutterSurfaceView")) {
            note("[Flutter: teks tidak terbaca dengan cara ini]");
            return null;
        }
        AccessibilityNodeProvider p;
        try { p = host.getAccessibilityNodeProvider(); } catch (Throwable t) { return null; }
        if (p == null) return null;
        return scanNode(root, p, AccessibilityNodeProvider.HOST_VIEW_ID, 0);
    }

    private Hit scanNode(View root, AccessibilityNodeProvider p, int id, int depth) {
        if (budget-- <= 0 || depth > 60) return null;
        AccessibilityNodeInfo n;
        try { n = p.createAccessibilityNodeInfo(id); } catch (Throwable t) { return null; }
        if (n == null) return null;
        Hit hit = null;
        CharSequence text = n.getText(), desc = n.getContentDescription();
        note(text); note(desc);
        if (n.isEnabled() && (TapConfig.matches(text, words) || TapConfig.matches(desc, words))) {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            if (r.width() > 2 && r.height() > 2) {
                int[] at = new int[2];
                root.getLocationOnScreen(at);
                hit = new Hit(root, r.exactCenterX() - at[0], r.exactCenterY() - at[1],
                        String.valueOf(text != null && text.length() > 0 ? text : desc), null);
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            int child = childId(n, i);
            if (child == AccessibilityNodeProvider.HOST_VIEW_ID || child == id) continue;
            Hit h = scanNode(root, p, child, depth + 1);
            if (hit == null) hit = h;
        }
        return hit;
    }

    private static int childId(AccessibilityNodeInfo n, int i) {
        try {
            if (childIdMethod == null) {
                childIdMethod = AccessibilityNodeInfo.class.getDeclaredMethod("getChildId", int.class);
                childIdMethod.setAccessible(true);
            }
            return (int) (((Long) childIdMethod.invoke(n, i)) >> 32);
        } catch (Throwable t) {
            return AccessibilityNodeProvider.HOST_VIEW_ID;
        }
    }

    // ---- Tapping ---------------------------------------------------------

    private void tap(final Hit hit) {
        logFieldsAtTap(hit.root, hit.text);
        boolean done = false;
        try { done = hit.clickable != null && hit.clickable.performClick(); }
        catch (Throwable t) { Log.w(TAG, "performClick failed", t); }
        if (!done) touch(hit);
        Log.i(TAG, "tapped: " + hit.text);
        try { Toast.makeText(app, "Auto tap: " + hit.text, Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) { }
    }

    /** Panjang isi setiap kolom tepat saat tombol ditekan. Tidak di-dedup, supaya tidak tertinggal. */
    private void logFieldsAtTap(View root, String label) {
        if (!config.record) return;
        StringBuilder sb = new StringBuilder("[saat tap] \"").append(label).append("\"");
        int[] count = {0};
        collectFields(root, sb, count, 0);
        if (count[0] == 0) sb.append(" | tidak ada kolom isian terlihat");
        Log.i(TAG, sb.toString());
    }

    private static void collectFields(View v, StringBuilder sb, int[] count, int depth) {
        if (v == null || depth > 60 || count[0] > 40 || v.getVisibility() != View.VISIBLE) return;
        if (v instanceof android.widget.EditText) {
            CharSequence t = ((android.widget.EditText) v).getText();
            sb.append(" | isian ").append(count[0] + 1).append(": ")
                    .append(t == null || t.length() == 0 ? "KOSONG" : "terisi " + t.length() + " huruf");
            count[0]++;
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectFields(g.getChildAt(i), sb, count, depth + 1);
        }
    }

    private void touch(final Hit hit) {
        final long down = SystemClock.uptimeMillis();
        send(hit, down, MotionEvent.ACTION_DOWN);
        main.postDelayed(new Runnable() {
            @Override public void run() { send(hit, down, MotionEvent.ACTION_UP); }
        }, 60);
    }

    private static void send(Hit hit, long down, int action) {
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, hit.x, hit.y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try { hit.root.dispatchTouchEvent(e); }
        catch (Throwable t) { Log.w(TAG, "touch failed", t); }
        finally { e.recycle(); }
    }

    // ---- Recording what the screen says, to pick the right button text ---

    private void note(CharSequence s) {
        if (!config.record || s == null || recorded.size() >= MAX_RECORDED) return;
        String t = s.toString().replaceAll("\\s+", " ").trim();
        if (!t.isEmpty() && t.length() <= 120) recorded.add(t);
    }

    private void saveRecording() {
        StringBuilder b = new StringBuilder(app.getPackageName()).append("  ").append(clock.format(new Date())).append('\n');
        for (String s : recorded) b.append(s).append('\n');
        try (FileOutputStream out = new FileOutputStream(TapConfig.recordFile(hostFiles))) {
            out.write(b.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            Log.w(TAG, "cannot save recording: " + e);
        }
    }
}
