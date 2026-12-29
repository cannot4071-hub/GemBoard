package app.mrgemstar.keys;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** The C core (keyboard.c and setup.c). Main thread only. */
final class Native {
    static { System.loadLibrary("gemboard"); }
    private Native() {}

    static final int ABC = 0, NUM = 3, KEEP = -1;
    static final int DEL = -2, ENTER = -3, PANEL = -10, LEFT = -20, RIGHT = -21, UP = -22,
            DOWN = -23, HOME = -24, END = -25, SELALL = -27, CUT = -28, COPY = -29,
            PASTE = -30, CLIP0 = -100;

    static native void layout(int width, int height, float density);
    static native void start(int panel);
    static native int down(int pointer, float x, float y, long time);
    static native int up(int pointer);
    static native void move(int pointer, float x, float y);
    static native int flush();
    static native void slide(boolean on);
    static native boolean selecting();
    static native int[] centre(int what);
    static native String letters();
    static native void clipAdd(String text);
    static native String clip(int index);
    static native void clipClear();
    static native void clipFile(String path);
    static native void steady(boolean on);
    static native void arrows(boolean on);
    static native void retro(boolean on);
    static native void stretch(float by);
    /** Bit n of "on" and "locked" belongs to the switch with id n. */
    static native View setupScreen(Activity activity, int on, int locked, int keyHeight);
    static native void draw(Canvas canvas, Paint font, Paint plain, boolean glow);
}
