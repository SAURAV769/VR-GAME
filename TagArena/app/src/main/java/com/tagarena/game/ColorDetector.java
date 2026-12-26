package com.tagarena.game;

import android.graphics.Color;

/** Camera ke beech wale pixels se pata lagata hai ki nishane par kaunsa rang hai. */
public final class ColorDetector {

    private static final float MAX_DIFF = 18f;    // degree
    private static final float MIN_SHARE = 0.15f; // 15% pixels kaafi

    private ColorDetector() {}

    /** Nishane par jo rang hai uska index, warna -1. active = jo rang khel me hain. */
    public static int detect(int[] pixels, float[] hues, boolean[] active) {
        if (pixels.length == 0) return -1;
        int[] votes = new int[hues.length];
        float[] hsv = new float[3];

        for (int pixel : pixels) {
            Color.colorToHSV(pixel, hsv);
            if (!isColorful(hsv)) continue;

            int nearest = -1;
            float best = MAX_DIFF;
            for (int i = 0; i < hues.length; i++) {
                if (!active[i]) continue;
                float diff = distance(hsv[0], hues[i]);
                if (diff <= best) {
                    best = diff;
                    nearest = i;
                }
            }
            if (nearest >= 0) votes[nearest]++;
        }

        int winner = -1;
        int most = (int) Math.ceil(pixels.length * MIN_SHARE) - 1;
        for (int i = 0; i < votes.length; i++) {
            if (votes[i] > most) {
                most = votes[i];
                winner = i;
            }
        }
        return winner;
    }

    /** Color scan: saamne wale rang ka average hue, rang saaf na ho to -1. */
    public static float scanHue(int[] pixels) {
        double x = 0;
        double y = 0;
        int count = 0;
        float[] hsv = new float[3];

        for (int pixel : pixels) {
            Color.colorToHSV(pixel, hsv);
            if (!isColorful(hsv)) continue;
            double angle = Math.toRadians(hsv[0]);
            x += Math.cos(angle);
            y += Math.sin(angle);
            count++;
        }
        if (count == 0 || count < pixels.length / 2) return -1;
        if (Math.hypot(x, y) / count < 0.9) return -1; // kai rang mile hue hain
        float hue = (float) Math.toDegrees(Math.atan2(y, x));
        return (hue + 360f) % 360f;
    }

    private static boolean isColorful(float[] hsv) {
        return hsv[1] >= 0.5f && hsv[2] >= 0.18f;
    }

    private static float distance(float a, float b) {
        float d = Math.abs(a - b) % 360f;
        return Math.min(d, 360f - d);
    }
}