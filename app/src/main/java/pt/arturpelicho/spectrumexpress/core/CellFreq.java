package pt.arturpelicho.spectrumexpress.core;

/** Converte números de canal móvel (ARFCN) em banda e frequência de descida (MHz). */
public final class CellFreq {
    public final String band;
    public final double mhz;
    CellFreq(String b, double f) { band = b; mhz = f; }

    // banda, primeiro EARFCN, último, frequência de descida inicial
    private static final double[][] LTE = {
            {1, 0, 599, 2110}, {2, 600, 1199, 1930}, {3, 1200, 1949, 1805}, {4, 1950, 2399, 2110},
            {5, 2400, 2649, 869}, {7, 2750, 3449, 2620}, {8, 3450, 3799, 925}, {12, 5010, 5179, 729},
            {13, 5180, 5279, 746}, {17, 5730, 5849, 734}, {20, 6150, 6449, 791}, {28, 9210, 9659, 758},
            {32, 9920, 10359, 1452}, {38, 37750, 38249, 2570}, {40, 38650, 39649, 2300},
            {41, 39650, 41589, 2496}, {42, 41590, 43589, 3400}, {43, 43590, 45589, 3600}};

    public static CellFreq lte(int n) {
        for (double[] b : LTE) if (n >= b[1] && n <= b[2]) return new CellFreq("B" + (int) b[0], b[3] + 0.1 * (n - b[1]));
        return null;
    }

    public static CellFreq nr(int n) {
        if (n <= 0 || n > 3279165) return null;
        double f = n < 600000 ? n * 0.005 : n < 2016667 ? 3000 + (n - 600000) * 0.015 : 24250.08 + (n - 2016667) * 0.06;
        String b = f >= 758 && f <= 803 ? "n28" : f > 803 && f <= 821 ? "n20" : f >= 925 && f <= 960 ? "n8"
                : f >= 1805 && f <= 1880 ? "n3" : f >= 2110 && f <= 2170 ? "n1" : f >= 2570 && f < 2620 ? "n38"
                : f >= 2620 && f <= 2690 ? "n7" : f >= 3300 && f <= 3800 ? "n78" : f >= 24250 ? "mmWave" : "NR";
        return new CellFreq(b, f);
    }

    public static CellFreq umts(int n) {
        if (n >= 10562 && n <= 10838) return new CellFreq("U2100", n / 5.0);
        if (n >= 2937 && n <= 3088) return new CellFreq("U900", 340 + n / 5.0);
        return null;
    }

    public static CellFreq gsm(int n) {
        if (n >= 0 && n <= 124) return new CellFreq("G900", 935 + 0.2 * n);
        if (n >= 975 && n <= 1023) return new CellFreq("G900", 935 + 0.2 * (n - 1024));
        if (n >= 512 && n <= 885) return new CellFreq("G1800", 1805.2 + 0.2 * (n - 512));
        return null;
    }
}
