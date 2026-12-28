package app.mrgemstar.keys;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.LinearLayout;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

public class KeyboardService extends InputMethodService {
    private final char[] digits = "1234567890".toCharArray();
    private final char[] letters = "qwertyuiopasdfghjklzxcvbnm".toCharArray();
    private final Button[] digitKeys = new Button[10];
    private final Button[] letterKeys = new Button[26];
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Button> allKeys = new ArrayList<>();
    private Typeface sujeta;
    private Button capsKey;
    /** Lets the instrumented test find where the keys are on screen. */
    static WeakReference<View> currentView = new WeakReference<>(null);
    private boolean caps;
    private long shuffledAt;

    private final Runnable repeatDelete = new Runnable() {
        @Override public void run() {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
            handler.postDelayed(this, 60);
        }
    };

    @Override public View onCreateInputView() {
        // Block screenshots and screen recording of the keyboard window.
        Window window = getWindow().getWindow();
        if (window != null) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(new GlossDrawable());
        allKeys.clear();
        // Hide key labels from accessibility services.
        root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(0, 0, 0, insets.getSystemWindowInsetBottom());
            return insets;
        });

        LinearLayout row = row(root);
        for (int i = 0; i < 10; i++) digitKeys[i] = charKey(row, i, true);

        int next = 0;
        row = row(root);
        for (int i = 0; i < 10; i++) letterKeys[next] = charKey(row, next++, false);
        row = row(root);
        for (int i = 0; i < 9; i++) letterKeys[next] = charKey(row, next++, false);

        row = row(root);
        capsKey = key(row, "Caps", 1.6f);
        onDown(capsKey, () -> { caps = !caps; draw(); });
        for (int i = 0; i < 7; i++) letterKeys[next] = charKey(row, next++, false);
        Button backspace = key(row, "\u232B", 1.6f);
        setUpBackspace(backspace);

        row = row(root);
        onDown(key(row, "Space", 4f), () -> commit(" "));
        onDown(key(row, "Enter", 1.3f), () -> sendKeyChar('\n'));

        allKeys.remove(backspace); // Sujeta has no backspace symbol
        digitKeys[0].setTag("digit0");
        letterKeys[0].setTag("letter0");
        currentView = new WeakReference<>(root);

        applyFont();
        reshuffleAll();
        return root;
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (!restarting) caps = false;
        applyFont();
        reshuffleAll();
    }

    @Override public void onFinishInputView(boolean finishing) {
        handler.removeCallbacks(repeatDelete);
        for (Button b : allKeys) b.setPressed(false);
        super.onFinishInputView(finishing);
    }

    @Override public boolean onEvaluateFullscreenMode() { return false; }

    private void applyFont() {
        Typeface face = Typeface.DEFAULT;
        if (FontSetting.useSujeta(this)) {
            if (sujeta == null) sujeta = Typeface.createFromAsset(getAssets(), "sujet___.ttf");
            face = sujeta;
        }
        for (Button b : allKeys) b.setTypeface(face);
    }

    private void reshuffleAll() {
        Shuffler.shuffle(digits);
        Shuffler.shuffle(letters);
        draw();
    }

    private void draw() {
        if (capsKey == null) return;
        for (int i = 0; i < 10; i++) digitKeys[i].setText(String.valueOf(digits[i]));
        for (int i = 0; i < 26; i++) {
            char c = caps ? Character.toUpperCase(letters[i]) : letters[i];
            letterKeys[i].setText(String.valueOf(c));
        }
        capsKey.setText(caps ? "CAPS" : "Caps");
        shuffledAt = SystemClock.uptimeMillis();
    }

    private void commit(String text) {
        if (getCurrentInputConnection() != null) {
            getCurrentInputConnection().commitText(text, 1);
        }
    }

    private LinearLayout row(LinearLayout root) {
        LinearLayout row = new LinearLayout(this);
        root.addView(row, new LinearLayout.LayoutParams(-1, dp(44)));
        return row;
    }

    private Button charKey(LinearLayout row, int index, boolean digit) {
        Button b = key(row, "", 1f);
        b.setOnTouchListener((v, e) -> {
            glow(v, e);
            // Drop touches made before the current layout appeared.
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN && e.getEventTime() >= shuffledAt) {
                commit(((Button) v).getText().toString());
                Shuffler.shuffle(digit ? digits : letters);
                draw();
            }
            return true;
        });
        return b;
    }

    private void onDown(Button b, Runnable action) {
        b.setOnTouchListener((v, e) -> {
            glow(v, e);
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) action.run();
            return true;
        });
    }

    private void setUpBackspace(Button b) {
        b.setOnTouchListener((v, e) -> {
            glow(v, e);
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
                handler.postDelayed(repeatDelete, 400);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                handler.removeCallbacks(repeatDelete);
            }
            return true;
        });
    }

    private static void glow(View v, MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) v.setPressed(true);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) v.setPressed(false);
    }

    private static GradientDrawable square(int top, int bottom) {
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {top, bottom});
    }

    /** A solid square key that glows yellow while held, like old Android. */
    private Button key(LinearLayout row, String label, float weight) {
        Button b = new Button(this);
        StateListDrawable face = new StateListDrawable();
        face.addState(new int[] {android.R.attr.state_pressed},
                square(Color.rgb(255, 236, 90), Color.rgb(255, 176, 0)));
        face.addState(new int[0], square(Color.rgb(250, 250, 250), Color.rgb(170, 170, 170)));
        b.setBackground(face);
        b.setStateListAnimator(null); // no Material shadow
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.BLACK);
        b.setTextSize(label.length() > 1 ? 14 : 20);
        b.setPadding(0, 0, 0, 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setSoundEffectsEnabled(false);
        b.setHapticFeedbackEnabled(false);
        b.setFilterTouchesWhenObscured(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, weight);
        params.setMargins(dp(2), dp(3), dp(2), dp(3));
        row.addView(b, params);
        allKeys.add(b);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
