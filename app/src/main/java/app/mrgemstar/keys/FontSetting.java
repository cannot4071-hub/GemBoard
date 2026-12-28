package app.mrgemstar.keys;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

/** The font choice, stored where it can be read before the first unlock. */
final class FontSetting {
    private FontSetting() {}

    private static SharedPreferences prefs(Context context) {
        if (Build.VERSION.SDK_INT >= 24) context = context.createDeviceProtectedStorageContext();
        return context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    static boolean useSujeta(Context context) {
        return prefs(context).getBoolean("sujeta", true);
    }

    static void setUseSujeta(Context context, boolean on) {
        prefs(context).edit().putBoolean("sujeta", on).apply();
    }
}
