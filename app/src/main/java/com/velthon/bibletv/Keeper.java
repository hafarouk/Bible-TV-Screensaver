package com.velthon.bibletv;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.provider.Settings;

/**
 * Keeps this app as the TV's screensaver. Some TVs (Skyworth, Fire TV) put their own back after an update or
 * a restart; once the one-time permission is given ("Make it my screensaver"), the app quietly sets it again.
 */
public class Keeper extends BroadcastReceiver {
    static final String ME = "com.velthon.bibletv/.BibleDreamService";

    static boolean allowed(Context c) {
        return c.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED;
    }
    static boolean isMine(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "screensaver_components");
        return s != null && (s.contains(ME) || s.contains(new ComponentName(c, BibleDreamService.class).flattenToString()));
    }
    /** Sets it again if the permission is there and the person asked for it. @return true when it is ours */
    static boolean keep(Context c) {
        if (isMine(c)) return true;
        if (!allowed(c) || !c.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("keep_screensaver", false)) return false;
        try {
            Settings.Secure.putString(c.getContentResolver(), "screensaver_components", ME);
            Settings.Secure.putInt(c.getContentResolver(), "screensaver_enabled", 1);
            return true;
        } catch (Exception e) { return false; }
    }
    @Override public void onReceive(Context c, Intent i) { keep(c); }
}
