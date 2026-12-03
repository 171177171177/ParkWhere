package com.lcs.parkwhere;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Last-chance crash recorder.
 *
 * A phone-only failure I cannot reproduce is worth more than a guess: this writes the
 * stack to the app's private directory and surfaces it on the next launch, so the user
 * can read (or screenshot) the real cause instead of just seeing the app vanish.
 */
public final class CrashLog {

    private static final String TAG = "ParkWhere";
    private static final String FILE = "last_crash.txt";
    /** Every Activity onCreate calls install(); without this the handler chains forever. */
    private static boolean installed;

    private CrashLog() {
    }

    public static File file(Context c) {
        return new File(c.getFilesDir(), FILE);
    }

    /** Installs the handler. Safe to call from every Activity's onCreate. */
    public static synchronized void install(final Context c) {
        if (installed) {
            return;
        }
        installed = true;
        final Context app = c.getApplicationContext();
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread t, Throwable e) {
                try {
                    write(app, t.getName(), e);
                } catch (Throwable ignored) {
                }
                if (prev != null) {
                    prev.uncaughtException(t, e);
                }
            }
        });
    }

    public static void write(Context c, String where, Throwable e) {
        try {
            StringWriter sw = new StringWriter();
            sw.write("time: " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                    .format(new Date()) + "\n");
            sw.write("thread: " + where + "\n");
            PrintWriter pw = new PrintWriter(sw);
            e.printStackTrace(pw);
            pw.flush();

            String text = sw.toString();
            Log.e(TAG, text);
            FileOutputStream out = new FileOutputStream(file(c), false);
            try {
                out.write(text.getBytes("UTF-8"));
            } finally {
                out.close();
            }
        } catch (Throwable ignored) {
        }
    }

    /** Reads and clears the record, or null when the last run was clean. */
    public static String take(Context c) {
        File f = file(c);
        if (!f.exists() || f.length() == 0) {
            return null;
        }
        try {
            byte[] buf = new byte[(int) f.length()];
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try {
                int off = 0;
                while (off < buf.length) {
                    int n = in.read(buf, off, buf.length - off);
                    if (n <= 0) {
                        break;
                    }
                    off += n;
                }
            } finally {
                in.close();
            }
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            return new String(buf, "UTF-8");
        } catch (Throwable e) {
            return null;
        }
    }
}
