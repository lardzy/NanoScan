package com.gttcgf.nanoscan.ui;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;

/** A continuous band of light. Phase is elapsed animation time, never a transfer estimate. */
final class SpectralOrbit {
    private static final float TAU = (float) (2 * Math.PI);
    private static final int STEPS = 160, STRANDS = 28;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path thread = new Path();
    private static final int[] COLORS = {
            0xff00bcae, 0xff0299e0, 0xff345ff4, 0xff5e4efa, 0xff8753fa,
            0xffb06de1, 0xffff6885, 0xffffa742, 0xff39ca9d, 0xff00bcae
    };
    private static final float[] STOPS = {0f, .096f, .22f, .366f, .513f, .627f, .72f, .805f, .915f, 1f};
    private final Shader[] bands = new Shader[STRANDS + 1];
    private final Shader blue = glow(0xff478dff), lilac = glow(0xff8960fc);
    private final Shader aqua = glow(0xff00cbc0), rose = glow(0xffff818b);
    private final float[] cos = new float[STEPS], sin = new float[STEPS];
    private final float[] x = new float[STEPS], y = new float[STEPS];
    private final float[] dx = new float[STEPS], dy = new float[STEPS];
    private final float centerX, centerY, rx, ry, unit;

    SpectralOrbit(int width, int height, float density) {
        centerX = width * .5f;
        centerY = height * .5f;
        ry = Math.min(width * .319f, height * .319f);
        rx = Math.min(width * .333f, ry * 1.66f);
        unit = Math.min(density, ry / 55f);
        Matrix shift = new Matrix();
        for (int i = 0; i <= STRANDS; i++) {
            bands[i] = new SweepGradient(0, 0, COLORS, STOPS);
            shift.setRotate(16f * (2f * i / STRANDS - 1f));
            bands[i].setLocalMatrix(shift);
        }
        for (int i = 0; i < STEPS; i++) {
            cos[i] = (float) Math.cos(TAU * i / STEPS);
            sin[i] = (float) Math.sin(TAU * i / STEPS);
        }
        ink.setStrokeJoin(Paint.Join.ROUND);
    }

    private static Shader glow(int color) {
        return new RadialGradient(0, 0, 1, color, color & 0x00ffffff, Shader.TileMode.CLAMP);
    }

    void draw(Canvas canvas, float phase, boolean sync) {
        float angle = phase * TAU;
        float a = (float) Math.cos(angle), b = (float) Math.sin(angle);
        float spread = (sync ? .297f : .198f) + .023f * b;
        // Moving centre line and a twisting transverse direction. Precompute them once
        // per frame so all the filaments share a smooth continuous fold.
        for (int i = 0; i < STEPS; i++) {
            float u = cos[i], v = sin[i], c2 = u*u - v*v, s2 = 2*u*v;
            float c3 = c2*u - s2*v, s3 = s2*u + c2*v;
            float wave = s3*a - c3*b;
            float radius = .951f + .097f * wave + .055f * (s2*b - c2*a);
            float width = spread * (c2*b + s2*a + .17f * (u*a + v*b));
            float twist = .136f * (c2*a - s2*b);
            x[i] = rx * u * radius;
            y[i] = ry * v * radius;
            dx[i] = rx * (u*width - v*twist);
            dy[i] = ry * (v*width + u*twist);
        }

        canvas.save();
        canvas.translate(centerX, centerY);
        // Local tints fall to zero outside the curves. No opaque backing surface.
        ink.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 4; i++) {
            int k = i * STEPS / 4;
            Shader tint = i == 0 ? aqua : i == 1 ? blue : i == 2 ? lilac : rose;
            halo(canvas, tint, x[k], y[k], ry * .52f, 31);
        }
        ink.setStyle(Paint.Style.STROKE);
        for (int i = 0; i <= STRANDS; i++) {
            float t = (i * 2f / STRANDS) - 1;
            thread.rewind();
            thread.moveTo(x[0] + t*dx[0], y[0] + t*dy[0]);
            for (int k = 1; k < STEPS; k++) thread.lineTo(x[k] + t*dx[k], y[k] + t*dy[k]);
            thread.close();
            boolean edge = i == 0 || i == STRANDS;
            ink.setShader(bands[i]);
            ink.setStrokeWidth((edge ? 1.27f : .72f) * unit);
            ink.setAlpha(edge ? 219 : 87 + Math.round(31*t*t));
            canvas.drawPath(thread, ink);
        }
        ink.setStyle(Paint.Style.FILL);
        spark(canvas, phase, 1f);
        if (sync) spark(canvas, (phase + .5f) % 1, -1f);
        canvas.restore();
    }

    private void spark(Canvas c, float phase, float side) {
        float at = STEPS * phase;
        int i = (int) at % STEPS, next = (i + 1) % STEPS;
        float t = at - (int) at;
        float px = (x[i] + side*dx[i]) * (1-t) + (x[next] + side*dx[next]) * t;
        float py = (y[i] + side*dy[i]) * (1-t) + (y[next] + side*dy[next]) * t;
        halo(c, py > 0 ? blue : px > 0 ? aqua : lilac, px, py, 14 * unit, 74);
        ink.setShader(null);
        ink.setColor(0xffffffff);
        c.drawCircle(px, py, 3.9f * unit, ink);
        ink.setShader(bands[side > 0 ? STRANDS : 0]);
        c.drawCircle(px, py, 2.63f * unit, ink);
    }

    private void halo(Canvas c, Shader tint, float px, float py, float radius, int alpha) {
        radius = Math.min(radius, Math.min(centerX - Math.abs(px), centerY - Math.abs(py)) - 2);
        if (radius <= 0) return;
        ink.setShader(tint);
        ink.setAlpha(alpha);
        c.save();
        c.translate(px, py);
        c.scale(radius, radius);
        c.drawCircle(0, 0, 1, ink);
        c.restore();
    }
}
