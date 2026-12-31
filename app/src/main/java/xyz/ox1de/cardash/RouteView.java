package xyz.ox1de.cardash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import java.util.List;

/** One trip's route, north up, over the streets the unit knows (short trips only: a long one would be all streets). Drawn once. */
final class RouteView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final int[] q;
    private final List<int[]> roads;
    private final Look look;
    private final int midLa, midLo;
    private final double squeeze, tall, wide;                    // metres

    /** @param l where the streets come from, or null */
    RouteView(Context c, int[] route, Limits l, Look k, int corner) {
        super(c);
        q = route;
        look = k;
        int a = Integer.MAX_VALUE, b = Integer.MIN_VALUE, d = a, e = b;
        for (int i = 0; i + 1 < q.length; i += 2) { a = Math.min(a, q[i]); b = Math.max(b, q[i]); d = Math.min(d, q[i + 1]); e = Math.max(e, q[i + 1]); }
        midLa = (int) (((long) a + b) / 2);
        midLo = (int) (((long) d + e) / 2);
        squeeze = Math.cos(Math.toRadians(midLa / 1e5));
        tall = Math.max(200, (b - a) * 1.11195);
        wide = Math.max(200, (e - d) * 1.11195 * squeeze);
        double reach = Math.max(tall, wide) * 0.9;
        roads = l == null || reach > 5000 ? null : l.around(midLa / 1e5, midLo / 1e5, reach);
        for (Paint x : new Paint[]{p, dot}) { x.setStrokeCap(Paint.Cap.ROUND); x.setStrokeJoin(Paint.Join.ROUND); }
        p.setStyle(Paint.Style.STROKE);
        txt.setTypeface(c.getResources().getFont(R.font.ui));
        setBackground(k.round(k.slot, corner));
        setClipToOutline(true);
        setContentDescription("Map of this trip");
    }

    boolean streets() { return roads != null && !roads.isEmpty(); }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), pad = Math.min(w, h) * 0.12f, px = (float) Math.min((w - 2 * pad) / wide, (h - 2 * pad) / tall), u = Math.min(w, h) / 300f;
        if (streets()) {
            path.rewind();
            for (int[] r : roads) add(r, w, h, px);
            p.setColor(look.text3);
            p.setAlpha(150);
            p.setStrokeWidth(Math.max(1.5f * u, Math.min(5 * u, 8 * px)));
            c.drawPath(path, p);
        }
        path.rewind();
        add(q, w, h, px);
        p.setColor(look.slot);
        p.setStrokeWidth(10 * u);
        c.drawPath(path, p);
        p.setColor(look.accent);
        p.setStrokeWidth(5 * u);
        c.drawPath(path, p);
        end(c, 0, "Start", w, h, px, u);
        end(c, q.length - 2, "End", w, h, px, u);
    }

    private float x(int lo, float w, float px) { return w / 2 + (float) ((lo - midLo) * 1.11195 * squeeze * px); }
    private float y(int la, float h, float px) { return h / 2 - (float) ((la - midLa) * 1.11195 * px); }

    private void add(int[] r, float w, float h, float px) {
        for (int k = 0; k + 1 < r.length; k += 2) if (k == 0) path.moveTo(x(r[1], w, px), y(r[0], h, px)); else path.lineTo(x(r[k + 1], w, px), y(r[k], h, px));
    }

    private void end(Canvas c, int at, String s, float w, float h, float px, float u) {
        float x = x(q[at + 1], w, px), y = y(q[at], h, px);
        dot.setColor(0xFFFFFFFF);
        c.drawCircle(x, y, 8 * u, dot);
        dot.setColor(at == 0 ? look.text3 : look.accent);
        c.drawCircle(x, y, 5.5f * u, dot);
        txt.setTextSize(15 * u);
        txt.setColor(look.text);
        float tw = txt.measureText(s);
        c.drawText(s, x + 13 * u + tw > w ? x - 13 * u - tw : x + 13 * u, Math.max(16 * u, Math.min(h - 6 * u, y + (at == 0 ? 20 : -8) * u)), txt);
    }
}
