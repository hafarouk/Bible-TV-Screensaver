package com.velthon.bibletv;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Random;

/**
 * The screen: a window with today's real weather behind it, the lantern on the sill lit at night, a glass bar
 * on top (weather, the next 12 hours, the Coptic date and feast, the country's holiday, and a QR code to read
 * the verse in the Bible), the verse in the middle, and golden dots flying from one verse to the next.
 * Everything is drawn at 1920×1080 and scaled to the TV.
 */
public class WindowView extends View {
    static final float W = 1920, H = 1080;
    private static final int GOLD = 0xFFE8B44A, CREAM = 0xFFFAF6EC, SOFT = 0xFFD4D6DE;

    private final SharedPreferences prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Verses verses = new Verses();
    private final WeatherFx fx;
    private final AmbientMusic music = new AmbientMusic();
    private final Random rnd = new Random();
    private Runnable exit;

    private final Typeface verseEn, sans, sansBold, arabic, arabicBold, clockFace;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);   // pictures: never tinted or faded
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    // the scene
    private String skyKind = "";
    private Bitmap sky, frost, sill, tvMark, qr;
    private boolean sillLit;
    private final HashMap<String, Bitmap> icons = new HashMap<>();
    private Bitmap bar, moodBar;                     // cached drawings, rebuilt when what they show changes
    private String barKey = "", moodKey = "";

    // the verse
    private Verses.Verse verse;
    private Block block, oldBlock;
    private boolean running, muted;

    // golden dots
    private float[] sx, sy, ex, ey, cx, cy, delay, size;
    private long dotsAt = -1;
    private static final long DOTS_MS = 3600;
    private final float[] pts = new float[2 * 2000];

    // remote
    private int overlay;                              // 0 none, 1 menu, 2 confirm, 3 guide
    private static final int MENU = 1, CONFIRM = 2, GUIDE = 3, PICK = 4, SHEET = 5;
    private int menuRow, moodPick, langPick;
    private String confirmKind = "";
    private long overlayAt, toastAt = -1, okDownAt = -1, upDownAt = -1, downDownAt = -1;
    private boolean okLongDone, upLongDone, downLongDone;
    private String toast = "";

    public WindowView(Context c) {
        super(c);
        prefs = c.getSharedPreferences("settings", Context.MODE_PRIVATE);
        setFocusable(true);
        setFocusableInTouchMode(true);
        // the launcher's fonts: Google Sans for English, Noto Naskh Arabic, Sofia Sans for the clock
        sans = font("fonts/velthon_sans.ttf", Typeface.SANS_SERIF);
        sansBold = font("fonts/velthon_sans_medium.ttf", Typeface.DEFAULT_BOLD);
        verseEn = sansBold;
        arabic = font("fonts/arabic_regular.ttf", Typeface.DEFAULT);
        arabicBold = font("fonts/arabic_bold.ttf", Typeface.DEFAULT_BOLD);
        clockFace = font("fonts/clock_sofia.ttf", Typeface.create("sans-serif-condensed", Typeface.BOLD));
        fx = new WeatherFx(1.6f);
        tvMark = asset("tv_mark.png", 2);
        shade = glow(0xFF000000);
        light = glow(0xFFFFFFFF);
        warm = glow(0xFFFFBE6E);
    }
    private final Bitmap shade, warm, light;
    private final Paint glowPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    /** A round soft glow, strongest in the middle, as a small picture. */
    private static Bitmap glow(int color) {
        Bitmap b = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new RadialGradient(64, 64, 64, new int[] {color, color & 0x80FFFFFF, color & 0x00FFFFFF}, new float[] {0, .45f, 1}, Shader.TileMode.CLAMP));
        new Canvas(b).drawCircle(64, 64, 64, p);
        return b;
    }

    void onExit(Runnable r) { exit = r; }

    // ------------------------------------------------------------------ life

    public void start() {
        if (running) return;
        running = true;
        verses.use(getContext(), mood());
        show(verses.next(), false);
        startMusic();
        Info.refresh(getContext(), false, () -> handler.post(this::dataChanged));
        handler.postDelayed(tick, 60_000);
        scheduleNext();
        invalidate();
    }
    public void stop() {
        running = false;
        handler.removeCallbacksAndMessages(null);
        music.stop();
    }
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            Info.refresh(getContext(), false, () -> handler.post(WindowView.this::dataChanged));
            dataChanged();
            handler.postDelayed(this, 60_000);
        }
    };
    private void dataChanged() { barKey = ""; checkScene(); invalidate(); }

    private int interval() {
        try { return Math.max(15, Integer.parseInt(prefs.getString("interval_choice", "60"))); } catch (Exception e) { return 60; }
    }
    private final Runnable advance = () -> { if (running) { show(verses.next(), true); scheduleNext(); } };
    private void scheduleNext() { handler.removeCallbacks(advance); handler.postDelayed(advance, interval() * 1000L); }

    private void startMusic() {
        String track = prefs.getString("music_track", "paz");
        if (!running || muted || "off".equals(track)) { music.stop(); return; }
        int vol;
        try { vol = Integer.parseInt(prefs.getString("music_volume_choice", "25")); } catch (Exception e) { vol = 25; }
        music.start(getContext(), vol, track);
    }
    void toggleMute() { muted = !muted; startMusic(); say(muted ? "Music off" : "Music on"); }

    private String mood() { return prefs.getString("mood", ""); }
    private String lang() { return prefs.getString("lang", "both"); }
    private boolean arUi() { return "ar".equals(lang()); }

    // ------------------------------------------------------------------ the scene

    private void checkScene() {
        Context c = getContext();
        String k = Info.sky(c);
        if (!k.equals(skyKind)) {
            Bitmap b = asset("sky_" + k + ".jpg", 1);
            if (b != null) {
                skyKind = k;
                if (sky != null && sky != b) sky.recycle();
                sky = b;
                frost = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(sky, 70, 40, true), 280, 158, true);
                boolean dark = brightBehindVerse();
                if (dark != darkText && verse != null) { darkText = dark; block = build(verse); oldBlock = null; dotsAt = -1; } else darkText = dark;
                fx.setKind(k, (int) W, (int) (H * .84f));
            }
        }
        String candle = prefs.getString("candle", "auto");
        boolean lit = candle.equals("on") || (candle.equals("auto") && Info.night(c));
        if (sill == null || lit != sillLit) {
            Bitmap b = asset(lit ? "sill_lit.png" : "sill_day.png", 1);
            if (b != null) { if (sill != null) sill.recycle(); sill = b; sillLit = lit; }
        }
    }

    private Bitmap asset(String name, int sample) {
        try (java.io.InputStream in = getContext().getAssets().open(name)) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            return BitmapFactory.decodeStream(in, null, o);
        } catch (Exception e) { return null; }
    }
    private Bitmap icon(String name) {
        if (!icons.containsKey(name)) icons.put(name, asset(name, 1));
        return icons.get(name);
    }
    private Typeface font(String path, Typeface fallback) {
        try { return Typeface.createFromAsset(getContext().getAssets(), path); } catch (Exception e) { return fallback; }
    }

    // ------------------------------------------------------------------ drawing

    @Override protected void onDraw(Canvas c) {
        if (sky == null || sill == null) checkScene();
        long now = SystemClock.uptimeMillis();
        c.save();
        c.scale(getWidth() / W, getHeight() / H);
        Rect src = null;
        RectF full = new RectF(0, 0, W, H);
        boolean view = !"off".equals(prefs.getString("view", "on"));
        c.drawColor(0xFF15110E);
        if (sky != null) {
            if (view) {
                c.drawBitmap(sky, src, full, bmp);
                fx.draw(c, W * .853f, H * .47f, .15f);
            } else {
                c.drawBitmap(frost, src, full, bmp);
                paint.setColor(0x30E8EEF6);
                c.drawRect(full, paint);
            }
        }
        // the glass: one soft reflection across it
        Path glint = new Path();
        glint.moveTo(300, 0); glint.lineTo(520, 0); glint.lineTo(180, 900); glint.lineTo(-40, 900); glint.close();
        paint.setColor(0x0AFFFFFF);
        c.drawPath(glint, paint);
        if (sill != null) {
            float sh = sill.getHeight() * W / sill.getWidth();
            c.drawBitmap(sill, null, new RectF(0, H - sh, W, H), bmp);
            if (sillLit) candleGlow(c, now, H - sh, sh);
            steam(c, now, W * 1416f / 1672f, H - sh + sh * 318f / 561f);
        }
        drawVerse(c, now);
        drawBar(c);
        drawMoodBar(c);
        drawFocus(c, now);
        if (overlay == SHEET) drawSheet(c);
        if (overlay == MENU) drawMenu(c);
        else if (overlay == CONFIRM) drawConfirm(c);
        else if (overlay == GUIDE) drawGuide(c);
        if (toastAt >= 0) drawToast(c, now);
        c.restore();
        if (running) postInvalidateDelayed(dotsAt >= 0 ? 16 : 40);
    }

    /** Steam rising from the coffee: three soft wisps drifting up and fading. */
    private final Paint steamPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private void steam(Canvas c, long now, float x, float y) {
        double t = now / 1000.0;
        for (int w = 0; w < 3; w++) {
            float off = (w - 1) * 18;
            for (int i = 0; i < 16; i++) {
                double f = ((i / 16.0) + t * (.16 + w * .025) + w * .33) % 1.0;
                float py = y - (float) (f * 170);
                float px = x + off + (float) (Math.sin(f * 6 + w * 2.1 + t * 1.2) * 16 * f + Math.sin(t * .7 + w) * 4);
                float r = (float) (9 + 30 * f);
                steamPaint.setAlpha((int) (58 * Math.sin(Math.PI * f) * (1 - f * .35)));
                c.drawBitmap(light, null, new RectF(px - r, py - r, px + r, py + r), steamPaint);
            }
        }
    }

    private void candleGlow(Canvas c, long now, float top, float sh) {
        float x = W * .121f, y = top + sh * .43f;
        double t = now / 1000.0;
        float f = (float) (.82 + .1 * Math.sin(t * 7.3) + .08 * Math.sin(t * 13.1 + 1));
        float r = 200 * f;
        glowPaint.setAlpha((int) (75 * f));
        c.drawBitmap(warm, null, new RectF(x - r, y - r, x + r, y + r), glowPaint);
    }

    // ------------------------------------------------------------------ the verse

    /** The verse laid out once: its lines, where they go, and their colour. */
    private final class Block {
        StaticLayout en, enRef, ar, arRef;
        float[] y = new float[4];
        float top, bottom;
        Verses.Verse v;
    }

    /** The verse itself: white, or deep navy when the view behind the window is bright. */
    private int verseColor(Verses.Verse v) { return darkText ? 0xFF14213A : 0xFFFFFFFF; }

    /** The reference takes the mood's colour (with All, the verse's own feeling); gold when it has none. */
    private int refColor(Verses.Verse v) {
        int m = Verses.moodIndex(mood());
        if (m < 0 && !"saved".equals(mood()) && v != null) m = Verses.moodIndex(v.mood);
        int k = m < 0 ? GOLD : Verses.MOOD_COLOR[m];
        if (darkText) return Color.rgb(Color.red(k) * 7 / 10, Color.green(k) * 7 / 10, Color.blue(k) * 7 / 10);   // deeper on a bright sky
        if (m == 5) return 0xFF5C9BF0;                                   // Sad's blue, lifted so it reads on a dark sky
        return k;
    }
    private boolean darkText;
    /** Is the view behind the verse bright (a sunny or snowy day)? Measured on the picture itself. */
    private boolean brightBehindVerse() {
        Bitmap b = "off".equals(prefs.getString("view", "on")) ? frost : sky;
        if (b == null) return false;
        Bitmap s = Bitmap.createScaledBitmap(b, 48, 27, true);
        double sum = 0; int n = 0;
        for (int y = 7; y < 19; y++) for (int x = 8; x < 40; x++) {
            int p = s.getPixel(x, y);
            sum += (.299 * Color.red(p) + .587 * Color.green(p) + .114 * Color.blue(p)) / 255.0; n++;
        }
        if (s != b) s.recycle();
        boolean frosted = "off".equals(prefs.getString("view", "on"));
        return sum / n + (frosted ? .1 : 0) > .5;
    }

    private StaticLayout layout(String s, Typeface f, float size, int color, float width, float spacing) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(f); p.setTextSize(size); p.setColor(color);
        if (darkText) p.setShadowLayer(12, 0, 0, 0xCCFFFFFF); else p.setShadowLayer(14, 0, 2, 0xB0000000);
        return StaticLayout.Builder.obtain(s, 0, s.length(), p, (int) width).setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(0, spacing).setIncludePad(false).build();
    }

    private Block build(Verses.Verse v) {
        String l = lang();
        boolean en = !l.equals("ar"), ar = !l.equals("en");
        int col = verseColor(v), rc = refColor(v);
        float room = 600;                           // between the Coptic line and the mood bar
        float scale = 1f;
        Block b = new Block();
        b.v = v;
        for (int tries = 0; tries < 14; tries++) {
            float big = (en && ar ? 54 : 70) * scale;
            b.en = en ? layout(v.en, verseEn, big, col, 1400, 1.12f) : null;
            b.enRef = en ? layout(Verses.refEn(v.ref), sansBold, Math.max(24, 32 * scale), rc, 1200, 1f) : null;
            b.ar = ar ? layout(v.ar, arabicBold, (en ? 50 : 66) * scale, col, 1400, 1.2f) : null;
            b.arRef = ar ? layout(Verses.refAr(v.ref), arabicBold, Math.max(24, 30 * scale), rc, 1200, 1f) : null;
            boolean tooMany = (b.en != null && b.en.getLineCount() > (ar ? 3 : 4)) || (b.ar != null && b.ar.getLineCount() > (en ? 3 : 4));
            float h = 0;
            if (b.en != null) h += b.en.getHeight() + 14 + b.enRef.getHeight();
            if (b.en != null && b.ar != null) h += 46;
            if (b.ar != null) h += b.ar.getHeight() + 14 + b.arRef.getHeight();
            if ((h <= room && !tooMany) || tries == 13) {
                float y = 262 + (room - h) / 2;
                b.top = y;
                if (b.en != null) { b.y[0] = y; y += b.en.getHeight() + 14; b.y[1] = y; y += b.enRef.getHeight() + 46; }
                if (b.ar != null) { b.y[2] = y; y += b.ar.getHeight() + 14; b.y[3] = y; y += b.arRef.getHeight(); }
                b.bottom = y;
                break;
            }
            scale *= .93f;
        }
        return b;
    }

    private void drawBlock(Canvas c, Block b, int alpha) {
        if (b == null || alpha <= 0) return;
        // a soft shade behind the words so they read on any sky
        float cyy = (b.top + b.bottom) / 2, ry = Math.max(300, (b.bottom - b.top) * .85f + 120);
        // a soft shade behind the words: dark under white text, light under navy text
        glowPaint.setAlpha(alpha * (darkText ? 120 : 110) / 255);
        c.drawBitmap(darkText ? light : shade, null, new RectF(W / 2 - 1150, cyy - ry, W / 2 + 1150, cyy + ry), glowPaint);
        StaticLayout[] ls = {b.en, b.enRef, b.ar, b.arRef};
        for (int i = 0; i < 4; i++) {
            if (ls[i] == null) continue;
            ls[i].getPaint().setAlpha(alpha);
            c.save();
            c.translate((W - ls[i].getWidth()) / 2f, b.y[i]);
            ls[i].draw(c);
            c.restore();
        }
    }

    private void show(Verses.Verse v, boolean animate) {
        verse = v;
        Block nb = build(v);
        makeQr(v);
        barKey = "";
        if (animate && block != null && !"none".equals(prefs.getString("transition", "dots"))) {
            oldBlock = block;
            block = nb;
            startDots(oldBlock, block);
        } else {
            block = nb; oldBlock = null; dotsAt = -1;
        }
        invalidate();
    }

    private void drawVerse(Canvas c, long now) {
        if (dotsAt < 0) { drawBlock(c, block, 255); return; }
        float t = (now - dotsAt) / (float) DOTS_MS;
        if (t >= 1) { dotsAt = -1; oldBlock = null; drawBlock(c, block, 255); return; }
        drawBlock(c, oldBlock, (int) (255 * clamp(1 - t / .22f)));
        drawBlock(c, block, (int) (255 * clamp((t - .68f) / .3f)));
        drawDots(c, t);
    }

    // ------------------------------------------------------------------ golden dots

    /** Points on the words of a block, sampled from a small drawing of it. */
    private float[] sample(Block b, int n) {
        int bw = 480, bh = 270;                         // a quarter of the screen
        Bitmap m = Bitmap.createBitmap(bw, bh, Bitmap.Config.ALPHA_8);
        Canvas k = new Canvas(m);
        k.scale(bw / W, bh / H);
        StaticLayout[] ls = {b.en, b.enRef, b.ar, b.arRef};
        for (int i = 0; i < 4; i++) {
            if (ls[i] == null) continue;
            ls[i].getPaint().setAlpha(255);
            k.save(); k.translate((W - ls[i].getWidth()) / 2f, b.y[i]); ls[i].draw(k); k.restore();
        }
        byte[] px = new byte[bw * bh];
        m.copyPixelsToBuffer(java.nio.ByteBuffer.wrap(px));
        m.recycle();
        int count = 0;
        int[] idx = new int[bw * bh];
        for (int i = 0; i < px.length; i++) if ((px[i] & 0xFF) > 110) idx[count++] = i;
        float[] out = new float[n * 2];
        for (int i = 0; i < n; i++) {
            if (count == 0) { out[2 * i] = W / 2 + (rnd.nextFloat() - .5f) * 800; out[2 * i + 1] = H * .42f + (rnd.nextFloat() - .5f) * 200; continue; }
            int p = idx[rnd.nextInt(count)];
            out[2 * i] = (p % bw + rnd.nextFloat()) * W / bw;
            out[2 * i + 1] = (p / bw + rnd.nextFloat()) * H / bh;
        }
        return out;
    }

    private void startDots(Block from, Block to) {
        int n = 1100;
        float[] a = sample(from, n), b = sample(to, n);
        sx = new float[n]; sy = new float[n]; ex = new float[n]; ey = new float[n]; cx = new float[n]; cy = new float[n];
        delay = new float[n]; size = new float[n];
        for (int i = 0; i < n; i++) {
            sx[i] = a[2 * i]; sy[i] = a[2 * i + 1]; ex[i] = b[2 * i]; ey[i] = b[2 * i + 1];
            // each dot flies up and around in its own arc, like sparks drifting in warm air
            float mx = (sx[i] + ex[i]) / 2, my = (sy[i] + ey[i]) / 2;
            cx[i] = mx + (rnd.nextFloat() - .5f) * 900;
            cy[i] = my - 120 - rnd.nextFloat() * 300;
            delay[i] = rnd.nextFloat() * .16f;
            size[i] = 2.2f + rnd.nextFloat() * 3.4f;
        }
        dotsAt = SystemClock.uptimeMillis();
    }

    private void drawDots(Canvas c, float t) {
        int n = sx.length;
        float appear = clamp(t / .14f), fade = 1 - clamp((t - .78f) / .22f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int pass = 0; pass < 3; pass++) {
            int k = 0;
            for (int i = 0; i < n; i++) {
                boolean big = size[i] > 3.9f;
                if ((pass == 0 && !big) || (pass == 1 && big)) continue;
                float u = clamp((t - .12f - delay[i]) / .62f);
                u = u * u * (3 - 2 * u);                                     // ease in and out
                float v = 1 - u;
                float x = v * v * sx[i] + 2 * v * u * cx[i] + u * u * ex[i];
                float y = v * v * sy[i] + 2 * v * u * cy[i] + u * u * ey[i];
                // a little shimmer while flying
                float w = (float) Math.sin(t * 40 + i) * 3 * u * v * 4;
                pts[k++] = x + w; pts[k++] = y;
            }
            if (k == 0) continue;
            int alpha = (int) (255 * appear * fade);
            if (pass == 0) { paint.setStrokeWidth(5.2f); paint.setColor(Color.argb(alpha, 255, 214, 120)); }
            else if (pass == 1) { paint.setStrokeWidth(3f); paint.setColor(Color.argb(alpha, 240, 190, 80)); }
            else { paint.setStrokeWidth(14f); paint.setColor(Color.argb(alpha / 7, 255, 200, 110)); }   // the glow around all
            c.drawPoints(pts, 0, k, paint);
        }
        paint.setStyle(Paint.Style.FILL);
    }

    private static float clamp(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }

    // ------------------------------------------------------------------ QR

    private void makeQr(Verses.Verse v) {
        try {
            EnumMap<EncodeHintType, Object> h = new EnumMap<>(EncodeHintType.class);
            h.put(EncodeHintType.MARGIN, 0);
            h.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.L);
            BitMatrix m = new QRCodeWriter().encode(Verses.link(v.ref, arUi()), BarcodeFormat.QR_CODE, 0, 0, h);
            int s = m.getWidth();
            int[] px = new int[s * s];
            for (int y = 0; y < s; y++) for (int x = 0; x < s; x++) px[y * s + x] = m.get(x, y) ? 0xFF14161C : 0xFFFFFFFF;
            qr = Bitmap.createBitmap(px, s, s, Bitmap.Config.ARGB_8888);
        } catch (Exception e) { qr = null; }
    }

    // ------------------------------------------------------------------ the top bar

    private void drawBar(Canvas c) {
        String key = verse == null ? "" : verse.ref + lang() + minuteKey();
        if (bar == null || !key.equals(barKey)) {
            if (bar == null) bar = Bitmap.createBitmap(1840, 170, Bitmap.Config.ARGB_8888);
            bar.eraseColor(0);
            paintBar(new Canvas(bar));
            barKey = key;
        }
        // a soft shade at the top so the bar reads on any sky, and one gold line under it
        if (topShade == null) topShade = new LinearGradient(0, 0, 0, 230, 0x8C000000, 0x00000000, Shader.TileMode.CLAMP);
        paint.setColor(0xFF000000);   // full strength: a shader is drawn at the paint's own alpha
        paint.setShader(topShade);
        c.drawRect(0, 0, W, 230, paint);
        paint.setShader(null);
        c.drawBitmap(bar, 40, 20, bmp);
        part[0].set(120, 18, WX + 22, 190);
        part[1].set(WX + 22, 34, 900, 170);
        part[2].set(900, 18, 1250, 192);
        part[3].set(1250, 34, 1636, 170);
        part[4].set(1636, 12, 1896, 180);
        // one gold line: under the clock, cutting its digits, and on all the way across to the other side
        float lx = 40 + lineX, ly = 20 + lineY;
        // it grows out of nothing before the clock and fades back to nothing at the far side
        if (goldLine == null) goldLine = new LinearGradient(lx - 60, 0, W - 30, 0, new int[] {0x00F2B640, 0xFFF2B640, 0xFFF2B640, 0x00F2B640}, new float[] {0, .1f, .82f, 1}, Shader.TileMode.CLAMP);
        paint.setColor(0xFF000000);
        paint.setShader(goldLine);
        c.drawRoundRect(new RectF(lx - 60, ly - 2.25f, W - 30, ly + 2.25f), 2.25f, 2.25f, paint);
        paint.setShader(null);
        drawQr(c);
        drawCoptic(c);
        if (prefs.getBoolean("icons_test", false)) iconSheet(c);
    }

    /** The Coptic date with today's feast or fast, always in Arabic, centred just under the gold line. */
    private void drawCoptic(Canvas c) {
        String cal = prefs.getString("church", "orthodox");
        if (cal.equals("off")) return;
        Context ctx = getContext();
        Calendar today = Calendar.getInstance();
        String date = arDigits(cal.equals("orthodox") ? Church.copticDate(today, true)
                : new SimpleDateFormat("d MMMM", new Locale("ar")).format(today.getTime()));
        Church.Feast f = Church.today(ctx);
        String[] season = Church.season(ctx);
        Church.Feast monthly = Church.monthly(ctx);
        String what = f != null ? f.in("ar") : season != null ? season[1] : monthly != null ? monthly.in("ar") : "";
        float ds = 30, ws = 28, gap = 26, badge = 34;
        float dw = measure(date, arabicBold, ds), ww = what.isEmpty() ? 0 : measure(what, arabic, ws);
        float total = badge + 14 + dw + (ww > 0 ? gap + ww : 0);
        float right = W / 2 + total / 2, y = 226;
        part[5].set(W / 2 - total / 2 - 24, y - 40, right + 24, y + 16);
        // right to left: the cross, the date in gold, a dot, then the feast
        float bx = right - badge / 2, by = y - 11;
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2.6f); paint.setColor(GOLD);
        c.drawCircle(bx, by, badge / 2 - 1, paint);
        paint.setStrokeWidth(3.4f);
        c.drawLine(bx, by - 10, bx, by + 11, paint);
        c.drawLine(bx - 7.5f, by - 3, bx + 7.5f, by - 3, paint);
        paint.setStyle(Paint.Style.FILL);
        float dx = right - badge - 14 - dw;
        text(c, date, dx, y, arabicBold, ds, GOLD, 0);
        if (ww > 0) {
            paint.setColor(0xB3FAF6EC);
            c.drawCircle(dx - gap / 2, y - 10, 3, paint);
            text(c, what, dx - gap - ww, y, arabic, ws, CREAM, 0);
        }
    }

    /** For checking the icon designs on the test TV. */
    private void iconSheet(Canvas c) {
        String[] n = {"clear-day", "clear-night", "partly-cloudy-day", "partly-cloudy-night", "overcast", "fog-day", "drizzle", "rain",
                "sleet", "snow", "partly-cloudy-day-rain", "partly-cloudy-night-snow", "thunderstorms-day-rain"};
        paint.setColor(0xE0101828);
        c.drawRoundRect(new RectF(120, 300, 1800, 760), 30, 30, paint);
        for (int i = 0; i < n.length; i++) {
            float x = 160 + (i % 7) * 236, y = 330 + (i / 7) * 220;
            c.drawBitmap(WxIcon.get(n[i], 140), x + 30, y, bmp);
            text(c, n[i], x, y + 175, sans, 18, SOFT, 220);
        }
    }
    private Shader topShade, goldLine;

    /** The QR code in whole screen pixels per square, never blurred by scaling, on a white tile with a quiet margin. */
    private void drawQr(Canvas c) {
        if (qr == null) return;
        float sx = getWidth() / W, sy = getHeight() / H;
        int n = qr.getWidth();
        int cell = Math.max(2, (int) Math.floor(116 * Math.min(sx, sy) / n));
        int size = cell * n;
        int right = Math.round((W - 56) * sx), top = Math.round(28 * sy);
        int left = right - size;
        c.save();
        c.scale(1 / sx, 1 / sy);
        paint.setColor(0xFFFFFFFF);
        float pad = 3 * cell;
        c.drawRoundRect(new RectF(left - pad, top - pad, right + pad, top + size + pad), 4 * cell, 4 * cell, paint);
        Paint sharp = new Paint();
        sharp.setFilterBitmap(false);
        sharp.setAntiAlias(false);
        c.drawBitmap(qr, null, new Rect(left, top, right, top + size), sharp);
        c.restore();
    }
    private String minuteKey() {
        Calendar k = Calendar.getInstance();
        return k.get(Calendar.DAY_OF_YEAR) + ":" + k.get(Calendar.HOUR_OF_DAY) + ":" + k.get(Calendar.MINUTE) + ":" + Info.p(getContext()).getLong("wx_at", 0) + Info.p(getContext()).getLong("hol_at", 0) + Info.p(getContext()).getLong("place_at", 0) + skyKind;
    }

    private void text(Canvas c, String s, float x, float y, Typeface f, float size, int color, float max) {
        tp.setTypeface(f); tp.setTextSize(size); tp.setColor(color); tp.setShadowLayer(overlay == 0 ? 6 : 0, 0, 2, 0xC0000000);
        if (max > 0) s = TextUtils.ellipsize(s, tp, max, TextUtils.TruncateAt.END).toString();
        c.drawText(s, x, y, tp);
    }
    private float measure(String s, Typeface f, float size) { tp.setTypeface(f); tp.setTextSize(size); return tp.measureText(s); }

    private void flag(Canvas c, String cc, float x, float y) {
        Bitmap f = icon("flags/" + cc.toLowerCase(Locale.ROOT) + ".png");
        if (f != null) { c.drawBitmap(f, null, new RectF(x, y, x + 40, y + 24), bmp); return; }
        text(c, Info.flag(cc), x, y + 22, Typeface.DEFAULT, 24, 0xFFFFFFFF, 0);
    }

    private void paintBar(Canvas c) {
        Context ctx = getContext();
        boolean ar = arUi();
        SharedPreferences ip = Info.p(ctx);
        // the TV mark
        if (tvMark != null) c.drawBitmap(tvMark, null, new RectF(28, 38, 92, 102), bmp);
        divider(c, 112);
        drawClock(c, 124, ar);
        // weather now
        String cc = ip.getString("cc", "");
        String city = ip.getString("city", "");
        String reg = ip.getString("region", "");
        String place = city.isEmpty() ? (ar ? "جارٍ تحديد الموقع…" : "Finding your city…") : city + ((cc.equals("CA") || cc.equals("US")) && !reg.isEmpty() && reg.length() <= 3 ? ", " + reg : "");
        if (Info.hasWeather(ctx)) {
            int code = ip.getInt("wx_code", 0);
            text(c, Info.condition(code, ar), WX, 70, ar ? arabicBold : sansBold, 30, CREAM, 860 - WX);
        } else text(c, ar ? "الطقس" : "Weather", WX, 70, ar ? arabicBold : sansBold, 34, SOFT, 0);
        if (!cc.isEmpty()) flag(c, cc, WX, 92);
        text(c, place, cc.isEmpty() ? WX : WX + 50, 114, sans, 26, SOFT, 860 - WX - (cc.isEmpty() ? 0 : 50));
        // the next 12 hours
        String[] fc = ip.getString("wx_fc", "").split(";");
        if (Info.hasWeather(ctx) && fc.length >= 1 && !fc[0].isEmpty()) {
            text(c, ar ? "خلال ١٢ ساعة" : "Next 12 hr", 878, 38, ar ? arabicBold : sansBold, 24, GOLD, 0);
            boolean h24 = h24();
            for (int i = 0; i < fc.length && i < 4; i++) {
                String[] f = fc[i].split(",");
                if (f.length < 4) continue;
                int hr = Integer.parseInt(f[0]);
                float x = 912 + i * 86;
                Bitmap ic = WxIcon.get(Info.icon(Integer.parseInt(f[2]), "0".equals(f[3])), 104);
                if (ic != null) c.drawBitmap(ic, null, new RectF(x - 26, 46, x + 26, 98), bmp);
                String hs = h24 ? String.format(Locale.ROOT, "%02d:00", hr) : (hr % 12 == 0 ? 12 : hr % 12) + (ar ? (hr < 12 ? " ص" : " م") : (hr < 12 ? " AM" : " PM"));
                // each hour as a little card: the icon, the hour, the temperature below it
                String tt = ar ? arDigits(f[1]) + "°" : f[1] + "°";
                if (ar) hs = arDigits(hs);
                Typeface ft = ar ? arabic : sans;
                text(c, hs, x - measure(hs, ft, 20) / 2, 118, ft, 20, SOFT, 0);
                text(c, tt, x - measure(tt, sansBold, 24) / 2, 148, sansBold, 24, CREAM, 0);
            }
        }
        divider(c, 1140);
        // the country's next public holiday: its name, then the flag and the day
        String hol = ip.getString(ar ? "hol_local" : "hol_name", "");
        if (!hol.isEmpty()) {
            float x = 1222;
            boolean today = ip.getBoolean("hol_today", false);
            text(c, hol, x, 70, ar ? arabicBold : sansBold, 30, today ? GOLD : CREAM, 1590 - x);
            if (!cc.isEmpty()) flag(c, cc, x, 94);
            String when = today ? (ar ? "عطلة رسمية اليوم" : "Public holiday today") : (ar ? "عطلة رسمية · " : "Public holiday · ") + holidayDate(ip.getString("hol_date", ""), ar);
            text(c, when, x + (cc.isEmpty() ? 0 : 52), 116, ar ? arabic : sans, 25, SOFT, 1590 - x - 52);
        }
        divider(c, 1612);
        // read it in the Bible
        book(c, 1640, 46);
        String r1 = ar ? "اقرأها في" : "Read it in", r2 = ar ? "الكتاب المقدس" : "the Bible";
        Typeface rf = ar ? arabicBold : sansBold;
        float rs = ar ? 17 : 21;
        text(c, r1, 1640 - measure(r1, rf, rs) / 2, 96, rf, rs, CREAM, 0);
        text(c, r2, 1640 - measure(r2, rf, rs) / 2, 120, rf, rs, CREAM, 0);

    }
    static String arDigits(String s) {
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) b.append(ch >= '0' && ch <= '9' ? (char) ('٠' + ch - '0') : ch);
        return b.toString();
    }
    /** The bar's dividers are drawn in the same line as its frame. */
    private void divider(Canvas c, float x) { }   // no frame, no dividers: one gold line under the bar holds it together

    private float WX = 560, lineX = 120, lineY = 158;   // where the weather column starts (just after the clock)

    /**
     * Exactly the phone's lock-screen clock (SaverView): Sofia Sans digits packed tight (-0.07), solid white, cut straight
     * at 78% of their height where the gold line runs; AM/PM thin (27% of the digit height) with its foot just above the cut;
     * the temperature (20%) level with the top of the digits and its icon under it, both inside AM/PM's width.
     */
    private void drawClock(Canvas c, float x, boolean ar) {
        Context ctx = getContext();
        Calendar k = Calendar.getInstance();
        boolean h24 = h24();
        int hr = k.get(Calendar.HOUR_OF_DAY);
        if (!h24) { hr %= 12; if (hr == 0) hr = 12; }
        String t = (hr < 10 ? "0" : "") + hr + ":" + (k.get(Calendar.MINUTE) < 10 ? "0" : "") + k.get(Calendar.MINUTE);
        String ap = h24 ? "" : (k.get(Calendar.AM_PM) == Calendar.AM ? "AM" : "PM");
        float clockH = 180, cut = clockH * .78f, top = 158 - cut;      // the cut (and the gold line) at bar y 158
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(clockFace); p.setLetterSpacing(-0.07f);
        Rect zr = new Rect();
        p.setTextSize(1000); p.getTextBounds("0", 0, 1, zr);
        float size = 1000 * clockH / zr.height();
        p.setTextSize(size);
        Path path = new Path();
        p.getTextPath(t, 0, t.length(), 0, top - zr.top * size / 1000f, path);
        RectF db = new RectF();
        path.computeBounds(db, true);
        path.offset(x - db.left, 0); db.offset(x - db.left, 0);
        Typeface thin = Typeface.create("sans-serif-light", Typeface.NORMAL);
        Paint amP = new Paint(Paint.ANTI_ALIAS_FLAG);
        amP.setTypeface(thin); amP.setTextSize(clockH * .27f);
        float sideX = db.right + clockH * .045f;
        float pw = amP.measureText(ap.isEmpty() ? "PM" : ap);
        if (!ap.isEmpty()) {
            Rect r = new Rect(); amP.getTextBounds(ap, 0, ap.length(), r);
            Path pp = new Path();
            amP.getTextPath(ap, 0, ap.length(), sideX - r.left, top + cut - clockH * .04f - r.bottom, pp);
            path.addPath(pp);
        }
        Paint solid = new Paint(Paint.ANTI_ALIAS_FLAG);
        solid.setColor(0xF2FFFFFF);
        c.save();
        c.clipRect(0, 0, 2000, top + cut);
        c.drawPath(path, solid);
        c.restore();
        SharedPreferences ip = Info.p(ctx);
        if (Info.hasWeather(ctx)) {
            String tmp = ip.getInt("wx_temp", 0) + (ip.getBoolean("wx_f", false) ? "°F" : "°C");
            Paint sideP = new Paint(Paint.ANTI_ALIAS_FLAG);
            sideP.setTypeface(thin); sideP.setColor(0xF2FFFFFF);
            float ts = clockH * .2f; sideP.setTextSize(ts);
            while (sideP.measureText(tmp) > pw && ts > clockH * .08f) { ts *= .94f; sideP.setTextSize(ts); }
            Rect tb = new Rect(); sideP.getTextBounds(tmp, 0, tmp.length(), tb);
            float ty = db.top;
            c.drawText(tmp, sideX + (pw - sideP.measureText(tmp)) / 2f, ty - tb.top, sideP);
            Bitmap ic = WxIcon.get(Info.icon(ip.getInt("wx_code", 0), Info.night(ctx)), 96);
            if (ic != null) {
                float ih = Math.min(pw * .55f, clockH * .17f), iy = ty + tb.height() + clockH * .06f;
                c.drawBitmap(ic, null, new RectF(sideX + (pw - ih) / 2f, iy, sideX + (pw + ih) / 2f, iy + ih), bmp);
            }
        }
        float right = ap.isEmpty() && !Info.hasWeather(ctx) ? db.right : sideX + pw;
        lineX = db.left; lineY = top + cut + 1.5f;   // the gold line: drawn in drawBar, from here across the screen
        WX = Math.max(650, right + 30);   // steady: wide enough for 00:00 PM, so it never jumps
    }

    private String holidayDate(String iso, boolean ar) {
        try {
            java.util.Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(iso);
            return new SimpleDateFormat(ar ? "d MMM" : "MMM d", ar ? new Locale("ar") : Locale.ENGLISH).format(d);
        } catch (Exception e) { return ""; }
    }

    /** An open book, drawn in gold. */
    private void book(Canvas c, float x, float y) {
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3.2f); paint.setColor(GOLD); paint.setStrokeCap(Paint.Cap.ROUND);
        Path p = new Path();
        p.moveTo(x, y + 14); p.cubicTo(x - 10, y + 2, x - 24, y + 2, x - 32, y + 6); p.lineTo(x - 32, y - 14);
        p.cubicTo(x - 24, y - 18, x - 10, y - 18, x, y - 6); p.lineTo(x, y + 14);
        p.cubicTo(x + 10, y + 2, x + 24, y + 2, x + 32, y + 6); p.lineTo(x + 32, y - 14);
        p.cubicTo(x + 24, y - 18, x + 10, y - 18, x, y - 6);
        c.drawPath(p, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    // ------------------------------------------------------------------ the mood bar

    /** Chips: 0 = all verses, 1..6 = the moods, 7 = saved verses (when there are any). */
    private int chips() { return Verses.savedCount(getContext()) > 0 ? 8 : 7; }
    private int chipOf(String m) { if (m.equals("saved")) return 7; int i = Verses.moodIndex(m); return i < 0 ? 0 : i + 1; }
    private String moodOfChip(int i) { return i == 0 ? "" : i == 7 ? "saved" : Verses.MOOD_ID[i - 1]; }

    private void drawMoodBar(Canvas c) {
        boolean picking = (overlay == MENU && menuRow == 0) || overlay == PICK || (focus == 7 && overlay == 0);
        int n = picking ? chips() : 7;
        int sel = picking ? moodPick : chipOf(mood());
        // with All, the chip of this verse's own feeling gets a fine line in its colour
        int own = sel == 0 && verse != null ? Verses.moodIndex(verse.mood) + 1 : -1;
        float cw = 196, x0 = W / 2 - n * cw / 2, y = 952;
        part[7].set(x0 - 24, y - 16, x0 + n * cw + 24, y + 82);
        paint.setColor(0xB0141418);
        c.drawRoundRect(new RectF(x0 - 24, y - 16, x0 + n * cw + 24, y + 82), 48, 48, paint);
        for (int k = 0; k < n; k++) {
            int i = k;                                            // chip index
            boolean on = i == sel;
            float x = x0 + k * cw;
            int col = i == 0 ? 0xFF8A8F9E : i == 7 ? GOLD : Verses.MOOD_COLOR[i - 1];
            if (on) {
                paint.setColor(col);
                c.drawRoundRect(new RectF(x - 6, y - 6, x + cw - 14, y + 72), 34, 34, paint);
                if (picking) {
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(4); paint.setColor(0xFFFFFFFF);
                    c.drawRoundRect(new RectF(x - 10, y - 10, x + cw - 10, y + 76), 38, 38, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
            }
            if (!on && own == i && own > 0 && !picking) {
                paint.setColor(col);
                c.drawRoundRect(new RectF(x + 12, y + 66, x + cw - 30, y + 71), 2.5f, 2.5f, paint);
            }
            // the little cross badge in the mood colour
            paint.setColor(on ? 0x40FFFFFF : col);
            c.drawRoundRect(new RectF(x + 12, y + 18, x + 46, y + 52), 8, 8, paint);
            paint.setColor(0xFFFFFFFF);
            c.drawRect(x + 27, y + 23, x + 31, y + 47, paint);
            c.drawRect(x + 19, y + 30, x + 39, y + 34, paint);
            String en = i == 0 ? "All" : i == 7 ? "Saved" : Verses.MOOD_EN[i - 1];
            String ar = i == 0 ? "الكل" : i == 7 ? "المحفوظة" : Verses.MOOD_AR[i - 1];
            int tc = on && (i == 1 || i == 7) ? 0xFF1A1A20 : CREAM;
            text(c, en, x + 56, y + 32, sansBold, 30, tc, cw - 72);
            text(c, ar, x + 56, y + 64, arabic, 24, tc, cw - 72);
        }
    }

    private void drawPickHint(Canvas c) {
        String h = "◀ ▶ choose a mood     OK  select     ↩  cancel";
        float w = measure(h, sansBold, 26) + 60;
        paint.setColor(0xD0141418);
        c.drawRoundRect(new RectF(W / 2 - w / 2, 872, W / 2 + w / 2, 926), 27, 27, paint);
        text(c, h, W / 2 - w / 2 + 30, 909, sansBold, 26, CREAM, 0);
    }

    // ------------------------------------------------------------------ menu, confirm, guide, toast

    private static final String[] LANG_ID = {"en", "ar", "both"};
    private static final String[] LANG_NAME = {"English", "العربية", "English + العربية"};
    private int langIndex(String l) { for (int i = 0; i < 3; i++) if (LANG_ID[i].equals(l)) return i; return 2; }

    private void panel(Canvas c, RectF r) {
        paint.setColor(0x78000000);
        c.drawRect(0, 0, W, H, paint);
        paint.setColor(0xF8161A28);
        c.drawRoundRect(r, 36, 36, paint);
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3); paint.setColor(0xC8E8BE64);
        c.drawRoundRect(r, 36, 36, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawMenu(Canvas c) {
        RectF r = new RectF(W / 2 - 470, 230, W / 2 + 470, 880);
        panel(c, r);
        text(c, "Menu", r.left + 50, r.top + 76, sansBold, 46, CREAM, 0);
        text(c, "◀ ▶ choose    OK apply    ↩ close", r.right - 50 - measure("◀ ▶ choose    OK apply    ↩ close", sans, 26), r.top + 74, sans, 26, SOFT, 0);
        String[] rows = {"Verses for a mood", "Verse language", "Save this verse", "Using your remote"};
        String[] vals = {moodPick == 0 ? "All verses" : moodPick == 7 ? "Saved verses" : Verses.MOOD_EN[moodPick - 1] + "  ·  " + Verses.MOOD_AR[moodPick - 1],
                LANG_NAME[langPick], verse == null ? "" : Verses.refEn(verse.ref), ""};
        for (int i = 0; i < rows.length; i++) {
            float y = r.top + 130 + i * 110;
            boolean f = i == menuRow;
            paint.setColor(f ? 0xFF2C3550 : 0xFF1F2536);
            c.drawRoundRect(new RectF(r.left + 40, y, r.right - 40, y + 92), 26, 26, paint);
            if (f) {
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3); paint.setColor(GOLD);
                c.drawRoundRect(new RectF(r.left + 40, y, r.right - 40, y + 92), 26, 26, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            text(c, rows[i], r.left + 76, y + 58, sansBold, 34, CREAM, 0);
            String v = vals[i];
            if (i < 2 && f) v = "◀  " + v + "  ▶";
            text(c, v, r.right - 76 - measure(v, i == 1 ? arabic : sans, 30), y + 57, i == 1 ? arabic : sans, 30, f ? GOLD : SOFT, 0);
        }
    }

    private void drawConfirm(Canvas c) {
        RectF r = new RectF(W / 2 - 440, H / 2 - 200, W / 2 + 440, H / 2 + 200);
        panel(c, r);
        String title, b1, b2, yes;
        if (confirmKind.equals("lang")) {
            int now = langIndex(lang());
            title = "Change the verse language?";
            b1 = "From " + LANG_NAME[now] + " to " + LANG_NAME[langPick] + ".";
            b2 = "◀ ▶ to pick another.  Your saved verses stay as they are.";
            yes = "Change";
        } else {
            title = "Save this verse?";
            b1 = verse == null ? "" : Verses.refEn(verse.ref) + " joins your saved verses.";
            b2 = "Choose “Saved” in the menu (OK) to see them again.";
            yes = "Save";
        }
        text(c, title, r.left + 50, r.top + 82, sansBold, 46, CREAM, 0);
        text(c, b1, r.left + 50, r.top + 152, confirmKind.equals("lang") ? arabic : sans, 32, SOFT, r.width() - 100);
        text(c, b2, r.left + 50, r.top + 198, sans, 28, 0xFF9CA0B2, r.width() - 100);
        float kx = key(c, r.left + 50, r.bottom - 112, "OK", yes, true);
        key(c, kx + 30, r.bottom - 112, "↩", confirmKind.equals("lang") ? "Keep as it is" : "Not now", false);
    }
    private float key(Canvas c, float x, float y, String k, String label, boolean primary) {
        float w = measure(label, sansBold, 30) + 116;
        paint.setColor(primary ? 0xFFE8BE64 : 0xFF3C4050);
        c.drawRoundRect(new RectF(x, y, x + w, y + 70), 35, 35, paint);
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3); paint.setColor(primary ? 0xFF14141A : 0xFFE6E6EB);
        c.drawRoundRect(new RectF(x + 14, y + 14, x + 62, y + 56), 10, 10, paint);
        paint.setStyle(Paint.Style.FILL);
        float kw = measure(k, sansBold, 22);
        text(c, k, x + 38 - kw / 2, y + 43, sansBold, 22, primary ? 0xFF14141A : 0xFFE6E6EB, 0);
        text(c, label, x + 78, y + 46, sansBold, 30, primary ? 0xFF14141A : 0xFFF0F0F5, 0);
        return x + w;
    }

    private void drawGuide(Canvas c) {
        RectF r = new RectF(W / 2 - 620, 140, W / 2 + 620, H - 120);
        panel(c, r);
        text(c, "Using your remote", r.left + 60, r.top + 86, sansBold, 52, CREAM, 0);
        float rx = r.left + 120, ry = r.top + 150;
        paint.setColor(0xFF303442);
        c.drawRoundRect(new RectF(rx, ry, rx + 170, ry + 560), 80, 80, paint);
        float px = rx + 85, py = ry + 170;
        paint.setColor(0xFF464A5A); c.drawCircle(px, py, 70, paint);
        paint.setColor(0xFFE8BE64); c.drawCircle(px, py, 28, paint);
        paint.setColor(0xFF464A5A); c.drawCircle(px, py + 134, 24, paint);
        String[][] arrows = {{"▲", "0", "-50"}, {"▼", "0", "50"}, {"◀", "-50", "0"}, {"▶", "50", "0"}, {"↩", "0", "134"}};
        for (String[] a : arrows) {
            float w = measure(a[0], Typeface.DEFAULT, 24);
            text(c, a[0], px + Float.parseFloat(a[1]) - w / 2, py + Float.parseFloat(a[2]) + 9, Typeface.DEFAULT, 24, 0xFFF0F0F5, 0);
        }
        String[][] rows = {{"▲ ▼ ◀ ▶", "Move the gold ring between the parts of the screen"}, {"OK", "Open that part: its settings, or the saint's story"}, {"◀  ▶", "On the verse: previous / next verse"}, {"Mood bar", "◀ ▶ choose a mood, OK select"},
                {"↩ Back", "Close a menu or cancel"}, {"Long OK", "This guide, any time"}};
        float y = r.top + 150;
        for (String[] row : rows) {
            paint.setColor(0xFF3C4050);
            c.drawRoundRect(new RectF(r.left + 380, y - 6, r.left + 560, y + 50), 26, 26, paint);
            float w = measure(row[0], sansBold, 26);
            text(c, row[0], r.left + 470 - w / 2, y + 31, sansBold, 26, GOLD, 0);
            text(c, row[1], r.left + 590, y + 34, sans, 36, 0xFFEBEBF0, 0);
            y += 78;
        }
        text(c, "The ring goes away by itself after a few seconds. Number keys 0–6 pick a mood.", r.left + 380, r.bottom - 50, sans, 28, 0xFFB4B8C6, 0);
    }

    private void say(String s) { toast = s; toastAt = SystemClock.uptimeMillis(); invalidate(); }
    private void drawToast(Canvas c, long now) {
        float t = (now - toastAt) / 2200f;
        if (t >= 1) { toastAt = -1; return; }
        int a = (int) (255 * Math.min(1, Math.min(t * 6, (1 - t) * 4)));
        float w = measure(toast, sansBold, 32) + 80;
        paint.setColor(Color.argb(a * 220 / 255, 22, 26, 40));
        c.drawRoundRect(new RectF(W / 2 - w / 2, 840, W / 2 + w / 2, 912), 36, 36, paint);
        text(c, toast, W / 2 - w / 2 + 40, 888, sansBold, 32, Color.argb(a, 250, 246, 236), 0);
    }

    // ------------------------------------------------------------------ the remote

    private void open(int which) { overlay = which; overlayAt = SystemClock.uptimeMillis(); handler.removeCallbacks(autoClose); handler.postDelayed(autoClose, 20_000); invalidate(); }
    private void close() { overlay = 0; handler.removeCallbacks(autoClose); invalidate(); }
    private final Runnable autoClose = this::close;

    private void openMenu() {
        menuRow = 0;
        moodPick = Math.min(chipOf(mood()), chips() - 1);
        langPick = langIndex(lang());
        open(MENU);
    }
    private void ask(String kind) {
        confirmKind = kind;
        if (kind.equals("lang")) langPick = (langIndex(lang()) + 1) % 3;
        open(CONFIRM);
    }

    private void setLang(String l) {
        prefs.edit().putString("lang", l).apply();
        makeQr(verse);
        block = build(verse); oldBlock = null; dotsAt = -1; barKey = "";
        invalidate();
    }
    private void setMood(String m) {
        prefs.edit().putString("mood", m).apply();
        verses.use(getContext(), m);
        show(verses.next(), true);
        scheduleNext();
    }
    private void saveVerse() {
        if (verse == null) return;
        say(Verses.save(getContext(), verse) ? "Saved  ✓  " + Verses.refEn(verse.ref) : "Already saved");
    }

    // ------------------------------------------------------------------ the remote: a gold ring moves between the parts

    /** 0 clock, 1 weather, 2 next 12 hours, 3 holiday, 4 QR, 5 Coptic day, 6 verse, 7 mood bar; -1 none. */
    private int focus = -1, lastTop = 1;
    private long focusAt;
    private final RectF[] part = {new RectF(), new RectF(), new RectF(), new RectF(), new RectF(), new RectF(), new RectF(), new RectF()};
    private boolean h24() {
        String c = prefs.getString("clock24", "auto");
        return c.equals("auto") ? android.text.format.DateFormat.is24HourFormat(getContext()) : c.equals("24");
    }
    private void focusOn(int f) {
        focus = f; focusAt = SystemClock.uptimeMillis();
        if (f >= 0 && f <= 4) lastTop = f;
        if (f == 7) moodPick = Math.min(chipOf(mood()), chips() - 1);
        invalidate();
    }

    private void drawFocus(Canvas c, long now) {
        if (focus < 0 || overlay != 0) return;
        if (now - focusAt > 12_000) { focus = -1; return; }
        RectF r = focus == 6 && block != null ? new RectF(250, block.top - 22, W - 250, block.bottom + 18) : part[focus];
        if (r.isEmpty()) return;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(10); paint.setColor(0x40F2B640);
        c.drawRoundRect(r, 26, 26, paint);
        paint.setStrokeWidth(3.5f); paint.setColor(0xFFF2B640);
        c.drawRoundRect(r, 26, 26, paint);
        paint.setStyle(Paint.Style.FILL);
        String[] hints = {"OK  Clock", "OK  Weather & city", "OK  Next 12 hours", "OK  Holidays", "OK  Big QR code", "OK  أحداث اليوم", "OK  Verse options   ◀ ▶ verses", "◀ ▶  choose     OK  select"};
        String h = hints[focus];
        Typeface tf = focus == 5 ? arabicBold : sansBold;
        float w = measure(h, tf, 24) + 44, hx = Math.max(20, Math.min(W - 20 - w, r.centerX() - w / 2));
        float hy = focus == 7 ? r.top - 58 : r.bottom + 12;
        paint.setColor(0xE6141820);
        c.drawRoundRect(new RectF(hx, hy, hx + w, hy + 42), 21, 21, paint);
        text(c, h, hx + 22, hy + 30, tf, 24, 0xFFF2D58A, 0);
    }

    // ---- the panels that open from each part

    private String sheet = "";
    private int sheetRow;
    /** A row of a panel: a choice saved in the settings (◀ ▶), or an action (OK). */
    private static final class Row {
        final String label, key; final String[] names, values; final Runnable action;
        Row(String label, String key, String[] names, String[] values) { this.label = label; this.key = key; this.names = names; this.values = values; action = null; }
        Row(String label, Runnable action) { this.label = label; key = null; names = null; values = null; this.action = action; }
    }
    private Row[] rows() {
        switch (sheet) {
            case "clock": return new Row[] {new Row("Clock", "clock24", new String[] {"Like the TV", "12-hour", "24-hour"}, new String[] {"auto", "12", "24"})};
            case "weather": return new Row[] {
                    new Row("Temperature", "units", new String[] {"Auto", "°C", "°F"}, new String[] {"auto", "c", "f"}),
                    new Row("Change my city (opens Settings)", this::openSettings)};
            case "verse": return new Row[] {
                    new Row("Save this verse", this::saveVerse),
                    new Row("Verse language", "lang", new String[] {"English", "العربية", "Both"}, new String[] {"en", "ar", "both"}),
                    new Row("Each verse stays", "interval_choice", new String[] {"30 sec", "1 min", "2 min", "5 min"}, new String[] {"30", "60", "120", "300"}),
                    new Row("Between verses", "transition", new String[] {"Golden dots", "None"}, new String[] {"dots", "none"})};
            default: return new Row[0];
        }
    }
    private String def(String key) {
        switch (key) { case "lang": return "both"; case "interval_choice": return "60"; case "transition": return "dots"; default: return "auto"; }
    }
    private void openSheet(String which) { sheet = which; sheetRow = 0; open(SHEET); }
    private void openSettings() {
        try {
            android.content.Intent i = new android.content.Intent(getContext(), MainActivity.class);
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
            if (exit != null) exit.run();
        } catch (Exception ignored) { }
    }
    private void changeRow(Row r, int d) {
        String cur = prefs.getString(r.key, def(r.key));
        int at = 0;
        for (int i = 0; i < r.values.length; i++) if (r.values[i].equals(cur)) at = i;
        String v = r.values[(at + d + r.values.length) % r.values.length];
        if (r.key.equals("lang")) setLang(v);
        else prefs.edit().putString(r.key, v).apply();
        if (r.key.equals("units")) Info.refresh(getContext(), true, () -> handler.post(this::dataChanged));
        if (r.key.equals("interval_choice")) scheduleNext();
        barKey = "";
    }

    private void drawSheet(Canvas c) {
        switch (sheet) {
            case "forecast": drawForecastSheet(c); return;
            case "holidays": drawHolidaySheet(c); return;
            case "qr": drawQrSheet(c); return;
            case "coptic": drawCopticSheet(c); return;
        }
        Row[] rs = rows();
        String title = sheet.equals("clock") ? "Clock" : sheet.equals("weather") ? "Weather" : "This verse";
        float hgt = 190 + rs.length * 104 + (sheet.equals("weather") ? 70 : 0);
        RectF r = new RectF(W / 2 - 520, H / 2 - hgt / 2, W / 2 + 520, H / 2 + hgt / 2);
        panel(c, r);
        text(c, title, r.left + 50, r.top + 76, sansBold, 44, CREAM, 0);
        String hint = "▲ ▼ move    ◀ ▶ change    OK do    ↩ close";
        text(c, hint, r.right - 50 - measure(hint, sans, 24), r.top + 72, sans, 24, SOFT, 0);
        float y = r.top + 118;
        if (sheet.equals("weather")) {
            SharedPreferences ip = Info.p(getContext());
            String how = ip.getString("place_how", "");
            String line = ip.getString("city", "") + (ip.getString("region", "").isEmpty() ? "" : ", " + ip.getString("region", ""))
                    + ("chosen".equals(how) ? "  — your choice" : "device".equals(how) ? "  — from this TV's location" : "  — from the internet address");
            text(c, line, r.left + 56, y + 34, sans, 30, SOFT, r.width() - 110);
            y += 70;
        }
        for (int i = 0; i < rs.length; i++) {
            boolean f = i == sheetRow;
            RectF rr = new RectF(r.left + 40, y, r.right - 40, y + 88);
            paint.setColor(f ? 0xFF2C3550 : 0xFF1F2536);
            c.drawRoundRect(rr, 24, 24, paint);
            if (f) { paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3); paint.setColor(GOLD); c.drawRoundRect(rr, 24, 24, paint); paint.setStyle(Paint.Style.FILL); }
            text(c, rs[i].label, rr.left + 36, y + 56, sansBold, 32, CREAM, 0);
            if (rs[i].key != null) {
                String cur = prefs.getString(rs[i].key, def(rs[i].key)), name = rs[i].names[0];
                for (int k = 0; k < rs[i].values.length; k++) if (rs[i].values[k].equals(cur)) name = rs[i].names[k];
                String v = f ? "◀  " + name + "  ▶" : name;
                Typeface tf = name.equals("العربية") ? arabic : sans;
                text(c, v, rr.right - 36 - measure(v, tf, 30), y + 55, tf, 30, f ? GOLD : SOFT, 0);
            } else if (f) text(c, "OK", rr.right - 36 - measure("OK", sansBold, 28), y + 55, sansBold, 28, GOLD, 0);
            y += 104;
        }
    }

    private void drawForecastSheet(Canvas c) {
        RectF r = new RectF(W / 2 - 800, H / 2 - 250, W / 2 + 800, H / 2 + 250);
        panel(c, r);
        SharedPreferences ip = Info.p(getContext());
        text(c, "The next 12 hours", r.left + 50, r.top + 76, sansBold, 44, CREAM, 0);
        String sun = "Sunrise " + hm(ip.getInt("sunrise", 420)) + "     Sunset " + hm(ip.getInt("sunset", 1020));
        text(c, sun, r.right - 50 - measure(sun, sans, 28), r.top + 74, sans, 28, GOLD, 0);
        String[] fc = ip.getString("wx_fc12", "").split(";");
        float cw = (r.width() - 80) / 12f;
        for (int i = 0; i < fc.length && i < 12; i++) {
            String[] f = fc[i].split(",");
            if (f.length < 4) continue;
            float x = r.left + 40 + cw * i + cw / 2;
            String hs = hm(Integer.parseInt(f[0]) * 60);
            text(c, hs, x - measure(hs, sans, 24) / 2, r.top + 170, sans, 24, SOFT, 0);
            c.drawBitmap(WxIcon.get(Info.icon(Integer.parseInt(f[2]), "0".equals(f[3])), 110), null, new RectF(x - 48, r.top + 196, x + 48, r.top + 292), bmp);
            String t = f[1] + "°";
            text(c, t, x - measure(t, sansBold, 38) / 2, r.top + 350, sansBold, 38, CREAM, 0);
            String cond = Info.condition(Integer.parseInt(f[2]), false);
            text(c, cond, x - Math.min(cw - 8, measure(cond, sans, 20)) / 2, r.top + 388, sans, 20, SOFT, cw - 8);
        }
        text(c, "↩ close", r.right - 50 - measure("↩ close", sans, 24), r.bottom - 30, sans, 24, SOFT, 0);
    }
    private String hm(int minutes) {
        int h = (minutes / 60) % 24, m = minutes % 60;
        if (h24()) return String.format(Locale.ROOT, "%02d:%02d", h, m);
        return (h % 12 == 0 ? 12 : h % 12) + (m == 0 ? "" : String.format(Locale.ROOT, ":%02d", m)) + (h < 12 ? " AM" : " PM");
    }

    private void drawHolidaySheet(Canvas c) {
        SharedPreferences ip = Info.p(getContext());
        String[] list = ip.getString("hol_list", "").split("\n");
        RectF r = new RectF(W / 2 - 560, H / 2 - 330, W / 2 + 560, H / 2 + 330);
        panel(c, r);
        String cc = ip.getString("cc", "");
        if (!cc.isEmpty()) flag(c, cc, r.left + 50, r.top + 48);
        text(c, "Public holidays", r.left + (cc.isEmpty() ? 50 : 106), r.top + 76, sansBold, 44, CREAM, 0);
        float y = r.top + 150;
        boolean any = false;
        for (String row : list) {
            String[] f = row.split("\\|");
            if (f.length < 3) continue;
            any = true;
            String when = holidayDate(f[0], false);
            try {
                java.util.Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(f[0]);
                when = new SimpleDateFormat("EEE, MMM d", Locale.ENGLISH).format(d);
            } catch (Exception ignored) { }
            text(c, when, r.left + 60, y, sans, 30, GOLD, 0);
            text(c, f[1], r.left + 330, y, sansBold, 32, CREAM, 480);
            if (!f[2].equals(f[1])) text(c, f[2], r.right - 60 - Math.min(260, measure(f[2], arabic, 28)), y, arabic, 28, SOFT, 260);
            y += 76;
        }
        if (!any) text(c, "No public holidays found for this country.", r.left + 60, y, sans, 30, SOFT, 0);
        text(c, "↩ close", r.right - 50 - measure("↩ close", sans, 24), r.bottom - 30, sans, 24, SOFT, 0);
    }

    private void drawQrSheet(Canvas c) {
        RectF r = new RectF(W / 2 - 420, H / 2 - 400, W / 2 + 420, H / 2 + 400);
        panel(c, r);
        String t = verse == null ? "" : Verses.refEn(verse.ref);
        text(c, t, W / 2 - measure(t, sansBold, 40) / 2, r.top + 80, sansBold, 40, GOLD, 0);
        bigQr(c, qr, W / 2, r.top + 120, 560);
        String s1 = "Scan with your phone to read it in the Bible";
        text(c, s1, W / 2 - measure(s1, sans, 28) / 2, r.bottom - 40, sans, 28, SOFT, 0);
    }

    /** A QR code in whole screen pixels per square on a white tile, centred at x, from top, about size wide. */
    private void bigQr(Canvas c, Bitmap code, float cx, float top, float size) {
        if (code == null) return;
        float sx = getWidth() / W, sy = getHeight() / H;
        int n = code.getWidth();
        int cell = Math.max(2, (int) Math.floor(size * Math.min(sx, sy) / (n + 6)));
        int px = cell * n, l = Math.round(cx * sx - px / 2f), t = Math.round(top * sy + 3 * cell);
        c.save(); c.scale(1 / sx, 1 / sy);
        paint.setColor(0xFFFFFFFF);
        c.drawRoundRect(new RectF(l - 3 * cell, t - 3 * cell, l + px + 3 * cell, t + px + 3 * cell), 4 * cell, 4 * cell, paint);
        Paint sharp = new Paint(); sharp.setFilterBitmap(false);
        c.drawBitmap(code, null, new Rect(l, t, l + px, t + px), sharp);
        c.restore();
    }

    // ---- the saint or feast of the day, in Arabic, with a QR code to its full story in the Synaxarium

    private org.json.JSONObject synax;
    private Bitmap copticQr;
    private String copticQrUrl = "";
    private org.json.JSONObject today() {
        try {
            if (synax == null) {
                try (java.io.InputStream in = getContext().getAssets().open("synaxarium_ar.json")) { synax = new org.json.JSONObject(new String(Info.read(in), "UTF-8")); }
            }
            int[] md = Church.coptic(Calendar.getInstance());
            return synax.optJSONObject(md[0] + "-" + md[1]);
        } catch (Exception e) { synax = new org.json.JSONObject(); return null; }
    }
    /** Today's saint or memorial in the General Roman Calendar, {Arabic, English}, or null. */
    private String[] catholicSaint(Calendar t) {
        String key = String.format(Locale.ROOT, "%02d-%02d", t.get(Calendar.MONTH) + 1, t.get(Calendar.DAY_OF_MONTH));
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(getContext().getAssets().open("catholic_saints.tsv"), "UTF-8"))) {
            for (String line; (line = r.readLine()) != null; ) {
                String[] f = line.split("\t");
                if (f.length >= 3 && f[0].equals(key)) return new String[] {f[1], f[2]};
            }
        } catch (Exception ignored) { }
        return null;
    }

    /** One Arabic line, right-aligned at rx, cut to fit; returns the next line's y. */
    private float arLine(Canvas c, String s, float rx, float y, Typeface tf, float size, int color, float maxw, float step) {
        tp.setTypeface(tf); tp.setTextSize(size);
        s = TextUtils.ellipsize(s, tp, maxw, TextUtils.TruncateAt.END).toString();
        text(c, s, rx - measure(s, tf, size), y, tf, size, color, 0);
        return y + step;
    }

    /** Today in both churches, in Arabic: Coptic feasts, fasts and saints, and the Catholic feast, season and saint. */
    private void drawCopticSheet(Canvas c) {
        RectF r = new RectF(W / 2 - 800, 120, W / 2 + 800, H - 130);
        panel(c, r);
        Calendar now = Calendar.getInstance();
        org.json.JSONObject d = today();
        String url = d != null ? d.optString("url") : "https://st-takla.org/Full-Free-Coptic-Books/Synaxarium-or-Synaxarion/";
        if (!url.equals(copticQrUrl)) { copticQr = qrFor(url); copticQrUrl = url; }
        float rx = r.right - 60, maxw = r.width() - 620, y = r.top + 80;
        boolean catholicFirst = prefs.getString("church", "orthodox").equals("catholic");
        for (int pass = 0; pass < 2; pass++) {
            boolean coptic = (pass == 0) != catholicFirst;
            if (pass == 1) { paint.setColor(0x40FFFFFF); c.drawRect(r.left + 560, y - 26, rx, y - 24, paint); y += 26; }
            if (coptic) {
                y = arLine(c, "الكنيسة القبطية الأرثوذكسية — " + arDigits(Church.copticDate(now, true)), rx, y, arabicBold, 36, GOLD, maxw, 58);
                Church.Feast f = Church.feastFor(now, true);
                String[] sea = Church.seasonFor(now, true);
                if (f != null) y = arLine(c, f.in("ar"), rx, y, arabicBold, 32, CREAM, maxw, 52);
                if (sea != null) y = arLine(c, sea[1], rx, y, arabic, 30, SOFT, maxw, 50);
                org.json.JSONArray names = d == null ? null : d.optJSONArray("names");
                int max = pass == 0 ? 5 : 3;
                for (int i = 0; names != null && i < names.length() && i < max; i++)
                    y = arLine(c, "✝  " + names.optString(i), rx, y, arabic, 29, CREAM, maxw, 48);
            } else {
                String date = arDigits(new SimpleDateFormat("d MMMM", new Locale("ar")).format(now.getTime()));
                y = arLine(c, "الكنيسة الكاثوليكية — " + date, rx, y, arabicBold, 36, GOLD, maxw, 58);
                Church.Feast f = Church.feastFor(now, false);
                String[] sea = Church.seasonFor(now, false);
                String[] saint = catholicSaint(now);
                if (f != null) y = arLine(c, f.in("ar"), rx, y, arabicBold, 32, CREAM, maxw, 52);
                if (sea != null) y = arLine(c, sea[1], rx, y, arabic, 30, SOFT, maxw, 50);
                if (saint != null && (f == null || !f.in("ar").equals(saint[0]))) y = arLine(c, "✝  " + saint[0], rx, y, arabic, 29, CREAM, maxw, 48);
            }
            y += 20;
        }
        bigQr(c, copticQr, r.left + 280, r.top + 110, 440);
        String s1 = "امسح الرمز بهاتفك لقراءة السنكسار كاملًا";
        text(c, s1, r.left + 280 - measure(s1, arabic, 26) / 2, r.top + 620, arabic, 26, SOFT, 0);
        String src = "St-Takla.org";
        text(c, src, r.left + 280 - measure(src, sans, 22) / 2, r.top + 656, sans, 22, 0xFF9CA0B2, 0);
    }
    private Bitmap qrFor(String url) {
        try {
            EnumMap<EncodeHintType, Object> h = new EnumMap<>(EncodeHintType.class);
            h.put(EncodeHintType.MARGIN, 0);
            h.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.L);
            BitMatrix m = new QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 0, 0, h);
            int s = m.getWidth();
            int[] px = new int[s * s];
            for (int y = 0; y < s; y++) for (int x = 0; x < s; x++) px[y * s + x] = m.get(x, y) ? 0xFF14161C : 0xFFFFFFFF;
            return Bitmap.createBitmap(px, s, s, Bitmap.Config.ARGB_8888);
        } catch (Exception e) { return null; }
    }

    /** All remote keys come here. @return true when handled */
    public boolean key(KeyEvent e) {
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN, up = e.getAction() == KeyEvent.ACTION_UP;
        boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER || k == KeyEvent.KEYCODE_BUTTON_A;
        boolean first = down && e.getRepeatCount() == 0;
        if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_VOLUME_MUTE || k == KeyEvent.KEYCODE_M) {
            if (first) toggleMute();
            return true;
        }
        if (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_6 && overlay == 0) {
            if (up) { String m = moodOfChip(k - KeyEvent.KEYCODE_0); if (!m.equals(mood())) setMood(m); }
            return true;
        }
        if (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_ESCAPE) {
            if (!up) return true;
            if (overlay != 0) close(); else if (focus >= 0) focusOn(-1); else if (exit != null) exit.run();
            return true;
        }
        if (ok) {
            if (down) {
                if (e.getRepeatCount() == 0) okLongDone = false;
                else if (!okLongDone && (e.isLongPress() || e.getEventTime() - e.getDownTime() > 650)) { okLongDone = true; focusOn(-1); open(GUIDE); }
                return true;
            }
            if (!up || okLongDone) return true;
            if (overlay == GUIDE) { close(); return true; }
            if (overlay == CONFIRM) { if (confirmKind.equals("lang")) setLang(LANG_ID[langPick]); else saveVerse(); close(); return true; }
            if (overlay == SHEET) {
                Row[] rs = rows();
                if (sheetRow < rs.length && rs[sheetRow].action != null) { Runnable a = rs[sheetRow].action; close(); a.run(); }
                else close();
                return true;
            }
            if (overlay != 0) { close(); return true; }
            switch (focus) {
                case -1: focusOn(6); break;
                case 0: openSheet("clock"); break;
                case 1: openSheet("weather"); break;
                case 2: openSheet("forecast"); break;
                case 3: openSheet("holidays"); break;
                case 4: openSheet("qr"); break;
                case 5: openSheet("coptic"); break;
                case 6: openSheet("verse"); break;
                case 7: { String m = moodOfChip(moodPick); focusOn(-1); if (!m.equals(mood())) setMood(m); break; }
            }
            return true;
        }
        boolean left = k == KeyEvent.KEYCODE_DPAD_LEFT, right = k == KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean upK = k == KeyEvent.KEYCODE_DPAD_UP, downK = k == KeyEvent.KEYCODE_DPAD_DOWN;
        if (k == KeyEvent.KEYCODE_MEDIA_NEXT || k == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || k == KeyEvent.KEYCODE_MEDIA_PREVIOUS || k == KeyEvent.KEYCODE_MEDIA_REWIND) {
            if (first && overlay == 0) { show(k == KeyEvent.KEYCODE_MEDIA_NEXT || k == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD ? verses.next() : verses.previous(), true); scheduleNext(); }
            return true;
        }
        if (!(left || right || upK || downK)) return false;
        if (!down) return true;
        if (overlay == SHEET) {
            Row[] rs = rows();
            if (upK && first) sheetRow = Math.max(0, sheetRow - 1);
            else if (downK && first) sheetRow = Math.min(Math.max(0, rs.length - 1), sheetRow + 1);
            else if ((left || right) && first && sheetRow < rs.length && rs[sheetRow].key != null) changeRow(rs[sheetRow], right ? 1 : -1);
            open(SHEET);
            return true;
        }
        if (overlay == CONFIRM) {
            if ((left || right) && first && confirmKind.equals("lang")) { int d = right ? 1 : -1; langPick = (langPick + d + 3) % 3; if (LANG_ID[langPick].equals(lang())) langPick = (langPick + d + 3) % 3; open(CONFIRM); }
            return true;
        }
        if (overlay != 0) return true;
        boolean coptic = !prefs.getString("church", "orthodox").equals("off");
        if (focus < 0) { if (first) focusOn(6); return true; }
        focusAt = SystemClock.uptimeMillis();
        if (focus == 6 && (left || right)) {                 // on the verse, ◀ ▶ move through the verses
            if (e.getRepeatCount() % 4 == 0) { show(right ? verses.next() : verses.previous(), true); scheduleNext(); }
            return true;
        }
        if (!first) return true;
        if (focus == 7 && (left || right)) { moodPick = (moodPick + (right ? 1 : -1) + chips()) % chips(); invalidate(); return true; }
        if (focus <= 4) {
            if (left) focusOn(Math.max(0, focus - 1));
            else if (right) focusOn(Math.min(4, focus + 1));
            else if (downK) focusOn(coptic ? 5 : 6);
            return true;
        }
        if (focus == 5) { if (upK) focusOn(lastTop); else if (downK) focusOn(6); return true; }
        if (focus == 6) { if (upK) focusOn(coptic ? 5 : lastTop); else if (downK) focusOn(7); return true; }
        if (focus == 7) { if (upK) focusOn(6); return true; }
        return true;
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) { return key(event) || super.onKeyDown(keyCode, event); }
    @Override public boolean onKeyUp(int keyCode, KeyEvent event) { return key(event) || super.onKeyUp(keyCode, event); }
}
