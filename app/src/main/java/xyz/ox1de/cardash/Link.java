package xyz.ox1de.cardash;

import java.util.Locale;

/**
 * Is Android Auto or CarPlay still running behind the dashboard, so the island should offer the way back?
 * Android has no question for that, so this weighs what can be seen. Plain Java, no Android
 * (tools/LinkCheck.java runs it as is).
 */
final class Link {

    /** Signs of a phone: plugged in and in car mode, sounding through the link app, on this unit's own Wi-Fi. */
    static final int USB = 1, SOUND = 2, WIFI = 4;
    static final long BLINK = 8000;                      // Wi-Fi can drop for a moment without the session ending

    private boolean on;
    private int had;                                     // the signs this session has shown
    private long lostAt;

    /**
     * The dashboard is in front again.
     * @param fromLink the link app was what the driver came from
     * @param fresh    a new drive: an old session without any sign of life is over
     */
    void back(boolean fromLink, boolean fresh) {
        if (fromLink) { on = true; lostAt = 0; }
        else if (fresh && had == 0) on = false;
    }

    /** @return true while there is something to go back to */
    boolean look(int signs, long now) {
        if ((signs & (USB | SOUND)) != 0) on = true;     // these can't be anything else
        if (!on) return false;
        had |= signs & (USB | WIFI);                     // sound comes and goes with the music
        if (had == 0 || (signs & had) != 0) { lostAt = 0; return true; }
        if (lostAt == 0) lostAt = Math.max(1, now);
        if (now - lostAt < BLINK) return true;
        end();
        return false;
    }

    boolean waiting() { return lostAt > 0; }

    void end() { on = false; had = 0; lostAt = 0; }

    // ------------------------------------------------------------------ which app it is

    /** Apps that put a phone's Android Auto or CarPlay on a head unit, the commonest first. */
    static final String[] APPS = {"com.zjinnova.zlink", "com.suding.speedplay", "cn.manstep.phonemirrorbox", "net.easyconn", "com.carletter.car",
            "gb.xxy.hr", "headunitrevived", "ca.yyx.hu", "yellow.android.aasink"};
    private static final String[] WORDS = {"zlink", "z-link", "tlink", "rlink", "r-link", "carplay", "car play", "android auto", "androidauto", "autokit", "speedplay", "easyconn", "headunit", "carbit"};

    static final String GEARHEAD = "com.google.android.projection.gearhead";

    /** Was that long enough to have used it? Opening the wrong app and coming straight back says nothing about where the phone is. */
    static boolean counts(long away) { return away >= 20_000; }

    /** 0 = surely not, higher = likelier. */
    static int fits(String pkg, String label) {
        String p = pkg == null ? "" : pkg.toLowerCase(Locale.US), l = label == null ? "" : label.toLowerCase(Locale.US);
        if (p.equals(GEARHEAD)) return 1;                        // meant for phones, but a few units carry it as their Android Auto: the last guess
        for (int i = 0; i < APPS.length; i++) if (p.contains(APPS[i])) return 100 - i;
        for (int i = 0; i < WORDS.length; i++) if (p.contains(WORDS[i]) || l.contains(WORDS[i])) return 50 - i;
        return 0;
    }

    static final String[] NAMES = {"Automatic", "Android Auto", "CarPlay", "The app's own name"};

    private static boolean android(String label) { return label != null && label.toLowerCase(Locale.US).contains("android"); }

    /** Some units have one app for Android phones and another for iPhones. @return which of these labels is for this phone; -1 if they don't say */
    static int forPhone(String[] labels, boolean iphone) {
        for (int i = 0; i < labels.length; i++) if (iphone ? labels[i].toLowerCase(Locale.US).replace(" ", "").contains("carplay") : android(labels[i])) return i;
        if (labels.length == 1) return 0;
        int other = -1;                                          // one is Android's and just one is not: that one is the iPhone's
        if (iphone) for (int i = 0; i < labels.length; i++) if (!android(labels[i])) { if (other >= 0) return -1; other = i; }
        return other;
    }

    /**
     * @param choice an index of NAMES
     * @param other  the unit has another app that is named after Android Auto
     */
    static String name(int choice, String label, boolean iphone, boolean other) {
        String l = label == null ? "" : label.toLowerCase(Locale.US);
        if (choice == 3 && !l.isEmpty()) return label;
        if (choice == 1 || choice == 2) return NAMES[choice];
        return iphone || (other && !android(label)) || (l.replace(" ", "").contains("carplay") && !l.contains("android")) ? "CarPlay" : "Android Auto";
    }
}
