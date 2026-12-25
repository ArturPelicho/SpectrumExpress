package pt.arturpelicho.spectrumexpress.core;

public final class Versions {
    /** Compara "v1.2.10" com "1.2.9": > 0 se a for mais recente. */
    public static int compare(String a, String b) {
        int[] x = parse(a), y = parse(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int d = Integer.compare(i < x.length ? x[i] : 0, i < y.length ? y[i] : 0);
            if (d != 0) return d;
        }
        return 0;
    }

    private static int[] parse(String s) {
        String[] p = s.replaceAll("[^0-9.]", "").split("\\.");
        int[] r = new int[p.length];
        for (int i = 0; i < p.length; i++) r[i] = p[i].isEmpty() ? 0 : Integer.parseInt(p[i]);
        return r;
    }
}
