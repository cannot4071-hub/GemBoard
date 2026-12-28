package app.mrgemstar.keys;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

/** Switches, stored where they can be read before the first unlock. */
final class Prefs {
    static final String SUJETA = "sujeta", GLOW = "glow", CLIPBOARD = "clipboard";

    private Prefs() {}

    private static SharedPreferences prefs(Context context) {
        if (Build.VERSION.SDK_INT >= 24) context = context.createDeviceProtectedStorageContext();
        return context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    static boolean get(Context context, String name) {
        return prefs(context).getBoolean(name, true);
    }

    static void set(Context context, String name, boolean on) {
        prefs(context).edit().putBoolean(name, on).apply();
    }
}
