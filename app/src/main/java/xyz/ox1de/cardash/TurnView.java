package xyz.ox1de.cardash;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

/** The next turn as a road sign over the road: the maps app's own arrow, how far, and what to do. */
final class TurnView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint t = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final android.graphics.Typeface num, words;
    private final Drawable plain;
    private Turn turn;
    private Bitmap arrow;

    TurnView(Context c) {
        super(c);
        num = getResources().getFont(R.font.num_medium);
        words = getResources().getFont(R.font.ui_bold);
        plain = c.getDrawable(R.drawable.ic_map).mutate();
        plain.setTint(0xFFFFFFFF);
        setVisibility(GONE);
    }

    void show(Turn x, Bitmap icon) {
        turn = x;
        arrow = icon;
        setContentDescription("Next turn: " + x.far + " " + x.what);
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        if (turn == null) return;
        float h = getHeight(), w = getWidth(), u = h / 112;
        r.set(0, 0, w, h);
        p.setColor(0xFFFFFFFF);
        c.drawRoundRect(r, 28 * u, 28 * u, p);
        r.inset(3 * u, 3 * u);
        p.setColor(turn.near() ? 0xFF0B7A3B : 0xFF1257B8);              // green once it is close: the turn is now
        c.drawRoundRect(r, 25 * u, 25 * u, p);
        p.setColor(0xFFFFFFFF);
        r.set(18 * u, 18 * u, 94 * u, 94 * u);
        if (arrow != null) c.drawBitmap(arrow, null, r, p);
        else { plain.setBounds(Math.round(r.left), Math.round(r.top), Math.round(r.right), Math.round(r.bottom)); plain.draw(c); }
        float x = 110 * u, room = w - x - 18 * u;
        t.setColor(0xFFFFFFFF);
        boolean far = !turn.far.isEmpty();
        if (far) {
            t.setTypeface(num);
            t.setTextSize(46 * u);
            c.drawText(turn.far, x, turn.what.isEmpty() ? 72 * u : 55 * u, t);
        }
        t.setTypeface(words);
        t.setTextSize((far ? 20 : 24) * u);
        c.drawText(TextUtils.ellipsize(turn.what, t, room, TextUtils.TruncateAt.END).toString(), x, far ? 86 * u : 65 * u, t);
    }
}
