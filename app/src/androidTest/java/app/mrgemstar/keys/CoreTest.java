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

    @Test public void lockedClipSurvivesWipe() {
        onMain(() -> {
            Native.clipFile(new java.io.File(InstrumentationRegistry.getInstrumentation()
                    .getTargetContext().getCacheDir(), "locked-test.bin").getPath());
            Native.layout(1000, 700, 2.5f);
            Native.start(Native.ABC);
            Native.clipClear();
            Native.clipAdd("keep me");
            tap(Native.PANEL - 6);
            tap(-200); // Lock
            Native.clipClear();
            assertTrue("locked clip kept", "keep me".equals(Native.clip(20)));
            tap(-33);  // Locked tab
            tap(-220); // Unlock
            assertTrue("back in recent", "keep me".equals(Native.clip(0)));
            Native.clipClear();
        });
    }

    @Test public void editKeysSendTheirOwnCodes() {
        onMain(() -> {
            Native.layout(1000, 700, 2.5f);
            Native.start(Native.ABC);
            tap(Native.PANEL - 4);
            for (int code : new int[] {Native.LEFT, Native.RIGHT, Native.UP, Native.DOWN,
                    Native.HOME, Native.END, Native.SELALL, Native.CUT, Native.COPY, Native.PASTE}) {
                assertTrue("wrong code " + code, tap(code) == code);
            }
        });
    }

    @Test public void arrowRowSitsOnTopAndKeepsEdit() {
        onMain(() -> {
            Native.layout(1000, 700, 2.5f);
            Native.arrows(false);
            Native.start(Native.ABC);
            int without = Native.centre(Native.PANEL - 4)[1];
            assertTrue("off by default", Native.centre(Native.LEFT) == null);
            Native.arrows(true);
            for (int code : new int[] {Native.LEFT, Native.UP, Native.DOWN, Native.RIGHT}) {
                assertTrue("wrong code " + code, tap(code) == code);
                assertTrue("above the toolbar",
                        Native.centre(code)[1] < Native.centre(Native.PANEL - 4)[1]);
            }
            assertTrue("toolbar moved down", Native.centre(Native.PANEL - 4)[1] > without);
            Native.arrows(false);
        });
    }

    @Test public void keyHeightStretchesRowsOnly() {
        onMain(() -> {
            Native.layout(1000, 1400, 2.5f);
            Native.arrows(false);
            Native.stretch(1);
            Native.start(Native.ABC);
            int[] normal = Native.centre(Native.DEL);
            Native.stretch(2);
            int[] tall = Native.centre(Native.DEL);
            assertTrue("same column", tall[0] == normal[0]);
            assertTrue("twice as far down", Math.abs(tall[1] - 2 * normal[1]) <= 8);
            Native.stretch(1);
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
