package com.example.colorwash;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * The user's own overlay tile. Whatever picture they choose is cut to a centred square, shrunk to
 * SIZE x SIZE and kept as a black-on-white PNG (black = pattern, white = see-through). A picture with
 * real transparency is read by its transparency instead, so a logo with a see-through background works.
 */
final class CustomTile {
    private CustomTile() {}

    static final int SIZE = 256;
    private static final int MAX_PICTURE_BYTES = 40_000_000;

    static File file(Context c) {
        return new File(c.getFilesDir(), "custom_tile.png");
    }

    static boolean exists(Context c) {
        return file(c).isFile();
    }

    /** The saved black-on-white tile, or null if there is none. */
    static Bitmap loadGrey(Context c) {
        if (!exists(c)) {
            return null;
        }
        Bitmap b = BitmapFactory.decodeFile(file(c).getPath());
        if (b == null) {
            return null;
        }
        if (b.getWidth() != SIZE || b.getHeight() != SIZE) {
            b = Bitmap.createScaledBitmap(b, SIZE, SIZE, true);
        }
        return b;
    }

    /** The tile in the form the shader wants: the alpha channel holds the amount of pattern (0..255). */
    static Bitmap loadInk(Context c) {
        Bitmap grey = loadGrey(c);
        if (grey == null) {
            return null;
        }
        int[] px = new int[SIZE * SIZE];
        grey.getPixels(px, 0, SIZE, 0, 0, SIZE, SIZE);
        for (int i = 0; i < px.length; i++) {
            int ink = 255 - Color.green(px[i]);
            px[i] = Color.argb(ink, 255, 255, 255);
        }
        Bitmap out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        out.setPixels(px, 0, SIZE, 0, 0, SIZE, SIZE);
        return out;
    }

    /** Reads the picture the user chose, makes the tile, saves it and tells the wallpaper. */
    static void importPicture(Context c, Uri uri, SharedPreferences sp) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IOException("could not open the picture");
            }
            BitmapFactory.decodeStream(in, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw new IOException("that file is not a picture this phone can read");
        }
        int sample = 1;
        int shortSide = Math.min(bounds.outWidth, bounds.outHeight);
        while (shortSide / (sample * 2) >= SIZE) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap src;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IOException("could not open the picture");
            }
            src = BitmapFactory.decodeStream(in, null, opts);
        }
        if (src == null) {
            throw new IOException("that file is not a picture this phone can read");
        }
        save(c, makeTile(src), sp);
    }

    /** Cuts the middle square, scales it to SIZE and turns it into the black-on-white tile. */
    static Bitmap makeTile(Bitmap src) {
        int side = Math.min(src.getWidth(), src.getHeight());
        Bitmap square = Bitmap.createBitmap(src, (src.getWidth() - side) / 2, (src.getHeight() - side) / 2, side, side);
        Bitmap scaled = Bitmap.createScaledBitmap(square, SIZE, SIZE, true);
        int[] px = new int[SIZE * SIZE];
        scaled.getPixels(px, 0, SIZE, 0, 0, SIZE, SIZE);
        int see = 0;
        for (int p : px) {
            if (Color.alpha(p) < 250) {
                see++;
            }
        }
        boolean byAlpha = see > px.length / 100;   // a real transparent background
        for (int i = 0; i < px.length; i++) {
            int p = px[i];
            float ink;
            if (byAlpha) {
                ink = Color.alpha(p) / 255f;
            } else {
                float lum = (0.299f * Color.red(p) + 0.587f * Color.green(p) + 0.114f * Color.blue(p)) / 255f;
                ink = 1f - lum;
            }
            int g = 255 - Math.round(Math.max(0f, Math.min(1f, ink)) * 255f);
            px[i] = Color.rgb(g, g, g);
        }
        Bitmap out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        out.setPixels(px, 0, SIZE, 0, 0, SIZE, SIZE);
        return out;
    }

    private static void save(Context c, Bitmap grey, SharedPreferences sp) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file(c))) {
            if (!grey.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                throw new IOException("could not save the tile");
            }
        }
        sp.edit().putLong(Prefs.KEY_CUSTOM_VER, System.currentTimeMillis()).apply();
    }

    static void remove(Context c, SharedPreferences sp) {
        //noinspection ResultOfMethodCallIgnored
        file(c).delete();
        sp.edit().putLong(Prefs.KEY_CUSTOM_VER, System.currentTimeMillis()).apply();
    }

    // ---- For the backup file -----------------------------------------------------------------

    /** The saved tile as base64 text, or null if there is none. */
    static String toBase64(Context c) {
        Bitmap grey = loadGrey(c);
        if (grey == null) {
            return null;
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        grey.compress(Bitmap.CompressFormat.PNG, 100, bytes);
        return Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP);
    }

    /** Restores a tile saved by {@link #toBase64}. Returns false (changing nothing) if it is unreadable. */
    static boolean fromBase64(Context c, SharedPreferences.Editor e, String text) {
        try {
            byte[] data = Base64.decode(text, Base64.DEFAULT);
            if (data.length > MAX_PICTURE_BYTES) {
                return false;
            }
            Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length);
            if (b == null) {
                return false;
            }
            Bitmap grey = makeTile(b);
            try (FileOutputStream out = new FileOutputStream(file(c))) {
                grey.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            e.putLong(Prefs.KEY_CUSTOM_VER, System.currentTimeMillis());
            return true;
        } catch (IllegalArgumentException | IOException bad) {
            return false;
        }
    }
}
