package xyz.ox1de.cardash;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The car's own fault codes in plain words, and a watch on heat and battery. Plain Java, no Android:
 * tools/HealthCheck.java runs it as is. Reading only: CarDash never clears codes, because that also wipes
 * what a mechanic needs to see.
 */
final class Health {

    /** What the car said when it was last asked. */
    static final class Report {
        boolean lamp;                                    // the engine light
        final List<String> stored = new ArrayList<>(), pending = new ArrayList<>();
        boolean clean() { return !lamp && stored.isEmpty() && pending.isEmpty(); }
    }

    // ------------------------------------------------------------------ reading the plug's answers

    private static String[] lines(String s) {
        return s == null ? new String[0] : s.toUpperCase(Locale.US).replace(" ", "").replace(">", "").replace("\0", "").split("[\r\n]+");
    }

    private static boolean hex(String s) {
        for (int i = 0; i < s.length(); i++) if (Character.digit(s.charAt(i), 16) < 0) return false;
        return !s.isEmpty();
    }

    /** Reply to 0101 without headers. {lamp 0/1, number of stored faults} over all units that answered; null = no answer. */
    static int[] status(String reply) {
        int[] r = null;
        for (String l : lines(reply)) {
            if (!l.startsWith("4101") || l.length() < 6 || !hex(l)) continue;
            int a = Integer.parseInt(l.substring(4, 6), 16);
            if (r == null) r = new int[2];
            r[0] |= a >> 7;
            r[1] += a & 0x7F;
        }
        return r;
    }

    /**
     * Codes from a reply to 03 (stored) or 07 (pending).
     * @param can the reply came over CAN and was asked for with headers on: several units may answer, each
     *            in several numbered pieces. Older cars answer in lines of three codes, without headers.
     */
    static List<String> codes(String reply, int mode, boolean can) {
        List<String> out = new ArrayList<>();
        String want = String.format(Locale.US, "%02X", mode + 0x40);
        if (!can) {
            for (String l : lines(reply)) if (l.startsWith(want) && hex(l)) add(out, l.substring(2), 3);
            return out;
        }
        Map<String, StringBuilder> parts = new LinkedHashMap<>();
        for (String l : lines(reply)) {
            if (!hex(l)) continue;
            int h = l.startsWith("7") ? 3 : 8;                          // 7E8…, or 18DAF110… on cars with long addresses
            if (l.length() < h + 4) continue;
            String who = l.substring(0, h), d = l.substring(h);
            int kind = Character.digit(d.charAt(0), 16);
            if (kind == 0) {
                int n = Character.digit(d.charAt(1), 16);
                parts.put(who, new StringBuilder(d.substring(2, Math.min(d.length(), 2 + n * 2))));
            } else if (kind == 1) {
                parts.put(who, new StringBuilder(d.substring(4)));
            } else if (kind == 2 && parts.containsKey(who)) {
                parts.get(who).append(d.substring(2));
            }
        }
        for (StringBuilder b : parts.values()) {
            if (b.length() < 4 || !b.substring(0, 2).equals(want)) continue;
            add(out, b.substring(4), Integer.parseInt(b.substring(2, 4), 16));
        }
        return out;
    }

    private static void add(List<String> out, String d, int most) {
        for (int i = 0; i < most && i * 4 + 4 <= d.length(); i++) {
            String c = code(Integer.parseInt(d.substring(i * 4, i * 4 + 4), 16));
            if (c != null && !out.contains(c)) out.add(c);
        }
    }

    static String code(int v) {
        return v == 0 ? null : "PCBU".charAt(v >> 14 & 3) + String.format(Locale.US, "%d%03X", v >> 12 & 3, v & 0xFFF);
    }

    // ------------------------------------------------------------------ what a code means

    static final int NOW = 2, SOON = 1, LATER = 0;
    static final String[] HOW_SOON = {"Not urgent. Mention it at the next service.", "Have it looked at soon.", "Don't put this off: driving on can do damage or leave you stranded."};

