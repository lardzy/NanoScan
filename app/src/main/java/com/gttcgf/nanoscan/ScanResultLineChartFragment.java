package com.gttcgf.nanoscan;

import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.github.mikephil.charting.charts.LineChart;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.components.YAxis;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
import com.github.mikephil.charting.formatter.ValueFormatter;
import com.gttcgf.nanoscan.databinding.ScanResultLineChartBinding;

import java.util.ArrayList;
import java.util.Locale;

/** The live scan and saved-spectrum preview both display the original measured points. */
public final class ScanResultLineChartFragment extends Fragment {
    public static final int CHART_ABSORBANCE = 0;
    public static final int CHART_REFLECTANCE = 1;
    public static final int CHART_INTENSITY = 2;
    public static final int CHART_REFERENCE = 3;
    private static final int[] LABELS = {R.string.plot_absorbance, R.string.plot_reflectance,
            R.string.tab_intensity, R.string.tab_Reference};
    private static final int[] COLORS = {0xff2457ce, 0xff087c80, 0xff6944c9, 0xffaa5b20};
    private static final String TYPE = "chart_type", DATA = "data";
    private LineChart chart;

    public static ScanResultLineChartFragment newInstance(int type, ArrayList<Entry> values) {
        Bundle args = new Bundle();
        args.putInt(TYPE, type);
        args.putParcelableArrayList(DATA, new ArrayList<>(values));
        ScanResultLineChartFragment fragment = new ScanResultLineChartFragment();
        fragment.setArguments(args);
        return fragment;
    }

    @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                                       @Nullable Bundle saved) {
        ScanResultLineChartBinding ui = ScanResultLineChartBinding.inflate(inflater, container, false);
        int type = requireArguments().getInt(TYPE);
        ui.chartQuantity.setText(LABELS[type]);
        ui.chartQuantity.setTextColor(COLORS[type]);
        chart = ui.lcChart;
        chart.setNoDataText(getString(R.string.chart_no_data_text));
        chart.getDescription().setEnabled(false);
        chart.getLegend().setEnabled(false);
        chart.getAxisRight().setEnabled(false);
        chart.setDrawGridBackground(false);
        chart.setPinchZoom(true);
        chart.setHighlightPerTapEnabled(false);
        chart.setHighlightPerDragEnabled(false);
        chart.setExtraOffsets(6, 4, 8, 8);
        int axis = requireContext().getColor(R.color.subtle_ink);
        int line = requireContext().getColor(R.color.faint_line);
        YAxis vertical = chart.getAxisLeft();
        vertical.setDrawAxisLine(false);
        vertical.setTextColor(axis);
        vertical.setTextSize(11);
        vertical.setGridColor(line);
        vertical.setLabelCount(5, false);
        XAxis horizontal = chart.getXAxis();
        horizontal.setPosition(XAxis.XAxisPosition.BOTTOM);
        horizontal.setDrawGridLines(false);
        horizontal.setAxisLineColor(line);
        horizontal.setTextColor(axis);
        horizontal.setTextSize(11);
        horizontal.setLabelCount(4, false);
        horizontal.setAvoidFirstLastClipping(true);
        horizontal.setValueFormatter(new ValueFormatter() {
            @Override public String getFormattedValue(float value) {
                return String.format(Locale.ROOT, "%.0f", value);
            }
        });
        horizontal.setGranularity(1f);
        display();
        return ui.getRoot();
    }

    public void updateChart(ArrayList<Entry> points) {
        // ViewPager may create a tab only after a later scan. Keep its snapshot independent
        // of the mutable SDK buffers and of the previous chart instance.
        requireArguments().putParcelableArrayList(DATA, new ArrayList<>(points));
        display();
    }

    private void display() {
        if (chart == null) return;
        ArrayList<Entry> points = requireArguments().getParcelableArrayList(DATA);
        if (points == null || points.isEmpty()) {
            chart.clear();
            return;
        }
        int type = requireArguments().getInt(TYPE);
        int color = COLORS[type];
        LineDataSet series = new LineDataSet(points, getString(LABELS[type]));
        series.setMode(LineDataSet.Mode.LINEAR);
        series.setColor(color);
        series.setLineWidth(1.7f);
        series.setDrawCircles(false);
        series.setDrawValues(false);
        series.setDrawIcons(false);
        series.setDrawFilled(true);
        series.setFillDrawable(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{(color & 0x00ffffff) | 0x32000000, color & 0x00ffffff}));
        chart.setContentDescription(getString(R.string.plot_description, getString(LABELS[type]), points.size()));
        chart.setData(new LineData(series));
        chart.invalidate();
    }

    @Override public void onDestroyView() {
        chart = null;
        super.onDestroyView();
    }
}
