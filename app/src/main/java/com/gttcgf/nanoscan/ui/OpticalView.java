package com.gttcgf.nanoscan.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.provider.Settings;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.AnimationUtils;

import androidx.appcompat.content.res.AppCompatResources;

import com.gttcgf.nanoscan.R;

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
    private final Prism prism;
    private final Shader halo = new RadialGradient(0, 0, 1, new int[]{
            0xffffffff, 0xc8dbfbff, 0x536acaff, 0x16369dff, 0x003376ff},
            new float[]{0, .04f, .15f, .47f, 1}, CLAMP);
    private final Shader light = new RadialGradient(0, 0, 1, 0x5053a6ff, 0x0016419c, CLAMP);
    private Shader background, thread, sweep, ruler, lowerEdge;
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
        prism = new Prism();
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

    public void setScene(Scene next) {
        if (scene == next) return;
        boolean transition = canAnimate() && scene != Scene.POINTS && next != Scene.POINTS;
        dissolve.cancel();
        previous = scene;
        previousPhase = phase;
        mix = 1f;
        scene = next;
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
        if (w == 0 || h == 0) return;
        background = new RadialGradient(.51f*w, .48f*h, .7f * Math.max(w,h),
                new int[]{0xff152956, 0xff0a1731, 0xff050d20}, null, CLAMP);
        thread = new LinearGradient(0, 0, w, 0,
                new int[]{0xff8c62ff, 0xff7585ff, 0xff46baff, 0xff50f3ed, 0xffecffdc,
                        0xffffd397, 0xffff91ac, 0xffba84ff, 0xff747bfe},
                new float[]{0, .13f, .25f, .38f, .55f, .64f, .73f, .88f, 1}, CLAMP);
        sweep = new LinearGradient(-w * .31f, 0, w * .055f, 0,
                new int[]{0x0054c9ff, 0x102eb2ff, 0x425acfff, 0x7879ffff, 0x002345ff},
                new float[]{0, .58f, .8f, .849f, 1}, CLAMP);
        ruler = new LinearGradient(0, 0, 0, h, new int[]{
                0x00c2faff, 0xf2e9ffff, 0x00b1f3ff}, null, CLAMP);
        lowerEdge = new LinearGradient(0, h * .8f, 0, h, 0x00091328, 0xff091328, CLAMP);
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
            point(c, .35f*w, .72f*h, phase*2 % 1);
            point(c, .74f*w, .37f*h, (phase*2 + .5f) % 1);
            return;
        }
        fill(background, 255);
        c.drawRect(0,0,w,h,brush);
        if (mix < 1f) {
            drawLayer(c, w, h, previous, previousPhase, 1f - mix);
        }
        drawLayer(c, w, h, scene, phase, mix);
        fill(lowerEdge, 255);
        c.drawRect(0, .8f*h, w, h, brush);
    }

    private void drawLayer(Canvas canvas, float width, float height, Scene mode, float time, float opacity) {
        if (opacity <= 0) return;
        // Only the short transition needs a compositing layer. Steady loops draw directly.
        if (opacity < 1) canvas.saveLayerAlpha(0, 0, width, height, Math.round(255 * opacity));
        if (mode == Scene.CONNECT || mode == Scene.SYNC) {
            prism.draw(canvas, width, height, time, mode == Scene.SYNC);
        } else {
            fibers(canvas, width, height, mode == Scene.READY ? .28f : time, mode);
        }
        if (opacity < 1) canvas.restore();
    }

    private void point(Canvas c, float x, float y, float t) {
        glow(c, x, y, 32*density, 32*density, halo, 215);
        stroke(0xffffffff, 1.5f*density);
        c.drawCircle(x,y,9*density,brush);
        brush.setAlpha((int)(190*(1-t)));
        c.drawCircle(x,y,(10+22*t)*density,brush);
    }

    private void fibers(Canvas c, float w, float h, float t, Scene scene) {
        float extent = Math.min(h, .84f*w);
        float mid = h*.5f, angle = t*TAU;
        boolean reference = scene == Scene.REFERENCE;
        float motion = scene == Scene.READY ? Math.max(.52f, Math.min(.86f, w/h*.4f)) : 1f;
        float amp = extent * (reference ? .26f : .43f) * motion;
        float crest = .61f + .045f*(float)Math.sin(angle);
        float drift = .065f*(float)Math.sin(2*angle);
        glow(c, w * crest, mid - amp*.24f, w*.48f, extent*.56f, light, 225);
        // Each filament shares the same knots. Offset tangents give the mesh its folds.
        final int count = 40;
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
            stroke(0xffffffff, (edge ? .98f : .53f) * density);
            brush.setShader(thread);
            brush.setAlpha(edge ? 205 : (int)(53+80*Math.abs(f)));
            c.drawPath(path,brush);
            if (edge) {
                brush.setAlpha(20);
                brush.setStrokeWidth(density*6);
                c.drawPath(path,brush);
            }
        }
        if (scene == Scene.READY) return;
        float position = (t * (scene == Scene.ANALYZE ? 3 : 2)) % 1;
        float x = (-.06f + position*1.3f)*w;
        c.save();
        c.translate(x,0);
        fill(sweep, 200);
        c.drawRect(-w*.31f,0,w*.055f,h,brush);
        stroke(0xffffffff, density*.8f);
        brush.setShader(ruler);
        c.drawLine(0,0,0,h,brush);
        c.restore();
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

    /** Local coordinates in units of the prism's half-width. */
    private final class Prism {
        // WebP stores only the ray-traced glass. The beam, spectrum and caustics are live.
        private final Drawable glass = AppCompatResources.getDrawable(getContext(), R.drawable.optic_prism);
        private final Shader beam = new LinearGradient(0, -.085f, 0, .085f,
                new int[]{0x0032b5ff,0x5171d6ff,0xccbcf5ff,0xf9ffffff,0xccbcf5ff,0x5171d6ff,0x0032b5ff},
                new float[]{0,.32f,.44f,.5f,.56f,.68f,1},CLAMP);
        private final Shader fan = new SweepGradient(0,0,
                new int[]{0x00f45072,0x91ff6471,0xcfffa164,0xdfedffae,0xc25ceeca,0xe43fe3ff,
                        0xe14983ff,0xd55244ff,0x9caa52fc,0x00b35dfe,0x00b35dfe},
                new float[]{0,.012f,.021f,.033f,.048f,.06f,.074f,.088f,.1f,.113f,1});
        Prism() {
            // Orthographic scale and optical axis from tools/optics/render_prism.py.
            glass.setBounds(-1270,-1270,1270,1270);
            glass.setFilterBitmap(true);
        }

        void draw(Canvas c, float w, float h, float t, boolean syncing) {
            float r = Math.min(w*.231f,h*.384f);
            float pulse = .5f-.5f*(float)Math.cos(TAU*t*2);
            float center = w*.439f;
            float left = -center/r, right = (w-center)/r;
            float incidentX = -.592f, incidentY = .098f;
            float exitX = .524f, exitY = -.016f;
            c.save();
            c.translate(center,h*.515f);
            c.scale(r,r);
            glow(c,0,0,2.4f,1.66f,light,203);
            glow(c,.08f,.886f,1.49f,.16f,light,182);
            c.save();
            c.scale(.001f,.001f);
            glass.draw(c);
            c.restore();

            c.save();
            c.translate(incidentX,incidentY);
            c.rotate(-17f);
            fill(beam, 230);
            c.drawRect(left-1,-.085f,0,.085f,brush);
            stroke(0xfff2fcff,.011f);
            c.drawLine(left-1,0,0,0,brush);
            float pulseX = (left-.52f) * (1 - ((t*3)%1));
            glow(c,pulseX,0,.44f,.085f,halo,230);
            c.restore();
            stroke(0x4899dfff,.063f);
            c.drawLine(incidentX,incidentY,exitX,exitY,brush);
            stroke(0xfff9ffff,.018f);
            c.drawLine(incidentX,incidentY,exitX,exitY,brush);

            c.save();
            c.translate(exitX,exitY);
            float open = syncing ? .88f+.11f*pulse : .58f+.26f*pulse;
            c.scale(1,open);
            c.rotate(-6f);
            fill(fan, (int)(215+40*pulse));
            c.drawRect(0,0,right*2,right*2,brush);
            for (int i=0; i<18; i++) {
                float angle = .064f+i*.033f;
                stroke(0x25e6ffff,.005f+(i%4)*.0015f);
                c.drawLine(0,0,right*1.3f,right*1.3f*(float)Math.tan(angle),brush);
            }
            c.restore();
            glow(c,incidentX,incidentY,.39f,.39f,halo,230);
            glow(c,exitX,exitY,.64f,.64f,halo,255);
            glow(c,exitX,exitY,.68f,.066f,halo,235);
            glow(c,-.180f,-.81f,.22f,.22f,halo,150);
            glow(c,.79f,.831f,.51f,.063f,halo,172);
            c.restore();
        }
    }
}
