package pt.arturpelicho.spectrumexpress;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import pt.arturpelicho.spectrumexpress.core.Fft;
import pt.arturpelicho.spectrumexpress.core.Vibration;

/** Frequências físicas: encosta-se o telemóvel à máquina e vê-se o espectro da vibração. */
final class VibrationPage extends Page implements SensorEventListener {
    private static final int ACC = 0, GYRO = 1, MIC = 2, MAG = 3;
    private static final int[] TYPES = {Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE, 0, Sensor.TYPE_MAGNETIC_FIELD};
    private static final String[] UNITS = {"m/s²", "rad/s", "FS", "µT"};
    private static final int RING = 1 << 16;

    private final SensorManager sm;
    private WaterfallView wf;
    private TextView numbers, hint, refBtn, allBtn;
    private ArrayAdapter<String> adapter;
    private int mode = ACC, axis;
    private boolean fine, visible;
    private volatile int session;

    // Aquisição (thread própria)
    private HandlerThread thread;
    private final float[][] ring = new float[3][RING];
    private int pos, sinceRow;
    private long total, t0;
    private double fs;
    private Fft fft;
    private float[] win;
    private float[] avg;

    // Estado da UI
    private float[] lastAvg, ref;
    private double lastDf;
    private List<Vibration.Source> sources = new ArrayList<>();
    private Vibration.Source iso;
    private double selHz = Double.NaN, selMax, selMin;
    private double axisMax = 1;
    private long lastList;

    VibrationPage(MainActivity a) {
        super(a);
        sm = (SensorManager) a.getSystemService(Context.SENSOR_SERVICE);
    }

    @Override String[] permissions() { return mode == MIC ? new String[]{Manifest.permission.RECORD_AUDIO} : new String[0]; }

