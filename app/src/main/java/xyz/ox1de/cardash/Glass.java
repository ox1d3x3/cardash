package xyz.ox1de.cardash;

import android.annotation.TargetApi;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RecordingCanvas;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;

/**
 * Frosted glass for the cards. What the road (or the wallpaper) shows is kept as a list of drawing commands, which
 * the graphics chip draws once more at a quarter of the size and blurs; every card shows its part of that. Where a
 * card lies beside the road, the houses and lights from the road's outer side pass behind it, drawn out wide.
 *
 * Needs Android 12. Nothing in here may be touched on older units: they don't know these classes.
 */
@TargetApi(31)
final class Glass {
    private static final float SMALL = 0.25f, SIDE = 0.24f;      // the picture's size; how much of the road's outer side glows beside it

    private final MainActivity a;
    private final RenderNode road = new RenderNode("road"), blur = new RenderNode("glass");
    private long told;
    private final java.util.List<java.lang.ref.WeakReference<Pane>> panes = new java.util.ArrayList<>();

    Glass(MainActivity m) { a = m; }

    /** The road's own drawing goes through here, so that its commands can be used twice. */
    void through(View v, Canvas c, java.util.function.Consumer<Canvas> draw) {
        road.setPosition(0, 0, v.getWidth(), v.getHeight());
        RecordingCanvas r = road.beginRecording();
        try { draw.accept(r); } finally { road.endRecording(); }
        c.drawRenderNode(road);
    }

    private View source() { return a.wallOn ? a.wallIv : a.carBox; }

    /** The blurred picture, made from what is on the screen right now. */
    private void record(View v) {
        int w = Math.max(1, Math.round(v.getWidth() * SMALL)), h = Math.max(1, Math.round(v.getHeight() * SMALL));
        float soft = Math.max(1, a.dk(44) * SMALL);
        blur.setPosition(0, 0, w, h);
        blur.setRenderEffect(RenderEffect.createBlurEffect(soft, soft, Shader.TileMode.CLAMP));
        RecordingCanvas c = blur.beginRecording();
        try {
            c.drawColor(a.look.bg);
            c.scale(SMALL, SMALL);
            if (v == a.wallIv) v.draw(c); else if (road.hasDisplayList()) c.drawRenderNode(road);
        } finally { blur.endRecording(); }
    }

    /** The road drew something new: the glass over it does too, at most 30 times a second. */
    void moved() {
        long now = SystemClock.uptimeMillis();
        if (now - told < 30) return;
        told = now;
        again();
    }

    void again() {
        for (int i = panes.size() - 1; i >= 0; i--) {
            Pane p = panes.get(i).get();
            if (p == null || p.getCallback() == null) panes.remove(i); else p.invalidateSelf();
        }
    }

    /** @param wash a colour for the upper left corner, 0 = none */
    Drawable pane(float r, int wash) {
        Pane p = new Pane(r, wash);
        panes.add(new java.lang.ref.WeakReference<>(p));
        return p;
    }

    private final class Pane extends Drawable {
        private final float round;
        private final int wash;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path shape = new Path();
        private final RectF r = new RectF();
        private final int[] here = new int[2], there = new int[2];
        private Shader tint;

        Pane(float radius, int w) { round = radius; wash = w; }

        @Override protected void onBoundsChange(android.graphics.Rect b) {
            r.set(b);
            shape.rewind();
            shape.addRoundRect(r, round, round, Path.Direction.CW);
            int thin = (a.look.card & 0xFFFFFF) | (a.look.light ? 0x99000000 : 0x8C000000);
            tint = wash == 0 ? new android.graphics.LinearGradient(0, r.top, 0, r.bottom, thin, thin, Shader.TileMode.CLAMP)
                    : new android.graphics.LinearGradient(r.left, r.top, r.right, r.bottom, new int[]{(wash & 0xFFFFFF) | (thin & 0xFF000000), thin, thin}, null, Shader.TileMode.CLAMP);
        }

        @Override public void draw(Canvas c) {
            View from = source();
            if (!(getCallback() instanceof View) || !c.isHardwareAccelerated() || from.getWidth() == 0) {      // a picture of the screen, say
                p.setStyle(Paint.Style.FILL);
                p.setColor(a.look.card);
                c.drawRoundRect(r, round, round, p);
                return;
            }
            record(from);
            View me = (View) getCallback();
            me.getLocationInWindow(here);
            from.getLocationInWindow(there);
            float w = from.getWidth(), h = from.getHeight(), x = there[0] - here[0], y = there[1] - here[1];
            View root = me.getRootView();
            float sw = root.getWidth(), sh = root.getHeight(), left = there[0], right = sw - there[0] - w, below = sh - there[1] - h;
            int all = c.save();
            c.clipPath(shape);
            float cx = r.centerX(), cy = r.centerY(), lap = a.dk(48);      // cards reach a little over the road's edge: one picture per card, no seam
            if (cy > y + h) part(c, x, y + h - lap, x + w, y + h + below, 0, w * SIDE);
            else if (cx > x + w) part(c, x + w - lap, y, x + w + right, y + h, w * SIDE, 0);
            else if (cx < x) part(c, x - left, y, x + lap, y + h, w, w * (1 - SIDE));
            else part(c, x, y, x + w, y + h, 0, w);
            c.restoreToCount(all);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF000000);
            p.setShader(tint);
            c.drawRoundRect(r, round, round, p);
            p.setShader(null);
            float edge = Math.max(1, a.dk(1.5f));                       // the light on the rim
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(edge);
            p.setColor(a.look.light ? 0x8CFFFFFF : 0x2EFFFFFF);
            c.drawRoundRect(r.left + edge / 2, r.top + edge / 2, r.right - edge / 2, r.bottom - edge / 2, round - edge / 2, round - edge / 2, p);
        }

        /** Fills a place with the picture from one x to another; the other way round if the first is larger. */
        private void part(Canvas c, float l, float t, float right, float bottom, float from, float to) {
            if (l >= r.right || right <= r.left || t >= r.bottom || bottom <= r.top) return;
            int one = c.save();
            c.clipRect(l, t, right, bottom);
            float s = (right - l) / (to - from);
            c.translate(l - from * s, t);
            c.scale(s / SMALL, (bottom - t) / source().getHeight() / SMALL);
            c.drawRenderNode(blur);
            c.restoreToCount(one);
        }

        @Override public void setAlpha(int x) { }
        @Override public void setColorFilter(ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
