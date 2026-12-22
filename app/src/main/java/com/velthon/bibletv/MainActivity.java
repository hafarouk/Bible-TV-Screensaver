package com.velthon.bibletv;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

/** TV settings, all reachable with the D-pad: each choice is shown in its row. */
public class MainActivity extends Activity {
    private SharedPreferences prefs;
    private LinearLayout panel;
    private ScrollView scroll;
    private final AmbientMusic previewMusic = new AmbientMusic();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final int BG = 0xff101b2b, GOLD = 0xffffc828, WHITE = 0xfff8f8f8, SUB = 0xffadbac9;
    private static final int ASK_LOCATION = 7;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        panel = new LinearLayout(this);
        panel.setPadding((int) (26 * getResources().getDisplayMetrics().density / 1.5f), 18, 26, 20);
        panel.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(panel);
        setContentView(scroll);
        render();
        // ask once for the TV's own location: it names the right city, where the internet address often does not
        if (!Info.canLocate(this) && !prefs.getBoolean("asked_location", false) && !prefs.contains("my_lat")) {
            prefs.edit().putBoolean("asked_location", true).apply();
            askLocation();
        }
        Info.refresh(this, false, () -> handler.post(this::render));
    }
    @Override protected void onPause() { previewMusic.stop(); super.onPause(); }

    private void askLocation() {
        if (Build.VERSION.SDK_INT >= 23) requestPermissions(new String[] {Manifest.permission.ACCESS_COARSE_LOCATION}, ASK_LOCATION);
    }
    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (code == ASK_LOCATION) Info.refresh(this, true, () -> handler.post(this::render));
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private TextView text(String s, int size, int colour) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(colour); t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }
    private GradientDrawable bg(boolean selected, boolean focus) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(selected ? 0xff725417 : focus ? 0xff244963 : 0xff203145);
        d.setStroke(focus ? 3 : 1, selected || focus ? GOLD : 0xff536478);
        d.setCornerRadius(12);
        return d;
    }
    private void heading(String s) {
        TextView t = text(s, 15, GOLD);
        t.setTypeface(null, Typeface.BOLD);
        t.setPadding(4, 14, 0, 2);
        panel.addView(t);
    }
    private void row(String label, String key, String[] choices, String[] values, String def) {
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(40));
        lp.setMargins(0, 3, 0, 3);
        panel.addView(line, lp);
        TextView t = text(label, 17, WHITE);
        t.setTypeface(null, Typeface.BOLD);
        line.addView(t, new LinearLayout.LayoutParams(dp(170), -1));
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        line.addView(controls, new LinearLayout.LayoutParams(0, -1, 1));
        String current = prefs.getString(key, def);
        for (int i = 0; i < choices.length; i++) {
            final String choice = values[i];
            final boolean selected = choice.equals(current);
            Button bt = new Button(this);
            bt.setText(choices[i]); bt.setTextSize(14); bt.setAllCaps(false); bt.setMinHeight(0); bt.setMinimumHeight(0);
            bt.setTextColor(WHITE); bt.setPadding(2, 0, 2, 0); bt.setBackground(bg(selected, false));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, dp(34), 1);
            bp.setMargins(3, 3, 3, 3);
            controls.addView(bt, bp);
            bt.setOnFocusChangeListener((v, focused) -> bt.setBackground(bg(choice.equals(prefs.getString(key, def)), focused)));
            bt.setOnClickListener(v -> {
                prefs.edit().putString(key, choice).apply();
                if (key.equals("units")) Info.refresh(this, true, null);
                int y = scroll.getScrollY();
                render();
                scroll.post(() -> scroll.scrollTo(0, y));
                focusOn(key, choice);
            });
            bt.setTag(key + "=" + choice);
        }
    }
    private void focusOn(String key, String choice) {
        android.view.View v = panel.findViewWithTag(key + "=" + choice);
        if (v != null) v.requestFocus();
    }
    private Button action(String label, Runnable r) {
        Button b = new Button(this);
        b.setText(label); b.setTextSize(15); b.setTextColor(WHITE); b.setAllCaps(false); b.setPadding(dp(12), 0, dp(12), 0); b.setMinHeight(0); b.setMinimumHeight(0); b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setBackground(bg(false, false));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(38));
        p.setMargins(0, dp(4), 0, 0);
        panel.addView(b, p);
        b.setOnClickListener(v -> r.run());
        b.setOnFocusChangeListener((v, f) -> b.setBackground(bg(false, f)));
        return b;
    }

    private void render() {
        panel.removeAllViews();
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.velthon_original);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(30), dp(30));
        lp.rightMargin = 14;
        titleRow.addView(logo, lp);
        TextView title = text("✝  TV BIBLE SCREENSAVER v2.6   |   آيات الكتاب المقدس", 26, GOLD);
        title.setTypeface(null, Typeface.BOLD);
        titleRow.addView(title);
        panel.addView(titleRow);

        heading("VERSES");
        row("Language / اللغة", "lang", new String[] {"English", "العربية", "Both / الاثنتان"}, new String[] {"en", "ar", "both"}, "both");
        String[] moods = new String[8], moodIds = new String[8];
        moods[0] = "All"; moodIds[0] = "";
        for (int i = 0; i < 6; i++) { moods[i + 1] = Verses.MOOD_EN[i]; moodIds[i + 1] = Verses.MOOD_ID[i]; }
        moods[7] = "Saved (" + Verses.savedCount(this) + ")"; moodIds[7] = "saved";
        row("Read me when…", "mood", moods, moodIds, "");
        row("Each verse stays", "interval_choice", new String[] {"30 sec", "1 min", "2 min", "5 min"}, new String[] {"30", "60", "120", "300"}, "60");
        row("Between verses", "transition", new String[] {"Golden dots", "None"}, new String[] {"dots", "none"}, "dots");

        heading("THE WINDOW");
        row("View behind window", "view", new String[] {"On (real weather)", "Off (frosted glass)"}, new String[] {"on", "off"}, "on");
        row("Lantern candle", "candle", new String[] {"Auto (lit at night)", "Always on", "Off"}, new String[] {"auto", "on", "off"}, "auto");
        row("Church calendar", "church", new String[] {"Coptic Orthodox", "Catholic", "Off"}, new String[] {"orthodox", "catholic", "off"}, "orthodox");
        row("Temperature", "units", new String[] {"Auto", "°C", "°F"}, new String[] {"auto", "c", "f"}, "auto");

        heading("LOCATION (weather, holidays)");
        SharedPreferences ip = Info.p(this);
        String how = ip.getString("place_how", "");
        String where = ip.getString("city", "");
        String reg = ip.getString("region", "");
        String cc = ip.getString("cc", "");
        String line = where.isEmpty() ? "Not found yet" : where + (reg.isEmpty() ? "" : ", " + reg) + (cc.isEmpty() ? "" : "  " + Info.flag(cc))
                + ("chosen".equals(how) ? "   — your choice" : "device".equals(how) ? "   — from this TV's location" : "   — from the internet address (may be your provider's city)");
        TextView loc = text(line, 16, WHITE);
        loc.setPadding(6, 4, 0, 4);
        panel.addView(loc);
        action("◎   Choose my city…", this::chooseCity);
        if (prefs.contains("my_lat")) action("↺  Find my city automatically again", () -> {
            prefs.edit().remove("my_lat").remove("my_lon").remove("my_city").remove("my_region").remove("my_cc").apply();
            if (!Info.canLocate(this)) askLocation();
            Info.refresh(this, true, () -> handler.post(this::render));
        });
        else if (!Info.canLocate(this)) action("◎   Let the app use this TV's location (more accurate)", this::askLocation);

        heading("MUSIC");
        row("Background music", "music_track", new String[] {"Paz y Espacio", "Soft Piano", "Gentle Strings", "Ambient", "Off"}, new String[] {"paz", "piano", "strings", "ambient", "off"}, "paz");
        row("Music volume", "music_volume_choice", new String[] {"15%", "25%", "35%", "50%"}, new String[] {"15", "25", "35", "50"}, "25");
        action("♫  Preview selected music (press again to stop)", () -> {
            String choice = prefs.getString("music_track", "paz");
            if ("off".equals(choice)) previewMusic.stop();
            else {
                previewMusic.start(this, Integer.parseInt(prefs.getString("music_volume_choice", "25")), choice);
                Toast.makeText(this, "Now playing • adjust TV volume to hear", Toast.LENGTH_LONG).show();
            }
        });

        heading("SCREENSAVER");
        boolean mine = Keeper.keep(this);
        TextView st = text(mine ? "✓  This is your TV's screensaver" : "This app is not your TV's screensaver yet", 16, mine ? 0xff9be39b : WHITE);
        st.setPadding(6, 4, 0, 4);
        panel.addView(st);
        action("▶   Preview the screensaver", () -> startActivity(new Intent(this, PreviewActivity.class)));
        if (!mine) action("★   Make it my screensaver (one time, no computer needed)", this::makeMine);
        action("⚙   Open TV screensaver selection", this::openTvSettings);
        TextView help = text("On the screen: the arrows move a gold ring between the parts, OK opens that part (settings, or the saint's story) · hold OK for the remote guide.\n"
                + "Android TV: Settings → Device Preferences → Screen saver. Some Google TV and Fire TV models block third-party screensavers.", 13, SUB);
        help.setPadding(6, 10, 0, 4);
        panel.addView(help);
        LinearLayout foot = new LinearLayout(this);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, dp(10), 0, 0);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.velthon_footer);
        mark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable tile = new GradientDrawable(); tile.setColor(0xFFFFFFFF); tile.setCornerRadius(dp(6));
        mark.setBackground(tile);
        mark.setPadding(dp(2), dp(2), dp(2), dp(2));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(dp(40), dp(40));
        mp.rightMargin = dp(12);
        foot.addView(mark, mp);
        TextView sign = text("© " + java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) + " VELTHON Design & Development. All rights reserved.\n"
                + "Bible texts: SVD (1865) and KJV (1769), public domain  •  Weather: Open-Meteo  •  Holidays: Nager.Date", 12, GOLD);
        foot.addView(sign);
        panel.addView(foot);
    }

    private void chooseCity() {
        EditText in = new EditText(this);
        in.setHint("City name, e.g. Bracebridge");
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        in.setSingleLine(true);
        new AlertDialog.Builder(this).setTitle("My city").setView(in)
                .setPositiveButton("Search", (d, w) -> {
                    String q = in.getText().toString().trim();
                    if (q.length() < 2) return;
                    new Thread(() -> {
                        ArrayList<String[]> r = Info.search(q);
                        handler.post(() -> pickCity(r));
                    }).start();
                })
                .setNegativeButton("Cancel", null).show();
    }
    private void pickCity(ArrayList<String[]> r) {
        if (r.isEmpty()) { Toast.makeText(this, "No city found. Check the spelling and the internet connection.", Toast.LENGTH_LONG).show(); return; }
        String[] names = new String[r.size()];
        for (int i = 0; i < r.size(); i++) {
            String[] c = r.get(i);
            names[i] = c[0] + (c[1].isEmpty() ? "" : ", " + c[1]) + ", " + c[5];
        }
        new AlertDialog.Builder(this).setTitle("Which one?").setItems(names, (d, i) -> {
            String[] c = r.get(i);
            prefs.edit().putFloat("my_lat", Float.parseFloat(c[3])).putFloat("my_lon", Float.parseFloat(c[4]))
                    .putString("my_city", c[0]).putString("my_region", shortRegion(c[1], c[2])).putString("my_cc", c[2]).apply();
            Info.refresh(this, true, () -> handler.post(this::render));
        }).setNegativeButton("Cancel", null).show();
    }
    private static String shortRegion(String name, String cc) {
        String[][] pr = {{"Ontario", "ON"}, {"Quebec", "QC"}, {"British Columbia", "BC"}, {"Alberta", "AB"}, {"Manitoba", "MB"},
                {"Saskatchewan", "SK"}, {"Nova Scotia", "NS"}, {"New Brunswick", "NB"}, {"Newfoundland and Labrador", "NL"}, {"Prince Edward Island", "PE"}};
        for (String[] p : pr) if (p[0].equalsIgnoreCase(name)) return p[1];
        return "US".equals(cc) ? name : "";
    }

    /**
     * Some TVs (Fire TV, Skyworth and other Google TVs) hide outside screensavers or put their own back. With
     * ADB debugging on, the app asks the TV itself, once, and then keeps the choice.
     */
    private void makeMine() {
        new Thread(() -> {
            boolean on = LocalAdb.listening();
            handler.post(() -> {
                if (!on) {
                    new AlertDialog.Builder(this).setTitle("One step on the TV first")
                            .setMessage("1.  Open the TV's Settings → Device Preferences → About (Fire TV: My Fire TV → About).\n"
                                    + "2.  Select “Build” (Fire TV: your TV's name) 7 times until it says you are a developer.\n"
                                    + "3.  Back in Settings, open Developer options and turn on “USB debugging” or “ADB debugging”.\n"
                                    + "4.  Come back here and choose “Make it my screensaver” again.\n\n"
                                    + "The TV will ask “Allow debugging?” — choose “Always allow”. The app then switches debugging off again.")
                            .setPositiveButton("OK", null).show();
                    return;
                }
                Toast.makeText(this, "Asking the TV… choose “Always allow” on its question.", Toast.LENGTH_LONG).show();
                new Thread(() -> {
                    String out;
                    try {
                        out = LocalAdb.shell(getFilesDir(), "pm grant " + getPackageName() + " android.permission.WRITE_SECURE_SETTINGS; "
                                + "settings put secure screensaver_components " + Keeper.ME + "; settings put secure screensaver_enabled 1; "
                                + "settings get secure screensaver_components; echo VELTHON_DONE");
                    } catch (Exception e) { out = "error " + e.getMessage(); }
                    final boolean ok = out.contains("VELTHON_DONE") && out.contains("bibletv");
                    if (ok) {
                        prefs.edit().putBoolean("keep_screensaver", true).apply();
                        try { LocalAdb.shell(getFilesDir(), "settings put global adb_enabled 0"); } catch (Exception ignored) { }
                    }
                    handler.post(() -> {
                        new AlertDialog.Builder(this).setTitle(ok ? "Done" : "Not yet")
                                .setMessage(ok ? "TV Bible Screensaver is now your TV's screensaver, and the app will keep it that way. Debugging is switched off again."
                                        : "The TV did not allow it. Choose “Make it my screensaver” again and answer “Always allow” on the TV's question.")
                                .setPositiveButton("OK", null).show();
                        render();
                    });
                }).start();
            });
        }).start();
    }

    private void openTvSettings() {
        try {
            Intent i = new Intent("android.settings.DREAM_SETTINGS");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return;
        } catch (Exception ignored) { }
        new AlertDialog.Builder(this).setTitle("TV screensaver settings unavailable")
                .setMessage("Your TV does not open its screen saver page for apps. Please use the TV's own Settings → Device Preferences → Screen saver.")
                .setPositiveButton("OK", null).show();
    }
}
