package app.mrgemstar.keys;

import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.SystemClock;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;

import java.util.ArrayList;

/** The sign next to "Slide to correct" explains it. */
public class SlideInfoTest {
    @Test public void infoSignShowsTheExplanation() {
        Instrumentation run = InstrumentationRegistry.getInstrumentation();
        Activity screen = run.startActivitySync(
                new Intent(run.getTargetContext(), SetupActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            run.runOnMainSync(() -> {
                ArrayList<View> found = new ArrayList<>();
                screen.getWindow().getDecorView().findViewsWithText(found,
                        "About slide to correct", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
                assertTrue("one info sign", found.size() == 1);
                found.get(0).performClick();
            });
            assertTrue("first part", shown(run, "such as Space, and lift"));
            assertTrue("second part", shown(run, "glow follows your finger"));
        } finally {
            screen.finish();
        }
    }

    private static boolean shown(Instrumentation run, String words) {
        long deadline = SystemClock.uptimeMillis() + 10000;
        while (SystemClock.uptimeMillis() < deadline) {
            AccessibilityNodeInfo root = run.getUiAutomation().getRootInActiveWindow();
            if (root != null && !root.findAccessibilityNodeInfosByText(words).isEmpty()) return true;
            SystemClock.sleep(100);
        }
        return false;
    }
}
