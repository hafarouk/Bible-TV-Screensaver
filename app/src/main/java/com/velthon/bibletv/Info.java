package com.velthon.bibletv;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Where the TV is, its weather and the country's next public holiday. Everything is kept in the
 * "info" preferences so the screen shows the last known values at once and refreshes in the background.
 *
 * Where: the city the user chose, else the TV's own location (network / Wi-Fi), else the internet address
 * (the least accurate: it often names the internet provider's city).
 */
final class Info {
    private Info() { }

    static SharedPreferences p(Context c) { return c.getSharedPreferences("info", Context.MODE_PRIVATE); }
    static SharedPreferences settings(Context c) { return c.getSharedPreferences("settings", Context.MODE_PRIVATE); }

    private static final long WEATHER_EVERY = 30 * 60_000L, PLACE_EVERY = 3 * 3600_000L, HOLIDAY_EVERY = 12 * 3600_000L;
    private static volatile boolean running;

    /** Refreshes what is out of date, on a background thread; {@code done} runs on that thread afterwards. */
    private static final java.util.ArrayList<Runnable> waiting = new java.util.ArrayList<>();
    static void refresh(Context context, boolean force, Runnable done) {
        synchronized (waiting) {
            if (done != null) waiting.add(done);
            if (running) return;                      // the one already running tells everyone waiting
            running = true;
        }
        final Context c = context.getApplicationContext();
        new Thread(() -> {
            try {
                SharedPreferences ip = p(c);
                long now = System.currentTimeMillis();
                boolean placeChanged = false;
                if (force || now - ip.getLong("place_at", 0) > PLACE_EVERY || !ip.contains("lat")) placeChanged = findPlace(c);
                if (ip.contains("lat")) {
                    if (force || placeChanged || now - ip.getLong("wx_at", 0) > WEATHER_EVERY) weather(c);
                    if (force || placeChanged || now - ip.getLong("hol_at", 0) > HOLIDAY_EVERY) holiday(c);
                }
            } catch (Throwable ignored) {
            } finally {
                java.util.ArrayList<Runnable> tell;
                synchronized (waiting) { running = false; tell = new java.util.ArrayList<>(waiting); waiting.clear(); }
                for (Runnable r : tell) try { r.run(); } catch (Throwable ignored) { }
            }
        }, "info").start();
    }

    // ---------------- where ----------------

    /** @return true when the place moved (city or country) */
    private static boolean findPlace(Context c) {
        SharedPreferences s = settings(c);
        String oldKey = p(c).getString("city", "") + "|" + p(c).getString("cc", "");
        double lat = Double.NaN, lon = Double.NaN;
        String city = null, region = "", cc = null, how;
        if (s.contains("my_lat")) {                     // the user's own city
            lat = s.getFloat("my_lat", 0); lon = s.getFloat("my_lon", 0);
            city = s.getString("my_city", ""); region = s.getString("my_region", ""); cc = s.getString("my_cc", "");
            how = "chosen";
        } else {
            Location l = device(c);
            how = "device";
            if (l != null) {
                lat = l.getLatitude(); lon = l.getLongitude();
                String[] r = reverse(c, lat, lon);
                if (r != null) { city = r[0]; region = r[1]; cc = r[2]; }
            }
            if (city == null || city.isEmpty()) {
                how = "internet";
                try {
                    JSONObject j = json("https://ipwho.is/?fields=success,city,region_code,region,country_code,latitude,longitude");
                    if (j.optBoolean("success", false)) {
                        city = j.optString("city"); cc = j.optString("country_code");
                        region = j.optString("region_code", j.optString("region"));
                        if (Double.isNaN(lat)) { lat = j.optDouble("latitude"); lon = j.optDouble("longitude"); }
                    }
                } catch (Exception ignored) { }
                if (city == null || city.isEmpty()) try {
                    JSONObject j = json("https://api.bigdatacloud.net/data/reverse-geocode-client?localityLanguage=en");
                    city = first(j.optString("city"), j.optString("locality"));
                    cc = j.optString("countryCode"); region = shortRegion(j.optString("principalSubdivisionCode"));
                    if (Double.isNaN(lat)) { lat = j.optDouble("latitude"); lon = j.optDouble("longitude"); }
                } catch (Exception ignored) { }
            }
        }
        if (Double.isNaN(lat) || city == null) return false;
        p(c).edit().putFloat("lat", (float) lat).putFloat("lon", (float) lon).putString("city", city)
                .putString("region", region == null ? "" : region).putString("cc", cc == null ? "" : cc.toUpperCase(Locale.ROOT))
                .putString("place_how", how).putLong("place_at", System.currentTimeMillis()).apply();
        return !oldKey.equals(city + "|" + (cc == null ? "" : cc.toUpperCase(Locale.ROOT)));
    }

    static boolean canLocate(Context c) {
        return Build.VERSION.SDK_INT < 23
                || c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    /** The TV's own idea of where it is (from Wi-Fi networks nearby), if it has one and may share it. */
    @SuppressWarnings("MissingPermission")
    private static Location device(Context c) {
        if (!canLocate(c)) return null;
        try {
            LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return null;
            Location best = null;
            for (String pr : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(pr);
                if (l == null) continue;
                if (System.currentTimeMillis() - l.getTime() > 7L * 86400_000L) continue;   // a week old at most
                if (best == null || l.getAccuracy() < best.getAccuracy()) best = l;
            }
            if (best == null && lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                // ask once and wait a little for an answer
                final Location[] got = new Location[1];
                final Object lock = new Object();
                android.os.HandlerThread ht = new android.os.HandlerThread("loc");
                ht.start();
                lm.requestSingleUpdate(LocationManager.NETWORK_PROVIDER, new android.location.LocationListener() {
                    @Override public void onLocationChanged(Location l) { synchronized (lock) { got[0] = l; lock.notifyAll(); } }
                    @Override public void onStatusChanged(String s, int i, android.os.Bundle b) { }
                    @Override public void onProviderEnabled(String s) { }
                    @Override public void onProviderDisabled(String s) { }
                }, ht.getLooper());
                synchronized (lock) { if (got[0] == null) lock.wait(12000); }
                ht.quitSafely();
                best = got[0];
            }
            return best;
        } catch (Exception e) { return null; }
    }

    /** {city, region, country code} for a point. */
    private static String[] reverse(Context c, double lat, double lon) {
        try {
            if (Geocoder.isPresent()) {
                List<Address> a = new Geocoder(c, Locale.ENGLISH).getFromLocation(lat, lon, 1);
                if (a != null && !a.isEmpty()) {
                    Address x = a.get(0);
                    String city = first(x.getLocality(), x.getSubAdminArea());
                    if (city != null && !city.isEmpty())
                        return new String[] {city, shortRegion(x.getAdminArea(), x.getCountryCode()), x.getCountryCode()};
                }
            }
        } catch (Exception ignored) { }
        try {
            JSONObject j = json("https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=" + lat + "&longitude=" + lon + "&localityLanguage=en");
            String city = first(j.optString("city"), j.optString("locality"));
            if (!city.isEmpty()) return new String[] {city, shortRegion(j.optString("principalSubdivisionCode")), j.optString("countryCode")};
        } catch (Exception ignored) { }
        return null;
    }

    /** Looks up cities by name (for "My city"): each {name, region, country code, lat, lon, country}. */
    static java.util.ArrayList<String[]> search(String name) {
        java.util.ArrayList<String[]> out = new java.util.ArrayList<>();
        try {
            JSONObject j = json("https://geocoding-api.open-meteo.com/v1/search?count=8&language=en&format=json&name=" + URLEncoder.encode(name.trim(), "UTF-8"));
            JSONArray r = j.optJSONArray("results");
            for (int i = 0; r != null && i < r.length(); i++) {
                JSONObject o = r.getJSONObject(i);
                out.add(new String[] {o.optString("name"), o.optString("admin1"), o.optString("country_code").toUpperCase(Locale.ROOT),
                        String.valueOf(o.optDouble("latitude")), String.valueOf(o.optDouble("longitude")), o.optString("country")});
            }
        } catch (Exception ignored) { }
        return out;
    }

    private static final String[][] PROVINCES = {
            {"Ontario", "ON"}, {"Quebec", "QC"}, {"British Columbia", "BC"}, {"Alberta", "AB"}, {"Manitoba", "MB"},
            {"Saskatchewan", "SK"}, {"Nova Scotia", "NS"}, {"New Brunswick", "NB"}, {"Newfoundland and Labrador", "NL"},
            {"Prince Edward Island", "PE"}};
    /** "CA-ON" → "ON"; "Ontario" (in Canada or the US) → "ON". */
    static String shortRegion(String code) {
        if (code == null) return "";
        int d = code.indexOf('-');
        return d >= 0 ? code.substring(d + 1) : code;
    }
    private static String shortRegion(String name, String cc) {
        if (name == null) return "";
        for (String[] pr : PROVINCES) if (pr[0].equalsIgnoreCase(name)) return pr[1];
        return "CA".equals(cc) || "US".equals(cc) ? name : "";
    }
    private static String first(String a, String b) { return a != null && !a.isEmpty() ? a : b == null ? "" : b; }

    // ---------------- weather ----------------

    static boolean fahrenheit(Context c) {
        String u = settings(c).getString("units", "auto");
        if (u.equals("auto")) { String cc = p(c).getString("cc", ""); return cc.equals("US") || cc.equals("LR") || cc.equals("MM"); }
        return u.equals("f");
    }

    private static void weather(Context c) throws Exception {
        SharedPreferences ip = p(c);
        boolean f = fahrenheit(c);
        JSONObject j = json("https://api.open-meteo.com/v1/forecast?latitude=" + ip.getFloat("lat", 0) + "&longitude=" + ip.getFloat("lon", 0)
                + "&current=temperature_2m,weather_code,is_day&hourly=temperature_2m,weather_code,is_day"
                + "&daily=sunrise,sunset&timezone=auto&forecast_days=2" + (f ? "&temperature_unit=fahrenheit" : ""));
        JSONObject cur = j.getJSONObject("current");
        String now = cur.getString("time");                                  // local time "2026-12-18T15:45"
        JSONObject h = j.getJSONObject("hourly");
        JSONArray ht = h.getJSONArray("time"), tt = h.getJSONArray("temperature_2m"), cd = h.getJSONArray("weather_code"), dy = h.getJSONArray("is_day");
        int at = 0;
        String hour = now.substring(0, 13);
        for (int i = 0; i < ht.length(); i++) if (ht.getString(i).startsWith(hour)) { at = i; break; }
        StringBuilder fc = new StringBuilder();
        for (int k = 3; k <= 12; k += 3) {
            int i = at + k;
            if (i >= ht.length()) break;
            if (fc.length() > 0) fc.append(';');
            fc.append(Integer.parseInt(ht.getString(i).substring(11, 13))).append(',').append(Math.round(tt.getDouble(i)))
                    .append(',').append(cd.getInt(i)).append(',').append(dy.getInt(i));
        }
        StringBuilder fc12 = new StringBuilder();          // every hour of the next 12, for the forecast panel
        for (int k = 1; k <= 12 && at + k < ht.length(); k++) {
            int i = at + k;
            if (fc12.length() > 0) fc12.append(';');
            fc12.append(Integer.parseInt(ht.getString(i).substring(11, 13))).append(',').append(Math.round(tt.getDouble(i)))
                    .append(',').append(cd.getInt(i)).append(',').append(dy.getInt(i));
        }
        JSONObject d = j.getJSONObject("daily");
        ip.edit().putInt("wx_temp", (int) Math.round(cur.getDouble("temperature_2m"))).putInt("wx_code", cur.getInt("weather_code"))
                .putBoolean("wx_f", f).putString("wx_fc", fc.toString()).putString("wx_fc12", fc12.toString())
                .putInt("utc_off", j.optInt("utc_offset_seconds", 0))
                .putInt("sunrise", minutes(d.getJSONArray("sunrise").getString(0)))
                .putInt("sunset", minutes(d.getJSONArray("sunset").getString(0)))
                .putLong("wx_at", System.currentTimeMillis()).apply();
    }
    private static int minutes(String iso) { return Integer.parseInt(iso.substring(11, 13)) * 60 + Integer.parseInt(iso.substring(14, 16)); }

    static boolean hasWeather(Context c) { return p(c).contains("wx_code") && System.currentTimeMillis() - p(c).getLong("wx_at", 0) < 6 * 3600_000L; }

    /** Is it night where the TV is (between sunset and sunrise)? Without weather, 7 PM to 6 AM. */
    static boolean night(Context c) {
        SharedPreferences ip = p(c);
        if (settings(c).contains("night_test")) return settings(c).getBoolean("night_test", false);
        int rise = ip.getInt("sunrise", 6 * 60), set = ip.getInt("sunset", 19 * 60);
        long m;
        if (ip.contains("utc_off")) m = ((System.currentTimeMillis() / 60000 + ip.getInt("utc_off", 0) / 60) % 1440 + 1440) % 1440;
        else { Calendar k = Calendar.getInstance(); m = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE); }
        return m < rise || m >= set;
    }

    /** The picture behind the window for the weather now. */
    static String sky(Context c) {
        String test = settings(c).getString("sky_test", "");
        if (!test.isEmpty()) return test;
        boolean n = night(c);
        int code = hasWeather(c) ? p(c).getInt("wx_code", 1) : 1;
        if (code >= 95) return "storm";
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return "snow";
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) return "rain";
        if (code == 45 || code == 48) return n ? "night_cloudy" : "fog";
        if (code == 3) return n ? "night_cloudy" : "cloudy";
        if (code == 1 || code == 2) return n ? "night" : "partly";
        return n ? "night" : "sunny";
    }

    static String icon(int code, boolean night) {
        if (code == 0) return night ? "clear-night" : "clear-day";
        if (code <= 2) return night ? "partly-cloudy-night" : "partly-cloudy-day";
        if (code == 3) return "overcast";
        if (code == 45 || code == 48) return night ? "fog-night" : "fog-day";
        if (code >= 51 && code <= 55) return "drizzle";
        if (code == 56 || code == 57 || code == 66 || code == 67) return "sleet";
        if (code >= 61 && code <= 65) return "rain";
        if (code >= 71 && code <= 77) return "snow";
        if (code >= 80 && code <= 82) return night ? "partly-cloudy-night-rain" : "partly-cloudy-day-rain";
        if (code == 85 || code == 86) return night ? "partly-cloudy-night-snow" : "partly-cloudy-day-snow";
        if (code >= 95) return night ? "thunderstorms-night-rain" : "thunderstorms-day-rain";
        return "cloudy";
    }

    static String condition(int code, boolean ar) {
        if (code == 0) return ar ? "صافٍ" : "Clear";
        if (code <= 2) return ar ? "غائم جزئيًا" : "Partly cloudy";
        if (code == 3) return ar ? "غائم" : "Cloudy";
        if (code == 45 || code == 48) return ar ? "ضباب" : "Fog";
        if (code >= 51 && code <= 57) return ar ? "رذاذ" : "Drizzle";
        if (code >= 61 && code <= 67) return ar ? "مطر" : "Rain";
        if (code >= 71 && code <= 77) return ar ? "ثلج" : "Snow";
        if (code >= 80 && code <= 82) return ar ? "زخات مطر" : "Showers";
        if (code == 85 || code == 86) return ar ? "زخات ثلج" : "Snow showers";
        if (code >= 95) return ar ? "عاصفة رعدية" : "Thunderstorm";
        return "";
    }

    // ---------------- public holidays ----------------

    private static void holiday(Context c) throws Exception {
        String cc = p(c).getString("cc", "");
        SharedPreferences.Editor e = p(c).edit().putLong("hol_at", System.currentTimeMillis());
        if (cc.isEmpty() || !supported(c, cc)) { e.remove("hol_name").apply(); return; }
        JSONArray a = new JSONArray(get("https://date.nager.at/api/v3/NextPublicHolidays/" + cc));
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new java.util.Date());
        StringBuilder list = new StringBuilder();          // the next six, for the holidays panel: date|name|local name
        boolean first = true;
        int n = 0;
        for (int i = 0; i < a.length() && n < 6; i++) {
            JSONObject o = a.getJSONObject(i);
            if (o.optJSONArray("counties") != null && !o.optBoolean("global", true)) continue;   // only nationwide ones
            if (first) {
                e.putString("hol_name", o.optString("name")).putString("hol_local", o.optString("localName"))
                        .putString("hol_date", o.optString("date")).putBoolean("hol_today", today.equals(o.optString("date")));
                first = false;
            }
            if (list.length() > 0) list.append('\n');
            list.append(o.optString("date")).append('|').append(o.optString("name").replace('|', ' ')).append('|').append(o.optString("localName").replace('|', ' '));
            n++;
        }
        if (first) e.remove("hol_name");
        e.putString("hol_list", list.toString()).apply();
    }
    private static boolean supported(Context c, String cc) {
        try (InputStream in = c.getAssets().open("holiday_countries.json")) {
            return new String(read(in), "UTF-8").contains("\"" + cc + "\"");
        } catch (Exception e) { return true; }
    }

    // ---------------- network ----------------

    static JSONObject json(String url) throws Exception { return new JSONObject(get(url)); }
    static String get(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(8000); h.setReadTimeout(10000);
        h.setRequestProperty("User-Agent", "VelthonBibleTV/2.0");
        try (InputStream in = h.getInputStream()) { return new String(read(in), "UTF-8"); }
        finally { h.disconnect(); }
    }
    static byte[] read(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
        return b.toByteArray();
    }

    /** "🇨🇦" for "CA". */
    static String flag(String cc) {
        if (cc == null || cc.length() != 2) return "";
        cc = cc.toUpperCase(Locale.ROOT);
        return new String(Character.toChars(0x1F1E6 + cc.charAt(0) - 'A')) + new String(Character.toChars(0x1F1E6 + cc.charAt(1) - 'A'));
    }
}
