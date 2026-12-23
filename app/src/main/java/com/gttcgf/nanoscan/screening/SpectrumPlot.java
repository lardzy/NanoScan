package com.gttcgf.nanoscan.screening;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import com.gttcgf.nanoscan.r210.R210Scan;

import java.util.List;
import java.util.Locale;

/** Original AU vs wavelength. All measurements use the same axes, even on the point tabs. */
final class SpectrumPlot extends View {
    private static final int[] COLORS = {0xff2262d4, 0xff00897c, 0xff9456c8, 0xffc16c19, 0xffb5456b};
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final List<R210Scan> scans;
    private final int selection;
    private double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;

    public SpectrumPlot(Context context) {
        this(context, java.util.Collections.emptyList(), 0);
    }

    SpectrumPlot(Context context, List<R210Scan> scans, int selection) {
        super(context);
        this.scans = scans;
        this.selection = selection;
        if (scans.isEmpty()) return;
        for (R210Scan scan : scans) {
            for (int i = 0; i < R210Scan.POINTS; i++) {
                min = Math.min(min, scan.absorbance(i));
                max = Math.max(max, scan.absorbance(i));
            }
        }
        double margin = (max - min) * .1;
        min -= margin;
        max += margin;
        setContentDescription(String.format(Locale.ROOT, "%d 条原始吸光度曲线，纵轴 %.3f 到 %.3f AU", scans.size(), min, max));
    }

    static int color(int index) { return COLORS[index % COLORS.length]; }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (scans.isEmpty()) return;
        float dp = getResources().getDisplayMetrics().density;
        paint.setTextSize(11 * dp);
        float left = 44 * dp, right = getWidth() - 14 * dp, top = 9 * dp, bottom = getHeight() - 23 * dp;
        paint.setStrokeWidth(dp);
        paint.setStyle(Paint.Style.FILL);
        for (int k = 0; k <= 2; k++) {
            float y = top + (bottom - top) * k / 2;
            paint.setColor(0xffe6edf6);
            canvas.drawLine(left, y, right, y, paint);
            paint.setTextAlign(Paint.Align.RIGHT);
            paint.setColor(0xff526784);
            canvas.drawText(String.format(Locale.ROOT, "%.3f", max - (max - min) * k / 2), left - 6 * dp, y + dp * 4, paint);
        }
        paint.setTextAlign(Paint.Align.CENTER);
        for (int nm = 900; nm <= 1700; nm += 200) {
            float x = left + (right - left) * (nm - 898) / 806;
            canvas.drawText(String.valueOf(nm), x, bottom + 18 * dp, paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeJoin(Paint.Join.ROUND);
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < scans.size(); i++) {
                boolean highlight = selection == 0 || selection == i + 1;
                if (highlight != (pass == 1)) continue;
                R210Scan scan = scans.get(i);
                path.reset();
                for (int j = 0; j < R210Scan.POINTS; j++) {
                    float x = left + (right - left) * (float) ((scan.wavelength(j) - 898) / 806);
                    float y = bottom - (bottom - top) * (float) ((scan.absorbance(j) - min) / (max - min));
                    if (j == 0) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
                paint.setStrokeWidth((highlight ? 1.75f : 1.2f) * dp);
                paint.setColor(highlight ? color(i) : 0xffd4ddeb);
                canvas.drawPath(path, paint);
            }
        }
    }
}
