package xyz.ox1de.cardash;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A dashboard card made in code: a heading, a quieter line, and up to three figures side by side. */
final class InfoCard extends LinearLayout {
    final TextView line, note;
    private final LinearLayout tiles;
    private final TextView[] num = new TextView[3], unit = new TextView[3], name = new TextView[3];
    private final Typeface figures;

    InfoCard(Context c) {
        super(c);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_VERTICAL);
        figures = getResources().getFont(R.font.num_medium);
        line = text(getResources().getFont(R.font.ui_bold));
        line.setSingleLine(true);
        line.setEllipsize(TextUtils.TruncateAt.END);
        note = text(getResources().getFont(R.font.ui));
        note.setMaxLines(2);
        note.setEllipsize(TextUtils.TruncateAt.END);
        tiles = new LinearLayout(c);
        for (int i = 0; i < 3; i++) {
            LinearLayout col = new LinearLayout(c), row = new LinearLayout(c);
            col.setOrientation(VERTICAL);
            num[i] = text(figures);
            unit[i] = text(figures);
            name[i] = text(getResources().getFont(R.font.ui));
            num[i].setFontFeatureSettings("tnum");
            num[i].setIncludeFontPadding(false);
            unit[i].setIncludeFontPadding(false);
            row.addView(num[i]);
            row.addView(unit[i]);
            col.addView(row);
            col.addView(name[i]);
            tiles.addView(col, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        }
        addView(line, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        addView(note, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        addView(tiles, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private TextView text(Typeface f) { TextView t = new TextView(getContext()); t.setTypeface(f); return t; }

    private static void px(TextView t, float s) { t.setTextSize(TypedValue.COMPLEX_UNIT_PX, s); }

    /** @param k px per design unit */
    void size(float k) {
        setPadding(Math.round(24 * k), Math.round(8 * k), Math.round(24 * k), Math.round(8 * k));
        px(line, Math.round(21 * k));
        px(note, Math.round(17 * k));
        ((LayoutParams) note.getLayoutParams()).topMargin = Math.round(4 * k);
        ((LayoutParams) tiles.getLayoutParams()).topMargin = Math.round(14 * k);
        for (int i = 0; i < 3; i++) {
            px(num[i], Math.round(34 * k));
            px(unit[i], Math.round(19 * k));
            px(name[i], Math.round(17 * k));
            ((LayoutParams) unit[i].getLayoutParams()).leftMargin = Math.round(4 * k);
        }
    }

    void look(Look l, float k) {
        setBackground(((MainActivity) getContext()).card(Math.round(36 * k)));
        setForeground(l.rippleRect(Math.round(36 * k)));
        line.setTextColor(l.text);
        note.setTextColor(l.text2);
        for (int i = 0; i < 3; i++) { num[i].setTextColor(l.text); unit[i].setTextColor(l.text2); name[i].setTextColor(l.text2); }
    }

    private static void set(TextView t, String s) { if (!TextUtils.equals(t.getText(), s)) t.setText(s); }

    private static void vis(View v, int x) { if (v.getVisibility() != x) v.setVisibility(x); }

    /** @param figs number, unit, name, number, unit, name... */
    void show(String head, String quiet, String... figs) {
        set(line, head);
        vis(note, quiet == null ? GONE : VISIBLE);
        if (quiet != null) set(note, quiet);
        vis(tiles, figs.length == 0 ? GONE : VISIBLE);
        for (int i = 0; i < 3; i++) {
            boolean on = i * 3 < figs.length;
            vis((View) name[i].getParent(), on ? VISIBLE : INVISIBLE);
            if (!on) continue;
            set(num[i], figs[i * 3]);
            set(unit[i], figs[i * 3 + 1]);
            set(name[i], figs[i * 3 + 2]);
        }
    }
}
