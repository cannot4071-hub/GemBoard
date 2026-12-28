package app.mrgemstar.keys;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;

public class SetupActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        root.setBackground(new GlossDrawable());

        Button enable = new Button(this);
        enable.setText("1. Turn on GemBoard");
        enable.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        root.addView(enable);

        Button choose = new Button(this);
        choose.setText("2. Make it your keyboard");
        choose.setOnClickListener(v ->
                ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker());
        root.addView(choose);

        EditText test = new EditText(this);
        test.setHint("Type here to try it");
        root.addView(test);

        Switch font = new Switch(this);
        font.setText("Use Sujeta font");
        font.setChecked(FontSetting.useSujeta(this));
        font.setOnCheckedChangeListener((v, on) -> {
            FontSetting.setUseSujeta(this, on);
            // Redraws an open keyboard straight away.
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).restartInput(test);
        });
        root.addView(font);
        setContentView(root);
    }
}
