package app.mrgemstar.keys;

import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Intent;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.FileInputStream;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

/**
 * Black box: taps the same spot on the real keyboard and reads what was typed.
 * This catches a keyboard that stops reshuffling even if Shuffler is fine.
 */
public class KeyboardTest {
    private static final String IME = "app.mrgemstar.keys/.KeyboardService";
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private UiAutomation ui;
    private Activity activity;
    private EditText field;

    @Before public void openKeyboard() throws Exception {
        ui = instrumentation.getUiAutomation();
        shell("settings put secure show_ime_with_hard_keyboard 1");
        shell("ime enable " + IME);
        shell("ime set " + IME);

        activity = instrumentation.startActivitySync(
                new Intent(instrumentation.getTargetContext(), SetupActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        field = findField(activity.getWindow().getDecorView());

        boolean shown = false;
        for (int attempt = 0; attempt < 60 && !shown; attempt++) {
            instrumentation.runOnMainSync(() -> {
                field.requestFocus();
                ((InputMethodManager) activity.getSystemService(Activity.INPUT_METHOD_SERVICE))
                        .showSoftInput(field, 0);
            });
            SystemClock.sleep(500);
            shown = keyCentre("digit0") != null;
        }
        assertTrue("keyboard never appeared", shown);
        SystemClock.sleep(1500); // let it finish sliding in
    }

    /** Screen position of a key, or null while the keyboard is not showing. */
    private int[] keyCentre(String tag) {
        int[][] result = new int[1][];
        instrumentation.runOnMainSync(() -> {
            View root = KeyboardService.currentView.get();
            if (root == null || !root.isShown()) return;
            View key = root.findViewWithTag(tag);
            if (key.getWidth() == 0 || key.getHeight() == 0) return;
            int[] at = new int[2];
            key.getLocationOnScreen(at);
            result[0] = new int[] {at[0] + key.getWidth() / 2, at[1] + key.getHeight() / 2};
        });
        return result[0];
    }

    @After public void close() {
        if (activity != null) activity.finish();
    }

    @Test public void digitKeyIsUnpredictable() {
        Randomness.checkTyped("1234567890", tapKey("digit0", 500));
    }

    @Test public void letterKeyKeepsChanging() {
        String typed = tapKey("letter0", 100);
        Set<Character> distinct = new HashSet<>();
        for (char c : typed.toCharArray()) distinct.add(c);
        assertTrue("PREDICTABLE: " + typed, distinct.size() >= 15);
    }

    /** Taps one key repeatedly and returns the text typed. */
    private String tapKey(String tag, int taps) {
        int[] at = keyCentre(tag);
        assertTrue("keyboard disappeared", at != null);
        float x = at[0];
        float y = at[1];
        for (int i = 1; i <= taps; i++) {
            long down = SystemClock.uptimeMillis();
            inject(down, MotionEvent.ACTION_DOWN, x, y);
            inject(down, MotionEvent.ACTION_UP, x, y);
            long deadline = down + 5000;
            while (text().length() < i) {
                assertTrue("tap " + i + " typed nothing", SystemClock.uptimeMillis() < deadline);
                SystemClock.sleep(5);
            }
        }
        return text();
    }

    private void inject(long down, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        ui.injectInputEvent(event, true);
        event.recycle();
    }

    private String text() {
        String[] value = new String[1];
        instrumentation.runOnMainSync(() -> value[0] = field.getText().toString());
        return value[0];
    }

    /** Runs a shell command and waits for it to finish. */
    private void shell(String command) throws Exception {
        ParcelFileDescriptor fd = ui.executeShellCommand(command);
        try (InputStream in = new FileInputStream(fd.getFileDescriptor())) {
            while (in.read() != -1) { /* drain */ }
        } finally {
            fd.close();
        }
    }

    private static EditText findField(View view) {
        if (view instanceof EditText) return (EditText) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                EditText found = findField(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }
}