    @Override View build() {
        LinearLayout root = Ui.column(act);
        root.addView(Ui.scrollRow(act, Ui.chips(act, new String[]{"Acelerómetro", "Giroscópio", "Microfone", "Magnetómetro"}, 0, i -> {
            boolean v = visible;
            onHide();
            mode = i; ref = null; iso = null;
            if (i == MIC) act.ask(Manifest.permission.RECORD_AUDIO);
            if (v) onShow();
        })));
        LinearLayout r = Ui.row(act);
        r.addView(Ui.chips(act, new String[]{"Rápido", "Fino"}, 0, i -> { fine = i == 1; restart(); }));
        r.addView(Ui.chips(act, new String[]{"Módulo", "X", "Y", "Z"}, 0, i -> { axis = i; restart(); }));
        r.addView(Ui.button(act, "Pausa", v -> wf.togglePause()));
        refBtn = Ui.button(act, "Guardar fundo", v -> {
            if (ref != null) ref = null;
            else if (lastAvg == null) act.toast("Ainda não há dados.");
            else { ref = lastAvg.clone(); act.toast("Fundo guardado. Agora só aparecem fontes que não existiam."); }
            Ui.mark(refBtn, ref != null);
        });
        r.addView(refBtn);
        allBtn = Ui.button(act, "Ver tudo", v -> { iso = null; selHz = Double.NaN; wf.clearSelection(); allBtn.setVisibility(View.GONE); });
        allBtn.setVisibility(View.GONE);
        r.addView(allBtn);
        r.addView(Ui.button(act, "CSV", v -> export()));
        root.addView(Ui.scrollRow(act, r));

        wf = new WaterfallView(act);
        wf.setRowHeight(3);
        wf.setOnPick(x -> { selHz = x; selMax = 0; selMin = 1e9; wf.setSelection(x, 0); allBtn.setVisibility(View.VISIBLE); });
        root.addView(wf, Ui.weight(1.2f));
        int p = Ui.dp(act, 10);
        numbers = Ui.text(act, "", 15, Ui.TEXT);
        numbers.setPadding(p, p / 2, p, 0);
        root.addView(numbers);
        hint = Ui.text(act, "", 13, Ui.DIM);
        hint.setPadding(p, 0, p, p / 2);
        root.addView(hint);
        ListView list = new ListView(act);
        adapter = new ArrayAdapter<String>(act, android.R.layout.simple_list_item_1) {
            @Override public View getView(int i, View v, android.view.ViewGroup g) {
                TextView t = (TextView) super.getView(i, v, g);
                t.setTextSize(14);
                t.setTextColor(Ui.TEXT);
                return t;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((a, v, i, id) -> { if (i < sources.size()) detail(sources.get(i)); });
        root.addView(list, Ui.weight(1));
        return root;
    }

    private void restart() {
        ref = null;
        Ui.mark(refBtn, false);
        if (visible) { onHide(); onShow(); }
    }

    @Override void onShow() {
        if (visible) return;
        visible = true;
        session++;
        pos = 0; total = 0; sinceRow = 0; fs = 0; fft = null; avg = null; lastAvg = null;
        wf.clear();
        sources.clear(); adapter.clear();
        numbers.setText(""); Ui.mark(refBtn, ref != null);
        if (mode == MIC) { startMic(); return; }
        Sensor s = sm == null ? null : sm.getDefaultSensor(TYPES[mode]);
        if (s == null) { hint.setText("Este telemóvel não tem este sensor."); return; }
        hint.setText(mode == MAG ? "Aproxima o telemóvel de motores, transformadores ou cabos."
                : "Encosta o telemóvel com firmeza à máquina. A medir a taxa do sensor…");
        thread = new HandlerThread("sensor");
        thread.start();
        sm.registerListener(this, s, SensorManager.SENSOR_DELAY_FASTEST, new Handler(thread.getLooper()));
    }

    @Override void onHide() {
        if (!visible) return;
        visible = false;
        session++;
        if (sm != null) sm.unregisterListener(this);
        if (thread != null) {
            thread.quit();
            try { thread.join(500); } catch (InterruptedException ignored) { }
            thread = null;
        }
        if (mic != null) {
            try { mic.join(800); } catch (InterruptedException ignored) { }
            mic = null;
        }
    }

    @Override public void onAccuracyChanged(Sensor s, int a) { }

    @Override public void onSensorChanged(SensorEvent e) {
        if (total == 0) t0 = e.timestamp;
        for (int c = 0; c < 3; c++) ring[c][pos] = c < e.values.length ? e.values[c] : 0;
        pos = (pos + 1) % RING;
        total++;
        if (fft == null) {
            if (total < 150 || e.timestamp - t0 < 600_000_000L) return;
            setup((total - 1) * 1e9 / (e.timestamp - t0), fine ? 8 : 2);
        } else if (total % 500 == 0) {
            fs = (total - 1) * 1e9 / (e.timestamp - t0);
        }
        if (total >= fft.n && ++sinceRow >= Math.max(1, (int) (fs / 6))) { sinceRow = 0; process(3); }
    }

    private void setup(double rate, double seconds) {
        fs = rate;
        int n = 256;
        while (n * 1.42 < rate * seconds && n < RING / 2) n <<= 1;
        fft = new Fft(n);
        win = Fft.hann(n);
        avg = null;
    }

    private Thread mic;

    @SuppressLint("MissingPermission")
    private void startMic() {
        if (!act.has(Manifest.permission.RECORD_AUDIO)) { hint.setText("Falta a permissão do microfone. O som é analisado no telemóvel e não é gravado."); return; }
        hint.setText("O som é analisado no telemóvel e não é gravado.");
        final int my = session;
        mic = new Thread(() -> {
            int rate = 48000, min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            AudioRecord ar = null;
            try {
                ar = new AudioRecord(MediaRecorder.AudioSource.UNPROCESSED, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 32768));
                ar.startRecording();
                setup(rate, fine ? 0.6 : 0.17);
                short[] b = new short[2048];
                int hop = fine ? 6144 : 4096;
                while (my == session) {
                    int k = ar.read(b, 0, b.length);
                    if (k <= 0) throw new IllegalStateException("leitura " + k);
                    for (int i = 0; i < k; i++) { ring[0][pos] = b[i] / 32768f; pos = (pos + 1) % RING; }
                    total += k; sinceRow += k;
                    if (total >= fft.n && sinceRow >= hop) { sinceRow = 0; process(1); }
                }
            } catch (RuntimeException e) {
                ui.post(() -> { if (my == session) hint.setText("O microfone não está disponível: " + e.getMessage()); });
            } finally {
                if (ar != null) { try { ar.stop(); } catch (IllegalStateException ignored) { } ar.release(); }
            }
        }, "mic");
        mic.start();
    }

    /** Corre na thread de aquisição. */
    private void process(int channels) {
        int n = fft.n, one = axis;
        boolean single = channels == 3 && one > 0;
        float[][] x = new float[single ? 1 : channels][n];
        for (int c = 0; c < x.length; c++) {
            float[] s = ring[single ? one - 1 : c];
            for (int i = 0; i < n; i++) x[c][i] = s[(pos - n + i + RING) % RING];
        }
        float[] a = Vibration.spectrum(x, fft, win);
        Vibration.Levels lv = Vibration.levels(x);
        if (avg == null || avg.length != a.length) avg = a.clone();
        else for (int i = 0; i < a.length; i++) avg[i] = (float) Math.sqrt(avg[i] * avg[i] * 0.7 + a[i] * a[i] * 0.3);
        float[] av = avg.clone();
        double df = fs / n, rate = fs;
        // Velocidade eficaz a partir de 5 Hz (1,5 = largura de ruído da janela de Hann)
        double v2 = 0;
        for (int i = Math.max(1, (int) (5 / df)); i < a.length; i++) { double v = a[i] / (2 * Math.PI * i * df); v2 += v * v / 2; }
        double vel = Math.sqrt(v2 / 1.5) * 1000;
        int my = session;
        ui.post(() -> { if (my == session && visible) show(a, av, df, rate, lv, vel); });
    }

    private void show(float[] a, float[] av, double df, double rate, Vibration.Levels lv, double vel) {
        lastAvg = av; lastDf = df;
        if (ref != null && ref.length != av.length) { ref = null; Ui.mark(refBtn, false); }
        int pool = Math.max(1, a.length / 4096), n = a.length / pool;
        float[] db = new float[n];
        for (int i = 0; i < n; i++) {
            float m = 0;
            for (int k = 0; k < pool; k++) { int j = i * pool + k; if (belongs(j * df, df)) m = Math.max(m, a[j]); }
            db[i] = (float) (20 * Math.log10(m + 1e-7));
        }
        if (iso != null) { float mn = 0; for (float v : db) if (v > -139) mn = Math.min(mn, v); for (int i = 0; i < n; i++) db[i] = Math.max(db[i], mn - 10); }
        // A taxa do sensor oscila ligeiramente: só muda o eixo se a diferença for real.
        if (Math.abs(axisMax - rate / 2) > rate * 0.01) axisMax = rate / 2;
        wf.setAxis(0, axisMax, "Hz");
        wf.setAutoKeep("dB " + UNITS[mode]);
        wf.push(db);
        if (ref != null) {
            float[] rd = new float[n];
            for (int i = 0; i < n; i++) { float m = 0; for (int k = 0; k < pool; k++) m = Math.max(m, ref[i * pool + k]); rd[i] = (float) (20 * Math.log10(m + 1e-7)); }
            wf.setReference(rd);
        } else wf.setReference(null);

        String t = mode == MIC
                ? String.format(Locale.US, "RMS %.1f dBFS · pico %.1f dBFS", 20 * Math.log10(lv.rms + 1e-9), 20 * Math.log10(lv.peak + 1e-9))
                : String.format(Locale.US, "RMS %.3f %s · pico %.3f", lv.rms, UNITS[mode], lv.peak);
        if (mode == ACC) t += String.format(Locale.US, " (%.2f g)\nVelocidade %.2f mm/s RMS", lv.peak / 9.80665, vel);
        t += String.format(Locale.US, "%s Fator de crista %.1f · curtose %.1f", mode == ACC ? " ·" : "\n", lv.crest, lv.kurtosis);
        if (!Double.isNaN(selHz)) {
            int c = (int) Math.round(selHz / df), b = Math.max(1, Math.min(av.length - 2, c));
            for (int i = Math.max(1, c - 3); i <= Math.min(av.length - 1, c + 3); i++) if (av[i] > av[b]) b = i;
            selMax = Math.max(selMax, a[b]); selMin = Math.min(selMin, a[b]);
            t += String.format(Locale.US, "\n▸ %.2f Hz (%.0f rpm): %.4g %s, variou de %.3g a %.3g", b * df, b * df * 60, a[b], UNITS[mode], selMin, selMax);
        }
        numbers.setText(t);

        long now = System.currentTimeMillis();
        if (now - lastList < 1000) return;
        lastList = now;
        hint.setText(String.format(Locale.US, "Amostragem %.0f Hz, vê até %.0f Hz, resolução %.2f Hz.", rate, rate / 2, df));
        sources = Vibration.sources(Vibration.peaks(av, df, 6, ref, 24), df, mode == ACC || mode == GYRO);
        adapter.setNotifyOnChange(false);
        adapter.clear();
        for (Vibration.Source s : sources)
            adapter.add(String.format(Locale.US, "%.2f Hz · %.4g %s%s\n%s", s.f0, s.amp, UNITS[mode],
                    s.peaks.size() > 1 ? " · " + s.peaks.size() + " harmónicos" : "", s.guess));
        if (sources.isEmpty()) adapter.add(ref != null ? "Nada de novo face ao fundo guardado." : "Nenhuma frequência se destaca do ruído.");
        adapter.notifyDataSetChanged();
    }

    private boolean belongs(double hz, double df) {
        if (iso == null) return true;
        for (Vibration.Peak p : iso.peaks) if (Math.abs(hz - p.hz) <= Math.max(2.5 * df, 0.006 * p.hz)) return true;
        return false;
    }

    private void detail(Vibration.Source s) {
        StringBuilder b = new StringBuilder(s.guess + "\n");
        for (int i = 0; i < s.peaks.size(); i++) {
            Vibration.Peak p = s.peaks.get(i);
            b.append(String.format(Locale.US, "\n%d×  %.2f Hz   %.4g %s", s.orders.get(i), p.hz, p.amp, UNITS[mode]));
            if (mode == ACC) b.append(String.format(Locale.US, "   %.2f mm/s", p.amp / (2 * Math.PI * p.hz) * 1000 / Math.sqrt(2)));
        }
        if (mode == ACC) b.append("\n\nAmplitude em valor de pico, velocidade em RMS.");
        new AlertDialog.Builder(act)
                .setTitle(String.format(Locale.US, "Fonte a %.2f Hz", s.f0))
                .setMessage(b)
                .setPositiveButton("Fechar", null)
                .setNeutralButton("Isolar no waterfall", (d, w) -> {
                    iso = s; selHz = s.f0; selMax = 0; selMin = 1e9;
                    wf.setSelection(s.f0, 0);
                    allBtn.setVisibility(View.VISIBLE);
                }).show();
    }

    private void export() {
        if (lastAvg == null) { act.toast("Ainda não há dados."); return; }
        StringBuilder b = new StringBuilder("hz,amplitude_" + UNITS[mode].replace("²", "2") + ",fundo\n");
        for (int i = 1; i < lastAvg.length; i++)
            b.append(String.format(Locale.US, "%.4f,%.6g,%s\n", i * lastDf, lastAvg[i], ref == null ? "" : String.format(Locale.US, "%.6g", ref[i])));
        act.saveCsv("vibracao.csv", b.toString());
    }
}
