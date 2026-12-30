package xyz.ox1de.cardash;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * "Once per boot" without trusting the clock. Head units often start with a wrong time and correct it
 * minutes later, so a boot time worked out from the clock can change in the middle of a drive (one log
 * has it 42 minutes fast) and look like a second boot. Android's own boot counter can't.
 */
final class Boot {
    private Boot() { }

    /** Android's boot counter, or -1 if this unit doesn't keep one. */
    static int count(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
    }

    /** Has {@link #mark} not been called for this key since the unit booted? */
    static boolean isNew(Context c, SharedPreferences sp, String key) {
        int n = count(c);
        if (n >= 0 && sp.contains(key + "N")) return sp.getInt(key + "N", -1) != n;
        // no counter, or the first start after updating from v3.5: go by the clock, as before
        return !sp.contains(key) || Math.abs(sp.getLong(key, 0) - clockBoot()) > 120_000;
    }

    static void mark(Context c, SharedPreferences sp, String key) {
        sp.edit().putInt(key + "N", count(c)).putLong(key, clockBoot()).apply();
    }

    static long clockBoot() { return System.currentTimeMillis() - SystemClock.elapsedRealtime(); }
}
