package pt.arturpelicho.spectrumexpress.core;

/** Contexto das bandas mais comuns em Portugal/Europa. Resumo orientativo. */
public final class BandPlan {
    private static final Object[][] B = {
            {87.5, 108.0, "Rádio FM", ""},
            {108.0, 137.0, "Banda aeronáutica", ""},
            {144.0, 146.0, "Radioamador 2 m", ""},
            {156.0, 162.05, "VHF marítimo e AIS", ""},
            {380.0, 400.0, "TETRA de emergência", ""},
            {433.05, 434.79, "ISM/LPD 433, partilhada com radioamador", "Banda de comandos, alarmes, sensores e LoRa."},
            {430.0, 440.0, "Radioamador 70 cm", ""},
            {446.0, 446.2, "PMR446 (walkie-talkies)", ""},
            {470.0, 694.0, "TDT", ""},
            {863.0, 870.0, "SRD 868 (LoRa, alarmes, contadores)", "Banda de LoRa, alarmes e contadores."},
            {925.0, 960.0, "Rede móvel 900 (descida)", ""},
            {1088.0, 1092.0, "ADS-B (aviões)", ""},
            {1575.0, 1576.0, "GPS L1", ""},
    };

    public static String name(double mhz) {
        for (Object[] o : B) if (mhz >= (Double) o[0] && mhz <= (Double) o[1]) return (String) o[2] + lpd(mhz);
        return "Banda sem descrição";
    }

    public static String hint(double mhz) {
        for (Object[] o : B) if (mhz >= (Double) o[0] && mhz <= (Double) o[1]) return (String) o[3];
        return "";
    }

    static String lpd(double mhz) {
        int ch = (int) Math.round((mhz - 433.075) / 0.025) + 1;
        double c = 433.075 + (ch - 1) * 0.025;
        return ch >= 1 && ch <= 69 && Math.abs(c - mhz) < 0.004 ? ", canal LPD " + ch : "";
    }
}
