package xyz.ox1de.cardash;

/** Checks for Keys: naming and remembering steering wheel buttons. Run by CI; needs only a JDK. */
public final class KeysCheck {
    static int ok, bad;
    static void is(String what, Object got, Object want) { if (String.valueOf(got).equals(String.valueOf(want))) ok++; else { bad++; System.out.println("FAILED " + what + ": " + got + ", wanted " + want); } }

    public static void main(String[] a) {
        is("known key", Keys.id(87, 163), "k87");
        is("unknown key", Keys.id(0, 163), "s163");
        is("nothing at all", Keys.id(0, 0), "null");
        for (int c : new int[]{3, 4, 19, 23, 26, 66, 82, 187, 224}) is("left alone " + c, Keys.id(c, 1), "null");
        is("volume may be taught", Keys.id(24, 115), "k24");
        is("name", Keys.name("k87", "KEYCODE_MEDIA_NEXT"), "Media next");
        is("one letter", Keys.name("k29", "KEYCODE_A"), "Key A");
        is("raw name", Keys.name("s163", "KEYCODE_UNKNOWN"), "Button 163");
        is("a number only", Keys.name("k999", "999"), "Button 999");
        Keys k = new Keys();
        k.map.put("k87", new Keys.Act(Keys.NEXT, null));
        k.map.put("s163", new Keys.Act(Keys.OPEN, "com.example.maps"));
        Keys l = Keys.load(k.text());
        is("kept", l.map.size() + " " + l.map.get("k87").what + " " + l.map.get("s163").arg, "2 1 com.example.maps");
        is("same text", l.text(), k.text());
        is("broken lines", Keys.load("k87\nq1\t2\nk5\t99\nk6\t13\nk7\t13\t\nk8\t6").text(), "k8\t6\t\n");
        is("none", Keys.load(null).map.size(), 0);
        is("a name for each action", Keys.ACTIONS.length, Keys.LINK + 1);
        System.out.println("keys: " + ok + " ok, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
