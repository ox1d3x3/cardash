package xyz.ox1de.cardash;

/**
 * The stopwatch of the sport look: from standing still to 100 km/h (or 60 mph). It starts and stops by
 * itself. Plain Java, no Android: tools/SportCheck.java runs it as is.
 */
final class Sport {
    static final int MOVING = 0, READY = 1, RUNNING = 2, DONE = 3;
    static final int GPS = 0, PLUG = 1;
    static final float STILL = 2;                        // km/h: a GPS is never quite at zero

    int state = MOVING, source = GPS;
    float goal = 100, seconds, last;                     // the last finished run, 0 = none yet
    boolean fresh;                                       // a run has just finished: the owner of this looks and clears it

    private long stillAt = -1, startAt, prevAt = -1, firstAt, plugAt = Long.MIN_VALUE / 2;
    private float prev = -1, first;
    private int moves;

    /** A speed that was true at that moment. The plug is preferred while it speaks: it answers more often than a GPS. */
    void speed(float kmh, long ms, int from) {
        if (from == PLUG) plugAt = ms;
        else if (ms - plugAt < 3000) return;
        if (from != source) { source = from; state = MOVING; prev = -1; stillAt = -1; }
        if (prev >= 0 && ms <= prevAt) return;
        if (state == RUNNING && ms - prevAt > 3000) state = MOVING;                 // a hole in the readings: no honest time
        if (kmh < STILL) {
            if (stillAt < 0) stillAt = ms;
            if (state == RUNNING) state = MOVING;
            if (state != READY && ms - stillAt >= 1000) state = READY;
        } else {
            if (state == READY) {                                                  // it moved off somewhere between the last reading and this one
                state = RUNNING;
                firstAt = startAt = ms;
                first = kmh;
                moves = 0;
            } else if (state == RUNNING) {
                if (++moves == 1 && kmh > first) startAt = Math.max(prevStill, firstAt - Math.round(first * (ms - firstAt) / (kmh - first)));
                if (kmh < prev - 8 || ms - startAt > 90_000) state = MOVING;       // braking, or just driving off
                else if (kmh >= goal) {
                    float f = kmh > prev ? (goal - prev) / (kmh - prev) : 1;
                    seconds = last = (prevAt + f * (ms - prevAt) - startAt) / 1000f;
                    state = DONE;
                    fresh = true;
                }
            }
            stillAt = -1;
        }
        if (kmh < STILL) prevStill = ms;
        if (state == RUNNING) seconds = (ms - startAt) / 1000f;
        prev = kmh;
        prevAt = ms;
    }

    private long prevStill;

    /** Where the ring's red begins, and where it ends. */
    static int top(int red) { return Math.max(6000, (red + 1999) / 1000 * 1000); }
}
