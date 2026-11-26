package com.colourwash;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/** Saves the details of a crash to a small text file so it can be shared from the More page. */
final class CrashLog {
    private static final String FILE = "last_crash.txt";
    private static boolean installed;

    private CrashLog() { }

    static synchronized void install(Context context) {
        if (installed) {
            return;
        }
        installed = true;
        final File file = new File(context.getApplicationContext().getFilesDir(), FILE);
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                StringWriter sw = new StringWriter();
                PrintWriter pw = new PrintWriter(sw);
                pw.println("Colour Wash crash " + new Date());
                pw.println("Thread: " + thread.getName());
                pw.println("Device: " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL
                        + ", Android " + android.os.Build.VERSION.RELEASE
                        + " (API " + android.os.Build.VERSION.SDK_INT + ")");
                error.printStackTrace(pw);
                pw.flush();
                try (FileOutputStream out = new FileOutputStream(file)) {
                    out.write(sw.toString().getBytes(StandardCharsets.UTF_8));
                }
            } catch (Throwable ignored) {
                // never let the recorder hide the real crash
            }
            if (previous != null) {
                previous.uncaughtException(thread, error);
            }
        });
    }

    /** The saved report, or null if there is none. */
    static String read(Context context) {
        File file = new File(context.getFilesDir(), FILE);
        if (!file.isFile()) {
            return null;
        }
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] data = new byte[(int) Math.min(file.length(), 20000)];
            int n = in.read(data);
            return n > 0 ? new String(data, 0, n, StandardCharsets.UTF_8) : null;
        } catch (Exception e) {
            return null;
        }
    }
}
