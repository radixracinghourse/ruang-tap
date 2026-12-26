package top.niunaijun.blackboxa.autotap;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/** Settings screen for the auto tap. */
public class AutoTapActivity extends Activity {
    private LinearLayout box;
    private Switch enabled, record;
    private EditText target, words, interval, delay, cooldown;
    private TextView access;
    private static final java.util.regex.Pattern NOISE = java.util.regex.Pattern.compile(
            "Finsky|PlayCommon|DeviceDoctorHandler|ashmem|setHiddenApiExemptions|avc: +(denied|granted)|Access denied finding property|WindowOnBackDispatcher|perfctl|FPSGO"
                    + "|\\bat (bvrm|bvxq|scq|java\\.lang\\.Thread|java\\.util\\.concurrent|android\\.os\\.(Looper|Handler)|com\\.android\\.internal\\.os)");
    // Time, process number, addresses and counters: the parts that differ between repeats.
    private static final java.util.regex.Pattern VARIABLE = java.util.regex.Pattern.compile(
            "^\\d\\d-\\d\\d [\\d:.]+|@[0-9a-f]+|\\d+");

    private static final String[] NEEDED = {
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.CAMERA, Manifest.permission.READ_PHONE_STATE, Manifest.permission.CALL_PHONE};

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle("Auto Tap");
        TapConfig c = TapConfig.load(getFilesDir());
        int pad = dp(20);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad, pad, pad * 2);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(box);
        setContentView(scroll);

        access = new TextView(this);
        box.addView(access);
        button("1. Beri izin dasar", new View.OnClickListener() { @Override public void onClick(View v) {
            if (Build.VERSION.SDK_INT >= 23) requestPermissions(NEEDED, 1);
        } });
        button("2. Buka izin aplikasi (Lokasi > Sepanjang waktu)", new View.OnClickListener() { @Override public void onClick(View v) {
            open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        } });
        button("3. Tampil di atas aplikasi lain", new View.OnClickListener() { @Override public void onClick(View v) {
            if (Build.VERSION.SDK_INT >= 23) open(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
        } });
        button("4. Matikan batasan baterai", new View.OnClickListener() { @Override public void onClick(View v) {
            if (Build.VERSION.SDK_INT >= 23) open(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } });

        enabled = toggle("Auto tap aktif", c.enabled);
        words = field("Teks tombol, satu per baris. Harus sama persis; awali dengan * kalau cukup mengandung teks itu.", c.words,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        words.setMinLines(4);
        target = field("Nama paket mengandung", c.target, InputType.TYPE_CLASS_TEXT);
        interval = field("Cek layar setiap (ms)", String.valueOf(c.intervalMs), InputType.TYPE_CLASS_NUMBER);
        delay = field("Tunggu sebelum tap (ms)", String.valueOf(c.delayMs), InputType.TYPE_CLASS_NUMBER);
        cooldown = field("Jeda setelah tap (ms)", String.valueOf(c.cooldownMs), InputType.TYPE_CLASS_NUMBER);
        record = toggle("Rekam layar dan log Maxride", c.record);

        button("Simpan", new View.OnClickListener() { @Override public void onClick(View v) { save(); } });
        button("Lihat rekaman teks", new View.OnClickListener() { @Override public void onClick(View v) { showRecording(); } });
        button("Hapus rekaman", new View.OnClickListener() { @Override public void onClick(View v) {
            File f = TapConfig.recordFile(getFilesDir());
            toast(!f.exists() || f.delete() ? "Rekaman dihapus" : "Gagal menghapus");
        } });
        button("Salin log error", new View.OnClickListener() { @Override public void onClick(View v) { copyLog(); } });
    }

    @Override protected void onResume() {
        super.onResume();
        showAccess();
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        showAccess();
    }

    private void open(Intent i) {
        try { startActivity(i); } catch (Exception e) { toast("Tidak bisa membuka setelan ini"); }
    }

    private boolean has(String permission) {
        return checkPermission(permission, android.os.Process.myPid(), android.os.Process.myUid()) == PackageManager.PERMISSION_GRANTED;
    }

    private void showAccess() {
        StringBuilder b = new StringBuilder("Izin Ruang Tap (dipakai juga oleh aplikasi di dalamnya)\n");
        line(b, "Lokasi akurat", has(Manifest.permission.ACCESS_FINE_LOCATION));
        line(b, "Lokasi sepanjang waktu", Build.VERSION.SDK_INT < 29 || has("android.permission.ACCESS_BACKGROUND_LOCATION"));
        line(b, "Kamera", has(Manifest.permission.CAMERA));
        line(b, "Telepon", has(Manifest.permission.READ_PHONE_STATE));
        line(b, "Notifikasi", Build.VERSION.SDK_INT < 24
                || ((android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE)).areNotificationsEnabled());
        line(b, "Tampil di atas aplikasi lain", Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this));
        line(b, "Bebas batasan baterai", Build.VERSION.SDK_INT < 23
                || ((PowerManager) getSystemService(POWER_SERVICE)).isIgnoringBatteryOptimizations(getPackageName()));
        access.setText(b.toString());
    }

    private static void line(StringBuilder b, String name, boolean ok) {
        b.append(ok ? "\u2705 " : "\u274C ").append(name).append('\n');
    }

    private void copyLog() {
        toast("Mengambil log...");
        new Thread(new Runnable() { @Override public void run() {
            final java.util.ArrayList<String> lines = new java.util.ArrayList<>();
            String problem = null;
            try {
                File pid = TapConfig.pidFile(getFilesDir());
                String id = pid.exists() ? TapConfig.readText(pid).trim() : "";
                if (id.matches("\\d+") && Build.VERSION.SDK_INT >= 24) {
                    lines.add("=== aplikasi target ===");
                    lines.addAll(readLog(260, "--pid=" + id, "*:V"));
                }
                lines.add("=== lainnya ===");
                lines.addAll(readLog(120, "-t", "6000", "*:E"));
            } catch (Exception e) { problem = e.toString(); }
            final String error = problem;
            runOnUiThread(new Runnable() { @Override public void run() {
                if (error != null || lines.isEmpty()) { toast(error != null ? error : "Log kosong"); return; }
                StringBuilder b = new StringBuilder();
                for (String s : lines) b.append(s).append('\n');
                ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("log", b.toString()));
                toast("Log disalin (" + lines.size() + " baris)");
            } });
        } }).start();
    }

    /** Newest unique lines, with numbers and tokens that could identify someone hidden. */
    private static java.util.List<String> readLog(int max, String... options) throws java.io.IOException {
        java.util.List<String> command = new java.util.ArrayList<>(java.util.Arrays.asList("logcat", "-d", "-v", "time"));
        command.addAll(java.util.Arrays.asList(options));
        Process p = new ProcessBuilder(command).redirectErrorStream(true).start();
        java.util.ArrayDeque<String> keep = new java.util.ArrayDeque<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream(), "UTF-8"))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (NOISE.matcher(line).find() || !seen.add(VARIABLE.matcher(line).replaceAll("#"))) continue;
                keep.add(hidePrivate(line.length() > 300 ? line.substring(0, 300) : line));
                if (keep.size() > max) keep.removeFirst();
            }
        }
        return new java.util.ArrayList<>(keep);
    }

    static String hidePrivate(String line) {
        return line.replaceAll("[\\w.+-]+@[\\w-]+\\.[\\w.]+", "<email>")
                .replaceAll("-?\\d{1,3}\\.\\d{4,}", "<koordinat>")
                .replaceAll("\\+?\\d{9,}", "<nomor>")
                .replaceAll("[A-Za-z0-9_\\-]{32,}", "<token>");
    }

    private void save() {
        TapConfig c = new TapConfig();
        c.enabled = enabled.isChecked();
        c.record = record.isChecked();
        c.target = target.getText().toString().trim();
        c.words = words.getText().toString();
        c.intervalMs = TapConfig.clamp(number(interval, 300), 100, 5000);
        c.delayMs = TapConfig.clamp(number(delay, 0), 0, 10000);
        c.cooldownMs = TapConfig.clamp(number(cooldown, 3000), 500, 60000);
        if (c.enabled && c.wordList().isEmpty()) { toast("Isi dulu teks tombolnya"); return; }
        try { c.save(getFilesDir()); toast("Tersimpan"); }
        catch (Exception e) { toast("Gagal menyimpan: " + e.getMessage()); }
    }

    private void showRecording() {
        File f = TapConfig.recordFile(getFilesDir());
        String text;
        try { text = f.exists() ? TapConfig.readText(f) : ""; } catch (Exception e) { text = ""; }
        if (text.isEmpty()) { toast("Belum ada rekaman"); return; }
        final String copy = text;
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextIsSelectable(true);
        view.setPadding(dp(20), dp(12), dp(20), dp(12));
        ScrollView s = new ScrollView(this);
        s.addView(view);
        new AlertDialog.Builder(this).setTitle("Teks di layar").setView(s)
                .setPositiveButton("Tutup", null)
                .setNeutralButton("Salin", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("layar", copy));
                        toast("Disalin");
                    }
                }).show();
    }

    private static int number(EditText e, int def) {
        try { return Integer.parseInt(e.getText().toString().trim()); } catch (NumberFormatException x) { return def; }
    }

    private Switch toggle(String label, boolean on) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(16);
        s.setChecked(on);
        s.setPadding(0, dp(12), 0, dp(12));
        box.addView(s);
        return s;
    }

    private EditText field(String label, String value, int type) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setPadding(0, dp(12), 0, 0);
        box.addView(t);
        EditText e = new EditText(this);
        e.setInputType(type);
        e.setText(value);
        box.addView(e);
        return e;
    }

    private void button(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(l);
        box.addView(b);
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
