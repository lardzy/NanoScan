package com.gttcgf.nanoscan.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.PathMeasure;
import android.os.Build;
import android.provider.Settings;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.AnimationUtils;

/**
 * Decorative optics for the guide and for the intervals without a measured spectrum.
 * Never used to render measured points or estimate progress. Paints, paths and shaders
 * are retained; the actual percentage and accessible status live in sibling views.
 */
public final class OpticalView extends View {
    public enum Scene { CONNECT, SYNC, READY, CAPTURE, REFERENCE, ANALYZE, POINTS }
    private static final float TAU = (float) (2 * Math.PI);
    private static final Shader.TileMode CLAMP = Shader.TileMode.CLAMP;
    private static final long LOOP_MILLIS = 6400;
    private final ValueAnimator dissolve = ValueAnimator.ofFloat(0f, 1f);
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path path = new Path();
    private final float density;
    private final PathMeasure guide = new PathMeasure();
    private final float[] cursor = new float[2];
    private final Shader blue = new RadialGradient(0,0,1,0xff5584fd,0x005584fd,CLAMP);
    private final Shader violet = new RadialGradient(0,0,1,0xff9c79fe,0x009c79fe,CLAMP);
    private final Shader aqua = new RadialGradient(0,0,1,0xff10cbcf,0x0010cbcf,CLAMP);
    private Dispersion light;
    private SpectralOrbit orbit;
    private SyncStyle syncStyle = SyncStyle.BEAM;
    private SpectralWeave weave;
    private Shader thread, ruler;
    private boolean visible, active = true;
    private Scene scene = Scene.CONNECT;
    private Scene previous;
    private float previousPhase, mix = 1f;
    private float phase = .18f;
    private long lastFrame;
    private float durationScale;
    private boolean running, framePending;
    private final Runnable drawNextFrame = () -> {
        framePending = false;
        if (!running) return;
        if (!ValueAnimator.areAnimatorsEnabled()) {
            updateAnimation();
            return;
        }
        long now = AnimationUtils.currentAnimationTimeMillis();
        phase = (phase + Math.max(0, now - lastFrame) / (LOOP_MILLIS * durationScale)) % 1f;
        lastFrame = now;
        invalidate();
    };

