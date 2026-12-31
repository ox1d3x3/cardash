package xyz.ox1de.cardash;

import java.util.List;
import java.util.Locale;

/**
 * What a spoken sentence asks for. English only. Plain Java, no Android: tools/VoiceCheck.java runs it as
 * is. MainActivity listens (with the unit's own speech service, only after a tap) and does what comes out.
 */
final class Voice {

    static final int NOTHING = 0, PLAY = 1, PAUSE = 2, NEXT = 3, PREVIOUS = 4, PLAY_THIS = 5, LOUDER = 6, SOFTER = 7, VOLUME = 8, MUTE = 9,
            GO = 10, CALL = 11, OPEN = 12, HOME = 13, SAVER = 14, READ = 15, TIME = 16, SPEED = 17, FUEL = 18, DOORS = 19, FAULTS = 20, TRIP = 21,
            CAMERA = 22, SETTINGS = 23, APPS = 24, STOP = 25, LAYOUT = 26, WEATHER = 27, LIMIT = 28, TYRES = 29, LINK = 30, PARKED = 31, SPORT = 32, CAR3D = 33;

    static final class Order {
        final int what;
        final String arg;
        Order(int w, String a) { what = w; arg = a; }
        @Override public String toString() { return what + (arg == null ? "" : ":" + arg); }
    }

    private static String tidy(String s) {
        s = s.toLowerCase(Locale.US).replace('\u2019', '\'').replaceAll("[.,!?]+(\\s|$)", " ").replaceAll("\\s+", " ").trim();
        for (String was = ""; !was.equals(s); ) {
            was = s;
            s = s.replaceFirst("^(hey|ok|okay|hi|please|car ?dash|can you|could you|would you|i want to|i want you to|i'd like to|let's|now)\\s+", "").replaceFirst("\\s+(please|now|for me|thanks|thank you)$", "");
        }
        return s;
    }

    /** The first of the recogniser's guesses that makes sense. */
    static Order of(List<String> guesses) {
        for (String g : guesses) { Order o = of(g); if (o.what != NOTHING) return o; }
        return new Order(NOTHING, guesses.isEmpty() ? "" : guesses.get(0));
    }

