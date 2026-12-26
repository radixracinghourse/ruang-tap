package top.niunaijun.blackboxa.autotap;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Settings shared between the host screen and the apps running inside, as one small JSON file. */
public final class TapConfig {
    public boolean enabled = false;
    public boolean record = false;
    public String target = "maxride";
    public String words = "Terima\nTerima Order\nTerima Pesanan\nAccept";
    public int intervalMs = 300;
    public int delayMs = 0;
    public int cooldownMs = 3000;

    static File file(File hostFiles) { return new File(hostFiles, "autotap.json"); }
    static File pidFile(File hostFiles) { return new File(hostFiles, "autotap_pid"); }
    static File recordFile(File hostFiles) { return new File(hostFiles, "autotap_layar.txt"); }

    static TapConfig load(File hostFiles) {
        TapConfig c = new TapConfig();
        File f = file(hostFiles);
        if (!f.exists()) return c;
        try {
            JSONObject o = new JSONObject(readText(f));
            c.enabled = o.optBoolean("enabled", c.enabled);
            c.record = o.optBoolean("record", c.record);
            c.target = o.optString("target", c.target);
            c.words = o.optString("words", c.words);
            c.intervalMs = clamp(o.optInt("intervalMs", c.intervalMs), 100, 5000);
            c.delayMs = clamp(o.optInt("delayMs", c.delayMs), 0, 10000);
            c.cooldownMs = clamp(o.optInt("cooldownMs", c.cooldownMs), 500, 60000);
        } catch (Exception e) {
            c.enabled = false; // unreadable settings must never tap
        }
        return c;
    }

    void save(File hostFiles) throws Exception {
        JSONObject o = new JSONObject();
        o.put("enabled", enabled);
        o.put("record", record);
        o.put("target", target);
        o.put("words", words);
        o.put("intervalMs", intervalMs);
        o.put("delayMs", delayMs);
        o.put("cooldownMs", cooldownMs);
        File tmp = new File(hostFiles, "autotap.json.tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(o.toString().getBytes(StandardCharsets.UTF_8));
        }
        if (!tmp.renameTo(file(hostFiles))) throw new IOException("rename failed");
    }

    /** An empty target matches nothing, so the tapper can never run in every app by accident. */
    boolean matchesPackage(String pkg) {
        String t = target.trim().toLowerCase(Locale.ROOT);
        return !t.isEmpty() && pkg != null && pkg.toLowerCase(Locale.ROOT).contains(t);
    }

    List<String> wordList() { return parseWords(words); }

    static List<String> parseWords(String raw) {
        List<String> out = new ArrayList<>();
        for (String line : raw.split("\n")) {
            String w = normalize(line);
            if (!w.isEmpty() && !w.equals("*")) out.add(w);
        }
        return out;
    }

    static String normalize(CharSequence s) {
        return s == null ? "" : s.toString().replaceAll("[\\s\\u00A0]+", " ").trim().toLowerCase(Locale.ROOT);
    }

    /** Whole text must match; a line starting with * matches anywhere in the text. */
    static boolean matches(CharSequence text, List<String> words) {
        String t = normalize(text);
        if (t.isEmpty()) return false;
        for (String w : words) {
            if (w.startsWith("*") ? t.contains(w.substring(1).trim()) : t.equals(w)) return true;
        }
        return false;
    }

    static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    static String readText(File f) throws IOException {
        try (FileInputStream in = new FileInputStream(f)) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toString("UTF-8");
        }
    }
}
