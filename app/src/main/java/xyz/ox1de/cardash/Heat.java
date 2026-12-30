package xyz.ox1de.cardash;

/**
 * Decides when the unit is so hot that CarDash should draw less. Plain Java: tools/HeatCheck.java runs it.
 *
 * The numbers come from drive logs of an MT6580: usually 77 °C, one reading in ten above 88, 105 at worst.
 * Chips slow themselves down somewhere around there, and then everything stutters, the map and the
 * phone link too. Drawing less a little earlier avoids that.
 */
final class Heat {
    static final int FINE = 0, WARM = 1, HOT = 2;
    /** From here up a level, and below here back down again: apart, so it doesn't flip to and fro. */
    static final float[] UP = {92, 100}, DOWN = {84, 92};

    volatile int level = FINE;
    private int over, under;
    private float least = Float.NaN, most = Float.NaN;

    /** One reading in °C, NaN if the unit shares none; about two a minute. @return true if the level changed */
    boolean look(float t) {
        if (Float.isNaN(t)) return false;
        if (!(least <= t)) least = t;
        if (!(most >= t)) most = t;
        if (most - least < 3) return false;                   // some units report one made-up number for ever
        over = level < HOT && t >= UP[level] ? over + 1 : 0;
        under = level > FINE && t < DOWN[level - 1] ? under + 1 : 0;
        if (over >= 2) level++; else if (under >= 2) level--; else return false;     // one odd reading doesn't count
        over = under = 0;
        return true;
    }
}
