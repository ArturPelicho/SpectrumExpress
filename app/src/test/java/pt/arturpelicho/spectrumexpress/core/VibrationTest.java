package pt.arturpelicho.spectrumexpress.core;

import static org.junit.Assert.*;

import java.util.List;
import java.util.Random;
import org.junit.Test;

public class VibrationTest {
    @Test public void twoMachines() {
        int n = 1024; double fs = 417;
        Random r = new Random(3);
        float[][] c = new float[3][n];
        double[][] tones = {{23.7, 1.0, 0}, {47.4, 0.4, 1}, {71.1, 0.2, 0}, {94.8, 0.1, 2}, {61.3, 0.5, 2}};
        for (int i = 0; i < n; i++) {
            for (int k = 0; k < 3; k++) c[k][i] = (float) (r.nextGaussian() * 0.02 + (k == 2 ? 9.81 : 0));
            for (double[] t : tones) c[(int) t[2]][i] += t[1] * Math.sin(2 * Math.PI * t[0] * i / fs + t[0]);
        }
        float[] a = Vibration.spectrum(c, new Fft(n), Fft.hann(n));
        List<Vibration.Peak> p = Vibration.peaks(a, fs / n, 6, null, 24);
        List<Vibration.Source> s = Vibration.sources(p, fs / n, true);
        for (Vibration.Source x : s) System.out.println(x.f0 + " Hz amp=" + x.amp + " ordens=" + x.orders + " " + x.guess);
        assertEquals(2, s.size());
        assertEquals(23.7, s.get(0).f0, 0.05);
        assertEquals(4, s.get(0).peaks.size());
        assertEquals(61.3, s.get(1).f0, 0.05);
        assertEquals(1.0, p.get(0).amp, 0.1);
        assertEquals(0.5, s.get(1).amp, 0.06);
        // Com a própria máquina como referência não deve sobrar nada.
        assertEquals(0, Vibration.peaks(a, fs / n, 6, a, 24).size());
    }

    @Test public void quietGivesNothing() {
        Random r = new Random(5);
        float[][] c = new float[3][1024];
        for (float[] k : c) for (int i = 0; i < k.length; i++) k[i] = (float) (r.nextGaussian() * 0.02);
        List<Vibration.Peak> p = Vibration.peaks(Vibration.spectrum(c, new Fft(1024), Fft.hann(1024)), 0.4, 6, null, 24);
        assertEquals(0, p.size());
        assertEquals(1.73 * 0.02, Vibration.levels(c).rms, 0.003);
    }
}
