package xyz.ox1de.cardash;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * The screensaver's modern faces: a big clock with the date, a few things worth knowing, and the music.
 * PARKED puts them beside the car, BIG fills the screen with the time.
 *
 * Nothing here moves by itself: one redraw a minute. The soft light behind it all is painted once into a
 * small picture and stretched, so redrawing under the sleeping cat stays cheap.
 */
final class SaverFace {

    static final int PARKED = 0, BIG = 1, RING = 2;
    static final String[] NAMES = {"Parked", "Big clock", "Ring clock"};
    static final String[] ABOUT = {"Your car in soft light, a large clock and what's worth knowing", "The time fills the screen", "The classic, with a ring of seconds"};

    /** Something worth knowing while parked. */
    static final class Fact {
        final String big, small;
        final boolean warn;
        Fact(String b, String s, boolean w) { big = b; small = s; warn = w; }
    }

    private static final int WHITE = 0xFFF2F5FA, SOFT = 0xFF9AA6BC, WARN = 0xFFFFB454;

    List<Fact> facts = new ArrayList<>();
    String title = "", artist = "";
    Bitmap art;
    int tint;                                            // the album's colour, 0 = none

    private final ClockView v;
    private final TextPaint num = new TextPaint(Paint.ANTI_ALIAS_FLAG), txt = new TextPaint(Paint.ANTI_ALIAS_FLAG), bold = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), pic = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), smooth = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final RectF r = new RectF();
    private final Matrix m = new Matrix();
    private final Drawable prev, next, play, pause, note;
    private Bitmap light, shaderOf;
    private int lightKey;

    SaverFace(ClockView view) {
        v = view;
        Context c = view.getContext();
        num.setFontFeatureSettings("tnum");
        txt.setTypeface(c.getResources().getFont(R.font.ui));
        bold.setTypeface(c.getResources().getFont(R.font.ui_bold));
        thin = c.getResources().getFont(R.font.num_light);
        firm = c.getResources().getFont(R.font.num_medium);
        prev = ic(R.drawable.ic_prev); next = ic(R.drawable.ic_next); play = ic(R.drawable.ic_play); pause = ic(R.drawable.ic_pause); note = ic(R.drawable.ic_music);
    }

    private final Typeface thin, firm;

    private Drawable ic(int id) { return v.getContext().getDrawable(id).mutate(); }

    /** The colour of the light: the album's while music plays, otherwise the hour's. */
    static int mood(int hour, int album) {
        if (album != 0) return album;
        return hour < 5 || hour >= 21 ? 0xFF5B6CFF : hour < 8 ? 0xFFFF9E6B : hour < 17 ? 0xFF55B4FF : hour < 19 ? 0xFFFF8A5C : 0xFF9B7BFF;
    }

    private int al(int c, float a) { return (c & 0xFFFFFF) | Math.round(255 * a) << 24; }

    private void light(Canvas c, float w, float h, int mood, boolean car) {
        int key = mood * 31 + Math.round(w) * 7 + Math.round(h) + (car ? 1 : 0);
        if (light == null || key != lightKey) {
            lightKey = key;
            int bw = Math.max(2, Math.round(w / 8)), bh = Math.max(2, Math.round(h / 8));
            light = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            Canvas b = new Canvas(light);
            b.drawColor(0xFF05070B);
            Paint p = new Paint(Paint.DITHER_FLAG);
            float[] hsv = new float[3];
            Color.colorToHSV(mood, hsv);
            hsv[0] = (hsv[0] + (hsv[0] < 90 ? 325 : 38)) % 360;                // a neighbouring colour, so it isn't one flat wash
            int other = Color.HSVToColor(hsv);
            glow(b, p, bw * 0.98f, bh * 0.02f, bw * 0.62f, al(mood, 0.34f));
            glow(b, p, bw * 0.62f, bh * 1.12f, bw * 0.5f, al(other, 0.20f));
            if (car) glow(b, p, v.carCx / 8, bh * 0.52f, bh * 0.62f, 0x3DDCE8FF);         // a lamp over the bay
        }
        r.set(0, 0, w, h);
        c.drawBitmap(light, null, r, smooth);
    }

    private static void glow(Canvas b, Paint p, float x, float y, float rad, int color) {
        p.setShader(new RadialGradient(x, y, rad, new int[]{color, (color & 0xFFFFFF) | (color >>> 25) << 24, color & 0xFFFFFF}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP));
        b.drawRect(0, 0, b.getWidth(), b.getHeight(), p);
    }

    void draw(Canvas c, int style, boolean car) {
        float w = v.getWidth(), h = v.getHeight();
        boolean wide = w > h;
        float u = wide ? Math.min(h / 720f, w / 1280f) : Math.min(w / 720f, h / 1280f);
        int hour = v.cal.get(Calendar.HOUR_OF_DAY), mood = mood(hour, v.mediaOn && v.mediaPlaying ? tint : 0);
        light(c, w, h, mood, car);
        if (car) v.drawCar(c, h);
        c.save();
        c.translate(v.dx, v.dy);
        if (style == BIG) big(c, w, h, u, wide, mood); else parked(c, w, h, u, car);
        c.restore();
    }

    private void parked(Canvas c, float w, float h, float u, boolean car) {
        float x = car ? w * 0.47f : 72 * u, right = w - 64 * u;
        num.setTypeface(thin);
        num.setTextSize(230 * u);
        String t = v.hh + ":" + v.mm;
        float tw = num.measureText(t), room = right - x - (v.ampm.isEmpty() ? 0 : 70 * u);
        if (tw > room) num.setTextSize(num.getTextSize() * room / tw);
        float cap = num.getTextSize() * 0.7f, facts = this.facts.isEmpty() && v.speed.isEmpty() ? 0 : 104 * u, music = v.mediaOn ? 126 * u : 0;
        float y = (h - (54 * u + cap + facts + music)) / 2;
        text(c, txt, v.date, x + 4 * u, y + 24 * u, 28 * u, SOFT, right - x);
        y += 54 * u + cap;
        num.setColor(WHITE);
        num.setShader(null);
        c.drawText(t, x - 6 * u, y, num);
        if (!v.ampm.isEmpty()) text(c, txt, v.ampm, x + num.measureText(t) + 10 * u, y, 30 * u, SOFT, w);
        if (facts > 0) facts(c, x, y + 38 * u, right, u, false);
        y += facts;
        music(c, x, y + 36 * u, Math.min(right, x + 600 * u), u);
    }

    private void big(Canvas c, float w, float h, float u, boolean wide, int mood) {
        num.setTypeface(firm);
        float size = wide ? h * 0.56f : w * 0.62f;
        num.setTextSize(size);
        float cap = size * 0.7f, gap = 34 * u, x = wide ? w * 0.075f : 64 * u, top = wide ? (h - 2 * cap - gap) / 2 : h * 0.09f;
        num.setColor(0xFFFFFFFF);
        num.setShader(new LinearGradient(0, top, 0, top + 2 * cap + gap, WHITE, MainActivity.blend(mood, 0xFFFFFFFF, 0.25f), Shader.TileMode.CLAMP));
        String hours = v.hh.length() == 1 ? "0" + v.hh : v.hh;
        c.drawText(hours, x, top + cap, num);
        c.drawText(v.mm, x, top + 2 * cap + gap, num);
        num.setShader(null);
        float ix = wide ? x + num.measureText("00") + 80 * u : x + 6 * u, right = w - 64 * u;
        float tall = 40 * u + (v.speed.isEmpty() ? 0 : 1) * 78 * u + facts.size() * 78 * u + (v.mediaOn ? 130 * u : 0), y = wide ? (h - tall) / 2 : top + 2 * cap + gap + 70 * u;
        text(c, txt, v.date + (v.ampm.isEmpty() ? "" : ", " + v.ampm), ix, y + 26 * u, 28 * u, SOFT, right - ix);
        y = facts(c, ix, y + 62 * u, right, u, true);
        music(c, ix, y + 10 * u, Math.min(right, ix + 600 * u), u);
    }

    /** Side by side, or one per line. @return where the next thing can go */
    private float facts(Canvas c, float x, float y, float right, float u, boolean lines) {
        int n = facts.size() + (v.speed.isEmpty() ? 0 : 1);
        for (int i = 0; i < n; i++) {
            Fact f = !v.speed.isEmpty() ? i == 0 ? new Fact(v.speed, "", false) : facts.get(i - 1) : facts.get(i);
            float a = width(bold, f.big, 24 * u), b = f.small.isEmpty() ? 0 : width(txt, f.small, 21 * u) + 10 * u, pw = Math.min(right - x, a + b + 44 * u);
            if (!lines && (pw < a + 44 * u || (pw < a + b + 44 * u && i > 0))) break;       // no room for one more
            r.set(x, y, x + pw, y + 58 * u);
            fill.setColor(f.warn ? 0x33FFB454 : 0x17FFFFFF);
            c.drawRoundRect(r, 29 * u, 29 * u, fill);
            text(c, bold, f.big, x + 22 * u, y + 37.5f * u, 24 * u, f.warn ? WARN : WHITE, pw - 44 * u);
            if (b > 0) text(c, txt, f.small, x + 32 * u + a, y + 37.5f * u, 21 * u, f.warn ? WARN : SOFT, pw - a - 54 * u);
            if (lines) y += 78 * u; else x += pw + 14 * u;
        }
        return y;
    }

    private void music(Canvas c, float x, float y, float right, float u) {
        if (!v.mediaOn) { v.mediaY = -1; return; }
        float hh = 90 * u;
        r.set(x, y, right, y + hh);
        fill.setColor(0x17FFFFFF);
        c.drawRoundRect(r, 28 * u, 28 * u, fill);
        r.set(x + 12 * u, y + 12 * u, x + 78 * u, y + 78 * u);
        if (art == null || art.isRecycled()) {
            fill.setColor(0x1FFFFFFF);
            c.drawRoundRect(r, 18 * u, 18 * u, fill);
            icon(c, note, r.centerX(), r.centerY(), 34 * u, SOFT);
        } else {
            if (shaderOf != art) { pic.setShader(new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)); shaderOf = art; }
            float k = r.width() / Math.min(art.getWidth(), art.getHeight());
            m.setScale(k, k);
            m.postTranslate(r.centerX() - art.getWidth() * k / 2, r.centerY() - art.getHeight() * k / 2);
            pic.getShader().setLocalMatrix(m);
            c.drawRoundRect(r, 18 * u, 18 * u, pic);
        }
        // the keys: mediaHit() finds them where they are drawn, drift included
        float step = 70 * u, end = right - 46 * u, cy = y + hh / 2;
        v.mediaR = 28 * u;
        v.mediaHitR = 35 * u;
        v.mediaY = cy + v.dy;
        for (int i = 0; i < 3; i++) {
            float bx = end - (2 - i) * step;
            v.mediaX[i] = bx + v.dx;
            boolean pr = v.mediaPressed == i;
            if (i == 1 || pr) { fill.setColor(pr ? 0x55FFFFFF : 0x24FFFFFF); c.drawCircle(bx, cy, 30 * u, fill); }
            icon(c, i == 0 ? prev : i == 2 ? next : v.mediaPlaying ? pause : play, bx, cy, 30 * u, WHITE);
        }
        float tx = x + 96 * u, max = end - 2 * step - 40 * u - tx;
        boolean one = artist.isEmpty();
        text(c, bold, title.isEmpty() ? "Music" : title, tx, y + (one ? 53 : 41) * u, 23 * u, WHITE, max);
        if (!one) text(c, txt, artist, tx, y + 68 * u, 19 * u, SOFT, max);
    }

    private static float width(TextPaint p, String s, float size) { p.setTextSize(size); return p.measureText(s); }

    private void text(Canvas c, TextPaint p, String s, float x, float y, float size, int color, float max) {
        p.setTextSize(size);
        p.setColor(color);
        if (p.measureText(s) > max + 0.5f) s = TextUtils.ellipsize(s, p, Math.max(1, max), TextUtils.TruncateAt.END).toString();
        c.drawText(s, x, y, p);
    }

    private void icon(Canvas c, Drawable d, float x, float y, float s, int color) {
        int q = Math.round(s / 2);
        d.setBounds(-q, -q, q, q);
        d.setTint(color);
        c.save();
        c.translate(x, y);
        d.draw(c);
        c.restore();
    }
}
