package xyz.ox1de.cardash;

import java.util.List;

/** Checks for Board: saved dashboards and what fits on them. Run by CI; needs only a JDK. */
public final class BoardCheck {
    static int ok, bad;
    static void is(String what, Object got, Object want) { if (String.valueOf(got).equals(String.valueOf(want))) ok++; else { bad++; System.out.println("FAILED " + what + ": " + got + ", wanted " + want); } }

    public static void main(String[] a) {
        List<Board> l = Board.load(null, true);
        is("fresh install", l.size() + " " + l.get(0).name + " " + l.get(0).cards, "1 Everyday [0, 1]");
        is("car card was switched off before", Board.load("", false).get(0).cards, "[0]");
        Board b = l.get(0);
        is("third card fits", b.show(Board.TRIP, true), true);
        is("fourth doesn't", b.show(Board.CLOCK, true) + " " + b.cards, "false [0, 1, 2]");
        is("showing it twice changes nothing", b.show(Board.CAR, true) + " " + b.cards, "true [0, 1, 2]");
        b.move(2, 0);
        is("moved up", b.cards, "[2, 0, 1]");
        b.move(0, 9);
        is("moved past the end", b.cards, "[0, 1, 2]");
        b.move(7, 0);
        is("no such card", b.cards, "[0, 1, 2]");
        b.show(Board.MUSIC, false);
        is("hidden", b.cards, "[1, 2]");
        b.speed = Board.RING;
        l.add(new Board("  Day\ttrip \n", Board.BAR, new java.util.ArrayList<>()));
        List<Board> m = Board.load(Board.text(l), true);
        is("kept", m.size() + " " + m.get(0).speed + " " + m.get(0).cards + " " + m.get(1).name + " " + m.get(1).speed + " " + m.get(1).cards, "2 1 [1, 2] Day trip 2 []");
        is("found by name", Board.find(m, "day TRIP"), 1);
        is("not found", Board.find(m, "work"), -1);
        is("rubbish", Board.load("x\ty\tz\n\nhello", true).get(0).cards, "[0, 1]");
        is("newer card and style", Board.load("9\t0,77,4\tWork\n", true).get(0).cards + " " + Board.load("9\t0\tWork\n", true).get(0).speed, "[0, 4] 0");
        is("too many cards", Board.load("0\t0,1,2,3\tWork\n", true).get(0).cards, "[0, 1, 2]");
        is("doubled card", Board.load("0\t1,1\tWork\n", true).get(0).cards, "[1]");
        is("long name", new Board("abcdefghijklmnopqrstuvwxyz", 0, m.get(0).cards).name.length(), Board.LONGEST);
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 9; i++) s.append("0\t0\tB").append(i).append('\n');
        is("too many", Board.load(s.toString(), true).size(), Board.MOST);
        System.out.println(ok + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
