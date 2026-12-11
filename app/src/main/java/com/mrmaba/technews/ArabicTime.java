package com.mrmaba.technews;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Relative time written in Arabic regardless of the phone's language, because the
 * system helper follows the device locale and would print "4 hours ago".
 */
public final class ArabicTime {

    private ArabicTime() {
    }

    public static String relative(long publishedAt) {
        if (publishedAt <= 0) {
            return "";
        }
        long now = System.currentTimeMillis();
        long diff = now - publishedAt;
        if (diff < 0) {
            diff = 0;
        }
        long minutes = diff / 60000L;
        if (minutes < 1) {
            return "الآن";
        }
        if (minutes < 60) {
            return "قبل " + unit(minutes, "دقيقة", "دقيقتين", "دقائق");
        }
        long hours = minutes / 60;
        if (hours < 24) {
            return "قبل " + unit(hours, "ساعة", "ساعتين", "ساعات");
        }
        long days = hours / 24;
        if (days < 30) {
            return "قبل " + unit(days, "يوم", "يومين", "أيام");
        }
        SimpleDateFormat format = new SimpleDateFormat("d MMMM", new Locale("ar"));
        return format.format(new Date(publishedAt));
    }

    private static String unit(long value, String singular, String dual, String plural) {
        if (value == 1) {
            return singular;
        }
        if (value == 2) {
            return dual;
        }
        String number = digits(String.valueOf(value));
        if (value >= 3 && value <= 10) {
            return number + " " + plural;
        }
        return number + " " + singular;
    }

    /** Western digits to Arabic-Indic, which is what an Arabic reader expects here. */
    public static String digits(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= '0' && c <= '9') {
                out.append((char) ('\u0660' + (c - '0')));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
