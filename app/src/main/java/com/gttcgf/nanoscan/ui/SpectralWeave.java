package com.gttcgf.nanoscan.ui;

import android.graphics.Canvas;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.Shader;

/**
 * A folded sheet of fine threads. Both families of curves and the two sample
 * positions use the same surface. There is no background, texture or bitmap.
 */
final class SpectralWeave {
    private static final float TAU = (float) (2 * Math.PI);
    private static final int ROWS = 44;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path[] strands = new Path[ROWS + 1];
    private final Path cross = new Path();
    private final Path bundle = new Path();
    private final Matrix offset = new Matrix();
    private final float width, height, density, start, top;
    private final boolean hero;
    private final LinearGradient shimmer;
    private final Shader warp, weft, sheen;
    private Shader cool, warm, highlight;
    private int lastEnd = -1, lastBottom;

    /** The guide uses the entire surface. On the home page the first thread starts by the action. */
    SpectralWeave(int w, int h, float density, int actionEnd) {
        this.density = density;
        hero = actionEnd > 0;
        start = actionEnd;
        width = w - start;
        height = Math.min(h, width * (hero ? 1.4f : .94f));
        top = (h - height) * (hero ? .84f : .5f);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);

        float[] stops = {0, .22f, .43f, .57f, .7f, .84f, 1};
        cool = warp = new LinearGradient(start, 0, w, 0, new int[]{
                0x008e62ec, 0x9e8764f8, 0xff4359f4, 0xff1485ee, 0xff00bdb0,
                0xef54bcf8, 0x00778efc}, stops, Shader.TileMode.CLAMP);
        warm = weft = new LinearGradient(start, 0, w, 0, new int[]{
                0x009564fe, 0xc09670fd, 0xff6f4df6, 0xff1b85e8, 0xfb28bec1,
                0xfaff946a, 0x00f26fa2}, stops, Shader.TileMode.CLAMP);
        shimmer = new LinearGradient(-.22f*width,0,.22f*width,0,
                new int[]{0x00a68aff,0x956458ff,0xf827d7f9,0xd4ffc780,0x00ff789c},
                null,Shader.TileMode.CLAMP);
        Shader edges = new LinearGradient(start, 0, w, 0,
                new int[]{0x00ffffff, 0xffffffff, 0xffffffff, 0x00ffffff},
                new float[]{0, .18f, .8f, 1}, Shader.TileMode.CLAMP);
        highlight = sheen = new ComposeShader(shimmer, edges, PorterDuff.Mode.DST_IN);

        for (int i = 0; i <= ROWS; i++) {
            Path p = strands[i] = new Path();
            curve(p, true, 2f*i / ROWS - 1f, 54);
            bundle.addPath(p);
        }
        int count = Math.max(16, Math.min(56, (int)(width/(density*7))));
        for (int i = 1; i < count; i++) curve(cross, false, i / (float) count, 18);
    }

    /** Fade into the open space beside or below the actual text, including during the sweep. */
    void protectText(int textEnd, int textBottom) {
        if (lastEnd == textEnd && lastBottom == textBottom) return;
        lastEnd = textEnd;
        lastBottom = textBottom;
        float x = textEnd + 5 * density;
        float y = textBottom - top + 4 * density;
        float feather = Math.min(36 * density, width * .23f);
        // A sloping edge follows the rising fold; a horizontal ramp lets its crest
        // appear beside the heading without cutting a square notch around the caption.
        Shader right = fade(x, 0, feather, 0);
        Shader fold = fade(x, y, feather * .62f, feather * .68f);
        Shader fade = new ComposeShader(right, fold, PorterDuff.Mode.SRC_OVER);
        cool = new ComposeShader(warp, fade, PorterDuff.Mode.DST_IN);
        warm = new ComposeShader(weft, fade, PorterDuff.Mode.DST_IN);
        highlight = new ComposeShader(sheen, fade, PorterDuff.Mode.DST_IN);
    }

    private static Shader fade(float x, float y, float dx, float dy) {
        return new LinearGradient(x, y, x + dx, y + dy, new int[]{
                0x00ffffff, 0x13ffffff, 0x75ffffff, 0xdfffffff, 0xffffffff},
                null, Shader.TileMode.CLAMP);
    }

    private float x(float u, float v) {
        return start + width * (u + v * .25f * u * (1 - u));
    }

    private float y(float u, float v) {
        float bend = (float) Math.cos(TAU * (.91f*u - .147f + .127f*v));
        float lift = (float) Math.cos(TAU * (u - .73f));
        return height * ((hero ? .55f : .50f) + .226f*bend + (.194f - .044f*lift)*v);
    }

    private void curve(Path line, boolean row, float fixed, int steps) {
        float u = row ? 0 : fixed;
        float v = row ? fixed : -1;
        float lastX = x(u,v), lastY = y(u,v);
        line.moveTo(lastX,lastY);
        for (int i = 1; i <= steps; i++) {
            if (row) u = i / (float)steps;
            else v = 2f*i / steps - 1;
            float nx = x(u,v), ny = y(u,v);
            line.quadTo(lastX,lastY,(lastX+nx)*.5f,(lastY+ny)*.5f);
            lastX = nx;
            lastY = ny;
        }
        line.lineTo(lastX,lastY);
    }

    void draw(Canvas canvas, float time) {
        canvas.save();
        canvas.translate(0, top);
        ink.setStyle(Paint.Style.STROKE);
        ink.setShader(cool);
        ink.setStrokeWidth(density*2.9f);
        ink.setAlpha(20);
        canvas.drawPath(bundle,ink);
        ink.setStrokeWidth(density*.48f);
        ink.setAlpha(63);
        canvas.drawPath(cross,ink);
        for (int i = 0; i <= ROWS; i++) {
            boolean rim = i == 0 || i == ROWS;
            ink.setShader(i < 13 ? warm : cool);
            ink.setStrokeWidth(density*(rim ? 1.0f : .56f));
            ink.setAlpha(rim ? 209 : 129);
            canvas.drawPath(strands[i],ink);
        }
        if (time > 0 && time < 1) {
            offset.setTranslate(start + width*(time*1.5f - .25f),0);
            shimmer.setLocalMatrix(offset);
            ink.setShader(highlight);
            ink.setStrokeWidth(density*.78f);
            ink.setAlpha((int)(185 * Math.sin(time * Math.PI)));
            canvas.drawPath(bundle,ink);
        }
        if (!hero) {
            marker(canvas, .235f, -.22f, time*2 % 1);
            marker(canvas, .731f, .11f, (time*2+.5f) % 1);
        }
        canvas.restore();
    }

    private void marker(Canvas canvas, float u, float v, float pulse) {
        float cx = x(u,v), cy = y(u,v);
        float r = Math.min(density*9f,height*.075f);
        ink.setShader(null);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(density*1.1f);
        ink.setColor(0xff2164ea);
        ink.setAlpha((int)(165*(1-pulse)));
        canvas.drawCircle(cx,cy,(1.2f+1.35f*pulse)*r,ink);
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(0xff2265df);
        canvas.drawCircle(cx,cy,r,ink);
        ink.setColor(0xffffffff);
        canvas.drawCircle(cx,cy,r*.80f,ink);
        ink.setColor(0xff2265df);
        canvas.drawCircle(cx,cy,r*.44f,ink);
    }
}