    public OpticalView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        brush.setStrokeCap(Paint.Cap.ROUND);
        brush.setStrokeJoin(Paint.Join.ROUND);
        dissolve.setDuration(420);
        dissolve.addUpdateListener(animation -> {
            mix = animation.getAnimatedFraction();
            invalidate();
        });
    }

    public SyncStyle getSyncStyle() { return syncStyle; }

    public void setSyncStyle(SyncStyle style) {
        if (syncStyle == style) return;
        syncStyle = style;
        prepareArt(getWidth(), getHeight());
        invalidate();
    }

    public void setScene(Scene next) {
        if (scene == next) return;
        boolean transition = canAnimate() && scene != Scene.POINTS && next != Scene.POINTS;
        dissolve.cancel();
        previous = scene;
        previousPhase = phase;
        mix = 1f;
        scene = next;
        prepareArt(getWidth(), getHeight());
        updateAnimation();
        if (transition) dissolve.start();
        invalidate();
    }

    /** Off-screen pages of a pager can remain attached and visible to the framework. */
    public void setActive(boolean enabled) {
        active = enabled;
        updateAnimation();
    }

    @Override public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        visible = isVisible;
        updateAnimation();
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        updateAnimation();
    }

    @Override protected void onDetachedFromWindow() {
        visible = false;
        updateAnimation();
        super.onDetachedFromWindow();
    }

    private boolean canAnimate() {
        return active && visible && isAttachedToWindow() && hasWindowFocus()
                && ValueAnimator.areAnimatorsEnabled() && !isInEditMode();
    }

    private void updateAnimation() {
        boolean enabled = canAnimate();
        if (!enabled && dissolve.isStarted()) dissolve.end();
        boolean animate = enabled && scene != Scene.READY;
        if (animate == running) return;
        running = animate;
        if (running) {
            durationScale = Build.VERSION.SDK_INT >= 33 ? ValueAnimator.getDurationScale()
                    : Settings.Global.getFloat(getContext().getContentResolver(),
                            Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            durationScale = Math.max(.01f, durationScale);
            lastFrame = AnimationUtils.currentAnimationTimeMillis();
            invalidate();
        } else {
            removeCallbacks(drawNextFrame);
            framePending = false;
        }
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        light = null;
        orbit = null;
        weave = null;
        if (w == 0 || h == 0) return;
        prepareArt(w,h);
        thread = new LinearGradient(0, 0, w, 0,
                new int[]{0x00825af1,0x88825af1,0xff7949f7,0xff355ff2,
                        0xff0088e2,0xff00bbbd,0xff40cdbc,0xffffa75e,0xffed728d,
                        0xa88469ed,0x008469ed},
                new float[]{0,.07f,.17f,.30f,.432f,.549f,.615f,.702f,.797f,.907f,1}, CLAMP);
        ruler = new LinearGradient(0, 0, 0, h, new int[]{
                0x002d75ed,0x002d75ed,0x9b3975fc,0xde226eff,0x8600aabd,0x0000aabd,0x0000aabd},
                new float[]{0,.075f,.295f,.50f,.73f,.925f,1}, CLAMP);
    }

    private void prepareArt(int w, int h) {
        if (w <= 0 || h <= 0) return;
        if (scene == Scene.POINTS && weave == null) weave = new SpectralWeave(w, h, density, 0);
        if (isTransfer(scene) || (mix < 1f && isTransfer(previous))) {
            if (syncStyle == SyncStyle.ORBIT) {
                if (orbit == null) orbit = new SpectralOrbit(w, h, density);
            } else if (light == null) light = new Dispersion(w,h,density);
        }
    }

    private static boolean isTransfer(Scene mode) {
        return mode == Scene.CONNECT || mode == Scene.SYNC;
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        // Queue only after drawing. A busy renderer must not accumulate frame callbacks.
        // Wait for the next vsync beyond 26 ms (~30 fps at 60/90/120 Hz).
        if (running && !framePending) {
            framePending = true;
            postOnAnimationDelayed(drawNextFrame, 26);
        }
        if (scene == Scene.POINTS) {
            weave.draw(c,phase);
            return;
        }
        if (mix < 1f) drawLayer(c,w,h,previous,previousPhase,1f-mix);
        drawLayer(c,w,h,scene,phase,mix);
    }

    private void drawLayer(Canvas canvas, float width, float height, Scene mode, float time, float opacity) {
        if (opacity <= 0) return;
        // Only the short transition needs a compositing layer. Steady loops draw directly.
        if (opacity < 1) canvas.saveLayerAlpha(0, 0, width, height, Math.round(255 * opacity));
        if (isTransfer(mode)) {
            if (syncStyle == SyncStyle.ORBIT) orbit.draw(canvas,time,mode == Scene.SYNC);
            else light.draw(canvas,time,mode == Scene.SYNC);
        } else {
            fibers(canvas, width, height, mode == Scene.READY ? .28f : time, mode);
        }
        if (opacity < 1) canvas.restore();
    }

    private void fibers(Canvas c, float w, float h, float t, Scene scene) {
        float extent = Math.min(h, .87f*w);
        float mid = h*.5f, angle = t*TAU;
        boolean reference = scene == Scene.REFERENCE;
        float motion = scene == Scene.READY ? .70f : 1f;
        float amp = extent * (reference ? .26f : .46f) * motion;
        float crest = .61f + .045f*(float)Math.sin(angle);
        float drift = .065f*(float)Math.sin(2*angle);
        glow(c,w*.246f,mid,w*.242f,extent*.345f,violet,34);
        glow(c,w*.52f,mid,w*.36f,extent*.45f,aqua,37);
        glow(c,w*.778f,mid,w*.22f,extent*.334f,blue,24);
        // Each filament shares the same knots. Offset tangents give the mesh its folds.
        final int count = 32;
        for (int i = 0; i <= count; i++) {
            float u = i / (float) count;
            float f = u-.5f;
            float ripple = (float)Math.sin(angle+u*2.7f)*.15f;
            float a = mid+amp*(.13f+f*.38f+drift);
            float b = mid+amp*(-.26f+f*.92f+ripple);
            float d = mid+amp*(.48f-f*.48f+drift);
            float e = mid+amp*(-.76f+u*.85f+ripple);
            float g = mid+amp*(.17f+f*.82f-.5f*drift);
            float k = mid+amp*(-.12f-f*.45f);
            path.rewind();
            path.moveTo(-w*.04f,a);
            path.cubicTo(w*.07f,a, w*(.115f+f*.13f),b,w*(.212f+f*.095f),b);
            path.cubicTo(w*(.28f+f*.11f),b, w*.31f,d, w*(.385f+.05f*f),d);
            path.cubicTo(w*(.49f+f*.07f),d, w*(crest-.082f-f*.11f),e, w*(crest+f*.025f),e);
            path.cubicTo(w*(crest+.08f+f*.05f),e, w*(.71f+f*.12f),g, w*(.80f+f*.06f),g);
            path.cubicTo(.91f*w,g, w*.91f,k, w*1.08f,k);
            boolean edge = i == 0 || i == count;
            stroke(0xffffffff, (edge ? 1.35f : .65f) * density);
            brush.setShader(thread);
            brush.setAlpha(edge ? 238 : (int)(61+115*Math.abs(f)));
            c.drawPath(path,brush);
            if (edge) {
                brush.setAlpha(25);
                brush.setStrokeWidth(density*4);
                c.drawPath(path,brush);
            }
            if (i == count/2 && scene != Scene.READY) {
                guide.setPath(path,false);
                float span = (t * (scene == Scene.ANALYZE ? 3 : 2)) % 1;
                guide.getPosTan(guide.getLength()*span,cursor,null);
            }
        }
        if (scene == Scene.READY) return;
        float x = cursor[0], y = cursor[1];
        float visible = Math.min(1f,Math.min(x,w-x)/(w*.16f));
        if (visible <= 0) return;
        glow(c,x,mid,Math.min(.11f*w,Math.min(x,w-x)),extent*.465f,blue,(int)(66*visible));
        stroke(0xffffffff,density*.92f);
        brush.setShader(ruler);
        brush.setAlpha((int)(232*visible));
        c.drawLine(x,0,x,h,brush);
        float dot = Math.min(density*4.6f,extent*.056f);
        fill(null,(int)(255*visible));
        c.drawCircle(x,y,dot,brush);
        brush.setColor(0xff225be7);
        brush.setAlpha((int)(255*visible));
        c.drawCircle(x,y,dot*.68f,brush);
    }

    private void fill(Shader shader, int opacity) {
        brush.setShader(shader);
        brush.setStyle(Paint.Style.FILL);
        brush.setColor(0xffffffff);
        brush.setAlpha(opacity);
    }

    private void stroke(int color, float width) {
        brush.setShader(null);
        brush.setStyle(Paint.Style.STROKE);
        brush.setStrokeWidth(width);
        brush.setColor(color);
    }

    private void glow(Canvas c, float x, float y, float rx, float ry, Shader gradient, int alpha) {
        c.save();
        c.translate(x,y);
        c.scale(rx,ry);
        fill(gradient,alpha);
        c.drawCircle(0,0,1,brush);
        c.restore();
    }
}
