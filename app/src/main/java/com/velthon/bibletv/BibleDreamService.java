package com.velthon.bibletv;

import android.service.dreams.DreamService;
import android.view.KeyEvent;

/** The screensaver. Interactive, so the remote can move between verses and open the menu; Back ends it. */
public class BibleDreamService extends DreamService {
    private WindowView view;

    @Override public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setFullscreen(true);
        setInteractive(true);
        setScreenBright(true);
        view = new WindowView(this);
        view.onExit(this::finish);
        setContentView(view);
        view.requestFocus();
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (view != null && view.key(e)) return true;
        // anything else (Home, input, power, the TV's own keys) wakes the TV as usual
        return super.dispatchKeyEvent(e);
    }
    @Override public void onDreamingStarted() { super.onDreamingStarted(); if (view != null) view.start(); }
    @Override public void onDreamingStopped() { if (view != null) view.stop(); super.onDreamingStopped(); }
    @Override public void onDetachedFromWindow() { if (view != null) view.stop(); super.onDetachedFromWindow(); }
}
