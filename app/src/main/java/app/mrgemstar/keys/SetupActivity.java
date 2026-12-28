package app.mrgemstar.keys;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.CheckBox;

/** setup.c builds the screen; this only reacts to taps. */
public class SetupActivity extends Activity implements View.OnClickListener {
    /* Keep in step with setup.c. */
    private static final int ENABLE = 1, CHOOSE = 2, SUJETA = 3, GLOW = 4, CLIPBOARD = 5, WIPE = 6;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(Native.setupScreen(this, Prefs.get(this, Prefs.SUJETA),
                Prefs.get(this, Prefs.GLOW), Prefs.get(this, Prefs.CLIPBOARD)));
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
        } else {
            String name = id == SUJETA ? Prefs.SUJETA : id == GLOW ? Prefs.GLOW : Prefs.CLIPBOARD;
            Prefs.set(this, name, ((CheckBox) v).isChecked());
            View field = getCurrentFocus();
            if (field != null) input.restartInput(field); // applies to an open keyboard
        }
    }
}