    static Order of(String said) {
        String s = tidy(said);
        if (s.matches("(cancel|never ?mind|stop listening|forget it)")) return new Order(STOP, null);

        if (s.matches("(play|resume|continue|start)( (the |my |some )?(music|song|playback|radio))?")) return new Order(PLAY, null);
        if (s.matches("(pause|stop)( (the |my )?(music|song|playback|radio|it|playing))?")) return new Order(PAUSE, null);
        if (s.matches("(play |go to )?(the )?(next|skip)( (the |this )?(song|track|one))?") || s.equals("skip it")) return new Order(NEXT, null);
        if (s.matches("(play |go to )?(the )?(previous|last)( (song|track|one))?") || s.matches("(go )?back (a|one) (song|track)")) return new Order(PREVIOUS, null);

        if (s.matches("(un)?mute( (the )?(music|sound|volume))?")) return new Order(MUTE, null);
        if (s.matches("(turn|set|put) (the |it )?(volume |music |sound )?(up )?(to )?\\d+( percent| ?%)?") || s.matches("volume (to |at )?\\d+( percent| ?%)?"))
            return new Order(VOLUME, "" + Math.min(100, Integer.parseInt(s.replaceAll("\\D", ""))));
        if (s.matches("(turn |put )?(the |it )?(volume |music |sound )?up( a (bit|little))?") || s.matches("(turn |put )up (the )?(volume|music|sound)") || s.matches("(make it )?louder")) return new Order(LOUDER, null);
        if (s.matches("(turn |put )?(the |it )?(volume |music |sound )?down( a (bit|little))?") || s.matches("(turn |put )down (the )?(volume|music|sound)") || s.matches("(make it )?(softer|quieter)")) return new Order(SOFTER, null);

        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(?:use|switch to|change to|show me|show|open|go to)(?: the| my)? (.+?) (?:layout|dashboard)$").matcher(s);
        if (m.matches() && !m.group(1).matches("(me )?(the|my)|me")) return new Order(LAYOUT, m.group(1));

        String r;
        if (s.matches("(where is|where's|find|show me)( the| my)? (car|vehicle)|where (did i|have i|am i|i) (park|parked|leave|left)( (the|my) (car|vehicle))?|where('s| is) (the|my) (car|vehicle) parked")) return new Order(PARKED, null);
        if (s.matches("((go )?back to|open|show|show me|start|launch|return to|go to)? ?(android auto|(apple )?car ?play)")) return new Order(LINK, null);
        if ((r = rest(s, "(navigate|take me|drive|drive me|go|directions|give me directions|get directions|show me the way|route|find the way)( to)?")) != null
                && !s.startsWith("go home screen")) { if (!r.matches("(the )?(dashboard|home screen|car ?dash|settings|cameras?)")) return new Order(GO, r); s = "open " + r; }
        if ((r = rest(s, "(find|search for|where is|where's)( the| a)?( nearest| closest)?")) != null && !r.matches("(the |my )?car")) return new Order(GO, r);
        if ((r = rest(s, "(call|phone|ring|dial)")) != null) return new Order(CALL, r);
        if (s.matches("(make a (phone )?call|call|phone)")) return new Order(CALL, "");

        if (s.matches("(what's|what is|tell me) the time|what time is it|time")) return new Order(TIME, null);
        if (s.matches("(what's|what is) the (speed )?limit( here)?|how fast can i (go|drive)( here)?|speed limit")) return new Order(LIMIT, null);
        if (s.matches("(what's |what is |what are |how's |how is |how are |check |show me )?(the |my )?(tyres?|tires?)( pressures?)?")) return new Order(TYRES, null);
        if (s.matches("how fast am i (going|driving)|(what's|what is) my speed|speed")) return new Order(SPEED, null);
        if (s.matches(".*\\b(how much|enough) (fuel|petrol|gas|diesel)\\b.*|.*\\bfuel (level|left)\\b.*|fuel")) return new Order(FUEL, null);
        if (s.matches(".*\\bdoors?\\b.*\\b(open|closed|shut)\\b.*|.*\\b(open|closed|shut)\\b.*\\bdoors?\\b.*|doors?")) return new Order(DOORS, null);
        if (s.matches(".*\\b(engine light|fault codes?|faults|wrong with (the|my) car|car health)\\b.*")) return new Order(FAULTS, null);
        if (s.matches("(what's|what is|how's|how is|show me) the (weather|forecast).*|weather( forecast)?|(will|is) it (going to |gonna )?(rain|snow)(ing)?.*|do i need an umbrella.*|how (hot|cold|warm) is it.*")) return new Order(WEATHER, null);
        if (s.matches("how (far|long) (have i|did i|i've).*|(this |my |the )?trip")) return new Order(TRIP, null);
        if (s.matches("(read|play|open)( me)?( out)?( the| my)?( last| new)? messages?( out| aloud)?")) return new Order(READ, null);

        if (s.matches("(go |take me )?(back )?(to )?(the )?(home|home screen|dashboard)|(show|open) (me )?(the )?(home screen|dashboard)")) return new Order(HOME, null);
        if (s.matches("(start |show |turn on )?(the )?screen ?saver")) return new Order(SAVER, null);
        if (s.matches("(open |show |turn )?(me )?((the |my )?(3d|three d|3 d) (car|view|model)|(my|the) car in (3d|three d|3 d))")) return new Order(CAR3D, null);
        if (s.matches("(open |show |start |switch to )?(me )?(the )?sport(s)?( look| mode| view)?")) return new Order(SPORT, null);
        if (s.matches("(open |show |start )?(me )?(the )?(dash ?cam|cameras?|dash camera)")) return new Order(CAMERA, null);
        if (s.matches("(open |show )?(me )?(the |all )?(my )?apps")) return new Order(APPS, null);
        if (s.matches("(open |show )?(the )?settings")) return new Order(SETTINGS, null);
        if ((r = rest(s, "(open|start|launch|run|show me|show)( up)?( the)?")) != null) return new Order(OPEN, r);
        if ((r = rest(s, "(play|listen to|put on)( me| some)?( the song| the album| songs by| music by)?")) != null) return new Order(PLAY_THIS, r);
        return new Order(NOTHING, said);
    }

    private static String rest(String s, String start) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^" + start + " (.+)$").matcher(s);
        return m.matches() ? m.group(m.groupCount()) : null;
    }

    /** The app whose name fits what was said best, or -1. */
    static int app(String said, List<String> names) {
        String s = plain(said).replaceFirst("app$", "");
        int best = -1, score = 0;
        for (int i = 0; i < names.size(); i++) {
            String n = plain(names.get(i));
            if (n.isEmpty() || s.isEmpty()) continue;
            int x = n.equals(s) ? 1000 : n.startsWith(s) || s.startsWith(n) && n.length() > 3 ? 500 - Math.abs(n.length() - s.length()) : s.length() > 2 && n.contains(s) ? 300 - n.length() : 0;
            if (x > score) { score = x; best = i; }
        }
        return best;
    }

    private static String plain(String s) { return s.toLowerCase(Locale.US).replaceAll("[^\\p{L}\\p{N}]", ""); }
}
