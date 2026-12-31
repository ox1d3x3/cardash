package xyz.ox1de.cardash;

import java.util.ArrayList;
import java.util.List;

/**
 * One saved dashboard: which cards it shows, in which order, and how the speed looks. Plain Java, no
 * Android (tools/BoardCheck.java runs it as is). MainActivity lays the screen out from it.
 */
final class Board {

    static final int MUSIC = 0, CAR = 1, TRIP = 2, CLOCK = 3, WEATHER = 4, TYRES = 5;
    static final String[] CARDS = {"Music", "Car", "Trip", "Clock", "Weather", "Tyres"};
    static final String[] ABOUT = {"The song, its picture and big buttons", "Doors, fuel, battery and outside temperature", "Distance, time and average of this drive", "Big time and the date", "Now, today's high and the chance of rain", "The pressure at each wheel. It needs add-on sensors"};

    static final int NUMBERS = 0, RING = 1, BAR = 2;
    static final String[] SPEEDS = {"Just the number", "Number in a ring", "Number over a bar"};

    static final int MOST = 5;                 // saved dashboards
    static final int LONGEST = 24;             // letters in a name
    static final int WITH_MUSIC = 3, WITHOUT = 3;   // cards that fit

    String name = "Everyday";
    int speed = NUMBERS;
    final List<Integer> cards = new ArrayList<>();

    Board() { }

    Board(String n, int s, List<Integer> c) { name = tidy(n); speed = s; cards.addAll(c); }

    static String tidy(String n) {
        n = n.replaceAll("[\\t\\r\\n]+", " ").trim();
        return n.length() > LONGEST ? n.substring(0, LONGEST).trim() : n;
    }

    boolean has(int card) { return cards.contains(card); }

    boolean full() { return cards.size() >= (has(MUSIC) ? WITH_MUSIC : WITHOUT); }

    /** @return false if there is no room for it */
    boolean show(int card, boolean on) {
        if (!on) { cards.remove((Integer) card); return true; }
        if (has(card)) return true;
        if (full()) return false;
        cards.add(card);
        return true;
    }

    /** Puts a card at a new place; the others close up. */
    void move(int from, int to) {
        if (from < 0 || from >= cards.size()) return;
        Integer c = cards.remove(from);
        cards.add(Math.max(0, Math.min(cards.size(), to)), c);
    }

    // ------------------------------------------------------------------ all of them

    static int find(List<Board> l, String name) {
        for (int i = 0; i < l.size(); i++) if (l.get(i).name.equalsIgnoreCase(name.trim())) return i;
        return -1;
    }

    static String text(List<Board> l) {
        StringBuilder b = new StringBuilder();
        for (Board x : l) {
            b.append(x.speed).append('\t');
            for (int i = 0; i < x.cards.size(); i++) b.append(i == 0 ? "" : ",").append(x.cards.get(i));
            b.append('\t').append(x.name).append('\n');
        }
        return b.toString();
    }

    /** Never empty: without a usable saved one there is the dashboard CarDash comes with. */
    static List<Board> load(String text, boolean carCard) {
        List<Board> l = new ArrayList<>();
        for (String s : (text == null ? "" : text).split("\n")) {
            String[] w = s.split("\t", 3);
            if (w.length < 3 || tidy(w[2]).isEmpty() || l.size() >= MOST) continue;
            try {
                Board b = new Board();
                b.name = tidy(w[2]);
                b.speed = Integer.parseInt(w[0]);
                if (b.speed < 0 || b.speed >= SPEEDS.length) b.speed = NUMBERS;
                for (String c : w[1].split(",")) {
                    if (c.isEmpty()) continue;
                    int k = Integer.parseInt(c);
                    if (k >= 0 && k < CARDS.length) b.show(k, true);       // a card from a newer version is left out
                }
                l.add(b);
            } catch (NumberFormatException ignored) { }
        }
        if (l.isEmpty()) {
            Board b = new Board();
            b.cards.add(MUSIC);
            if (carCard) b.cards.add(CAR);
            l.add(b);
        }
        return l;
    }
}
