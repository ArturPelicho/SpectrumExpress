package pt.arturpelicho.spectrumexpress.core;

import java.util.Arrays;

/**
 * Transforma IQ em linhas de espectro e acompanha uma banda escolhida ao longo do tempo.
 * feed() corre numa só thread; analyse() pode ser chamado de outra.
 */
public final class SpectrumEngine {
    public static final int N = 2048;
    private static final int ENV = 60000;      // ~61 s a 2 MS/s
    private static final int RING = 400000;    // 200 ms de IQ

    public interface RowListener { void onRow(float[] db); }

    public static final class Analysis {
        public BurstStats stats;
        public LoRaDetector.Result lora;
        public SignalClassifier.Guess guess;
        public double bwHz, peakMHz, levelDb, floorDb;
    }

    public final double fs;
    private final Fft fft = new Fft(N);
    private final float[] win = Fft.hann(N), re = new float[N], im = new float[N];
    private final double[] acc = new double[N];
    private final float[] pow = new float[N], work = new float[N];
    private int accCount;
    private volatile int fftsPerRow = 48;
    private volatile RowListener listener;

    private volatile double centerMHz;
    private double selMHz, selHz = 125000;
    private int b0, b1;
    private final float[] env = new float[ENV];
    private int envPos, envCount;
    private double medianPow;
    private final double[] onSpec = new double[N];
    private int onCount;
    private double run;

    private final byte[] ring = new byte[RING * 2];
    private int ringPos;
    private long ringTotal;
    private byte[] snap;
    private double snapLevel;
    private double blockLevel;
    // Últimos valores medidos, para o diagnóstico não se perder durante as pausas do sinal.
    private LoRaDetector.Result keepLora;
    private int keepAge;
    private double keepBw, keepPeak;

    public SpectrumEngine(double fs, RowListener l) { this.fs = fs; this.listener = l; }

    public void setListener(RowListener l) { listener = l; }
    public double stepMs() { return N * 1000.0 / fs; }
    public void setFftsPerRow(int k) { fftsPerRow = Math.max(1, k); }
    public double center() { return centerMHz; }

    public synchronized void tune(double mhz) { centerMHz = mhz; ringTotal = 0; select(selMHz, selHz); }

    public synchronized void select(double mhz, double widthHz) {
        selMHz = mhz; selHz = widthHz;
        double c = (mhz - centerMHz) * 1e6;
        b0 = clamp((int) Math.round((c - widthHz / 2) / fs * N) + N / 2);
        b1 = clamp((int) Math.round((c + widthHz / 2) / fs * N) + N / 2);
        reset();
    }

    public synchronized void reset() {
        envPos = envCount = onCount = 0;
        Arrays.fill(onSpec, 0);
        snap = null; snapLevel = 0; run = 0;
        keepLora = null; keepAge = 0; keepBw = 0;
    }

    private static int clamp(int i) { return Math.max(0, Math.min(N - 1, i)); }

    /** Recebe pares IQ de 8 bits; samples tem de ser múltiplo de N. */
    public void feed(byte[] iq, int samples) {
        double mi = 0, mq = 0;
        for (int i = 0; i < samples; i++) { mi += iq[2 * i] & 0xff; mq += iq[2 * i + 1] & 0xff; }
        mi /= samples; mq /= samples;
        synchronized (this) { blockLevel = 0; }
        for (int o = 0; o + N <= samples; o += N) frame(iq, o, (float) mi, (float) mq);
        synchronized (this) {
            int bytes = samples * 2;
            for (int p = 0; p < bytes; ) {
                int c = Math.min(bytes - p, ring.length - ringPos);
                System.arraycopy(iq, p, ring, ringPos, c);
                p += c; ringPos = (ringPos + c) % ring.length;
            }
            ringTotal += samples;
            run = run * 0.7 + blockLevel * 0.3;
            // Guarda o troço de IQ em que a banda escolhida esteve mais forte.
            if (ringTotal >= RING && run > snapLevel) {
                byte[] s = snap != null ? snap : new byte[ring.length];
                System.arraycopy(ring, ringPos, s, 0, ring.length - ringPos);
                System.arraycopy(ring, 0, s, ring.length - ringPos, ringPos);
                snap = s; snapLevel = run;
            }
        }
    }

