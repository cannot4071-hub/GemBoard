package app.mrgemstar.keys;

import static org.junit.Assert.assertTrue;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;

/** Panels and clipboard history in the C core. */
public class CoreTest {
    private static int tap(int what) {
        int[] at = Native.centre(what);
        assertTrue("no key " + what, at != null);
        int code = Native.down(0, at[0], at[1], Long.MAX_VALUE);
        Native.up(0);
        return code;
    }

    private static void onMain(Runnable test) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(test);
    }

    @Test public void clipboardKeepsEightNewestWithoutDuplicates() {
        onMain(() -> {
            Native.clipClear();
            for (int i = 0; i < 10; i++) Native.clipAdd("clip" + i);
            Native.clipAdd("clip5");
            assertTrue("newest first", "clip5".equals(Native.clip(0)));
            assertTrue("then the rest", "clip9".equals(Native.clip(1)));
            assertTrue("eight kept", Native.clip(7) != null && Native.clip(8) == null);
            Native.clipClear();
            assertTrue("wiped", Native.clip(0) == null);
        });
    }

    @Test public void everyPanelOpens() {
        onMain(() -> {
            Native.layout(1000, 700, 2.5f);
            Native.start(Native.ABC);
            for (int panel = 0; panel <= 6; panel++) {
                if (panel == 2) continue; // reached from the symbols panel
                tap(Native.PANEL - panel);
            }
            tap(Native.PANEL); // the clipboard has no ?123 key
            tap(Native.PANEL - 1);
            tap(Native.PANEL - 2);
            tap(Native.PANEL);
            assertTrue("back on letters", Native.centre(10) != null);
        });
    }
}
