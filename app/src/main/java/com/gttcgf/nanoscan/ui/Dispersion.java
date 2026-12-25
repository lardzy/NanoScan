package com.gttcgf.nanoscan.ui;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/** A narrow incident wave opening into individual colours on an unpainted canvas. */
final class Dispersion {
    private static final int[] COLORS = {
            0xfff3618e, 0xfffc865c, 0xffffb040, 0xff9aca68, 0xff0ac89d,
            0xff10b8cf, 0xff2685f9, 0xff4757f6, 0xff8855ee
    };
    private static final float TAU = (float) (2 * Math.PI);
    private static final int STEPS = 4;
    private static final int COUNT = (COLORS.length - 1) * STEPS;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path ray = new Path();
    private final Shader[] bands = new Shader[COUNT + 1];
    private final Shader[] washes = new Shader[3];
    private final Shader incoming, axis, pulse;
    private final float width, height, d;

    Dispersion(int w, int h, float density) {
        width = w;
        height = h;
        d = density;
        ink.setStrokeCap(Paint.Cap.ROUND);
        float[] stops = {0, .426f, .54f, .712f, .873f, 1f};
        for (int i = 0; i <= COUNT; i++) {
            int a = i / STEPS;
            int f = i % STEPS;
            int c = android.graphics.Color.rgb(
                    channel(a, f, 16), channel(a, f, 8), channel(a, f, 0));
            bands[i] = new LinearGradient(0,0,w,0,new int[]{
                    0x007075ff, 0x994d62ec, c, c, c & 0xaaffffff, c & 0x00ffffff},
                    stops, Shader.TileMode.CLAMP);
        }
        incoming = new LinearGradient(0,0,w*.46f,0, new int[]{
                0x00785dfb, 0xc26754ee, 0xff317ffb, 0xff02b7d2},
                new float[]{0,.37f,.73f,1}, Shader.TileMode.CLAMP);
        axis = new LinearGradient(0,-1,0,1, new int[]{
                0x004093ff,0xff7e64ee,0x681496fb,0xff12bfba,0x0021cfc7},
                null,Shader.TileMode.CLAMP);
        pulse = wash(0xff3277fd);
        washes[0] = wash(0xffff9271);
        washes[1] = wash(0xff28bedd);
        washes[2] = wash(0xff735aff);
    }

    private static int channel(int i, int f, int shift) {
        int a = COLORS[i] >> shift & 255;
        int b = COLORS[Math.min(i+1, COLORS.length - 1)] >> shift & 255;
        return a + (b-a)*f/STEPS;
    }

    private static Shader wash(int color) {
        return new RadialGradient(0,0,1,color,color & 0x00ffffff,Shader.TileMode.CLAMP);
    }

    void draw(Canvas c, float time, boolean sync) {
        float angle = time * TAU;
        float breath = (float) Math.sin(angle*2);
        float span = Math.min(width*.88f,height*.89f);
        float x = width*(.426f+.012f*(float)Math.sin(angle));
        float y = height*.51f;
        float spread = span*((sync ? .93f : .78f)+.09f*breath);
        float tilt = .095f * (float) Math.cos(angle);

        // The tints are localized to the light paths and vanish before the edges.
        tint(c, washes[0], width*.715f, y-.247f*spread, width*.25f, span*.212f, 38);
        tint(c, washes[1], width*.59f, y, width*.36f, span*.26f, 44);
        tint(c, washes[2], width*.7f, y+.244f*spread, width*.285f, span*.219f, 44);
        tint(c, pulse, width*.283f,y,width*.276f,span*.143f,28);

        for (int i=0; i<=18; i++) {
            float q = (i-9)/9f;
            float drift = (float)Math.sin(angle+q*1.25f)*.04f;
            ray.rewind();
            ray.moveTo(0,y+span*(q*.10f-drift));
            ray.cubicTo(x*.39f,y+span*(drift*3-q*.24f),
                    x*.62f,y+span*(q*.19f-drift),x,y);
            stroke(incoming,(i==9? 1.6f : .68f)*d,i==9 ? 216 : 76);
            c.drawPath(ray,ink);
        }

        for (int i=0; i<=COUNT; i++) {
            float q = 2f*i/COUNT-1;
            float a = (float)Math.sin(angle + q*3) * .054f;
            float cy1 = y + spread*(q*.12f+tilt*.65f);
            float cy2 = y + spread*(q*.585f+a);
            float end = y + spread*(q*.323f-tilt);
            ray.rewind();
            ray.moveTo(x,y);
            ray.cubicTo(width*.59f,cy1,width*.68f,cy2,width,end);
            stroke(bands[i],d*3.6f,24);
            c.drawPath(ray,ink);
            boolean major = i % STEPS == 0;
            stroke(bands[i], d * (major ? 1.15f : .61f), major ? 220 : 141);
            c.drawPath(ray,ink);
        }
        // A few open interference fringes mark the point of transition.
        c.save();
        c.translate(x,y);
        float radius = span*(.318f+.014f*breath);
        c.scale(radius,radius);
        c.rotate(13f + 4f*(float)Math.sin(angle));
        for (int i=0; i<7; i++) {
            float f=i/6f;
            stroke(axis,d*(.64f+.32f*f)/radius,32+i*15);
            ray.rewind();
            ray.moveTo(-.193f,-1f);
            ray.cubicTo(-.027f+f*.64f,-.35f,.16f-f*.73f,.37f,.221f,1f);
            c.drawPath(ray,ink);
        }
        c.restore();
        // Soft pulses are illustrative. Only the separate numeric view reports transfer progress.
        float travel = (time * (sync ? 4 : 3)) % 1;
        float focus = (float)Math.pow(Math.cos(Math.PI*travel), 10);
        float wave = (float)Math.sin(angle)*.04f*span, v=1-travel;
        float px = x*travel*(3*.39f*v*v + 3*.62f*travel*v + travel*travel);
        float py = y + wave*v*(-v*v+9*travel*v-3*travel*travel);
        tint(c,pulse,px,py,Math.min(width*.095f,px),span*.055f,
                (int)(116*Math.sin(travel*Math.PI)));
        tint(c,pulse,x,y,span*.13f,span*.13f,(int)(50+44*focus));
        ink.setStyle(Paint.Style.FILL);
        ink.setShader(null);
        ink.setColor(0xffffffff);
        c.drawCircle(x,y,Math.min(span*.044f,d*(3+1.3f*focus)),ink);
    }

    private void stroke(Shader shader, float px, int alpha) {
        ink.setStyle(Paint.Style.STROKE);
        ink.setShader(shader);
        ink.setStrokeWidth(px);
        ink.setAlpha(alpha);
    }

    private void tint(Canvas c, Shader gradient, float x, float y, float rx, float ry, int alpha) {
        if (rx <= 0 || ry <= 0 || alpha == 0) return;
        c.save();
        c.translate(x,y);
        c.scale(rx,ry);
        ink.setStyle(Paint.Style.FILL);
        ink.setShader(gradient);
        ink.setAlpha(alpha);
        c.drawCircle(0,0,1,ink);
        c.restore();
    }
}
