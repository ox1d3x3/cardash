package xyz.ox1de.cardash;

import android.Manifest;
import android.app.AlertDialog;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The full-screen pages over the dashboard: settings, performance and car data. Each is built when it
 * is opened and thrown away when it closes, so they cost nothing the rest of the time.
 */
final class Pages {

    static final int NONE = -1, SETTINGS = 0, PERF = 1, CAR = 2, RAW = 3, TRIPS = 4, CARE = 5, HEALTH = 6, RULES = 7, RULE = 8, VOICE = 9, BOARD = 10, WEATHER = 11, LIMITS = 12, TYRES = 13, KEYS = 14, PARK = 15, WEEKS = 16, COLOURS = 17, RAIL = 18, SPORT = 19, CAR3D = 20;

    final MainActivity a;
    final List<Integer> stack = new ArrayList<>();
    int section, scroll;
    private LinearLayout list;
    private SportView sport;
    private Car3DView car3d;
    private TextView doorsTv;
    private ScrollView listScroll;
    private TextView rawTv, liveState;
    private LinearLayout liveBox;

    Pages(MainActivity m) { a = m; }

    boolean isOpen() { return !stack.isEmpty(); }
    int top() { return stack.isEmpty() ? NONE : stack.get(stack.size() - 1); }

    // values change through dialogs and switches: redraw the page after any setting changes
    private final SharedPreferences.OnSharedPreferenceChangeListener watch = (p, key) -> refresh();
    private final Runnable redraw = this::build;

    void open(int page) {
        Diag.log("ui", "page " + page);
        if (a.drawerOpen) a.hideDrawer();
        boolean was = isOpen();
        if (top() != page) stack.add(page);
        scroll = 0;
        build();
        if (was) return;
        a.sp.registerOnSharedPreferenceChangeListener(watch);
        a.syncDriveActive();
        a.blurBehind(true);
        View v = a.page;
        v.animate().cancel();
        v.setVisibility(View.VISIBLE);
        v.setAlpha(0f);
        v.setTranslationY(a.dp(24));
        v.animate().alpha(1f).translationY(0f).setStartDelay(24).setDuration(240).setInterpolator(Anim.OUT).withLayer().start();
    }

    /** @return false if there was no page to go back from */
    boolean back() {
        if (!isOpen()) return false;
        if (stack.size() == 1) { close(); return true; }
        stack.remove(stack.size() - 1);
        scroll = 0;
        build();
        return true;
    }

    void close() {
        if (!isOpen()) return;
        stack.clear();
        a.car.rawOn = false;
        a.car.quick(false);
        sport = null;
        drop3d();
        a.sp.unregisterOnSharedPreferenceChangeListener(watch);
        a.ui.removeCallbacks(redraw);
        a.syncDriveActive();
        a.blurBehind(false);
        View v = a.page;
        v.animate().cancel();
        v.animate().alpha(0f).translationY(a.dp(16)).setStartDelay(0).setDuration(150).setInterpolator(Anim.OUT).withLayer()
                .withEndAction(() -> { if (!isOpen()) { v.setVisibility(View.GONE); a.page.removeAllViews(); list = null; rawTv = null; liveBox = null; } }).start();
    }

    void refresh() {
        if (!isOpen()) return;
        a.ui.removeCallbacks(redraw);
        a.ui.postDelayed(redraw, 60);
    }

    // ------------------------------------------------------------------ building blocks

