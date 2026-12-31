package xyz.ox1de.cardash;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * One file with everything the owner set up: a zip holding the settings as plain text, the badge, the wallpaper and
 * the trip and fuel lists. Only names and kinds listed here are written or accepted, so a damaged or made-up file
 * can't put anything else into the app. No Android in here: tools/BackupCheck.java runs it.
 */
final class Backup {

    static final int FORMAT = 1;
    static final String END = ".cardash", LIST = "settings.txt";

    /** What is saved: name, then its kind (I number, L long, F fraction, B on or off, S words, N names). */
    static final String KEYS = "alert:I appHide:N appSort:I autoPlay:B badgeChrome:B badgeImgVer:I badgeMode:I badgeText:S bars:I board:I boards:S boostAuto:B "
            + "boostAutoBlock:B boostBlocked:N boostDock:B boostMode:I camAaGuard:B camBoth:B camBothTold:B camIntro:B camModel:S camSmooth:B bigTurn:B camKey:I camSsid:S camTapCar:B "
            + "carBaud:I carCard:B cardWide:I carTap:I carColor:I carFrame:I carMake:S carOwn:S carPort:S carProfile:S carSetSpeed:B carSrc:I carStyle:I carSwap:B "
            + "carView:I colours:I currency:S dock0:S dock1:S dock2:S dock3:S dock4:S dock5:S dockInit:B driverRight:B fahrenheit:B first:B glass:B greetName:S greetOn:B guide:S guides:B "
            + "immersive:B island:B islandMotion:I islandNotes:B islandReal:B keysEverywhere:B layout:I limitBeep:B limitOver:I limits:B linkApp:S linkBack:B linkName:I "
            + "motion:I mph:B obdAddr:S park:B plate:S player:S rearApp:S rearMode:I roadMove:B routes:B routines:S saverCar:B saverCat:B "
            + "showDate:B showStatus:B side:I saverFacts:B saverMin:I saverMoveOff:B saverStyle:I sportBest:F sportBest60:F sportRed:I theme:I trips:B tyreFront:F tyreRear:F tyreSpots:S tyreUnit:I tyres:B "
            + "updAction:I updBeta:B updCheck:B voiceKey:B wall:I wallDrive:B weather:B weatherRoad:B wheelKeys:S";

    /** What stays behind: passwords, where the car is, and things only true of this unit right now. */
    static final String LEFT = "camPass camUid camSsidSeen camLog boostRoot boostAutoBlocked diagAsked diagBoot diagOn lastAt lastFreed lastSession "
            + "lastVer lat lon linkLast linkFront obdProto mru offAt parked rearCamId rtBoot rtGap rtMoved updLast updMode updToldTag wasHome weatherAt weatherLast widgetId widgetPending";

    /** The files that go along: name in the backup, and the most it may weigh. */
    static final String[] FILES = {"badge.png", "wall.jpg", "trips/trips.csv", "trips/fuel.csv", "trips/service.csv", "trips/state.txt"};
    private static final int MOST = 8 << 20;

    int version;
    long made;
    final Map<String, Object> values = new TreeMap<>();
    final Map<String, byte[]> files = new LinkedHashMap<>();

    static Map<String, Character> kinds() {
        Map<String, Character> m = new LinkedHashMap<>();
        for (String s : KEYS.split(" ")) m.put(s.substring(0, s.indexOf(':')), s.charAt(s.length() - 1));
        return m;
    }

    /** Takes what belongs in a backup out of all the settings. */
    void take(Map<String, ?> all) {
        for (Map.Entry<String, Character> k : kinds().entrySet()) {
            Object v = all.get(k.getKey());
            if (v != null && kind(v) == k.getValue()) values.put(k.getKey(), v);
        }
    }

    /** The odometer goes along; where the last trip ended does not. */
    static String odometer(String state) {
        StringBuilder b = new StringBuilder();
        for (String s : state.split("\n")) if (s.startsWith("total=") || s.startsWith("odo=") || s.startsWith("odoAt=")) b.append(s).append('\n');
        return b.toString();
    }

