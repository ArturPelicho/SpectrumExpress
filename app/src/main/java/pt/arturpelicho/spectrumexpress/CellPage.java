package pt.arturpelicho.spectrumexpress;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Build;
import android.telephony.CellIdentityGsm;
import android.telephony.CellIdentityLte;
import android.telephony.CellIdentityNr;
import android.telephony.CellIdentityWcdma;
import android.telephony.CellInfo;
import android.telephony.CellInfoGsm;
import android.telephony.CellInfoLte;
import android.telephony.CellInfoNr;
import android.telephony.CellInfoWcdma;
import android.telephony.CellSignalStrengthLte;
import android.telephony.CellSignalStrengthNr;
import android.telephony.TelephonyManager;
import android.view.View;
import android.widget.LinearLayout;

import java.util.List;
import java.util.Locale;

import pt.arturpelicho.spectrumexpress.core.CellFreq;

@SuppressLint("MissingPermission")
final class CellPage extends SourcePage {
    private final TelephonyManager tm;
    private int tech;
    private String serving = "";

    CellPage(MainActivity a) {
        super(a);
        tm = (TelephonyManager) a.getSystemService(Context.TELEPHONY_SERVICE);
    }

    @Override String pageName() { return "rede_movel"; }
    @Override String[] permissions() { return new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}; }
    @Override long expiryMs() { return 20000; }
    @Override boolean inBand(Source s) { return tech == 0 || s.id.startsWith(new String[]{"", "NR", "LTE", "UMTS", "GSM"}[tech]); }

    @Override View controls() {
        LinearLayout r = Ui.row(act);
        r.addView(Ui.chips(act, new String[]{"Todas", "5G", "4G", "3G", "2G"}, 0, i -> { tech = i; refresh(); }));
        r.addView(Ui.button(act, "Pausa", v -> wf.togglePause()));
        return r;
    }

    @Override void ready() {
        useSlots(24);
        wf.setRowHeight(4);
        wf.setRange(-130, -60, "dBm");
        wf.setNote("intensidade por célula");
        minLevel = -160;
    }

    @Override void start() { }
    @Override void stop() { }

    @Override void tick() {
        if (tm == null) { status.setText("Este aparelho não tem rede móvel."); return; }
        if (!act.has(Manifest.permission.ACCESS_FINE_LOCATION)) { status.setText("Falta a permissão de localização exata."); return; }
        if (!WifiPage.locationOn(act)) { status.setText("Liga a Localização do telemóvel para ver as células."); return; }
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                tm.requestCellInfoUpdate(act.getMainExecutor(), new TelephonyManager.CellInfoCallback() {
                    @Override public void onCellInfo(List<CellInfo> l) { read(l); }
                });
            } else read(tm.getAllCellInfo());
        } catch (RuntimeException e) { status.setText("O telemóvel recusou a leitura: " + e.getMessage()); return; }
        pushSlots();
        status.setText(shown.size() + (shown.size() == 1 ? " célula." : " células.") + (serving.isEmpty() ? "" : " Ligado a " + serving + "."));
    }

    private void read(List<CellInfo> l) {
        if (l == null) return;
        for (CellInfo c : l) {
            if (c instanceof CellInfoLte) {
                CellIdentityLte i = ((CellInfoLte) c).getCellIdentity();
                CellSignalStrengthLte s = ((CellInfoLte) c).getCellSignalStrength();
                int bw = Build.VERSION.SDK_INT >= 28 ? i.getBandwidth() : CellInfo.UNAVAILABLE;
                put("LTE", c, i.getEarfcn(), i.getPci(), CellFreq.lte(i.getEarfcn()), s.getDbm(), ok(bw) ? bw / 1000.0 : 0,
                        op(Build.VERSION.SDK_INT >= 28 ? i.getOperatorAlphaLong() : null),
                        "RSRQ: " + v(s.getRsrq(), "dB") + "\nSINR: " + v(s.getRssnr(), "dB") + "\nTAC: " + v(i.getTac(), "") + "\nCélula: " + v(i.getCi(), ""));
            } else if (Build.VERSION.SDK_INT >= 29 && c instanceof CellInfoNr) {
                CellIdentityNr i = (CellIdentityNr) ((CellInfoNr) c).getCellIdentity();
                CellSignalStrengthNr s = (CellSignalStrengthNr) ((CellInfoNr) c).getCellSignalStrength();
                put("NR", c, i.getNrarfcn(), i.getPci(), CellFreq.nr(i.getNrarfcn()), s.getSsRsrp(), 0, op(i.getOperatorAlphaLong()),
                        "SS-RSRQ: " + v(s.getSsRsrq(), "dB") + "\nSS-SINR: " + v(s.getSsSinr(), "dB"));
            } else if (c instanceof CellInfoWcdma) {
                CellIdentityWcdma i = ((CellInfoWcdma) c).getCellIdentity();
                put("UMTS", c, i.getUarfcn(), i.getPsc(), CellFreq.umts(i.getUarfcn()), ((CellInfoWcdma) c).getCellSignalStrength().getDbm(), 5,
                        op(Build.VERSION.SDK_INT >= 28 ? i.getOperatorAlphaLong() : null), "");
            } else if (c instanceof CellInfoGsm) {
                CellIdentityGsm i = ((CellInfoGsm) c).getCellIdentity();
                put("GSM", c, i.getArfcn(), i.getBsic(), CellFreq.gsm(i.getArfcn()), ((CellInfoGsm) c).getCellSignalStrength().getDbm(), 0.2,
                        op(Build.VERSION.SDK_INT >= 28 ? i.getOperatorAlphaLong() : null), "");
            }
        }
    }

    private static boolean ok(int x) { return x != Integer.MAX_VALUE; }
    private static String v(int x, String u) { return ok(x) ? x + (u.isEmpty() ? "" : " " + u) : "não indicado"; }
    private static String op(CharSequence s) { return s == null ? "" : s.toString(); }

    private void put(String t, CellInfo c, int ch, int code, CellFreq f, int dbm, double width, String operator, String extra) {
        if (!ok(dbm) || dbm > -20 || dbm < -160) return;
        String g = t.equals("NR") ? "5G" : t.equals("LTE") ? "4G" : t.equals("UMTS") ? "3G" : "2G";
        Source s = get(t + " " + v(ch, "") + "/" + v(code, ""));
        s.name = g + " " + (f == null ? "banda ?" : f.band) + " · " + v(code, "");
        s.type = (c.isRegistered() ? "Célula em uso" : "Célula vizinha") + (operator.isEmpty() ? "" : " " + operator);
        s.mhz = f == null ? 0 : f.mhz;
        s.widthMHz = width;
        s.freqText = f == null ? "canal " + v(ch, "") : String.format(Locale.US, "%.1f MHz", f.mhz) + (width > 1 ? String.format(Locale.US, ", largura %.0f MHz", width) : "");
        s.details = "Canal: " + v(ch, "") + "\nCódigo físico: " + v(code, "") + (extra.isEmpty() ? "" : "\n" + extra);
        s.update(dbm);
        if (c.isRegistered()) serving = s.name + (operator.isEmpty() ? "" : " (" + operator + ")") + ", " + s.freqText;
    }
}
