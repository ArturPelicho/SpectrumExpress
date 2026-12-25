package pt.arturpelicho.spectrumexpress;

import android.app.AlertDialog;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Base dos separadores Wi-Fi, Bluetooth e Móvel: waterfall, filtros, lista e detalhe de cada fonte. */
abstract class SourcePage extends Page {
    final Map<String, Source> all = new LinkedHashMap<>();
    final List<Source> shown = new ArrayList<>();
    WaterfallView wf;
    TextView status;
    String query = "";
    int minLevel = -120;
    String isolated;
    private final Adapter adapter = new Adapter();
    private String[] slots;
    private boolean visible;
    private TextView clearIso;

    SourcePage(MainActivity a) { super(a); }

    abstract View controls();
    abstract void start();
    abstract void stop();
    /** Chamado uma vez por segundo enquanto visível. */
    abstract void tick();
    abstract long expiryMs();
    boolean inBand(Source s) { return true; }
    abstract String pageName();

    @Override View build() {
        LinearLayout root = Ui.column(act);
        root.addView(Ui.scrollRow(act, controls()));
        wf = new WaterfallView(act);
        wf.setRange(-110, -30, "dBm");
        root.addView(wf, Ui.weight(1.1f));
        status = Ui.text(act, "", 13, Ui.DIM);
        status.setPadding(Ui.dp(act, 10), Ui.dp(act, 4), Ui.dp(act, 10), Ui.dp(act, 2));
        root.addView(status);

        LinearLayout f = Ui.row(act);
        EditText q = new EditText(act);
        q.setHint("Filtrar por nome, tipo, id…");
        q.setTextColor(Ui.TEXT);
        q.setHintTextColor(0xFF6F8396);
        q.setTextSize(14);
        q.setSingleLine(true);
        q.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable e) { query = e.toString().trim().toLowerCase(); refresh(); }
        });
        f.addView(q, Ui.grow());
        clearIso = Ui.button(act, "Ver todas", v -> { isolated = null; wf.clearSelection(); refresh(); });
        clearIso.setVisibility(View.GONE);
        f.addView(clearIso);
        f.addView(Ui.button(act, "CSV", v -> act.saveCsv(pageName() + ".csv", csv())));
        root.addView(f);

        LinearLayout m = Ui.row(act);
        TextView ml = Ui.text(act, "Mín. −120 dBm", 13, Ui.DIM);
        ml.setMinWidth(Ui.dp(act, 110));
        ml.setPadding(Ui.dp(act, 10), 0, 0, 0);
        SeekBar sb = new SeekBar(act);
        sb.setMax(90);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                minLevel = -120 + p;
                ml.setText("Mín. −" + (-minLevel) + " dBm");
                refresh();
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        m.addView(ml);
        m.addView(sb, Ui.grow());
        root.addView(m);

        ListView list = new ListView(act);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> { if (i < shown.size()) detail(shown.get(i)); });
        root.addView(list, Ui.weight(1));
        ready();
        return root;
    }

    /** Configuração do waterfall depois de criado. */
    void ready() { }

    private final Runnable loop = new Runnable() {
        @Override public void run() {
            if (!visible) return;
            tick();
            refresh();
            ui.postDelayed(this, 1000);
        }
    };

    @Override void onShow() { if (visible) return; visible = true; start(); ui.post(loop); }
    @Override void onHide() { if (!visible) return; visible = false; ui.removeCallbacks(loop); stop(); }

    Source get(String id) {
        Source s = all.get(id);
        if (s == null) { s = new Source(id); all.put(id, s); }
        return s;
    }

    boolean fresh(Source s) { return System.currentTimeMillis() - s.seen < expiryMs(); }

    boolean passes(Source s) {
        return fresh(s) && inBand(s) && s.level >= minLevel && s.matches(query) && (isolated == null || isolated.equals(s.id));
    }

    void refresh() {
        shown.clear();
        for (Source s : all.values()) if (passes(s)) shown.add(s);
        Collections.sort(shown, (a, b) -> Float.compare(b.level, a.level));
        if (clearIso != null) clearIso.setVisibility(isolated == null ? View.GONE : View.VISIBLE);
        adapter.notifyDataSetChanged();
    }

    // ---- modo por fonte: cada uma fica sempre na mesma coluna ----
    void useSlots(int n) {
        slots = new String[n];
        wf.setColumns(new String[n]);
        wf.setOnPick(x -> {
            int i = (int) x;
            if (i < 0 || i >= slots.length || slots[i] == null) return;
            Source s = all.get(slots[i]);
            if (s != null) detail(s);
        });
    }

    void pushSlots() {
        float[] row = new float[slots.length];
        java.util.Arrays.fill(row, -140);
        String[] names = new String[slots.length];
        for (int i = 0; i < slots.length; i++) {
            Source s = slots[i] == null ? null : all.get(slots[i]);
            if (s != null && !fresh(s) && System.currentTimeMillis() - s.seen > 4 * expiryMs()) {
                s.slot = -1; slots[i] = null; wf.clearColumn(i);
            }
        }
        List<Source> byLevel = new ArrayList<>();
        for (Source s : all.values()) if (passes(s)) byLevel.add(s);
        Collections.sort(byLevel, (a, b) -> Float.compare(b.level, a.level));
        for (Source s : byLevel) {
            for (int i = 0; s.slot < 0 && i < slots.length; i++)
                if (slots[i] == null) { slots[i] = s.id; s.slot = i; }
            if (s.slot >= 0) { row[s.slot] = s.level; names[s.slot] = s.name; }
        }
        for (int i = 0; i < slots.length; i++) if (names[i] == null) names[i] = "";
        for (int i = 0; i < slots.length; i++) if (row[i] < -139) names[i] = null;
        wf.setColumns(names);
        wf.push(row);
    }

    void isolate(Source s) {
        isolated = s.id;
        if (slots != null) { if (s.slot >= 0) wf.setSelection(s.slot + 0.5, 1); }
        else wf.setSelection(s.mhz, s.widthMHz);
        refresh();
    }

    void detail(Source s) {
        LinearLayout box = Ui.column(act);
        int p = Ui.dp(act, 18);
        box.setPadding(p, p / 2, p, 0);
        TextView big = Ui.text(act, "", 34, Ui.ACCENT);
        TextView info = Ui.text(act, "", 14, Ui.TEXT);
        info.setTextIsSelectable(true);
        HistoryView hv = new HistoryView(act, s);
        TextView sound = Ui.button(act, "Som para localizar", null);
        box.addView(big);
        box.addView(hv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(act, 110)));
        box.addView(sound);
        box.addView(info);
        ScrollView sv = new ScrollView(act);
        sv.addView(box);
        final boolean[] on = {false, true};
        ToneGenerator[] tone = {null};
        sound.setOnClickListener(v -> {
            on[0] = !on[0];
            Ui.mark(sound, on[0]);
            if (on[0] && tone[0] == null) {
                try { tone[0] = new ToneGenerator(AudioManager.STREAM_MUSIC, 70); } catch (RuntimeException e) { on[0] = false; }
            }
        });
        Runnable upd = new Runnable() {
            @Override public void run() {
                if (!on[1]) return;
                boolean f = fresh(s);
                big.setText(f ? String.format(Locale.US, "%.0f dBm", s.level) : "sem sinal");
                info.setText(describe(s));
                hv.invalidate();
                ui.postDelayed(this, 500);
            }
        };
        Runnable beep = new Runnable() {
            @Override public void run() {
                if (!on[1]) return;
                if (on[0] && fresh(s) && tone[0] != null) tone[0].startTone(ToneGenerator.TONE_PROP_BEEP, 50);
                float t = Math.max(0, Math.min(1, (s.level + 100) / 60));
                ui.postDelayed(this, (long) (1300 - 1180 * t));   // quanto mais forte, mais depressa
            }
        };
        AlertDialog dlg = new AlertDialog.Builder(act)
                .setTitle(s.name.isEmpty() ? "(sem nome)" : s.name)
                .setView(sv)
                .setPositiveButton("Fechar", null)
                .setNeutralButton("Isolar no waterfall", (d, w) -> isolate(s))
                .create();
        dlg.setOnDismissListener(d -> {
            on[1] = false;
            ui.removeCallbacks(upd);
            ui.removeCallbacks(beep);
            if (tone[0] != null) tone[0].release();
        });
        dlg.show();
        ui.post(upd);
        ui.post(beep);
    }

    private String describe(Source s) {
        long age = (System.currentTimeMillis() - s.seen) / 1000;
        return "Tipo provável: " + s.type + "\nFrequência: " + s.freqText
                + String.format(Locale.US, "\nMáximo %.0f dBm, média %.0f dBm", s.max, s.mean())
                + String.format(Locale.US, "\nLeituras: %d, uma a cada %.0f ms", s.updates, s.interval())
                + "\nÚltima leitura há " + age + " s\nIdentificador: " + s.id
                + (s.details.isEmpty() ? "" : "\n" + s.details);
    }

    static String q(String s) {
        // Evita que um nome de rede seja lido como fórmula na folha de cálculo.
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        return "\"" + s.replace("\"", "\"\"").replace("\n", " | ") + "\"";
    }

    private String csv() {
        StringBuilder b = new StringBuilder("id,nome,tipo,frequencia_MHz,largura_MHz,nivel_dBm,max_dBm,media_dBm,leituras,primeira_ms,ultima_ms,detalhes\n");
        for (Source s : all.values())
            b.append(q(s.id)).append(',').append(q(s.name)).append(',').append(q(s.type)).append(',')
                    .append(String.format(Locale.US, "%.3f,%.1f,%.0f,%.0f,%.1f,%d,%d,%d,", s.mhz, s.widthMHz, s.level, s.max, s.mean(), s.updates, s.first, s.seen))
                    .append(q(s.details)).append('\n');
        return b.toString();
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View v, ViewGroup parent) {
            LinearLayout r;
            if (v == null) {
                r = Ui.row(act);
                r.setPadding(Ui.dp(act, 12), Ui.dp(act, 7), Ui.dp(act, 12), Ui.dp(act, 7));
                LinearLayout t = Ui.column(act);
                t.addView(Ui.text(act, "", 15, Ui.TEXT));
                t.addView(Ui.text(act, "", 13, Ui.DIM));
                r.addView(t, Ui.grow());
                r.addView(Ui.text(act, "", 18, Ui.TEXT));
            } else r = (LinearLayout) v;
            Source s = shown.get(i);
            LinearLayout t = (LinearLayout) r.getChildAt(0);
            ((TextView) t.getChildAt(0)).setText(s.name.isEmpty() ? "(sem nome)" : s.name);
            ((TextView) t.getChildAt(1)).setText(s.type + " · " + s.freqText);
            TextView l = (TextView) r.getChildAt(1);
            l.setText(String.format(Locale.US, "%.0f", s.level));
            l.setTextColor(Ui.level(s.level, -100, -40));
            return r;
        }
    }
}
