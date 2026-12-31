package xyz.ox1de.cardash;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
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
 * One view, drawn by hand: changing shape is one rounded rectangle on springs and two fading contents, never a
 * layout pass. It is as wide as what it says. It draws only while it is changing; at rest it costs nothing, and
 * the moving music bars are a small view of their own (BeatView). Touches outside the
 * capsule fall through to whatever is under it.
 */
public class IslandView extends View {

    static final int IDLE = 0, MUSIC = 1, NAV = 2, LINK = 3, VOLUME = 4, NOTE = 5, MESSAGE = 6, DOOR = 7, WARN = 8, ASK = 9, CALL = 10, KINDS = 11;
    static final int FULL = 0, CALM = 1, STILL = 2;              // how much moves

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
        void islandSeek(float p);
        void islandSettings();
    }

    static final int INK = 0xFF080B12, WHITE = 0xFFF2F5FA, SOFT = 0xFFAAB5C9, RAISED = 0xFF222B3F, AMBER = 0xFFFFB454,
            BLUE = 0xFF8CC8FF, GREEN = 0xFF6FE0A4, RED = 0xFFD9364A, LINE = 0xFF39435A;
    static final int TALL = 52, WIDEST = 430;
    static final int[] LEAST = {116, 250, 230, 230, 300, 230, 230, 230, 230, 330, 230};
    static final int[][] BIG = {null, {560, 180}, {560, 124}, null, null, null, {620, 124}, {560, 184}, {600, 136}, {540, 124}, {540, 124}};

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
    String noteText;                  // something short that just happened, such as the car being connected
    int noteColor;
    Drawable noteIcon;
    long noteUntil, pausedUntil;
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

    // the shape on screen, on springs: wide, tall, round, the bubble coming out, a press, a swipe, the volume, the bars
    private final Spring w = new Spring(LEAST[0], 230, 0.72f, 0.1f), h = new Spring(TALL, 200, 0.78f, 0.1f), r = new Spring(26, 260, 1f, 0.1f),
            bub = new Spring(0, 170, 0.66f, 0.004f), press = new Spring(0, 520, 0.62f, 0.004f), slide = new Spring(0, 260, 0.8f, 0.2f),
            vol = new Spring(0, 300, 0.9f, 0.002f), dance = new Spring(0, 120, 1f, 0.01f), grab = new Spring(0, 400, 0.8f, 0.01f);
    private final Spring[] all = {w, h, r, bub, press, slide, vol, dance, grab};
    private int from = IDLE;
    private boolean fromOpen;
    private long fadeAt = -1, goAt, last, trackAt = -1, clockAt = -1, pulseAt = -1;
    private String oldTitle = "", oldClock = "";
    private static final int FADE = 300, FLIP = 420, PULSE = 1700;
    int motion = CALM;
    BeatView beat;                    // the moving bars, laid over this view
    private boolean awake = true;

    private final float u;            // px per design unit
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), pic = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint num = new TextPaint(Paint.ANTI_ALIAS_FLAG), txt = new TextPaint(Paint.ANTI_ALIAS_FLAG), bold = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Matrix m = new Matrix();
    private Bitmap shaderOf;
    static boolean liquid = android.os.Build.VERSION.SDK_INT >= 28;      // older Android draws a path the slow way
    private final Path neck = new Path();
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int glowOf;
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
        edge.setStyle(Paint.Style.STROKE);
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

    void setClock(String s) {
        if (s.equals(clock)) return;
        oldClock = clock;
        clock = s;
        if (!oldClock.isEmpty() && quick()) clockAt = SystemClock.uptimeMillis();
        aim();
        invalidate();
    }

    /** Shapes may move: the island is on screen and Android's own animations are on. */
    private boolean quick() { return isShown() && android.animation.ValueAnimator.areAnimatorsEnabled(); }

    /** How much moves right now: what was chosen, and less on a hot unit. */
    int moves() { return Pace.heat.level >= Heat.HOT ? STILL : Pace.heat.level > Heat.FINE ? Math.max(CALM, motion) : motion; }

    void setMotion(int m) { motion = m; seat(); invalidate(); }

    /** false = covered, or CarDash is behind another app: nothing moves. */
    void setAwake(boolean on) {
        if (on == awake) return;
        awake = on;
        if (on) invalidate(); else if (beat != null) beat.hide();
    }

    void setMusic(boolean on, String t, String a) {
        t = t == null ? "" : t;
        a = a == null ? "" : a;
        if (on == playing && t.equals(title) && a.equals(artist)) return;
        long now = SystemClock.uptimeMillis();
        if (playing && !on) pausedUntil = now + 8000;       // stays a moment, so it can be started again from here
        if (!t.equals(title) && !title.isEmpty() && !t.isEmpty() && shown == MUSIC && quick()) { oldTitle = title; trackAt = now; }
        dance.to = on ? 1 : 0;
        if (!on && beat != null) beat.hide();
        playing = on;
        title = t;
        artist = a;
        update();
    }

    void setArt(Bitmap b, int tint) {
        if (b == art && tint == artTint) return;
        art = b;
        artTint = tint == 0 ? BLUE : tint;
        if (shown == MUSIC || bubble == MUSIC) { seat(); invalidate(); }
    }

    /** The open music view and the ring round the bubble show the position; anywhere else this draws nothing. */
    void setProgress(float p) {
        if (seeking || Math.abs(p - progress) < 0.0005f) return;
        progress = p;
        if (shown == MUSIC && open || bubble == MUSIC) invalidate();
    }

    void setNav(String t, String x, Bitmap icon) { navTitle = t; navText = x; navIcon = icon; update(); }

    /** Android Auto or CarPlay runs behind the dashboard: one tap goes back. null = it doesn't. */
    void setLink(String name) {
        if (TextUtils.equals(name, linkName)) return;
        linkName = name;
        update();
    }

    void showVolume(int v, int max) {
        if (volumeUntil == 0) vol.set(volume / (float) Math.max(1, max));
        volume = v;
        volumeMax = Math.max(1, max);
        vol.to = v / (float) volumeMax;
        volumeUntil = SystemClock.uptimeMillis() + 1600;
        update();
    }

    /** A short line that comes and goes by itself. */
    void flash(int icon, String text, int color) {
        noteIcon = ic(icon);
        noteText = text;
        noteColor = color;
        noteUntil = SystemClock.uptimeMillis() + 2800;
        update();
    }

    void showMessage(String who, String text) {
        msgFrom = who;
        msgText = text;
        msgUntil = SystemClock.uptimeMillis() + 12_000;
        if (chosen == MESSAGE) chosen = -1;
        update();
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

    /** Comes back when the next thing that shows only for a while is over. */
    private void again(long now) {
        long next = Long.MAX_VALUE;
        for (long t : new long[]{volumeUntil, noteUntil, msgFrom == null ? 0 : msgUntil, playing ? 0 : pausedUntil}) if (t > now) next = Math.min(next, t);
        removeCallbacks(check);
        if (next != Long.MAX_VALUE) postDelayed(check, next - now + 30);
    }

    private boolean active(int k) {
        long now = SystemClock.uptimeMillis();
        switch (k) {
            case MUSIC: return !title.isEmpty() && (playing || now < pausedUntil || (open && shown == MUSIC && now < pausedUntil + 60_000));
            case NAV: return navTitle != null;
            case LINK: return linkName != null;
            case VOLUME: return now < volumeUntil;
            case NOTE: return now < noteUntil;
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
        again(SystemClock.uptimeMillis());
        if (chosen >= 0 && !active(chosen)) chosen = -1;
        int k = pick(-1);
        int b = pick(k);
        boolean brief = k == VOLUME || k == NOTE;
        if (b == IDLE || b == VOLUME || b == NOTE || k == IDLE || brief) b = brief ? bubble : -1;
        if (b >= 0 && (!active(b) || b == k)) b = -1;
        boolean o = open && k == shown;
        if (brief && open) { aim(); invalidate(); return; }          // don't fold an open view for a volume click
        go(k, o, b);
        String d = k == CALL ? "Call from " + caller : k == DOOR ? doorText : k == WARN ? warnText : k == ASK ? askText : k == MESSAGE ? "Message from " + msgFrom
                : k == MUSIC ? "Playing " + title : k == NAV ? navTitle : k == LINK ? "Back to " + linkName : k == NOTE ? noteText : "";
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
        if (k == shown && o == open && b == bubble) { aim(); invalidate(); return; }
        long now = SystemClock.uptimeMillis();
        if (k != shown || o != open) {
            from = shown;
            fromOpen = open;
            fadeAt = now;
            slide.set(0);
            if (k != shown) pulseAt = k == DOOR || k == WARN ? now : -1;
            // opening swings a little, folding away is quick and calm
            w.feel(o ? 210 : 290, o ? 0.68f : 0.8f);
            h.feel(o ? 170 : 300, o ? 0.7f : 0.9f);
        }
        shown = k;
        open = o;
        if (b >= 0) { if (b != bubble && bub.to == 1) bub.x = 0.4f; bubble = b; bub.to = 1; }
        else { bub.to = 0; if (bub.x == 0) bubble = -1; }
        if (beat != null) beat.hide();
        aim();
        goAt = now;
        if (!quick()) settle();
        postInvalidateOnAnimation();
    }

    /** Where the shape is heading: as wide as its words need. */
    private void aim() {
        float a = open && BIG[shown] != null ? BIG[shown][0] : need(shown), b = open && BIG[shown] != null ? BIG[shown][1] : TALL, c = open ? 38 : 26;
        if (a == w.to && b == h.to && c == r.to) return;
        w.to = a; h.to = b; r.to = c;
        goAt = SystemClock.uptimeMillis();
        if (beat != null) beat.hide();
        if (!quick()) settle();
    }

    private float need(int k) {
        num.setTextSize(28);
        float cw = num.measureText(clock);
        if (k == IDLE) return Math.max(LEAST[0], Math.round(cw + 44));
        String s = k == MUSIC ? title : k == NAV ? navTitle : k == LINK ? "Back to " + linkName : k == NOTE ? noteText : k == MESSAGE ? msgFrom : k == DOOR ? doorText : k == WARN ? warnText : k == ASK ? askText : k == CALL ? caller : null;
        if (s == null) return LEAST[k];
        TextPaint p = k == MUSIC || k == MESSAGE || k == ASK || k == CALL ? txt : bold;
        p.setTextSize(20);
        float x = 22 + cw + 29 + (k == MUSIC ? 46 : k == NAV ? 40 : 38) + p.measureText(s) + 2 + (k == MUSIC ? 46 : 0) + 22;
        return Math.max(LEAST[k], Math.min(WIDEST, (float) Math.ceil(x / 2) * 2));
    }

    private void settle() {
        for (Spring s : all) s.set(s.to);
        if (bub.x == 0) bubble = -1;
        fadeAt = trackAt = clockAt = pulseAt = -1;
        from = shown;
        fromOpen = open;
    }

    /** Still again: the small view with the moving bars takes over from the drawn ones. */
    private void seat() {
        if (beat == null) return;
        int m = moves();
        if (!awake || !playing || shown != MUSIC || m == STILL || last != 0 || swiping || !w.still() || !h.still() || !slide.still() || !dance.still() || fadeAt >= 0) {
            if (beat.getVisibility() == VISIBLE) { beat.hide(); invalidate(); }
            return;
        }
        boolean fresh = beat.getVisibility() != VISIBLE;
        float cx = getWidth() / 2f, ty = 14 * u + getTranslationY(), gap = m == FULL ? Pace.half() ? 33 : 16 : 66;
        if (open) beat.show(cx + WAVE_X * u, ty + 110 * u, (WAVE_N * 9 - 4) * u, 44 * u, WAVE_N, 9, 5, u, artTint, (int) gap);
        else beat.show(cx + (w.to / 2 - 22 - barsWide()) * u, ty + 14 * u, barsWide() * u, 24 * u, bars(), 7, 4, u, artTint, (int) gap);
        if (fresh) invalidate();                                   // once more, without the drawn bars
    }

    private static final int WAVE_X = 122, WAVE_N = 15;       // the open view's bars, beside the buttons
    private int bars() { return moves() == FULL ? 5 : 4; }
    private float barsWide() { return bars() * 7 - 3; }

    // ------------------------------------------------------------------ touch

    private float downX, downY;
    private boolean swiping, seeking, spent;
    private final Runnable hold = () -> {
        if (pressed != -1 || swiping || host == null || open || shown != MUSIC && shown != IDLE) return;
        spent = true;
        lift();
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        if (shown == MUSIC) host.islandOpenPlayer(); else host.islandSettings();
    };

    private void lift() {
        removeCallbacks(hold);
        pressed = -2;
        press.to = 0;
        wake();
    }

    /** Something changed by hand: the springs start from now. */
    private void wake() { goAt = SystemClock.uptimeMillis(); if (!quick()) settle(); postInvalidateOnAnimation(); }

    private float along(float x) { return Beat.clamp(((x - getWidth() / 2f) / u - (-BIG[MUSIC][0] / 2f + 180)) / (BIG[MUSIC][0] - 206)); }

    /**
     * A tap does what it always did. The small music view also takes a swipe to the side (next or previous), a pull
     * down (open) and a long press (the player); the open one a push up (fold) and a drag along its line (position).
     */
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY(), dx = (x - downX) / u, dy = (y - downY) / u;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressed = at(x, y);
                if (pressed == -2) return false;
                downX = x;
                downY = y;
                swiping = spent = false;
                float in = (y - 14 * u) / u;
                seeking = open && shown == MUSIC && pressed == -1 && in > 78 && in < 104 && x > getWidth() / 2f + (-BIG[MUSIC][0] / 2f + 176) * u;
                if (seeking) { progress = along(x); grab.to = 1; removeCallbacks(fold); getParent().requestDisallowInterceptTouchEvent(true); }
                else if (pressed == -1) { press.to = 1; removeCallbacks(hold); postDelayed(hold, 520); }
                wake();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (spent) return true;
                if (seeking) { progress = along(x); invalidate(); return true; }
                if (pressed != -1) return true;
                if (Math.abs(dx) > 14 || Math.abs(dy) > 14) removeCallbacks(hold);
                if (!open && BIG[shown] != null && dy > 26 && dy > Math.abs(dx) || open && dy < -26 && -dy > Math.abs(dx) && shown != CALL && shown != ASK) {
                    boolean to = !open;
                    spent = true;
                    lift();
                    slide.to = 0;
                    toggle(to);
                    if (!to) update();
                } else if (shown == MUSIC && !open && (swiping || Math.abs(dx) > 14 && Math.abs(dx) > Math.abs(dy))) {
                    swiping = true;
                    if (beat != null) beat.hide();
                    slide.set(dx * 0.62f);
                    wake();
                }
                return true;
            case MotionEvent.ACTION_UP: {
                int p = pressed;
                boolean s = seeking, w = swiping;
                seeking = swiping = false;
                grab.to = 0;
                lift();
                if (spent) return true;
                if (s) { postDelayed(fold, 9000); if (host != null) host.islandSeek(progress); return true; }
                if (w) {
                    if (Math.abs(dx) > 54 && host != null) {
                        slide.x = dx > 0 ? -70 : 70;               // the next song comes in from the other side
                        if (dx > 0) host.islandPrev(); else host.islandNext();
                    }
                    slide.to = 0;
                    wake();
                    return true;
                }
                if (p != -2 && p == at(x, y)) { performClick(); tap(p); }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                seeking = swiping = false;
                grab.to = slide.to = 0;
                lift();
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
        if (Math.abs(x - cx) <= w.to * u / 2 + slack && y <= t + h.to * u + slack) return -1;
        float bl = cx + w.to * u / 2 + 10 * u;
        if (bubble >= 0 && bub.to > 0 && x >= bl - slack && x <= bl + 52 * u + slack && y <= t + 52 * u + slack) return -3;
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

    /** Out quickly, in slowly. */
    private static float ease(float t) { t = 1 - Beat.clamp(t); return 1 - t * t * t; }

    /** Goes on for as long as it lasts: a call that rings, CarDash listening. */
    private boolean alive() { return awake && moves() != STILL && (shown == CALL && canAnswer || shown == ASK && ("Listening".equals(askText) || "Listening".equals(askHint))); }

    private long now;

    @Override
    protected void onDraw(Canvas c) {
        now = SystemClock.uptimeMillis();
        boolean moving = false;
        if (goAt > 0 && now - goAt > 2500 && !swiping && !seeking) settle();       // no frames for a while: straight to the end
        float dt = last == 0 ? 0.008f : Math.min(0.05f, (now - last) / 1000f);
        for (Spring s : all) moving |= s.step(dt);
        if (bub.x <= 0 && bub.to == 0) { bub.set(0); bubble = -1; }
        if (fadeAt >= 0 && now - fadeAt >= FADE) { fadeAt = -1; from = shown; fromOpen = open; }
        if (trackAt >= 0 && now - trackAt >= FLIP) trackAt = -1;
        if (clockAt >= 0 && now - clockAt >= FLIP) clockAt = -1;
        if (pulseAt >= 0 && now - pulseAt >= PULSE) pulseAt = -1;
        moving |= fadeAt >= 0 || trackAt >= 0 || clockAt >= 0 || pulseAt >= 0;

        int sv = c.save();
        c.translate(getWidth() / 2f, 14 * u);
        c.scale(u, u);
        if (press.x != 0) { float k = 1 - 0.035f * press.x; c.scale(k, k, 0, h.x / 2); }
        fill.setColor(INK);
        if (bubble >= 0 && bub.x > 0.01f) bubble(c);
        rf.set(-w.x / 2, 0, w.x / 2, h.x);
        float rad = Math.min(r.x, h.x / 2);
        fill.setColor(INK);
        c.drawRoundRect(rf, rad, rad, fill);
        if (pressed == -1) { fill.setColor(0x14FFFFFF); c.drawRoundRect(rf, rad, rad, fill); }
        if (pulseAt >= 0 && moves() != STILL) {
            float t = (now - pulseAt) / (float) PULSE;
            edge.setStrokeWidth(3);
            edge.setColor(al(AMBER, (float) Math.pow(Math.sin(Math.PI * 2 * t), 2) * (1 - t * 0.5f)));
            rf.inset(1.5f, 1.5f);
            c.drawRoundRect(rf, rad - 1.5f, rad - 1.5f, edge);
        }
        // the old content shrinks away in the first part, the new one grows in after it
        c.clipRect(-w.x / 2, 0, w.x / 2, h.x);
        float t = fadeAt < 0 ? 1f : (now - fadeAt) / (float) FADE;
        boolean same = from == shown && fromOpen == open;
        if (t < 0.36f && !same) grown(c, from, fromOpen, 1f - t / 0.36f, 0.96f, false);
        else grown(c, shown, open, same ? 1f : ease((t - 0.3f) / 0.7f), 0.93f, true);
        c.restoreToCount(sv);

        if (moving) { last = now; postInvalidateOnAnimation(); }
        else {
            last = 0;
            if (alive()) { if (moves() == FULL) postInvalidateOnAnimation(); else postInvalidateDelayed(40); }
            post(seat);
        }
    }

    private final Runnable seat = this::seat;

    private void grown(Canvas c, int k, boolean o, float a, float least, boolean live) {
        if (a >= 1f) { content(c, k, o, 1f, live); return; }
        int sv = c.save();
        float s = least + (1 - least) * a;
        c.scale(s, s, 0, h.x / 2);
        content(c, k, o, a, live);
        c.restoreToCount(sv);
    }

    private int al(int color, float a) { return (color & 0xFFFFFF) | (Math.round((color >>> 24) * Math.max(0f, Math.min(1f, a))) << 24); }

    /** The second thing going on. It comes out of the capsule like a drop, and goes back into it. */
    private void bubble(Canvas c) {
        float k = Math.max(0, bub.x), x = w.x / 2 - 26 + 62 * k, a = Beat.clamp((k - 0.45f) / 0.5f), end = w.x / 2;
        if (k > 0.25f && k < 0.98f && moves() == FULL && liquid) {
            float thin = 24 * (1 - k) + 1;
            neck.rewind();
            neck.moveTo(end - 20, 2);
            neck.quadTo((end + x - 20) / 2, 26 - thin, x, 2);
            neck.lineTo(x, 50);
            neck.quadTo((end + x - 20) / 2, 26 + thin, end - 20, 50);
            neck.close();
            c.drawPath(neck, fill);
        }
        c.drawCircle(x, 26, 26, fill);
        if (pressed == -3) { fill.setColor(0x14FFFFFF); c.drawCircle(x, 26, 26, fill); }
        if (bubble == MUSIC) {
            cover(c, x - 16, 10, 32, 16, a);
            edge.setStrokeWidth(2.5f);
            edge.setColor(al(LINE, a));
            c.drawCircle(x, 26, 21, edge);
            edge.setColor(al(artTint, a));
            rf.set(x - 21, 5, x + 21, 47);
            c.drawArc(rf, -90, 360 * progress, false, edge);
        } else if (bubble == NAV) icon(c, iNav, x - 12, 14, 24, BLUE, a);
        else if (bubble == LINK) icon(c, iLink, x - 12, 14, 24, GREEN, a);
        else if (bubble == MESSAGE) icon(c, iMsg, x - 12, 14, 24, BLUE, a);
        else if (bubble == DOOR) icon(c, iDoor, x - 12, 14, 24, AMBER, a);
        else if (bubble == WARN) icon(c, iWarn, x - 12, 14, 24, AMBER, a);
        else if (bubble == CALL) icon(c, iPhone, x - 12, 14, 24, GREEN, a);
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

    // a notice that has just ended keeps its words while it fades away
    private final String[] lastWords = new String[BIG.length];
    private String words(int k, String s) { if (s != null) lastWords[k] = s; return lastWords[k]; }

    private void text(Canvas c, TextPaint p, String s, float x, float base, float size, int color, float max) {
        if (s == null) return;
        p.setTextSize(size);
        p.setColor(color);
        s = fit(p, s, size, max);
        c.drawText(s, x, base, p);
    }

    // cutting a long line to fit is slow and gives the same answer every frame: the last few are kept
    private final String[] fitOf = new String[8], fitTo = new String[8];
    private final float[] fitMax = new float[8], fitSize = new float[8];
    private int fitAt;

    private String fit(TextPaint p, String s, float size, float max) {
        max = Math.round(max);
        for (int i = 0; i < 8; i++) if (fitMax[i] == max && fitSize[i] == size + (p == bold ? 0.5f : 0) && s.equals(fitOf[i])) return fitTo[i];
        String t = p.measureText(s) <= max ? s : TextUtils.ellipsize(s, p, max, TextUtils.TruncateAt.END).toString();
        fitOf[fitAt] = s; fitTo[fitAt] = t; fitMax[fitAt] = max; fitSize[fitAt] = size + (p == bold ? 0.5f : 0);
        fitAt = (fitAt + 1) & 7;
        return t;
    }

    /** The time; a new minute rolls in. */
    private void clock(Canvas c, float x, float a) {
        num.setTextSize(28);
        float t = clockAt < 0 ? 1 : ease((now - clockAt) / (float) FLIP);
        if (t < 1) { num.setColor(al(WHITE, a * (1 - 2 * t))); c.drawText(oldClock, x, 36 - 20 * t, num); }
        num.setColor(al(WHITE, a * t));
        c.drawText(clock, x, 36 + 20 * (1 - t), num);
    }

    /** The song's name; a new one rolls in. */
    private void name(Canvas c, TextPaint p, float x, float base, float size, float a, float max) {
        float t = trackAt < 0 ? 1 : ease((now - trackAt) / (float) FLIP);
        if (t < 0.5f) text(c, p, oldTitle, x, base - 18 * t, size, al(WHITE, a * (1 - 2 * t)), max);
        text(c, p, title, x, base + 18 * (1 - t), size, al(WHITE, a * t), max);
    }

    private float grow = 1;

    private float coverPop() { return trackAt < 0 ? 1 : 0.8f + 0.2f * ease((now - trackAt) / (float) FLIP); }

    private void content(Canvas c, int k, boolean o, float a, boolean live) {
        if (a <= 0f) return;
        if (o && BIG[k] != null) {                 // it grows with the shape, so nothing sticks out at the corners
            grow = Math.max(0.2f, Math.min(1f, Math.min(w.x / BIG[k][0], h.x / BIG[k][1])));
            if (grow > 0.999f) grow = 1;
            int sv = c.save();
            c.scale(grow, grow);
            big(c, k, a, live);
            c.restoreToCount(sv);
            return;
        }
        num.setTextSize(28);
        float cw = num.measureText(clock);
        if (k == IDLE) { clock(c, -cw / 2, a); return; }
        boolean here = k == shown && !open;            // the words ride on the moving edge; room for them is what it will have
        float sw = here ? w.to : need(k), x = -(here ? w.x : sw) / 2 + 22, right = x + sw - 44;
        clock(c, x, a);
        x += cw + 14;
        fill.setColor(al(LINE, a));
        c.drawRect(x, 15, x + 1, 37, fill);
        x += 15;
        switch (k) {
            case MUSIC:
                float d = live ? slide.x : 0, fade = a * (1 - Math.min(0.75f, Math.abs(d) / 110)), pop = coverPop();
                boolean cut = d != 0 || here && !w.still();
                if (cut) { c.save(); c.clipRect(x - 6, 0, (here ? w.x / 2 - 22 : right) - barsWide() - 6, TALL); c.translate(d, 0); }
                cover(c, x + 17 - 17 * pop, 26 - 17 * pop, 34 * pop, 9 * pop, fade);
                name(c, txt, x + 46, 33, 20, fade, right - barsWide() - 10 - x - 46);
                if (cut) c.restore();
                if (!live || beat == null || beat.getVisibility() != VISIBLE) bars(c, (here ? w.x / 2 - 22 : right) - barsWide(), a);
                break;
            case NAV:
                if (navIcon != null) navIcon(c, x, 11, 30, a); else icon(c, iNav, x + 1, 14, 24, BLUE, a);
                text(c, bold, words(NAV, navTitle), x + 40, 33, 20, al(WHITE, a), right - x - 40);
                break;
            case LINK:
                icon(c, iLink, x + 1, 14, 24, GREEN, a);
                text(c, bold, words(LINK, linkName == null ? null : "Back to " + linkName), x + 38, 33, 20, al(WHITE, a), right - x - 38);
                break;
            case VOLUME: {
                icon(c, iVol, x, 14, 24, WHITE, a);
                float l = x + 38;
                rf.set(l, 22, right, 30);
                fill.setColor(al(LINE, a));
                c.drawRoundRect(rf, 4, 4, fill);
                rf.right = l + Math.max(8, (right - l) * Beat.clamp(vol.x));
                fill.setColor(al(WHITE, a));
                c.drawRoundRect(rf, 4, 4, fill);
                break;
            }
            case NOTE:
                icon(c, noteIcon, x + 1, 14, 24, noteColor, a);
                text(c, bold, noteText, x + 38, 33, 20, al(WHITE, a), right - x - 38);
                break;
            case MESSAGE:
                icon(c, iMsg, x + 1, 14, 24, BLUE, a);
                text(c, txt, words(MESSAGE, msgFrom), x + 38, 33, 20, al(WHITE, a), right - x - 38);
                break;
            case DOOR:
                icon(c, iDoor, x + 1, 14, 24, AMBER, a);
                text(c, bold, words(DOOR, doorText), x + 38, 33, 20, al(AMBER, a), right - x - 38);
                break;
            case WARN:
                icon(c, iWarn, x + 1, 14, 24, AMBER, a);
                text(c, bold, words(WARN, warnText), x + 38, 33, 20, al(AMBER, a), right - x - 38);
                break;
            case ASK:
                icon(c, iMic, x + 1, 14, 24, BLUE, a);
                text(c, txt, words(ASK, askText), x + 38, 33, 20, al(WHITE, a), right - x - 38);
                break;
            case CALL:
                icon(c, iPhone, x + 1, 14, 24, GREEN, a);
                text(c, txt, words(CALL, caller), x + 38, 33, 20, al(WHITE, a), right - x - 38);
                break;
            default:
                break;
        }
    }

    /** The bars while the island itself is drawing; once it is still, BeatView moves them. */
    private void bars(Canvas c, float x, float a) {
        fill.setColor(al(artTint, a));
        BeatView.paint(c, fill, rf, x, 26, bars(), 7, 4, 24, now, dance.x, moves() != STILL);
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
                if (moves() == FULL) {                      // the album's own colour, glowing behind it
                    if (glowOf != artTint) { glowOf = artTint; glow.setShader(new RadialGradient(0, 0, 260, artTint & 0xFFFFFF | 0x55000000, artTint & 0xFFFFFF, Shader.TileMode.CLAMP)); }
                    int sg = c.save();
                    c.translate(l + 90, 90);
                    glow.setAlpha(Math.round(255 * a));
                    rf.set(-w.x / grow / 2 - l - 90, -90, w.x / grow / 2 - l - 90, h.x / grow - 90);
                    float gr = Math.min(r.x, h.x / 2) / grow;
                    c.drawRoundRect(rf, gr, gr, glow);
                    c.restoreToCount(sg);
                }
                float pop = coverPop();
                cover(c, l + 90 - 68 * pop, 90 - 68 * pop, 136 * pop, 18, a);
                float x = l + 180, max = rr - 26 - x;
                name(c, bold, x, 46, 26, a, max);
                text(c, txt, artist, x, 74, 19, al(SOFT, a), max);
                float th = 2.5f + 3 * grab.x;                // thicker under a finger
                rf.set(x, 90.5f - th, x + max, 90.5f + th);
                fill.setColor(al(LINE, a));
                c.drawRoundRect(rf, th, th, fill);
                rf.right = x + Math.max(2 * th, max * progress);
                fill.setColor(al(artTint, a));
                c.drawRoundRect(rf, th, th, fill);
                if (grab.x > 0.05f) { fill.setColor(al(WHITE, a)); c.drawCircle(rf.right, 90.5f, 9 * grab.x, fill); }
                if (!live || beat == null || beat.getVisibility() != VISIBLE) {
                    fill.setColor(al(artTint, a));
                    BeatView.paint(c, fill, rf, WAVE_X, 132, WAVE_N, 9, 5, 44, now, dance.x, moves() != STILL);
                }
                button(c, 0, x + 28, 132, 28, RAISED, iPrev, WHITE, 28, 0, a, live);
                button(c, 1, x + 100, 132, 28, WHITE, playing ? iPause : iPlay, INK, 30, 0, a, live);
                button(c, 2, x + 172, 132, 28, RAISED, iNext, WHITE, 28, 0, a, live);
                break;
            }
            case NAV: {
                float x = l + 30;
                if (navIcon != null) navIcon(c, x, 30, 64, a); else icon(c, iNav, x, 32, 60, BLUE, a);
                text(c, bold, words(NAV, navTitle), x + 88, 56, 28, al(WHITE, a), rr - 30 - x - 88);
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
                text(c, bold, words(DOOR, doorText), x, 72, 25, al(AMBER, a), rr - 28 - x);
                paragraph(c, doorHint == null ? "" : doorHint, x, 86, 19, al(0xFFC3CCDC, a), Math.round(rr - 28 - x));
                break;
            }
            case WARN: {
                icon(c, iWarn, l + 28, 34, 68, AMBER, a);
                float x = l + 122;
                text(c, bold, words(WARN, warnText), x, 50, 26, al(AMBER, a), rr - 28 - x);
                paragraph(c, warnHint == null ? "" : warnHint, x, 62, 20, al(0xFFC3CCDC, a), Math.round(rr - 28 - x));
                break;
            }
            case ASK: {
                fill.setColor(al(BLUE, a));
                float br = live && alive() ? 0.5f + 0.5f * (float) Math.sin(now % 100_000 / 260f) : 0;
                if (br > 0) { fill.setColor(al(BLUE, a * 0.28f)); c.drawCircle(l + 62, 62, 37 + 11 * br, fill); fill.setColor(al(BLUE, a)); }
                c.drawCircle(l + 62, 62, 36, fill);
                icon(c, iMic, l + 44, 44, 36, INK, a);
                float x = l + 122;
                text(c, bold, words(ASK, askText), x, 58, 24, al(WHITE, a), rr - 28 - x);
                text(c, txt, askHint, x, 88, 19, al(SOFT, a), rr - 28 - x);
                break;
            }
            case CALL: {
                float x = l + 30, end = rr - 26;
                if (canAnswer) {
                    float t = live && alive() ? now % 1500 / 1500f : -1, shake = t < 0 || t > 0.5f ? 0 : 14 * (float) Math.sin(t * 50) * (1 - 2 * t);
                    if (t >= 0) { fill.setColor(al(GREEN, a * 0.5f * (1 - t))); c.drawCircle(end - 38, 62, 38 + 20 * t, fill); }
                    button(c, canDecline ? 1 : 0, end - 38, 62, 38, GREEN, iPhone, 0xFF06251A, 34, shake, a, live); end -= 94; }
                if (canDecline) { button(c, 0, end - 38, 62, 38, RED, iPhone, WHITE, 34, 135, a, live); end -= 94; }
                text(c, bold, words(CALL, caller), x, 60, 28, al(WHITE, a), end - x);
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
