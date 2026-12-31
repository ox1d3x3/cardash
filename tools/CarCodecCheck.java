package xyz.ox1de.cardash;

import java.util.List;

/** Checks CarCodec against known frames. Plain Java, no Android: see .github/workflows/ci.yml. */
public class CarCodecCheck {
    static int n;

    static void eq(String what, Object want, Object got) {
        n++;
        if (!String.valueOf(want).equals(String.valueOf(got))) throw new AssertionError(what + ": wanted " + want + ", got " + got);
    }

    static byte[] hex(String s) {
        String[] p = s.trim().split("\\s+");
        byte[] b = new byte[p.length];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(p[i], 16);
        return b;
    }

    static CarCodec.Values run(CarCodec.Profile p, String bytes) {
        CarCodec.Values v = new CarCodec.Values();
        CarCodec.Framer f = new CarCodec.Framer(p.frame, (id, d, len) -> p.apply(id, d, len, v, 1000));
        byte[] b = hex(bytes);
        f.feed(b, b.length);
        return v;
    }

    static int count(int kind, String bytes) {
        int[] c = {0};
        CarCodec.Framer f = new CarCodec.Framer(kind, (id, d, len) -> c[0]++);
        byte[] b = hex(bytes);
        f.feed(b, b.length);
        return c[0];
    }

