package app.mrgemstar.keys;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;

/** One view for the whole keyboard; keyboard.c decides what is in it. */
final class KeyboardView extends View {
    interface Keys {
        void press(int code, int pointer);
        void release(int pointer);
    }

    private final Paint font = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint plain = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Keys keys;
    private Typeface sujeta;
    private int inset;
    boolean glow = true;
    float stretch = 1;       // key height setting, 1 to 2
    boolean arrowRow;

    KeyboardView(Context context, Keys keys) {
        super(context);
        this.keys = keys;
        font.setTextAlign(Paint.Align.CENTER);
        plain.setTextAlign(Paint.Align.CENTER);
        setBackground(new GlossDrawable());
        setFilterTouchesWhenObscured(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }

    void useSujeta(boolean on) {
        if (on && sujeta == null) {
            sujeta = Typeface.createFromAsset(getContext().getAssets(), "sujet___.ttf");
        }
        font.setTypeface(on ? sujeta : Typeface.DEFAULT);
        invalidate();
    }

    /** How much of the bottom of our window the navigation bar covers. */
    private static int bottomInset(WindowInsets insets) {
        if (insets == null) return 0;
        if (Build.VERSION.SDK_INT < 30) return insets.getSystemWindowInsetBottom();
        return insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()
                | WindowInsets.Type.tappableElement()).bottom;
    }

    @Override public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        if (Build.VERSION.SDK_INT < 23) inset = bottomInset(insets);
        requestLayout();
        return super.onApplyWindowInsets(insets);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        requestApplyInsets();
    }

    @Override protected void onMeasure(int width, int height) {
        // Asked from the window each time: a parent view may keep the insets from reaching us.
        if (Build.VERSION.SDK_INT >= 23) inset = bottomInset(getRootWindowInsets());
        float rows = (36 + 5 * 44 + (arrowRow ? 36 : 0))
                * getResources().getDisplayMetrics().density;
        // Never more than 80% of the screen (it matters in landscape), never below normal.
        float most = 0.8f * getResources().getDisplayMetrics().heightPixels / rows;
        float by = Math.max(1, Math.min(stretch, most));
        Native.stretch(by);
        setMeasuredDimension(MeasureSpec.getSize(width), Math.round(rows * by) + inset);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        Native.layout(w, h - inset, getResources().getDisplayMetrics().density);
    }

    @Override protected void onDraw(Canvas canvas) {
        Native.draw(canvas, font, plain, glow);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        int index = e.getActionIndex();
        int pointer = e.getPointerId(index);
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            int earlier = Native.flush();
            if (earlier != 0) keys.press(earlier, pointer);
            int code = Native.down(pointer, e.getX(index), e.getY(index), e.getEventTime());
            if (code != 0) keys.press(code, pointer);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
            Native.move(pointer, e.getX(index), e.getY(index));
            int code = Native.up(pointer);
            if (code != 0) keys.press(code, pointer);
            keys.release(pointer);
        } else if (action == MotionEvent.ACTION_MOVE) {
            for (int i = 0; i < e.getPointerCount(); i++) {
                Native.move(e.getPointerId(i), e.getX(i), e.getY(i));
            }
        } else if (action == MotionEvent.ACTION_CANCEL) {
            Native.up(-1);
            keys.release(-1);
        }
        invalidate();
        return true;
    }
}
