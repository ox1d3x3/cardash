package xyz.ox1de.cardash;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/**
 * Distance lines over the reversing camera: red at half a metre, amber at one, green at two and three. They are a
 * still picture on top of the video, so they cost nothing while it plays. Metres are written beside them only
 * once the driver has lined them up: before that they would be a guess. In that mode four handles can be dragged.
 */
@SuppressLint("ViewConstructor")
final class GuideView extends View {
    private static final int RED = 0xFFFF4D57, AMBER = 0xFFFFB02E, GREEN = 0xFF4CD98A;
    private static final float[] AT = {0.5f, 1, 2, 3};
    private static final int[] COLOR = {RED, AMBER, GREEN, GREEN};
    private static final String[] NAME = {"0.5 m", "1 m", "2 m", "3 m"};

    final MainActivity a;
    Guide guide;
    boolean adjusting;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF done = new RectF(), reset = new RectF();
    private final float[] p = new float[2], q = new float[2];
    private int held = -1;
    private float dx, dy;

    GuideView(MainActivity m) {
        super(m);
        a = m;
        guide = new Guide(m.sp.getString("guide", null));
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        txt.setTypeface(m.getResources().getFont(R.font.ui_bold));
        txt.setShadowLayer(4, 0, 1, 0xCC000000);
        setContentDescription("Distance lines");
    }

    void adjust(boolean on) {
        adjusting = on;
        held = -1;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), u = h / 720f;
        boolean sure = adjusting || a.sp.contains("guide");
        for (int pass = 0; pass < 2; pass++) {                      // a dark edge first, so they show on any ground
            for (int i = 0; i < AT.length; i++) {
                line.setStrokeWidth((pass == 0 ? 11 : 6) * u);
                line.setColor(pass == 0 ? 0x88000000 : COLOR[i]);
                guide.at(0, AT[i], p);
                guide.at(1, AT[i], q);
                c.drawLine(p[0] * w, p[1] * h, q[0] * w, q[1] * h, line);
                if (i == 0) continue;
                for (int side = 0; side < 2; side++) {
                    guide.at(side, AT[i - 1], p);
                    guide.at(side, AT[i], q);
                    c.drawLine(p[0] * w, p[1] * h, q[0] * w, q[1] * h, line);
                }
            }
        }
        txt.setTextSize(24 * u);
        txt.setTextAlign(Paint.Align.LEFT);
        if (sure) for (int i = 0; i < AT.length; i++) {
            guide.at(1, AT[i], q);
            txt.setColor(COLOR[i]);
            c.drawText(NAME[i], Math.min(w - 74 * u, q[0] * w + (adjusting ? 40 : 14) * u), q[1] * h + 8 * u, txt);
        }
        if (!adjusting) return;
        for (int i = 0; i < 4; i++) {
            fill.setColor(held == i ? 0xFFFFFFFF : 0xCCFFFFFF);
            c.drawCircle(guide.q[i * 2] * w, guide.q[i * 2 + 1] * h, 19 * u, fill);
            fill.setColor(0xFF10141C);
            c.drawCircle(guide.q[i * 2] * w, guide.q[i * 2 + 1] * h, 9 * u, fill);
        }
        txt.setColor(0xFFFFFFFF);
        txt.setTextAlign(Paint.Align.CENTER);
        c.drawText("Mark the ground 0.5 m and 3 m behind the car, as wide as the car.", w / 2, 116 * u, txt);
        c.drawText("Drag the four dots onto the marks.", w / 2, 150 * u, txt);
        reset.set(w / 2 - 210 * u, 172 * u, w / 2 - 14 * u, 236 * u);
        done.set(w / 2 + 14 * u, 172 * u, w / 2 + 210 * u, 236 * u);
        pill(c, reset, "Start over", 0xCC222B3F, 0xFFFFFFFF, u);
        pill(c, done, "Done", 0xFFF2F5FA, 0xFF10141C, u);
    }

    private void pill(Canvas c, RectF r, String s, int back, int ink, float u) {
        fill.setColor(back);
        c.drawRoundRect(r, 32 * u, 32 * u, fill);
        fill.setColor(ink);
        fill.setTextSize(24 * u);
        fill.setTypeface(txt.getTypeface());
        fill.setTextAlign(Paint.Align.CENTER);
        c.drawText(s, r.centerX(), r.centerY() + 8 * u, fill);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!adjusting) return false;                                // the camera's own taps
        float x = e.getX(), y = e.getY(), w = getWidth(), h = getHeight();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float best = h / 8;
                held = -1;
                for (int i = 0; i < 4; i++) {
                    float d = (float) Math.hypot(guide.q[i * 2] * w - x, guide.q[i * 2 + 1] * h - y);
                    if (d < best) { best = d; held = i; dx = guide.q[i * 2] * w - x; dy = guide.q[i * 2 + 1] * h - y; }
                }
                if (held < 0 && done.contains(x, y)) {
                    a.sp.edit().putString("guide", guide.text()).apply();
                    adjust(false);
                    a.toast("Distance lines saved");
                } else if (held < 0 && reset.contains(x, y)) guide = new Guide(null);
                break;
            }
            case MotionEvent.ACTION_MOVE:
                if (held >= 0) guide.move(held, (x + dx) / w, (y + dy) / h);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                held = -1;
                break;
            default: break;
        }
        invalidate();
        return true;
    }
}
