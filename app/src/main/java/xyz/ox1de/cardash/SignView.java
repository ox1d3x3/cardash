package xyz.ox1de.cardash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** The speed limit as a round road sign. Fills with red while you are over it. */
final class SignView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int value;
    private boolean over;

    SignView(Context c) {
        super(c);
        p.setTypeface(getResources().getFont(R.font.num_medium));
        p.setTextAlign(Paint.Align.CENTER);
        setVisibility(GONE);
    }

    /** @param v 0 hides the sign */
    void show(int v, boolean isOver) {
        MainActivity.vis(this, v > 0);
        if (v == value && isOver == over) return;
        value = v;
        over = isOver;
        setContentDescription("Speed limit " + v);
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float x = getWidth() / 2f, r = Math.min(x, getHeight() / 2f) - 1;
        p.setColor(0xFFFFFFFF);
        c.drawCircle(x, r + 1, r, p);
        p.setColor(0xFFD3262E);
        c.drawCircle(x, r + 1, r * 0.94f, p);
        if (!over) { p.setColor(0xFFFFFFFF); c.drawCircle(x, r + 1, r * 0.74f, p); }
        p.setColor(over ? 0xFFFFFFFF : 0xFF14171C);
        p.setTextSize(r * (value > 99 ? 0.72f : 0.9f));
        c.drawText(Integer.toString(value), x, r + 1 - (p.ascent() + p.descent()) / 2, p);
    }
}
