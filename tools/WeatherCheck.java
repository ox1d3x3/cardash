package xyz.ox1de.cardash;

/** Checks for Weather: what a forecast means. Run by CI; needs only a JDK. */
public final class WeatherCheck {
    static int ok, bad;
    static void is(String what, Object got, Object want) { if (String.valueOf(got).equals(String.valueOf(want))) ok++; else { bad++; System.out.println("FAILED " + what + ": " + got + ", wanted " + want); } }

    static final long NOW = 1_800_000_000_000L - 1_800_000_000_000L % 3_600_000 + 20 * 60_000;

    static Weather w(int code, double temp, int[] codes, double[] rain) {
        Weather w = new Weather();
        w.code = code; w.temp = temp; w.at = NOW;
        w.hourCode = codes; w.hourRain = rain;
        w.hour = new long[codes.length]; w.hourTemp = new double[codes.length];
        for (int i = 0; i < codes.length; i++) w.hour[i] = NOW / 1000 - 1200 + (i - 1) * 3600L;      // the second one is running
        return w;
    }

    public static void main(String[] a) {
        double n = Double.NaN;
        Weather w = w(2, 19, new int[]{61, 2, 3, 80, 80, 0, 0, 0, 0}, new double[]{90, 0, 10, 70, 60, 0, 0, 0, 95});
        is("the running hour", w.index(NOW), 1);
        is("rain ahead", w.nextWet(NOW), 3);
        is("not raining, so nothing to end", w.nextDry(NOW), -1);
        is("chance in six hours", w.chance(NOW), 70.0);
        is("unlikely rain isn't announced", w(0, 19, new int[]{0, 0, 80, 0}, new double[]{0, 0, 20, 0}).nextWet(NOW), -1);
        is("rain without a chance given is", w(0, 19, new int[]{0, 0, 80, 0}, new double[]{n, n, n, n}).nextWet(NOW), 2);
        is("no chance given", w(0, 19, new int[]{0, 0, 80, 0}, new double[]{n, n, n, n}).chance(NOW), "NaN");
        w = w(63, 12, new int[]{61, 63, 2, 61, 3, 0, 0}, new double[]{90, 90, 10, 70, 0, 0, 0});
        is("raining: no 'rain soon'", w.nextWet(NOW), -1);
        is("one dry hour isn't the end of it", w.nextDry(NOW), 4);
        is("clock far off", w.index(NOW + 40 * 3_600_000L) + " " + w.nextWet(NOW + 40 * 3_600_000L), "-1 -1");
        is("fresh", w.old(NOW + 60_000), false);
        is("old", w.old(NOW + 4 * 3_600_000L), true);
        is("clock was ahead", w.old(NOW - 42 * 60_000), false);
        is("from tomorrow", w.old(NOW - 24 * 3_600_000L), true);
        is("never fetched", new Weather().old(0), true);
        is("empty", new Weather().nextWet(NOW) + " " + new Weather().chance(NOW), "-1 NaN");
        is("icy", w(0, 0.5, new int[0], new double[0]).icy() + " " + w(61, 2.5, new int[0], new double[0]).icy() + " " + w(0, 2.5, new int[0], new double[0]).icy() + " " + w(66, 5, new int[0], new double[0]).icy(), "true true false true");
        is("no temperature, no ice", w(0, n, new int[0], new double[0]).icy(), false);
        int[] all = {0, 1, 2, 3, 45, 48, 51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 71, 73, 75, 77, 80, 81, 82, 85, 86, 95, 96, 97, 99};
        for (int c : all) { is("words for " + c, Weather.words(c).equals("Unknown"), false); is("force of " + c, Weather.force(c) > 0, Weather.wet(c)); }
        is("kinds", "" + Weather.kind(1) + Weather.kind(2) + Weather.kind(3) + Weather.kind(45) + Weather.kind(66) + Weather.kind(77) + Weather.kind(82) + Weather.kind(86) + Weather.kind(97), "012345456");
        String u = Weather.url(-31.95412, 115.86049);
        is("place is rounded", u.contains("latitude=-32.0&longitude=115.9&"), true);
        System.out.println(ok + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
