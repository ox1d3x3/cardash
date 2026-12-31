package xyz.ox1de.cardash;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.Choreographer;
import android.view.View;

import java.util.Locale;

/** The sport look: engine speed round the car's speed, three engine gauges and the stopwatch. Draws only when something it shows has changed. */
final class SportView extends View implements Choreographer.FrameCallback {
    static final int N = 60;                                   // lights in the ring
    private final MainActivity a;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Typeface light, medium, plain, bold;
    private final Spring turn = new Spring(0, 90, 1f, 2f);      // engine speed glides between readings
    private boolean ticking;
    private long frameAt;
    private int drawnLit = -1, drawnRpm = -1;
    int speed = -1;
    float throttle = Float.NaN, load = Float.NaN, coolant = Float.NaN, rpm = Float.NaN;

    SportView(MainActivity m) {
        super(m);
        a = m;
        light = getResources().getFont(R.font.num_light);
        medium = getResources().getFont(R.font.num_medium);
        plain = getResources().getFont(R.font.ui);
        bold = getResources().getFont(R.font.ui_bold);
        p.setStrokeCap(Paint.Cap.ROUND);
        update();
    }

    private int red() { return a.sp.getInt("sportRed", 6000); }

    /** New readings may be in. */
    void update() {
        CarCodec.Values v = a.car.values;
        float r1 = v.get(CarCodec.RPM), t1 = v.get(CarCodec.THROTTLE), l1 = v.get(CarCodec.LOAD), c1 = v.get(CarCodec.COOLANT);
        float ps = v.get(CarCodec.SPEED);
        float kmh = !Float.isNaN(ps) ? ps : a.lastSpeed < 0 ? -1 : a.lastSpeed * 3.6f;
        int s = kmh < 0 ? -1 : Math.round(a.mph() ? kmh * 0.621371f : kmh);
        boolean ch = s != speed || Float.compare(t1, throttle) != 0 || Float.compare(l1, load) != 0 || Float.compare(c1, coolant) != 0 || Float.isNaN(r1) != Float.isNaN(rpm);
        speed = s; throttle = t1; load = l1; coolant = c1; rpm = r1;
        turn.to = Float.isNaN(r1) ? 0 : r1;
        if (!turn.still()) go();
        if (ch || a.car.sport.state != shownState || a.car.sport.state == Sport.RUNNING) invalidate();
    }

    private int shownState;

    private void go() {
        if (ticking || !isAttachedToWindow()) return;
        ticking = true;
        frameAt = 0;
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (!turn.still()) go(); }
    @Override protected void onDetachedFromWindow() { ticking = false; Choreographer.getInstance().removeFrameCallback(this); super.onDetachedFromWindow(); }

    @Override public void doFrame(long now) {
        if (!ticking) return;
        long gap = Pace.half() ? 28_000_000L : 0;
        if (frameAt == 0) frameAt = now - 16_000_000L;
        if (now - frameAt >= gap) {
            boolean more = turn.step(Math.min(0.1f, (now - frameAt) / 1e9f));
            frameAt = now;
            if (lit() != drawnLit || round() != drawnRpm) invalidate();
            if (!more) { ticking = false; return; }
        }
        Choreographer.getInstance().postFrameCallback(this);
    }

    private int round() { return Math.round(turn.x / 50) * 50; }
    private boolean engine() { return !Float.isNaN(rpm); }
    private int lit() { return Math.round(N * Math.max(0, Math.min(1, engine() ? turn.x / Sport.top(red()) : Math.max(0, speed) / (a.mph() ? 110f : 180f)))); }

    private void text(Canvas c, String s, Typeface f, float size, int color, float x, float base, Paint.Align al) {
        t.setTypeface(f);
        t.setTextSize(size);
        t.setColor(color);
        t.setTextAlign(al);
        c.drawText(s, x, base, t);
    }

