package xyz.ox1de.cardash;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

/** Checks backups and the colour themes. CI runs it from the repository's top folder. */
public final class BackupCheck {
    static int ok, bad;

    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) ok++;
        else { bad++; System.out.println("FAILED " + what + ": " + got + ", wanted " + want); }
    }

    static byte[] out(Backup b) throws IOException { ByteArrayOutputStream o = new ByteArrayOutputStream(); b.write(o); return o.toByteArray(); }

    static String refused(byte[] f, int app) { try { Backup.read(new ByteArrayInputStream(f), app); return "taken"; } catch (IOException e) { return e.getMessage(); } }

    static byte[] zip(String... nameAndText) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(o)) {
            for (int i = 0; i < nameAndText.length; i += 2) { z.putNextEntry(new java.util.zip.ZipEntry(nameAndText[i])); z.write(nameAndText[i + 1].getBytes(StandardCharsets.UTF_8)); }
        }
        return o.toByteArray();
    }

    public static void main(String[] a) throws IOException {
        // every setting in the source must be either saved, with the right kind, or left out on purpose
        Map<String, Character> kinds = Backup.kinds();
        Set<String> left = new HashSet<>(Arrays.asList(Backup.LEFT.split(" "))), seen = new TreeSet<>();
        Pattern p = Pattern.compile("(?:get|put)(Int|Long|Float|Boolean|String|StringSet)\\(\"(\\w+)\"( \\+)?"), t = Pattern.compile("toggle\\([^;]*?\"(\\w+)\", (?:true|false),");
        try (DirectoryStream<Path> d = Files.newDirectoryStream(Paths.get("app/src/main/java/xyz/ox1de/cardash"), "*.java")) {
            for (Path f : d) {
                String n = f.getFileName().toString();
                String s = new String(Files.readAllBytes(f), StandardCharsets.UTF_8);
                for (Matcher m = p.matcher(s); m.find(); ) {
                    if (!s.substring(Math.max(0, m.start() - 60), m.start()).matches("(?s).*(sp|edit\\(\\)|ed|e|\"cardash\", (0|MODE_PRIVATE)\\))[^;]*\\.")) continue;
                    String k = m.group(2) + (m.group(3) == null ? "" : "0");
                    if (left.contains(k)) continue;
                    seen.add(k);
                    is("kind of " + k + " in " + n, kinds.get(k), m.group(1).equals("StringSet") ? 'N' : m.group(1).charAt(0));
                }
                for (Matcher m = t.matcher(s); m.find(); ) { seen.add(m.group(1)); is("kind of " + m.group(1), kinds.get(m.group(1)), 'B'); }
            }
        }
        is("settings found in the source", seen.size() > 70, true);
        for (String k : left) is(k + " is not also saved", kinds.containsKey(k), false);

        Map<String, Object> all = new HashMap<>();
        all.put("theme", 2); all.put("greetName", "A = b\\n\nç, 日本\r"); all.put("mph", true); all.put("tyreFront", 220.5f);
        all.put("boostBlocked", new HashSet<>(Arrays.asList("x.y", "z"))); all.put("camPass", "secret"); all.put("parked", "-31.9,115.8"); all.put("lat", -31.9f);
        all.put("island", "not a yes or no");
        Backup b = new Backup();
        b.version = 4110099;
        b.made = 1234567890123L;
        b.take(all);
        b.files.put("badge.png", new byte[]{1, 2, 3});
        b.files.put("trips/state.txt", Backup.odometer("total=5\nodo=120000.0\nodoAt=3\nlat=-31.9\nlon=115.8\ntrip=1,2\n").getBytes(StandardCharsets.UTF_8));
        byte[] f = out(b);
        Backup r = Backup.read(new ByteArrayInputStream(f), 4110099);
        is("everything comes back", r.values, b.values);
        is("and only that", r.values.keySet(), "[boostBlocked, greetName, mph, theme, tyreFront]");
        is("the date", r.made, b.made);
        is("the badge", Arrays.toString(r.files.get("badge.png")), "[1, 2, 3]");
        is("the odometer without the place", new String(r.files.get("trips/state.txt"), StandardCharsets.UTF_8), "total=5\nodo=120000.0\nodoAt=3\n");
        is("the file has no password or place", new String(f, StandardCharsets.ISO_8859_1).contains("secret"), false);
        is("a newer app may read it", refused(f, 5000099), "taken");
        is("an older app may not", refused(f, 4100099), "This backup was made by a newer CarDash. Update this one first");
        is("a picture is not a backup", refused(new byte[]{(byte) 0xFF, (byte) 0xD8, 1, 2, 3}, 9999999), "This is not a CarDash backup");
        is("an empty file", refused(new byte[0], 9999999), "This is not a CarDash backup");
        is("another zip", refused(zip("a.txt", "hello"), 9999999), "This is not a CarDash backup");
        is("half a file", refused(Arrays.copyOf(f, 90), 9999999).startsWith("This "), true);
        Backup odd = Backup.read(new ByteArrayInputStream(zip("../../evil", "x", "settings.txt", "cardash 1 4000099 5\ntheme=lots\nmph=true\ncamPass=x\nwho=1\n=\nnonsense\nboard=1\n")), 9999999);
        is("odd lines are passed over", odd.values, "{board=1, mph=true}");
        is("and files it doesn't know", odd.files.size(), 0);

        // the colour themes: as readable as the first one, day and night
        int[][] on = {{0xFF111A2C, 0xFF1D2840, 0xFF2A3754}, {0xFFDCE6F0, 0xFFFFFFFF, 0xFFEAF0F6}}, words = {{0xFFF2F5FA, 0xFFAAB5C9}, {0xFF121A2A, 0xFF4D5A70}}, accent = {{0xFF8CC8FF}, {0xFF1763C7}}, warn = {{0xFFFF6B70, 0xFFFFB454}, {0xFFC4262E, 0xFF9A5200}};
        for (int th = 0; th < Palette.NAMES.length; th++) for (int l = 0; l < 2; l++) {
            double least = 99;
            for (int g : on[l]) {
                int gr = Palette.ground(th, g);
                for (int w : words[l]) least = Math.min(least, Palette.contrast(gr, Palette.ground(th, w)));
                least = Math.min(least, Palette.contrast(gr, Palette.accent(th, accent[l][0])));
                for (int w : warn[l]) least = Math.min(least, Palette.contrast(gr, w));
            }
            is(Palette.NAMES[th] + (l == 0 ? " by night" : " by day") + " is readable (" + Math.round(least * 100) / 100.0 + ")", least >= 4.2, true);
        }
        is("a white picture is dimmed for the night", Palette.contrast(Palette.mix(-1, 0xFF111A2C, Palette.fade(-1, 0xFF111A2C, 0xFFAAB5C9)), 0xFFAAB5C9) >= 3.4, true);
        is("a dark one is left alone", Palette.fade(0xFF101010, 0xFF111A2C, 0xFFAAB5C9), 0f);
        System.out.println(ok + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
