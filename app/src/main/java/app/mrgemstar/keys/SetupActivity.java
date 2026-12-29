package app.mrgemstar.keys;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

/** setup.c builds the screen; this only reacts to taps and sliders. */
public class SetupActivity extends Activity
        implements View.OnClickListener, SeekBar.OnSeekBarChangeListener {
    /* Keep in step with setup.c. */
    private static final int ENABLE = 1, CHOOSE = 2, SUJETA = 3, GLOW = 4, CLIPBOARD = 5, WIPE = 6,
            DOCK = 7, INFO = 8, SECURE = 9, ARROWS = 10,
            SIZE = 11, RETRO = 12, SLIDE = 13, SLIDE_INFO = 14, MEMORY = 15, LOCK = 100;
    private static final String[] SWITCHES = {null, null, null,
            Prefs.SUJETA, Prefs.GLOW, Prefs.CLIPBOARD, null, Prefs.DOCK,
            null, Prefs.SECURE, Prefs.ARROWS,
            null, Prefs.RETRO, Prefs.SLIDE,
            null, Prefs.MEMORY};

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        int on = 0, locked = 0;
        for (int id = 0; id < SWITCHES.length; id++) {
            if (SWITCHES[id] == null) continue;
            if (Prefs.get(this, SWITCHES[id], id != DOCK && id != ARROWS && id != RETRO && id != MEMORY)) on |= 1 << id;
            if (Prefs.get(this, "lock_" + id, false)) locked |= 1 << id;
        }
        if (Prefs.get(this, "lock_" + SIZE, false)) locked |= 1 << SIZE;
        setContentView(Native.setupScreen(this, on, locked, Prefs.keyHeight(this)));
    }

    @Override public void onClick(View v) {
        InputMethodManager input = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        int id = v.getId();
        if (id == ENABLE) {
            startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
        } else if (id == CHOOSE) {
            input.showInputMethodPicker();
        } else if (id == WIPE) {
            Native.clipClear();
        } else if (id == INFO) {
            explain("To use this feature, you need App Drawer (app.mrgemstar.appdrawer)");
        } else if (id == SLIDE_INFO) {
            explain("Slide onto a key that never shuffles, such as Space, and lift. "
                    + "Nothing is typed.\n\nThe yellow glow follows your finger. You won\u2019t see "
                    + "it in password fields or with key glow turned off, though sliding still works.");
        } else if (id >= LOCK) {
            String key = "lock_" + (id - LOCK);
            boolean locked = !Prefs.get(this, key, false);
            Prefs.set(this, key, locked);
            ((View) v.getTag()).setEnabled(!locked);
            ((LockLed) v).show(locked);
        }
    }

    /* Only without App Drawer: GemBoard then draws the counter itself. */
    private void askToDraw() {
        Uri us = Uri.parse("package:" + getPackageName());
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, us));
        } catch (ActivityNotFoundException missing) {
            Toast.makeText(this, "This phone cannot allow drawing over apps",
                    Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        DramCounter.apply(this, false); // picks up a permission just granted
    }

    private void explain(String message) {
        new AlertDialog.Builder(this, AlertDialog.THEME_TRADITIONAL)
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show();
    }

    @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
        boolean on = progress == 1;
        int id = bar.getId();
        if (id == SIZE) {
            int percent = 100 + progress * 10;
            ((TextView) bar.getTag()).setText(percent + "%");
            Prefs.setKeyHeight(this, percent);
        } else {
            ((TextView) bar.getTag()).setText(on ? "ON" : "OFF");
            Prefs.set(this, SWITCHES[id], on);
        }
        if (id == MEMORY) {
            if (on && !DramCounter.appDrawerInstalled(this) && !DramCounter.canDraw(this)) {
                askToDraw();
            }
            DramCounter.apply(this, true);
        } else if (id == DOCK) {
            if (!on) Prefs.set(this, Prefs.QWERTY, false); // next time starts shuffled
            KeyboardService.layoutChanged(getApplicationContext());
        } else {
            View field = getCurrentFocus();
            InputMethodManager input = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (field != null) input.restartInput(field); // applies to an open keyboard
        }
    }

    @Override public void onStartTrackingTouch(SeekBar bar) {}
    @Override public void onStopTrackingTouch(SeekBar bar) {}
}
