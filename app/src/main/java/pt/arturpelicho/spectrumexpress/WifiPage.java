package pt.arturpelicho.spectrumexpress;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.location.LocationManager;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import pt.arturpelicho.spectrumexpress.core.DeviceGuess;

final class WifiPage extends SourcePage {
    private static final double[][] BANDS = {{2400, 2485}, {5150, 5895}, {5925, 7125}};
    private final WifiManager wifi;
    private int band;
    private long lastAsk, lastResults;
    private boolean throttled;

    WifiPage(MainActivity a) {
        super(a);
        wifi = (WifiManager) a.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
    }

    @Override String pageName() { return "wifi"; }
    @Override String[] permissions() { return new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}; }
    @Override long expiryMs() { return 90000; }
    @Override boolean inBand(Source s) { return s.mhz >= BANDS[band][0] && s.mhz <= BANDS[band][1]; }

    @Override View controls() {
        LinearLayout r = Ui.row(act);
        r.addView(Ui.chips(act, new String[]{"2,4 GHz", "5 GHz", "6 GHz"}, 0, i -> {
            band = i; isolated = null; wf.clearSelection();
            wf.setAxis(BANDS[i][0], BANDS[i][1], "MHz");
            refresh(); pushRow();
        }));
        r.addView(Ui.button(act, "Pausa", v -> wf.togglePause()));
        r.addView(Ui.button(act, "Acelerar", v -> new android.app.AlertDialog.Builder(act)
                .setTitle("Pesquisas mais rápidas")
                .setMessage("O Android só deixa fazer cerca de 4 pesquisas Wi-Fi em cada 2 minutos.\n\nPara ter um waterfall mais rápido: Opções de programador → desliga «Limitação da procura de Wi-Fi» (Wi-Fi scan throttling).")
                .setPositiveButton("Abrir opções", (d, w) -> open(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                .setNegativeButton("Fechar", null).show()));
        return r;
    }

    private void open(String action) {
        try { act.startActivity(new Intent(action)); } catch (Exception e) { act.toast("Este menu não está disponível."); }
    }

    @Override void ready() {
        wf.setAxis(BANDS[0][0], BANDS[0][1], "MHz");
        wf.setRowHeight(9);
        wf.setRange(-100, -30, "dBm");
        wf.setNote("reconstruído das redes detetadas");
        wf.setOnPick(x -> {
            Source best = null;
            for (Source s : shown) if (Math.abs(s.mhz - x) <= s.widthMHz / 2 + 1 && (best == null || s.level > best.level)) best = s;
            if (best != null) detail(best);
        });
    }

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { read(); }
    };

    @Override void start() {
        act.registerReceiver(rx, new IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION));
        lastAsk = 0;
        read();
    }

    @Override void stop() { try { act.unregisterReceiver(rx); } catch (IllegalArgumentException ignored) { } }

    static boolean locationOn(Context c) {
        LocationManager m = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        try { return m != null && (m.isProviderEnabled(LocationManager.GPS_PROVIDER) || m.isProviderEnabled(LocationManager.NETWORK_PROVIDER)); }
        catch (Exception e) { return true; }
    }

    @SuppressWarnings("deprecation")
    @Override void tick() {
        if (!act.has(Manifest.permission.ACCESS_FINE_LOCATION)) { status.setText("Falta a permissão de localização exata: o Android exige-a para ver redes Wi-Fi."); return; }
        if (wifi == null || !wifi.isWifiEnabled()) { status.setText("O Wi-Fi está desligado."); return; }
        if (!locationOn(act)) { status.setText("Liga a Localização do telemóvel: sem ela o Android esconde as redes."); return; }
        long now = SystemClock.elapsedRealtime();
        if (now - lastAsk > (throttled ? 10000 : 3000)) {
            lastAsk = now;
            throttled = !wifi.startScan();
        }
        status.setText(summary());
    }

    @SuppressWarnings("deprecation")
    private void read() {
        if (wifi == null || !act.has(Manifest.permission.ACCESS_FINE_LOCATION)) return;
        List<ScanResult> res;
        try { res = wifi.getScanResults(); } catch (SecurityException e) { return; }
        if (res == null) return;
        long nowUs = SystemClock.elapsedRealtime() * 1000;
        for (ScanResult r : res) {
            if (nowUs - r.timestamp > 60_000_000L) continue;
            Source s = get(r.BSSID);
            s.name = r.SSID == null || r.SSID.isEmpty() ? "" : r.SSID;
            int[] w = {20, 40, 80, 160, 160, 320};
            s.widthMHz = r.channelWidth >= 0 && r.channelWidth < w.length ? w[r.channelWidth] : 20;
            s.mhz = r.channelWidth > 0 && r.centerFreq0 > 0 ? r.centerFreq0 : r.frequency;
            if (r.channelWidth == 4) s.widthMHz = 80;   // 80+80: mostra o primeiro segmento
            s.type = DeviceGuess.wifi(s.name, droneId(r));
            s.freqText = String.format(Locale.US, "canal %d, %d MHz, largura %.0f MHz", channel(r.frequency), r.frequency, s.widthMHz);
            String std = "";
            if (Build.VERSION.SDK_INT >= 30) {
                switch (r.getWifiStandard()) {
                    case 4: std = "Wi-Fi 4 (n)"; break;
                    case 5: std = "Wi-Fi 5 (ac)"; break;
                    case 6: std = "Wi-Fi 6 (ax)"; break;
                    case 8: std = "Wi-Fi 7 (be)"; break;
                    default: std = "a/b/g";
                }
            }
            s.details = "Norma: " + (std.isEmpty() ? "desconhecida" : std) + "\nSegurança: " + r.capabilities;
            s.update(r.level);
        }
        lastResults = System.currentTimeMillis();
        refresh();
        pushRow();
    }

    /** Remote ID de drones em Wi-Fi: elemento 221 com o OUI FA-0B-BC (ASTM F3411). */
    private static boolean droneId(ScanResult r) {
        if (Build.VERSION.SDK_INT < 30) return false;
        try {
            for (ScanResult.InformationElement e : r.getInformationElements()) {
                if (e.getId() != 221) continue;
                java.nio.ByteBuffer b = e.getBytes();
                if (b.remaining() >= 3 && (b.get() & 0xff) == 0xFA && (b.get() & 0xff) == 0x0B && (b.get() & 0xff) == 0xBC) return true;
            }
        } catch (RuntimeException ignored) { }
        return false;
    }

    static int channel(int f) {
        if (f == 2484) return 14;
        if (f < 2484) return (f - 2407) / 5;
        if (f >= 5955) return (f - 5950) / 5;
        return (f - 5000) / 5;
    }

    private void pushRow() {
        int n = 512;
        double a = BANDS[band][0], b = BANDS[band][1];
        double[] p = new double[n];
        Arrays.fill(p, 1e-10);   // -100 dBm
        for (Source s : shown) {
            for (int i = 0; i < n; i++) {
                double f = a + (b - a) * (i + 0.5) / n, d = Math.abs(f - s.mhz) - s.widthMHz / 2 * 0.9;
                double db = d <= 0 ? s.level : s.level - d * 60 / s.widthMHz - 3;
                if (db > -105) p[i] += Math.pow(10, db / 10);
            }
        }
        float[] out = new float[n];
        for (int i = 0; i < n; i++) out[i] = (float) (10 * Math.log10(p[i]));
        wf.push(out);
    }

    private String summary() {
        String s = shown.size() + (shown.size() == 1 ? " rede" : " redes");
        if (band == 0) {
            int[] ch = {1, 6, 11};
            double best = 1e9; int bc = 1;
            for (int c : ch) {
                double f = 2407 + 5 * c, sum = 0;
                for (Source x : all.values()) {
                    if (!fresh(x) || x.mhz > 2500) continue;
                    double over = Math.min(f + 10, x.mhz + x.widthMHz / 2) - Math.max(f - 10, x.mhz - x.widthMHz / 2);
                    if (over > 0) sum += Math.pow(10, x.level / 10.0) * over / 20;
                }
                if (sum < best) { best = sum; bc = c; }
            }
            s += ". Canal mais livre: " + bc;
        }
        if (lastResults > 0) s += ". Atualizado há " + (System.currentTimeMillis() - lastResults) / 1000 + " s";
        if (throttled) s += " (Android a limitar)";
        return s + ".";
    }
}
