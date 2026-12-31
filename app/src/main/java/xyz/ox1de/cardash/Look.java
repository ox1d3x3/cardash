package xyz.ox1de.cardash;

import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;

/** Dark / light palettes and the few drawables that depend on them. Built in code so a theme
 *  switch is just re-assigning colours: no activity restart, no re-inflation, no flash. */
final class Look {
    final boolean light;
    final int bg, card, cardHi, line, text, text2, text3, accent, slot, ripple, drawer, alert, warn, carAuto, track;

    private static final Look[] ALL = new Look[Palette.NAMES.length * 2];

    /** One of the colour themes, by day or by night. Always the same object for the same answer. */
    static Look of(int theme, boolean l) {
        int t = theme < 0 || theme >= Palette.NAMES.length ? 0 : theme, i = t * 2 + (l ? 1 : 0);
        return ALL[i] == null ? ALL[i] = new Look(t, l) : ALL[i];
    }

    final int theme;

    private Look(int t, boolean l) {
        theme = t;
        light = l;
        int bg, card, cardHi, line, text, text2, text3, accent, slot, drawer, track;    // in deep blue; turned below
        // Night: deep blue ground with clearly lifted cards, not black, so the panel's edges don't show.
        // Day: pale blue ground, white cards, near-black text. Checked for contrast on both.
        if (!l) {
            bg = 0xFF111A2C; card = 0xFF1D2840; cardHi = 0xFF2A3754; line = 0xFF2E3B58;
            text = 0xFFF2F5FA; text2 = 0xFFAAB5C9; text3 = 0xFF8E9BB3;
            slot = 0xFF2A3754; ripple = 0x33FFFFFF; drawer = 0xFF111A2C;
            alert = 0xFFFF6B70; warn = 0xFFFFB454; carAuto = 0xFFF4F5F7;   // white car on dark
            track = 0xFF35425F; accent = 0xFF8CC8FF;
        } else {
            bg = 0xFFDCE6F0; card = 0xFFFFFFFF; cardHi = 0xFFEAF0F6; line = 0xFFD3DDE8;
            text = 0xFF121A2A; text2 = 0xFF4D5A70; text3 = 0xFF5F6C82;
            slot = 0xFFE4EBF3; ripple = 0x22000000; drawer = 0xFFDCE6F0;
            alert = 0xFFC4262E; warn = 0xFF9A5200; carAuto = 0xFF393D44;   // black car on light (charcoal so the glass stays readable)
            track = 0xFFCBD6E4; accent = 0xFF1763C7;
        }
        this.bg = Palette.ground(t, bg);
        this.card = Palette.ground(t, card);
        this.cardHi = Palette.ground(t, cardHi);
        this.line = Palette.ground(t, line);
        this.text = Palette.ground(t, text);
        this.text2 = Palette.ground(t, text2);
        this.text3 = Palette.ground(t, text3);
        this.slot = Palette.ground(t, slot);
        this.drawer = Palette.ground(t, drawer);
        this.track = Palette.ground(t, track);
        this.accent = Palette.accent(t, accent);
    }

    ColorStateList csl(int c) { return ColorStateList.valueOf(c); }

    Drawable card(float r) { return round(card, r); }

    Drawable round(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(r);
        return g;
    }

    /** Pressed feedback only; draws nothing at rest. */
    Drawable rippleRect(float r) { return new RippleDrawable(csl(ripple), null, round(0xFFFFFFFF, r)); }

    Drawable rippleRound() {
        GradientDrawable m = new GradientDrawable();
        m.setShape(GradientDrawable.OVAL);
        m.setColor(0xFFFFFFFF);
        return new RippleDrawable(csl(ripple), null, m);
    }

    Drawable slot(float r) { return new RippleDrawable(csl(ripple), round(slot, r), null); }

    Drawable play() {
        GradientDrawable o = new GradientDrawable();
        o.setShape(GradientDrawable.OVAL);
        o.setColor(text);
        return new RippleDrawable(csl(light ? 0x40FFFFFF : 0x40000000), o, null);
    }
}
