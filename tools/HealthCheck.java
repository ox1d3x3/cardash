package xyz.ox1de.cardash;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Checks for Health: fault codes and the heat and battery watch. Run by CI; needs only a JDK. */
public final class HealthCheck {
    static int ok, bad;
    static void is(String what, Object got, Object want) { if (String.valueOf(got).equals(String.valueOf(want))) ok++; else { bad++; System.out.println("FAILED " + what + ": " + got + ", wanted " + want); } }

    public static void main(String[] a) throws Exception {
        is("P0133", Health.code(0x0133), "P0133");
        is("P3xxx", Health.code(0x3400), "P3400");
        is("C", Health.code(0x4123), "C0123");
        is("B1", Health.code(0x9234), "B1234");
        is("U", Health.code(0xC100), "U0100");
        is("letters in the number", Health.code(0x2A0F), "P2A0F");
        is("padding", Health.code(0), null);

        is("lamp on, two faults", java.util.Arrays.toString(Health.status("41 01 82 07 65 04\r\r>")), "[1, 2]");
        is("two units answer", java.util.Arrays.toString(Health.status("410100076504\r410181000000\r")), "[1, 1]");
        is("no answer", Health.status("NO DATA"), null);

        // over CAN, headers on
        is("none", Health.codes("7E8024300AAAAAAAAAA\r", 3, true), "[]");
        is("one", Health.codes("7E80443010301AAAAAA\r\r>", 3, true), "[P0301]");
        is("spaces are fine", Health.codes("7E8 06 43 02 01 71 04 20 00", 3, true), "[P0171, P0420]");
        is("in pieces", Health.codes("7E8100A430401010102\r7E82101030104000000\r", 3, true), "[P0101, P0102, P0103, P0104]");
        is("two units, mixed up", Health.codes("7E8100A430401010102\r7E904430107000000AA\r7E82101030104000000", 3, true), "[P0101, P0102, P0103, P0104, P0700]");
        is("long addresses", Health.codes("18DAF1100443010335AAAAAA", 3, true), "[P0335]");
        is("pending", Health.codes("7E80447010455AAAAAA", 7, true), "[P0455]");
        is("an answer to another question", Health.codes("7E80443010301AAAAAA", 7, true), "[]");
        is("a refusal", Health.codes("7E8037F0311AAAAAAAA", 3, true), "[]");
        is("cut short", Health.codes("7E8064302010\r7E8\rBUS ERROR\rSEARCHING...", 3, true), "[]");
        // older cars
        is("three to a line", Health.codes("43 01 33 00 00 00 00\r43 04 20 01 33 00 00", 3, false), "[P0133, P0420]");
        is("older, none", Health.codes("43000000000000", 3, false), "[]");
        is("nothing", Health.codes(null, 3, false), "[]");

        is("known", Health.meaning("P0301"), "Cylinder 1 misfiring");
        is("misfire can't wait", Health.urgency("P0301"), Health.NOW);
        is("fuel cap can", Health.urgency("P0457"), Health.LATER);
        is("unknown but standard", Health.meaning("P0399"), "Ignition or misfire");
        is("maker's own", Health.makers("P1326") && Health.makers("P3000") && Health.makers("C1234") && Health.makers("B2799") && !Health.makers("P2195") && !Health.makers("P3400") && !Health.makers("U0100"), true);
        is("says so", Health.meaning("P1326").contains("maker's own"), true);
        java.lang.reflect.Field f = Health.class.getDeclaredField("TABLE");
        f.setAccessible(true);
        Set<String> seen = new HashSet<>();
        String wrong = "";
        for (String s : (String[]) f.get(null)) if (!s.matches("[PCBU][0-9][0-9A-F]{3} [012] [A-Z].{4,}") || !seen.add(s.substring(0, 5))) wrong += s + "; ";
        is("table well formed, no code twice", wrong, "");

        float no = Float.NaN;
        Health.Watch w = new Health.Watch();
        is("fine", w.look(1000, 92, 900, 14.1f), 0);
        is("hot, first seen", w.look(2000, 116, 900, 14.1f), 0);
        is("asks to look again", w.again, 12000);
        is("one odd reading", w.look(12_000, 93, 900, 14.1f), 0);
        w.look(20_000, 114, 900, 14.1f);
        is("hot for 12 s", w.look(32_000, 114, 900, 14.1f), Health.HOT);
        is("stays until it has cooled", w.look(33_000, 109, 900, 14.1f), Health.HOT);
        is("then goes", w.look(34_000, 105, 900, 14.1f), 0);
        w.look(100_000, 90, 900, 12.0f);
        is("not charging", w.look(160_000, 90, 900, 12.0f), Health.NOT_CHARGING);
        is("heat comes before the battery", hotToo(w), Health.HOT);
        w = new Health.Watch();
        w.look(1, 90, 0, 12.5f);
        is("engine off at 12.5 V is normal", w.look(200_000, 90, 0, 12.5f), 0);
        w.look(300_000, no, no, 11.5f);
        is("weak", w.look(360_000, no, no, 11.5f), Health.WEAK);
        w = new Health.Watch();
        w.look(1, no, 900, 15.6f);
        is("too high", w.look(40_000, no, 900, 15.6f), Health.TOO_HIGH);
        w = new Health.Watch();
        w.look(1, no, 900, 27f);
        is("24 V is left alone", w.look(90_000, no, 900, 27f), 0);
        is("nothing known", w.look(100_000, no, no, no), 0);

        System.out.println(ok + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }

    static int hotToo(Health.Watch w) { w.look(161_000, 118, 900, 12.0f); return w.look(175_000, 118, 900, 12.0f); }
}
