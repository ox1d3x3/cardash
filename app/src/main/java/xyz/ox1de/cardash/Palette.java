package xyz.ox1de.cardash;

/**
 * The colour themes. Each is the original deep blue with its hue turned, at exactly the same brightness, so what
 * was readable in one theme is as readable in all of them. No Android in here: tools/BackupCheck.java runs it.
 */
final class Palette {

    static final String[] NAMES = {"Deep blue", "Graphite", "Ocean", "Forest", "Violet", "Wine"};
    /** Hue of the ground, how colourful it is next to the blue one, hue of the accent and how colourful that is. */
    private static final float[][] T = {null, {220, .12f, 212, .55f}, {188, .95f, 178, .70f}, {152, .70f, 140, .55f}, {262, .85f, 265, .95f}, {342, .75f, 338, .85f}};

    private Palette() { }

    static int ground(int theme, int rgb) { return theme <= 0 || theme >= T.length ? rgb : turn(rgb, T[theme][0], T[theme][1]); }

    static int accent(int theme, int rgb) { return theme <= 0 || theme >= T.length ? rgb : turn(rgb, T[theme][2], T[theme][3]); }

    /** The same brightness as rgb, in another hue. */
    static int turn(int rgb, float hue, float strength) {
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f;
        float hi = Math.max(r, Math.max(g, b)), lo = Math.min(r, Math.min(g, b)), l = (hi + lo) / 2, d = hi - lo;
        float s = d == 0 ? 0 : Math.min(1, d / (1 - Math.abs(2 * l - 1)) * strength);
        double want = bright(rgb);
        float a = 0, z = 1;
        for (int i = 0; i < 24; i++) { float m = (a + z) / 2; if (bright(hsl(hue, s, m)) < want) a = m; else z = m; }
        return hsl(hue, s, (a + z) / 2);
    }

    static int hsl(float h, float s, float l) {
        float c = (1 - Math.abs(2 * l - 1)) * s, x = c * (1 - Math.abs(h / 60 % 2 - 1)), m = l - c / 2, r = 0, g = 0, b = 0;
        switch ((int) (h / 60) % 6) {
            case 0: r = c; g = x; break;
            case 1: r = x; g = c; break;
            case 2: g = c; b = x; break;
            case 3: g = x; b = c; break;
            case 4: r = x; b = c; break;
            default: r = c; b = x;
        }
        return 0xFF000000 | Math.round((r + m) * 255) << 16 | Math.round((g + m) * 255) << 8 | Math.round((b + m) * 255);
    }

    static int mix(int a, int b, float t) {
        int o = 0xFF000000;
        for (int s = 0; s <= 16; s += 8) o |= Math.round((a >> s & 255) * (1 - t) + (b >> s & 255) * t) << s;
        return o;
    }

    /** Brightness as the eye sees it, 0 to 1 (the web's contrast formula). */
    static double bright(int c) { return .2126 * lin(c >> 16 & 255) + .7152 * lin(c >> 8 & 255) + .0722 * lin(c & 255); }

    private static double lin(int v) { double x = v / 255.0; return x <= .03928 ? x / 12.92 : Math.pow((x + .055) / 1.055, 2.4); }

    /** 1 (the same) to 21 (black on white). Small text wants 4.5, large text 3. */
    static double contrast(int a, int b) { double x = bright(a), y = bright(b); return (Math.max(x, y) + .05) / (Math.min(x, y) + .05); }

    /** How far a picture must fade towards bg, 0 to 1, before large text stands out from its worst spot. */
    static float fade(int worst, int bg, int text) {
        float t = 0;
        while (t < 1 && contrast(mix(worst, bg, t), text) < 3.4) t += .04f;
        return Math.min(1, t);
    }
}
