package com.velthon.bibletv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;

/** The verses (Arabic Van Dyck and King James, both public domain), the six moods, and the saved verses. */
final class Verses {
    static final class Verse { String ar, en, ref, mood; boolean pick; }

    /** id, English, Arabic, colour: the "Read me when you feel..." moods. */
    static final String[] MOOD_ID = {"happy", "thankful", "angry", "anxious", "lonely", "sad"};
    static final String[] MOOD_EN = {"Happy", "Thankful", "Angry", "Anxious", "Lonely", "Sad"};
    static final String[] MOOD_AR = {"فرحان", "شاكر", "غاضب", "قلق", "وحيد", "حزين"};
    static final int[] MOOD_COLOR = {0xFFF2C430, 0xFFEC8CAA, 0xFFCE3058, 0xFF74B23E, 0xFF60BAE0, 0xFF2460BE};

    static int moodIndex(String id) { for (int i = 0; i < MOOD_ID.length; i++) if (MOOD_ID[i].equals(id)) return i; return -1; }

    private static ArrayList<Verse> all;
    private final ArrayList<Verse> order = new ArrayList<>();
    private int at = -1;
    private String mood = "";
    private final Random rnd = new Random();

    static synchronized ArrayList<Verse> all(Context c) {
        if (all != null) return all;
        ArrayList<Verse> l = new ArrayList<>();
        try (InputStream in = c.getAssets().open("bible_verses.json")) {
            JSONArray a = new JSONArray(new String(Info.read(in), "UTF-8"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Verse v = new Verse();
                v.ar = o.getString("ar"); v.en = o.getString("en"); v.ref = o.getString("ref"); v.mood = o.optString("mood", ""); v.pick = o.optInt("pick", 0) == 1;
                l.add(v);
            }
        } catch (Exception ignored) { }
        if (l.isEmpty()) {
            Verse v = new Verse();
            v.en = "The Lord is my shepherd; I shall not want."; v.ar = "الرَّبُّ رَاعِيَّ فَلاَ يُعْوِزُنِي شَيْءٌ."; v.ref = "Ps 23:1"; v.mood = "";
            l.add(v);
        }
        all = l;
        return l;
    }

    /** Keeps to the verses of one mood ("" = all verses), shuffled, without repeats until all are shown. */
    void use(Context c, String m) {
        if (m == null) m = "";
        if (m.equals(mood) && !order.isEmpty()) return;
        mood = m;
        order.clear();
        if (m.equals("saved")) {
            java.util.HashSet<String> refs = new java.util.HashSet<>(java.util.Arrays.asList(
                    c.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("saved", "").split("\n")));
            for (Verse v : all(c)) if (refs.contains(v.ref)) order.add(v);
        } else for (Verse v : all(c)) if (m.isEmpty() || (v.pick && m.equals(v.mood))) order.add(v);   // a mood: only its 100 hand-picked verses
        if (order.isEmpty()) order.addAll(all(c));
        Collections.shuffle(order, rnd);
        at = -1;
    }
    Verse next() { at = (at + 1) % order.size(); if (at == 0 && order.size() > 2) Collections.shuffle(order, rnd); return order.get(at); }
    Verse previous() { at = (at - 1 + order.size()) % order.size(); return order.get(at); }
    Verse current() { return at < 0 ? next() : order.get(at); }

    // ---------------- saved verses ----------------

    static boolean save(Context c, Verse v) {
        SharedPreferences p = c.getSharedPreferences("settings", Context.MODE_PRIVATE);
        String s = p.getString("saved", "");
        for (String r : s.split("\n")) if (r.equals(v.ref)) return false;
        p.edit().putString("saved", s.isEmpty() ? v.ref : s + "\n" + v.ref).apply();
        return true;
    }
    static int savedCount(Context c) {
        String s = c.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("saved", "");
        return s.isEmpty() ? 0 : s.split("\n").length;
    }

    // ---------------- references ----------------

    private static final String[][] BOOKS = {
            // short, English, Arabic, USFM (for bible.com)
            {"Ps", "Psalms", "مزامير", "PSA"}, {"Prov", "Proverbs", "أمثال", "PRO"}, {"Isa", "Isaiah", "إشعياء", "ISA"},
            {"Matt", "Matthew", "متى", "MAT"}, {"Mark", "Mark", "مرقس", "MRK"}, {"Luke", "Luke", "لوقا", "LUK"},
            {"John", "John", "يوحنا", "JHN"}, {"Rom", "Romans", "رومية", "ROM"}, {"Eph", "Ephesians", "أفسس", "EPH"},
            {"Phil", "Philippians", "فيلبي", "PHP"}, {"1John", "1 John", "يوحنا الأولى", "1JN"}, {"Acts", "Acts", "أعمال الرسل", "ACT"}};
    private static String[] book(String ref) {
        String b = ref.substring(0, ref.lastIndexOf(' '));
        for (String[] k : BOOKS) if (k[0].equals(b)) return k;
        return new String[] {b, b, b, b.toUpperCase()};
    }
    static String refEn(String ref) { return book(ref)[1] + ref.substring(ref.lastIndexOf(' ')); }
    static String refAr(String ref) {
        String num = ref.substring(ref.lastIndexOf(' ') + 1);
        StringBuilder s = new StringBuilder();
        for (char ch : num.toCharArray()) s.append(ch >= '0' && ch <= '9' ? (char) ('٠' + ch - '0') : ch);
        return book(ref)[2] + " " + s;
    }
    /** The chapter at the verse on bible.com: King James (1) or Arabic Van Dyck (13). */
    static String link(String ref, boolean arabic) {
        String cv = ref.substring(ref.lastIndexOf(' ') + 1).replace(':', '.');
        return "https://www.bible.com/bible/" + (arabic ? "13" : "1") + "/" + book(ref)[3] + "." + cv;
    }
}
