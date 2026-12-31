package xyz.ox1de.cardash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Choreographer;
import android.view.View;

/**
 * The moving music bars on the island. A small view of its own on top of it: a frame redraws a patch the size of
 * the bars, never the island or the road under it. The island draws the bars itself while it changes shape and
 * hands over once it is still.
 */
final class BeatView extends View implements Choreographer.FrameCallback, Pace.Rider {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float u = 1, step, wide, tall;
    private int bars, gap = 66;
    private boolean running;
    private long drawn;

    BeatView(Context c) { super(c); setVisibility(INVISIBLE); }

    /** Place and size in px of the island's parent. */
    void show(float l, float t, float w, float h, int bars, float step, float wide, float unit, int color, int gap) {
        int x = (int) Math.floor(l), y = (int) Math.floor(t), pw = (int) Math.ceil(w) + 2, ph = (int) Math.ceil(h) + 2;
        android.view.ViewGroup.LayoutParams lp = getLayoutParams();
        if (lp.width != pw || lp.height != ph) { lp.width = pw; lp.height = ph; setLayoutParams(lp); }
        setTranslationX(x);
        setTranslationY(y);
        this.bars = bars;
        this.step = step;
        this.wide = wide;
        this.tall = h / unit;
        this.gap = gap;
        u = unit;
        p.setColor(color);
        if (getVisibility() != VISIBLE) setVisibility(VISIBLE);
        invalidate();
        run(isShown());
    }

    void hide() {
        run(false);
        if (getVisibility() == VISIBLE) setVisibility(INVISIBLE);
    }

    private void run(boolean on) {
        if (on == running) return;
        running = on;
        Choreographer.getInstance().removeFrameCallback(this);
        Pace.riders.remove(this);
        if (on) { Pace.riders.add(this); Choreographer.getInstance().postFrameCallbackDelayed(this, gap); }
    }

    /** While the road moves at half rate the bars go along in its frames, so they cost no frames of their own. */
    @Override public void onRoadFrame(long now) { if (now - drawn >= gap - 12) invalidate(); }

    @Override public void doFrame(long nanos) {
        if (!running) return;
        if (!Pace.leading()) invalidate();
        Choreographer.getInstance().postFrameCallbackDelayed(this, gap <= 17 ? 0 : gap - 10);
    }

    @Override public void onVisibilityAggregated(boolean v) { super.onVisibilityAggregated(v); run(v && getVisibility() == VISIBLE); }

    @Override protected void onDetachedFromWindow() { run(false); super.onDetachedFromWindow(); }

    @Override protected void onDraw(Canvas c) {
        drawn = android.os.SystemClock.uptimeMillis();
        c.scale(u, u);
        paint(c, p, r, 0, tall / 2, bars, step, wide, tall, drawn, 1f, true);
    }

    /** @param amp 1 = playing, 0 = the bars have shrunk to dots */
    static void paint(Canvas c, Paint p, RectF r, float x, float mid, int n, float step, float wide, float tall, long now, float amp, boolean live) {
        for (int i = 0; i < n; i++) {
            float h = wide + (tall - wide) * (live ? Beat.level(i, n, now) : Beat.rest(i)) * amp;
            r.set(x + i * step, mid - h / 2, x + i * step + wide, mid + h / 2);
            c.drawRoundRect(r, wide / 2, wide / 2, p);
        }
    }
}
