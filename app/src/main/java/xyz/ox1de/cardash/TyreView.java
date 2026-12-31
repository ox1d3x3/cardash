package xyz.ox1de.cardash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.os.SystemClock;
import android.view.View;

/** The car from above with a pressure at each wheel. Draws only when a reading changed. */
final class TyreView extends View {
    private final TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Typeface figures, words;
    private Tyres t;
    private int unit, ink, soft, warn, line, body;
    private String note;

    TyreView(Context c) {
        super(c);
        figures = getResources().getFont(R.font.num_medium);
        words = getResources().getFont(R.font.ui);
    }

    /** @param n said beside the car while there is nothing to read, or null */
    void show(Tyres x, int unitOf, Look L, String n) {
        t = x; unit = unitOf; note = n;
        ink = L.text; soft = L.text2; warn = L.warn; line = L.track; body = L.bg;
        StringBuilder b = new StringBuilder("Tyre pressure");
        for (int i = 0; i < 4; i++) if (t.known(i)) b.append(", ").append(Tyres.NAMES[i]).append(' ').append(Tyres.show(t.kpa[i], unit));
        setContentDescription(n == null ? b.toString() : "Tyre pressure. " + n);
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        if (t == null) return;
        float w = getWidth(), h = getHeight(), u = Math.min(h / 162f, w / 380f), cx = note == null ? w / 2 : 70 * u, cy = h / 2;
        float ch = 134 * u, cw = 62 * u, l = cx - cw / 2, top = cy - ch / 2;
        for (int i = 0; i < 4; i++) {                                    // wheels
            p.setColor(t.state(i) > Tyres.BATTERY ? warn : t.known(i) ? ink : line);
            float x = i % 2 == 0 ? l - 5 * u : l + cw - 5 * u, y = top + (i < 2 ? 18 : 88) * u;
            r.set(x, y, x + 10 * u, y + 28 * u);
            c.drawRoundRect(r, 4 * u, 4 * u, p);
        }
        p.setColor(line);
        r.set(l, top, l + cw, top + ch);
        c.drawRoundRect(r, 22 * u, 22 * u, p);
        p.setColor(body);
        r.set(l + 9 * u, top + 34 * u, l + cw - 9 * u, top + 52 * u);
        c.drawRoundRect(r, 7 * u, 7 * u, p);
        r.set(l + 10 * u, top + 104 * u, l + cw - 10 * u, top + 118 * u);
        c.drawRoundRect(r, 6 * u, 6 * u, p);
        if (note != null) {
            p.setTypeface(words);
            p.setTextAlign(Paint.Align.LEFT);
            p.setTextSize(19 * u);
            p.setColor(soft);
            StaticLayout s = StaticLayout.Builder.obtain(note, 0, note.length(), p, Math.max(10, Math.round(w - 156 * u))).build();
            c.translate(132 * u, cy - s.getHeight() / 2f);
            s.draw(c);
            return;
        }
        long now = SystemClock.elapsedRealtime();
        for (int i = 0; i < 4; i++) {
            boolean right = i % 2 == 1, bad = t.state(i) > Tyres.BATTERY;
            float x = right ? l + cw + 24 * u : l - 24 * u, y = cy + (i < 2 ? -30 : 44) * u;
            p.setTextAlign(right ? Paint.Align.LEFT : Paint.Align.RIGHT);
            String n = t.known(i) ? Tyres.show(t.kpa[i], unit) : "\u2013", un = Tyres.UNITS[unit];
            p.setTypeface(figures);
            p.setTextSize(19 * u);
            float uw = p.measureText(un) + 5 * u;
            p.setColor(bad ? warn : soft);
            if (!right) c.drawText(un, x, y, p);
            p.setTextSize(36 * u);
            p.setColor(bad ? warn : ink);
            float nw = p.measureText(n);
            c.drawText(n, right ? x : x - uw, y, p);
            if (right) { p.setTextSize(19 * u); p.setColor(bad ? warn : soft); c.drawText(un, x + nw + 5 * u, y, p); }
            String under = !t.known(i) ? "" : t.age(i, now) > 15 * 60_000 ? ago(t.age(i, now)) : Float.isNaN(t.temp[i]) ? "" : Math.round(t.temp[i]) + " °C";
            p.setTypeface(words);
            p.setTextSize(17 * u);
            p.setColor(soft);
            c.drawText(under, x, y + 22 * u, p);
        }
    }

    static String ago(long ms) { long m = ms / 60_000; return m < 60 ? m + " min ago" : m / 60 + " h ago"; }
}