    @Override protected void onDraw(Canvas c) {
        Look L = a.look;
        boolean port = getHeight() > getWidth();
        float w = getWidth(), h = getHeight(), d = port ? Math.min(w, h * 0.56f) : Math.min(h, w * 0.54f), u = d / 560;
        float cx = port ? w / 2 : d / 2 + (w * 0.54f - d) / 2, cy = d / 2 + (port ? 0 : (h - d) / 2) + 14 * u;
        int top = Sport.top(red()), on = drawnLit = lit();
        drawnRpm = round();
        boolean hot = engine() && turn.x >= red();
        // the ring of lights
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(9 * u);
        for (int i = 0; i < N; i++) {
            boolean inRed = engine() && (i + 1f) / N * top > red();
            p.setColor(i < on ? inRed || hot ? L.alert : L.accent : inRed ? (L.alert & 0xFFFFFF) | 0x55000000 : L.track);
            double g = Math.toRadians(135 + 270f * i / (N - 1));
            float x = (float) Math.cos(g), y = (float) Math.sin(g);
            c.drawLine(cx + x * 218 * u, cy + y * 218 * u, cx + x * 256 * u, cy + y * 256 * u, p);
        }
        if (engine()) for (int k = 0; k <= top / 1000; k++) {
            double g = Math.toRadians(135 + 270f * k * 1000 / top);
            text(c, Integer.toString(k), medium, 24 * u, k * 1000 >= red() ? L.alert : L.text2, cx + (float) Math.cos(g) * 188 * u, cy + (float) Math.sin(g) * 188 * u + 8 * u, Paint.Align.CENTER);
        }
        text(c, speed < 0 ? "--" : Integer.toString(speed), light, 178 * u, L.text, cx, cy + 50 * u, Paint.Align.CENTER);
        text(c, a.unitName(), plain, 25 * u, L.text2, cx, cy + 92 * u, Paint.Align.CENTER);
        text(c, engine() ? drawnRpm + " rpm" : a.car.source() == CarLink.OBD ? "Waiting for the engine" : "Engine speed needs an OBD plug", engine() ? medium : plain, (engine() ? 30 : 19) * u, hot ? L.alert : engine() ? L.text : L.text2, cx, cy + 204 * u, Paint.Align.CENTER);
        // beside it: stopwatch and gauges
        float x0 = port ? 0 : w * 0.56f, x1 = w, y0 = port ? d + 20 * u : 0, room = h - y0;
        float q = Math.min((x1 - x0) / 480, room / 560), pad = 28 * q, split = y0 + room * 0.44f;
        Sport s = a.car.sport;
        shownState = s.state;
        card(c, L, x0, y0, x1, split - 10 * q, q);
        String goal = a.mph() ? "0\u201360 mph" : "0\u2013100 km/h";
        text(c, goal, bold, 23 * q, L.text, x0 + pad, y0 + 46 * q, Paint.Align.LEFT);
        text(c, s.source == Sport.PLUG ? "from the car" : "from GPS, about half a second either way", plain, 17 * q, L.text2, x0 + pad, y0 + 72 * q, Paint.Align.LEFT);
        boolean num = s.state == Sport.RUNNING || s.last > 0;
        float mid = (y0 + 72 * q + split - 10 * q) / 2;
        text(c, num ? String.format(Locale.US, "%.1f", s.state == Sport.RUNNING ? s.seconds : s.last) : "--", light, 96 * q, s.state == Sport.RUNNING ? L.accent : L.text, x0 + pad, mid + 36 * q, Paint.Align.LEFT);
        float nw = t.measureText(num ? String.format(Locale.US, "%.1f", s.state == Sport.RUNNING ? s.seconds : s.last) : "--");
        text(c, "s", medium, 30 * q, L.text2, x0 + pad + nw + 10 * q, mid + 36 * q, Paint.Align.LEFT);
        text(c, s.state == Sport.READY ? "Ready" : s.state == Sport.RUNNING ? "Go" : s.state == Sport.DONE ? "Done" : "Stop first", bold, 23 * q, s.state == Sport.READY ? L.accent : L.text2, x1 - pad, mid + 4 * q, Paint.Align.RIGHT);
        float best = a.sp.getFloat(a.mph() ? "sportBest60" : "sportBest", 0);
        if (best > 0) text(c, String.format(Locale.US, "Best %.1f s", best), plain, 19 * q, L.text2, x1 - pad, mid + 34 * q, Paint.Align.RIGHT);
        card(c, L, x0, split + 10 * q, x1, h, q);
        float step = (h - split - 10 * q) / 3;
        bar(c, L, "Throttle", throttle, 100, "%", x0 + pad, x1 - pad, split + 10 * q, step, q, L.accent);
        bar(c, L, "Engine load", load, 100, "%", x0 + pad, x1 - pad, split + 10 * q + step, step, q, L.accent);
        bar(c, L, coolant < 70 ? "Engine cold, go easy" : "Engine temperature", coolant, 130, "\u00b0C", x0 + pad, x1 - pad, split + 10 * q + 2 * step, step, q, coolant >= 110 ? L.alert : coolant < 70 ? L.warn : L.accent);
    }

    private void card(Canvas c, Look L, float l, float tp, float rt, float b, float q) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(L.card);
        r.set(l, tp, rt, b);
        c.drawRoundRect(r, 36 * q, 36 * q, p);
    }

    private void bar(Canvas c, Look L, String name, float v, float full, String unit, float l, float rt, float y, float h, float q, int color) {
        float mid = y + h / 2;
        text(c, name, plain, 20 * q, L.text2, l, mid - 6 * q, Paint.Align.LEFT);
        text(c, Float.isNaN(v) ? "--" : Math.round(v) + " " + unit, medium, 26 * q, L.text, rt, mid - 6 * q, Paint.Align.RIGHT);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(9 * q);
        p.setColor(L.track);
        c.drawLine(l + 5 * q, mid + 18 * q, rt - 5 * q, mid + 18 * q, p);
        if (Float.isNaN(v) || v <= 0) return;
        p.setColor(color);
        c.drawLine(l + 5 * q, mid + 18 * q, l + 5 * q + (rt - l - 10 * q) * Math.min(1, v / full), mid + 18 * q, p);
    }
}
