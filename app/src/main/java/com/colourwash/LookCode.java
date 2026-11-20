package com.colourwash;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * A "look code": the current look squeezed into a short piece of text that can be sent in any
 * message and pasted into the app on another phone. It holds the colours and every setting, but not
 * saved palettes or your own overlay image (those are too big).
 */
final class LookCode {
    private LookCode() {}

    static final String PREFIX = "CW1:";
    private static final int MAX_JSON_BYTES = 65_536;
    private static final Pattern CODE = Pattern.compile("CW1:[A-Za-z0-9_-]+");

    static String make(Context context, SharedPreferences sp) throws JSONException {
        JSONObject o = new JSONObject(SettingsIO.export(context, sp));
        o.remove("palettes");
        o.remove("customImagePng");
        o.remove("overlayName");
        o.remove("pictureResolution");   // about this phone, not the look
        o.remove("battery");   // that is about this phone, not the look
        byte[] raw = o.toString().getBytes(StandardCharsets.UTF_8);
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION, true);
        deflater.setInput(raw);
        deflater.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[512];
        while (!deflater.finished()) {
            out.write(buf, 0, deflater.deflate(buf));
        }
        deflater.end();
        return PREFIX + Base64.encodeToString(out.toByteArray(), Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
    }

    /** Finds a look code anywhere in the text (so a whole pasted message works) and returns its settings JSON. */
    static String decode(String text) throws JSONException {
        Matcher m = CODE.matcher(text == null ? "" : text);
        if (!m.find()) {
            throw new JSONException("That does not contain a Colour Wash look code (it starts with CW1:).");
        }
        String body = m.group().substring(PREFIX.length());
        try {
            byte[] packed = Base64.decode(body, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
            Inflater inflater = new Inflater(true);
            inflater.setInput(packed);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            while (!inflater.finished()) {
                int n = inflater.inflate(buf);
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                    break;
                }
                out.write(buf, 0, n);
                if (out.size() > MAX_JSON_BYTES) {
                    throw new JSONException("That look code is too large.");
                }
            }
            inflater.end();
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException | DataFormatException e) {
            throw new JSONException("That look code is damaged. Check that all of it was copied.");
        }
    }
}
