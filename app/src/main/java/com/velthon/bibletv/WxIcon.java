package com.velthon.bibletv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

import java.util.HashMap;

/**
 * VELTHON's own weather icons, drawn in code: a soft white cloud with a cool shade underneath, a gold sun,
 * a cream moon, blue rain, white snow, a gold bolt, fog as long soft bars. One look for every size.
 */
final class WxIcon {
    private WxIcon() { }

    private static final int GOLD = 0xFFF2B640, GOLD_DEEP = 0xFFE39A2A, MOON = 0xFFF4EBD2, RAIN = 0xFF7CC4F2;
    private static final HashMap<String, Bitmap> cache = new HashMap<>();

    /** The icon for one of Info.icon()'s names, as a square picture of the given size (cached). */
    static Bitmap get(String name, int px) {
        String key = name + "@" + px;
        Bitmap b = cache.get(key);
        if (b != null) return b;
        b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(px / 100f, px / 100f);
        draw(c, name);
        cache.put(key, b);
        return b;
    }

    /** Draws in a 100 × 100 box. */
    private static void draw(Canvas c, String n) {
        boolean night = n.contains("night");
        boolean partly = n.startsWith("partly"), clear = n.startsWith("clear");
        boolean rain = n.contains("rain") || n.equals("drizzle") || n.equals("sleet");
        boolean snow = n.contains("snow") || n.equals("sleet");
        boolean storm = n.startsWith("thunder"), fog = n.startsWith("fog");
        boolean two = n.equals("overcast") || n.equals("cloudy");
        if (clear) { if (night) moon(c, 50, 50, 30); else sun(c, 50, 50, 22); return; }
        float cy = rain || snow || storm ? 40 : fog ? 42 : 52;
        if (partly || fog || storm) { if (night) moon(c, 64, cy - 16, 18); else sun(c, 64, cy - 16, 14); }
        if (two) cloud(c, 60, cy - 12, .62f, 0xFFB9C3D1, 0xFF8E9AAC);
        cloud(c, 46, cy, 1f, 0xFFFFFFFF, 0xFFC9D3E2);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (storm) {
            Path bolt = new Path();
            bolt.moveTo(50, 58); bolt.lineTo(38, 80); bolt.lineTo(48, 80); bolt.lineTo(42, 98); bolt.lineTo(62, 72); bolt.lineTo(51, 72); bolt.lineTo(58, 58); bolt.close();
            p.setColor(GOLD); c.drawPath(bolt, p);
        }
        if (rain && !storm) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(5.5f); p.setColor(RAIN);
            int k = snow ? 2 : 3;
            for (int i = 0; i < k; i++) { float x = 32 + i * 16 + (snow ? 0 : 0); c.drawLine(x + 4, 64, x - 2, 80, p); }
        }
        if (storm) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(5); p.setColor(RAIN);
            c.drawLine(30, 64, 26, 76, p); c.drawLine(70, 64, 66, 76, p);
        }
        if (snow) {
            float[][] at = rain ? new float[][] {{66, 74}} : new float[][] {{32, 72}, {50, 84}, {68, 72}};
            for (float[] a : at) flake(c, a[0], a[1], 8);
        }
        if (fog) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(6); p.setColor(0xE6DDE4EE);
            c.drawLine(22, 70, 78, 70, p); c.drawLine(30, 82, 86, 82, p); c.drawLine(16, 94, 62, 94, p);
        }
    }

    private static void sun(Canvas c, float x, float y, float r) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(r * .26f); p.setColor(GOLD);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            c.drawLine(x + (float) Math.cos(a) * r * 1.45f, y + (float) Math.sin(a) * r * 1.45f,
                    x + (float) Math.cos(a) * r * 1.85f, y + (float) Math.sin(a) * r * 1.85f, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(x, y - r, x, y + r, 0xFFFFD36A, GOLD_DEEP, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
    }

    private static void moon(Canvas c, float x, float y, float r) {
        Path m = new Path(), cut = new Path();
        m.addCircle(x, y, r, Path.Direction.CW);
        cut.addCircle(x + r * .55f, y - r * .4f, r * .85f, Path.Direction.CW);
        m.op(cut, Path.Op.DIFFERENCE);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(x - r, y - r, x + r, y + r, 0xFFFFF8E4, MOON, Shader.TileMode.CLAMP));
        c.drawPath(m, p);
    }

    /** A cloud centred at (x, y), 1 = 64 units wide. */
    private static void cloud(Canvas c, float x, float y, float s, int top, int bottom) {
        Path p = new Path(), q = new Path();
        p.addCircle(x - 14 * s, y + 2 * s, 14 * s, Path.Direction.CW);
        q.addCircle(x + 2 * s, y - 8 * s, 19 * s, Path.Direction.CW); p.op(q, Path.Op.UNION);
        q.reset(); q.addCircle(x + 18 * s, y + 4 * s, 13 * s, Path.Direction.CW); p.op(q, Path.Op.UNION);
        q.reset(); q.addRoundRect(new RectF(x - 28 * s, y + 2 * s, x + 31 * s, y + 17 * s), 8 * s, 8 * s, Path.Direction.CW); p.op(q, Path.Op.UNION);
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        f.setShader(new LinearGradient(0, y - 27 * s, 0, y + 17 * s, top, bottom, Shader.TileMode.CLAMP));
        c.drawPath(p, f);
    }

    private static void flake(Canvas c, float x, float y, float r) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(3.2f); p.setColor(0xFFFFFFFF);
        for (int i = 0; i < 3; i++) {
            double a = i * Math.PI / 3;
            float dx = (float) Math.cos(a) * r, dy = (float) Math.sin(a) * r;
            c.drawLine(x - dx, y - dy, x + dx, y + dy, p);
        }
    }
}
