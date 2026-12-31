package xyz.ox1de.cardash;

import java.util.Map;

/** Checks for Tyres: real sensor messages, and when a tyre counts as low. Run by CI; needs only a JDK. */
public final class TyresCheck {
    static int ok, bad;
    static void is(String what, Object got, Object want) { if (String.valueOf(got).equals(String.valueOf(want))) ok++; else { bad++; System.out.println("FAILED " + what + ": " + got + ", wanted " + want); } }
    static byte[] hex(String s) { String[] p = s.trim().split("\\s+"); byte[] b = new byte[p.length]; for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(p[i], 16); return b; }
    static String usb(String... parts) {
        StringBuilder s = new StringBuilder();
        Tyres.Usb u = new Tyres.Usb(r -> s.append(say(r)).append(';'));
        for (String p : parts) { byte[] b = hex(p); u.feed(b, b.length); }
        return s.toString();
    }
    static String say(Tyres.Reading r) { return r == null ? "null" : r.wheel + " " + Tyres.show(r.kpa, Tyres.KPA) + " " + Math.round(r.temp) + (r.leak ? " leak" : "") + (r.battery ? " battery" : ""); }
    static Tyres.Reading of(float kpa, float t) { Tyres.Reading r = new Tyres.Reading(); r.kpa = kpa; r.temp = t; return r; }

    public static void main(String[] a) {
        // USB receiver: the example published with its format, then the same with other wheels and states
        is("usb", usb("55 AA 08 01 47 47 00 F6"), "1 244 21;");
        is("usb in pieces after noise", usb("00 55 55", "AA 08 10 40", "46 08 E9 55"), "2 220 20 leak;");
        is("usb rear right, weak battery", usb("55 AA 08 11 47 47 01 E7"), "3 244 21 battery;");
        is("usb wrong sum", usb("55 AA 08 01 47 47 00 F7"), "");
        is("usb good one right after a bad one", usb("55 AA 08 01 55 AA 08 01 47 47 00 F6"), "1 244 21;");
        is("usb spare is left out", usb("55 AA 08 05 49 53 00 E8"), "");
        is("usb other messages", usb("55 AA 06 02 00 FB 55 AA 08 00 47 47 00 F7"), "0 244 21;");

        // valve caps "BR": published samples with what the maker's app showed (11.6 psi; 1.3 bar)
        is("br 11.6 psi", say(Tyres.cap("BR", 0x1D28, hex("13 01 05 A3 76"))), "-1 79 19");
        is("br 1.3 bar", say(Tyres.cap("BR", 0x1E28, hex("11 01 4D 85 11"))), "-1 128 17");
        is("br 2.5 bar", say(Tyres.cap("BR", 0x1E20, hex("15 02 03 F5 EE"))), "-1 254 21");
        is("br with nothing on it", say(Tyres.cap("BR", 0x1E80, hex("15 00 91 F5 EE"))), "-1 0 21");
        is("br below zero", say(Tyres.cap("BR", 0x1E20, hex("FB 02 03 F5 EE"))), "-1 254 -5");
        is("not a cap", say(Tyres.cap("Watch", 0x1E20, hex("15 02 03 F5 EE"))), "null");
        // the other caps: wheel, address, 230000 Pa, 25.50 degrees, 80 %, no alarm
        is("cap", say(Tyres.cap("TPMS2_1A2B3C", 0x0100, hex("81 EA CA 1A 2B 3C 70 82 03 00 F6 09 00 00 50 00"))), "1 230 26");
        is("cap in frost, battery 5 %, alarm", say(Tyres.cap(null, 0x0100, hex("83 EA CA 1A 2B 3C 70 82 03 00 0C FE FF FF 05 01"))), "3 230 -5 leak battery");
        is("too short", say(Tyres.cap(null, 0x0100, hex("83 EA CA 1A 2B 3C 70 82 03 00"))), "null");
        is("nonsense pressure", say(Tyres.cap(null, 0x0100, hex("80 EA CA 1A 2B 3C 70 82 03 7F 0C 0E 00 00 50 00"))), "null");
        is("nothing", say(Tyres.cap("BR", 1, null)), "null");

        // when is it low
        Tyres t = new Tyres();
        is("nothing known", t.worst() + " " + t.any(), "-1 false");
        for (int i = 0; i < 4; i++) t.put(i, of(230, 25), 1000);
        is("all fine", t.worst(), -1);
        t.put(1, of(185, 25), 2000);
        is("cold morning is not low", t.state(1), Tyres.FINE);
        t.put(1, of(180, 25), 2000);
        is("low", t.worst() + " " + t.state(1) + " " + Tyres.title(1, t.state(1)), "1 3 Front right tyre is low");
        is("hint psi", t.hint(1, Tyres.PSI), "It has 26 psi and should have 33. Pump it up soon.");
        is("hint bar", t.hint(1, Tyres.BAR), "It has 1.8 bar and should have 2.3. Pump it up soon.");
        t.put(1, of(187, 25), 2000);
        is("stays low on the edge", t.state(1), Tyres.LOW);
        t.put(1, of(195, 25), 2000);
        is("pumped up", t.state(1), Tyres.FINE);
        t.put(1, of(180, 25), 2000);
        t.put(2, of(60, 25), 2000);
        is("flat comes first", t.worst() + " " + t.state(2), "2 5");
        Tyres.Reading r = of(230, 25);
        r.leak = true;
        t.put(2, r, 3000);
        is("losing air", t.worst() + " " + t.state(2), "2 4");
        t.put(2, of(230, 95), 3000);
        is("hot", t.state(2), Tyres.HOT);
        r = of(230, 25);
        r.battery = true;
        t.put(1, r, 3000); t.put(2, r, 3000);
        is("a weak sensor battery is no warning", t.worst() + " " + t.state(2), "-1 1");
        t.rear = 330;
        is("a loaded rear axle wants more", t.worst(), 2);
        is("same again is not news", t.put(2, r, 4000), false);
        is("a minute later the age is", t.put(2, r, 70_000), true);
        for (int i = 0; i < 4; i++) t.put(i, of(230, 25), 3000);
        is("still kept", t.expire(3000 + Tyres.KEEP - 1), false);
        is("too old", t.expire(80_000 + Tyres.KEEP) + " " + t.any() + " " + t.worst(), "true false -1");

        // which sensor is where
        String s = Tyres.place(Tyres.spots(null), "AA:BB", 0);
        s = Tyres.place(Tyres.spots(s), "CC:DD", 1);
        Map<String, Integer> m = Tyres.spots(s);
        is("two sensors", m.size() + " " + m.get("AA:BB") + m.get("CC:DD"), "2 01");
        m = Tyres.spots(Tyres.place(m, "AA:BB", 1));
        is("moved onto a taken wheel", m.size() + " " + m.get("AA:BB"), "1 1");
        is("forgotten", Tyres.spots(Tyres.place(m, "AA:BB", -1)).size(), 0);
        is("broken text", Tyres.spots("x\n=1\nAA=9\nAA=2").toString(), "{AA=2}");
        System.out.println("tyres: " + ok + " ok, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
