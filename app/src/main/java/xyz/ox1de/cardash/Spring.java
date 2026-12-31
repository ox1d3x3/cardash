package xyz.ox1de.cardash;

/**
 * One number on a spring. It can be sent somewhere else halfway and carries its speed along, which is what
 * makes a movement look fluid instead of played back. Plain Java: tools/MotionCheck.java runs it.
 */
final class Spring {
    float x, v, to;
    final float near;                 // close enough to call it still
    private float k, c;

    /** @param stiff how hard it pulls @param damp 1 = no overshoot, less = it swings past and comes back */
    Spring(float start, float stiff, float damp, float near) { x = to = start; this.near = near; feel(stiff, damp); }

    void feel(float stiff, float damp) { k = stiff; c = 2 * damp * (float) Math.sqrt(stiff); }

    void set(float at) { x = to = at; v = 0; }

    boolean still() { return x == to && v == 0; }

    /** Moves on by dt seconds. Small steps inside, so a late frame can't make it fly off. @return true while it moves */
    boolean step(float dt) {
        if (still()) return false;
        int n = Math.max(1, (int) Math.ceil(dt / 0.004f));
        float h = dt / n;
        for (int i = 0; i < n; i++) {
            v += (k * (to - x) - c * v) * h;
            x += v * h;
        }
        if (Math.abs(to - x) < near && Math.abs(v) < near * 12) { x = to; v = 0; return false; }
        return true;
    }
}
