package pt.arturpelicho.spectrumexpress;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Pequenos construtores de interface, para não depender de bibliotecas externas. */
final class Ui {
    static final int BG = 0xFF0B1016, CARD = 0xFF151E28, LINE = 0xFF2A3947, TEXT = 0xFFE6EDF3,
            DIM = 0xFF9FB0C0, ACCENT = 0xFF3DDC97, WARN = 0xFFFFB347;

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static TextView text(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    static TextView button(Context c, String s, View.OnClickListener l) {
        TextView t = text(c, s, 14, TEXT);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(c, 44));
        t.setPadding(dp(c, 14), 0, dp(c, 14), 0);
        t.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(c, 44));
        p.setMargins(dp(c, 3), dp(c, 3), dp(c, 3), dp(c, 3));
        t.setLayoutParams(p);
        mark(t, false);
        return t;
    }

    static void mark(TextView t, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(t.getContext(), 10));
        g.setColor(on ? 0xFF1F5B45 : CARD);
        g.setStroke(dp(t.getContext(), 1), on ? ACCENT : LINE);
        t.setBackground(g);
        t.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        t.setSelected(on);
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static View scrollRow(Context c, View content) {
        HorizontalScrollView h = new HorizontalScrollView(c);
        h.setHorizontalScrollBarEnabled(false);
        h.addView(content);
        return h;
    }

    static LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, w);
    }

    static LinearLayout.LayoutParams grow() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
    }

    interface OnPick { void pick(int index); }

    /** Grupo de botões em que só um fica ativo. */
    static LinearLayout chips(Context c, String[] names, int selected, OnPick cb) {
        LinearLayout r = row(c);
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            TextView b = button(c, names[i], v -> {
                for (int j = 0; j < r.getChildCount(); j++) mark((TextView) r.getChildAt(j), j == k);
                cb.pick(k);
            });
            mark(b, i == selected);
            r.addView(b);
        }
        return r;
    }

    static int level(float dbm, float lo, float hi) {
        float t = Math.max(0, Math.min(1, (dbm - lo) / (hi - lo)));
        return WaterfallView.color(0.35f + 0.6f * t);
    }
}
