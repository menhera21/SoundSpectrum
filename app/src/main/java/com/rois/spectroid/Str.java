package com.rois.spectroid;

import android.content.SharedPreferences;

/** Lightweight UI language switch (中文 / English); see {@link EnStrings} for the translations. */
final class Str {
    private static boolean english = false;

    private Str() {}

    static boolean english() {
        return english;
    }

    static void setEnglish(boolean on) {
        english = on;
    }

    static void load(SharedPreferences prefs) {
        english = "en".equals(prefs.getString("lang", "zh"));
    }

    /** Returns the English text when English is selected, otherwise the Chinese original. */
    static String s(String zh) {
        return english ? EnStrings.get(zh) : zh;
    }
}
