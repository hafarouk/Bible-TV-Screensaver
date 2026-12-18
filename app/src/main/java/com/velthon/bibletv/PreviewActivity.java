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
