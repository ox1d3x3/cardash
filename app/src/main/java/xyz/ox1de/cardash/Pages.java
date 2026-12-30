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

    static final int NONE = -1, SETTINGS = 0, PERF = 1, CAR = 2, RAW = 3;

    final MainActivity a;
    final List<Integer> stack = new ArrayList<>();
    int section, scroll;
    private LinearLayout list;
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
        rawTv = null;
        liveBox = null;
        liveState = null;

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
        TextView t = text(new String[]{"Settings", "Performance", "Car data", "Raw data"}[top()], 30, L.text, true);
        t.setPadding(k(8), 0, 0, 0);
        head.addView(t);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(MATCH, k(66));
        if (a.port) hl.topMargin = k(62);        // upright there is no room beside the island: start below it
        root.addView(head, hl);

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(a.port ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bl = lp(MATCH, 0, 1f);
        bl.topMargin = k(10);
        root.addView(body, bl);

        View left = top() == SETTINGS ? sections() : top() == PERF ? unitCard() : carCard();
        LinearLayout.LayoutParams ll = a.port ? new LinearLayout.LayoutParams(MATCH, WRAP) : new LinearLayout.LayoutParams(k(top() == SETTINGS ? 300 : 420), MATCH);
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
                row("Theme", MainActivity.THEME_NAMES[a.themeMode()], a::pickTheme);
                row("Car colour", MainActivity.CAR_COLOR_NAMES[a.carColorIndex()], a::pickCarColor);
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
                toggle("Calls, messages and turns", "Reads those notifications and shows them on the island. Nothing is stored or sent.",
                        a.look.text2, sp.getBoolean("islandNotes", false), a::setIslandNotes);
                break;
            case 3:
                row("Speed units", a.unitName(), a::toggleUnits);
                int al = sp.getInt("alert", 0);
                row("Speed alert", al == 0 ? "Off" : "Above " + al + " " + a.unitName(), a::pickAlert);
                row("Car data", a.car.live ? "Connected" : a.car.source() == CarLink.OFF ? "Not set up" : a.car.state, () -> open(CAR));
                toggle("Driver sits on the right", "Tells the driver's door from the passenger's", a.look.text2, a.driverRight(),
                        on -> { sp.edit().putBoolean("driverRight", on).apply(); a.renderCar(); });
                toggle("Car card on the dashboard", "Doors, fuel, battery and outside temperature", "carCard", true, a::applyLayout);
                boolean loc = a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
                row("Location for the speed", loc ? "Granted" : "Tap to grant", () -> {
                    if (loc) a.openAppInfo(a.getPackageName());
                    else a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
                });
                break;
            case 4:
                int m = a.saverMinutes();
                row("Start by itself", m == 0 ? "Off" : "After " + m + " min parked and untouched", a::pickSaver);
                toggle("Parked car", "Your car under the clock", "saverCar", true, a::applyCar);
                toggle("Sleepy cat", "Naps on the parked car", "saverCat", true, a::applyCar);
                toggle("Close it when I drive off", "Also when I started it by hand", "saverMoveOff", true, null);
                break;
            case 5:
                row("Dashboard layout", a.dashLayout() ? "Dash cam picture above the music" : "Music and car card", a::pickLayout);
                row("Dash cam and rear camera", "Address, sound, reversing camera", a::showCamSettings);
                break;
            case 6:
                row("Add an app to the rail", "Long-press an app there to change or remove it", a::addDockApp);
                row("Reset the app rail", "Maps, music, phone and settings", a::resetDock);
                row("System bars", new String[]{"Shown", "Status bar hidden", "All hidden"}[a.barsMode()], a::pickBars);
                row("Make CarDash the home screen", "Opens Android's own setting", () -> {
                    if (!a.tryStart(new Intent(Settings.ACTION_HOME_SETTINGS))) a.startSafe(new Intent(Settings.ACTION_SETTINGS));
                });
                break;
            default:
                row("Performance", "This unit: " + (a.unit.tier == Unit.LIGHT ? "light" : a.unit.tier == Unit.MIDDLE ? "middling" : "strong") + ". What runs, and what it costs", () -> open(PERF));
                row("Memory cleaner", "Background apps, dock apps, deep clean", a::showOptimizer);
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
                + (car ? Unit.CAR[t] : 0) + (glass ? Unit.BLUR[t] : 0) + (cam ? Unit.CAM[t] : 0));
    }

    private int loadNow() {
        return load(!Pace.half(), a.roadMoves(), a.sp.getBoolean("island", true), a.car.source() != CarLink.OFF, a.blurOn(), a.dashLayout());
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
        fact(c, "Temperature now", Float.isNaN(t) ? "Not shared by this unit" : Math.round(t) + " °C");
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
        final boolean sixty = !Pace.half(), road = a.roadMoves(), isl = sp.getBoolean("island", true), link = a.car.source() != CarLink.OFF,
                glass = a.blurOn(), cam = a.dashLayout();
        toggle("Dynamic island", "Light. Draws only while it changes", L.text2, isl,
                on -> { if (on) ask("Dynamic island", load(sixty, road, true, link, glass, cam), null, () -> a.setIsland(true)); else a.setIsland(false); });
        toggle("Moving road", road ? "The biggest cost while driving" : "Off: a still picture of your car", L.text2, road, on -> {
            Runnable r = () -> { sp.edit().putBoolean("roadMove", on).apply(); a.renderSpeed(a.lastSpeed); };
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
            heavy("Live glass blur", "Blurs the dashboard behind menus", glass, on -> {
                Runnable r = () -> { sp.edit().putBoolean("glass", on).apply(); a.applyTheme(a.look); a.blurBehind(true); };
                if (on) ask("Live glass blur", load(sixty, road, isl, link, true, cam), null, r); else r.run();
            });
        } else {
            row("Live glass blur", "Needs Android 12. This unit has " + Build.VERSION.RELEASE, null);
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
    void carChanged() {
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
                .setMessage("CarDash listens on this unit's serial lines for a CAN box, then tries any OBD-II plug you have paired in Bluetooth settings.\n\n"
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
        row("OBD-II Bluetooth plug", plug ? "In use. " + (c.make == null ? "Works with any car made since about 2008" : "Car recognised: " + makeName(c.make))
                : "Works with nearly any car. Pair it in Bluetooth settings first", this::pickPlug);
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
                .setItems(MAKE_NAMES, (d, w) -> { a.sp.edit().putString("carMake", MAKE_KEYS[w]).apply(); a.car.stop(); a.car.start(); })
                .setNegativeButton("Cancel", null).show();
    }

    private void pickPlug() {
        if (!a.car.mayUseBluetooth()) { a.requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, MainActivity.REQ_BT); return; }
        final List<BluetoothDevice> l = a.car.plugs(false);
        AlertDialog.Builder b = new AlertDialog.Builder(a, a.dlg()).setTitle("Which one is the plug?")
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Bluetooth settings", (d, w) -> a.startSafe(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
        if (l.isEmpty()) { b.setMessage("Nothing is paired yet, or Bluetooth is off. Pair the plug first (its code is usually 1234 or 0000), then come back."); b.show(); return; }
        String[] n = new String[l.size()];
        for (int i = 0; i < n.length; i++) n[i] = l.get(i).getName() == null ? l.get(i).getAddress() : l.get(i).getName();
        b.setItems(n, (d, w) -> { a.car.usePlug(l.get(w).getAddress()); refresh(); }).show();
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
}
