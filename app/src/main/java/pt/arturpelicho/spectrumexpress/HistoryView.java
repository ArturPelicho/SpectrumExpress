package pt.arturpelicho.spectrumexpress;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Intensidade de uma fonte ao longo das últimas leituras. */
final class HistoryView extends View {
    private final Source s;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    HistoryView(Context c, Source s) { super(c); this.s = s; }

    @Override protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        int w = getWidth(), h = getHeight();
        c.drawColor(0xFF070B10);
        p.setTextSize(11 * d);
        for (int l = -100; l <= -40; l += 20) {
            float y = y(l, h);
            p.setColor(0xFF1B2733);
            c.drawLine(0, y, w, y, p);
            p.setColor(0xFF6F8396);
            c.drawText(String.valueOf(l), 3 * d, y - 2 * d, p);
        }
        p.setColor(Ui.ACCENT);
        p.setStrokeWidth(2 * d);
        float px = 0, py = 0;
        for (int i = 0; i < s.histCount; i++) {
            float v = s.hist[(s.histPos - s.histCount + i + Source.HIST) % Source.HIST];
            float x = w * (i + 1f) / Math.max(30, s.histCount), y = y(v, h);
            if (i > 0) c.drawLine(px, py, x, y, p);
            px = x; py = y;
        }
    }

    private static float y(float v, int h) { return h * (1 - Math.max(0, Math.min(1, (v + 110) / 85))); }
}
