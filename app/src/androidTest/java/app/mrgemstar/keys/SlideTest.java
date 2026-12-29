package app.mrgemstar.keys;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;

/** Slide to correct, driven through the C core. */
public class SlideTest {
    private static final long AFTER = Long.MAX_VALUE, BEFORE = 0; // touch times

    private static void sliding(Runnable test) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            Native.layout(1000, 700, 2.5f);
            Native.arrows(false);
            Native.stretch(1);
            Native.retro(false);
            Native.steady(false);
            Native.start(Native.ABC);
            Native.slide(true);
            try {
                test.run();
            } finally {
                Native.slide(false);
            }
        });
    }

    /* Letter n of the layout sits in slot 10 + n. */
    private static int[] at(int n) { return Native.centre(10 + n); }

    private static int down(int pointer, int n, long time) {
        return Native.down(pointer, at(n)[0], at(n)[1], time);
    }

    private static void move(int pointer, int n) {
        Native.move(pointer, at(n)[0], at(n)[1]);
    }

    @Test public void typesWhereTheFingerLiftsThenReshuffles() {
        sliding(() -> {
            String seen = Native.letters();
            assertEquals("nothing on touch", 0, down(0, 0, AFTER));
            move(0, 15);
            assertEquals("layout holds while sliding", seen, Native.letters());
            assertEquals(seen.charAt(15), Native.up(0));
            assertTrue("reshuffled", !seen.equals(Native.letters()));
        });
    }

    @Test public void liftingOnSpaceTypesNothing() {
        sliding(() -> {
            String seen = Native.letters();
            down(0, 3, AFTER);
            assertEquals("that is Space", ' ', Native.down(1, 470, 585, AFTER));
            Native.up(1);
            Native.move(0, 470, 585); // bottom row, middle
            assertEquals(0, Native.up(0));
            assertEquals(seen, Native.letters());
        });
    }

    @Test public void secondFingerNeverDelaysTheShuffle() {
        sliding(() -> {
            String first = Native.letters();
            down(0, 2, AFTER);
            assertEquals("first is typed", first.charAt(2), Native.flush());
            String second = Native.letters();
            assertTrue("reshuffled at once", !first.equals(second));
            down(1, 5, BEFORE);
            assertEquals("first finger is spent", 0, Native.up(0));
            assertEquals("an unseen letter is never typed", 0, Native.up(1));
            assertEquals(second, Native.letters());
        });
    }

    @Test public void secondFingerCanSlideOnTheNewLayout() {
        sliding(() -> {
            down(0, 2, AFTER);
            Native.flush();
            String seen = Native.letters();
            down(1, 5, BEFORE);
            move(1, 7);
            assertEquals(seen.charAt(7), Native.up(1));
        });
    }

    @Test public void cancelTypesNothing() {
        sliding(() -> {
            String seen = Native.letters();
            down(0, 4, AFTER);
            Native.up(-1);
            assertEquals(0, Native.up(0));
            assertEquals(seen, Native.letters());
        });
    }

    @Test public void switchedOffTypesOnTouch() {
        sliding(() -> {
            Native.slide(false);
            String seen = Native.letters();
            assertEquals(seen.charAt(6), down(0, 6, AFTER));
            assertEquals(0, Native.up(0));
        });
    }

    @Test public void glowFollowsTheFinger() {
        sliding(() -> {
            down(0, 0, AFTER);
            move(0, 4);
            assertTrue("new key glows", yellow(at(4), true));
            assertTrue("old key does not", !yellow(at(0), true));
            assertTrue("no glow when off", !yellow(at(4), false));
            Native.up(-1);
        });
    }

    /* Samples above the letter, where only the key's face is drawn. */
    private static boolean yellow(int[] key, boolean glow) {
        Bitmap picture = Bitmap.createBitmap(1000, 700, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint();
        paint.setTextAlign(Paint.Align.CENTER);
        Native.draw(new Canvas(picture), paint, new Paint(paint), glow);
        int colour = picture.getPixel(key[0] - 30, key[1] - 35);
        return (colour & 0xff) < 130 && (colour >> 16 & 0xff) > 200;
    }
}
