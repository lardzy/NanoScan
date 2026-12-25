package com.gttcgf.nanoscan.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;

import com.gttcgf.nanoscan.R;

/** A single sweep along the home page weave. Keep its resting frame after leaving. */
public final class ClothLightView extends LinearLayout {
    private final ValueAnimator light = ValueAnimator.ofFloat(0f, 1f);
    private SpectralWeave threads;
    private int lastActionEnd;
    private boolean visible, played;
    private float fraction;
    private long lastDraw;

    public ClothLightView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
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

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        View caption = findViewById(R.id.home_caption);
        View action = findViewById(R.id.home_enter);
        int actionEnd = endOf(action);
        if (getWidth() <= actionEnd || getHeight() == 0) {
            threads = null;
            return;
        }
        if (threads == null || changed || lastActionEnd != actionEnd) {
            threads = new SpectralWeave(getWidth(), getHeight(),
                    getResources().getDisplayMetrics().density, actionEnd);
            lastActionEnd = actionEnd;
        }
        int textEnd = Math.max(endOf(caption), Math.max(endOf(findViewById(R.id.home_device)),
                endOf(findViewById(R.id.home_headline))));
        // Base the blank area on the measured children, including scaled and wrapped text.
        threads.protectText(textEnd, caption.getBottom());
        updateLight();
    }

    private int endOf(View child) {
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL ? getWidth() - child.getLeft() : child.getRight();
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
        } else if (!played && threads != null) {
            played = true;
            if (ValueAnimator.areAnimatorsEnabled() && !isInEditMode()) light.start();
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        if (threads == null) return;
        canvas.save();
        if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) canvas.scale(-1, 1, getWidth() * .5f, 0);
        threads.draw(canvas, fraction);
        canvas.restore();
    }
}