    private void frame(byte[] iq, int o, float mi, float mq) {
        for (int i = 0; i < N; i++) {
            re[i] = ((iq[2 * (o + i)] & 0xff) - mi) * win[i];
            im[i] = ((iq[2 * (o + i) + 1] & 0xff) - mq) * win[i];
        }
        fft.transform(re, im);
        final float k = 1f / (128f * 128f * N * N * 0.25f);
        for (int i = 0; i < N; i++) {
            int j = (i + N / 2) & (N - 1);
            pow[i] = (re[j] * re[j] + im[j] * im[j]) * k + 1e-14f;
        }
        // Remove a risca do oscilador no centro.
        float side = (pow[N / 2 - 3] + pow[N / 2 + 3]) / 2;
        for (int i = N / 2 - 2; i <= N / 2 + 2; i++) pow[i] = Math.min(pow[i], side);

        synchronized (this) {
            double e = 0;
            for (int i = b0; i <= b1; i++) e += pow[i];
            env[envPos] = (float) e;
            envPos = (envPos + 1) % ENV;
            if (envCount < ENV) envCount++;
            blockLevel += e;
            if (medianPow > 0 && e > 4 * medianPow * (b1 - b0 + 1)) {
                for (int i = 0; i < N; i++) onSpec[i] += pow[i];
                onCount++;
            }
        }
        for (int i = 0; i < N; i++) acc[i] += pow[i];
        if (++accCount >= fftsPerRow) {
            float[] db = new float[N];
            for (int i = 0; i < N; i++) {
                work[i] = (float) (acc[i] / accCount);
                db[i] = (float) (10 * Math.log10(work[i]));
                acc[i] = 0;
            }
            Arrays.sort(work);
            synchronized (this) {
                double m = work[N / 2] / (accCount < 4 ? 0.8 : 1);
                medianPow = medianPow == 0 ? m : medianPow * 0.9 + m * 0.1;
            }
            accCount = 0;
            RowListener l = listener;
            if (l != null) l.onRow(db);
        }
    }

    public Analysis analyse(double thresholdDb) {
        float[] e; double hint; double[] spec; int cnt; byte[] iq; double c, sel, selW; int lo, hi; double med;
        synchronized (this) {
            e = new float[envCount];
            int s = (envPos - envCount + ENV) % ENV;
            for (int i = 0; i < envCount; i++) e[i] = env[(s + i) % ENV];
            med = medianPow; hint = med * (b1 - b0 + 1);
            spec = onSpec.clone(); cnt = onCount; iq = snap; snap = null; snapLevel = 0;
            Arrays.fill(onSpec, 0); onCount = 0;
            for (int i = 0; i < N; i++) onSpec[i] = spec[i] * 0.5;
            onCount = cnt / 2;
            c = centerMHz; sel = selMHz; selW = selHz; lo = b0; hi = b1;
        }
        Analysis a = new Analysis();
        a.stats = BurstStats.analyse(e, e.length, stepMs(), hint, thresholdDb);
        a.floorDb = 10 * Math.log10(Math.max(hint, 1e-14));
        a.levelDb = a.floorDb + a.stats.snrDb;
        a.peakMHz = sel; a.bwHz = selW;
        if (cnt < 8) {
            synchronized (this) { if (keepBw > 0) { a.bwHz = keepBw; a.peakMHz = keepPeak; } }
        } else {
            double[] x = new double[N];
            for (int i = 0; i < N; i++) {
                double t = 0; int k = 0;
                for (int j = Math.max(0, i - 2); j <= Math.min(N - 1, i + 2); j++) { t += spec[j]; k++; }
                x[i] = t / k / cnt;
            }
            int p = lo;
            for (int i = lo; i <= hi; i++) if (x[i] > x[p]) p = i;
            double th = Math.max(x[p] / 16, med * 2);
            int l = p, r = p;
            for (int i = p, gap = 0; i >= 0 && gap < 6; i--) if (x[i] > th) { l = i; gap = 0; } else gap++;
            for (int i = p, gap = 0; i < N && gap < 6; i++) if (x[i] > th) { r = i; gap = 0; } else gap++;
            a.bwHz = Math.max(1, r - l - 3) * fs / N;   // desconta o alisamento
            a.peakMHz = c + ((l + r) / 2.0 - N / 2.0) * fs / N / 1e6;
            synchronized (this) { if (sel == selMHz && c == centerMHz) { keepBw = a.bwHz; keepPeak = a.peakMHz; } }
        }
        if (iq != null && a.stats.bursts > 0 && a.bwHz > 25000)
            a.lora = LoRaDetector.detect(iq, RING, fs, (a.peakMHz - c) * 1e6);
        synchronized (this) {
            if (sel == selMHz && c == centerMHz) {
                if (a.lora != null && a.lora.found()) { keepLora = a.lora; keepAge = 0; }
                else if (keepLora != null && ++keepAge <= 20) a.lora = keepLora;
            }
        }
        a.guess = SignalClassifier.classify(a.peakMHz, a.bwHz, fs, a.stats, a.lora);
        return a;
    }
}
