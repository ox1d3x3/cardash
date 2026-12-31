package xyz.ox1de.cardash;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** A small picture of the dashboard on the page that changes it. Drag a card there to move it. */
@SuppressLint("ViewConstructor")
final class BoardView extends View {
    private final MainActivity a;
    private final Board b;
    private final Runnable moved;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private int held = -1;
    private float grab, y;
    private boolean changed;

    BoardView(MainActivity m, Board board, Runnable onMoved) { super(m); a = m; b = board; moved = onMoved; setTag("board"); setContentDescription("Picture of the dashboard. Drag a card to move it"); }

    private float tall(int i, float room, float gap) {
        int n = b.cards.size();
        float small = b.has(Board.MUSIC) ? room * 0.26f : (room - gap * (n - 1)) / n;
        return b.cards.get(i) == Board.MUSIC ? room - (small + gap) * (n - 1) : small;
    }

    /** The picture's sides follow the real dashboard's. */
    private float railX() { return !a.port && a.railLeft() ? 0.025f : 0.905f; }
    private float left() { return getWidth() * (a.port || !a.cardsLeft() ? (a.railLeft() && !a.port ? 0.635f : 0.54f) : a.railLeft() ? 0.12f : 0.025f); }
    private float right() { return left() + getWidth() * 0.34f; }
    private float top() { return getHeight() * 0.12f; }
    private float gap() { return getHeight() * 0.035f; }
    private float room() { return getHeight() * 0.95f - top(); }

    @Override protected void onDraw(Canvas c) {
        Look L = a.look;
        float w = getWidth(), h = getHeight(), rad = h * 0.06f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(L.bg);
        c.drawRoundRect(0, 0, w, h, rad, rad, p);
        // the road and the car
        boolean flip = !a.port && a.cardsLeft(), across = !a.port && a.cardsLeft() != a.railLeft();
        float mid = w * (b.cards.isEmpty() ? 0.45f : across ? flip ? 0.63f : 0.37f : flip ? 0.73f : 0.27f);
        p.setColor(L.track);
        p.setStrokeWidth(h * 0.014f);
        c.drawLine(mid - w * 0.05f, h * 0.42f, mid - w * 0.2f, h * 0.95f, p);
        c.drawLine(mid + w * 0.05f, h * 0.42f, mid + w * 0.2f, h * 0.95f, p);
        p.setColor(L.text2);
        c.drawRoundRect(mid - w * 0.07f, h * 0.56f, mid + w * 0.07f, h * 0.84f, h * 0.05f, h * 0.05f, p);
        // the island and the app rail
        p.setColor(0xFF05070B);
        c.drawRoundRect(w * 0.37f, h * 0.025f, w * 0.63f, h * 0.09f, h, h, p);
        p.setColor(L.cardHi);
        c.drawRoundRect(w * railX(), top(), w * (railX() + 0.07f), h * 0.95f, h * 0.05f, h * 0.05f, p);
        // the speed
        p.setTypeface(getResources().getFont(R.font.num_light));
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(L.text);
        boolean ring = b.speed == Board.RING;
        p.setTextSize(h * (ring ? 0.13f : 0.2f));
        float sx = w * (b.cards.isEmpty() || !flip ? !a.port && a.railLeft() ? 0.2f : 0.13f : a.railLeft() ? 0.87f : 0.78f), sy = h * 0.2f;
        c.drawText("60", sx, sy + h * (ring ? 0.045f : 0.06f), p);
        if (b.speed != Board.NUMBERS) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(h * 0.022f);
            for (int i = 0; i < 2; i++) {
                p.setColor(i == 0 ? L.track : L.accent);
                if (ring) { r.set(sx - h * 0.14f, sy - h * 0.14f, sx + h * 0.14f, sy + h * 0.14f); c.drawArc(r, 135, i == 0 ? 270 : 100, false, p); }
                else c.drawLine(sx - h * 0.14f, sy + h * 0.13f, sx + h * (i == 0 ? 0.14f : -0.03f), sy + h * 0.13f, p);
            }
            p.setStyle(Paint.Style.FILL);
        }
        // the cards; the one being dragged on top
        p.setTypeface(getResources().getFont(R.font.ui_bold));
        p.setTextSize(h * 0.075f);
        float at = top(), hy = 0;
        for (int i = 0; i < b.cards.size(); i++) {
            float t = tall(i, room(), gap());
            if (i == held) hy = t; else card(c, i, at, t, L);
            at += t + gap();
        }
        if (held >= 0) card(c, held, Math.max(0, Math.min(h - hy, y - grab)), hy, L);
    }

    private void card(Canvas c, int i, float t, float h, Look L) {
        p.setColor(i == held ? L.accent : L.cardHi);
        c.drawRoundRect(left(), t, right(), t + h, getHeight() * 0.05f, getHeight() * 0.05f, p);
        p.setColor(i == held ? L.card : L.text);
        c.drawText(Board.CARDS[b.cards.get(i)], (left() + right()) / 2, t + h / 2 + p.getTextSize() * 0.35f, p);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                if (e.getX() < left() || e.getX() > right()) return false;
                float at = top();
                held = -1;
                changed = false;
                for (int i = 0; i < b.cards.size(); i++) {
                    float t = tall(i, room(), gap());
                    if (y >= at && y < at + t + gap()) { held = i; grab = y - at; }
                    at += t + gap();
                }
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                if (held < 0) break;
                // it changes places once its middle passes the neighbour's middle
                float mid = y - grab + tall(held, room(), gap()) / 2, at = top();
                for (int i = 0; i < b.cards.size(); i++) {
                    float t = tall(i, room(), gap()), m = at + t / 2;
                    if (i == held - 1 && mid < m || i == held + 1 && mid > m) { b.move(held, i); held = i; changed = true; break; }
                    at += t + gap();
                }
                break;
            }
            default:
                held = -1;
                if (changed) { changed = false; post(moved); }
                break;
        }
        invalidate();
        return true;
    }
}
