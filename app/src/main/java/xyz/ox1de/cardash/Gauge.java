package xyz.ox1de.cardash;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** The ring round the speed, or the bar under it. Redrawn only when the shown number changes. */
final class Gauge extends Drawable {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    int style, track, on, mark;
    float value, limit = -1, thick = 10;       // value and limit: 0..1 of the scale, limit < 0 = none

    Gauge() { p.setStrokeCap(Paint.Cap.ROUND); }

    void value(float v) { v = Math.max(0, Math.min(1, v)); if (v != value) { value = v; if (style != Board.NUMBERS) invalidateSelf(); } }

    void color(int c) { if (c != on) { on = c; if (style != Board.NUMBERS) invalidateSelf(); } }

    @Override public void draw(Canvas c) {
        if (style == Board.NUMBERS) return;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(thick);
        r.set(getBounds());
        if (style == Board.RING) {
            r.inset(thick, thick);
            p.setColor(track);
            c.drawArc(r, 135, 270, false, p);
            p.setColor(on);
            if (value > 0) c.drawArc(r, 135, 270 * value, false, p);
            if (limit >= 0) {
                double a = Math.toRadians(135 + 270 * limit);
                float in = r.width() / 2 - thick * 1.6f, x = (float) Math.cos(a), y = (float) Math.sin(a);
                p.setColor(mark);
                p.setStrokeWidth(thick * 0.4f);
                c.drawLine(r.centerX() + x * (in - thick * 0.9f), r.centerY() + y * (in - thick * 0.9f), r.centerX() + x * in, r.centerY() + y * in, p);
            }
        } else {
            float y = r.bottom - thick, a = r.left + thick, w = r.width() - 2 * thick;
            p.setColor(track);
            c.drawLine(a, y, a + w, y, p);
            p.setColor(on);
            if (value > 0) c.drawLine(a, y, a + w * value, y, p);
            if (limit >= 0) {
                p.setColor(mark);
                p.setStrokeWidth(thick * 0.4f);
                c.drawLine(a + w * limit, y - thick * 1.7f, a + w * limit, y - thick * 1.1f, p);
            }
        }
    }

    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
