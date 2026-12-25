package pt.arturpelicho.spectrumexpress.core;

import java.util.Arrays;

/** Mede quando um sinal está ligado/desligado: duração, pausa, período e regularidade. */
public final class BurstStats {
    public int bursts;
    public double duty;          // 0..1
    public double onMs, offMs;   // medianas
    public double periodMs;      // mediana entre inícios
    public double jitter;        // desvio relativo do período
    public double snrDb;
    public double spanMs;
    public boolean regular;

    /**
     * env: potência linear na banda escolhida, uma amostra a cada stepMs.
     * floorHint: potência de ruído esperada nessa banda (0 = desconhecida).
     */
    public static BurstStats analyse(float[] env, int n, double stepMs, double floorHint, double thresholdDb) {
        BurstStats r = new BurstStats();
        r.spanMs = n * stepMs;
        if (n < 32) return r;
        float[] s = smooth(env, n, Math.max(1, (int) Math.round(4 / stepMs)));
        float floor = floorOf(s, n, floorHint);
        if (floor <= 0) return r;
        double hi = floor * Math.pow(10, thresholdDb / 10), lo = floor * Math.pow(10, thresholdDb * 0.6 / 10);
        int maxGap = (int) Math.round(12 / stepMs);
        int[] st = new int[n / 2 + 1], en = new int[n / 2 + 1];
        int c = 0;
        boolean on = false;
        int begin = 0;
        for (int i = 0; i <= n; i++) {
            boolean v = i < n && (on ? s[i] > lo : s[i] > hi);
            if (v && !on) { on = true; begin = i; }
            else if (!v && on) {
                on = false;
                if (c > 0 && begin - en[c - 1] <= maxGap) en[c - 1] = i;
                else { st[c] = begin; en[c] = i; c++; }
            }
        }
        r.bursts = c;
        if (c == 0) return r;
        double total = 0, pow = 0;
        for (int i = 0; i < c; i++) {
            total += en[i] - st[i];
            for (int k = st[i]; k < en[i]; k++) pow += s[k];
        }
        r.duty = total / n;
        r.snrDb = 10 * Math.log10(pow / total / floor);
        // A primeira e a última emissão podem estar cortadas pela janela.
        int from = st[0] == 0 ? 1 : 0, to = en[c - 1] >= n ? c - 1 : c;
        double[] d = new double[Math.max(0, to - from)];
        for (int i = from; i < to; i++) d[i - from] = (en[i] - st[i]) * stepMs;
        r.onMs = d.length > 0 ? median(d) : (en[0] - st[0]) * stepMs;
        if (c > 1) {
            double[] g = new double[c - 1];
            for (int i = 1; i < c; i++) g[i - 1] = (st[i] - en[i - 1]) * stepMs;
            r.offMs = median(g);
        }
        int np = c - 1 - from;
        if (np > 0) {
            double[] p = new double[np];
            for (int i = 0; i < np; i++) p[i] = (st[from + i + 1] - st[from + i]) * stepMs;
            r.periodMs = median(p);
            double[] dev = new double[np];
            for (int i = 0; i < np; i++) dev[i] = Math.abs(p[i] - r.periodMs);
            r.jitter = r.periodMs > 0 ? median(dev) / r.periodMs : 1;
            r.regular = np >= 3 && r.jitter < 0.08;
        }
        return r;
    }

    /** Ruído de fundo: o menor entre a estimativa externa e o percentil 2 da própria banda. */
    public static float floorOf(float[] s, int n, double hint) {
        float[] c = Arrays.copyOf(s, n);
        Arrays.sort(c);
        float p = c[n / 50];
        return hint > 0 ? (float) Math.min(hint, p > 0 ? p * 1.15 : hint) : p * 1.15f;
    }

    static float[] smooth(float[] x, int n, int w) {
        float[] o = new float[n];
        double acc = 0;
        for (int i = 0; i < n; i++) {
            acc += x[i];
            if (i >= w) acc -= x[i - w];
            o[i] = (float) (acc / Math.min(w, i + 1));
        }
        return o;
    }

    public static double median(double[] v) {
        if (v.length == 0) return 0;
        double[] c = v.clone();
        Arrays.sort(c);
        return c.length % 2 == 1 ? c[c.length / 2] : (c[c.length / 2 - 1] + c[c.length / 2]) / 2;
    }
}
