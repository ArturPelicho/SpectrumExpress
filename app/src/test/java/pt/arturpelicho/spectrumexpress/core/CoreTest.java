package pt.arturpelicho.spectrumexpress.core;

import static org.junit.Assert.*;

import org.junit.Test;

public class CoreTest {
    static final double FS = 2_000_000;

    static SpectrumEngine.Analysis run(SimSource s, double sel, double width, double seconds) {
        SpectrumEngine e = new SpectrumEngine(FS, db -> { });
        e.tune(433.625);
        e.select(sel, width);
        int n = SpectrumEngine.N * 24;
        byte[] iq = new byte[n * 2];
        SpectrumEngine.Analysis a = null;
        double t = 0, next = 1;
        while (t < seconds) {
            s.fill(iq, n, 433.625);
            e.feed(iq, n);
            t += n / FS;
            if (t > next) { a = e.analyse(6); next += 1; }
        }
        return a;
    }

    @Test public void loraWithTwoSecondPauses() {
        SpectrumEngine.Analysis a = run(new SimSource(FS), 433.375, 62500, 38);
        System.out.println(a.guess.type + " | " + a.guess.why + " bw=" + a.bwHz + " f=" + a.peakMHz);
        assertTrue(a.guess.type.startsWith("LoRa a ocupar"));
        assertEquals(62500, a.lora.bw, 1);
        assertEquals(9, a.lora.sf);
        assertEquals(2000, a.stats.offMs, 60);
        assertEquals(8000, a.stats.periodMs, 60);
        assertEquals(433.375, a.peakMHz, 0.01);
    }

    @Test public void diagnosisSurvivesThePause() {
        // 31,9 s: a análise cai no fim de uma pausa de 2 s.
        SpectrumEngine.Analysis a = run(new SimSource(FS), 433.375, 62500, 31.95);
        assertTrue(a.guess.type, a.guess.type.startsWith("LoRa a ocupar"));
        assertEquals(62500, a.bwHz, 5000);
    }

    @Test public void allLoraModes() {
        int ok = 0, tot = 0;
        for (double bw : LoRaDetector.BWS) for (int sf = 7; sf <= 11; sf++) {
            SimSource s = new SimSource(FS);
            s.bw = bw; s.sf = sf; s.onS = 100;
            byte[] iq = new byte[800000];
            s.fill(iq, 400000, 433.625);
            LoRaDetector.Result r = LoRaDetector.detect(iq, 400000, FS, -250000);
            tot++;
            if (r.found() && r.bw == bw && r.sf == sf) ok++;
            else System.out.println("falhou bw=" + bw + " sf=" + sf + " -> " + r.bw + "/" + r.sf + " " + r.score);
        }
        System.out.println("LoRa " + ok + "/" + tot);
        assertEquals(tot, ok);
    }

    @Test public void carrierAndNoiseAreNotLora() {
        SimSource s = new SimSource(FS);
        byte[] iq = new byte[800000];
        s.onS = 0; s.offS = 10;
        s.fill(iq, 400000, 433.625);
        float n = LoRaDetector.detect(iq, 400000, FS, -250000).score, c = LoRaDetector.detect(iq, 400000, FS, 295000).score;
        System.out.println("ruido=" + n + " portadora=" + c);
        assertTrue(n < 0.2 && c < 0.25);
    }

    @Test public void carrier() {
        SpectrumEngine.Analysis a = run(new SimSource(FS), 433.920, 25000, 6);
        System.out.println(a.guess.type + " bw=" + a.bwHz);
        assertEquals("Portadora contínua", a.guess.type);
        assertEquals(433.92, a.peakMHz, 0.003);
    }

    @Test public void periodicSensor() {
        SpectrumEngine.Analysis a = run(new SimSource(FS), 434.300, 25000, 32);
        System.out.println(a.guess.type + " | " + a.guess.why);
        assertEquals("Sensor ou telemetria periódica", a.guess.type);
        assertEquals(5000, a.stats.periodMs, 50);
    }

    @Test public void emptyBand() {
        SpectrumEngine.Analysis a = run(new SimSource(FS), 434.1, 25000, 8);
        System.out.println(a.guess.type);
        assertEquals(0, a.stats.bursts);
    }

    @Test public void channels() {
        assertEquals(806.0, CellFreq.lte(6300).mhz, 0.01);
        assertEquals("B20", CellFreq.lte(6300).band);
        assertEquals("B3", CellFreq.lte(1300).band);
        assertEquals("n78", CellFreq.nr(640000).band);
        assertEquals(3600, CellFreq.nr(640000).mhz, 0.01);
        assertEquals("n28", CellFreq.nr(154570).band);
        assertEquals(947.6, CellFreq.gsm(63).mhz, 0.01);
        assertEquals(942.0, CellFreq.umts(3010).mhz, 0.01);
        assertTrue(BandPlan.name(433.375).contains("LPD 13"));
        assertTrue(Versions.compare("v1.0.10", "1.0.9") > 0);
        assertEquals(0, Versions.compare("v1.0", "1.0.0"));
    }
}
