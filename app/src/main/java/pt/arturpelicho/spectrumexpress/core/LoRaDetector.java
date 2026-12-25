package pt.arturpelicho.spectrumexpress.core;

import java.util.Arrays;

/**
 * Procura modulação LoRa (rampas de frequência). Para cada largura de banda e SF multiplica o
 * sinal pela rampa inversa: se os parâmetros estiverem certos, a energia concentra-se numa só risca.
 */
public final class LoRaDetector {
    public static final double[] BWS = {62500, 125000, 250000, 500000};
    public static final float THRESHOLD = 0.30f;

    public static final class Result {
        public double bw;
        public int sf;
        /** 0..1: fração da energia concentrada numa risca. */
        public float score;
        public boolean inverted;
        public boolean found() { return score >= THRESHOLD; }
    }

    private static final Fft[] FFTS = new Fft[13];

    private static synchronized Fft fft(int sf) {
        if (FFTS[sf] == null) FFTS[sf] = new Fft(1 << sf);
        return FFTS[sf];
    }

    /** iq: bytes sem sinal intercalados (formato RTL-SDR); offsetHz: centro do sinal face ao centro da captura. */
    public static Result detect(byte[] iq, int samples, double fs, double offsetHz) {
        Result best = new Result();
        for (double bw : BWS) {
            int m = (int) Math.round(fs / bw);
            if (m < 1 || Math.abs(fs / m - bw) > bw * 0.001) continue;
            int n = samples / m;
            float[] re = new float[n], im = new float[n];
            decimate(iq, fs, offsetHz, m, n, re, im);
            for (int sf = 7; sf <= 12; sf++) {
                for (int inv = 0; inv < 2; inv++) {
                    float s = score(re, im, n, sf, inv == 1);
                    // (BW, SF) e (BW/2, SF-2) têm a mesma inclinação: em empate vence a banda maior.
                    boolean sameSlope = best.sf > 0 && inv == (best.inverted ? 1 : 0)
                            && Math.abs((bw * bw / (1 << sf)) / (best.bw * best.bw / (1 << best.sf)) - 1) < 0.01;
                    if (s > best.score || (sameSlope && bw > best.bw && s > THRESHOLD && s > best.score * 0.5f)) {
                        best.score = s; best.bw = bw; best.sf = sf; best.inverted = inv == 1;
                    }
                }
            }
        }
        return best;
    }

    private static void decimate(byte[] iq, double fs, double off, int m, int n, float[] re, float[] im) {
        double w = -2 * Math.PI * off / fs;
        double sr = Math.cos(w), si = Math.sin(w), cr = 1, ci = 0;
        int p = 0;
        for (int i = 0; i < n; i++) {
            double ar = 0, ai = 0;
            for (int k = 0; k < m; k++) {
                double x = (iq[p++] & 0xff) - 127.5, y = (iq[p++] & 0xff) - 127.5;
                ar += x * cr - y * ci;
                ai += x * ci + y * cr;
                double t = cr * sr - ci * si;
                ci = cr * si + ci * sr;
                cr = t;
            }
            double g = 1.5 - 0.5 * (cr * cr + ci * ci);
            cr *= g; ci *= g;
            re[i] = (float) ar; im[i] = (float) ai;
        }
    }

    private static float score(float[] re, float[] im, int n, int sf, boolean inverted) {
        int size = 1 << sf;
        int symbols = Math.min(24, n / size - 1);
        if (symbols < 2) return 0;
        Fft fft = fft(sf);
        float[] cr = new float[size], ci = new float[size];
        for (int i = 0; i < size; i++) {
            double ph = Math.PI * ((double) i * i / size - i);
            cr[i] = (float) Math.cos(ph);
            ci[i] = (float) (inverted ? Math.sin(ph) : -Math.sin(ph));
        }
        float[] a = new float[size], b = new float[size], out = new float[symbols];
        int start = Math.max(0, (n - (symbols + 1) * size) / 2);
        for (int s = 0; s < symbols; s++) {
            float top = 0;
            for (int q = 0; q < 4; q++) {
                int o = start + s * size + q * size / 4;
                double e = 0;
                for (int i = 0; i < size; i++) {
                    float x = re[o + i], y = im[o + i];
                    e += x * x + y * y;
                    a[i] = x * cr[i] - y * ci[i];
                    b[i] = x * ci[i] + y * cr[i];
                }
                if (e <= 0) continue;
                fft.transform(a, b);
                float mx = 0;
                for (int i = 0; i < size; i++) {
                    float p = a[i] * a[i] + b[i] * b[i];
                    if (p > mx) mx = p;
                }
                top = Math.max(top, (float) (mx / (e * size)));
            }
            out[s] = top;
        }
        Arrays.sort(out);
        return out[symbols / 2];
    }
}
