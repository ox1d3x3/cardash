package xyz.ox1de.cardash;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/**
 * The island: a black capsule at the top of the screen. At rest it is the clock. Music, a call, a
 * message, the way back to Android Auto, a turn from the maps app, a volume change or an open door grow out of it, and a tap opens
 * the full version with its buttons. A second thing going on waits beside it as a round bubble.
 *
 * Which one shows is decided by urgency (see {@link #pick}). Something that needs the driver (a door
 * open, a call) can't be covered by something that doesn't.
 *
 * One view, drawn by hand: changing shape is one rounded rectangle and two fading contents, never a
 * layout pass. It draws only while it is changing; at rest it costs nothing. Touches outside the
 * capsule fall through to whatever is under it.
 */
public class IslandView extends View {

    static final int IDLE = 0, MUSIC = 1, NAV = 2, LINK = 3, VOLUME = 4, MESSAGE = 5, DOOR = 6, WARN = 7, ASK = 8, CALL = 9, KINDS = 10;

    interface Host {
        void islandPrev();
        void islandPlayPause();
        void islandNext();
        void islandOpenPlayer();
        void islandRead();
        void islandOpenMessage();
        void islandAnswer(boolean yes);
        void islandOpenCar();
        void islandOpenHealth();
        void islandHush();
        void islandOpenNav();
        void islandClock();
        void islandBackToLink();
        boolean islandMoving();
    }

    static final int INK = 0xFF080B12, WHITE = 0xFFF2F5FA, SOFT = 0xFFAAB5C9, RAISED = 0xFF222B3F, AMBER = 0xFFFFB454,
            BLUE = 0xFF8CC8FF, GREEN = 0xFF6FE0A4, RED = 0xFFD9364A, LINE = 0xFF39435A;
    static final int[][] SMALL = {{116, 52}, {330, 52}, {384, 52}, {408, 52}, {300, 52}, {372, 52}, {384, 52}, {384, 52}, {384, 52}, {330, 52}};
    static final int[][] BIG = {null, {560, 180}, {560, 124}, null, null, {620, 124}, {560, 184}, {600, 136}, {540, 124}, {540, 124}};

    Host host;
    boolean enabled = true;           // off: only the clock, never grows

    // what there is to show
    String clock = "";
    boolean playing;
    String title = "", artist = "";
    Bitmap art;
    int artTint = BLUE;
    float progress;                   // 0..1, read when the open music view draws
    String navTitle, navText;
    Bitmap navIcon;
    String linkName;                  // "Android Auto" while it runs behind the dashboard
    int volume, volumeMax = 1;
    long volumeUntil;
    String msgFrom, msgText;
    long msgUntil;
    String doorText, doorHint;
    int doorMask;                     // bit per DOOR_FL..BONNET that is open
    String warnText, warnHint;        // heat or battery trouble
    String askText, askHint;          // voice control: what it heard so far, or its answer
    String caller;
    boolean canAnswer, canDecline;

    int shown = IDLE, bubble = -1, chosen = -1;
    boolean open;

    // the shape on screen and the one it is heading for
    private float w, h, r, bx, w0, h0, r0, w1, h1, r1, b0, b1;
    private int from = IDLE;
    private boolean fromOpen;
    private long animAt = -1;
    private static final int MS = 420;

