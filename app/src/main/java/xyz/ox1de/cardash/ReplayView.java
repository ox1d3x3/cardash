package xyz.ox1de.cardash;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;

import java.util.List;

/**
 * A trip driven again: its route on the streets the unit knows, brighter where it was faster, with a car that
 * follows it, and the speed along the way underneath. Drag there to go to any moment. The map is painted once;
 * a frame is that picture and the car.
 */
final class ReplayView extends View implements Choreographer.FrameCallback {
    private final MainActivity a;
    private final TripLog.Track q;
    private final long start;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG), copy = new Paint();
    private final Path path = new Path();
    private final RectF r = new RectF(), key = new RectF(), strip = new RectF();
    private final Typeface light, plain, bold;
    private final int midLa, midLo;
    private final double squeeze, tall, wide;
    private final List<int[]> roads;
    private Bitmap map;
    private float mapW, u, px;
    private float at;                                    // where the car is, counted in points
    private boolean playing, held;
    private long frameAt;

    ReplayView(MainActivity m, TripLog.Track track, long startAt) {
        super(m);
        a = m;
        q = track;
        start = startAt;
        light = getResources().getFont(R.font.num_light);
        plain = getResources().getFont(R.font.ui);
        bold = getResources().getFont(R.font.ui_bold);
        int s = Integer.MAX_VALUE, n = Integer.MIN_VALUE, w = s, e = n;
        for (int i = 0; i < q.n; i++) { s = Math.min(s, q.la[i]); n = Math.max(n, q.la[i]); w = Math.min(w, q.lo[i]); e = Math.max(e, q.lo[i]); }
        midLa = (int) (((long) s + n) / 2);
        midLo = (int) (((long) w + e) / 2);
        squeeze = Math.cos(Math.toRadians(midLa / 1e5));
        tall = Math.max(200, (n - s) * 1.11195);
        wide = Math.max(200, (e - w) * 1.11195 * squeeze);
        double reach = Math.max(tall, wide) * 0.9;
        roads = reach > 5000 ? null : a.limitFeed.limits.around(midLa / 1e5, midLo / 1e5, reach);       // a long trip would be all streets
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        setContentDescription("Replay of this trip. Tap to play or pause, drag along the bottom to move through it");
    }

    private float x(double lo) { return mapW / 2 + (float) ((lo - midLo) * 1.11195 * squeeze * px); }
    private float y(double la) { return strip.top / 2 - (float) ((la - midLa) * 1.11195 * px); }

    private static int mix(int from, int to, float f) {
        int c = 0xFF;
        for (int s = 16; s >= 0; s -= 8) c = c << 8 | Math.round((from >> s & 255) + ((to >> s & 255) - (from >> s & 255)) * f);
        return c;
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        boolean port = h > w;
        u = port ? w / 760f : h / 560f;
        mapW = port ? w : w * 0.7f;
        strip.set(24 * u, h * (port ? 0.62f : 0.76f), mapW - 24 * u, h * (port ? 0.62f : 0.76f) + 92 * u);
        px = (float) Math.min((mapW - 120 * u) / wide, (strip.top - 90 * u) / tall);
        float k = port ? strip.bottom + 40 * u : h - 100 * u;
        key.set(port ? w / 2f - 150 * u : mapW + 24 * u, port ? h - 100 * u : k, port ? w / 2f + 150 * u : w, port ? h - 24 * u : h - 24 * u);
        if (map != null) map.recycle();
        map = Bitmap.createBitmap(Math.max(1, Math.round(mapW)), Math.max(1, Math.round(strip.bottom + 40 * u)), Bitmap.Config.ARGB_8888);
        paint(new Canvas(map));
    }

    private void paint(Canvas c) {
        Look L = a.look;
        p.setStyle(Paint.Style.FILL);
        p.setColor(L.card);
        r.set(0, 0, map.getWidth(), map.getHeight());
        c.drawRoundRect(r, 36 * u, 36 * u, p);
        path.addRoundRect(r, 36 * u, 36 * u, Path.Direction.CW);
        int whole = c.save();
        c.clipPath(path);
        path.rewind();
        c.save();
        c.clipRect(0, 0, map.getWidth(), strip.top - 14 * u);
        p.setStyle(Paint.Style.STROKE);
        if (roads != null) {
            for (int[] s : roads) for (int k = 0; k + 1 < s.length; k += 2) if (k == 0) path.moveTo(x(s[1]), y(s[0])); else path.lineTo(x(s[k + 1]), y(s[k]));
            p.setColor(L.track);
            p.setStrokeWidth(Math.max(2 * u, Math.min(9 * u, 9 * px)));
            c.drawPath(path, p);
            path.rewind();
        }
        p.setColor(L.card);
        p.setStrokeWidth(15 * u);
        for (int i = 1; i < q.n; i++) c.drawLine(x(q.lo[i - 1]), y(q.la[i - 1]), x(q.lo[i]), y(q.la[i]), p);
        p.setStrokeWidth(8 * u);
        for (int i = 1; i < q.n; i++) {
            p.setColor(mix(mix(L.card, L.accent, 0.42f), L.accent, q.top <= 0 ? 1 : Math.min(1, q.kmh[i] / (float) q.top)));
            c.drawLine(x(q.lo[i - 1]), y(q.la[i - 1]), x(q.lo[i]), y(q.la[i]), p);
        }
        for (int i = 0; i < q.n; i++) if (q.hard[i] > 0) dot(c, x(q.lo[i]), y(q.la[i]), 9 * u, L.warn);
        dot(c, x(q.lo[0]), y(q.la[0]), 8 * u, L.text3);
        c.restore();
        if (q.timed) {                                    // the speed along the way
            path.moveTo(strip.left, strip.bottom);
            for (int i = 0; i < q.n; i++) path.lineTo(sx(i), strip.bottom - (strip.height() - 6 * u) * q.kmh[i] / Math.max(1, q.top));
            path.lineTo(strip.right, strip.bottom);
            path.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(mix(L.card, L.accent, 0.42f));
            c.drawPath(path, p);
            path.rewind();
            for (int i = 0; i < q.n; i++) if (q.hard[i] > 0) { p.setColor(L.warn); c.drawCircle(sx(i), strip.top - 2 * u, 5 * u, p); }
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(L.line);
        c.drawRect(strip.left, strip.bottom, strip.right, strip.bottom + Math.max(1, u), p);
        if (roads != null && !roads.isEmpty()) text(c, "\u00a9 OpenStreetMap contributors, Overture Maps Foundation", plain, 13 * u, L.text2, strip.left, strip.bottom + 27 * u);
        c.restoreToCount(whole);
    }

    private float sx(int i) { return strip.left + strip.width() * q.play[i] / Math.max(1f, q.play[q.n - 1]); }

    private void dot(Canvas c, float x, float y, float s, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(x, y, s, p);
        p.setColor(color);
        c.drawCircle(x, y, s * 0.68f, p);
    }

    private float text(Canvas c, String s, Typeface f, float size, int color, float x, float base) {
        t.setTypeface(f);
        t.setTextSize(size);
        t.setColor(color);
        c.drawText(s, x, base, t);
        return t.measureText(s);
    }

    private static final String[] HARD = {"", "Hard stop", "Hard start", "Quick corner"};

    @Override protected void onDraw(Canvas c) {
        if (map == null) return;
        Look L = a.look;
        c.drawBitmap(map, 0, 0, copy);
        int i = Math.min(q.n - 2, (int) at);
        float f = at - i;
        float cx = x(q.lo[i] + (q.lo[i + 1] - q.lo[i]) * f), cy = y(q.la[i] + (q.la[i + 1] - q.la[i]) * f);
        p.setStyle(Paint.Style.FILL);
        p.setColor((L.accent & 0xFFFFFF) | 0x40000000);
        c.drawCircle(cx, cy, 28 * u, p);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(cx, cy, 16 * u, p);
        float dx = (float) ((q.lo[i + 1] - q.lo[i]) * squeeze), dy = q.la[i + 1] - q.la[i];
        c.save();
        c.translate(cx, cy);
        c.rotate((float) Math.toDegrees(Math.atan2(dx, dy)));
        path.rewind();
        path.moveTo(0, -10 * u); path.lineTo(8 * u, 8 * u); path.lineTo(0, 4 * u); path.lineTo(-8 * u, 8 * u); path.close();
        p.setColor(0xFF1257B8);
        c.drawPath(path, p);
        path.rewind();
        c.restore();
        float sx = sx(i) + (sx(i + 1) - sx(i)) * f;
        p.setColor(L.text);
        c.drawRoundRect(sx - 2 * u, strip.top - 8 * u, sx + 2 * u, strip.bottom + 6 * u, 2 * u, 2 * u, p);
        c.drawCircle(sx, strip.bottom + 6 * u, 9 * u, p);
        // what it was like there
        boolean port = getHeight() > getWidth();
        float x = port ? 24 * u : mapW + 32 * u, y = port ? strip.bottom + 40 * u : 0;
        String big = q.timed ? Integer.toString(Math.round((q.kmh[i] + (q.kmh[i + 1] - q.kmh[i]) * f) * (a.mph() ? 0.621371f : 1))) : "--";
        float w = text(c, big, light, 118 * u, L.text, x, y + 100 * u);
        text(c, a.unitName(), plain, 22 * u, L.text2, x + w + 12 * u, y + 100 * u);
        float x2 = port ? getWidth() * 0.55f : x, y2 = port ? y + 34 * u : 168 * u;
        double m = q.m[i] + (q.m[i + 1] - q.m[i]) * f;
        if (q.timed) text(c, android.text.format.DateFormat.getTimeFormat(a).format(new java.util.Date(start + q.sec[i] * 1000L)), bold, 25 * u, L.text, x2, y2);
        text(c, a.farText(m) + " of " + a.farText(q.m[q.n - 1]), plain, 21 * u, L.text2, x2, y2 + 34 * u);
        int near = 0;
        float off = 4;                                    // the closest one, said for a moment around it
        for (int k = Math.max(0, i - 4); k <= Math.min(q.n - 1, i + 1); k++) if (q.hard[k] > 0 && Math.abs(at - k) < off) { off = Math.abs(at - k); near = q.hard[k]; }
        if (near > 0) text(c, HARD[near], bold, 22 * u, L.warn, x2, y2 + 72 * u);
        else if (!q.timed) text(c, "No speeds kept for this one", plain, 18 * u, L.text2, x2, y2 + 68 * u);
        p.setColor(L.accent);
        c.drawRoundRect(key, 38 * u, 38 * u, p);
        String s = playing ? "Pause" : at >= q.n - 1 ? "Play again" : "Play";
        t.setTypeface(bold);
        t.setTextSize(22 * u);
        text(c, s, bold, 22 * u, L.card, key.centerX() - t.measureText(s) / 2, key.centerY() + 8 * u);
    }

    void play(boolean on) {
        if (on && a.lastSpeed > 1.4f) { a.toast("Do this parked"); on = false; }
        if (on && at >= q.n - 1) at = 0;
        if (on != playing) {
            playing = on;
            frameAt = 0;
            Choreographer.getInstance().removeFrameCallback(this);
            if (on) Choreographer.getInstance().postFrameCallback(this);
        }
        invalidate();
    }

    @Override public void doFrame(long now) {
        if (!playing) return;
        if (a.lastSpeed > 1.4f) { play(false); return; }
        if (frameAt == 0) frameAt = now - 16_000_000L;
        if (now - frameAt >= (Pace.half() ? 28_000_000L : 0)) {
            float ms = Math.min(100, (now - frameAt) / 1e6f);
            frameAt = now;
            if (!held) go(when() + ms);
            if (at >= q.n - 1) { play(false); return; }
        }
        Choreographer.getInstance().postFrameCallback(this);
    }

    private float when() { int i = Math.min(q.n - 2, (int) at); return q.play[i] + (q.play[i + 1] - q.play[i]) * (at - i); }

    /** @param ms on the replay's own clock */
    void go(float ms) {
        int lo = 0, hi = q.n - 1;
        while (hi - lo > 1) { int mid = (lo + hi) / 2; if (q.play[mid] <= ms) lo = mid; else hi = mid; }
        float gap = q.play[lo + 1] - q.play[lo];
        at = lo + Math.max(0, Math.min(1, gap <= 0 ? 1 : (ms - q.play[lo]) / gap));
        invalidate();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                held = e.getX() < mapW && e.getY() > strip.top - 24 * u && e.getY() < strip.bottom + 40 * u;
                // fall through
            case MotionEvent.ACTION_MOVE:
                if (held) go(Math.max(0, Math.min(1, (e.getX() - strip.left) / strip.width())) * q.play[q.n - 1]);
                return true;
            case MotionEvent.ACTION_UP:
                if (!held && (key.contains(e.getX(), e.getY()) || e.getX() < mapW && e.getY() < strip.top)) { performClick(); play(!playing); }
                // fall through
            default:
                held = false;
                return true;
        }
    }

    @Override public boolean performClick() { return super.performClick(); }

    @Override protected void onDetachedFromWindow() {
        playing = false;
        Choreographer.getInstance().removeFrameCallback(this);
        if (map != null) map.recycle();
        map = null;
        super.onDetachedFromWindow();
    }
}
