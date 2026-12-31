package xyz.ox1de.cardash;

/** Checks the heat guard. CI runs it; by hand: javac Heat.java HeatCheck.java, then java. */
public final class HeatCheck {
    static int ok, bad;

    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) ok++;
        else { bad++; System.out.println("FAILED " + what + ": " + got + ", wanted " + want); }
    }

    static String run(Heat h, float... t) { StringBuilder b = new StringBuilder(); for (float x : t) { h.look(x); b.append(h.level); } return b.toString(); }

    public static void main(String[] a) {
        is("an ordinary drive", run(new Heat(), 46, 66, 77, 85, 88, 90, 91), "0000000");
        is("one odd reading", run(new Heat(), 70, 96, 80, 97, 80), "00000");
        is("warm, then hot", run(new Heat(), 70, 93, 94, 99, 101, 102, 105), "0011122");
        is("very hot goes up one level at a time", run(new Heat(), 70, 105, 105, 105, 105), "00112");
        is("cools down slowly", run(new Heat(), 70, 105, 105, 105, 105, 95, 95, 91, 90, 90, 86, 83, 83), "0011222211110");
        is("no sensor", run(new Heat(), Float.NaN, Float.NaN), "00");
        is("a sensor that is stuck", run(new Heat(), 100, 100, 101, 100, 100), "00000");
        is("a gap keeps the level", run(new Heat(), 70, 93, 93, Float.NaN, 88), "00111");
        System.out.println(ok + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
