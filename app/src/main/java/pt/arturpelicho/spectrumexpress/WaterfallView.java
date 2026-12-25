package pt.arturpelicho.spectrumexpress;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.Arrays;
import java.util.Locale;

/**
 * Espectro em cima, waterfall em baixo (o mais recente no topo).
 * Tocar escolhe uma frequência, dois dedos ampliam, arrastar desloca, dois toques repõem.
 */
final class WaterfallView extends View {
    interface OnPick { void pick(double x); }

    private static final int ROWS = 512;
    private static final int[] LUT = new int[256];
    static {
        int[][] k = {{6, 8, 28}, {28, 38, 120}, {24, 120, 170}, {40, 190, 130}, {235, 215, 70}, {240, 110, 40}, {255, 245, 235}};
        for (int i = 0; i < 256; i++) {
            float p = i / 255f * (k.length - 1);
            int a = Math.min(k.length - 2, (int) p);
            float f = p - a;
            int c = 0xFF;
            for (int j = 0; j < 3; j++) c = (c << 8) | Math.round(k[a][j] * (1 - f) + k[a + 1][j] * f);
            LUT[i] = c;
        }
    }

    static int color(float t) { return LUT[Math.max(0, Math.min(255, (int) (t * 255)))]; }

    private Bitmap bmp;
    private int[] line;
    private final long[] times = new long[ROWS];
    private int head, count;
    private float[] last, hold, ref;
    private double x0 = 0, x1 = 1, v0 = 0, v1 = 1;
    private String unit = "", levelUnit = "dB", note = "";
    private float lo = -100, hi = -30;
    private boolean auto = true, primed, paused, showHold = true;
    private double selX = Double.NaN, selW;
    private String[] columns;
    private float rowDp = 2;
    private OnPick pick;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), img = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final Rect src = new Rect(), dst = new Rect();
    private final GestureDetector gestures;
    private final ScaleGestureDetector scale;

    WaterfallView(Context c) {
        super(c);
        setMinimumHeight(Ui.dp(c, 160));
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapUp(MotionEvent e) {
                if (pick != null) pick.pick(v0 + (v1 - v0) * e.getX() / Math.max(1, getWidth()));
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) { v0 = x0; v1 = x1; invalidate(); return true; }
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                double d = dx * (v1 - v0) / Math.max(1, getWidth());
                d = Math.max(x0 - v0, Math.min(x1 - v1, d));
                v0 += d; v1 += d;
                invalidate();
                return true;
            }
        });
        scale = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                double f = d.getFocusX() / Math.max(1, getWidth()), at = v0 + (v1 - v0) * f;
                double w = Math.max((x1 - x0) / 200, Math.min(x1 - x0, (v1 - v0) / d.getScaleFactor()));
                v0 = Math.max(x0, Math.min(x1 - w, at - w * f));
                v1 = v0 + w;
                invalidate();
                return true;
            }
        });
    }

    void setOnPick(OnPick p) { pick = p; }
    void setAxis(double a, double b, String u) {
        if (a != x0 || b != x1) { x0 = a; x1 = b; v0 = a; v1 = b; clear(); }
        unit = u;
        invalidate();
    }
    /** Modo por fonte: cada coluna é um dispositivo e não uma frequência. */
    void setColumns(String[] c) { columns = c; if (c != null) setAxis(0, c.length, ""); invalidate(); }
    void setRange(float a, float b, String u) { auto = false; lo = a; hi = b; levelUnit = u; }
    void setAuto(String u) { auto = true; primed = false; levelUnit = u; }
    /** Como setAuto, mas sem recomeçar a escala se já estava em automático. */
    void setAutoKeep(String u) { if (!auto) setAuto(u); levelUnit = u; }
    void setRowHeight(float dp) { rowDp = dp; invalidate(); }
    void setSelection(double x, double w) { selX = x; selW = w; invalidate(); }
    void clearSelection() { selX = Double.NaN; invalidate(); }
    void setNote(String s) { note = s; }
    void setReference(float[] r) { ref = r; }
    float[] latest() { return last; }
    void togglePause() { paused = !paused; invalidate(); }
    boolean isPaused() { return paused; }

    void clear() {
        bmp = null; count = 0; head = 0; last = null; hold = null; ref = null; primed = false;
        invalidate();
    }

    void clearColumn(int i) {
        if (bmp == null || i >= bmp.getWidth()) return;
        int[] z = new int[ROWS];
        Arrays.fill(z, LUT[0]);
        bmp.setPixels(z, 0, 1, i, 0, 1, ROWS);
    }

    void push(float[] v) {
        if (paused) return;
        if (bmp == null || bmp.getWidth() != v.length) {
            bmp = Bitmap.createBitmap(v.length, ROWS, Bitmap.Config.ARGB_8888);
            bmp.eraseColor(LUT[0]);
            line = new int[v.length];
            count = 0; head = 0; hold = null; ref = null;
        }
        if (auto) autoRange(v);
        for (int i = 0; i < v.length; i++) line[i] = color((v[i] - lo) / (hi - lo));
        head = (head + ROWS - 1) % ROWS;
        bmp.setPixels(line, 0, v.length, 0, head, v.length, 1);
        times[head] = System.currentTimeMillis();
        if (count < ROWS) count++;
        last = v;
        if (hold == null) hold = v.clone();
        else for (int i = 0; i < v.length; i++) hold[i] = Math.max(v[i], hold[i] - 0.02f);
        postInvalidateOnAnimation();
    }

    private void autoRange(float[] v) {
        float[] s = new float[Math.min(256, v.length)];
        float mx = -1e9f;
        for (float x : v) mx = Math.max(mx, x);
        for (int i = 0; i < s.length; i++) s[i] = v[(int) ((long) i * v.length / s.length)];
        Arrays.sort(s);
        float a = s[s.length / 5] - 3, b = Math.max(a + 25, mx + 2);
        if (!primed) { lo = a; hi = b; primed = true; }
        else { lo += (a - lo) * 0.05f; hi = b > hi ? b : hi + (b - hi) * 0.01f; }
        if (hi - lo < 20) hi = lo + 20;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        scale.onTouchEvent(e);
        if (!scale.isInProgress()) gestures.onTouchEvent(e);
        return true;
    }

    private float px(double x) { return (float) ((x - v0) / (v1 - v0) * getWidth()); }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float d = getResources().getDisplayMetrics().density;
        int plot = Math.round(h * 0.36f), axis = Math.round(18 * d), top = plot + axis;
        c.drawColor(0xFF070B10);
        paint.setTextSize(11 * d);

        // Grelha de nível
        paint.setStyle(Paint.Style.FILL);
        float stepL = hi - lo > 60 ? 20 : 10;
        for (float l = (float) Math.ceil(lo / stepL) * stepL; l < hi; l += stepL) {
            float y = plot - (l - lo) / (hi - lo) * plot;
            paint.setColor(0xFF1B2733);
            c.drawLine(0, y, w, y, paint);
            paint.setColor(0xFF6F8396);
            if (y > 14 * d) c.drawText(String.format(Locale.US, "%.0f", l), 3 * d, y - 2 * d, paint);
        }

        if (!Double.isNaN(selX)) {
            float a = px(selX - selW / 2), b = px(selX + selW / 2);
            if (b - a < 3 * d) { float m = (a + b) / 2; a = m - 1.5f * d; b = m + 1.5f * d; }
            paint.setColor(0x33FFB347);
            c.drawRect(a, 0, b, plot, paint);
        }
        if (columns == null) {
            if (showHold) trace(c, hold, 0x88FFB347, w, plot, d);
            trace(c, ref, 0xAA7FA8FF, w, plot, d);
            trace(c, last, Ui.ACCENT, w, plot, d * 1.4f);
        } else bars(c, w, plot, d);

        axis(c, w, plot, axis, d);

        // Waterfall: o mapa de bits é circular, por isso desenha-se em dois troços.
        if (bmp != null) {
            float rh = rowDp * d;
            int bw = bmp.getWidth(), rows = Math.min(count, (int) Math.ceil((h - top) / rh));
            int s0 = (int) Math.floor((v0 - x0) / (x1 - x0) * bw), s1 = (int) Math.ceil((v1 - x0) / (x1 - x0) * bw);
            s1 = Math.max(s0 + 1, Math.min(bw, s1));
            img.setFilterBitmap(columns == null);
            int first = Math.min(rows, ROWS - head);
            c.save();
            c.clipRect(0, top, w, h);
            if (first > 0) {
                src.set(s0, head, s1, head + first);
                dst.set(0, top, w, top + Math.round(first * rh));
                c.drawBitmap(bmp, src, dst, img);
            }
            if (rows > first) {
                src.set(s0, 0, s1, rows - first);
                dst.set(0, top + Math.round(first * rh), w, top + Math.round(rows * rh));
                c.drawBitmap(bmp, src, dst, img);
            }
            c.restore();
            // Idade das linhas
            long now = times[head];
            for (int i = 1; i <= 3; i++) {
                int r = rows * i / 4;
                if (r < 1 || r >= count || rows * rh < 80 * d) continue;
                float y = top + r * rh;
                double age = (now - times[(head + r) % ROWS]) / 1000.0;
                paint.setColor(0xCCFFFFFF);
                c.drawText(String.format(Locale.US, age < 10 ? "−%.1f s" : "−%.0f s", age), 3 * d, y, paint);
            }
        }
        if (!Double.isNaN(selX)) {
            paint.setColor(0xFFFFB347);
            float a = px(selX - selW / 2), b = px(selX + selW / 2);
            c.drawRect(a - d / 2, top, a + d / 2, h, paint);
            c.drawRect(b - d / 2, top, b + d / 2, h, paint);
        }
        paint.setColor(0xFFB8C7D4);
        String tag = (paused ? "PAUSA  " : "") + note;
        c.drawText(tag, w - paint.measureText(tag) - 5 * d, 13 * d, paint);
        if (last == null) {
            String m = "À espera de dados…";
            c.drawText(m, (w - paint.measureText(m)) / 2, h * 0.6f, paint);
        }
    }

    private void trace(Canvas c, float[] v, int color, int w, int plot, float stroke) {
        if (v == null || w < 2) return;
        path.reset();
        int n = v.length;
        double b0 = (v0 - x0) / (x1 - x0) * n, bw = (v1 - v0) / (x1 - x0) * n;
        for (int x = 0; x < w; x += 2) {
            int a = Math.max(0, Math.min(n - 1, (int) (b0 + bw * x / w)));
            int b = Math.max(a, Math.min(n - 1, (int) (b0 + bw * (x + 2) / w) - 1));
            float m = v[a];
            for (int i = a + 1; i <= b; i++) m = Math.max(m, v[i]);
            float y = plot - Math.max(0, Math.min(1, (m - lo) / (hi - lo))) * plot;
            if (x == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setColor(color);
        c.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void bars(Canvas c, int w, int plot, float d) {
        if (last == null) return;
        for (int i = 0; i < last.length && i < columns.length; i++) {
            if (columns[i] == null) continue;
            float a = px(i), b = px(i + 1);
            if (b < 0 || a > w) continue;
            float t = Math.max(0, Math.min(1, (last[i] - lo) / (hi - lo)));
            paint.setColor(color(0.35f + 0.6f * t));
            c.drawRect(a + d / 2, plot - t * plot, b - d / 2, plot, paint);
            if (b - a > 12 * d) {
                c.save();
                c.rotate(-90, (a + b) / 2, plot - 4 * d);
                paint.setColor(0xFFFFFFFF);
                c.drawText(columns[i], (a + b) / 2, plot - 4 * d + 4 * d, paint);
                c.restore();
            }
        }
    }

    private void axis(Canvas c, int w, int plot, int height, float d) {
        paint.setColor(0xFF111A23);
        c.drawRect(0, plot, w, plot + height, paint);
        paint.setColor(Ui.DIM);
        float base = plot + height - 5 * d;
        if (columns != null) {
            c.drawText("Cada coluna é uma fonte. Amplia para ver os nomes. (" + levelUnit + ")", 4 * d, base, paint);
            return;
        }
        double span = v1 - v0, raw = span / Math.max(2, w / (72 * d)), p = Math.pow(10, Math.floor(Math.log10(raw)));
        double step = raw / p < 2 ? 2 * p : raw / p < 5 ? 5 * p : 10 * p;
        int dec = Math.max(0, (int) Math.ceil(-Math.log10(step) - 1e-9));
        String u = unit + " · " + levelUnit;
        float limit = w - paint.measureText(u) - 10 * d;
        for (double x = Math.ceil(v0 / step) * step; x < v1; x += step) {
            float q = px(x);
            String s = String.format(Locale.US, "%." + dec + "f", x);
            float tw = paint.measureText(s);
            if (q - tw / 2 < 0 || q + tw / 2 > limit) continue;
            c.drawText(s, q - tw / 2, base, paint);
            c.drawRect(q, plot, q + d, plot + 3 * d, paint);
        }
        c.drawText(u, limit + 6 * d, base, paint);
    }
}
