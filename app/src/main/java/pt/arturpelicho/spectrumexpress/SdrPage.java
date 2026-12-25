package pt.arturpelicho.spectrumexpress;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import pt.arturpelicho.spectrumexpress.core.BandPlan;
import pt.arturpelicho.spectrumexpress.core.SignalClassifier;
import pt.arturpelicho.spectrumexpress.core.SpectrumEngine;

/** Espectro real com uma pen RTL-SDR por USB ou um servidor rtl_tcp na rede. */
final class SdrPage extends Page {
    private static final double FS = 2_000_000, OFFSET = 0.25;
    private static final int REQ_DRIVER = 20, PORT = 14423;
    private static final double[] PRESETS = {433.375, 433.920, 868.300, 869.525, 446.050, 162.000};
    private static final double[] WIDTHS = {25e3, 62.5e3, 125e3, 250e3, 500e3};
    private static final int[] GAINS = {-1, 87, 207, 297, 402, 496};
    private static final int[] SPEEDS = {48, 16, 2};

    private WaterfallView wf;
    private TextView state, result;
    private SpectrumEngine engine;
    private RtlTcp link;
    private Thread analyst;
    private double freq = 433.375, width = 125e3, threshold = 6;
    private int gain = -1, speed = 48;
    private final List<String> log = new ArrayList<>();
    private boolean simulated;

    SdrPage(MainActivity a) { super(a); }

    @Override View build() {
        LinearLayout root = Ui.column(act);
        LinearLayout r1 = Ui.row(act);
        r1.addView(Ui.button(act, "Ligar pen USB", v -> usb()));
        r1.addView(Ui.button(act, "Rede (rtl_tcp)", v -> network()));
        r1.addView(Ui.button(act, "Simulação", v -> connect(null, 0)));
        r1.addView(Ui.button(act, "Desligar", v -> { disconnect(); state.setText("Desligado."); }));
        r1.addView(Ui.button(act, "CSV", v -> act.saveCsv("sdr_eventos.csv", csv())));
        root.addView(Ui.scrollRow(act, r1));

        LinearLayout r2 = Ui.row(act);
        r2.addView(Ui.button(act, "Outra freq.", v -> askFreq()));
        for (double f : PRESETS) r2.addView(Ui.button(act, String.format(Locale.US, "%.3f", f), v -> tune(f)));
        root.addView(Ui.scrollRow(act, r2));

        LinearLayout r3 = Ui.row(act);
        r3.addView(Ui.button(act, "Procurar picos", v -> peaks()));
        r3.addView(Ui.button(act, "Pausa", v -> wf.togglePause()));
        r3.addView(Ui.button(act, "Filtro e ganho", v -> settings()));
        r3.addView(Ui.chips(act, new String[]{"Linhas 50 ms", "16 ms", "2 ms"}, 0, i -> { speed = SPEEDS[i]; if (engine != null) engine.setFftsPerRow(speed); }));
        root.addView(Ui.scrollRow(act, r3));

        state = Ui.text(act, "Precisa de uma pen RTL-SDR com cabo OTG. O rádio do telemóvel não ouve os 433 MHz.", 13, Ui.WARN);
        int p = Ui.dp(act, 10);
        state.setPadding(p, p / 3, p, p / 3);
        root.addView(state);
        wf = new WaterfallView(act);
        wf.setAuto("dBFS");
        wf.setOnPick(x -> { freq = x; reselect(); });
        root.addView(wf, Ui.weight(1.5f));
        result = Ui.text(act, "Toca num sinal do waterfall para o analisar.", 15, Ui.TEXT);
        result.setPadding(p, p / 2, p, p);
        result.setTextIsSelectable(true);
        ScrollView sv = new ScrollView(act);
        sv.addView(result);
        root.addView(sv, Ui.weight(1));
        axis(freq + OFFSET);
        return root;
    }

    private void axis(double center) {
        wf.setAxis(center - FS / 2e6, center + FS / 2e6, "MHz");
        wf.setSelection(freq, width / 1e6);
    }

    /** O recetor fica 250 kHz ao lado, para a risca central não tapar o sinal. */
    private void tune(double mhz) {
        freq = mhz;
        double c = mhz + OFFSET;
        if (link != null) link.tune(c);
        axis(c);
        wf.clear();
        reselect();
    }

    private void reselect() {
        wf.setSelection(freq, width / 1e6);
        if (engine != null) engine.select(freq, width);
        result.setText(String.format(Locale.US, "%.4f MHz, %s\nA recolher dados…", freq, BandPlan.name(freq)));
    }

