package pt.arturpelicho.spectrumexpress.core;

import java.util.Locale;

/** Sugere o tipo provável de uma fonte vista no SDR, com o motivo. É uma heurística, não uma identificação. */
public final class SignalClassifier {
    public static final class Guess {
        public final String type, confidence, why;
        Guess(String t, String c, String w) { type = t; confidence = c; why = w; }
    }

    public static Guess classify(double freqMHz, double bwHz, double spanHz, BurstStats b, LoRaDetector.Result lora) {
        if (b == null || b.bursts == 0)
            return new Guess("Sem sinal acima do ruído", "—", "Nada passou o limiar nesta banda.");
        String t = timing(b);
        if (lora != null && lora.found()) {
            String p = String.format(Locale.US, "Rampas LoRa com BW %.1f kHz e SF%d. ", lora.bw / 1000, lora.sf);
            if (b.duty > 0.5)
                return new Guess("LoRa a ocupar o canal", "alta",
                        p + t + "Ocupação anormal para LoRa: nó preso, repetidor em ciclo ou envio em massa.");
            return new Guess("LoRa (MeshCore, Meshtastic, LoRaWAN…)", "alta", p + t);
        }
        if (bwHz > spanHz * 0.7) {
            if (b.regular && b.duty < 0.1)
                return new Guess("Impulsos de banda larga periódicos", "média",
                        t + "Compatível com radar de antena rotativa ou com comutação elétrica.");
            return new Guess("Ruído de banda larga ou jammer", "média",
                    t + "Ocupa quase toda a janela: fonte comutada, motor, painel solar ou bloqueador.");
        }
        if (b.regular && b.periodMs > 50 && b.periodMs < 70 && bwHz < 20000)
            return new Guess("DMR (rádio digital TDMA)", "média", t + "Ciclo próximo dos 60 ms típicos do DMR.");
        if (b.duty > 0.95) {
            if (bwHz < 4000)
                return new Guess("Portadora contínua", "média",
                        "Risca estreita sem pausas: emissor preso ou espúria do próprio recetor. "
                                + "Muda a frequência central: se a risca se mexer, é do recetor.");
            return new Guess("Emissão contínua modulada", "média", t + "Ligação de áudio, vídeo ou dados sempre ativa.");
        }
        if (b.regular && b.onMs < 60 && b.periodMs >= 1500 && b.periodMs <= 13000 && b.duty < 0.03 && bwHz > 100000)
            return new Guess("Impulsos periódicos, tipo radar", "baixa", t + "Período típico de uma antena rotativa.");
        if (b.regular && b.duty > 0.4)
            return new Guess("Emissor com temporizador", "média",
                    t + "Pausas certas: telemetria, equipamento avariado ou limitador de emissão.");
        if (b.regular)
            return new Guess("Sensor ou telemetria periódica", "média", t + BandPlan.hint(freqMHz));
        if (b.onMs > 700 && bwHz < 30000)
            return new Guess("Voz ou dados em banda estreita", "média", t + "Rádio portátil, radioamador ou intercomunicador.");
        if (b.onMs < 700)
            return new Guess("Comando, alarme ou sensor", "baixa", t + BandPlan.hint(freqMHz));
        return new Guess("Emissão irregular", "baixa", t);
    }

    static String timing(BurstStats b) {
        if (b.duty > 0.98) return "Sempre ligado. ";
        String s = String.format(Locale.US, "Ligado %.0f%% do tempo, cerca de %s por emissão", b.duty * 100, ms(b.onMs));
        if (b.bursts > 1) s += ", pausa de " + ms(b.offMs);
        if (b.regular) s += ", repete a cada " + ms(b.periodMs);
        return s + ". ";
    }

    public static String ms(double v) {
        return v >= 1000 ? String.format(Locale.US, "%.2f s", v / 1000) : String.format(Locale.US, "%.0f ms", v);
    }
}
