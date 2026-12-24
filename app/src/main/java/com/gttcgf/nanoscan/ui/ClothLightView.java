package com.gttcgf.nanoscan.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.util.AttributeSet;
import android.view.animation.PathInterpolator;

import androidx.appcompat.widget.AppCompatImageView;

/** One pass of colored light across the actual weave. Dark gaps in the textile stay dark. */
public final class ClothLightView extends AppCompatImageView {
    private final ValueAnimator light = ValueAnimator.ofFloat(0f, 1f);
    private final Matrix position = new Matrix();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private boolean visible, played;
    private LinearGradient spectrum;
    private BitmapShader fabric;
    private float fraction;
    private long lastDraw;

    public ClothLightView(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        light.setStartDelay(180);
        light.setDuration(2350);
        light.setInterpolator(new PathInterpolator(.28f, .08f, .36f, 1f));
        light.addUpdateListener(clock -> {
            long elapsed = clock.getCurrentPlayTime();
            fraction = clock.getAnimatedFraction();
            if (elapsed - lastDraw < 29 && fraction < 1f) return;
            lastDraw = elapsed;
            invalidate();
        });
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        if (width <= 0 || height <= 0 || !(getDrawable() instanceof BitmapDrawable)) return;
        Bitmap cloth = ((BitmapDrawable) getDrawable()).getBitmap();
        fabric = new BitmapShader(cloth, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        spectrum = new LinearGradient(0, 0, .46f * width, -.18f * width,
                new int[]{0x00a371ff, 0x619852ff, 0x903570ff, 0x995aefff, 0x99b2fff4,
                        0xafffffff, 0x82ffdd89, 0x4eff7790, 0x00ff869d},
                new float[]{0, .2f, .32f, .43f, .47f, .51f, .57f, .69f, 1}, Shader.TileMode.CLAMP);
        // Multiply by the original yarn texture before the screen blend. No mesh warping.
        paint.setShader(new ComposeShader(fabric, spectrum, PorterDuff.Mode.MULTIPLY));
        updateLight();
    }

    @Override public void onVisibilityAggregated(boolean showing) {
        super.onVisibilityAggregated(showing);
        visible = showing;
        updateLight();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        updateLight();
    }

    @Override protected void onDetachedFromWindow() {
        visible = false;
        updateLight();
        super.onDetachedFromWindow();
    }

    private void updateLight() {
        if (!visible || !hasWindowFocus() || !isAttachedToWindow()) {
            if (light.isStarted()) light.end();
        } else if (!played && spectrum != null) {
            played = true;
            if (ValueAnimator.areAnimatorsEnabled() && !isInEditMode()) light.start();
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (spectrum == null || fraction <= 0f || fraction >= 1f) return;
        fabric.setLocalMatrix(getImageMatrix());
        float offset = getWidth() * (-.76f + fraction * 1.82f);
        position.setTranslate(offset, 0);
        spectrum.setLocalMatrix(position);
        canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
    }
}