    private static char kind(Object v) {
        return v instanceof Integer ? 'I' : v instanceof Long ? 'L' : v instanceof Float ? 'F' : v instanceof Boolean ? 'B' : v instanceof String ? 'S' : v instanceof Set ? 'N' : '?';
    }

    void write(OutputStream out) throws IOException {
        StringBuilder b = new StringBuilder("cardash " + FORMAT + " " + version + " " + made + "\n");
        for (Map.Entry<String, Object> e : values.entrySet()) {
            String v;
            if (e.getValue() instanceof Set) {
                StringBuilder n = new StringBuilder();
                for (Object o : (Set<?>) e.getValue()) n.append(o).append('\n');
                v = n.toString();
            } else v = e.getValue().toString();
            b.append(e.getKey()).append('=').append(esc(v)).append('\n');
        }
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            z.putNextEntry(new ZipEntry(LIST));
            z.write(b.toString().getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
            for (String f : FILES) if (files.get(f) != null) {
                z.putNextEntry(new ZipEntry(f));
                z.write(files.get(f));
                z.closeEntry();
            }
        }
    }

    /** @param app this app's version number; throws with words the owner can read */
    static Backup read(InputStream in, int app) throws IOException {
        Backup b = new Backup();
        String list = null;
        try (ZipInputStream z = new ZipInputStream(in)) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                String n = e.getName();
                if (n.equals(LIST)) list = new String(all(z), StandardCharsets.UTF_8);
                else for (String f : FILES) if (f.equals(n)) b.files.put(f, all(z));
            }
        } catch (IllegalArgumentException | java.util.zip.ZipException | java.io.EOFException e) { throw new IOException("This file is damaged"); }
        String[] lines = list == null ? new String[0] : list.split("\n");
        String[] h = lines.length == 0 ? new String[0] : lines[0].split(" ");
        if (h.length != 4 || !h[0].equals("cardash")) throw new IOException("This is not a CarDash backup");
        try {
            if (Integer.parseInt(h[1]) > FORMAT || Integer.parseInt(h[2]) > app) throw new IOException("This backup was made by a newer CarDash. Update this one first");
            b.version = Integer.parseInt(h[2]);
            b.made = Long.parseLong(h[3]);
        } catch (NumberFormatException e) { throw new IOException("This file is damaged"); }
        Map<String, Character> kinds = kinds();
        for (int i = 1; i < lines.length; i++) {
            int eq = lines[i].indexOf('=');
            Character k = eq < 1 ? null : kinds.get(lines[i].substring(0, eq));
            if (k == null) continue;
            String v = unesc(lines[i].substring(eq + 1));
            try {
                Object o;
                switch (k) {
                    case 'I': o = Integer.parseInt(v); break;
                    case 'L': o = Long.parseLong(v); break;
                    case 'F': o = Float.parseFloat(v); break;
                    case 'B': o = v.equals("true"); break;
                    case 'N':
                        Set<String> s = new HashSet<>();
                        for (String x : v.split("\n")) if (!x.isEmpty()) s.add(x);
                        o = s;
                        break;
                    default: o = v;
                }
                b.values.put(lines[i].substring(0, eq), o);
            } catch (NumberFormatException ignored) { }     // that one setting stays as the app has it from new
        }
        return b;
    }

    private static byte[] all(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        for (int n; (n = in.read(b)) > 0; ) {
            o.write(b, 0, n);
            if (o.size() > MOST) throw new IOException("This is not a CarDash backup");
        }
        return o.toByteArray();
    }

    private static String esc(String s) { return s.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r"); }

    private static String unesc(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) { c = s.charAt(++i); c = c == 'n' ? '\n' : c == 'r' ? '\r' : c; }
            b.append(c);
        }
        return b.toString();
    }
}
