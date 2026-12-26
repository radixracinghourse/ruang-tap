package top.niunaijun.blackboxa.autotap;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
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

        enabled = toggle("Auto tap aktif", c.enabled);
        words = field("Teks tombol, satu per baris. Harus sama persis; awali dengan * kalau cukup mengandung teks itu.", c.words,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        words.setMinLines(4);
        target = field("Nama paket mengandung", c.target, InputType.TYPE_CLASS_TEXT);
        interval = field("Cek layar setiap (ms)", String.valueOf(c.intervalMs), InputType.TYPE_CLASS_NUMBER);
        delay = field("Tunggu sebelum tap (ms)", String.valueOf(c.delayMs), InputType.TYPE_CLASS_NUMBER);
        cooldown = field("Jeda setelah tap (ms)", String.valueOf(c.cooldownMs), InputType.TYPE_CLASS_NUMBER);
        record = toggle("Rekam teks layar (untuk mencari nama tombol)", c.record);

        button("Simpan", new View.OnClickListener() { @Override public void onClick(View v) { save(); } });
        button("Lihat rekaman teks", new View.OnClickListener() { @Override public void onClick(View v) { showRecording(); } });
        button("Hapus rekaman", new View.OnClickListener() { @Override public void onClick(View v) {
            File f = TapConfig.recordFile(getFilesDir());
            toast(!f.exists() || f.delete() ? "Rekaman dihapus" : "Gagal menghapus");
        } });
        button("Salin log error", new View.OnClickListener() { @Override public void onClick(View v) { copyLog(); } });
    }

    private void copyLog() {
        toast("Mengambil log...");
        new Thread(new Runnable() { @Override public void run() {
            final java.util.ArrayDeque<String> lines = new java.util.ArrayDeque<>();
            String problem = null;
            try {
                Process p = new ProcessBuilder("logcat", "-d", "-v", "time", "-t", "6000", "*:W").redirectErrorStream(true).start();
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream(), "UTF-8"));
                String line;
                while ((line = r.readLine()) != null) {
                    if (line.contains(" E/") || line.contains(" F/") || line.contains("GmsCore")
                            || line.contains("GooglePlayServices") || line.contains("AutoTap")) {
                        lines.add(line.length() > 300 ? line.substring(0, 300) : line);
                        if (lines.size() > 250) lines.removeFirst();
                    }
                }
                r.close();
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