    private void usb() {
        try {
            act.startActivityForResult(new Intent(Intent.ACTION_VIEW)
                    .setData(Uri.parse("iqsrc://-a 127.0.0.1 -p " + PORT + " -s " + (int) FS + " -f " + Math.round((freq + OFFSET) * 1e6))), REQ_DRIVER);
        } catch (ActivityNotFoundException e) {
            new AlertDialog.Builder(act).setTitle("Falta o driver USB")
                    .setMessage("Para falar com a pen RTL-SDR é preciso instalar a app gratuita «Rtl-sdr driver», de Martin Marinov. Depois volta aqui e carrega outra vez em Ligar pen USB.")
                    .setPositiveButton("Abrir F-Droid", (d, w) -> browse("https://f-droid.org/packages/marto.rtl_tcp_andro/"))
                    .setNeutralButton("Play Store", (d, w) -> browse("https://play.google.com/store/apps/details?id=marto.rtl_tcp_andro"))
                    .setNegativeButton("Cancelar", null).show();
        }
    }

    private void browse(String u) {
        try { act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (ActivityNotFoundException e) { act.toast(u); }
    }

    @Override void onResult(int req, int res, Intent data) {
        if (req != REQ_DRIVER) return;
        view();
        if (res == Activity.RESULT_OK) connect("127.0.0.1", PORT);
        else state.setText("O driver não abriu a pen. Confirma o cabo OTG e a permissão USB.");
    }

    private void network() {
        EditText e = new EditText(act);
        e.setSingleLine(true);
        e.setHint("192.168.1.50:1234");
        new AlertDialog.Builder(act).setTitle("Servidor rtl_tcp")
                .setMessage("No computador com a pen: rtl_tcp -a 0.0.0.0")
                .setView(e)
                .setPositiveButton("Ligar", (d, w) -> {
                    String[] h = e.getText().toString().trim().split(":");
                    try {
                        if (h[0].isEmpty()) throw new NumberFormatException();
                        connect(h[0], h.length > 1 ? Integer.parseInt(h[1]) : 1234);
                    } catch (NumberFormatException x) { act.toast("Endereço inválido."); }
                }).setNegativeButton("Cancelar", null).show();
    }

    private void connect(String host, int port) {
        disconnect();
        simulated = host == null;
        if (simulated) { freq = 433.375; width = 62.5e3; }
        engine = new SpectrumEngine(FS, null);
        SpectrumEngine mine = engine;
        mine.setListener(db -> ui.post(() -> { if (engine == mine) wf.push(db); }));
        mine.setFftsPerRow(speed);
        mine.tune(freq + OFFSET);
        mine.select(freq, width);
        wf.setNote(simulated ? "SIMULAÇÃO" : "");
        axis(freq + OFFSET);
        wf.clear();
        reselect();
        link = new RtlTcp(host, port, mine, freq + OFFSET, gain, (s, ok) -> ui.post(() -> { if (engine == mine) state.setText(s); }));
        link.start();
        analyst = new Thread(() -> {
            try {
                while (engine == mine) {
                    Thread.sleep(1000);
                    SpectrumEngine.Analysis a = mine.analyse(threshold);
                    ui.post(() -> { if (engine == mine) show(a); });
                }
            } catch (InterruptedException ignored) { }
        }, "analise");
        analyst.setPriority(Thread.MIN_PRIORITY);
        analyst.start();
    }

    private void disconnect() {
        engine = null;
        if (link != null) { link.close(); link = null; }
        if (analyst != null) { analyst.interrupt(); analyst = null; }
    }

    @Override void onStop() { if (engine != null) { disconnect(); state.setText("Desligado ao sair da app."); } }

    private void show(SpectrumEngine.Analysis a) {
        if (a.stats.spanMs < 500) return;
        StringBuilder b = new StringBuilder();
        b.append(simulated ? "[SIMULAÇÃO] " : "").append(a.guess.type);
        if (!a.guess.confidence.equals("—")) b.append("\nConfiança: ").append(a.guess.confidence);
        b.append("\n").append(a.guess.why.trim());
        b.append(String.format(Locale.US, "\n\nCentro %.4f MHz (%s)", a.peakMHz, BandPlan.name(a.peakMHz)));
        if (a.stats.bursts > 0) {
            b.append(String.format(Locale.US, "\nLargura ocupada %.1f kHz", a.bwHz / 1000));
            b.append(String.format(Locale.US, "\nNível %.0f dBFS, %.0f dB acima do ruído", a.levelDb, a.stats.snrDb));
            b.append(String.format(Locale.US, "\n%d emissões em %.0f s, ocupação %.0f%%", a.stats.bursts, a.stats.spanMs / 1000, a.stats.duty * 100));
            b.append("\nLigado ").append(SignalClassifier.ms(a.stats.onMs));
            if (a.stats.bursts > 1) b.append(", pausa ").append(SignalClassifier.ms(a.stats.offMs))
                    .append(", período ").append(SignalClassifier.ms(a.stats.periodMs))
                    .append(a.stats.regular ? " (regular)" : a.stats.bursts < 6 ? " (ainda poucas repetições)" : " (irregular)");
        }
        result.setText(b);
        if (log.size() > 20000) log.subList(0, 5000).clear();
        log.add(String.format(Locale.US, "%s,%s,%.4f,%.1f,%.1f,%.1f,%.3f,%.0f,%.0f,%.0f,\"%s\"",
                new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()), simulated ? "simulacao" : "real",
                a.peakMHz, a.bwHz / 1000, a.levelDb, a.stats.snrDb, a.stats.duty, a.stats.onMs, a.stats.offMs, a.stats.periodMs, a.guess.type));
    }

