package app.mrgemstar.keys;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

/** Settings, stored where they can be read before the first unlock. */
final class Prefs {
    static final String SUJETA = "sujeta", GLOW = "glow", CLIPBOARD = "clipboard",
            DOCK = "dock", QWERTY = "qwerty",
            SECURE = "secure", ARROWS = "arrows", SIZE = "key_height",
            RETRO = "retro", SLIDE = "slide",
            MEMORY = "memory";

    private Prefs() {}

    private static SharedPreferences prefs(Context context) {
        if (Build.VERSION.SDK_INT >= 24) context = context.createDeviceProtectedStorageContext();
        return context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    static boolean get(Context context, String name) {
        return prefs(context).getBoolean(name, true);
    }

    static boolean get(Context context, String name, boolean unset) {
        return prefs(context).getBoolean(name, unset);
    }

    static void set(Context context, String name, boolean on) {
        prefs(context).edit().putBoolean(name, on).apply();
    }

    /** Percent, 100 to 200. */
    static int keyHeight(Context context) {
        return prefs(context).getInt(SIZE, 100);
    }

    static void setKeyHeight(Context context, int percent) {
        prefs(context).edit().putInt(SIZE, percent).apply();
    }
}
