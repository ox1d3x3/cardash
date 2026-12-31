package xyz.ox1de.cardash;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Which steering wheel button does what. Plain Java, no Android (tools/KeysCheck.java runs it as is). */
final class Keys {

    static final int PLAY = 0, NEXT = 1, PREVIOUS = 2, LOUDER = 3, SOFTER = 4, MUTE = 5, TALK = 6, CALL = 7, READ = 8, HOME = 9, BOARD = 10, CAMERA = 11, SAVER = 12, OPEN = 13, LINK = 14;
    static final String[] ACTIONS = {"Play or pause", "Next song", "Previous song", "Louder", "Softer", "Sound off or on", "Talk to CarDash", "Answer or end a call",
            "Read the message aloud", "Show CarDash", "Next dashboard", "Dash cam", "Clock screensaver", "Open an app", "Android Auto or CarPlay"};

    /** What a button does; arg is the app's package for OPEN. */
    static final class Act {
        final int what;
        final String arg;
        Act(int w, String a) { what = w; arg = a == null ? "" : a; }
    }

    final Map<String, Act> map = new LinkedHashMap<>();

    /**
     * A button's own name: its Android key code, or its raw number when Android doesn't know the key.
     * null for keys that must keep working as they are (back, home, power, the touch pad's arrows), so nobody can lock themselves out.
     */
    static String id(int code, int scan) {
        if (code == 0) return scan > 0 ? "s" + scan : null;
        if (code == 3 || code == 4 || code == 26 || code == 223 || code == 224 || code == 187 || code == 82 || (code >= 19 && code <= 23) || code == 66 || code == 160 || code == 61) return null;
        return "k" + code;
    }

    /** "KEYCODE_MEDIA_NEXT" -> "Media next", "s163" -> "Button 163". */
    static String name(String id, String android) {
        if (id.startsWith("s") || android == null || !android.startsWith("KEYCODE_")) return "Button " + id.substring(1);
        String s = android.substring(8).replace('_', ' ').toLowerCase(Locale.US);
        return s.length() < 2 ? "Key " + s.toUpperCase(Locale.US) : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static Keys load(String text) {
        Keys k = new Keys();
        for (String s : (text == null ? "" : text).split("\n")) {
            String[] w = s.split("\t", 3);
            if (w.length < 2 || !w[0].matches("[ks][0-9]{1,6}") || !w[1].matches("[0-9]{1,3}")) continue;
            int what = Integer.parseInt(w[1]);
            if (what >= ACTIONS.length || (what == OPEN && (w.length < 3 || w[2].isEmpty()))) continue;    // from a newer version, or broken
            k.map.put(w[0], new Act(what, w.length > 2 ? w[2] : ""));
        }
        return k;
    }

    String text() {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Act> e : map.entrySet()) b.append(e.getKey()).append('\t').append(e.getValue().what).append('\t').append(e.getValue().arg).append('\n');
        return b.toString();
    }
}