    public static void main(String[] a) {
        // framing: three families of box, each with its own checksum
        eq("2E", 2, count(CarCodec.F_2E, "2E 24 02 00 01 D8 2E 21 02 0E 00 CE"));
        eq("2E rejects a bad checksum", 0, count(CarCodec.F_2E, "2E 24 02 00 01 D9"));
        // a stray 2E looks like the start of a longer message; the real one is found once more has arrived
        StringBuilder more = new StringBuilder("00 2E");
        for (int i = 0; i < 12; i++) more.append(" 2E 24 02 00 01 D8");
        eq("2E finds its feet after noise", true, count(CarCodec.F_2E, more.toString()) >= 11);
        eq("FD", 2, count(CarCodec.F_FD, "FD 05 38 00 3D FD 05 21 0E 34"));
        eq("FD, length without the header", 1, count(CarCodec.F_FD, "FD 04 02 11 17"));
        eq("5A A5", 1, count(CarCodec.F_5A, "5A A5 07 12 00 00 80 00 00 00 00 98"));
        eq("wrong family stays silent", 0, count(CarCodec.F_FD, "2E 24 02 00 01 D8 2E 21 02 0E 00 CE"));

        // built-in profiles
        CarCodec.Profile p41 = CarCodec.builtIn("box41"), p24 = CarCodec.builtIn("box24"), p01 = CarCodec.builtIn("box01"), p12 = CarCodec.builtIn("box12");
        CarCodec.Values v = run(p41, "2E 41 02 01 02 B9");
        eq("41 front right open", 1f, v.get(CarCodec.DOOR_FR));
        eq("41 front left shut", 0f, v.get(CarCodec.DOOR_FL));
        eq("41 fuel not seen", true, Float.isNaN(v.get(CarCodec.FUEL_L)));
        // rpm 800, speed 52.00, 14.10 V, 19.0 C, odometer, 37 litres
        v = run(p41, "2E 41 0D 02 03 20 14 50 05 82 00 BE 01 E2 40 25 9B");
        eq("41 volts", "14.1", String.format(java.util.Locale.US, "%.1f", v.get(CarCodec.VOLT)));
        eq("41 outside", 19f, v.get(CarCodec.OUTSIDE));
        eq("41 fuel litres", 37f, v.get(CarCodec.FUEL_L));
        eq("24 front left", 1f, run(p24, "2E 24 01 40 9A").get(CarCodec.DOOR_FL));
        eq("12 front left", 1f, run(p12, "5A A5 07 12 00 00 80 00 00 00 00 98").get(CarCodec.DOOR_FL));
        v = run(p01, "2E 01 0D 2F 02 8D 06 0D 00 3C 00 50 E5 40 03 FF 6D");
        eq("01 outside below zero", -27f, v.get(CarCodec.OUTSIDE));
        eq("01 front left", 1f, v.get(CarCodec.DOOR_FL));

        // which profile fits what was heard
        CarCodec.Heard h = new CarCodec.Heard();
        h.add(0x24, hex("03"), 1); h.add(0x41, hex("01 00"), 2);
        eq("41 wins when both ids are there", "box41", CarCodec.match(CarCodec.F_2E, h).key);
        h = new CarCodec.Heard(); h.add(0x24, hex("00"), 1);
        eq("24 alone", "box24", CarCodec.match(CarCodec.F_2E, h).key);
        h = new CarCodec.Heard(); h.add(0x77, hex("00"), 1);
        eq("unknown box", null, CarCodec.match(CarCodec.F_2E, h));

        // a profile from a file
        CarCodec.Profile f = CarCodec.parse("mine", "name = My box\nframe = 2E\nbaud = 9600\n# note\ndoor_rl = 30 byte 1 mask 04\nfuel = 31 byte 0 len 2 scale 0.1\noutside = 32 byte 0 signed\nboot = 33 sub 02 byte 1 mask 0F is 03\n");
        eq("file name", "My box", f.name); eq("file baud", 9600, f.baud); eq("file signals", 4, f.signals.size());
        CarCodec.Values w = new CarCodec.Values();
        f.apply(0x30, hex("00 04"), 2, w, 1); f.apply(0x31, hex("02 58"), 2, w, 1); f.apply(0x32, hex("FB"), 1, w, 1); f.apply(0x33, hex("02 13"), 2, w, 1);
        eq("file door", 1f, w.get(CarCodec.DOOR_RL)); eq("file fuel", 60f, w.get(CarCodec.FUEL)); eq("file signed", -5f, w.get(CarCodec.OUTSIDE)); eq("file is", 1f, w.get(CarCodec.BOOT));
        f.apply(0x31, hex("02"), 1, w, 1);          // too short: keeps the old value, doesn't crash
        eq("short frame", 60f, w.get(CarCodec.FUEL));
        eq("round trip", f.text(), CarCodec.parse("mine", f.text()).text());
        String err = null;
        try { CarCodec.parse("x", "frame = 2E\ndoor_fl = zz byte 1"); } catch (IllegalArgumentException e) { err = e.getMessage(); }
        eq("bad line is named", true, err != null && err.contains("line 2"));

        // teaching: byte 0 is a counter, byte 1 bit 1 is the door
        CarCodec.Teacher t = new CarCodec.Teacher();
        for (int i = 0; i < 40; i++) t.hear(0x50, new byte[]{(byte) i, 0x10}, 2);
        t.opened();
        for (int i = 40; i < 60; i++) t.hear(0x50, new byte[]{(byte) i, 0x12}, 2);
        t.shut();
        for (int i = 60; i < 80; i++) t.hear(0x50, new byte[]{(byte) i, 0x10}, 2);
        List<CarCodec.Signal> found = t.result(CarCodec.DOOR_FR);
        eq("teach finds one bit", 1, found.size());
        eq("teach finds the right bit", "door_fr = 50 byte 1 mask 02", found.get(0).text());

        t = new CarCodec.Teacher();                  // a box that only speaks when something changes
        t.opened(); t.hear(0x60, hex("00 08"), 2); t.shut(); t.hear(0x60, hex("00 00"), 2);
        eq("teach a quiet box", "boot = 60 byte 1 mask 08", t.result(CarCodec.BOOT).get(0).text());

        // OBD plug
        eq("obd rpm", 1726f, CarCodec.obd(0x0C, "410C1AF8"));
        eq("obd fuel", 50.2f, Math.round(CarCodec.obd(0x2F, "412F80") * 10) / 10f);
        eq("obd outside", 19f, CarCodec.obd(0x46, "41 46 3B"));
        eq("obd volts", 14.1f, CarCodec.obd(0x42, "41423714"));
        eq("obd no data", true, Float.isNaN(CarCodec.obd(0x2F, "NO DATA")));
        eq("obd second unit answers", 40f, CarCodec.obd(0x05, "SEARCHING...\r7F0112\r410550"));
        eq("obd volts text", 12.6f, CarCodec.volts("12.6V"));
        eq("pids", true, CarCodec.supported("4100BE3EB813", 0x0C));
        eq("pids", false, CarCodec.supported("4100BE3EB813", 0x02));
        eq("vin", "KMHCT4AE5EU123456", CarCodec.vin("014\r0:4902014B4D48\r1:43543441453545\r2:55313233343536"));
        eq("vin older style", "4T1BE46K08U123456", CarCodec.vin("49020100000034\r49020254314245\r4902033436 4B30\r49020438553132\r49020533343536"));
        eq("vin none", null, CarCodec.vin("NO DATA"));
        eq("make", "hyundai", CarCodec.make("KMHCT4AE5EU123456"));
        eq("make", "toyota", CarCodec.make("6T1BE42K08X123456"));
        eq("make unknown", null, CarCodec.make("WVWZZZ1KZ8W123456"));

        // frames overheard on the plug
        CarCodec.Values c = new CarCodec.Values();
        CarCodec.Profile ty = CarCodec.car("toyota"), hy = CarCodec.car("hyundai");
        eq("line", true, CarCodec.canLine("62010000000B0200040", ty, c, 5) );
        eq("driver door", 1f, c.get(CarCodec.DOOR_DRIVER));
        c = new CarCodec.Values();
        CarCodec.canLine("541 00 01 00 00 08 00 00 00", hy, c, 5);
        eq("hyundai driver", 1f, c.get(CarCodec.DOOR_DRIVER)); eq("hyundai passenger", 1f, c.get(CarCodec.DOOR_PASS)); eq("hyundai boot", 0f, c.get(CarCodec.BOOT));
        eq("noise line", false, CarCodec.canLine("BUFFER FULL", hy, c, 5));
        eq("car from its traffic", "toyota", CarCodec.makeFromIds(new int[]{0x025, 0x0B4, 0x2C4, 0x610, 0x620}));
        eq("car from its traffic", "hyundai", CarCodec.makeFromIds(new int[]{0x316, 0x329, 0x541, 0x4F0}));
        eq("too little to tell", null, CarCodec.makeFromIds(new int[]{0x620}));

        // values go stale
        CarCodec.Values s = new CarCodec.Values(); s.set(CarCodec.FUEL, 50, 1000);
        eq("fresh", false, s.expire(5000, 15000)); eq("stale", true, s.expire(20000, 15000)); eq("gone", true, Float.isNaN(s.get(CarCodec.FUEL)));
        System.out.println("CarCodec: " + n + " checks passed");
    }
}
