package app.mrgemstar.keys;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Debug;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * The memory (PSS) of the keyboard's process. App Drawer shows it if installed; if not,
 * GemBoard draws its own small readout in the top-left corner. Main thread only.
 */
final class DramCounter {
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static TextView view;                  /* null unless we are drawing it ourselves */
    private static Runnable measure;

    private DramCounter() {}

    static int kb() {
        Debug.MemoryInfo info = new Debug.MemoryInfo();
        Debug.getMemoryInfo(info);
        return info.getTotalPss();
    }

    static boolean appDrawerInstalled(Context c) {
        try {
            c.getPackageManager().getPackageInfo(LayoutProvider.APP_DRAWER, 0);
            return true;
        } catch (PackageManager.NameNotFoundException gone) {
            return false;
        }
    }

    static boolean canDraw(Context c) {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c);
    }

    /** Matches what is on screen to the setting. "changed" means the switch was just moved. */
    static void apply(Context context, boolean changed) {
        Context c = context.getApplicationContext();
        boolean on = Prefs.get(c, Prefs.MEMORY, false);
        if (appDrawerInstalled(c)) {
            remove();
            if (on || changed) tellAppDrawer(c, on, changed);
        } else if (on && canDraw(c)) {
            add(c);
        } else {
            remove();
        }
    }

    /* Off the main thread: it may have to start App Drawer first. */
    private static void tellAppDrawer(Context c, boolean on, boolean changed) {
        new Thread(() -> {
            boolean draws = false;
            try {
                Bundle answer = c.getContentResolver().call(
                        Uri.parse("content://app.mrgemstar.appdrawer.counter"),
                        "keyboard", on ? "on" : "off", null);
                draws = answer != null && answer.getBoolean("draws");
            } catch (RuntimeException tooOld) {
                /* an App Drawer without the counter door */
            }
            if (on && changed && !draws) {
                UI.post(() -> Toast.makeText(c, "Update App Drawer, and let it display over "
                        + "other apps, to see the counter", Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private static void add(Context c) {
        if (view != null) return;
        WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        TextView text = new TextView(c);
        text.setTypeface(Typeface.createFromAsset(c.getAssets(), "repetition/repet___.ttf"));
        text.setTextSize(11);
        text.setTextColor(0xffffffff);
        int side = (int) (3 * c.getResources().getDisplayMetrics().density);
        text.setPadding(side, 0, side, 0);
        @SuppressWarnings("deprecation")
        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        /* never takes focus or touches */
        WindowManager.LayoutParams at = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
        at.gravity = Gravity.LEFT | Gravity.TOP;
        /* Android 12+ drops touches under an overlay more opaque than 0.8 */
        at.alpha = Build.VERSION.SDK_INT >= 31 ? 0.8f : 1f;
        text.setBackgroundColor((int) (0.5f / at.alpha * 255) << 24);
        try {
            wm.addView(text, at);
        } catch (RuntimeException refused) {
            return;
        }
        view = text;
        measure = new Runnable() {
            @Override public void run() {
                PowerManager power = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
                if (power.isInteractive()) {
                    view.setText(String.format(Locale.US, "%.1f MB", kb() / 1024f));
                }
                UI.postDelayed(this, 1000);
            }
        };
        measure.run();
    }

    static void remove() {
        if (view == null) return;
        UI.removeCallbacks(measure);
        ((WindowManager) view.getContext().getSystemService(Context.WINDOW_SERVICE))
                .removeView(view);
        view = null;
        measure = null;
    }
}
