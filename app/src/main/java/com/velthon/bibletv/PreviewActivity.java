package com.velthon.bibletv;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.WindowManager;

/** The screensaver, full screen, from the settings: works the same with the remote. */
public class PreviewActivity extends Activity {
    private WindowView view;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        // for the screen tests: --es set "sky_test=rain,night_test=true,lang=ar" (night_test= and sky_test= clear them)
        String set = getIntent().getStringExtra("set");
        if (set != null) {
            android.content.SharedPreferences.Editor e = getSharedPreferences("settings", MODE_PRIVATE).edit();
            for (String kv : set.split(",")) {
                int i = kv.indexOf('=');
                if (i < 0) continue;
                String k = kv.substring(0, i), v = kv.substring(i + 1);
                if (k.equals("night_test")) { if (v.isEmpty()) e.remove(k); else e.putBoolean(k, Boolean.parseBoolean(v)); }
                else if (k.equals("icons_test")) { if (v.isEmpty()) e.remove(k); else e.putBoolean(k, true); }
                else if (v.isEmpty() && k.endsWith("_test")) e.remove(k);
                else e.putString(k, v);
            }
            e.apply();
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(5894 | 1024 | 512);
        view = new WindowView(this);
        view.onExit(this::finish);
        setContentView(view);
        view.requestFocus();
    }
    @Override public void onResume() { super.onResume(); view.start(); }
    @Override public void onPause() { view.stop(); super.onPause(); }
    @Override public boolean dispatchKeyEvent(KeyEvent e) { return view.key(e) || super.dispatchKeyEvent(e); }
}
