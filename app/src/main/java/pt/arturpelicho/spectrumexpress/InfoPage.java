package pt.arturpelicho.spectrumexpress;

import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.Locale;

import pt.arturpelicho.spectrumexpress.core.Versions;

final class InfoPage extends Page {
    private TextView msg, install;
    private Updater.Release found;
    private boolean busy;

    InfoPage(MainActivity a) { super(a); }

    @SuppressWarnings("deprecation")
    private String version() {
        try { return act.getPackageManager().getPackageInfo(act.getPackageName(), 0).versionName; }
        catch (Exception e) { return "0"; }
    }

    @Override View build() {
        LinearLayout l = Ui.column(act);
        int p = Ui.dp(act, 16);
        l.setPadding(p, p, p, p);
        l.addView(Ui.text(act, "SpectrumExpress", 24, Ui.TEXT));
        l.addView(Ui.text(act, "Versão " + version(), 15, Ui.DIM));
        l.addView(Ui.button(act, "Procurar updates", v -> check()));
        install = Ui.button(act, "Descarregar e instalar", v -> install());
        Ui.mark(install, true);
        install.setVisibility(View.GONE);
        l.addView(install);
        msg = Ui.text(act, "", 15, Ui.ACCENT);
        msg.setPadding(0, p / 2, 0, p / 2);
        l.addView(msg);
        l.addView(Ui.button(act, "Abrir página no GitHub", v -> {
            try { act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/" + Updater.REPO))); }
            catch (Exception e) { act.toast("github.com/" + Updater.REPO); }
        }));
        String[][] t = {
                {"Como usar", "Dois dedos ampliam o waterfall, arrastar desloca, dois toques repõem. Tocar num sinal ou numa linha da lista abre o detalhe e permite isolar essa fonte."},
                {"Wi-Fi", "O telemóvel não dá acesso ao espectro bruto. O gráfico é reconstruído a partir da frequência, largura e intensidade de cada rede. Ruído que não seja Wi-Fi não aparece aqui."},
                {"Bluetooth e rede móvel", "O waterfall é por fonte: cada coluna é um dispositivo ou célula. O Android não diz em que canal chegou cada pacote Bluetooth e só mostra as células que o modem decide comunicar."},
                {"Vibração", "O acelerómetro lê normalmente até 200 a 250 Hz. Para frequências mais altas usa o microfone. Guarda o fundo com a máquina parada para ver só o que ela acrescenta. Uma capa mole abafa as vibrações."},
                {"SDR USB", "Com uma pen RTL-SDR vês o espectro real de 24 a 1766 MHz, em janelas de 2 MHz. Os níveis são relativos (dBFS) e não estão calibrados."},
                {"Tipo de fonte", "É uma sugestão com base em medidas e no que cada aparelho anuncia. Confirma antes de tirar conclusões."},
                {"Privacidade", "Tudo é analisado no telemóvel. A app só usa a internet para procurar updates e para ligar ao servidor rtl_tcp que indicares."}};
        for (String[] s : t) {
            TextView h = Ui.text(act, s[0], 16, Ui.TEXT);
            h.setPadding(0, p, 0, p / 4);
            l.addView(h);
            l.addView(Ui.text(act, s[1], 14, Ui.DIM));
        }
        ScrollView sv = new ScrollView(act);
        sv.addView(l);
        return sv;
    }

    private void check() {
        if (busy) return;
        busy = true;
        msg.setText("A procurar…");
        install.setVisibility(View.GONE);
        new Thread(() -> {
            String text;
            Updater.Release r = null;
            try {
                r = Updater.latest();
                if (Versions.compare(r.version, version()) > 0)
                    text = String.format(Locale.US, "Há uma versão nova: %s (%.1f MB)\n%s", r.version, r.size / 1e6, r.notes);
                else { text = "Já tens a versão mais recente (" + version() + ")."; r = null; }
            } catch (Exception e) { text = "Não foi possível procurar: " + e.getMessage(); r = null; }
            final String s = text;
            final Updater.Release f = r;
            ui.post(() -> { busy = false; found = f; msg.setText(s); install.setVisibility(f == null ? View.GONE : View.VISIBLE); });
        }).start();
    }

    private void install() {
        if (found == null || busy) return;
        if (!act.getPackageManager().canRequestPackageInstalls()) {
            act.toast("Autoriza a instalação a partir desta app e volta a carregar em instalar.");
            try { act.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + act.getPackageName()))); }
            catch (Exception e) { act.toast("Abre as definições de apps e autoriza a instalação."); }
            return;
        }
        busy = true;
        Updater.Release r = found;
        new Thread(() -> {
            String s;
            try {
                int[] last = {-1};
                File f = Updater.download(act, r, pc -> {
                    if (pc != last[0]) { last[0] = pc; ui.post(() -> msg.setText("A descarregar… " + pc + "%")); }
                });
                Updater.install(act, f);
                s = "Confirma a instalação na janela do Android.";
            } catch (Exception e) { s = "O update falhou: " + e.getMessage(); }
            final String t = s;
            ui.post(() -> { busy = false; msg.setText(t); });
        }).start();
    }
}
