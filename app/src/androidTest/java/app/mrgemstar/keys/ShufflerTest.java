package app.mrgemstar.keys;

import android.util.Log;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** Exercises the real native shuffle on the device. */
public class ShufflerTest {
    private static final String LETTERS = "qwertyuiopasdfghjklzxcvbnm";
    private static final String DIGITS = "1234567890";

    /** Shuffles one array repeatedly, as the keyboard does. */
    private static List<char[]> sample(String alphabet, int count) {
        char[] keys = alphabet.toCharArray();
        List<char[]> layouts = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            Shuffler.shuffle(keys);
            layouts.add(keys.clone());
        }
        return layouts;
    }

    @Test public void letters() {
        List<char[]> layouts = sample(LETTERS, 20000);
        Randomness.checkPositions(LETTERS, layouts);
        Randomness.checkIndependence(layouts);
        Randomness.checkNoRepeats(layouts);
    }

    @Test public void digits() {
        List<char[]> layouts = sample(DIGITS, 20000);
        Randomness.checkPositions(DIGITS, layouts);
        Randomness.checkIndependence(layouts);
    }

    /** ci/run-tests.sh compares this between two processes. */
    @Test public void fingerprint() {
        StringBuilder out = new StringBuilder("layouts=");
        for (char[] layout : sample(LETTERS, 5)) out.append(layout).append(',');
        Log.i("GemFingerprint", out.toString());
    }
}
