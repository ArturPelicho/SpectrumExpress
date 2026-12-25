package pt.arturpelicho.spectrumexpress;

/** Uma fonte de sinal detetada pelo próprio telemóvel. */
final class Source {
    static final int HIST = 300;
    final String id;
    String name = "", type = "", freqText = "", details = "";
    double mhz, widthMHz;
    float level = -120, max = -200;
    long first = System.currentTimeMillis(), seen, updates;
    int slot = -1;
    final float[] hist = new float[HIST];
    int histPos, histCount;

    Source(String id) { this.id = id; }

    void update(float dbm) {
        level = dbm;
        max = Math.max(max, dbm);
        seen = System.currentTimeMillis();
        updates++;
        hist[histPos] = dbm;
        histPos = (histPos + 1) % HIST;
        if (histCount < HIST) histCount++;
    }

    float mean() {
        float s = 0;
        for (int i = 0; i < histCount; i++) s += hist[i];
        return histCount == 0 ? level : s / histCount;
    }

    /** Intervalo médio entre leituras, em ms. */
    double interval() { return updates < 2 ? 0 : (seen - first) / (double) (updates - 1); }

    boolean matches(String q) {
        return q.isEmpty() || (name + " " + type + " " + id + " " + freqText + " " + details).toLowerCase().contains(q);
    }
}
