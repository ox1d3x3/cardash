package xyz.ox1de.cardash;

import java.util.Arrays;

/** Checks for Voice: spoken sentences and what they should do. Run by CI; needs only a JDK. */
public final class VoiceCheck {
    static int ok, bad;
    static void is(String what, Object got, Object want) { if (String.valueOf(got).equals(String.valueOf(want))) ok++; else { bad++; System.out.println("FAILED " + what + ": " + got + ", wanted " + want); } }
    static void all(int want, String... said) { for (String s : said) is(s, Voice.of(s).toString(), "" + want); }
    static void one(String said, int want, String arg) { is(said, Voice.of(said).toString(), want + ":" + arg); }

    public static void main(String[] a) {
        all(Voice.PLAY, "play", "Play music", "play some music", "Hey CarDash, resume the music please");
        all(Voice.PAUSE, "pause", "stop the music", "Pause it");
        all(Voice.NEXT, "next", "next song", "skip this song", "play the next track", "skip");
        all(Voice.PREVIOUS, "previous song", "go back one song", "play the last song");
        all(Voice.LOUDER, "louder", "turn it up", "volume up", "turn up the volume", "turn the music up a bit");
        all(Voice.SOFTER, "quieter", "turn it down", "turn the volume down a little");
        all(Voice.MUTE, "mute", "unmute the sound");
        one("set the volume to 40 percent", Voice.VOLUME, "40");
        one("volume 30%", Voice.VOLUME, "30");
        one("turn it up to 70", Voice.VOLUME, "70");
        one("set the volume to 300", Voice.VOLUME, "100");
        one("play Night Drive by Neon Avenue", Voice.PLAY_THIS, "night drive by neon avenue");
        one("play songs by Neon Avenue", Voice.PLAY_THIS, "neon avenue");
        one("Navigate to 12 Station Street, Midtown", Voice.GO, "12 station street midtown");
        one("take me home", Voice.GO, "home");
        is("Where did I park?", ""+Voice.of("Where did I park?"), ""+Voice.PARKED);
        is("where did I leave the car", ""+Voice.of("where did I leave the car"), ""+Voice.PARKED);
        is("find my car", ""+Voice.of("find my car"), ""+Voice.PARKED);
        is("where's my car", ""+Voice.of("where's my car"), ""+Voice.PARKED);
        one("find a car park", Voice.GO, "car park");
        one("take me to the park", Voice.GO, "the park");
        one("could you take me to the airport please", Voice.GO, "the airport");
        one("find the nearest petrol station", Voice.GO, "petrol station");
        one("go to work", Voice.GO, "work");
        one("call Sam", Voice.CALL, "sam");
        one("dial 555 0100", Voice.CALL, "555 0100");
        one("make a call", Voice.CALL, "");
        one("open Spotify", Voice.OPEN, "spotify");
        one("launch the radio", Voice.OPEN, "radio");
        all(Voice.HOME, "go home screen", "dashboard", "show me the dashboard", "home screen");
        all(Voice.SAVER, "screensaver", "start the screen saver");
        all(Voice.CAR3D, "show me my car in 3d", "open the 3d car", "show my car in 3d");
        all(Voice.SPORT, "sport mode", "open the sport look", "switch to sport");
        all(Voice.TIME, "what time is it", "What's the time?");
        all(Voice.SPEED, "how fast am I going");
        all(Voice.FUEL, "how much fuel do I have left", "do I have enough petrol");
        all(Voice.DOORS, "is a door open", "are the doors closed");
        all(Voice.FAULTS, "why is the engine light on", "what's wrong with my car");
        all(Voice.TRIP, "how far have I driven", "how long did I drive");
        all(Voice.READ, "read my message", "read out the last message");
        all(Voice.CAMERA, "open the dash cam", "show me the camera");
        all(Voice.SETTINGS, "open settings", "go to settings");
        all(Voice.APPS, "show all apps", "apps");
        all(Voice.STOP, "never mind", "cancel");
        one("use the work layout", Voice.LAYOUT, "work");
        one("switch to my day trips dashboard", Voice.LAYOUT, "day trips");
        all(Voice.HOME, "show me the dashboard", "open the dashboard", "go to the dashboard");
        all(Voice.LIMIT, "what's the speed limit", "how fast can I go here");
        all(Voice.LINK, "back to Android Auto", "go back to CarPlay", "open android auto", "android auto", "show me Apple CarPlay");
        all(Voice.TYRES, "check my tyre pressures", "tire pressure", "how are my tyres", "what's the tyre pressure");
        all(Voice.WEATHER, "what's the weather", "will it rain today", "is it going to rain", "how cold is it outside", "weather");
        one("the weather is nice", Voice.NOTHING, "the weather is nice");
        one("", Voice.NOTHING, "");
        is("second guess is used", Voice.of(Arrays.asList("paws", "pause")).toString(), "" + Voice.PAUSE);
        is("no guesses", Voice.of(java.util.Collections.emptyList()).what, Voice.NOTHING);

        java.util.List<String> n = Arrays.asList("Maps", "Google Maps", "YouTube", "YouTube Music", "Radio", "Phone Link", "TV");
        is("exact", Voice.app("maps", n), 0);
        is("two words", Voice.app("youtube music", n), 3);
        is("shorter name wins", Voice.app("youtube", n), 2);
        is("spelled apart", Voice.app("you tube", n), 2);
        is("part of a name", Voice.app("phone", n), 5);
        is("with 'app'", Voice.app("radio app", n), 4);
        is("unknown", Voice.app("calculator", n), -1);
        is("short names don't match everything", Voice.app("tvheadend", n), -1);
        System.out.println(ok + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
