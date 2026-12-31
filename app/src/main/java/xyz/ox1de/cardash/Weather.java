package xyz.ox1de.cardash;

import java.util.Locale;

/**
 * The forecast and what it means for a drive. Plain Java, no Android (tools/WeatherCheck.java runs it as
 * is). MainActivity fetches it from open-meteo.com; codes are the WMO ones that service documents.
 */
final class Weather {

    static final int CLEAR = 0, PARTLY = 1, CLOUDY = 2, FOG = 3, RAIN = 4, SNOW = 5, STORM = 6;

    double temp = Double.NaN, high = Double.NaN, low = Double.NaN;      // °C
    int code = -1;
    long at;                                   // when it was fetched, by this unit's clock (ms)
    long[] hour = {};                          // start of each hour (s)
    double[] hourTemp = {}, hourRain = {};     // °C and chance of rain in %, NaN = not told
    int[] hourCode = {};

    static final long FRESH = 30 * 60_000, OLD = 3 * 3600_000L;

    /** Too old to call "now"? The unit's clock can jump at start-up, so a forecast from the future counts as old too. */
    boolean old(long now) { return code < 0 || now - at > OLD || at - now > OLD; }

    static String url(double lat, double lon) {
        // about 10 km: enough for a forecast, and not where you are exactly
        return String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.1f&longitude=%.1f&current=temperature_2m,weather_code"
                + "&hourly=temperature_2m,weather_code,precipitation_probability&daily=temperature_2m_max,temperature_2m_min"
                + "&timeformat=unixtime&timezone=auto&forecast_days=2", lat, lon);
    }

    static int kind(int c) {
        if (c >= 95) return STORM;
        if (c >= 85) return SNOW;
        if (c >= 80) return RAIN;
        if (c >= 71) return SNOW;
        if (c >= 51) return RAIN;
        if (c == 45 || c == 48) return FOG;
        return c == 3 ? CLOUDY : c == 2 ? PARTLY : CLEAR;
    }

    /** 0..1: how hard it rains or snows. */
    static float force(int c) {
        switch (c) {
            case 51: case 56: return 0.25f;
            case 53: case 61: case 66: case 71: case 77: case 80: case 85: return 0.45f;
            case 55: case 57: case 63: case 73: case 81: case 95: return 0.7f;
            case 65: case 67: case 75: case 82: case 86: case 96: case 97: case 99: return 1f;
            default: return 0;
        }
    }

    static String words(int c) {
        switch (c) {
            case 0: return "Clear";
            case 1: return "Mostly clear";
            case 2: return "Some cloud";
            case 3: return "Overcast";
            case 45: case 48: return "Fog";
            case 51: case 53: case 55: return "Drizzle";
            case 56: case 57: case 66: case 67: return "Freezing rain";
            case 61: return "Light rain";
            case 63: return "Rain";
            case 65: return "Heavy rain";
            case 71: return "Light snow";
            case 73: case 77: return "Snow";
            case 75: return "Heavy snow";
            case 80: case 81: return "Showers";
            case 82: return "Heavy showers";
            case 85: case 86: return "Snow showers";
            case 95: case 97: return "Thunderstorm";
            case 96: case 99: return "Storm with hail";
            default: return "Unknown";
        }
    }

    static boolean wet(int c) { int k = kind(c); return k == RAIN || k == SNOW || k == STORM; }

    /** The hour that is running now, or -1. */
    int index(long now) {
        long s = now / 1000;
        for (int i = 0; i < hour.length; i++) if (hour[i] <= s && s < hour[i] + 3600) return i;
        return -1;
    }

    /** The first wet hour in the next six, or -1; also -1 when it is wet already. */
    int nextWet(long now) {
        int n = index(now);
        if (n < 0 || wet(code)) return -1;
        for (int i = n + 1; i <= n + 6 && i < hour.length; i++) if (wet(hourCode[i]) && !(hourRain[i] < 40)) return i;
        return -1;
    }

    /** The first of two dry hours after the rain that is falling now, or -1. */
    int nextDry(long now) {
        int n = index(now);
        if (n < 0 || !wet(code)) return -1;
        for (int i = n + 1; i <= n + 6 && i + 1 < hour.length; i++) if (!wet(hourCode[i]) && !wet(hourCode[i + 1])) return i;
        return -1;
    }

    /** Highest chance of rain from now through the next six hours, or NaN. */
    double chance(long now) {
        int n = index(now);
        double best = Double.NaN;
        if (n >= 0) for (int i = n; i <= n + 6 && i < hourRain.length; i++) if (!(hourRain[i] <= best) && !Double.isNaN(hourRain[i])) best = hourRain[i];
        return best;
    }

    /** Ice on the road is possible. */
    boolean icy() { return temp <= 3 && (temp <= 1 || wet(code)) || code == 56 || code == 57 || code == 66 || code == 67; }
}
