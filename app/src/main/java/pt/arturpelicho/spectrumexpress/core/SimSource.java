package pt.arturpelicho.spectrumexpress.core;

import java.util.Random;

/** Sinais de demonstração: LoRa quase contínuo com pausas de 2 s, uma portadora e um sensor periódico. */
public final class SimSource {
    public static final double LORA = 433.375, CW = 433.920, SENSOR = 434.300;
    private final double fs;
    private final Random rnd = new Random(7);
    private long t;
    private double phL, phC, phS;
    public double bw = 62500;
    public int sf = 9;
    public double onS = 6, offS = 2, noise = 3;
    private double symStart;
    private long symIndex = -1;

    public SimSource(double fs) { this.fs = fs; }

    public void fill(byte[] iq, int samples, double centerMHz) {
        double fl = (LORA - centerMHz) * 1e6, fc = (CW - centerMHz) * 1e6, f3 = (SENSOR - centerMHz) * 1e6;
        double tsym = (1 << sf) / bw, dt = 1 / fs, tp = 2 * Math.PI;
        for (int i = 0; i < samples; i++, t++) {
            double s = t * dt, x = rnd.nextGaussian() * noise, y = rnd.nextGaussian() * noise;
            if (s % (onS + offS) < onS && Math.abs(fl) < fs / 2 - bw) {
                long k = (long) (s / tsym);
                if (k != symIndex) { symIndex = k; symStart = rnd.nextInt(1 << sf) / (double) (1 << sf); }
                double u = (s / tsym + symStart) % 1.0;
                phL = (phL + tp * (fl + bw * (u - 0.5)) * dt) % tp;
                x += 14 * Math.cos(phL); y += 14 * Math.sin(phL);
            }
            if (Math.abs(fc) < fs / 2) {
                phC = (phC + tp * fc * dt) % tp;
                x += 6 * Math.cos(phC); y += 6 * Math.sin(phC);
            }
            if (Math.abs(f3) < fs / 2 && s % 5 < 0.08 && ((long) (s * 2000) * 7919 % 5) < 3) {
                phS = (phS + tp * f3 * dt) % tp;
                x += 18 * Math.cos(phS); y += 18 * Math.sin(phS);
            }
            iq[2 * i] = q(x); iq[2 * i + 1] = q(y);
        }
    }

    private static byte q(double v) { return (byte) Math.max(0, Math.min(255, Math.round(v + 127.5))); }
}
