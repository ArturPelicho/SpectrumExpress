package pt.arturpelicho.spectrumexpress;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final int REQ_PERM = 10, REQ_SAVE = 11;
    private Page[] pages;
    private int current = -1;
    private boolean started;
    private FrameLayout content;
    private String pendingText;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        pages = new Page[]{new WifiPage(this), new BluetoothPage(this), new CellPage(this),
                new VibrationPage(this), new SdrPage(this), new InfoPage(this)};
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);
        LinearLayout tabs = Ui.chips(this, new String[]{"Wi-Fi", "Bluetooth", "Móvel", "Vibração", "SDR USB", "Info"}, 0, this::open);
        // Os seis separadores cabem sempre no ecrã.
        for (int i = 0; i < tabs.getChildCount(); i++) {
            TextView t = (TextView) tabs.getChildAt(i);
            t.setTextSize(12.5f);
            t.setSingleLine(true);
            t.setPadding(0, 0, 0, 0);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.dp(this, 46), i == 5 ? 0.75f : i == 0 ? 0.8f : 1.1f);
            p.setMargins(Ui.dp(this, 2), Ui.dp(this, 3), Ui.dp(this, 2), Ui.dp(this, 3));
            t.setLayoutParams(p);
        }
        root.addView(tabs);
        content = new FrameLayout(this);
        root.addView(content, Ui.weight(1));
        setContentView(root);
        open(0);
    }

    private void open(int i) {
        if (i == current) return;
        if (current >= 0 && started) pages[current].onHide();
        current = i;
        content.removeAllViews();
        content.addView(pages[i].view(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (started) pages[i].onShow();
        ask(pages[i].permissions());
    }

    boolean has(String p) { return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    void ask(String... perms) {
        List<String> need = new ArrayList<>();
        for (String p : perms) if (!has(p)) need.add(p);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), REQ_PERM);
    }

    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) {
        super.onRequestPermissionsResult(r, p, g);
        if (r == REQ_PERM && started && current >= 0) {
            pages[current].onHide();
            pages[current].onShow();
        }
    }

    @Override protected void onStart() {
        super.onStart();
        started = true;
        pages[current].onShow();
    }

    @Override protected void onStop() {
        super.onStop();
        pages[current].onHide();
        for (Page p : pages) p.onStop();
        started = false;
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    void saveCsv(String name, String text) {
        pendingText = text;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("text/csv");
        i.putExtra(Intent.EXTRA_TITLE, name);
        try { startActivityForResult(i, REQ_SAVE); }
        catch (Exception e) { toast("Não há app para guardar ficheiros."); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_SAVE) {
            Uri u = data == null ? null : data.getData();
            if (res != RESULT_OK || u == null || pendingText == null) return;
            try (OutputStream o = getContentResolver().openOutputStream(u)) {
                o.write(pendingText.getBytes(StandardCharsets.UTF_8));
                toast("Guardado.");
            } catch (Exception e) { toast("Falhou ao guardar: " + e.getMessage()); }
            pendingText = null;
        } else for (Page p : pages) p.onResult(req, res, data);
    }
}
