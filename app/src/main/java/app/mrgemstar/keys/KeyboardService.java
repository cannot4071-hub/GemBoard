package app.mrgemstar.keys;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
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

public class KeyboardService extends InputMethodService {
    private final char[] digits = "1234567890".toCharArray();
    private final char[] letters = "qwertyuiopasdfghjklzxcvbnm".toCharArray();
    private final Button[] digitKeys = new Button[10];
    private final Button[] letterKeys = new Button[26];
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Button capsKey;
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
        root.setBackgroundColor(Color.rgb(34, 34, 34));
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
        setUpBackspace(key(row, "\u232B", 1.6f));

        row = row(root);
        onDown(key(row, "Space", 4f), () -> commit(" "));
        onDown(key(row, "Enter", 1.3f), () -> sendKeyChar('\n'));

        reshuffleAll();
        return root;
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (!restarting) caps = false;
        reshuffleAll();
    }

    @Override public void onFinishInputView(boolean finishing) {
        handler.removeCallbacks(repeatDelete);
        super.onFinishInputView(finishing);
    }

    @Override public boolean onEvaluateFullscreenMode() { return false; }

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
        root.addView(row, new LinearLayout.LayoutParams(-1, dp(50)));
        return row;
    }

    private Button charKey(LinearLayout row, int index, boolean digit) {
        Button b = key(row, "", 1f);
        b.setOnTouchListener((v, e) -> {
            // Drop touches made before the current layout appeared.
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN && e.getEventTime() >= shuffledAt) {
                commit(((Button) v).getText().toString());
                Shuffler.shuffle(digit ? digits : letters);
                draw();
            }
            return true; // consumed: no pressed highlight to give the key away
        });
        return b;
    }

    private void onDown(Button b, Runnable action) {
        b.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) action.run();
            return true;
        });
    }

    private void setUpBackspace(Button b) {
        b.setOnTouchListener((v, e) -> {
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

    /** A grey, bevelled, old-Android style button. */
    private Button key(LinearLayout row, String label, float weight) {
        Button b = new Button(this);
        GradientDrawable face = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {Color.rgb(250, 250, 250), Color.rgb(170, 170, 170)});
        face.setCornerRadius(dp(4));
        face.setStroke(dp(2), Color.rgb(85, 85, 85));
        b.setBackground(face);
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
        row.addView(b, new LinearLayout.LayoutParams(0, -1, weight));
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
