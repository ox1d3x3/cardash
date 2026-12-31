package xyz.ox1de.cardash;

import java.util.Locale;

/**
 * Turns a spot on the ground behind the car into a spot in the reversing camera's picture. The driver drags four
 * corners onto a strip as wide as the car, from half a metre to three metres behind it; perspective does the rest.
 * Plain Java: tools/ParkCheck.java runs it.
 */
final class Guide {
    static final float NEAR = 0.5f, FAR = 3;
    static final String START = "0.10,0.94,0.90,0.94,0.33,0.45,0.67,0.45";

    /** x, y of near left, near right, far left, far right; 0..1 of the picture. */
    final float[] q = new float[8];
    private double a, b, c, d, e, f, g, h;

    Guide(String s) { if (!read(s)) read(START); }

    private boolean read(String s) {
        String[] w = s == null ? new String[0] : s.split(",");
        if (w.length != 8) return false;
        try { for (int i = 0; i < 8; i++) { q[i] = Float.parseFloat(w[i]); if (!(q[i] >= 0 && q[i] <= 1)) return false; } } catch (NumberFormatException x) { return false; }
        if (!sound()) return false;
        solve();
        return true;
    }

    /** The far end above the near end and not wider, left on the left: otherwise there is no such view. */
    private boolean sound() {
        return q[1] - q[5] > 0.08f && q[3] - q[7] > 0.08f && q[2] - q[0] > 0.1f && q[6] - q[4] > 0.03f && q[6] - q[4] < q[2] - q[0];
    }

    /** @return false if the corner can't go there; it then stays where it was */
    boolean move(int corner, float x, float y) {
        float ox = q[corner * 2], oy = q[corner * 2 + 1];
        q[corner * 2] = Math.max(0, Math.min(1, x));
        q[corner * 2 + 1] = Math.max(0, Math.min(1, y));
        if (!sound()) { q[corner * 2] = ox; q[corner * 2 + 1] = oy; return false; }
        solve();
        return true;
    }

    /** The one perspective that takes the strip (0..1 across, 0..1 along) to the four corners. */
    private void solve() {
        double x0 = q[0], y0 = q[1], x1 = q[2], y1 = q[3], x3 = q[4], y3 = q[5], x2 = q[6], y2 = q[7];
        double dx1 = x1 - x2, dx2 = x3 - x2, sx = x0 - x1 + x2 - x3, dy1 = y1 - y2, dy2 = y3 - y2, sy = y0 - y1 + y2 - y3, det = dx1 * dy2 - dx2 * dy1;
        g = (sx * dy2 - dx2 * sy) / det;
        h = (dx1 * sy - sx * dy1) / det;
        a = x1 - x0 + g * x1; b = x3 - x0 + h * x3; c = x0;
        d = y1 - y0 + g * y1; e = y3 - y0 + h * y3; f = y0;
    }

    /** @param across 0 = left side of the car, 1 = right @param metres behind the bumper; the answer goes to out[0], out[1] */
    void at(float across, float metres, float[] out) {
        double v = (metres - NEAR) / (FAR - NEAR), w = g * across + h * v + 1;
        out[0] = (float) ((a * across + b * v + c) / w);
        out[1] = (float) ((d * across + e * v + f) / w);
    }

    String text() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 8; i++) s.append(i == 0 ? "" : ",").append(String.format(Locale.US, "%.4f", q[i]));
        return s.toString();
    }
}
