package pt.arturpelicho.spectrumexpress.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Análise de sinais físicos: espectro de amplitude, picos e separação em fontes por famílias de harmónicos. */
public final class Vibration {
    public static final class Peak {
        public double hz, amp;
        Peak(double h, double a) { hz = h; amp = a; }
    }

    public static final class Source {
        public double f0, amp;
        public final List<Peak> peaks = new ArrayList<>();
        /** Ordem de cada pico face à fundamental. */
        public final List<Integer> orders = new ArrayList<>();
        public String guess;
    }

    public static final class Levels { public double rms, peak, crest, kurtosis; }

    /** Amplitude (valor de pico da sinusoide) por bin. Junta os canais pela raiz da soma dos quadrados. */
    public static float[] spectrum(float[][] ch, Fft fft, float[] win) {
        int n = fft.n;
        double[] sum = new double[n / 2];
        float[] re = new float[n], im = new float[n];
        for (float[] c : ch) {
            double m = 0;
            for (int i = 0; i < n; i++) m += c[i];
            m /= n;
            for (int i = 0; i < n; i++) { re[i] = (float) ((c[i] - m) * win[i]); im[i] = 0; }
            fft.transform(re, im);
            for (int i = 0; i < n / 2; i++) sum[i] += re[i] * re[i] + im[i] * im[i];
        }
        float[] a = new float[n / 2];
        for (int i = 1; i < n / 2; i++) a[i] = (float) (Math.sqrt(sum[i]) * 4 / n);   // 2/n, e 2 da janela de Hann
        return a;
    }

    public static Levels levels(float[][] ch) {
        Levels l = new Levels();
        int n = ch[0].length;
        double[] m = new double[ch.length];
        for (int c = 0; c < ch.length; c++) { for (float v : ch[c]) m[c] += v; m[c] /= n; }
        double s2 = 0, s4 = 0;
        for (int i = 0; i < n; i++) {
            double q = 0;
            for (int c = 0; c < ch.length; c++) { double d = ch[c][i] - m[c]; q += d * d; }
            s2 += q; s4 += q * q;
            l.peak = Math.max(l.peak, Math.sqrt(q));
        }
        l.rms = Math.sqrt(s2 / n);
        l.crest = l.rms > 0 ? l.peak / l.rms : 0;
        l.kurtosis = s2 > 0 ? (s4 / n) / ((s2 / n) * (s2 / n)) : 0;
        return l;
    }

    public static List<Peak> peaks(float[] a, double df, double ratio, float[] ref, int max) {
        int n = a.length, w = Math.max(12, n / 40);
        List<Peak> out = new ArrayList<>();
        float[] tmp = new float[2 * w + 1];
        for (int i = 2; i < n - 2; i++) {
            if (!(a[i] > a[i - 1] && a[i] >= a[i + 1] && a[i] > a[i - 2] && a[i] > a[i + 2])) continue;
            int k = 0;
            for (int j = Math.max(1, i - w); j <= Math.min(n - 1, i + w); j++) tmp[k++] = a[j];
            Arrays.sort(tmp, 0, k);
            if (a[i] < tmp[k / 2] * ratio || a[i] <= 0) continue;
            if (ref != null && a[i] < Math.max(ref[i], Math.max(ref[i - 1], ref[i + 1])) * 2) continue;
            double x = Math.log(a[i - 1] + 1e-20), y = Math.log(a[i]), z = Math.log(a[i + 1] + 1e-20);
            double den = x - 2 * y + z, d = den == 0 ? 0 : 0.5 * (x - z) / den;
            out.add(new Peak((i + d) * df, Math.exp(y - 0.25 * (x - z) * d)));
        }
        Collections.sort(out, (p, q) -> Double.compare(q.amp, p.amp));
        return new ArrayList<>(out.subList(0, Math.min(max, out.size())));
    }

    /** Agrupa picos que são múltiplos da mesma fundamental; cada grupo é uma fonte provável. */
    public static List<Source> sources(List<Peak> in, double df, boolean mechanical) {
        List<Peak> left = new ArrayList<>(in);
        List<Source> out = new ArrayList<>();
        while (!left.isEmpty()) {
            Source best = null;
            double bestScore = 0;
            for (Peak c : left) {
                Source s = new Source();
                s.f0 = c.hz;
                int maxOrder = 0;
                double score = 0;
                for (Peak p : left) {
                    int k = (int) Math.round(p.hz / c.hz);
                    if (k < 1 || k > 12) continue;
                    if (Math.abs(p.hz - k * c.hz) > Math.max(0.6 * df, 0.004 * p.hz)) continue;
                    s.peaks.add(p); s.orders.add(k);
                    maxOrder = Math.max(maxOrder, k);
                    score += p.amp;
                }
                if (s.peaks.size() >= 3 && s.peaks.size() < maxOrder * 0.5) continue;
                if (s.peaks.size() == 2 && maxOrder > 3) continue;
                if (score > bestScore) { bestScore = score; best = s; }
            }
            if (best == null) {
                best = new Source();
                Peak p = left.get(0);
                best.f0 = p.hz; best.peaks.add(p); best.orders.add(1);
            }
            left.removeAll(best.peaks);
            double e = 0;
            for (Peak p : best.peaks) e += p.amp * p.amp;
            best.amp = Math.sqrt(e);
            best.guess = guess(best, mechanical);
            out.add(best);
        }
        Collections.sort(out, (p, q) -> Double.compare(q.amp, p.amp));
        return out;
    }

    static String guess(Source s, boolean mechanical) {
        double f = s.f0;
        String rpm = f > 1000 ? "agudo demais para ser rotação direta" : String.format(Locale.US, "%.0f rpm se for 1 impulso por volta", f * 60);
        double lo = Double.MAX_VALUE;
        for (Peak p : s.peaks) lo = Math.min(lo, p.hz);
        if (Math.abs(f - 50) < 0.7) return "50 Hz: rede elétrica ou motor síncrono";
        if (Math.abs(f - 100) < 1.0) return "100 Hz: transformador ou motor alimentado pela rede";
        if (!mechanical) return s.peaks.size() >= 3 ? "Tom com harmónicos, " + rpm : "Tom isolado";
        if (f < 5) return "Movimento lento, balanço ou apoio pouco firme";
        if (f > 46 && f < 49.9 || f > 23 && f < 24.99) return "Perto da rotação de motor de indução, " + rpm;
        if (s.peaks.size() >= 3) {
            double a1 = 0, a2 = 0;
            for (int i = 0; i < s.peaks.size(); i++) {
                if (s.orders.get(i) == 1) a1 = s.peaks.get(i).amp;
                if (s.orders.get(i) == 2) a2 = s.peaks.get(i).amp;
            }
            return (a2 > a1 ? "Rotação com 2.ª ordem forte (possível desalinhamento), " : "Rotação com harmónicos (folga, engrenagem ou combustão), ") + rpm;
        }
        return "Rotação ou desequilíbrio, " + rpm;
    }
}
