package xyz.ox1de.cardash;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a maps app says about the next turn, taken apart: how far, and what to do there. Every app words its
 * notification its own way. Plain Java, no Android: tools/TurnCheck.java runs it as is.
 */
final class Turn {
    String far = "", what = "";                          // "250 m", "Turn left onto Smith Street"
    double metres = -1;                                  // -1 = not said

    private static final Pattern FAR = Pattern.compile("(?<![\\d.,:])(\\d+(?:[.,]\\d+)?)\\s?(km|mi|miles?|m|ft|feet|yd|yards?|metres|meters)(?![\\p{L}\\d])", Pattern.CASE_INSENSITIVE);
    private static final Pattern TRIP = Pattern.compile("(?i)\\b(min|mins|hr|hrs|eta|arriv\\w*)\\b|\\d:\\d\\d");     // about the whole way, not the turn

    boolean near() { return metres >= 0 && metres <= 200; }

    static Turn of(String title, String text) {
        Turn t = new Turn();
        title = title == null ? "" : title.trim();
        text = text == null ? "" : text.trim();
        if (TRIP.matcher(text).find()) text = "";
        if (TRIP.matcher(title).find() && !text.isEmpty()) title = "";
        String a = t.take(title), b = t.metres >= 0 ? text : t.take(text);
        t.what = a.isEmpty() ? b : a;
        return t;
    }

    /** Takes the distance out. @return what is left */
    private String take(String s) {
        Matcher m = FAR.matcher(s);
        if (!m.find()) return s;
        far = m.group();
        double n = Double.parseDouble(m.group(1).replace(',', '.'));
        String u = m.group(2).toLowerCase(Locale.US);
        metres = n * (u.equals("km") ? 1000 : u.startsWith("mi") ? 1609.34 : u.startsWith("f") ? 0.3048 : u.startsWith("y") ? 0.9144 : 1);
        String rest = (s.substring(0, m.start()).replaceFirst("(?i)\\bin\\s*$", "") + " " + s.substring(m.end())).replaceAll("^[\\s\\-\u2013\u2014\u00b7\u2022:,.|]+|[\\s\\-\u2013\u2014\u00b7\u2022:,|]+$", "").replaceAll("\\s+", " ");
        return rest.isEmpty() ? rest : Character.toUpperCase(rest.charAt(0)) + rest.substring(1);
    }
}
