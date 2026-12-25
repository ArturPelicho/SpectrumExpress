package pt.arturpelicho.spectrumexpress;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

import pt.arturpelicho.spectrumexpress.core.SimSource;
import pt.arturpelicho.spectrumexpress.core.SpectrumEngine;

/** Lê IQ de um servidor rtl_tcp (driver USB no telemóvel ou outro computador) ou do simulador. */
final class RtlTcp extends Thread {
    interface Events { void state(String s, boolean connected); }

    static final int BLOCK = SpectrumEngine.N * 24;
    private final String host;
    private final int port;
    private final SpectrumEngine engine;
    private final Events ev;
    private volatile boolean run = true;
    private volatile double wanted;
    private volatile int gain = -1;   // décimas de dB; -1 = automático
    private volatile Socket socket;

    /** host nulo = simulação. */
    RtlTcp(String host, int port, SpectrumEngine e, double center, int gain, Events ev) {
        super("sdr");
        this.host = host; this.port = port; this.engine = e; this.wanted = center; this.gain = gain; this.ev = ev;
    }

    void tune(double mhz) { wanted = mhz; }
    void gain(int g) { gain = g; }

    void close() {
        run = false;
        interrupt();
        Socket s = socket;
        // Fechar um socket não pode ser feito na thread principal.
        if (s != null) new Thread(() -> { try { s.close(); } catch (IOException ignored) { } }).start();
    }

    @Override public void run() {
        try {
            if (host == null) simulate(); else network();
        } catch (IOException | RuntimeException e) {
            if (run) ev.state("Ligação perdida: " + e.getMessage(), false);
        } catch (InterruptedException ignored) { }
    }

    private void simulate() throws InterruptedException {
        ev.state("SIMULAÇÃO, não são sinais reais", true);
        SimSource sim = new SimSource(engine.fs);
        byte[] iq = new byte[BLOCK * 2];
        long start = System.nanoTime(), done = 0;
        engine.tune(wanted);
        while (run) {
            if (engine.center() != wanted) engine.tune(wanted);
            sim.fill(iq, BLOCK, wanted);
            engine.feed(iq, BLOCK);
            done += BLOCK;
            long wait = (long) (done / engine.fs * 1000) - (System.nanoTime() - start) / 1_000_000;
            if (wait > 0) Thread.sleep(wait);
        }
    }

    private void network() throws IOException {
        ev.state("A ligar a " + host + ":" + port + "…", false);
        Socket s = connect();
        try {
            s.setSoTimeout(8000);
            s.setReceiveBufferSize(1 << 20);
            DataInputStream in = new DataInputStream(s.getInputStream());
            OutputStream out = s.getOutputStream();
            byte[] h = new byte[12];
            in.readFully(h);
            if (h[0] != 'R' || h[1] != 'T' || h[2] != 'L' || h[3] != '0') throw new IOException("o servidor não responde como rtl_tcp");
            int tuner = h[7] & 0xff;
            String[] names = {"desconhecido", "E4000", "FC0012", "FC0013", "FC2580", "R820T", "R828D"};
            cmd(out, 0x02, (int) engine.fs);
            cmd(out, 0x01, (int) Math.round(wanted * 1e6));
            int g = gain;
            applyGain(out, g);
            engine.tune(wanted);
            ev.state("Ligado, sintonizador " + (tuner < names.length ? names[tuner] : "?"), true);
            byte[] iq = new byte[BLOCK * 2];
            int drop = 8;
            while (run) {
                in.readFully(iq);
                if (gain != g) { g = gain; applyGain(out, g); }
                if (engine.center() != wanted) {
                    cmd(out, 0x01, (int) Math.round(wanted * 1e6));
                    engine.tune(wanted);
                    drop = 8;   // ~200 ms de dados ainda da frequência anterior
                }
                if (drop > 0) { drop--; continue; }
                engine.feed(iq, BLOCK);
            }
        } finally { s.close(); }
    }

    private Socket connect() throws IOException {
        IOException last = null;
        for (int i = 0; i < 6 && run; i++) {   // o driver demora um pouco a abrir a porta
            Socket s = new Socket();
            socket = s;
            try { s.connect(new InetSocketAddress(host, port), 4000); return s; }
            catch (IOException e) {
                last = e;
                s.close();
                try { Thread.sleep(500); } catch (InterruptedException x) { throw new IOException("cancelado"); }
            }
        }
        throw last != null ? last : new IOException("cancelado");
    }

    private static void applyGain(OutputStream o, int g) throws IOException {
        cmd(o, 0x03, g < 0 ? 0 : 1);
        if (g >= 0) cmd(o, 0x04, g);
    }

    private static void cmd(OutputStream o, int c, int v) throws IOException {
        o.write(new byte[]{(byte) c, (byte) (v >>> 24), (byte) (v >>> 16), (byte) (v >>> 8), (byte) v});
        o.flush();
    }
}