    private final float u;            // px per design unit
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), pic = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint num = new TextPaint(Paint.ANTI_ALIAS_FLAG), txt = new TextPaint(Paint.ANTI_ALIAS_FLAG), bold = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Matrix m = new Matrix();
    private Bitmap shaderOf;
    private final Drawable iMic, iWarn, iDoor, iMsg, iPhone, iPrev, iNext, iPlay, iPause, iVol, iNav, iLink;
    private final int[] hit = new int[12];     // up to three buttons in the open view: l t r b, view px
    private int hits, pressed = -2;
    private StaticLayout msgLayout;
    private String msgLayoutOf;
    private int msgLayoutW;

    public IslandView(Context c) { this(c, null); }

    public IslandView(Context c, AttributeSet a) {
        super(c, a);
        u = c.getResources().getDisplayMetrics().density * scale(c);
        iMic = ic(R.drawable.ic_mic);
        iWarn = ic(R.drawable.ic_warn);
        iDoor = ic(R.drawable.ic_door);
        iMsg = ic(R.drawable.ic_message);
        iPhone = ic(R.drawable.ic_phone);
        iPrev = ic(R.drawable.ic_prev);
        iNext = ic(R.drawable.ic_next);
        iPlay = ic(R.drawable.ic_play);
        iPause = ic(R.drawable.ic_pause);
        iVol = ic(R.drawable.ic_volume);
        iNav = ic(R.drawable.ic_map);
        iLink = ic(R.drawable.ic_return);
        num.setTypeface(c.getResources().getFont(R.font.num_medium));
        num.setFontFeatureSettings("tnum");
        txt.setTypeface(c.getResources().getFont(R.font.ui));
        bold.setTypeface(c.getResources().getFont(R.font.ui_bold));
        w = w1 = SMALL[0][0]; h = h1 = SMALL[0][1]; r = r1 = 26;
        setContentDescription("Clock and what's going on");
    }

    /** The design is drawn for a 1212 dp wide screen; narrower ones get a slightly smaller island. */
    static float scale(Context c) {
        android.util.DisplayMetrics d = c.getResources().getDisplayMetrics();
        float wide = d.widthPixels / d.density;
        return Math.max(0.62f, Math.min(1f, wide / 1212f));
    }

    private Drawable ic(int id) { return getContext().getDrawable(id).mutate(); }

    int heightNeeded() { return Math.round((14 + 184 + 8) * u); }

    // ------------------------------------------------------------------ what's going on

    void setClock(String s) { if (!s.equals(clock)) { clock = s; invalidate(); } }

    void setMusic(boolean on, String t, String a) {
        t = t == null ? "" : t;
        a = a == null ? "" : a;
        if (on == playing && t.equals(title) && a.equals(artist)) return;
        playing = on;
        title = t;
        artist = a;
        update();
    }

    void setArt(Bitmap b, int tint) {
        if (b == art && tint == artTint) return;
        art = b;
        artTint = tint == 0 ? BLUE : tint;
        if (shown == MUSIC || bubble == MUSIC) invalidate();
    }

    /** Only the open music view shows the position; anywhere else this draws nothing. */
    void setProgress(float p) {
        progress = p;
        if (shown == MUSIC && open) invalidate();
    }

    void setNav(String t, String x, Bitmap icon) { navTitle = t; navText = x; navIcon = icon; update(); }

    /** Android Auto or CarPlay runs behind the dashboard: one tap goes back. null = it doesn't. */
    void setLink(String name) {
        if (TextUtils.equals(name, linkName)) return;
        linkName = name;
        update();
    }

    void showVolume(int v, int max) {
        volume = v;
        volumeMax = Math.max(1, max);
        volumeUntil = SystemClock.uptimeMillis() + 1600;
        update();
        later(1650);
    }

    void showMessage(String who, String text) {
        msgFrom = who;
        msgText = text;
        msgUntil = SystemClock.uptimeMillis() + 12_000;
        if (chosen == MESSAGE) chosen = -1;
        update();
        later(12_050);
    }

    void clearMessage() { msgFrom = msgText = null; update(); }

    void setDoor(String text, String hint, int mask) {
        if (TextUtils.equals(text, doorText) && mask == doorMask) return;
        doorText = text;
        doorHint = hint;
        doorMask = mask;
        update();
    }

    /** null = all is well. A new warning opens by itself. */
    void setWarn(String text, String hint) {
        if (TextUtils.equals(text, warnText)) return;
        warnText = text;
        warnHint = hint;
        if (text != null && caller == null) { open = false; chosen = -1; }
        update();
        if (text != null && enabled && shown == WARN) toggle(true);
    }

    /** Voice control: open for as long as it listens or answers. null = done. */
    void setAsk(String text, String hint) {
        boolean isNew = text != null && askText == null;
        if (isNew) { open = false; chosen = -1; }
        askText = text;
        askHint = hint;
        update();
        if (isNew && shown == ASK) toggle(true);
        else if (shown == ASK) invalidate();
    }

    void setCall(String who, boolean answer, boolean decline) {
        boolean isNew = who != null && caller == null;
        caller = who;
        canAnswer = answer;
        canDecline = decline;
        if (isNew) { open = false; chosen = -1; }
        update();
        if (isNew && enabled && (answer || decline)) toggle(true);     // a ringing call opens by itself
    }

    private final Runnable check = this::update;
    private void later(long ms) { removeCallbacks(check); postDelayed(check, ms); }

    private boolean active(int k) {
        long now = SystemClock.uptimeMillis();
        switch (k) {
            case MUSIC: return playing && !title.isEmpty();
            case NAV: return navTitle != null;
            case LINK: return linkName != null;
            case VOLUME: return now < volumeUntil;
            case MESSAGE: return msgFrom != null && (now < msgUntil || (open && shown == MESSAGE));
            case DOOR: return doorText != null;
            case WARN: return warnText != null;
            case ASK: return askText != null;
            case CALL: return caller != null;
            default: return true;
        }
    }

    /** The most urgent thing going on, unless the driver tapped the bubble to see the other one. */
    private int pick(int skip) {
        if (!enabled) return askText != null && skip != ASK ? ASK : IDLE;     // asked for by a tap: always shown
        if (skip < 0 && chosen >= 0 && active(chosen) && !(active(CALL) && chosen != CALL)) return chosen;
        for (int k = KINDS - 1; k > 0; k--) if (k != skip && active(k)) return k;
        return IDLE;
    }

    void update() {
        if (chosen >= 0 && !active(chosen)) chosen = -1;
        int k = pick(-1);
        int b = pick(k);
        if (b == IDLE || b == VOLUME || k == IDLE || k == VOLUME) b = k == VOLUME ? bubble : -1;
        if (b >= 0 && (!active(b) || b == k)) b = -1;
        boolean o = open && k == shown;
        if (k == VOLUME && open) return;          // don't fold an open view for a volume click
        go(k, o, b);
        String d = k == CALL ? "Call from " + caller : k == DOOR ? doorText : k == WARN ? warnText : k == ASK ? askText : k == MESSAGE ? "Message from " + msgFrom
                : k == MUSIC ? "Playing " + title : k == NAV ? navTitle : k == LINK ? "Back to " + linkName : "";
        setContentDescription(clock + (d.isEmpty() ? "" : ", " + d));
    }

    void toggle(boolean o) {
        if (o && BIG[shown] == null) return;
        go(shown, o, bubble);
        removeCallbacks(fold);
        if (o && shown != CALL && shown != ASK) postDelayed(fold, 9000);         // left open: folds itself away
    }

    private final Runnable fold = () -> { if (open) { toggle(false); update(); } };

    private void go(int k, boolean o, int b) {
        if (k == shown && o == open && b == bubble) { invalidate(); return; }
        if (k != shown || o != open) { from = shown; fromOpen = open; }
        else { from = k; fromOpen = o; }
        shown = k;
        open = o;
        boolean gone = b < 0;
        b0 = bx;
        b1 = gone ? 0f : 1f;
        if (!gone) bubble = b;
        else if (bx == 0f) bubble = -1;
        w0 = w; h0 = h; r0 = r;
        int[] s = o ? BIG[k] : SMALL[k];
        w1 = s[0]; h1 = s[1]; r1 = o ? 38 : 26;
        animAt = SystemClock.uptimeMillis();
        if (!isShown() || !android.animation.ValueAnimator.areAnimatorsEnabled()) settle();
        postInvalidateOnAnimation();
    }

    private void settle() {
        w = w1; h = h1; r = r1; bx = b1;
        if (b1 == 0f) bubble = -1;
        animAt = -1;
        from = shown;
        fromOpen = open;
    }

    // ------------------------------------------------------------------ touch

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressed = at(x, y);
                if (pressed == -2) return false;
                invalidate();
                return true;
            case MotionEvent.ACTION_UP: {
                int p = pressed;
                pressed = -2;
                invalidate();
                if (p != -2 && p == at(x, y)) { performClick(); tap(p); }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                pressed = -2;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    @Override public boolean performClick() { return super.performClick(); }

    /** -2 outside, -1 the capsule, -3 the bubble, 0.. a button. */
    private int at(float x, float y) {
        float cx = getWidth() / 2f, t = 14 * u, slack = 8 * u;
        if (open) for (int i = 0; i < hits; i++) if (x >= hit[i * 4] && x <= hit[i * 4 + 2] && y >= hit[i * 4 + 1] && y <= hit[i * 4 + 3]) return i;
        if (Math.abs(x - cx) <= w1 * u / 2 + slack && y <= t + h1 * u + slack) return -1;
        float bl = cx + w1 * u / 2 + 10 * u;
        if (bubble >= 0 && b1 > 0 && x >= bl - slack && x <= bl + 52 * u + slack && y <= t + 52 * u + slack) return -3;
        return -2;
    }

    private void tap(int p) {
        if (host == null) return;
        if (p == -3 && bubble == LINK || p == -1 && shown == LINK) { host.islandBackToLink(); return; }
        if (p == -3) { chosen = bubble; open = false; update(); return; }
        if (p == -1) {
            if (shown == IDLE) host.islandClock();
            else if (!open) toggle(true);
            else if (shown == MUSIC) host.islandOpenPlayer();
            else if (shown == DOOR) { toggle(false); host.islandOpenCar(); }
            else if (shown == ASK) host.islandHush();
            else if (shown == WARN) { toggle(false); host.islandOpenHealth(); }
            else if (shown == NAV) host.islandOpenNav();
            else if (shown == MESSAGE && !host.islandMoving()) { host.islandOpenMessage(); clearMessage(); }
            else if (shown != CALL) toggle(false);
            return;
        }
        removeCallbacks(fold);
        postDelayed(fold, 9000);
        if (shown == MUSIC) {
            if (p == 0) host.islandPrev(); else if (p == 1) host.islandPlayPause(); else host.islandNext();
        } else if (shown == MESSAGE) {
            host.islandRead();
        } else if (shown == CALL) {
            boolean yes = canAnswer && (p == 1 || !canDecline);
            host.islandAnswer(yes);
        }
    }

    // ------------------------------------------------------------------ drawing

    /** Quick out, a small overshoot, settles: the same curve as the design's cubic-bezier(.2,1.25,.35,1). */
    static float spring(float t) {
        if (t >= 1f) return 1f;
        float k = 1f - t;
        return 1f - k * k * k * (float) Math.cos(t * 4.2f) * (1f + 0.6f * t);
    }

    @Override
    protected void onDraw(Canvas c) {
        float t = 1f;
        if (animAt >= 0) {
            t = Math.min(1f, (SystemClock.uptimeMillis() - animAt) / (float) MS);
            float s = spring(t);
            w = w0 + (w1 - w0) * s; h = h0 + (h1 - h0) * s; r = r0 + (r1 - r0) * Math.min(1f, s);
            bx = Math.max(0f, b0 + (b1 - b0) * s);
            if (t >= 1f) settle();
            else postInvalidateOnAnimation();
        }
        int sv = c.save();
        c.translate(getWidth() / 2f, 14 * u);
        c.scale(u, u);
        fill.setColor(INK);
        rf.set(-w / 2, 0, w / 2, h);
        c.drawRoundRect(rf, Math.min(r, h / 2), Math.min(r, h / 2), fill);
        if (pressed == -1 || pressed == -3) { fill.setColor(0x14FFFFFF); if (pressed == -1) c.drawRoundRect(rf, Math.min(r, h / 2), Math.min(r, h / 2), fill); }
        if (bubble >= 0 && bx > 0.02f) bubble(c);
        // the old content fades in the first third, the new one comes up after it
        c.clipRect(-w / 2, 0, w / 2, h);
        if (t < 0.34f && !(from == shown && fromOpen == open)) content(c, from, fromOpen, 1f - t / 0.34f, false);
        else content(c, shown, open, from == shown && fromOpen == open ? 1f : Math.min(1f, (t - 0.3f) / 0.4f), true);
        c.restoreToCount(sv);
    }

    private int al(int color, float a) { return (color & 0xFFFFFF) | (Math.round((color >>> 24) * Math.max(0f, Math.min(1f, a))) << 24); }

    private void bubble(Canvas c) {
        float x = w / 2 + 10 + 26, k = Math.min(1.06f, bx);
        fill.setColor(INK);
        c.drawCircle(x, 26, 26 * k, fill);
        if (bubble == MUSIC) cover(c, x - 17, 9, 34, 17, k);
        else if (bubble == NAV) icon(c, iNav, x - 12, 14, 24, BLUE, k);
        else if (bubble == LINK) icon(c, iLink, x - 12, 14, 24, GREEN, k);
        else if (bubble == MESSAGE) icon(c, iMsg, x - 12, 14, 24, BLUE, k);
        else if (bubble == DOOR) icon(c, iDoor, x - 12, 14, 24, AMBER, k);
        else if (bubble == WARN) icon(c, iWarn, x - 12, 14, 24, AMBER, k);
        else if (bubble == CALL) icon(c, iPhone, x - 12, 14, 24, GREEN, k);
    }

    /** The nearest place where a picture falls on whole dots of the screen; between dots it looks soft. */
    private float whole(float v) { return Math.round(v * u) / u; }

    private void icon(Canvas c, Drawable d, float x, float y, float s, int color, float a) {
        int sv = c.save();
        c.translate(whole(x), whole(y));
        c.scale(s / 96f, s / 96f);
        d.setBounds(0, 0, 96, 96);
        d.setTint(color);
        d.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, a))));
        d.draw(c);
        c.restoreToCount(sv);
    }

    private void cover(Canvas c, float x, float y, float s, float rad, float a) {
        rf.set(x, y, x + s, y + s);
        if (art == null || art.isRecycled()) {
            fill.setColor(al(RAISED, a));
            c.drawRoundRect(rf, rad, rad, fill);
            return;
        }
        if (shaderOf != art) { pic.setShader(new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)); shaderOf = art; }
        float k = s / Math.min(art.getWidth(), art.getHeight());
        m.setScale(k, k);
        m.postTranslate(x - (art.getWidth() * k - s) / 2, y - (art.getHeight() * k - s) / 2);
        pic.getShader().setLocalMatrix(m);
        pic.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, a))));
        c.drawRoundRect(rf, rad, rad, pic);
    }

    private void text(Canvas c, TextPaint p, String s, float x, float base, float size, int color, float max) {
        if (s == null) return;
        p.setTextSize(size);
        p.setColor(color);
        if (p.measureText(s) > max) s = TextUtils.ellipsize(s, p, max, TextUtils.TruncateAt.END).toString();
        c.drawText(s, x, base, p);
    }

    private void content(Canvas c, int k, boolean o, float a, boolean live) {
        if (a <= 0f) return;
        if (o && BIG[k] != null) { big(c, k, a, live); return; }
        num.setTextSize(28);
        float cw = num.measureText(clock);
        num.setColor(al(WHITE, a));
        if (k == IDLE) { c.drawText(clock, -cw / 2, 36, num); return; }
        float sw = SMALL[k][0], x = -sw / 2 + 22, right = sw / 2 - 22;
        c.drawText(clock, x, 36, num);
        x += cw + 14;
        fill.setColor(al(LINE, a));
        c.drawRect(x, 15, x + 1, 37, fill);
        x += 15;
        switch (k) {
            case MUSIC:
                cover(c, x, 9, 34, 9, a);
                bars(c, right - 25, a);
                text(c, txt, title, x + 46, 33, 20, al(WHITE, a), right - 36 - x - 46);
                break;
            case NAV:
                if (navIcon != null) navIcon(c, x, 11, 30, a); else icon(c, iNav, x + 1, 14, 24, BLUE, a);
                text(c, bold, navTitle, x + 40, 33, 20, al(WHITE, a), right - x - 40);
                break;
            case LINK:
                icon(c, iLink, x + 1, 14, 24, GREEN, a);
                text(c, bold, "Back to " + linkName, x + 38, 33, 20, al(WHITE, a), right - x - 38);
                break;
            case VOLUME: {
                icon(c, iVol, x, 14, 24, WHITE, a);
                float l = x + 38;
                rf.set(l, 22, right, 30);
                fill.setColor(al(LINE, a));
                c.drawRoundRect(rf, 4, 4, fill);
                rf.right = l + Math.max(8, (right - l) * volume / volumeMax);
                fill.setColor(al(WHITE, a));
                c.drawRoundRect(rf, 4, 4, fill);
                break;
            }
            case MESSAGE:
                icon(c, iMsg, x + 1, 14, 24, BLUE, a);
                text(c, txt, msgFrom, x + 38, 33, 20, al(WHITE, a), right - x - 38);
                break;
            case DOOR:
                icon(c, iDoor, x + 1, 14, 24, AMBER, a);
                text(c, bold, doorText, x + 38, 33, 20, al(AMBER, a), right - x - 38);
                break;
            case WARN:
                icon(c, iWarn, x + 1, 14, 24, AMBER, a);
                text(c, bold, warnText, x + 38, 33, 20, al(AMBER, a), right - x - 38);
                break;
            case ASK:
                icon(c, iMic, x + 1, 14, 24, BLUE, a);
                text(c, txt, askText, x + 38, 33, 20, al(WHITE, a), right - x - 38);
                break;
            case CALL:
                icon(c, iPhone, x + 1, 14, 24, GREEN, a);
                text(c, txt, caller, x + 38, 33, 20, al(WHITE, a), right - x - 38);
                break;
            default:
                break;
        }
    }

    /** Still bars: a moving equaliser would redraw the screen all through every song. */
    private void bars(Canvas c, float x, float a) {
        fill.setColor(al(artTint, a));
        for (int i = 0; i < 4; i++) {
            float hh = i == 0 ? 12 : i == 1 ? 22 : i == 2 ? 16 : 20;
            rf.set(x + i * 7, 26 - hh / 2, x + i * 7 + 4, 26 + hh / 2);
            c.drawRoundRect(rf, 2, 2, fill);
        }
    }

    private void navIcon(Canvas c, float x, float y, float s, float a) {
        rf.set(x, y, x + s, y + s);
        fill.setAlpha(255);
        fill.setColor(al(0xFFFFFFFF, a));
        c.drawBitmap(navIcon, null, rf, fill);
    }

    private void button(Canvas c, int i, float cx, float cy, float rad, int bg, Drawable d, int fg, float is, float turn, float a, boolean live) {
        if (pressed == i && live) rad *= 0.92f;
        fill.setColor(al(bg, a));
        c.drawCircle(cx, cy, rad, fill);
        int sv = c.save();
        c.rotate(turn, cx, cy);
        icon(c, d, cx - is / 2, cy - is / 2, is, fg, a);
        c.restoreToCount(sv);
        if (live) hit(i, cx - rad - 6, cy - rad - 6, cx + rad + 6, cy + rad + 6);
    }

    private void hit(int i, float l, float t, float rr, float b) {
        float cx = getWidth() / 2f, ty = 14 * u;
        hit[i * 4] = Math.round(cx + l * u); hit[i * 4 + 1] = Math.round(ty + t * u);
        hit[i * 4 + 2] = Math.round(cx + rr * u); hit[i * 4 + 3] = Math.round(ty + b * u);
        hits = Math.max(hits, i + 1);
    }

    private void big(Canvas c, int k, float a, boolean live) {
        if (live) hits = 0;
        float l = -BIG[k][0] / 2f, rr = BIG[k][0] / 2f;
        switch (k) {
            case MUSIC: {
                cover(c, l + 22, 22, 136, 18, a);
                float x = l + 180, max = rr - 26 - x;
                text(c, bold, title, x, 46, 26, al(WHITE, a), max);
                text(c, txt, artist, x, 74, 19, al(SOFT, a), max);
                rf.set(x, 88, x + max, 93);
                fill.setColor(al(LINE, a));
                c.drawRoundRect(rf, 2.5f, 2.5f, fill);
                rf.right = x + Math.max(5, max * progress);
                fill.setColor(al(artTint, a));
                c.drawRoundRect(rf, 2.5f, 2.5f, fill);
                button(c, 0, x + 28, 132, 28, RAISED, iPrev, WHITE, 28, 0, a, live);
                button(c, 1, x + 100, 132, 28, WHITE, playing ? iPause : iPlay, INK, 30, 0, a, live);
                button(c, 2, x + 172, 132, 28, RAISED, iNext, WHITE, 28, 0, a, live);
                break;
            }
            case NAV: {
                float x = l + 30;
                if (navIcon != null) navIcon(c, x, 30, 64, a); else icon(c, iNav, x, 32, 60, BLUE, a);
                text(c, bold, navTitle, x + 88, 56, 28, al(WHITE, a), rr - 30 - x - 88);
                text(c, txt, navText, x + 88, 88, 20, al(SOFT, a), rr - 30 - x - 88);
                break;
            }
            case MESSAGE: {
                boolean moving = host != null && host.islandMoving();
                bold.setTextSize(20);
                float bw = bold.measureText("Read aloud") + 48, bl = rr - 26 - bw, x = l + 30, max = bl - 20 - x;
                rf.set(bl, 30, bl + bw, 94);
                fill.setColor(al(BLUE, a * (pressed == 0 && live ? 0.8f : 1f)));
                c.drawRoundRect(rf, 32, 32, fill);
                text(c, bold, "Read aloud", bl + 24, 69, 20, al(INK, a), bw);
                if (live) hit(0, bl - 6, 20, bl + bw + 6, 104);
                if (moving) {                        // nothing to read while driving
                    text(c, bold, msgFrom, x, 56, 26, al(WHITE, a), max);
                    text(c, txt, "New message", x, 84, 19, al(SOFT, a), max);
                } else {
                    text(c, txt, msgFrom, x, 40, 19, al(SOFT, a), max);
                    paragraph(c, msgText == null ? "" : msgText, x, 50, 22, al(WHITE, a), Math.round(max));
                }
                break;
            }
            case DOOR: {
                car(c, l + 34, 17, a);
                float x = l + 152;
                text(c, bold, doorText, x, 72, 25, al(AMBER, a), rr - 28 - x);
                paragraph(c, doorHint == null ? "" : doorHint, x, 86, 19, al(0xFFC3CCDC, a), Math.round(rr - 28 - x));
                break;
            }
            case WARN: {
                icon(c, iWarn, l + 28, 34, 68, AMBER, a);
                float x = l + 122;
                text(c, bold, warnText, x, 50, 26, al(AMBER, a), rr - 28 - x);
                paragraph(c, warnHint == null ? "" : warnHint, x, 62, 20, al(0xFFC3CCDC, a), Math.round(rr - 28 - x));
                break;
            }
            case ASK: {
                fill.setColor(al(BLUE, a));
                c.drawCircle(l + 62, 62, 36, fill);
                icon(c, iMic, l + 44, 44, 36, INK, a);
                float x = l + 122;
                text(c, bold, askText, x, 58, 24, al(WHITE, a), rr - 28 - x);
                text(c, txt, askHint, x, 88, 19, al(SOFT, a), rr - 28 - x);
                break;
            }
            case CALL: {
                float x = l + 30, end = rr - 26;
                if (canAnswer) { button(c, canDecline ? 1 : 0, end - 38, 62, 38, GREEN, iPhone, 0xFF06251A, 34, 0, a, live); end -= 94; }
                if (canDecline) { button(c, 0, end - 38, 62, 38, RED, iPhone, WHITE, 34, 135, a, live); end -= 94; }
                text(c, bold, caller, x, 60, 28, al(WHITE, a), end - x);
                text(c, txt, canAnswer ? "Incoming call" : "On a call", x, 90, 19, al(SOFT, a), end - x);
                break;
            }
            default:
                break;
        }
    }

    private void paragraph(Canvas c, String s, float x, float y, float size, int color, int width) {
        txt.setTextSize(size);
        txt.setColor(color);
        if (msgLayout == null || !s.equals(msgLayoutOf) || msgLayoutW != width) {
            msgLayoutOf = s;
            msgLayoutW = width;
            msgLayout = StaticLayout.Builder.obtain(s, 0, s.length(), txt, Math.max(10, width))
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0, 1.05f)
                    .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setEllipsizedWidth(Math.max(10, width)).build();
        }
        int sv = c.save();
        c.translate(x, y);
        msgLayout.draw(c);
        c.restoreToCount(sv);
    }

    /** The car from above, 92 x 150, with whatever is open drawn open in amber. */
    private void car(Canvas c, float x, float y, float a) {
        int sv = c.save();
        c.translate(x, y);
        fill.setColor(al(0xFFDCE3EE, a));
        rf.set(22, 6, 70, 144); c.drawRoundRect(rf, 20, 20, fill);
        fill.setColor(al(0xFF2A3650, a));
        rf.set(29, 38, 63, 54); c.drawRoundRect(rf, 7, 7, fill);
        rf.set(30, 112, 62, 127); c.drawRoundRect(rf, 6, 6, fill);
        fill.setColor(al(0xFFB9C4D6, a));
        rf.set(33, 60, 59, 107); c.drawRoundRect(rf, 6, 6, fill);
        fill.setColor(al(AMBER, a));
        for (int i = 0; i < 4; i++) {
            if ((doorMask & (1 << i)) == 0) continue;
            boolean right = (i & 1) == 1;
            float hx = right ? 69 : 23, hy = i < 2 ? 54 : 84;
            int s2 = c.save();
            c.rotate(right ? -42 : 42, hx, hy);
            rf.set(hx - 3, hy, hx + 3, hy + 29); c.drawRoundRect(rf, 3, 3, fill);
            c.restoreToCount(s2);
        }
        if ((doorMask & (1 << CarCodec.BOOT)) != 0) { rf.set(28, 138, 64, 148); c.drawRoundRect(rf, 5, 5, fill); }
        if ((doorMask & (1 << CarCodec.BONNET)) != 0) { rf.set(28, 2, 64, 24); c.drawRoundRect(rf, 8, 8, fill); }
        c.restoreToCount(sv);
    }
}