    private String csv() {
        StringBuilder b = new StringBuilder("hora,origem,freq_MHz,largura_kHz,nivel_dBFS,snr_dB,ocupacao,ligado_ms,pausa_ms,periodo_ms,tipo\n");
        for (String s : log) b.append(s).append('\n');
        return b.toString();
    }

    private void askFreq() {
        EditText e = new EditText(act);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setText(String.format(Locale.US, "%.3f", freq));
        new AlertDialog.Builder(act).setTitle("Frequência em MHz").setView(e)
                .setPositiveButton("Sintonizar", (d, w) -> {
                    try {
                        double f = Double.parseDouble(e.getText().toString().replace(',', '.'));
                        if (f < 24 || f > 1766) act.toast("As pens RTL-SDR cobrem 24 a 1766 MHz."); else tune(f);
                    } catch (NumberFormatException x) { act.toast("Frequência inválida."); }
                }).setNegativeButton("Cancelar", null).show();
    }

    private void settings() {
        LinearLayout l = Ui.column(act);
        int p = Ui.dp(act, 16);
        l.setPadding(p, p, p, 0);
        l.addView(Ui.text(act, "Largura do filtro (kHz)", 14, Ui.DIM));
        int wi = 0;
        for (int i = 0; i < WIDTHS.length; i++) if (WIDTHS[i] == width) wi = i;
        l.addView(Ui.scrollRow(act, Ui.chips(act, new String[]{"25", "62,5", "125", "250", "500"}, wi, i -> { width = WIDTHS[i]; reselect(); })));
        l.addView(Ui.text(act, "Ganho (dB)", 14, Ui.DIM));
        int gi = 0;
        for (int i = 0; i < GAINS.length; i++) if (GAINS[i] == gain) gi = i;
        l.addView(Ui.scrollRow(act, Ui.chips(act, new String[]{"Auto", "9", "21", "30", "40", "50"}, gi, i -> { gain = GAINS[i]; if (link != null) link.gain(gain); })));
        l.addView(Ui.text(act, "Limiar acima do ruído (dB)", 14, Ui.DIM));
        double[] t = {3, 6, 10, 15};
        int ti = 1;
        for (int i = 0; i < t.length; i++) if (t[i] == threshold) ti = i;
        l.addView(Ui.scrollRow(act, Ui.chips(act, new String[]{"3", "6", "10", "15"}, ti, i -> threshold = t[i])));
        new AlertDialog.Builder(act).setTitle("Filtro e ganho").setView(l).setPositiveButton("Fechar", null).show();
    }

    private void peaks() {
        float[] v = wf.latest();
        if (v == null || engine == null) { act.toast("Liga primeiro uma fonte."); return; }
        float[] s = v.clone();
        Arrays.sort(s);
        float floor = s[s.length / 2];
        int guard = (int) (25e3 / FS * v.length);
        List<Integer> found = new ArrayList<>(), order = new ArrayList<>();
        for (int i = 0; i < v.length; i++) if (v[i] > floor + 8) order.add(i);
        Collections.sort(order, (a, b) -> Float.compare(v[b], v[a]));
        for (int i : order) {
            boolean near = false;
            for (int j : found) near |= Math.abs(i - j) < guard;
            if (!near) found.add(i);
            if (found.size() == 12) break;
        }
        if (found.isEmpty()) { act.toast("Nenhum pico 8 dB acima do ruído neste instante."); return; }
        double base = engine.center() - FS / 2e6;
        String[] names = new String[found.size()];
        double[] f = new double[found.size()];
        for (int i = 0; i < names.length; i++) {
            f[i] = base + FS / 1e6 * found.get(i) / v.length;
            names[i] = String.format(Locale.US, "%.4f MHz, +%.0f dB\n%s", f[i], v[found.get(i)] - floor, BandPlan.name(f[i]));
        }
        new AlertDialog.Builder(act).setTitle("Picos agora").setItems(names, (d, i) -> { freq = f[i]; reselect(); }).show();
    }
}
