package xyz.ox1de.cardash;

/** Checks for Link: when the way back to Android Auto or CarPlay is offered. Run by CI; needs only a JDK. */
public final class LinkCheck {
    static int ok, bad;
    static void is(String what, Object got, Object want) { if (String.valueOf(got).equals(String.valueOf(want))) ok++; else { bad++; System.out.println("FAILED " + what + ": " + got + ", wanted " + want); } }

    public static void main(String[] a) {
        Link l = new Link();
        is("nothing going on", l.look(0, 1000), false);
        is("a hotspot alone is no session", l.look(Link.WIFI, 1000), false);

        l.back(true, false);
        is("wireless, minimised", l.look(Link.WIFI, 2000), true);
        l.back(false, false);
        is("still there after another app", l.look(Link.WIFI, 60_000), true);
        l.back(false, true);
        is("still there after a long time in maps", l.look(Link.WIFI, 3_600_000), true);
        is("Wi-Fi blinks", l.look(0, 3_601_000) + " " + l.waiting(), "true true");
        is("and is back", l.look(Link.WIFI, 3_605_000) + " " + l.waiting(), "true false");
        is("phone leaves", l.look(0, 3_610_000), true);
        is("gone for good", l.look(0, 3_619_000), false);
        is("a hotspot later doesn't bring it back", l.look(Link.WIFI, 3_700_000), false);

        l = new Link();
        is("cable: known without opening it here", l.look(Link.USB, 1000), true);
        is("music on it", l.look(Link.USB | Link.SOUND, 2000), true);
        is("cable out", l.look(0, 3000) + " " + l.look(0, 12_000), "true false");

        l = new Link();
        is("sound through the app", l.look(Link.SOUND, 1000), true);
        is("paused is not gone", l.look(0, 90_000), true);
        l.back(false, true);
        is("next drive", l.look(0, 100_000), false);

        l = new Link();
        l.back(true, true);
        is("no signs at all: trust that it was open", l.look(0, 1000) + " " + l.look(0, 900_000), "true true");
        l.back(true, true);
        is("an hour inside it is not a new drive", l.look(0, 5_000_000), true);

        is("known app beats a word", Link.fits("com.zjinnova.zlink", "ZLINK5") > Link.fits("com.some.app", "CarPlay"), true);
        is("by its label", Link.fits("com.vendor.x", "Android Auto") > 0, true);
        is("the phone's half is the last guess", Link.fits("com.google.android.projection.gearhead", "Android Auto") > 0 && Link.fits("com.google.android.projection.gearhead", "Android Auto") < Link.fits("a.b", "carbit"), true);
        is("other links", Link.fits("com.hyundai.bluelink", "Bluelink") + " " + Link.fits("com.x.deeplink", "Deep Link"), "0 0");
        is("no names", Link.fits(null, null), 0);
        is("called", Link.name(0, "ZLINK", false, false), "Android Auto");
        is("an iPhone on the cable", Link.name(0, "ZLINK", true, false), "CarPlay");
        is("only does CarPlay", Link.name(0, "Apple CarPlay", false, false), "CarPlay");
        is("does both", Link.name(0, "CarPlay & Android Auto", false, false), "Android Auto");
        is("chosen", Link.name(2, "ZLINK", false, false) + ", " + Link.name(3, "ZLINK", true, false) + ", " + Link.name(3, null, false, false), "CarPlay, ZLINK, Android Auto");
        is("two apps: the other one", Link.name(0, "RLink", false, true), "CarPlay");
        is("two apps: this one", Link.name(0, "Android Auto", false, false), "Android Auto");
        String[] two = {"RLink", "Android Auto"};
        is("which for the phone", Link.forPhone(two, false) + " " + Link.forPhone(two, true) + " " + Link.forPhone(new String[]{"ZLINK"}, true), "1 0 0");
        is("labels that don't say", Link.forPhone(new String[]{"RLink", "AutoKit"}, false) + " " + Link.forPhone(new String[]{"RLink", "AutoKit"}, true), "-1 -1");
        is("rlink", Link.fits("com.vendor.rlink", "RLink") > 0 && Link.fits("com.vendor.x", "R-Link") > 0, true);
        is("a look at the wrong app", Link.counts(9_000) + " " + Link.counts(60_000), "false true");
        is("aasink and its CarPlay sister", Link.fits("yellow.android.aasink", "AA") > Link.fits("yellow.android.carplay.receiver", "Rlink") && Link.fits("yellow.android.carplay.receiver", "x") > 0, true);
        System.out.println("link: " + ok + " ok, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