    // code, how soon, meaning. The standard codes seen most; the maker's own ones differ from car to car.
    private static final String[] TABLE = {
            "P0010 1 Valve timing control, bank 1: electrical fault", "P0011 1 Valve timing too far forward, bank 1. Often old or low oil",
            "P0012 1 Valve timing too far back, bank 1. Often old or low oil", "P0014 1 Exhaust valve timing too far forward, bank 1",
            "P0016 2 Crankshaft and camshaft are out of step. May be a stretched timing chain", "P0021 1 Valve timing too far forward, bank 2. Often old or low oil",
            "P0030 1 Oxygen sensor heater before the catalyst: electrical fault", "P0031 1 Oxygen sensor heater before the catalyst: weak signal",
            "P0036 0 Oxygen sensor heater after the catalyst: electrical fault", "P0037 0 Oxygen sensor heater after the catalyst: weak signal",
            "P0068 1 Air flow and throttle don't agree. May be an air leak", "P0100 1 Air flow sensor: electrical fault", "P0101 1 Air flow sensor reads wrong. May be dirty, or an air leak",
            "P0102 1 Air flow sensor: signal too low", "P0103 1 Air flow sensor: signal too high", "P0106 1 Intake pressure sensor reads wrong", "P0107 1 Intake pressure sensor: signal too low",
            "P0108 1 Intake pressure sensor: signal too high", "P0111 0 Intake air temperature sensor reads wrong", "P0112 0 Intake air temperature sensor: signal too low", "P0113 0 Intake air temperature sensor: signal too high. May be unplugged",
            "P0115 1 Coolant temperature sensor: electrical fault", "P0116 1 Coolant temperature sensor reads wrong", "P0117 1 Coolant temperature sensor: signal too low", "P0118 1 Coolant temperature sensor: signal too high. May be unplugged",
            "P0120 2 Throttle position sensor: electrical fault", "P0121 1 Throttle position sensor reads wrong", "P0122 2 Throttle position sensor: signal too low", "P0123 2 Throttle position sensor: signal too high",
            "P0125 1 Engine takes too long to warm up. Often the thermostat", "P0128 1 Engine stays too cool. Often the thermostat", "P0130 1 Oxygen sensor before the catalyst, bank 1: fault", "P0131 1 Oxygen sensor before the catalyst, bank 1: signal too low",
            "P0132 1 Oxygen sensor before the catalyst, bank 1: signal too high", "P0133 1 Oxygen sensor before the catalyst, bank 1: slow", "P0134 1 Oxygen sensor before the catalyst, bank 1: silent", "P0135 1 Oxygen sensor heater before the catalyst, bank 1",
            "P0136 0 Oxygen sensor after the catalyst, bank 1: fault", "P0137 0 Oxygen sensor after the catalyst, bank 1: signal too low", "P0138 0 Oxygen sensor after the catalyst, bank 1: signal too high", "P0140 0 Oxygen sensor after the catalyst, bank 1: silent",
            "P0141 0 Oxygen sensor heater after the catalyst, bank 1", "P0171 1 Too much air or too little fuel, bank 1. Often an air leak or a dirty air flow sensor", "P0172 1 Too much fuel, bank 1", "P0174 1 Too much air or too little fuel, bank 2", "P0175 1 Too much fuel, bank 2",
            "P0191 1 Fuel pressure sensor reads wrong", "P0201 2 Fuel injector 1: electrical fault", "P0202 2 Fuel injector 2: electrical fault", "P0203 2 Fuel injector 3: electrical fault", "P0204 2 Fuel injector 4: electrical fault",
            "P0217 2 Engine too hot", "P0220 2 Second throttle sensor: electrical fault", "P0230 2 Fuel pump: electrical fault",
            "P0300 2 Several cylinders misfiring", "P0301 2 Cylinder 1 misfiring", "P0302 2 Cylinder 2 misfiring", "P0303 2 Cylinder 3 misfiring", "P0304 2 Cylinder 4 misfiring", "P0305 2 Cylinder 5 misfiring", "P0306 2 Cylinder 6 misfiring", "P0307 2 Cylinder 7 misfiring", "P0308 2 Cylinder 8 misfiring",
            "P0325 1 Knock sensor: electrical fault", "P0327 1 Knock sensor: signal too low", "P0328 1 Knock sensor: signal too high", "P0335 2 Crankshaft sensor: fault. The engine may stop or not start", "P0336 2 Crankshaft sensor reads wrong", "P0340 2 Camshaft sensor: fault. The engine may not start", "P0341 1 Camshaft sensor reads wrong",
            "P0351 2 Ignition coil 1: electrical fault", "P0352 2 Ignition coil 2: electrical fault", "P0353 2 Ignition coil 3: electrical fault", "P0354 2 Ignition coil 4: electrical fault",
            "P0401 0 Exhaust gas recirculation: too little flow", "P0402 0 Exhaust gas recirculation: too much flow", "P0403 0 Exhaust gas recirculation: electrical fault", "P0420 1 Catalyst works poorly, bank 1", "P0421 1 Catalyst warms up poorly, bank 1", "P0430 1 Catalyst works poorly, bank 2",
            "P0440 0 Fuel vapour system: fault. Check that the fuel cap is tight", "P0441 0 Fuel vapour system: wrong flow", "P0442 0 Fuel vapour system: small leak. Check that the fuel cap is tight", "P0443 0 Fuel vapour valve: electrical fault", "P0446 0 Fuel vapour system: vent fault", "P0452 0 Fuel vapour pressure sensor: signal too low", "P0453 0 Fuel vapour pressure sensor: signal too high",
            "P0455 0 Fuel vapour system: large leak. Check that the fuel cap is on and tight", "P0456 0 Fuel vapour system: tiny leak. Check that the fuel cap is tight", "P0457 0 Fuel cap loose or missing", "P0460 0 Fuel gauge sensor: fault", "P0461 0 Fuel gauge sensor reads wrong", "P0463 0 Fuel gauge sensor: signal too high",
            "P0480 2 Cooling fan 1: electrical fault. The engine can overheat in traffic", "P0481 1 Cooling fan 2: electrical fault", "P0500 1 Vehicle speed sensor: fault", "P0501 1 Vehicle speed sensor reads wrong", "P0504 1 Brake light switch: signals don't agree", "P0505 1 Idle speed control: fault", "P0506 1 Idle too slow", "P0507 1 Idle too fast. May be an air leak",
            "P0520 2 Oil pressure sensor: fault. Check the oil level now", "P0521 2 Oil pressure reads wrong. Check the oil level now", "P0522 2 Oil pressure signal too low. Check the oil level now", "P0524 2 Oil pressure too low. Stop the engine and check the oil",
            "P0560 1 Car's voltage is wrong", "P0562 1 Car's voltage is too low. Battery or alternator", "P0563 1 Car's voltage is too high. Often the alternator", "P0571 0 Brake switch for cruise control: fault",
            "P0601 1 Engine computer: memory fault", "P0605 1 Engine computer: internal fault", "P0606 1 Engine computer: internal fault", "P0620 1 Alternator control: fault", "P0622 1 Alternator control: electrical fault", "P0638 2 Throttle doesn't move as asked",
            "P0700 1 The gearbox has stored a fault of its own", "P0705 1 Gear selector sensor: fault", "P0711 1 Gearbox oil temperature sensor reads wrong", "P0715 1 Gearbox input speed sensor: fault", "P0720 1 Gearbox output speed sensor: fault", "P0725 1 Engine speed signal to the gearbox: fault",
            "P0730 2 Gearbox slips or picks the wrong gear", "P0741 1 Torque converter clutch slips", "P0750 1 Gearbox shift valve A: fault", "P0755 1 Gearbox shift valve B: fault",
            "P2096 1 Mixture after the catalyst too lean, bank 1", "P2097 1 Mixture after the catalyst too rich, bank 1", "P2101 2 Throttle motor: fault", "P2111 2 Throttle stuck open", "P2112 2 Throttle stuck closed", "P2119 2 Throttle doesn't close as it should", "P2135 2 Throttle sensors don't agree. The car may limit its power", "P2138 2 Accelerator pedal sensors don't agree. The car may limit its power",
            "P2187 1 Too little fuel at idle, bank 1. Often an air leak", "P2195 1 Oxygen sensor stuck lean, bank 1", "P2196 1 Oxygen sensor stuck rich, bank 1",
            "U0001 1 Fault on the car's data wire", "U0073 1 Data wire switched off by a fault", "U0100 2 Lost contact with the engine computer", "U0101 1 Lost contact with the gearbox computer", "U0121 1 Lost contact with the anti-lock brakes", "U0140 1 Lost contact with the body computer", "U0155 1 Lost contact with the instrument panel",
    };

