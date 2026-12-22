package com.liskovsoft.smartyoutubetv2.tv.util;

import android.graphics.Bitmap;
import android.graphics.Color;
import androidx.annotation.NonNull;
import com.bumptech.glide.load.engine.bitmap_recycle.BitmapPool;
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation;

import java.nio.charset.Charset;
import java.security.MessageDigest;

/**
 * Videoke fork: crops letterbox bars baked into a thumbnail (black rows at top and bottom),
 * so letterboxed videos don't show dark strips on the card.
 */
public class TrimBlackBars extends BitmapTransformation {
    private static final String ID = "com.liskovsoft.smartyoutubetv2.tv.util.TrimBlackBars";
    private static final byte[] ID_BYTES = ID.getBytes(Charset.forName("UTF-8"));
    private static final int MAX_DARK = 30; // brightest channel allowed in a "black" pixel

    @Override
    protected Bitmap transform(@NonNull BitmapPool pool, @NonNull Bitmap src, int outWidth, int outHeight) {
        int w = src.getWidth();
        int h = src.getHeight();
        int maxBar = h / 4; // never crop more than a quarter from each side
        int top = 0;
        while (top < maxBar && isBlackRow(src, top, w)) {
            top++;
        }
        int bottom = 0;
        while (bottom < maxBar && isBlackRow(src, h - 1 - bottom, w)) {
            bottom++;
        }
        // Real letterbox bars come in pairs; a dark image edge on one side only is left alone
        int bar = Math.min(top, bottom);
        if (bar < h / 50) {
            return src;
        }
        return Bitmap.createBitmap(src, 0, bar, w, h - bar * 2);
    }

    private static boolean isBlackRow(Bitmap bitmap, int y, int width) {
        for (int x = 0; x < width; x += 4) {
            int c = bitmap.getPixel(x, y);
            if (Color.red(c) > MAX_DARK || Color.green(c) > MAX_DARK || Color.blue(c) > MAX_DARK) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof TrimBlackBars;
    }

    @Override
    public int hashCode() {
        return ID.hashCode();
    }

    @Override
    public void updateDiskCacheKey(@NonNull MessageDigest messageDigest) {
        messageDigest.update(ID_BYTES);
    }
}
