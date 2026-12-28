package app.mrgemstar.keys;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

public class SetupActivity extends Activity {
    private LinearLayout page;
    private EditText test;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);

        button("1. Turn on GemBoard",
                v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        button("2. Make it your keyboard", v -> input().showInputMethodPicker());

        test = new EditText(this);
        test.setHint("Type here to try it");
        page.addView(test);

        toggle("Use Sujeta font", Prefs.SUJETA);
        toggle("Keys glow when pressed", Prefs.GLOW);
        toggle("Clipboard history (RAM only, 1 hour)", Prefs.CLIPBOARD);
        button("Wipe clipboard history", v -> Native.clipClear());

        TextView promise = new TextView(this);
        promise.setText("No internet permission. No dictionary, no learning, no analytics. "
                + "Nothing you type is saved.");
        promise.setTextColor(Color.LTGRAY);
        page.addView(promise);

        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.setBackground(new GlossDrawable());
        scroll.addView(page);
        setContentView(scroll);
    }

    private InputMethodManager input() {
        return (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
    }

    private static GradientDrawable shade(int top, int bottom) {
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {top, bottom});
    }

    /** The same square grey button, glowing yellow, as on the keyboard. */
    private void button(String label, View.OnClickListener action) {
        Button b = new Button(this);
        StateListDrawable face = new StateListDrawable();
        face.addState(new int[] {android.R.attr.state_pressed}, shade(0xfffff27a, 0xffffa800));
        face.addState(new int[0], shade(0xfff0f0f0, 0xffb4b4b4));
        b.setBackground(face);
        b.setTextColor(Color.BLACK);
        b.setText(label);
        b.setOnClickListener(action);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(8, 8, 8, 8);
        page.addView(b, params);
    }

    private void toggle(String label, String name) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextColor(Color.WHITE);
        s.setChecked(Prefs.get(this, name));
        s.setOnCheckedChangeListener((v, on) -> {
            Prefs.set(this, name, on);
            input().restartInput(test); // applies to an open keyboard straight away
        });
        page.addView(s);
    }
}