    private static String row(String code) { for (String s : TABLE) if (s.startsWith(code)) return s; return null; }

    /** The maker's own code: it means something else on every make. */
    static boolean makers(String c) { return c.charAt(1) == '1' || (c.charAt(1) == '3' && c.charAt(0) == 'P' && c.charAt(2) < '4') || (c.charAt(0) != 'P' && c.charAt(1) == '2'); }

    static String meaning(String c) {
        String s = row(c);
        if (s != null) return s.substring(8);
        String part;
        switch (c.charAt(0)) {
            case 'B': part = "Body: airbags, doors, lights or comfort"; break;
            case 'C': part = "Chassis: brakes, steering or suspension"; break;
            case 'U': part = "The car's computers can't reach each other"; break;
            default:
                switch (c.charAt(2)) {
                    case '0': case '1': case '2': part = c.charAt(1) == '0' || c.charAt(1) == '2' ? "Fuel or air supply" : "Engine"; break;
                    case '3': part = "Ignition or misfire"; break;
                    case '4': part = "Exhaust or fuel vapour system"; break;
                    case '5': part = "Speed or idle control, or a switch"; break;
                    case '6': part = "Engine computer or its outputs"; break;
                    case '7': case '8': case '9': part = "Gearbox"; break;
                    default: part = "Engine or drive"; break;
                }
        }
        return part + (makers(c) ? ". This is the maker's own code: look it up for your make" : "");
    }

