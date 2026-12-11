package com.mrmaba.technews;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;

/** Records an uncaught crash so the next report has a stack trace, not a guess. */
public final class MrmabaCrash {

    private static final String FILE = "last_crash.txt";

    private MrmabaCrash() {
    }

    public static void install(final Context context) {
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                StringWriter writer = new StringWriter();
                error.printStackTrace(new PrintWriter(writer));
                String[] lines = writer.toString().split("\n");
                StringBuilder top = new StringBuilder();
                for (int i = 0; i < Math.min(6, lines.length); i++) {
                    top.append(lines[i]).append('\n');
                }
                FileOutputStream out = new FileOutputStream(new File(context.getFilesDir(), FILE));
                try {
                    out.write(top.toString().getBytes("UTF-8"));
                } finally {
                    out.close();
                }
                ThumbLog.add("CRASH " + error.getClass().getSimpleName() + ": " + lines[0]);
            } catch (Throwable ignored) {
                // nothing left to do while crashing
            }
            if (previous != null) {
                previous.uncaughtException(thread, error);
            }
        });
    }

    /** The last crash, if any, for the diagnostics screen. */
    public static String last(Context context) {
        try {
            File file = new File(context.getFilesDir(), FILE);
            if (!file.exists()) {
                return "";
            }
            java.io.FileInputStream in = new java.io.FileInputStream(file);
            try {
                byte[] data = new byte[(int) file.length()];
                int read = in.read(data);
                return new String(data, 0, Math.max(read, 0), "UTF-8");
            } finally {
                in.close();
            }
        } catch (Throwable ignored) {
            return "";
        }
    }
}