    private int k(float v) { return a.dk(v); }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTypeface(a.getResources().getFont(bold ? R.font.ui_bold : R.font.ui));
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, k(size));
        t.setTextColor(color);
        return t;
    }

    private LinearLayout col() { LinearLayout l = new LinearLayout(a); l.setOrientation(LinearLayout.VERTICAL); return l; }

    private static LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private void build() {
        a.ui.removeCallbacks(redraw);
        if (!isOpen()) return;
        if (listScroll != null && scroll >= 0) scroll = Math.max(scroll, listScroll.getScrollY());
        final int keep = scroll;
        Look L = a.look;
        a.page.setBackgroundColor(a.blurOn() ? (L.bg & 0xFFFFFF) | 0xB8000000 : L.bg);
        a.car.rawOn = top() == RAW;
        a.car.quick(top() == SPORT);
        sport = null;
        if (top() == CAR3D && car3d != null) return;               // nothing on this page depends on a setting
        drop3d();
        rawTv = null;
        liveBox = null;
        liveState = null;
        tripBox = null;

        LinearLayout root = col();
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton b = new ImageButton(a);
        b.setImageResource(stack.size() > 1 ? R.drawable.ic_back : R.drawable.ic_close);
        b.setImageTintList(L.csl(L.text));
        b.setBackground(L.rippleRound());
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setPadding(k(17), k(17), k(17), k(17));
        b.setContentDescription(stack.size() > 1 ? "Back" : "Close");
        b.setOnClickListener(v -> back());
        head.addView(b, new LinearLayout.LayoutParams(k(66), k(66)));
        TextView t = text(new String[]{"Settings", "Performance", "Car data", "Raw data", "Trips", "Car care", "Car health", "Routines", "Routine", "Voice control", "Your dashboard", "Weather", "Speed limits", "Tyre pressure", "Wheel buttons", "Parking", "Your driving", "Colours and wallpaper", "App rail", "Sport", "Your car"}[top()], 30, L.text, true);
        t.setPadding(k(8), 0, 0, 0);
        head.addView(t);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(MATCH, k(66));
        if (a.port) hl.topMargin = k(62);        // upright there is no room beside the island: start below it
        root.addView(head, hl);

        if (top() == CAR3D) { car3dPage(root, head); return; }
        if (top() == SPORT) {
            head.addView(new View(a), lp(0, 1, 1f));
            TextView rb = text("Red from " + a.sp.getInt("sportRed", 6000), 18, L.text2, false);
            rb.setGravity(Gravity.CENTER);
            rb.setPadding(k(20), 0, k(20), 0);
            rb.setBackground(L.rippleRect(k(24)));
            rb.setOnClickListener(v -> pickRed());
            head.addView(rb, new LinearLayout.LayoutParams(WRAP, k(52)));
            sport = new SportView(a);
            LinearLayout.LayoutParams sl = lp(MATCH, 0, 1f);
            sl.topMargin = k(14);
            root.addView(sport, sl);
            list = null;
            listScroll = null;
            FrameLayout.LayoutParams f = new FrameLayout.LayoutParams(MATCH, MATCH);
            f.setMargins(k(32), k(8), k(32), k(24));
            a.page.removeAllViews();
            a.page.addView(root, f);
            return;
        }

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(a.port ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bl = lp(MATCH, 0, 1f);
        bl.topMargin = k(10);
        root.addView(body, bl);

        View left = top() == SETTINGS ? sections() : top() == PERF ? unitCard() : top() == TRIPS ? tripCard() : top() == CARE ? careCard() : top() == HEALTH ? healthCard() : top() == RULES ? rulesCard() : top() == RULE ? ruleCard() : top() == VOICE ? voiceCard() : top() == BOARD ? boardCard() : top() == WEATHER ? weatherCard() : top() == LIMITS ? limitsCard() : top() == TYRES ? tyreCard() : top() == KEYS ? keysCard() : top() == PARK ? parkCard() : top() == WEEKS ? weeksCard() : top() == COLOURS ? coloursCard() : top() == RAIL ? railCard() : carCard();
        LinearLayout.LayoutParams ll = a.port ? new LinearLayout.LayoutParams(MATCH, WRAP) : new LinearLayout.LayoutParams(k(top() == SETTINGS ? 300 : top() == COLOURS ? 500 : 420), MATCH);
        body.addView(left, ll);
        listScroll = new ScrollView(a);
        listScroll.setVerticalScrollBarEnabled(false);
        listScroll.setBackground(L.card(k(36)));
        listScroll.setClipToOutline(true);
        list = col();
        list.setPadding(k(28), k(10), k(16), k(10));
        listScroll.addView(list, new FrameLayout.LayoutParams(MATCH, WRAP));
        LinearLayout.LayoutParams rl = a.port ? lp(MATCH, 0, 1f) : lp(0, MATCH, 1f);
        if (a.port) rl.topMargin = k(16); else rl.leftMargin = k(24);
        body.addView(listScroll, rl);
        switch (top()) {
            case SETTINGS: settings(); break;
            case PERF: perf(); break;
            case CAR: carRows(); break;
            case TRIPS: tripRows(); break;
            case CARE: careRows(); break;
            case HEALTH: healthRows(); break;
            case RULES: rulesRows(); break;
            case RULE: ruleRows(); break;
            case VOICE: voiceRows(); break;
            case BOARD: boardRows(); break;
            case WEATHER: weatherRows(); break;
            case LIMITS: limitsRows(); break;
            case TYRES: tyreRows(); break;
            case KEYS: keysRows(); break;
            case PARK: parkRows(); break;
            case WEEKS: weeksRows(); break;
            case COLOURS: coloursRows(); break;
            case RAIL: railRows(); break;
            default: rawRows(); break;
        }
        FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(MATCH, MATCH);
        fl.setMargins(k(32), k(8), k(32), k(24));
        a.page.removeAllViews();
        a.page.addView(root, fl);
        final ScrollView sv = listScroll;
        scroll = 0;
        if (keep > 0) sv.post(() -> sv.scrollTo(0, keep));
    }

    /** One line of a list: name, a quieter line under it, and what a tap does. */
    private LinearLayout row(String name, String note, int noteColor, Runnable tap) {
        Look L = a.look;
        if (list.getChildCount() > 0) {
            View line = new View(a);
            line.setBackgroundColor(L.line);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, Math.max(1, k(1)));
            p.rightMargin = k(12);
            list.addView(line, p);
        }
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(k(84));
        r.setPadding(0, k(10), k(12), k(10));
        LinearLayout c = col();
        c.addView(text(name, 22, L.text, false));
        if (note != null && !note.isEmpty()) {
            TextView n = text(note, 17, noteColor, false);
            n.setPadding(0, k(2), 0, 0);
            c.addView(n);
        }
        r.addView(c, lp(0, WRAP, 1f));
        if (tap != null) {
            r.setBackground(L.rippleRect(k(20)));
            r.setOnClickListener(v -> tap.run());
        }
        list.addView(r, new LinearLayout.LayoutParams(MATCH, WRAP));
        return r;
    }

    private void row(String name, String note, Runnable tap) { row(name, note, a.look.text2, tap); }

    interface Flip { void set(boolean on); }

    private void toggle(String name, String note, int noteColor, boolean on, final Flip f) {
        final Switch s = new Switch(a);
        Look L = a.look;
        LinearLayout r = row(name, note, noteColor, () -> f.set(!s.isChecked()));
        s.setChecked(on);
        s.setClickable(false);
        s.setFocusable(false);
        android.content.res.ColorStateList th = new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{L.accent, L.text3});
        s.setThumbTintList(th);
        s.setTrackTintList(th);
        s.setScaleX(1.35f);
        s.setScaleY(1.35f);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(WRAP, WRAP);
        p.leftMargin = k(28);
        p.rightMargin = k(10);
        r.addView(s, p);
    }

    /** A switch that is only a stored setting. */
    private void toggle(String name, String note, final String key, boolean def, final Runnable after) {
        toggle(name, note, a.look.text2, a.sp.getBoolean(key, def), on -> {
            a.sp.edit().putBoolean(key, on).apply();
            if (after != null) after.run();
        });
    }

    private TextView button(String s, boolean strong, Runnable tap) {
        Look L = a.look;
        TextView t = text(s, 20, strong ? L.card : L.text, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(k(24), 0, k(24), 0);
        t.setBackground(new android.graphics.drawable.RippleDrawable(L.csl(L.ripple), L.round(strong ? L.accent : L.slot, k(30)), null));
        t.setOnClickListener(v -> tap.run());
        return t;
    }

    private LinearLayout card() {
        LinearLayout c = col();
        c.setBackground(a.look.card(k(36)));
        c.setPadding(k(28), k(26), k(28), k(26));
        return c;
    }

    // ------------------------------------------------------------------ settings

    static final String[] SECTIONS = {"Look", "Music and sound", "Island", "Driving", "Screensaver", "Cameras", "Apps and screen", "System"};

    private View sections() {
        Look L = a.look;
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        LinearLayout line = null;
        for (int i = 0; i < SECTIONS.length; i++) {
            final int n = i;
            TextView t = text(SECTIONS[i], 21, i == section ? L.text : L.text2, i == section);
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(k(24), 0, k(12), 0);
            t.setBackground(i == section ? L.card(k(32)) : L.rippleRect(k(32)));
            t.setOnClickListener(v -> { if (section != n) { section = n; listScroll = null; scroll = 0; build(); } });
            if (!a.port) {
                c.addView(t, lp(MATCH, 0, 1f));
            } else {                                       // upright: two rows of four
                if (i % 4 == 0) { line = new LinearLayout(a); c.addView(line, new LinearLayout.LayoutParams(MATCH, k(60))); }
                t.setTextSize(TypedValue.COMPLEX_UNIT_PX, k(16));
                t.setPadding(k(10), 0, k(6), 0);
                line.addView(t, lp(0, MATCH, 1f));
            }
        }
        return c;
    }

    private void settings() {
        final SharedPreferences sp = a.sp;
        switch (section) {
            case 0:
                row("Your dashboard", a.boards.size() == 1 ? "Cards, sides, sizes, camera button and speedometer" : a.board().name + ", one of " + a.boards.size(), () -> open(BOARD));
                row("Colours and wallpaper", Palette.NAMES[a.look.theme] + ", car " + carColour().toLowerCase(Locale.ROOT) + (a.wall() == 0 ? "" : ", " + Wall.NAMES[a.wall()].toLowerCase(Locale.ROOT)), () -> open(COLOURS));
                row("Light or dark", MainActivity.THEME_NAMES[a.themeMode()], a::pickTheme);
                row("Car style", a.carStyle() == CarArt.SEDAN ? "Sedan" : "Hatchback", a::pickCarStyle);
                row("Car view", a.carView() == DriveView.REAR ? "Behind the car" : "From above", a::pickCarView);
                row("Number plate", a.plateText().isEmpty() ? "Blank" : a.plateText(), a::pickPlate);
                row("Rear badge", a.badgeLabel(), a::showBadgeMenu);
                String u = a.greetUser();
                row("Greeting", !a.greetOn() ? "Off" : u.isEmpty() ? "On, tap to add your name" : "On, for " + u, a::showGreetSettings);
                break;
            case 1:
                row("Music card", a.musicCardLabel(), a::showMusicCardMenu);
                row("Music player", a.playerLabel(), a::pickPlayer);
                toggle("Resume music after start", "Carries on where you left off", "autoPlay", false, null);
                row("Media access", a.listenerOk() ? "Granted" : "Tap to grant: needed to show and control music", a::openListenerSettings);
                break;
            case 2:
                toggle("Dynamic island", "Off leaves just the clock", a.look.text2, sp.getBoolean("island", true), a::setIsland);
                row("Movement", MainActivity.MOTIONS[Math.max(0, Math.min(3, sp.getInt("islandMotion", 0)))] + (sp.getInt("islandMotion", 0) == 0 ? a.islandMotion() == IslandView.FULL ? ". Everything, on this unit" : ". Calm, on this unit" : ""), a::pickMotion);
                toggle("Follow the real sound", "The bars move with what is playing. Android asks for the microphone permission for this, but CarDash doesn't use the microphone or keep any sound",
                        a.look.text2, sp.getBoolean("islandReal", false), a::setFollow);
                row("Swipes", "On the song: sideways for next or previous, down to open, hold for the player. When open: drag the line to move through the song, up to fold", null);
                toggle("Calls, messages and turns", "Reads those notifications and shows them on the island. Nothing is stored or sent.",
                        a.look.text2, sp.getBoolean("islandNotes", false), a::setIslandNotes);
                toggle("Next turn on the road", sp.getBoolean("islandNotes", false) ? "While a maps app guides you: its arrow, how far, and the street, large under your speed" : "Needs \"Calls, messages and turns\"", "bigTurn", true, a::showTurn);
                toggle("Back to Android Auto or CarPlay", "While it runs behind the dashboard, one tap on the island goes back to it", "linkBack", true, a::linkChanged);
                if (a.linkOn()) {
                    final String lp = a.linkApp(), own = a.linkOwn();
                    row("Its app on this unit", lp == null ? "None found. Tap to choose it" : own != null ? a.labelOf(own) : "Automatic. Now " + a.labelOf(lp), lp == null ? a.look.warn : a.look.text2, () -> a.pickApp("Android Auto or CarPlay app", own, own != null, p -> {
                        if (p == null) sp.edit().remove("linkApp").apply(); else sp.edit().putString("linkApp", p).apply();
                        a.linkChanged();
                    }));
                    int ln = sp.getInt("linkName", 0);
                    row("What to call it", ln == 0 ? "Automatic: " + a.linkName() : a.linkName(), () -> new AlertDialog.Builder(a, a.dlg()).setTitle("What to call it")
                            .setSingleChoiceItems(Link.NAMES, ln, (d, w) -> { d.dismiss(); sp.edit().putInt("linkName", w).apply(); a.linkChanged(); }).setNegativeButton("Cancel", null).show());
                    if (!a.booster.usageAccess()) row("Let CarDash see which app was open", "Best if Android Auto starts by itself, or you have separate apps for Android Auto and CarPlay. Tap, then allow CarDash under Usage access", a::askUsage);
                }
                break;
            case 3:
                row("Speed units", a.unitName(), a::toggleUnits);
                int al = sp.getInt("alert", 0);
                row("Speed alert", al == 0 ? "Off" : "Above " + al + " " + a.unitName(), a::pickAlert);
                row("Speed limits", a.limitFeed.on() ? "On" : "Off. The road's limit beside your speed", () -> open(LIMITS));
                String ty = a.tyreLine();
                row("Tyre pressure", ty != null ? ty : a.tyreFeed.on() ? "On" : "Off. From sensors you add to the wheels", ty != null ? a.look.warn : a.look.text2, () -> open(TYRES));
                int wk = a.wheelKeys.map.size();
                row("Steering wheel buttons", wk == 0 ? "Teach CarDash what each one does" : wk == 1 ? "1 button taught" : wk + " buttons taught", () -> open(KEYS));
                row("Weather", a.weatherOn() ? "On" : "Off. The forecast for where you are, and rain on the road", () -> open(WEATHER));
                row("Your car in 3D", "Turn it with a finger, open its doors", () -> open(CAR3D));
                row("Sport look", "Engine speed, throttle, load, and a 0\u2013" + (a.mph() ? "60" : "100") + " stopwatch", () -> open(SPORT));
                row("Trips", a.tripsOn() ? "On" : "Off. Distance, time and where the car stands", () -> open(TRIPS));
                row("Parking", a.parkLine() != null ? a.parkLine() : a.parkOn() ? "On" : "Off. Where you left the car, and a parking timer", () -> open(PARK));
                String due = a.serviceDue();
                row("Car care", due != null ? due : "Fuel cost and service reminders", due != null ? a.look.warn : a.look.text2, () -> open(CARE));
                int rn = a.routines().rules.size();
                row("Routines", rn == 0 ? "Such as: when I start the car, open maps and play music" : rn == 1 ? "1 routine" : rn + " routines", () -> open(RULES));
                row("Voice control", a.sp.getBoolean("voiceKey", false) ? "On" : "Off. A microphone key on the app rail", () -> open(VOICE));
                String bad = a.faultLine();
                row("Car health", bad != null ? bad : a.car.report != null ? "No faults stored" : "Fault codes in plain words. Needs an OBD-II plug", bad != null ? a.look.warn : a.look.text2, () -> open(HEALTH));
                row("Car data", a.car.live ? "Connected" : a.car.source() == CarLink.OFF ? "Not set up" : a.car.state, () -> open(CAR));
                toggle("Driver sits on the right", "Tells the driver's door from the passenger's", a.look.text2, a.driverRight(),
                        on -> { sp.edit().putBoolean("driverRight", on).apply(); a.renderCar(); });
                boolean loc = a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
                row("Location for the speed", loc ? "Granted" : "Tap to grant", () -> {
                    if (loc) a.openAppInfo(a.getPackageName());
                    else a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
                });
                break;
            case 4:
                int m = a.saverMinutes();
                row("Start by itself", m == 0 ? "Off" : "After " + m + " min parked and untouched", a::pickSaver);
                row("Style", SaverFace.NAMES[a.saverStyle()] + ". " + SaverFace.ABOUT[a.saverStyle()], () -> new AlertDialog.Builder(a, a.dlg()).setTitle("Screensaver style")
                        .setSingleChoiceItems(SaverFace.NAMES, a.saverStyle(), (d, w) -> { d.dismiss(); sp.edit().putInt("saverStyle", w).apply(); a.applyCar(); }).setNegativeButton("Cancel", null).show());
                row("See it now", null, () -> { close(); a.showSaver(true); });
                if (a.saverStyle() != SaverFace.RING) toggle("Worth knowing", "Weather, fuel, open doors and low tyres, as far as CarDash knows them", "saverFacts", true, null);
                if (a.saverStyle() != SaverFace.BIG) toggle("Parked car", "Your car beside the clock", "saverCar", true, a::applyCar);
                if (a.saverStyle() != SaverFace.BIG && sp.getBoolean("saverCar", true)) toggle("Sleepy cat", "Naps on the parked car", "saverCat", true, a::applyCar);
                toggle("Close it when I drive off", "Also when I started it by hand", "saverMoveOff", true, null);
                break;
            case 5:
                row("Dash cam on the dashboard", a.dashLayout() ? "Camera picture above the music" : "Off, your own dashboard is showing", a::pickLayout);
                row("Dash cam and rear camera", "Address, sound, reversing camera", a::showCamSettings);
                if (a.rearMode() == 1) {
                    toggle("Distance lines", "On the reversing camera, when CarDash shows it", "guides", true, a.guide == null ? null : a::showGuide);
                    if (sp.getBoolean("guides", true)) row("Line them up with your car", sp.contains("guide") ? "Done. Tap to change them" : "Needed once, parked. Until then they show no metres", sp.contains("guide") ? a.look.text2 : a.look.warn, () -> {
                        if (a.lastSpeed > 1.4f) { a.toast("Do this parked"); return; }
                        close();
                        a.lineUp();
                    });
                }
                break;
            case 6:
                row("App rail", "Which apps, and in which order", () -> open(RAIL));
                row("Order of all apps", MainActivity.SORTS[a.appSort()], () -> new AlertDialog.Builder(a, a.dlg()).setTitle("Order of all apps").setSingleChoiceItems(MainActivity.SORTS, a.appSort(), (d, w) -> { d.dismiss(); sp.edit().putInt("appSort", w).apply(); a.listApps(); }).setNegativeButton("Cancel", null).show());
                int hid = a.hiddenApps().size();
                row("Hidden apps", hid == 0 ? "None. Long-press an app in All apps to hide it" : hid == 1 ? "1 app" : hid + " apps", a::showHidden);
                row("System bars", new String[]{"Shown", "Status bar hidden", "All hidden"}[a.barsMode()], a::pickBars);
                row("Make CarDash the home screen", First.isHome(a) ? "It is" : "It isn't yet. Opens Android's own setting", First.isHome(a) ? a.look.text2 : a.look.warn, () -> {
                    if (!a.tryStart(new Intent(Settings.ACTION_HOME_SETTINGS))) a.startSafe(new Intent(Settings.ACTION_SETTINGS));
                });
                toggle("First when the car starts", "If this unit's own home screen pushes in front, CarDash comes straight back. Other apps are left alone", a.look.text2, First.on(a, sp),
                        on -> sp.edit().putBoolean("first", on).apply());
                break;
            default:
                row("Performance", "This unit: " + (a.unit.tier == Unit.LIGHT ? "light" : a.unit.tier == Unit.MIDDLE ? "middling" : "strong") + ". What runs, and what it costs", () -> open(PERF));
                row("Memory cleaner", "Background apps, dock apps, deep clean", a::showOptimizer);
                row("Backup and restore", "Everything you set up, in one file", a.backups::show);
                row("Updates", a.updateSummary(), a::showUpdates);
                row("Diagnostic logs", sp.getBoolean("diagOn", false) ? "Recording" : "Off", a::showDiag);
                row("Android settings", null, () -> a.startSafe(new Intent(Settings.ACTION_SETTINGS)));
                row("About CarDash", "Version " + a.updater.installedName(), a::showAbout);
                break;
        }
    }

    // ------------------------------------------------------------------ performance

    private int load(boolean sixty, boolean road, boolean island, boolean car, boolean glass, boolean cam) {
        int t = a.unit.tier;
        return Math.min(100, Unit.BASE[t] + (road ? sixty ? Unit.ROAD60[t] : Unit.ROAD30[t] : 0) + (island ? Unit.ISLAND[t] : 0)
                + (car ? Unit.CAR[t] : 0) + (glass ? Unit.BLUR[t] : 0) + (cam ? Unit.CAM[t] : 0) + (weatherRoad() ? Unit.RAIN[t] : 0));
    }

    private int loadNow() {
        return load(!Pace.usual(), a.sp.getBoolean("roadMove", true), a.sp.getBoolean("island", true), a.car.source() != CarLink.OFF, a.blurOn(), a.dashLayout());
    }

    private View unitCard() {
        Look L = a.look;
        LinearLayout c = card();
        c.addView(text(Unit.TITLES[a.unit.tier], 26, L.text, true));
        TextView n = text("CarDash checked it and picked settings it can hold on a long, hot drive.", 19, L.text2, false);
        n.setPadding(0, k(12), 0, k(12));
        c.addView(n);
        fact(c, "Chip", a.unit.chip);
        fact(c, "Memory", String.format(Locale.US, a.unit.ramGb == Math.rint(a.unit.ramGb) ? "%.0f GB" : "%.1f GB", a.unit.ramGb));
        fact(c, "Android", Build.VERSION.RELEASE);
        float t = Unit.temperature(a);
        fact(c, "Temperature now", Float.isNaN(t) ? "Not shared by this unit" : Math.round(t) + " °C" + (Pace.heat.level > Heat.FINE ? ", so it draws less" : ""));
        c.addView(new View(a), lp(1, a.port ? k(20) : 0, a.port ? 0 : 1f));
        int load = loadNow();
        LinearLayout r = new LinearLayout(a);
        r.addView(text("Load while driving", 19, L.text, false), lp(0, WRAP, 1f));
        r.addView(text(load < 60 ? "Comfortable" : load < 80 ? "High" : "Too much", 19, load < 60 ? L.text : L.warn, true));
        c.addView(r);
        ProgressBar p = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        p.setProgressDrawable(a.getDrawable(R.drawable.bar).mutate());
        p.setProgressBackgroundTintList(L.csl(L.track));
        p.setProgressTintList(L.csl(load < 60 ? L.accent : L.warn));
        p.setProgress(load);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(MATCH, k(14));
        pl.topMargin = k(10);
        c.addView(p, pl);
        TextView e = text("An estimate, from drive logs", 16, L.text2, false);
        e.setPadding(0, k(6), 0, 0);
        c.addView(e);
        return c;
    }

    private void fact(LinearLayout c, String name, String v) {
        LinearLayout r = new LinearLayout(a);
        r.setPadding(0, k(9), 0, k(9));
        r.addView(text(name, 20, a.look.text2, false), lp(0, WRAP, 1f));
        TextView t = text(v, 20, a.look.text, false);
        t.setGravity(Gravity.END);
        r.addView(t, lp(0, WRAP, 1.1f));
        c.addView(r);
    }

    private void perf() {
        final SharedPreferences sp = a.sp;
        final Look L = a.look;
        final boolean sixty = !Pace.usual(), road = sp.getBoolean("roadMove", true), isl = sp.getBoolean("island", true), link = a.car.source() != CarLink.OFF,
                glass = a.blurOn(), cam = a.dashLayout();
        toggle("Dynamic island", "Light. The music bars are a small patch of the screen", L.text2, isl,
                on -> { if (on) ask("Dynamic island", load(sixty, road, true, link, glass, cam), null, () -> a.setIsland(true)); else a.setIsland(false); });
        toggle("Moving road", road ? "The biggest cost while driving" : "Off: a still picture of your car", L.text2, road, on -> {
            Runnable r = () -> { sp.edit().putBoolean("roadMove", on).apply(); a.roadChanged(); };
            if (on) ask("Moving road", load(sixty, true, isl, link, glass, cam), null, r); else r.run();
        });
        heavy("60 frames a second", sixty ? Pace.mode == Pace.AUTO ? "Chosen automatically, it holds it well" : "Forced on" : "30 now, steady and cooler", sixty, on -> {
            if (!on) { a.setMotion(a.unit.tier == Unit.LIGHT ? Pace.AUTO : Pace.LIGHT); return; }
            ask("60 frames a second", load(true, road, isl, link, glass, cam),
                    a.unit.tier == Unit.LIGHT ? "On a 32-bit unit like this one, drive logs showed twice the processor load and about 10 °C more heat." : null,
                    () -> a.setMotion(Pace.SMOOTH));
        });
        toggle("Car data", link ? a.car.state : "Doors, fuel, battery. Light", L.text2, link, on -> { if (on) open(CAR); else a.car.turnOff(); });
        heavy("Dash cam on the dashboard", "Live video the whole time", cam, on -> {
            if (!on) a.setLayoutMode(0);
            else ask("Dash cam on the dashboard", load(sixty, road, isl, link, glass, true), "The unit decodes video for the whole drive. Opening the camera full screen when you need it is lighter.", () -> a.setLayoutMode(1));
        });
        if (Build.VERSION.SDK_INT >= 31) {
            heavy("Frosted glass", "The road glows softly through the cards and behind menus", glass, on -> {
                Runnable r = () -> { sp.edit().putBoolean("glass", on).apply(); a.applyTheme(a.look); a.blurBehind(true); };
                if (on) ask("Frosted glass", load(sixty, road, isl, link, true, cam), null, r); else r.run();
            });
        } else {
            row("Frosted glass", "Needs Android 12. This unit has " + Build.VERSION.RELEASE, null);
        }
        row("Use what suits this unit", "Puts every switch here back to CarDash's own choice", () -> {
            sp.edit().putBoolean("island", true).putBoolean("roadMove", true).putBoolean("glass", a.unit.tier == Unit.STRONG && Build.VERSION.SDK_INT >= 31).apply();
            a.setIsland(true);
            a.setMotion(Pace.AUTO);
            if (a.dashLayout() && a.unit.tier == Unit.LIGHT) a.setLayoutMode(0);
            a.applyTheme(a.look);
        });
    }

    private void heavy(String name, String note, boolean on, Flip f) {
        boolean warn = on && a.unit.tier == Unit.LIGHT;
        toggle(name, warn ? "Heavy for this unit" : note, warn ? a.look.warn : a.look.text2, on, f);
    }

    /** Asks first if turning this on would load the unit heavily; otherwise just does it. */
    private void ask(String what, int load, String why, Runnable yes) {
        if (load < 60) { yes.run(); return; }
        new AlertDialog.Builder(a, a.dlg())
                .setTitle(what + " is heavy for this unit")
                .setMessage("With it on, CarDash would use roughly " + load + "% of this unit while you drive. Expect more heat, slower app switching, "
                        + "and maybe stutter in your maps." + (why == null ? "" : "\n\n" + why) + "\n\nYou can turn it off here at any time.")
                .setPositiveButton("Turn on anyway", (d, w) -> yes.run())
                .setNegativeButton("Keep it off", null)
                .show();
    }

    // ------------------------------------------------------------------ colours and wallpaper

    private String carColour() { int i = a.carColorIndex(); return i < 0 ? "Your own mix" : i == 0 ? "Automatic" : MainActivity.CAR_COLOR_NAMES[i]; }

    /** A round colour to tap, ringed when it is the chosen one. */
    private View dot(int colour, int inner, boolean on, String name, int size, Runnable tap) {
        Look L = a.look;
        android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable();
        ring.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        ring.setStroke(k(3), on ? L.accent : 0);
        android.graphics.drawable.GradientDrawable fill = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{colour, colour, inner, inner});
        fill.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        fill.setStroke(Math.max(1, k(1)), L.track);
        android.graphics.drawable.LayerDrawable d = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{ring, fill});
        int in = k(6);
        d.setLayerInset(1, in, in, in, in);
        View v = new View(a);
        v.setBackground(d);
        v.setForeground(L.rippleRound());
        v.setContentDescription(name + (on ? ", chosen" : ""));
        v.setOnClickListener(x -> tap.run());
        v.setLayoutParams(new LinearLayout.LayoutParams(k(size), k(size)));
        return v;
    }

    /** Things side by side in equal columns, as many rows as it takes. */
    private void grid(LinearLayout into, List<View> all, int cols, int gap) {
        LinearLayout r = null;
        for (int i = 0; i < all.size() || i % cols != 0; i++) {
            if (i % cols == 0) { r = new LinearLayout(a); r.setPadding(0, k(gap), 0, 0); into.addView(r); }
            LinearLayout cell = col();
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            if (i < all.size()) cell.addView(all.get(i));
            r.addView(cell, lp(0, WRAP, 1f));
        }
    }

    private View coloursCard() {
        final SharedPreferences sp = a.sp;
        LinearLayout c = card();
        c.addView(text("Theme", 24, a.look.text, true));
        List<View> l = new ArrayList<>();
        for (int i = 0; i < Palette.NAMES.length; i++) {
            final int n = i;
            Look t = Look.of(i, a.look.light);
            LinearLayout one = col();
            one.setGravity(Gravity.CENTER_HORIZONTAL);
            one.addView(dot(t.bg, t.accent, a.look.theme == i, Palette.NAMES[i] + " theme", 58, () -> { sp.edit().putInt("colours", n).apply(); a.refreshTheme(false); }));
            TextView name = text(Palette.NAMES[i], 17, a.look.theme == i ? a.look.text : a.look.text2, false);
            name.setPadding(0, k(4), 0, 0);
            name.setGravity(Gravity.CENTER);
            one.addView(name);
            l.add(one);
        }
        grid(c, l, 3, 8);
        TextView h = text("Car paint", 24, a.look.text, true);
        h.setPadding(0, k(18), 0, 0);
        c.addView(h);
        TextView now = text(carColour(), 18, a.look.text2, false);
        now.setPadding(0, k(2), 0, 0);
        c.addView(now);
        l = new ArrayList<>();
        for (int i = 0; i < MainActivity.CAR_COLORS.length; i++) {
            final int paint = MainActivity.CAR_COLORS[i];
            l.add(dot(i == 0 ? 0xFFF4F5F7 : paint, i == 0 ? 0xFF2C2F35 : paint, a.carColorIndex() == i, MainActivity.CAR_COLOR_NAMES[i], 52, () -> { sp.edit().putInt("carColor", paint).apply(); a.applyCar(); }));
        }
        grid(c, l, 6, 8);
        ScrollView sv = new ScrollView(a);                              // a short screen can still reach the button
        sv.setVerticalScrollBarEnabled(false);
        sv.setFillViewport(true);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(MATCH, k(60));
        bl.topMargin = k(18);
        c.addView(button("Mix your own", false, this::mixPaint), bl);
        sv.addView(c);
        return sv;
    }

    private void mixPaint() {
        int c = a.sp.getInt("carColor", 0);
        final float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(c == 0 ? 0xFF2E5BB8 : c, hsv);
        LinearLayout box = col();
        box.setPadding(k(28), k(14), k(28), 0);
        final View show = new View(a);
        final Runnable paint = () -> show.setBackground(a.look.round(android.graphics.Color.HSVToColor(hsv), k(24)));
        paint.run();
        box.addView(show, new LinearLayout.LayoutParams(MATCH, k(90)));
        for (int i = 0; i < 3; i++) {
            final int at = i;
            TextView t = text(new String[]{"Colour", "Strength", "Brightness"}[i], 19, a.look.text2, false);
            t.setPadding(0, k(18), 0, k(4));
            box.addView(t);
            android.widget.SeekBar b = new android.widget.SeekBar(a);
            b.setMax(i == 0 ? 359 : 100);
            b.setProgress(Math.round(i == 0 ? hsv[0] : hsv[i] * 100));
            b.setMinimumHeight(k(44));
            b.setContentDescription(t.getText());
            b.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(android.widget.SeekBar s, int p, boolean user) { hsv[at] = at == 0 ? p : p / 100f; paint.run(); }
                @Override public void onStartTrackingTouch(android.widget.SeekBar s) { }
                @Override public void onStopTrackingTouch(android.widget.SeekBar s) { }
            });
            box.addView(b, new LinearLayout.LayoutParams(MATCH, k(44)));
        }
        new AlertDialog.Builder(a, a.dlg()).setTitle("Mix your own paint").setView(box)
                .setPositiveButton("Paint the car", (d, w) -> { a.sp.edit().putInt("carColor", android.graphics.Color.HSVToColor(hsv)).apply(); a.applyCar(); })
                .setNegativeButton("Cancel", null).show();
    }

    private final java.util.Map<String, android.graphics.Bitmap> small = new java.util.HashMap<>();

    private void coloursRows() {
        TextView t = text("Behind the dashboard", 24, a.look.text, true);
        t.setPadding(0, k(16), 0, 0);
        list.addView(t);
        List<View> l = new ArrayList<>();
        final Look L = a.look;
        final int now = a.wall();
        for (int i = 0; i < Wall.NAMES.length; i++) {
            final int n = i;
            LinearLayout one = col();
            one.setPadding(0, 0, k(12), 0);
            final ImageView v = new ImageView(a);
            v.setScaleType(ImageView.ScaleType.CENTER_CROP);
            v.setBackground(L.round(L.cardHi, k(20)));
            v.setClipToOutline(true);
            android.graphics.drawable.GradientDrawable ring = new android.graphics.drawable.GradientDrawable();
            ring.setCornerRadius(k(20));
            ring.setStroke(k(now == i ? 4 : 1), now == i ? L.accent : L.line);
            v.setForeground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{ring, L.rippleRect(k(20))}));
            boolean none = i == Wall.OWN && !Wall.file(a).exists();
            if (none) { v.setImageResource(R.drawable.ic_add); v.setImageTintList(L.csl(L.text2)); v.setScaleType(ImageView.ScaleType.CENTER_INSIDE); v.setPadding(k(34), k(34), k(34), k(34)); }
            else {
                final String key = i + " " + L.theme + L.light + (i == Wall.OWN ? Wall.file(a).lastModified() : 0);
                android.graphics.Bitmap b = small.get(key);
                if (b != null) v.setImageBitmap(b);
                else a.bg.execute(() -> { android.graphics.Bitmap m = Wall.make(a, n, L, 320, 180); a.ui.post(() -> { if (m != null) { small.put(key, m); v.setImageBitmap(m); } }); });
            }
            v.setContentDescription(Wall.NAMES[i] + (now == i ? ", chosen" : ""));
            v.setOnClickListener(x -> { if (n == Wall.OWN && now == Wall.OWN) a.pickFile("image/*", MainActivity.REQ_WALL); else a.setWall(n); });
            one.addView(v, new LinearLayout.LayoutParams(MATCH, k(118)));
            TextView name = text(none ? "Add your picture" : n == Wall.OWN && now == n ? "Tap to change it" : Wall.NAMES[i], 18, now == i ? L.text : L.text2, false);
            name.setPadding(k(4), k(6), 0, 0);
            one.addView(name);
            LinearLayout cell = col();
            cell.addView(one, new LinearLayout.LayoutParams(MATCH, WRAP));
            l.add(cell);
        }
        for (View v : l) v.setLayoutParams(new LinearLayout.LayoutParams(MATCH, WRAP));
        grid(list, l, 3, 14);
        View gap = new View(a);
        list.addView(gap, new LinearLayout.LayoutParams(MATCH, k(10)));
        if (now != Wall.OFF) toggle("Keep it while driving", sp().getBoolean("wallDrive", false) ? "The road and your car stay hidden. Easiest on the unit" : "Now it shows after a minute parked, and the road returns when you move", "wallDrive", false, a::wallCheck);
        row("Light or dark", MainActivity.THEME_NAMES[a.themeMode()], a::pickTheme);
    }

    private SharedPreferences sp() { return a.sp; }

    // ------------------------------------------------------------------ car data

    private View carCard() {
        Look L = a.look;
        LinearLayout c = card();
        liveState = text("", 24, L.text, true);
        c.addView(liveState);
        liveBox = col();
        liveBox.setPadding(0, k(8), 0, 0);
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(liveBox);
        c.addView(sv, a.port ? new LinearLayout.LayoutParams(MATCH, k(330)) : lp(MATCH, 0, 1f));
        TextView b = button(a.car.finding ? "Stop looking" : "Find it for me", !a.car.finding, this::find);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(MATCH, k(64));
        bl.topMargin = k(12);
        c.addView(b, bl);
        carChanged();
        return c;
    }

    private String shownState = "";

    /** New readings: only the numbers are touched, not the page. */
    /** New readings, or a new speed. */
    // ------------------------------------------------------------------ the car in 3D

    private void car3dPage(LinearLayout root, LinearLayout head) {
        final Look L = a.look;
        head.addView(new View(a), lp(0, 1, 1f));
        final TextView lamps = key("Lights off");
        doorsTv = key("Open everything");
        head.addView(lamps, new LinearLayout.LayoutParams(WRAP, k(52)));
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(WRAP, k(52));
        dl.leftMargin = k(12);
        head.addView(doorsTv, dl);
        final FrameLayout stage = new FrameLayout(a);
        root.addView(stage, lp(MATCH, 0, 1f));
        TextView how = text(a.openDoors() != null ? "Its doors follow your car. Turn it with a finger, tap a door to open it" : "Turn it with a finger, tap a door, the boot or the bonnet to open it", 18, L.text2, false);
        how.setGravity(Gravity.CENTER);
        root.addView(how, new LinearLayout.LayoutParams(MATCH, k(40)));
        list = null;
        listScroll = null;
        FrameLayout.LayoutParams f = new FrameLayout.LayoutParams(MATCH, MATCH);
        f.setMargins(k(32), k(8), k(32), k(14));
        a.page.removeAllViews();
        a.page.addView(root, f);
        // the picture has its own layer in the window: it goes in once the page stands still
        a.ui.postDelayed(() -> {
            if (top() != CAR3D || car3d != null || stage.getParent() == null) return;
            final Car3DView v = new Car3DView(a);
            car3d = v;
            stage.addView(v, new FrameLayout.LayoutParams(MATCH, MATCH));
            v.changed = () -> { if (car3d == v) doorsTv.setText(v.anyOpen() ? "Shut everything" : "Open everything"); };
            v.changed.run();
            doorsTv.setOnClickListener(x -> { v.all(!v.anyOpen()); v.changed.run(); });
            lamps.setOnClickListener(x -> { v.lights(!v.lit()); lamps.setText(v.lit() ? "Lights off" : "Lights on"); });
        }, 300);
    }

    private TextView key(String s) {
        TextView t = text(s, 18, a.look.text, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(k(22), 0, k(22), 0);
        t.setBackground(a.look.slot(k(26)));
        return t;
    }

    private void drop3d() {
        if (car3d == null) return;
        ViewGroup p = (ViewGroup) car3d.getParent();
        if (p != null) p.removeView(car3d);
        car3d = null;
        doorsTv = null;
    }

    void sportChanged() { if (sport != null) sport.update(); }

    static final int[] REDS = {4000, 4500, 5000, 5500, 6000, 6500, 7000, 7500, 8000};

    private void pickRed() {
        String[] n = new String[REDS.length];
        int now = -1;
        for (int i = 0; i < n.length; i++) { n[i] = REDS[i] + " rpm"; if (REDS[i] == a.sp.getInt("sportRed", 6000)) now = i; }
        new AlertDialog.Builder(a, a.dlg()).setTitle("Where the red begins").setSingleChoiceItems(n, now, (d, w) -> {
            d.dismiss();
            a.sp.edit().putInt("sportRed", REDS[w]).apply();
        }).setNegativeButton("Cancel", null).show();
    }

    void carChanged() {
        sportChanged();
        if (car3d != null) { car3d.carSaid(); car3d.changed.run(); }
        if (top() == HEALTH) { String h = healthKey(); if (!h.equals(shownHealth)) refresh(); }
        if (top() == RAW && rawTv != null) {
            StringBuilder b = new StringBuilder();
            synchronized (a.car.raw) { for (String s : a.car.raw) b.insert(0, s + "\n"); }
            rawTv.setText(b.length() == 0 ? "Nothing yet. Open a door or switch the lights on." : b);
        }
        if (liveBox == null) return;
        String st = a.car.source() == CarLink.OFF && !a.car.finding && a.car.state.equals("Off") ? "Not connected" : a.car.state;
        MainActivity.setT(liveState, st);
        String key = a.car.finding + "" + a.car.live;
        if (!key.equals(shownState)) { shownState = key; refresh(); }
        int n = 0;
        n = value(n, "Doors", a.car.live ? doors() : null);
        for (int i = 0; i < MainActivity.TILE_KEYS.length; i++) {
            String v = MainActivity.carValue(MainActivity.TILE_KEYS[i], a.car.values.get(MainActivity.TILE_KEYS[i]));
            if (v != null) n = value(n, CarCodec.NAMES[MainActivity.TILE_KEYS[i]], v + " " + MainActivity.TILE_UNITS[i]);
        }
        for (int i : new int[]{CarCodec.HANDBRAKE, CarCodec.REVERSE, CarCodec.LIGHTS})
            if (a.car.values.known(i)) n = value(n, CarCodec.NAMES[i], a.car.values.on(i) ? "On" : "Off");
        while (liveBox.getChildCount() > n) liveBox.removeViewAt(liveBox.getChildCount() - 1);
    }

    private String doors() { String d = a.openDoors(); return d == null ? "Not read" : d.isEmpty() ? "All closed" : d; }

    private int value(int i, String name, String v) {
        if (v == null) return i;
        if (i >= liveBox.getChildCount()) fact(liveBox, "", "");
        LinearLayout r = (LinearLayout) liveBox.getChildAt(i);
        MainActivity.setT((TextView) r.getChildAt(0), name);
        MainActivity.setT((TextView) r.getChildAt(1), v);
        return i + 1;
    }

    private void find() {
        if (a.car.finding) { a.car.stop(); a.car.say("Off"); a.car.start(); refresh(); return; }
        if (a.lastSpeed > 1.4f) { a.toast("Do this parked"); return; }
        new AlertDialog.Builder(a, a.dlg())
                .setTitle("Look for your car")
                .setMessage("CarDash listens on this unit's serial lines for a CAN box, then tries any OBD-II plug on a USB cable or paired in Bluetooth settings.\n\n"
                        + "Do it parked with the ignition on, and open and shut a door while it looks: some boxes only speak when something changes.\n\n"
                        + "If this unit's own software already uses the CAN box, the two share what the box says. If steering wheel buttons or the reversing camera "
                        + "start missing, turn car data off here and they come back.")
                .setPositiveButton("Start", (d, w) -> {
                    if (!a.car.mayUseBluetooth()) a.requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, MainActivity.REQ_BT);
                    else a.car.find();
                    refresh();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void carRows() {
        final CarLink c = a.car;
        final boolean box = c.source() == CarLink.BOX, plug = c.source() == CarLink.OBD;
        row("OBD-II plug", plug ? "In use. " + (c.make == null ? "Works with any car made since about 2008" : "Car recognised: " + makeName(c.make))
                : "Works with nearly any car. Over Bluetooth, or on a USB cable", this::pickPlug);
        row("CAN box type", box ? c.savedProfile().name : "Chosen automatically when a box is found", this::pickBox);
        row("Teach it a door", box && c.live ? "For a box CarDash can hear but doesn't know: open a door and it finds the signal" : "Needs a CAN box that is connected",
                box && c.live ? this::teach : null);
        row("Load a box file", "From Internal storage/cardash, named something.box.txt", this::pickFile);
        if (plug) row("Make of car", a.sp.getString("carMake", "").isEmpty() ? "Automatic" : makeName(a.sp.getString("carMake", "")), this::pickMake);
        toggle("Swap left and right", "If the wrong side's door shows", "carSwap", false, a::renderCar);
        row("Raw data", "Every message as it arrives", () -> open(RAW));
        if (c.source() != CarLink.OFF) row("Turn car data off", null, () -> { c.turnOff(); a.renderCar(); refresh(); });
        row("CarDash only reads", "A box is only listened to. A plug is asked for standard readings, like any scan tool. No setting in your car can change.", null);
    }

    static final String[] MAKE_KEYS = {"", "toyota", "hyundai", "honda", "nissan", "subaru", "gm", "ford", "chrysler", "other"};
    static final String[] MAKE_NAMES = {"Automatic", "Toyota or Lexus", "Hyundai or Kia", "Honda", "Nissan", "Subaru", "Holden, Chevrolet or GM", "Ford", "Chrysler, Dodge or Jeep", "Another make"};

    static String makeName(String key) {
        for (int i = 0; i < MAKE_KEYS.length; i++) if (MAKE_KEYS[i].equals(key)) return MAKE_NAMES[i];
        return key;
    }

    private void pickMake() {
        new AlertDialog.Builder(a, a.dlg()).setTitle("Make of car")
                .setItems(MAKE_NAMES, (d, w) -> { a.sp.edit().putString("carMake", MAKE_KEYS[w]).apply(); a.car.makeChanged(); })
                .setNegativeButton("Cancel", null).show();
    }

    private void pickPlug() {
        final List<android.hardware.usb.UsbDevice> u = UsbLine.all(a, null);
        if (u.isEmpty() && !a.car.mayUseBluetooth()) { a.requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, MainActivity.REQ_BT); return; }
        final List<BluetoothDevice> l = a.car.plugs(false);
        AlertDialog.Builder b = new AlertDialog.Builder(a, a.dlg()).setTitle("Which one is the plug?")
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Bluetooth settings", (d, w) -> a.startSafe(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
        if (l.isEmpty() && u.isEmpty()) { b.setMessage("Bluetooth plug: nothing is paired yet, or Bluetooth is off. Pair it first (its code is usually 1234 or 0000), then come back.\n\nUSB plug: connect its cable to this unit, then come back."); b.show(); return; }
        final int cables = u.size();
        String[] n = new String[cables + l.size()];
        for (int i = 0; i < cables; i++) n[i] = "USB cable (" + UsbLine.CHIPS[UsbLine.kind(u.get(i).getVendorId(), u.get(i).getProductId())] + ")";
        for (int i = 0; i < l.size(); i++) n[cables + i] = l.get(i).getName() == null ? l.get(i).getAddress() : l.get(i).getName();
        b.setItems(n, (d, w) -> { a.car.usePlug(w < cables ? UsbLine.id(u.get(w)) : l.get(w - cables).getAddress()); refresh(); }).show();
    }

    private void pickBox() {
        if (a.car.source() != CarLink.BOX) { a.toast("Find the box first"); return; }
        final List<CarCodec.Profile> l = new ArrayList<>();
        for (String x : CarCodec.boxKeys()) l.add(CarCodec.builtIn(x));
        if (a.sp.contains("carOwn")) try { l.add(CarCodec.parse("own", a.sp.getString("carOwn", ""))); } catch (IllegalArgumentException ignored) { }
        String[] n = new String[l.size()];
        for (int i = 0; i < n.length; i++) n[i] = l.get(i).name;
        new AlertDialog.Builder(a, a.dlg()).setTitle("CAN box type").setItems(n, (d, w) -> a.car.useProfile(l.get(w)))
                .setNegativeButton("Cancel", null).show();
    }

    private void pickFile() {
        final List<File> f = CarLink.files();
        if (f.isEmpty()) {
            new AlertDialog.Builder(a, a.dlg()).setTitle("No box files found")
                    .setMessage("Put a text file named like mybox.box.txt in Internal storage/cardash. It says which message holds what, one per line:\n\n"
                            + "name = My box\nframe = 2E\nbaud = 38400\ndoor_fl = 41 sub 01 byte 1 mask 01\nfuel_litres = 41 sub 02 byte 12\n\n"
                            + "If a file is there already, CarDash may not have storage access: turn on diagnostic logs once to grant it.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        String[] n = new String[f.size()];
        for (int i = 0; i < n.length; i++) n[i] = f.get(i).getName();
        new AlertDialog.Builder(a, a.dlg()).setTitle("Load a box file").setItems(n, (d, w) -> {
            try {
                CarCodec.Profile p = CarLink.fromFile(f.get(w));
                a.car.keep(p);
                a.toast("Loaded " + p.name + ", " + p.signals.size() + " readings");
            } catch (Exception e) {
                new AlertDialog.Builder(a, a.dlg()).setTitle("That file didn't load").setMessage(String.valueOf(e.getMessage())).setPositiveButton("OK", null).show();
            }
        }).setNegativeButton("Cancel", null).show();
    }

    static final int[] TEACH = {CarCodec.DOOR_FL, CarCodec.DOOR_FR, CarCodec.DOOR_RL, CarCodec.DOOR_RR, CarCodec.BOOT, CarCodec.BONNET, CarCodec.HANDBRAKE, CarCodec.REVERSE, CarCodec.LIGHTS};

    private void teach() {
        if (a.lastSpeed > 1.4f) { a.toast("Do this parked"); return; }
        String[] n = new String[TEACH.length];
        for (int i = 0; i < n.length; i++) n[i] = CarCodec.NAMES[TEACH[i]];
        new AlertDialog.Builder(a, a.dlg()).setTitle("What should it learn?").setItems(n, (d, w) -> {
            CarCodec.Teacher t = new CarCodec.Teacher();
            a.car.teacher = t;
            step(t, TEACH[w], 0);
        }).setNegativeButton("Cancel", null).show();
    }

    private void step(final CarCodec.Teacher t, final int key, final int n) {
        String name = CarCodec.NAMES[key].toLowerCase(Locale.US);
        boolean sw = key == CarCodec.HANDBRAKE || key == CarCodec.REVERSE || key == CarCodec.LIGHTS;
        String off = sw ? "Leave the " + name + " off" : "Shut the " + name, on = sw ? "Put the " + name + " on" : "Open the " + name;
        String[] msg = {off + " and wait ten seconds, so CarDash learns what changes anyway. Then press Next.",
                on + ", wait three seconds, then press Next.", (sw ? "Take it off again" : "Shut it again") + ", wait three seconds, then press Next."};
        new AlertDialog.Builder(a, a.dlg()).setTitle("Step " + (n + 1) + " of 3").setMessage(msg[n]).setCancelable(false)
                .setPositiveButton("Next", (d, w) -> {
                    if (n == 0) { t.opened(); step(t, key, 1); }
                    else if (n == 1) { t.shut(); step(t, key, 2); }
                    else { a.car.teacher = null; learned(t.result(key), key); }
                })
                .setNegativeButton("Stop", (d, w) -> a.car.teacher = null).show();
        if (n == 1) t.opened();
        if (n == 2) t.shut();
    }

    private void learned(List<CarCodec.Signal> found, int key) {
        if (found.isEmpty()) {
            new AlertDialog.Builder(a, a.dlg()).setTitle("Nothing changed")
                    .setMessage("The box didn't say anything different while that was " + (key <= CarCodec.BONNET ? "open" : "on") + ". It may not pass it on. You can try once more.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        CarCodec.Profile now = a.car.savedProfile(), p = CarCodec.parse("own", now.text());
        p.baud = a.sp.getInt("carBaud", p.baud);
        if (!p.name.startsWith("Taught")) p.name = "Taught by you";
        for (int i = p.signals.size() - 1; i >= 0; i--) if (p.signals.get(i).key == key) p.signals.remove(i);
        p.signals.add(found.get(0));
        a.car.keep(p);
        a.toast(CarCodec.NAMES[key] + " learned" + (found.size() > 1 ? ". " + found.size() + " signals fit; if the wrong one was picked, teach it again" : ""));
    }

    private void rawRows() {
        rawTv = text("", 18, a.look.text, false);
        rawTv.setTypeface(android.graphics.Typeface.MONOSPACE);
        rawTv.setPadding(0, k(12), 0, k(12));
        list.addView(rawTv);
        carChanged();
    }

    // ------------------------------------------------------------------ trips

    private LinearLayout tripBox;

    void tripChanged() { if (top() == TRIPS && tripBox != null) { tripBox.removeAllViews(); tripFacts(); } }

    private static long midnight(int daysBack) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(java.util.Calendar.HOUR_OF_DAY, 0);
        c.set(java.util.Calendar.MINUTE, 0);
        c.set(java.util.Calendar.SECOND, 0);
        c.set(java.util.Calendar.MILLISECOND, 0);
        c.add(java.util.Calendar.DAY_OF_MONTH, -daysBack);
        return c.getTimeInMillis();
    }

    private String money(double v) { return a.sp.getString("currency", "$") + String.format(Locale.US, "%,.2f", v); }

    private View tripCard() {
        LinearLayout c = card();
        tripBox = col();
        c.addView(tripBox);
        c.addView(new View(a), lp(1, a.port ? k(16) : 0, a.port ? 0 : 1f));
        c.addView(button("Where the car stands", a.spot() != null, this::showPlace), new LinearLayout.LayoutParams(MATCH, k(64)));
        tripFacts();
        return c;
    }

    private void tripFacts() {
        TripLog l = a.trips();
        TripLog.Trip t = l.cur != null && l.cur.m >= TripLog.MIN_M ? l.cur : null;
        tripBox.addView(text(t != null ? "This trip" : a.tripsOn() ? "Waiting to drive off" : "Trips are off", 26, a.look.text, true));
        if (t != null) {
            fact(tripBox, "Distance", a.farText(t.m));
            fact(tripBox, "Time", MainActivity.lasted(t.end - t.start));
        }
        double[] d = l.since(midnight(0)), w = l.since(midnight(6)), m = l.since(midnight(29));
        fact(tripBox, "Today", a.farText(d[0]));
        fact(tripBox, "Last 7 days", a.farText(w[0]));
        fact(tripBox, "Last 30 days", a.farText(m[0]));
        double per = l.costPerKm();
        if (!Double.isNaN(per)) fact(tripBox, "Fuel, 30 days", "About " + money(m[0] / 1000 * per));
    }

    private void tripRows() {
        final TripLog l = a.trips();
        toggle("Log my trips", "Keeps counting while maps or music is in front, with a small notification", a.look.text2, a.tripsOn(), on -> {
            if (on && a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
                a.toast("Allow location first, then turn this on");
                return;
            }
            a.sp.edit().putBoolean("trips", on).apply();
            TripService.sync(a);
            a.renderCar();
        });
        if (!l.trips.isEmpty()) row("Your driving", "Week by week: distance, fuel cost and how smooth it was", () -> open(WEEKS));
        toggle("Keep my routes", "Drives each trip again on a map, with your speed. The last " + TripLog.ROUTES + ", on this unit only", a.look.text2, a.sp.getBoolean("routes", false), on -> {
            a.sp.edit().putBoolean("routes", on).apply();
            l.keepRoutes = on;
            if (!on && l.routes() > 0) new AlertDialog.Builder(a, a.dlg()).setTitle("Delete the routes kept so far?")
                    .setPositiveButton("Delete", (d, w) -> l.clearRoutes()).setNegativeButton("Keep", null).show();
        });
        if (l.trips.isEmpty()) {
            row("No trips yet", "A trip starts when you drive off and ends after ten minutes parked", null);
        } else {
            double per = l.costPerKm();
            java.text.SimpleDateFormat day = new java.text.SimpleDateFormat("EEE d MMM, ", Locale.getDefault());
            java.text.DateFormat hm = android.text.format.DateFormat.getTimeFormat(a);
            for (int i = l.trips.size() - 1, n = 0; i >= 0 && n < 30; i--, n++) {
                final TripLog.Trip t = l.trips.get(i);
                java.util.Date s = new java.util.Date(t.start);
                String note = a.farText(t.m) + " in " + MainActivity.lasted(t.end - t.start) + (Double.isNaN(per) ? "" : ", about " + money(t.m / 1000 * per) + " of fuel");
                row(day.format(s) + hm.format(s), note, () -> showTrip(t));
            }
            row("Delete all trips", "Fill-ups and service reminders stay", () -> new AlertDialog.Builder(a, a.dlg()).setTitle("Delete all trips?")
                    .setMessage("This can't be undone.").setPositiveButton("Delete", (d, w) -> { l.clearTrips(); a.renderCar(); refresh(); }).setNegativeButton("Cancel", null).show());
        }
        row("What is kept", "Times, distances and speeds, and the last place the car stood. " + (l.keepRoutes ? "Your routes too, as you chose." : "Not the route.") + " It never leaves this unit.", null);
    }

    private void showTrip(TripLog.Trip t) {
        float f = a.mph() ? 2.23694f : 3.6f;
        java.text.DateFormat hm = android.text.format.DateFormat.getTimeFormat(a);
        int score = t.corners < 0 ? -1 : TripLog.score(t.m, t.brakes + t.starts + t.corners);
        AlertDialog.Builder box = new AlertDialog.Builder(a, a.dlg()).setTitle(a.farText(t.m));
        final TripLog.Track way = a.trips().route(t);
        if (way != null) box.setNeutralButton("Replay it on the map", (d, w) -> showRoute(t, way));
        box.setMessage(hm.format(new java.util.Date(t.start)) + " to " + hm.format(new java.util.Date(t.end)) + "\n\nMoving: " + MainActivity.lasted(t.movingMs)
                        + "\nAverage: " + Math.round(t.avg() * f) + " " + a.unitName() + "\nTop speed: " + Math.round(t.max * f) + " " + a.unitName()
                        + (score < 0 ? "" : "\nSmoothness: " + score + " of 100" + (score == 100 ? "" : " (" + hard(t.brakes, t.starts, t.corners) + ")")))
                .setPositiveButton("Close", null).show();
    }

    private static String some(int n, String one, String more) { return n == 0 ? "" : n + " " + (n == 1 ? one : more); }

    /** "2 hard stops, 1 quick corner" */
    private static String hard(int brakes, int starts, int corners) {
        StringBuilder b = new StringBuilder();
        for (String s : new String[]{some(brakes, "hard stop", "hard stops"), some(starts, "hard start", "hard starts"), some(corners, "quick corner", "quick corners")})
            if (!s.isEmpty()) b.append(b.length() == 0 ? "" : ", ").append(s);
        return b.length() == 0 ? "nothing hard" : b.toString();
    }

    /** The trip driven again, over the whole screen. */
    private void showRoute(TripLog.Trip t, TripLog.Track way) {
        android.app.Dialog d = new android.app.Dialog(a, android.R.style.Theme_Material_NoActionBar_Fullscreen);
        LinearLayout c = col();
        c.setBackgroundColor(a.look.bg);
        c.setPadding(k(28), k(16), k(28), k(24));
        LinearLayout top = new LinearLayout(a);
        top.setGravity(android.view.Gravity.CENTER_VERTICAL);
        top.addView(text(a.farText(t.m) + " in " + MainActivity.lasted(t.end - t.start), 30, a.look.text, true), new LinearLayout.LayoutParams(0, WRAP, 1));
        TextView close = text("Close", 24, a.look.accent, true);
        close.setPadding(k(28), k(14), k(12), k(14));
        close.setOnClickListener(x -> d.dismiss());
        top.addView(close);
        c.addView(top);
        ReplayView v = new ReplayView(a, way, t.start);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, 0, 1);
        p.topMargin = k(10);
        c.addView(v, p);
        d.setContentView(c);
        d.show();
        android.view.Window w = d.getWindow();
        if (w != null) w.getDecorView().setSystemUiVisibility(a.getWindow().getDecorView().getSystemUiVisibility());
        v.play(true);
    }

    // ------------------------------------------------------------------ your driving, week by week

    private int measure, week = 7;                            // 0 distance, 1 fuel cost, 2 smoothness

    private View weeksCard() {
        LinearLayout c = card();
        double m = 0;
        int b = 0, s = 0, q = 0;
        long from = midnight(29);
        java.util.List<TripLog.Trip> all = new ArrayList<>(a.trips().trips);
        if (a.trips().cur != null) all.add(a.trips().cur);
        for (TripLog.Trip t : all) if (t.start >= from && t.corners >= 0) { m += t.m; b += t.brakes; s += t.starts; q += t.corners; }
        int score = TripLog.score(m, b + s + q);
        c.addView(text(score < 0 ? "Not enough yet" : score >= 90 ? "Very smooth" : score >= 75 ? "Smooth" : score >= 50 ? "A bit brisk" : "Hard on the car", 26, a.look.text, true));
        if (score >= 0) {
            LinearLayout r = new LinearLayout(a);
            r.setGravity(Gravity.BOTTOM);
            TextView n = text("" + score, 92, a.look.text, false);
            n.setTypeface(a.getResources().getFont(R.font.num_medium));
            n.setIncludeFontPadding(false);
            r.addView(n);
            TextView of = text("of 100, last 30 days", 19, a.look.text2, false);
            of.setPadding(k(12), 0, 0, k(12));
            r.addView(of);
            r.setPadding(0, k(12), 0, k(8));
            c.addView(r);
            fact(c, "Hard stops", "" + b);
            fact(c, "Hard starts", "" + s);
            fact(c, "Quick corners", "" + q);
        }
        TextView t = text(score < 0 ? "The score shows after a few kilometres. Trips from before this version have none." : "An estimate from GPS, once a second. Braking for someone else counts too.", 17, a.look.text2, false);
        t.setPadding(0, k(12), 0, 0);
        c.addView(t);
        return c;
    }

    private void weeksRows() {
        final TripLog l = a.trips();
        final double per = l.costPerKm();
        final TripLog.Week[] w = l.weeks(8, TripService.now());
        if (measure == 1 && Double.isNaN(per)) measure = 0;
        LinearLayout tabs = new LinearLayout(a);
        String[] names = {"Distance", "Fuel cost", "Smoothness"};
        for (int i = 0; i < 3; i++) {
            final int n = i;
            LinearLayout.LayoutParams p = lp(0, k(56), 1f);
            p.rightMargin = k(10);
            tabs.addView(button(names[i], measure == i, () -> {
                if (n == 1 && Double.isNaN(per)) { a.toast("Fuel cost shows after two full tanks, in Car care"); return; }
                measure = n;
                refresh();
            }), p);
        }
        tabs.setPadding(0, k(14), 0, k(6));
        list.addView(tabs);
        double[] v = new double[8];
        String[] top = new String[8], under = new String[8];
        java.text.SimpleDateFormat day = new java.text.SimpleDateFormat("d MMM", Locale.getDefault());
        for (int i = 0; i < 8; i++) {
            under[i] = i == 7 ? "Now" : day.format(new java.util.Date(w[i].start));
            int s = w[i].score();
            v[i] = measure == 0 ? w[i].m : measure == 1 ? w[i].m / 1000 * per : s < 0 ? Double.NaN : s;
            top[i] = measure == 0 ? a.farText(w[i].m) : measure == 1 ? money(v[i]) : "" + s;
        }
        BarsView bars = new BarsView(a, i -> { week = i; refresh(); });
        bars.show(v, top, under, measure == 2 ? 100 : 0, week, a.look);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, k(250));
        p.rightMargin = k(12);
        list.addView(bars, p);
        TripLog.Week x = w[week];
        String when = week == 7 ? "This week" : "Week from " + under[week];
        row(when, x.trips == 0 ? "No trips" : some(x.trips, "trip", "trips") + ", " + a.farText(x.m) + ", " + MainActivity.lasted(x.movingMs) + " moving" + (Double.isNaN(per) ? "" : ", about " + money(x.m / 1000 * per) + " of fuel"), null);
        if (x.score() >= 0) row("Smoothness " + x.score() + " of 100", hard(x.brakes, x.starts, x.corners), null);
        TripLog.Trip far = null;
        for (TripLog.Trip t : l.trips) if (far == null || t.m > far.m) far = t;
        if (far != null) { final TripLog.Trip f = far; row("Longest trip", a.farText(far.m) + " on " + day.format(new java.util.Date(far.start)), () -> showTrip(f)); }
        if (!Double.isNaN(per)) row("About the fuel cost", "Every week is counted at your latest price and average use", null);
    }

    /** The screen stays in the car, so the place goes onto your phone: a code to scan. */
    private void showPlace() {
        final double[] p = a.spot();
        if (p == null) { a.toast(a.tripsOn() || a.parkOn() ? "No GPS yet" : "Turn parking on first"); return; }
        if (a.lastSpeed > 1.4f) { a.toast("Do this parked"); return; }
        final String at = String.format(Locale.US, "%.5f,%.5f", p[0], p[1]);
        new AlertDialog.Builder(a, a.dlg()).setTitle("Where the car stands").setView(code("https://maps.google.com/?q=" + at, "Code with the car's place", "Scan it with your phone to find the way back to the car."))
                .setPositiveButton("Close", null)
                .setNeutralButton("Open in maps", (d, w) -> a.startSafe(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + at + "?q=" + at))))
                .setNegativeButton("Forget it", (d, w) -> {
                    a.trips().forgetPlace();
                    TripService.park(a).lat = Double.NaN;
                    TripService.keep(a);
                    refresh();
                }).show();
    }

    /** A code for the phone's camera, with a line under it. */
    private View code(String what, String name, String note) {
        boolean[][] q = Qr.of(what);
        int n = q.length + 8;
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFFFFFFFF);
        for (int y = 0; y < q.length; y++) for (int x = 0; x < q.length; x++) if (q[y][x]) b.setPixel(x + 4, y + 4, 0xFF000000);
        int side = Math.max(1, k(300) / n) * n;
        ImageView v = new ImageView(a);
        v.setImageBitmap(android.graphics.Bitmap.createScaledBitmap(b, side, side, false));
        v.setContentDescription(name);
        LinearLayout c = col();
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(k(28), k(14), k(28), 0);
        c.addView(v, new LinearLayout.LayoutParams(side, side));
        TextView t = text(note, 19, a.look.text2, false);
        t.setPadding(0, k(14), 0, 0);
        c.addView(t);
        return c;
    }

    // ------------------------------------------------------------------ parking

    void parkChanged() { if (top() == PARK) refresh(); }

    private String clock(long t) { return android.text.format.DateFormat.getTimeFormat(a).format(new java.util.Date(t)); }

    private View parkCard() {
        LinearLayout c = card();
        Park p = TripService.park(a);
        double[] s = a.spot();
        String left = a.parkLine();
        boolean here = a.parkOn() && p.known();
        c.addView(text(left != null ? left : s == null ? a.parkOn() ? "Waiting to drive off" : "Parking is off" : !here ? "Your car's last place" : p.driving ? "Driving" : "Parked since " + clock(p.since), 26,
                left != null && p.left(TripService.now()) <= 10 ? a.look.warn : a.look.text, true));
        java.util.List<int[]> roads = s == null ? null : a.limitFeed.limits.around(s[0], s[1], ParkView.REACH * 1.8);
        if (roads != null && !roads.isEmpty()) {
            ParkView v = new ParkView(a);
            v.show(roads, s[0], s[1], a.look, k(26));
            LinearLayout.LayoutParams vl = a.port ? new LinearLayout.LayoutParams(MATCH, k(260)) : lp(MATCH, 0, 1f);
            vl.topMargin = vl.bottomMargin = k(14);
            c.addView(v, vl);
            c.addView(text("\u00a9 OpenStreetMap contributors, Overture Maps Foundation", 13, a.look.text2, false));
        } else {
            TextView t = text(s == null ? "CarDash notes the place each time you stop. It stays on this unit." : a.limitFeed.on() ? "No street map for this place yet." : "Turn on speed limits to see a street map here. It uses the same download.", 19, a.look.text2, false);
            t.setPadding(0, k(12), 0, 0);
            c.addView(t);
            c.addView(new View(a), lp(1, a.port ? k(16) : 0, a.port ? 0 : 1f));
        }
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(MATCH, k(64));
        bl.topMargin = k(12);
        c.addView(button("Get it on my phone", s != null, this::showPlace), bl);
        return c;
    }

    private void parkRows() {
        final Park p = TripService.park(a);
        toggle("Remember where I park", "Also while Android Auto or maps is in front, with a small notification", a.look.text2, a.parkOn(), on -> {
            if (on && a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
                a.toast("Allow location first, then turn this on");
                return;
            }
            a.sp.edit().putBoolean("park", on).apply();
            TripService.sync(a);
            refresh();
        });
        row("Parking timer", p.until == 0 ? "Off. Set how long you may stay" : a.parkLine() + ", until " + clock(p.until), this::pickParkTimer);
        if (p.until != 0) row("Put the time on my phone", "The unit sleeps with the ignition off, so let your phone remind you", this::showParkEvent);
        if (!a.limitFeed.on()) row("Street map", "Comes with speed limits. Off", () -> open(LIMITS));
        row("In a garage", "GPS is lost on the way in, so CarDash keeps the last place it was sure of", null);
        row("What is kept", "One place, the latest. It never leaves this unit, unless you scan the code.", null);
    }

    private void pickParkTimer() {
        if (a.lastSpeed > 1.4f) { a.toast("Do this parked"); return; }
        final int[] m = {0, 15, 30, 60, 90, 120, 180, 240, 480};
        new AlertDialog.Builder(a, a.dlg()).setTitle("How long may you park?")
                .setItems(new String[]{"No timer", "15 minutes", "30 minutes", "1 hour", "1 hour 30", "2 hours", "3 hours", "4 hours", "8 hours"}, (d, w) -> {
                    a.setParkTimer(m[w] == 0 ? 0 : TripService.now() + m[w] * 60_000L);
                    if (m[w] > 0) showParkEvent();
                }).setNegativeButton("Cancel", null).show();
    }

    private void showParkEvent() {
        long end = TripService.park(a).until;
        if (end == 0) return;
        new AlertDialog.Builder(a, a.dlg()).setTitle("Until " + clock(end))
                .setView(code(Park.event(end), "Code with a calendar entry", "Scan it with your phone's camera and save the entry. It starts ten minutes before your time is up."))
                .setPositiveButton("Close", null).show();
    }

    // ------------------------------------------------------------------ car care

    private double kmOut(double km) { return a.mph() ? km / 1.609344 : km; }
    private double kmIn(double d) { return a.mph() ? d * 1.609344 : d; }
    private String distUnit() { return a.mph() ? "mi" : "km"; }

    private View careCard() {
        final TripLog l = a.trips();
        LinearLayout c = card();
        String due = a.serviceDue();
        c.addView(text(due != null ? due : l.jobs.isEmpty() ? "No reminders yet" : "Nothing due", 26, due != null ? a.look.warn : a.look.text, true));
        fact(c, "Odometer", l.odo() < 0 ? "Not set" : String.format(Locale.US, "%,.0f %s", kmOut(l.odo()), distUnit()));
        double u = l.litresPer100(), per = l.costPerKm();
        if (!Double.isNaN(u)) {
            fact(c, "Fuel use", String.format(Locale.US, "%.1f L per 100 %s", a.mph() ? u * 1.609344 : u, distUnit()));
            if (!Double.isNaN(per)) fact(c, "Fuel cost", money(a.mph() ? per * 1.609344 : per) + " per " + distUnit());
        } else {
            TextView t = text("Fuel use shows after two full tanks.", 19, a.look.text2, false);
            t.setPadding(0, k(9), 0, 0);
            c.addView(t);
        }
        c.addView(new View(a), lp(1, a.port ? k(16) : 0, a.port ? 0 : 1f));
        c.addView(button("Add a fill-up", true, this::addFill), new LinearLayout.LayoutParams(MATCH, k(64)));
        return c;
    }

    private void careRows() {
        final TripLog l = a.trips();
        long now = System.currentTimeMillis();
        for (final TripLog.Job j : l.jobs) {
            int s = j.state(Math.max(0, l.odo()), now);
            String d = a.jobDue(j, now, false);
            row(j.name, Character.toUpperCase(d.charAt(0)) + d.substring(1), s > 0 ? a.look.warn : a.look.text2, () -> showJob(j));
        }
        row("Add a service reminder", "By distance, by months, or both", this::addJob);
        row("Set the odometer", l.odo() < 0 ? "Type in what your car shows. Reminders by distance need it" : a.tripsOn() ? "Counts on by itself from your trips" : "Turn trips on and it counts on by itself", () ->
                form("Odometer", new String[]{"Reading now (" + distUnit() + ")"}, new String[]{l.odo() < 0 ? "" : String.format(Locale.US, "%.0f", kmOut(l.odo()))}, null, (w, x) -> {
                    double v = num(w[0]);
                    if (v < 0) return "Type a number";
                    l.setOdo(kmIn(v));
                    return null;
                }));
        row("Currency sign", a.sp.getString("currency", "$"), () -> form("Currency sign", new String[]{"Sign, such as $ or £"}, new String[]{a.sp.getString("currency", "$")}, null, (w, x) -> {
            if (w[0].isEmpty() || w[0].length() > 4) return "One to four characters";
            a.sp.edit().putString("currency", w[0]).apply();
            return null;
        }));
        java.text.SimpleDateFormat day = new java.text.SimpleDateFormat("d MMM yyyy", Locale.getDefault());
        for (int i = l.fills.size() - 1, n = 0; i >= 0 && n < 20; i--, n++) {
            final TripLog.Fill f = l.fills.get(i);
            row(String.format(Locale.US, "%.1f L", f.litres) + (f.cost > 0 ? " for " + money(f.cost) : ""),
                    day.format(new java.util.Date(f.t)) + String.format(Locale.US, ", at %,.0f %s", kmOut(f.km), distUnit()) + (f.full ? ", full tank" : ""),
                    () -> new AlertDialog.Builder(a, a.dlg()).setTitle("Delete this fill-up?").setPositiveButton("Delete", (d, w) -> { l.removeFill(f); refresh(); })
                            .setNegativeButton("Cancel", null).show());
        }
    }

    /** @return what is wrong with the answers, or null when they are saved */
    interface Save { String save(String[] words, boolean tick); }

    private static double num(String s) { try { return Double.parseDouble(s.trim().replace(',', '.')); } catch (NumberFormatException e) { return -1; } }

    /** A few text boxes in a dialog. Labels that mention a sign or a name take letters, the others numbers. */
    private void form(String title, String[] labels, String[] start, String tick, final Save save) {
        if (a.lastSpeed > 1.4f) { a.toast("Do this parked"); return; }
        LinearLayout c = col();
        c.setPadding(k(28), k(10), k(28), 0);
        final android.widget.EditText[] e = new android.widget.EditText[labels.length];
        for (int i = 0; i < labels.length; i++) {
            c.addView(text(labels[i], 18, a.look.text2, false));
            e[i] = new android.widget.EditText(a);
            e[i].setSingleLine(true);
            e[i].setText(start[i]);
            e[i].setTextColor(a.look.text);
            e[i].setTextSize(TypedValue.COMPLEX_UNIT_PX, k(24));
            boolean words = labels[i].startsWith("Sign") || labels[i].startsWith("What");
            e[i].setInputType(words ? android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                    : android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
            c.addView(e[i], new LinearLayout.LayoutParams(MATCH, WRAP));
        }
        final android.widget.CheckBox box = tick == null ? null : new android.widget.CheckBox(a);
        if (box != null) {
            box.setText(tick);
            box.setChecked(true);
            box.setTextColor(a.look.text);
            box.setTextSize(TypedValue.COMPLEX_UNIT_PX, k(20));
            c.addView(box);
        }
        ScrollView sv = new ScrollView(a);
        sv.addView(c);
        final AlertDialog d = new AlertDialog.Builder(a, a.dlg()).setTitle(title).setView(sv).setPositiveButton("Save", null).setNegativeButton("Cancel", null).create();
        d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {       // stays open if something is missing
            String[] w = new String[e.length];
            for (int i = 0; i < w.length; i++) w[i] = e[i].getText().toString().trim();
            String wrong = save.save(w, box != null && box.isChecked());
            if (wrong != null) { a.toast(wrong); return; }
            d.dismiss();
            a.renderCar();
            refresh();
        });
    }

    private void addFill() {
        final TripLog l = a.trips();
        form("Add a fill-up", new String[]{"Litres", "Price paid", "Odometer (" + distUnit() + ")"},
                new String[]{"", "", l.odo() < 0 ? "" : String.format(Locale.US, "%.0f", kmOut(l.odo()))}, "I filled the tank right up", (w, full) -> {
            TripLog.Fill f = new TripLog.Fill();
            f.t = System.currentTimeMillis();
            f.litres = num(w[0]);
            f.cost = w[1].isEmpty() ? 0 : num(w[1]);
            f.km = kmIn(num(w[2]));
            f.full = full;
            if (f.litres <= 0) return "How many litres?";
            if (f.cost < 0) return "The price isn't a number";
            if (f.km < 0) return "What does the odometer show?";
            l.addFill(f);
            return null;
        });
    }

    private void addJob() {
        final String[] n = {"Oil and filter", "Tyres: rotate and check", "Brake fluid", "Air filter", "Registration", "Something else"};
        final int[] km = {10_000, 10_000, 0, 20_000, 0, 0}, mo = {12, 0, 24, 24, 12, 0};
        new AlertDialog.Builder(a, a.dlg()).setTitle("What should I remind you of?")
                .setItems(n, (d, i) -> editJob(null, i == n.length - 1 ? "" : n[i], km[i], mo[i])).setNegativeButton("Cancel", null).show();
    }

    private void editJob(final TripLog.Job old, String name, int km, int months) {
        final TripLog l = a.trips();
        String every = km == 0 ? "" : String.format(Locale.US, "%.0f", a.mph() ? Math.rint(kmOut(km) / 100) * 100 : km);
        form(old == null ? "New reminder" : "Change reminder", new String[]{"What", "Every how many " + distUnit() + " (your handbook says)", "Every how many months"},
                new String[]{name, every, months == 0 ? "" : "" + months}, null, (w, x) -> {
            int k = w[1].isEmpty() ? 0 : (int) Math.round(kmIn(num(w[1]))), m = w[2].isEmpty() ? 0 : (int) num(w[2]);
            if (w[0].isEmpty()) return "Give it a name";
            if (k < 0 || m < 0 || k + m == 0) return "Fill in a distance, months, or both";
            if (k > 0 && l.odo() < 0) return "Set the odometer first, or use months only";
            TripLog.Job j = old == null ? new TripLog.Job() : old;
            j.name = w[0];
            j.everyKm = k;
            j.everyMonths = m;
            if (old == null) { j.lastKm = Math.max(0, l.odo()); j.lastT = System.currentTimeMillis(); l.jobs.add(j); }
            l.saveJobs();
            return null;
        });
    }

    private void showJob(final TripLog.Job j) {
        final TripLog l = a.trips();
        new AlertDialog.Builder(a, a.dlg()).setTitle(j.name)
                .setItems(new String[]{"Done today", "It was done earlier", "Change it", "Delete it"}, (d, i) -> {
                    if (i == 0) { j.lastKm = Math.max(0, l.odo()); j.lastT = System.currentTimeMillis(); }
                    else if (i == 1) { earlier(j); return; }
                    else if (i == 2) { editJob(j, j.name, j.everyKm, j.everyMonths); return; }
                    else l.jobs.remove(j);
                    l.saveJobs();
                    a.renderCar();
                    refresh();
                }).setNegativeButton("Cancel", null).show();
    }

    private void earlier(final TripLog.Job j) {
        final TripLog l = a.trips();
        form("When was it last done?", new String[]{"Odometer then (" + distUnit() + ")", "Months ago"}, new String[]{String.format(Locale.US, "%.0f", kmOut(j.lastKm)), "0"}, null, (w, x) -> {
            double km = num(w[0]), m = num(w[1]);
            if (km < 0 || m < 0) return "Fill in both";
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.add(java.util.Calendar.MONTH, -(int) m);
            j.lastKm = kmIn(km);
            j.lastT = c.getTimeInMillis();
            l.saveJobs();
            return null;
        });
    }

    // ------------------------------------------------------------------ car health

    private String shownHealth = "";

    /** Everything this page shows, as one string: redrawn only when it differs. */
    private String healthKey() {
        Health.Report r = a.car.report;
        return a.car.live + "|" + a.car.checkNow + "|" + a.watch.now + "|" + (r == null ? "" : r.lamp + "" + r.stored + r.pending + a.car.reportAt)
                + MainActivity.carValue(CarCodec.COOLANT, a.car.values.get(CarCodec.COOLANT)) + "|" + MainActivity.carValue(CarCodec.VOLT, a.car.values.get(CarCodec.VOLT));
    }

    private View healthCard() {
        final CarLink car = a.car;
        final Health.Report r = car.report;
        Look L = a.look;
        shownHealth = healthKey();
        LinearLayout c = card();
        int w = a.watch.now;
        String bad = w != Health.FINE ? Health.TITLE[w] : a.faultLine();
        c.addView(text(bad != null ? bad : r == null ? car.live ? "Can't read faults" : "Not connected" : r.pending.isEmpty() ? "No faults" : "Nothing stored", 26, bad != null ? L.warn : L.text, true));
        if (w != Health.FINE) {
            TextView t = text(Health.HINT[w], 19, L.text2, false);
            t.setPadding(0, k(8), 0, k(4));
            c.addView(t);
        }
        if (r != null) fact(c, "Engine light", r.lamp ? "On" : "Off");
        String v = MainActivity.carValue(CarCodec.COOLANT, car.values.get(CarCodec.COOLANT));
        if (v != null) fact(c, "Coolant", v + " °C");
        v = MainActivity.carValue(CarCodec.VOLT, car.values.get(CarCodec.VOLT));
        if (v != null) fact(c, "Battery", v + " V");
        if (r != null) {
            long m = (android.os.SystemClock.elapsedRealtime() - car.reportAt) / 60_000;
            fact(c, "Checked", m < 1 ? "Just now" : m + " min ago");
        }
        c.addView(new View(a), lp(1, a.port ? k(16) : 0, a.port ? 0 : 1f));
        boolean plug = car.source() == CarLink.OBD;
        c.addView(plug ? button(car.checkNow ? "Checking…" : "Check now", car.live && !car.checkNow, () -> {
            if (!car.live) { a.toast("Not connected to the car"); return; }
            car.checkNow = true;
            refresh();
        }) : button("Set up a plug", true, () -> open(CAR)), new LinearLayout.LayoutParams(MATCH, k(64)));
        return c;
    }

    private void healthRows() {
        final Health.Report r = a.car.report;
        if (r == null) {
            row(a.car.source() == CarLink.OBD ? "Waiting for the car" : "This needs an OBD-II Bluetooth plug",
                    a.car.source() == CarLink.OBD ? a.car.live ? "It gives readings, but doesn't answer when asked for faults" : a.car.state
                            : "A small plug for the socket under the dashboard, the ELM327 kind. A CAN box doesn't pass fault codes on", null);
        } else if (r.stored.isEmpty() && r.pending.isEmpty()) {
            row(r.lamp ? "The engine light is on, but no code came through" : "The car reports no faults", r.lamp ? "Try Check now with the engine running" : "CarDash looks again every five minutes while you drive", null);
        }
        if (r != null) {
            for (String x : r.stored) fault(x, false);
            for (String x : r.pending) fault(x, true);
        }
        row("Heat and battery", "The island warns you if the engine gets too hot, the battery isn't charging, or it runs low. " + (a.car.live && a.car.values.known(CarCodec.COOLANT) ? "Watching now" : "Needs car data"), null);
        row("CarDash never clears codes", "That would also wipe what a mechanic needs to find the cause", null);
    }

    private void fault(final String code, boolean pending) {
        final String m = Health.meaning(code);
        int dot = m.indexOf(". ");
        final int u = Health.urgency(code);
        row(code + "  " + (dot > 0 ? m.substring(0, dot) : m), pending ? "Seen once, not confirmed yet" : Health.HOW_SOON[u], !pending && u == Health.NOW ? a.look.warn : a.look.text2, () ->
                new AlertDialog.Builder(a, a.dlg()).setTitle(code)
                        .setMessage(m + ".\n\n" + Health.HOW_SOON[u] + (pending ? "\n\nThe car has seen this once and is waiting to see it again before it stores it." : "")
                                + "\n\nA code says what the car noticed, not which part to replace.")
                        .setPositiveButton("Close", null).show());
    }

    // ------------------------------------------------------------------ routines

    private Routines.Rule rule;                 // the one being edited

    private static final String[] DAYS = {"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};

    private String clock(int minute) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(java.util.Calendar.HOUR_OF_DAY, minute / 60);
        c.set(java.util.Calendar.MINUTE, minute % 60);
        return android.text.format.DateFormat.getTimeFormat(a).format(c.getTime());
    }

    private String when(Routines.Rule r) {
        return r.when == Routines.PARK ? "I have parked for " + r.value + " min" : r.when == Routines.FAST ? "I drive faster than " + Math.round(kmOut(r.value)) + " " + a.unitName() : Routines.WHEN[r.when];
    }

    private String days(Routines.Rule r) {
        if (r.days == 127) return "Every day";
        if (r.days == 0b0111110) return "Weekdays";
        if (r.days == 0b1000001) return "Weekends";
        StringBuilder b = new StringBuilder();
        for (int i = 1; i <= 7; i++) if ((r.days >> i % 7 & 1) == 1) b.append(b.length() == 0 ? "" : ", ").append(DAYS[i % 7]);
        return b.length() == 0 ? "Never" : b.toString();
    }

    private String time(Routines.Rule r) { return r.from < 0 ? "Any time" : clock(r.from) + " to " + clock(r.to); }

    private String then(Routines.Act x) {
        switch (x.what) {
            case Routines.OPEN: return "Open " + a.labelOf(x.arg);
            case Routines.VOLUME: return "Set the volume to " + x.arg + "%";
            case Routines.LAYOUT: return "Switch to the " + x.arg + " dashboard";
            case Routines.SAY: return "Say \u201c" + x.arg + "\u201d";
            default: return Routines.THEN[x.what];
        }
    }

    private String steps(Routines.Rule r) {
        StringBuilder b = new StringBuilder();
        for (Routines.Act x : r.acts) { String t = then(x); b.append(b.length() == 0 ? t : ", then " + Character.toLowerCase(t.charAt(0)) + t.substring(1)); }
        return b.length() == 0 ? "Does nothing yet" : b.toString();
    }

    private View rulesCard() {
        LinearLayout c = card();
        c.addView(text("When this happens, do that", 26, a.look.text, true));
        TextView t = text("CarDash follows your routines by itself, also while maps or music is in front.", 19, a.look.text2, false);
        t.setPadding(0, k(12), 0, 0);
        c.addView(t);
        c.addView(new View(a), lp(1, a.port ? k(16) : 0, a.port ? 0 : 1f));
        c.addView(button("New routine", true, this::newRule), new LinearLayout.LayoutParams(MATCH, k(64)));
        return c;
    }

    private void rulesRows() {
        final Routines l = a.routines();
        if (l.rules.isEmpty()) row("No routines yet", "Start from an example with New routine, then change what you like", null);
        if (l.needsGps() && a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            row("Allow location", "Driving off, parking and speed come from the GPS", a.look.warn, () -> a.requestPermissions(
                    new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 1));
        for (final Routines.Rule r : l.rules) {
            String w = when(r), at = (r.from < 0 ? "" : ", " + time(r)) + (r.days == 127 ? "" : ", " + days(r).toLowerCase(Locale.getDefault()));
            toggle((r.when > Routines.FAST ? "When " + Character.toLowerCase(w.charAt(0)) + w.substring(1) : "When " + w) + at, steps(r), a.look.text2, r.on, on -> { r.on = on; a.saveRoutines(); refresh(); });
            LinearLayout x = (LinearLayout) list.getChildAt(list.getChildCount() - 1);
            x.getChildAt(1).setClickable(true);                  // the switch switches; the rest of the line opens the routine
            x.getChildAt(1).setOnClickListener(v -> { r.on = !r.on; a.saveRoutines(); refresh(); });
            x.setOnClickListener(v -> { rule = r; open(RULE); });
        }
    }

    private void newRule() {
        final String[] n = {"Start: open maps and play music", "Parked: pause music and start the screensaver", "Dark: turn the volume down a little", "Start from nothing"};
        new AlertDialog.Builder(a, a.dlg()).setTitle("New routine").setItems(n, (d, i) -> {
            Routines.Rule r = new Routines.Rule();
            if (i == 0) {
                r.acts.add(new Routines.Act(Routines.PLAY, ""));
                if (a.mapsPkg != null) r.acts.add(new Routines.Act(Routines.OPEN, a.mapsPkg));
            } else if (i == 1) {
                r.when = Routines.PARK;
                r.value = 2;
                r.acts.add(new Routines.Act(Routines.PAUSE, ""));
                r.acts.add(new Routines.Act(Routines.SAVER, ""));
            } else if (i == 2) {
                r.when = Routines.DARK;
                r.acts.add(new Routines.Act(Routines.VOLUME, "40"));
            }
            a.routines().rules.add(r);
            a.saveRoutines();
            rule = r;
            open(RULE);
        }).setNegativeButton("Cancel", null).show();
    }

    private View ruleCard() {
        LinearLayout c = card();
        final Routines.Rule r = rule;
        String w = when(r);
        c.addView(text("When " + (r.when > Routines.FAST ? Character.toLowerCase(w.charAt(0)) + w.substring(1) : w), 26, a.look.text, true));
        TextView t = text(steps(r) + ".", 20, a.look.text2, false);
        t.setPadding(0, k(12), 0, 0);
        c.addView(t);
        c.addView(new View(a), lp(1, a.port ? k(16) : 0, a.port ? 0 : 1f));
        c.addView(button("Try it now", !r.acts.isEmpty(), () -> { if (r.acts.isEmpty()) a.toast("Add a step first"); else a.run(r); }), new LinearLayout.LayoutParams(MATCH, k(64)));
        return c;
    }

    private void kept() { a.saveRoutines(); refresh(); }

    private void ruleRows() {
        final Routines.Rule r = rule;
        row("When", when(r), this::pickWhen);
        row("Time of day", time(r), () -> {
            if (r.from >= 0) { r.from = r.to = -1; kept(); return; }
            pickTime("From", 6 * 60, f -> pickTime("Until", 10 * 60, u -> { r.from = f; r.to = u; kept(); }));
        });
        row("Days", days(r), () -> {
            boolean[] on = new boolean[7];
            for (int i = 0; i < 7; i++) on[i] = (r.days >> i & 1) == 1;
            new AlertDialog.Builder(a, a.dlg()).setTitle("Days").setMultiChoiceItems(new java.text.DateFormatSymbols().getWeekdays().length == 8
                    ? java.util.Arrays.copyOfRange(new java.text.DateFormatSymbols().getWeekdays(), 1, 8) : DAYS, on, (d, i, x) -> on[i] = x)
                    .setPositiveButton("Save", (d, w) -> { r.days = 0; for (int i = 0; i < 7; i++) if (on[i]) r.days |= 1 << i; kept(); }).setNegativeButton("Cancel", null).show();
        });
        for (int i = 0; i < r.acts.size(); i++) {
            final int n = i;
            row((i == 0 ? "Then: " : "And: ") + then(r.acts.get(i)), "Tap to change or remove", () -> new AlertDialog.Builder(a, a.dlg()).setTitle(then(r.acts.get(n)))
                    .setItems(n == 0 ? new String[]{"Change it", "Remove it"} : new String[]{"Change it", "Remove it", "Do it earlier"}, (d, x) -> {
                        if (x == 0) { pickAct(n); return; }
                        Routines.Act was = r.acts.remove(n);
                        if (x == 2) r.acts.add(n - 1, was);
                        kept();
                    }).setNegativeButton("Cancel", null).show());
        }
        if (r.acts.size() < Routines.MOST) row("Add a step", r.acts.isEmpty() ? "What should happen?" : null, () -> pickAct(-1));
        row("Delete this routine", null, () -> { a.routines().rules.remove(r); a.saveRoutines(); back(); });
        if (r.when == Routines.PARK) row("Good to know", "If switching the ignition off also puts this unit to sleep, choose a short time or it won't get there", null);
    }

    private interface Minute { void at(int m); }

    private void pickTime(String title, int start, final Minute m) {
        android.app.TimePickerDialog d = new android.app.TimePickerDialog(a, a.dlg(), (v, h, x) -> m.at(h * 60 + x), start / 60, start % 60, android.text.format.DateFormat.is24HourFormat(a));
        d.setTitle(title);
        d.show();
    }

    private void pickWhen() {
        final Routines.Rule r = rule;
        new AlertDialog.Builder(a, a.dlg()).setTitle("When").setItems(Routines.WHEN, (d, w) -> {
            if (w == Routines.PARK) form("Parked", new String[]{"For how many minutes"}, new String[]{r.when == w ? "" + r.value : "2"}, null, (x, y) -> {
                double v = num(x[0]);
                if (v < 1 || v > 600) return "Between 1 and 600";
                r.when = w; r.value = (int) v;
                a.saveRoutines();
                return null;
            });
            else if (w == Routines.FAST) form("Speed", new String[]{"Faster than (" + a.unitName() + ")"}, new String[]{r.when == w ? "" + Math.round(kmOut(r.value)) : a.mph() ? "70" : "110"}, null, (x, y) -> {
                double v = num(x[0]);
                if (v < 10 || v > 300) return "Between 10 and 300";
                r.when = w; r.value = (int) Math.round(kmIn(v));
                a.saveRoutines();
                return null;
            });
            else { r.when = w; r.value = 0; kept(); }
        }).setNegativeButton("Cancel", null).show();
    }

    /** @param at the step to replace, or -1 for a new one */
    private void pickAct(final int at) {
        final Routines.Rule r = rule;
        final java.util.function.Consumer<Routines.Act> put = x -> { if (at < 0) r.acts.add(x); else r.acts.set(at, x); kept(); };
        new AlertDialog.Builder(a, a.dlg()).setTitle("What should happen?").setItems(Routines.THEN, (d, w) -> {
            if (w == Routines.OPEN) a.pickApp("Open which app?", null, false, p -> { if (p != null) put.accept(new Routines.Act(w, p)); });
            else if (w == Routines.VOLUME) {
                final String[] v = {"10", "20", "30", "40", "50", "60", "70", "80"}, n = new String[v.length];
                for (int i = 0; i < v.length; i++) n[i] = v[i] + "%";
                new AlertDialog.Builder(a, a.dlg()).setTitle("How loud?").setItems(n, (e, i) -> put.accept(new Routines.Act(w, v[i]))).show();
            } else if (w == Routines.LAYOUT) {
                final String[] n = new String[a.boards.size()];
                for (int i = 0; i < n.length; i++) n[i] = a.boards.get(i).name;
                new AlertDialog.Builder(a, a.dlg()).setTitle("Which dashboard?").setItems(n, (e, i) -> put.accept(new Routines.Act(w, n[i]))).show();
            } else if (w == Routines.SAY) form("Say something", new String[]{"What to say"}, new String[]{""}, null, (x, y) -> {
                if (x[0].isEmpty()) return "Type a few words";
                put.accept(new Routines.Act(w, x[0]));
                return null;
            });
            else put.accept(new Routines.Act(w, ""));
        }).setNegativeButton("Cancel", null).show();
    }

    // ------------------------------------------------------------------ voice control

    private View voiceCard() {
        LinearLayout c = card();
        boolean can = a.canHear();
        c.addView(text(can ? "This unit can listen" : "No speech service here", 26, can ? a.look.text : a.look.warn, true));
        TextView t = text(can ? "Tap the microphone on the app rail, then say one sentence in English."
                : "CarDash uses the unit's own speech service, and this unit doesn't have one. A speech app from its app store may add it.", 19, a.look.text2, false);
        t.setPadding(0, k(12), 0, 0);
        c.addView(t);
        c.addView(new View(a), lp(1, a.port ? k(16) : 0, a.port ? 0 : 1f));
        c.addView(can ? button("Try it", true, a::talk) : button("Look for a speech app", true, () -> {
            if (!a.tryStart(new Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=speech%20recognition&c=apps")))) a.toast("This unit has no app store");
        }), new LinearLayout.LayoutParams(MATCH, k(64)));
        return c;
    }

    private void voiceRows() {
        toggle("Microphone key on the app rail", "Listens only after you tap it, for one sentence", a.look.text2, a.sp.getBoolean("voiceKey", false), a::setVoiceKey);
        row("Music", "\u201cPlay music\u201d, \u201cnext song\u201d, \u201cturn it up\u201d, \u201cset the volume to 40\u201d", null);
        row("Getting there", "\u201cTake me home\u201d, \u201cnavigate to\u201d and an address", null);
        row("Apps and phone", "\u201cOpen\u201d and the app's name, \u201ccall\u201d and a number, \u201cread my message\u201d", null);
        row("Your car", "\u201cIs a door open?\u201d, \u201chow much fuel is left?\u201d, \u201chow far have I driven?\u201d", null);
        row("Internet and privacy", "The speech service may send your voice to its maker, unless it works offline. CarDash keeps no words", null);
    }

    // ------------------------------------------------------------------ your dashboard

    private View boardCard() {
        LinearLayout c = card();
        c.addView(text(a.board().name, 26, a.look.text, true));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, k(a.port ? 330 : 206));
        p.topMargin = k(18);
        c.addView(new BoardView(a, a.board(), a::saveBoards), p);
        TextView t = text(a.dashLayout() ? "The dash cam has the cards' place now. Turn it off to see this." : a.board().cards.size() > 1 ? "Drag a card in the picture to move it." : a.board().cards.isEmpty() ? "No cards: the road fills the screen." : "Turn on more cards in the list.",
                19, a.look.text2, false);
        t.setPadding(0, k(16), 0, 0);
        c.addView(t);
        c.addView(new View(a), lp(1, a.port ? k(16) : 0, a.port ? 0 : 1f));
        c.addView(a.dashLayout() ? button("Turn the dash cam off", true, () -> a.setLayoutMode(0)) : button("See it", true, this::close), new LinearLayout.LayoutParams(MATCH, k(64)));
        return c;
    }

    private void boardRows() {
        final Board b = a.board();
        for (final int c : b.cards) toggle(Board.CARDS[c], Board.ABOUT[c], a.look.text2, true, on -> { b.show(c, false); a.saveBoards(); });
        for (int i = 0; i < Board.CARDS.length; i++) {
            final int c = i;
            if (!b.has(c)) toggle(Board.CARDS[c], Board.ABOUT[c], a.look.text2, false, on -> {
                if (!b.show(c, true)) { a.toast("Three cards fit. Turn one off first"); return; }
                a.saveBoards();
            });
        }
        row("Speedometer", Board.SPEEDS[b.speed], () -> new AlertDialog.Builder(a, a.dlg()).setTitle("Speedometer")
                .setSingleChoiceItems(Board.SPEEDS, b.speed, (d, w) -> { d.dismiss(); b.speed = w; a.saveBoards(); }).setNegativeButton("Cancel", null).show());
        arrangeRows();
        for (int i = 0; i < a.boards.size(); i++) {
            final int n = i;
            final Board o = a.boards.get(i);
            if (o != b) row("Switch to " + o.name, cardNames(o), () -> a.useBoard(n));
        }
        if (a.boards.size() < Board.MOST) row("Save another dashboard", "Starts as a copy of this one. Routines and your voice can switch between them", () -> name("New dashboard", "", n -> {
            a.boards.add(new Board(n, b.speed, b.cards));
            a.saveBoards();
            a.useBoard(a.boards.size() - 1);
        }, null));
        row("Rename this one", null, () -> name("Rename", b.name, n -> {
            for (Routines.Rule r : a.routines().rules) for (Routines.Act x : r.acts) if (x.what == Routines.LAYOUT && x.arg.equalsIgnoreCase(b.name)) x.arg = n;
            a.saveRoutines();
            b.name = n;
            a.saveBoards();
        }, b));
        if (a.boards.size() > 1) row("Delete this one", null, () -> new AlertDialog.Builder(a, a.dlg()).setTitle("Delete " + b.name + "?").setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (d, w) -> { a.boards.remove(b); a.sp.edit().putInt("board", 0).apply(); a.saveBoards(); }).show());
    }

    /** Where the parts of the dashboard stand. The same for every saved dashboard. */
    private void arrangeRows() {
        if (!a.port) {
            row("Sides", MainActivity.SIDES[a.side()], () -> a.pick("Sides", MainActivity.SIDES, a.side(), "side"));
            if (!a.dashLayout()) row("Width of the cards", MainActivity.WIDTHS[a.cardWide()], () -> a.pick("Width of the cards", MainActivity.WIDTHS, a.cardWide(), "cardWide"));
        }
        row("Camera button", MainActivity.CAM_KEYS[a.camKeyAt()], () -> a.pick("Camera button", MainActivity.CAM_KEYS, a.camKeyAt(), "camKey"));
        row("A tap on the car", MainActivity.CAR_TAPS[a.carTap()], () -> a.pick("A tap on the car", MainActivity.CAR_TAPS, a.carTap(), "carTap"));
        toggle("Date", "At the top, above the cards", "showDate", true, a::arranged);
        toggle("GPS, memory and Wi-Fi", "The line at the bottom", "showStatus", true, a::arranged);
        row("App rail", "Which apps, and in which order", () -> open(RAIL));
    }

    // ------------------------------------------------------------------ the app rail

    private View railCard() {
        LinearLayout c = card();
        c.addView(text("App rail", 26, a.look.text, true));
        TextView t = text("The apps you use most, always on the screen. Tap one in the list to move it, change it or take it off.", 19, a.look.text2, false);
        t.setPadding(0, k(14), 0, k(20));
        c.addView(t);
        c.addView(new View(a), lp(1, 0, 1f));
        c.addView(button("Add an app", true, a::addDockApp), new LinearLayout.LayoutParams(MATCH, k(64)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, k(64));
        p.topMargin = k(12);
        c.addView(button("Back to the usual apps", false, a::resetDock), p);
        return c;
    }

    private void railRows() {
        List<Integer> l = new ArrayList<>();
        for (int i = 0; i < MainActivity.SLOTS; i++) { String p = a.sp.getString("dock" + i, null); if (p != null && a.installed(p)) l.add(i); }
        for (int i = 0; i < l.size(); i++) {
            final int slot = l.get(i);
            final boolean first = i == 0, last = i == l.size() - 1;
            final String name = a.labelOf(a.sp.getString("dock" + slot, ""));
            row(name, first ? "First" : last ? "Last" : null, () -> {
                final List<String> n = new ArrayList<>();
                final List<Runnable> r = new ArrayList<>();
                if (!first) { n.add(a.port ? "Move left" : "Move up"); r.add(() -> a.moveDock(slot, -1)); }
                if (!last) { n.add(a.port ? "Move right" : "Move down"); r.add(() -> a.moveDock(slot, 1)); }
                n.add("Change it to another app"); r.add(() -> a.pickDock(slot));
                n.add("Take it off"); r.add(() -> { a.sp.edit().remove("dock" + slot).apply(); a.buildDock(); });
                new AlertDialog.Builder(a, a.dlg()).setTitle(name).setItems(n.toArray(new String[0]), (d, w) -> r.get(w).run()).setNegativeButton("Cancel", null).show();
            });
        }
        row("Camera button", MainActivity.CAM_KEYS[a.camKeyAt()], () -> a.pick("Camera button", MainActivity.CAM_KEYS, a.camKeyAt(), "camKey"));
        toggle("Microphone", "Voice control", a.look.text2, a.sp.getBoolean("voiceKey", false), a::setVoiceKey);
        row("All apps and settings", "Always at the end", null);
    }

    private static String cardNames(Board b) {
        StringBuilder s = new StringBuilder();
        for (int c : b.cards) s.append(s.length() == 0 ? Board.CARDS[c] : ", " + Board.CARDS[c].toLowerCase(Locale.US));
        return s.length() == 0 ? "Just the road" : s.toString();
    }

    private void name(String title, String start, final java.util.function.Consumer<String> ok, final Board self) {
        form(title, new String[]{"What to call it, such as Work or Day trips"}, new String[]{start}, null, (x, y) -> {
            String n = Board.tidy(x[0]);
            if (n.isEmpty()) return "Type a name";
            int at = Board.find(a.boards, n);
            if (at >= 0 && a.boards.get(at) != self) return "You already have one called " + a.boards.get(at).name;
            ok.accept(n);
            return null;
        });
    }

    // ------------------------------------------------------------------ weather

    private boolean weatherRoad() { return a.weatherOn() && a.sp.getBoolean("weatherRoad", a.unit.tier != Unit.LIGHT); }

    private long weatherShown = -1;

    /** A new forecast came in while this page is open. */
    void weatherChanged() { if (top() == WEATHER && weatherShown != a.sky.at) refresh(); }

    private View weatherCard() {
        Look L = a.look;
        LinearLayout c = card();
        boolean on = a.weatherOn(), old = a.sky.old(System.currentTimeMillis());
        weatherShown = a.sky.at;
        String u = a.fahrenheit() ? "°F" : "°C";
        if (on && !old) {
            TextView t = text(a.degrees(a.sky.temp) + "°", 84, L.text, false);
            t.setTypeface(a.getResources().getFont(R.font.num_light));
            t.setIncludeFontPadding(false);
            c.addView(t);
            c.addView(text(a.weatherLine(), 24, a.sky.icy() ? L.warn : L.text, true));
            TextView n = text("High " + a.degrees(a.sky.high) + u + ", low " + a.degrees(a.sky.low) + u, 19, L.text2, false);
            n.setPadding(0, k(8), 0, 0);
            c.addView(n);
        } else {
            c.addView(text(on ? "Waiting for the weather" : "Weather is off", 26, L.text, true));
            TextView n = text(on ? "It needs internet, such as your phone's hotspot, and your place from GPS." : "Turn it on to see the forecast for where you are, on a card and on the road.", 19, L.text2, false);
            n.setPadding(0, k(12), 0, 0);
            c.addView(n);
        }
        c.addView(new View(a), lp(1, a.port ? k(16) : 0, a.port ? 0 : 1f));
        c.addView(text("Forecast by Open-Meteo.com", 16, L.text2, false));
        return c;
    }

    private void weatherRows() {
        final SharedPreferences sp = a.sp;
        final boolean on = a.weatherOn();
        toggle("Weather", "Sends your place, rounded to about 10 km, to open-meteo.com twice an hour", a.look.text2, on, a::setWeather);
        if (!on) return;
        if (!a.board().has(Board.WEATHER)) row("Put it on the dashboard", "Adds the weather card", () -> {
            if (!a.board().show(Board.WEATHER, true)) { a.toast("Three cards fit. Turn one off first"); open(BOARD); return; }
            a.saveBoards();
        });
        boolean road = weatherRoad();
        toggle("Weather on the road", a.unit.tier == Unit.LIGHT ? "Rain, snow, fog and a grey sky behind your car. It falls only while you drive, to spare this unit" : "Rain, snow, fog and a grey sky behind your car", a.look.text2, road, x -> {
            Runnable r = () -> { sp.edit().putBoolean("weatherRoad", x).apply(); a.renderWeather(); };
            if (x) ask("Weather on the road", Math.min(100, loadNow() + Unit.RAIN[a.unit.tier]), null, r); else r.run();
        });
        toggle("Fahrenheit", null, a.look.text2, a.fahrenheit(), x -> { sp.edit().putBoolean("fahrenheit", x).apply(); a.renderWeather(); });
        long now = System.currentTimeMillis();
        int i = a.sky.old(now) ? -1 : a.sky.index(now);
        if (i >= 0) for (int n = i + 1; n <= i + 12 && n < a.sky.hour.length; n += 2) {
            double r = a.sky.hourRain[n];
            row(a.hourText(a.sky.hour[n]), Weather.words(a.sky.hourCode[n]) + ", " + a.degrees(a.sky.hourTemp[n]) + "°" + (Double.isNaN(r) ? "" : ", " + Math.round(r) + "% chance of rain"), null);
        }
    }

    // ------------------------------------------------------------------ speed limits

    void limitsChanged() { if (top() == LIMITS) refresh(); }

    private View limitsCard() {
        LinearLayout c = card();
        boolean on = a.limitFeed.on();
        String[] head = {"Waiting for GPS", "Ready for this area", "Downloading this area", "No limits for this area yet", "Waiting for internet"};
        c.addView(text(on ? head[a.limitFeed.state] : "Speed limits are off", 26, a.look.text, true));
        TextView t = text("The road signs always count, not this. The limits come from an open map: many side streets have none, some are out of date, and changing limits such as school zones or roadworks are not in it.", 19, a.look.text2, false);
        t.setPadding(0, k(12), 0, 0);
        c.addView(t);
        c.addView(new View(a), lp(1, a.port ? k(16) : 0, a.port ? 0 : 1f));
        c.addView(text("\u00a9 OpenStreetMap contributors, Overture Maps Foundation", 16, a.look.text2, false));
        return c;
    }

    private void limitsRows() {
        final SharedPreferences sp = a.sp;
        boolean on = a.limitFeed.on();
        toggle("Show the speed limit", "A sign beside your speed. Your speed turns red when you are over", a.look.text2, on, a.limitFeed::turn);
        if (!on) return;
        final int[] by = {0, 3, 5, 10};
        final String[] n = new String[by.length];
        int cur = 1, now = sp.getInt("limitOver", 3);
        for (int i = 0; i < by.length; i++) { n[i] = by[i] == 0 ? "As soon as I am over" : "More than " + by[i] + " " + a.unitName() + " over"; if (by[i] == now) cur = i; }
        final int was = cur;
        row("Warn me", n[cur], () -> new AlertDialog.Builder(a, a.dlg()).setTitle("Warn me").setSingleChoiceItems(n, was, (d, w) -> {
            d.dismiss();
            sp.edit().putInt("limitOver", by[w]).apply();
            a.showLimit();
        }).show());
        toggle("Beep", "Once each time you go over", "limitBeep", false, null);
        long kb = a.limitFeed.kept() / 1024;
        row("Works without internet", kb == 0 ? "Each area of about 200 km is downloaded once, usually under 5 MB" : String.format(Locale.US, "%.1f MB kept on this unit. New areas download as you reach them", kb / 1024f), null);
    }

    // ------------------------------------------------------------------ tyre pressure

    private final Runnable tyreDraw = this::tyreDrawn;
    private boolean tyreWaits;
    private void tyreDrawn() { tyreWaits = false; if (top() == TYRES) refresh(); }

    /** Sensors can speak many times a second: the page follows every two. */
    void tyresChanged() {
        if (top() != TYRES || tyreWaits) return;
        tyreWaits = true;
        a.ui.postDelayed(tyreDraw, 2000);
    }

    private View tyreCard() {
        final TyreFeed f = a.tyreFeed;
        LinearLayout c = card();
        String bad = a.tyreLine();
        int n = 0;
        for (int i = 0; i < 4; i++) if (f.tyres.known(i)) n++;
        c.addView(text(!f.on() ? "Tyre pressure is off" : bad != null ? bad : n == 0 ? "Waiting for the sensors" : n < 4 ? n + " of 4 tyres read" : "All tyres are fine", 26, bad != null ? a.look.warn : a.look.text, true));
        TyreView v = new TyreView(a);
        v.show(f.tyres, f.unit(), a.look, null);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, k(190));
        p.topMargin = k(16);
        c.addView(v, p);
        TextView t = text(bad != null ? f.tyres.hint(f.tyres.worst(), f.unit()) : "Most sensors only speak while the wheels turn, so the first numbers can take a few minutes of driving.", 19, a.look.text2, false);
        t.setPadding(0, k(14), 0, 0);
        c.addView(t);
        return c;
    }

    private void tyreRows() {
        final TyreFeed f = a.tyreFeed;
        final SharedPreferences sp = a.sp;
        toggle("Tyre pressure", "From a USB receiver or Bluetooth valve caps. Low tyres show on the island", a.look.text2, f.on(), f::turn);
        if (!f.on()) {
            row("Which sensors work", "USB receivers sold for Android car units, with four sensors. Or Bluetooth valve caps that show up as TPMS1 to TPMS4, or as BR. The car's own dashboard warning light is separate, and stays as it is", null);
            return;
        }
        row("USB receiver", f.usb.isEmpty() ? "None plugged in" : f.usb, null);
        String no = f.capTrouble();
        if (no != null) row("Valve caps", no, null);
        long now = android.os.SystemClock.elapsedRealtime();
        int shown = 0;
        for (final TyreFeed.Cap c : f.caps.values()) {
            final Integer w = f.spots.get(c.address);
            if (w == null && now - c.at > 10 * 60_000L) continue;
            shown++;
            String end = c.address.substring(Math.max(0, c.address.length() - 5));
            row(w != null ? Tyres.NAMES[w] + " valve cap" : "Valve cap " + end, Tyres.show(c.last.kpa, f.unit()) + " " + Tyres.UNITS[f.unit()] + ", " + Math.round(c.last.temp) + " \u00b0C"
                    + (c.last.battery ? ", its battery is nearly empty" : "") + (w == null ? ". Tap if it is yours, to say which wheel" : ""), w == null || c.last.battery ? a.look.warn : a.look.text2, () -> pickWheel(c));
        }
        if (no == null && shown == 0) row("Valve caps", "None heard yet. Screw one on, or let a little air out, and it speaks up", null);
        row("Front tyres should have", Tyres.show(f.tyres.front, f.unit()) + " " + Tyres.UNITS[f.unit()] + ". The right number is on the sticker in the driver's door", () -> pickPressure("Front tyres", "tyreFront", f.tyres.front));
        row("Rear tyres should have", Tyres.show(f.tyres.rear, f.unit()) + " " + Tyres.UNITS[f.unit()], () -> pickPressure("Rear tyres", "tyreRear", f.tyres.rear));
        row("Unit", Tyres.UNITS[f.unit()], () -> { sp.edit().putInt("tyreUnit", (f.unit() + 1) % 3).apply(); a.tyresChanged(); });
        if (!a.board().has(Board.TYRES)) row("Put it on the dashboard", "Adds the tyre card", () -> {
            if (!a.board().show(Board.TYRES, true)) { a.toast("Three cards fit. Turn one off first"); open(BOARD); return; }
            a.saveBoards();
        });
        row("When it warns", "A fifth under what a tyre should have, when it loses air fast, or above 90 \u00b0C. A USB receiver repeats the last number of a sensor that has died, so check with a gauge now and then", null);
    }

    private void pickWheel(final TyreFeed.Cap c) {
        final boolean has = a.tyreFeed.spots.containsKey(c.address);
        String[] n = java.util.Arrays.copyOf(Tyres.NAMES, has ? 5 : 4);
        if (has) n[4] = "Not mine, or taken off";
        new AlertDialog.Builder(a, a.dlg()).setTitle(c.last.wheel >= 0 ? "Which wheel? It is marked " + (c.last.wheel + 1) : "Which wheel is it on?")
                .setItems(n, (d, w) -> a.tyreFeed.place(c.address, w > 3 ? -1 : w)).setNegativeButton("Cancel", null).show();
    }

    private void pickPressure(String title, final String key, float cur) {
        final TyreFeed f = a.tyreFeed;
        final int from = 24, n = 57;                     // psi steps: 24 to 80
        String[] s = new String[n];
        int was = -1;
        for (int i = 0; i < n; i++) {
            float kpa = (from + i) * 6.894757f;
            s[i] = f.unit() == Tyres.BAR ? String.format(Locale.US, "%.2f bar", kpa / 100) : Tyres.show(kpa, f.unit()) + " " + Tyres.UNITS[f.unit()];
            if (Math.abs(kpa - cur) < 3.5f) was = i;
        }
        new AlertDialog.Builder(a, a.dlg()).setTitle(title).setSingleChoiceItems(s, was, (d, w) -> {
            d.dismiss();
            float kpa = (from + w) * 6.894757f;
            if (key.equals("tyreFront")) f.tyres.front = kpa; else f.tyres.rear = kpa;
            a.sp.edit().putFloat(key, kpa).apply();
            a.tyresChanged();
        }).setNegativeButton("Cancel", null).show();
    }

    // ------------------------------------------------------------------ steering wheel buttons

    private String heardKey;

    /** With this page open, a button press teaches instead of acting. */
    boolean keyHeard(android.view.KeyEvent e) {
        if (top() != KEYS) return false;
        String id = Keys.id(e.getKeyCode(), e.getScanCode());
        if (id == null) return false;
        if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) { heardKey = id; refresh(); teachKey(id); }
        return true;
    }

    private static String keyName(String id) { return Keys.name(id, id.startsWith("k") ? android.view.KeyEvent.keyCodeToString(Integer.parseInt(id.substring(1))) : null); }

    private String actName(Keys.Act x) {
        if (x.what != Keys.OPEN) return Keys.ACTIONS[x.what];
        for (MainActivity.AppEntry p : a.apps) if (p.pkg.equals(x.arg)) return "Open " + p.label;
        return "Open " + x.arg;
    }

    private void teachKey(final String id) {
        final boolean has = a.wheelKeys.map.containsKey(id);
        String[] n = java.util.Arrays.copyOf(Keys.ACTIONS, Keys.ACTIONS.length + (has ? 1 : 0));
        if (has) n[n.length - 1] = "Forget this button";
        new AlertDialog.Builder(a, a.dlg()).setTitle(keyName(id) + " should").setItems(n, (d, w) -> {
            if (w == Keys.OPEN) { a.pickApp("App for this button", null, false, p -> { if (p != null) setKey(id, new Keys.Act(w, p)); }); return; }
            setKey(id, w < Keys.ACTIONS.length ? new Keys.Act(w, null) : null);
        }).setNegativeButton("Cancel", null).show();
    }

    private void setKey(String id, Keys.Act x) {
        if (x == null) a.wheelKeys.map.remove(id); else a.wheelKeys.map.put(id, x);
        a.saveKeys();
        refresh();
    }

    private View keysCard() {
        LinearLayout c = card();
        c.addView(text(heardKey == null ? "Press a button on your steering wheel" : "Heard: " + keyName(heardKey), 26, a.look.text, true));
        TextView t = text("Then choose what it does. Park first. Back and home stay as they are, so you can always get out.", 19, a.look.text2, false);
        t.setPadding(0, k(12), 0, 0);
        c.addView(t);
        c.addView(new View(a), lp(1, a.port ? k(16) : 0, a.port ? 0 : 1f));
        c.addView(text("Nothing happens? Then your unit keeps the buttons to itself. Look for a steering wheel or key learning app that came with it, and set the button there to a music key: CarDash can hear that.", 17, a.look.text2, false));
        return c;
    }

    private void keysRows() {
        if (a.wheelKeys.map.isEmpty()) row("No buttons taught yet", "Until you teach one, every button does what it always did", null);
        for (final java.util.Map.Entry<String, Keys.Act> e : a.wheelKeys.map.entrySet()) row(keyName(e.getKey()), actName(e.getValue()), () -> teachKey(e.getKey()));
        boolean ev = a.sp.getBoolean("keysEverywhere", false);
        toggle("Also while another app is in front", "Such as maps. Needs CarDash buttons turned on in Accessibility", a.look.text2, ev, on -> {
            a.sp.edit().putBoolean("keysEverywhere", on).apply();
            if (on && !KeysService.enabled(a)) a.showKeysSetup(); else KeysService.watchKeys(on);
        });
        if (ev && !KeysService.enabled(a)) row("CarDash buttons are off", "Tap to turn them on. Until then the buttons work only on the dashboard", a.look.warn, a::showKeysSetup);
    }
}
