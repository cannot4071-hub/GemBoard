package app.mrgemstar.keys;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Glossy black: a grey shine on the top half with a hard edge, black below. */
final class GlossDrawable extends Drawable {
    private final Paint shine = new Paint();

    @Override protected void onBoundsChange(Rect b) {
        shine.setShader(new LinearGradient(0, b.top, 0, b.exactCenterY(),
                Color.rgb(85, 85, 85), Color.rgb(32, 32, 32), Shader.TileMode.CLAMP));
    }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds();
        canvas.drawColor(Color.BLACK);
        canvas.drawRect(b.left, b.top, b.right, b.exactCenterY(), shine);
    }

    @Override public void setAlpha(int alpha) { shine.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { shine.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
