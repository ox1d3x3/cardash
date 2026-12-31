package xyz.ox1de.cardash;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/** One bar per week. Tap a bar to read it; the chosen one is in the accent colour, the others are quiet. Draws once per change. */
@SuppressLint("ViewConstructor")
final class BarsView extends View {
    interface Pick { void bar(int i); }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path bar = new android.graphics.Path();
    private double[] v = {};
    private String[] under = {}, top = {};
    private double most;
    private int chosen;
    private Look look;
    private final Pick pick;

    BarsView(Context c, Pick x) {
        super(c);
        pick = x;
        txt.setTypeface(c.getResources().getFont(R.font.ui));
        txt.setTextAlign(Paint.Align.CENTER);
    }

    /** @param values NaN = nothing to say about that week @param full the value of a full bar, 0 = the largest one */
    void show(double[] values, String[] labels, String[] names, double full, int sel, Look l) {
        v = values; top = labels; under = names; chosen = sel; look = l;
        most = full;
        if (full == 0) for (double x : v) if (x > most) most = x;
        StringBuilder b = new StringBuilder("By week");
        for (int i = 0; i < v.length; i++) b.append(", ").append(under[i]).append(' ').append(Double.isNaN(v[i]) ? "nothing" : top[i]);
        setContentDescription(b);
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        if (look == null || v.length == 0) return;
        float w = getWidth(), h = getHeight(), u = h / 230f, step = w / v.length, base = h - 34 * u, room = base - 34 * u, wide = Math.min(step * 0.56f, 44 * u), r = 6 * u;
        p.setColor(look.line);
        c.drawRect(0, base, w, base + Math.max(1, u), p);
        int peak = -1;
        for (int i = 0; i < v.length; i++) if (!Double.isNaN(v[i]) && (peak < 0 || v[i] > v[peak])) peak = i;
        for (int i = 0; i < v.length; i++) {
            float x = step * (i + 0.5f);
            boolean on = i == chosen;
            txt.setTextSize(17 * u);
            txt.setColor(on ? look.text : look.text2);
            c.drawText(under[i], x, h - 8 * u, txt);
            if (Double.isNaN(v[i])) { c.drawText("\u2013", x, base - 8 * u, txt); continue; }
            float t = base - (most <= 0 ? 0 : (float) (v[i] / most) * room);
            if (v[i] > 0) {
                t = Math.min(t, base - 3 * u);
                float q = Math.min(r, base - t);
                bar.rewind();
                bar.addRoundRect(x - wide / 2, t, x + wide / 2, base, new float[]{q, q, q, q, 0, 0, 0, 0}, android.graphics.Path.Direction.CW);
                p.setColor(on ? look.accent : look.text3);
                c.drawPath(bar, p);
            }
            if (on || i == peak && v[i] > 0 && Math.abs(peak - chosen) > 1) c.drawText(top[i], Math.max(txt.measureText(top[i]) / 2, Math.min(w - txt.measureText(top[i]) / 2, x)), t - 9 * u, txt);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP && v.length > 0) pick.bar(Math.max(0, Math.min(v.length - 1, (int) (e.getX() * v.length / getWidth()))));
        return true;
    }
}
