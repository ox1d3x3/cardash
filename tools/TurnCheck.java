package xyz.ox1de.cardash;

/** Checks for reading the next turn out of a maps app's notification. Run by CI; needs only a JDK. */
public final class TurnCheck {
    static int ok, bad;
    static void is(String title, String text, String want) { Turn t = Turn.of(title, text); String got = t.far + "|" + t.what + "|" + Math.round(t.metres); if (got.equals(want)) ok++; else { bad++; System.out.println("FAILED " + title + " / " + text + ": " + got + ", wanted " + want); } }

    public static void main(String[] a) {
        is("250 m", "Turn left onto Smith Street", "250 m|Turn left onto Smith Street|250");
        is("250 m \u00b7 Smith Street", "12 min \u00b7 5.4 km \u00b7 10:32 ETA", "250 m|Smith Street|250");
        is("Turn left onto Smith Street", "In 1.2 km", "1.2 km|Turn left onto Smith Street|1200");
        is("In 300 m, turn right", "", "300 m|Turn right|300");
        is("0.5 mi - Exit 12", null, "0.5 mi|Exit 12|805");
        is("1,5 km", "Rechts abbiegen", "1,5 km|Rechts abbiegen|1500");
        is("500 ft", "Main St", "500 ft|Main St|152");
        is("Continue on Kwinana Freeway", "10:32 arrival", "|Continue on Kwinana Freeway|-1");
        is("12 min (5.4 km)", "Turn left", "|Turn left|-1");
        is("Turn onto M4", "", "|Turn onto M4|-1");
        is("Head north", "80 m", "80 m|Head north|80");
        is(null, null, "||-1");
        if (!Turn.of("200 m", "x").near() || Turn.of("201 m", "x").near() || Turn.of("go", "x").near()) { bad++; System.out.println("FAILED near"); } else ok++;
        System.out.println(ok + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