    static int urgency(String c) {
        String s = row(c);
        return s != null ? s.charAt(6) - '0' : c.charAt(0) == 'C' ? NOW : SOON;
    }

    // ------------------------------------------------------------------ heat and battery

    static final int FINE = 0, HOT = 1, NOT_CHARGING = 2, WEAK = 3, TOO_HIGH = 4;
    static final String[] TITLE = {null, "Engine too hot", "Battery isn't charging", "Car battery is low", "Battery voltage too high"};
    static final String[] HINT = {null, "Stop when it's safe and switch the engine off. Let it cool before you open anything.",
            "Switch off what you don't need. The car can stop once the battery is empty.", "Start the engine soon, or switch this unit off.",
            "Have the alternator checked soon. It can damage the car's electronics."};

    /** Speaks up only when a reading has been wrong for a while: one odd number is not a warning. */
    static final class Watch {
        private final long[] since = new long[5];        // when each trouble started, 0 = not there
        private static final long[] HOLD = {0, 12_000, 60_000, 60_000, 30_000};
        int now = FINE;
        long again;                                      // look again after this many ms, 0 = no need

        /** Unknown readings are NaN. @return the most urgent trouble */
        int look(long t, float coolant, float rpm, float volts) {
            boolean runs = rpm > 500, car12 = volts > 6 && volts < 18;       // lorries run on 24 V: left alone
            mark(HOT, t, coolant >= (now == HOT ? 107 : 113) && coolant < 200);
            mark(NOT_CHARGING, t, car12 && runs && volts < (now == NOT_CHARGING ? 12.9f : 12.4f));
            mark(WEAK, t, car12 && !runs && volts < (now == WEAK ? 12.2f : 11.8f));
            mark(TOO_HIGH, t, car12 && volts > (now == TOO_HIGH ? 14.9f : 15.3f));
            now = FINE;
            again = 0;
            for (int i = 1; i < since.length; i++) {
                if (since[i] == 0) continue;
                long left = since[i] + HOLD[i] - t;
                if (left <= 0) { if (now == FINE) now = i; }
                else if (again == 0 || left < again) again = left;
            }
            return now;
        }

        private void mark(int i, long t, boolean wrong) { if (!wrong) since[i] = 0; else if (since[i] == 0) since[i] = Math.max(1, t); }
    }
}
