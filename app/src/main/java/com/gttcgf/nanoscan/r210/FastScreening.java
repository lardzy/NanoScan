package com.gttcgf.nanoscan.r210;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.gttcgf.nanoscan.r210.Maths.*;
import static com.gttcgf.nanoscan.r210.Report.Risk;

/** Stateless once loaded. Run on a background thread and reuse the same instance. */
public final class FastScreening {
    public static final String VERSION = "NIRQ-R210-1.0";
    public static final List<String> FIBERS = Collections.unmodifiableList(Arrays.asList(
            "棉", "聚酯纤维", "再生纤维素纤维", "氨纶", "锦纶", "动物毛纤维", "桑蚕丝", "腈纶", "醋酯纤维"));
    public interface Source { InputStream open(String name) throws IOException; }

    public static final class Result {
        public final Report combined;
        /** Same order as the supplied list, including the first measurement. */
        public final List<Report> points;

        private Result(Report combined, List<Report> points) {
            this.combined = combined;
            this.points = Collections.unmodifiableList(points);
        }
    }

    private final ModelData data;
    private final Experts experts;
    private final Domain domain;

    public FastScreening(Source assets) throws IOException {
        data = new ModelData(assets);
        experts = new Experts(data);
        domain = new Domain(data);
    }

    public static void validate(List<R210Scan> scans, int given) {
        if (scans.isEmpty()) throw new IllegalArgumentException("请先采集或导入光谱");
        if ((given >>> FIBERS.size()) != 0 || Integer.bitCount(given) > 5) {
            throw new IllegalArgumentException("指定清单最多包含 5 种受支持的纤维");
        }
        Set<String> ids = new HashSet<>();
        for (R210Scan scan : scans) {
            if (scan.mode != scans.get(0).mode) throw new IllegalArgumentException("Column 与 Hadamard 请分开筛查");
            if (!ids.add(scan.signalId)) throw new IllegalArgumentException("检测到相同光谱，请勿重复加入同一测点");
        }
    }

    /** A zero mask means completely unknown. Otherwise bit j refers to FIBERS.get(j). */
    public Result analyze(List<R210Scan> scans, int given) {
        validate(scans, given);
        R210Scan.Mode mode = scans.get(0).mode;
        String grids = data.value(mode.name().toLowerCase(Locale.ROOT) + ".grids");
        List<float[]> signals = new ArrayList<>();
        boolean[] newGrid = new boolean[scans.size()], changed = new boolean[scans.size()];
        for (int i = 0; i < scans.size(); i++) {
            R210Scan scan = scans.get(i);
            signals.add(scan.signal);
            newGrid[i] = !grids.contains(scan.gridId);
            changed[i] = scan.repeats != 6;
        }
        return evaluate(mode, signals, given, newGrid, changed);
    }

    // Also exercised by the parity runner on already resampled, frozen research matrices.
    Result evaluate(R210Scan.Mode mode, List<float[]> signals, int given, boolean[] newGrid, boolean[] changed) {
        List<Map<String, float[]>> encoded = new ArrayList<>();
        List<Report> points = new ArrayList<>();
        boolean weak = false, grid = false, repeat = false;
        double[] min = new double[CLASSES], max = new double[CLASSES];
        Arrays.fill(min, 100);
        for (int i = 0; i < signals.size(); i++) {
            float[] raw = signals.get(i);
            Map<String, float[]> shot = experts.encode(raw);
            encoded.add(shot);
            boolean low = Domain.weak(raw);
            weak |= low;
            grid |= newGrid[i];
            repeat |= changed[i];
            Fusion f = predict(mode, shot, true);
            for (int j = 0; j < CLASSES; j++) {
                min[j] = Math.min(min[j], f.neuralQ[j]);
                max[j] = Math.max(max[j], f.neuralQ[j]);
            }
            points.add(decide(mode, given, 1, f, shot, 0, 0, low, newGrid[i], changed[i]));
        }
        if (signals.size() == 1) return new Result(points.get(0), points);

        Map<String, float[]> pooled = Features.pool(encoded);
        double gap = 0, spread = 0;
        for (int j = 0; j < CLASSES; j++) gap = Math.max(gap, max[j] - min[j]);
        float[] mean = pooled.get("snv");
        for (Map<String, float[]> shot : encoded) {
            double ss = 0;
            float[] x = shot.get("snv");
            for (int i = 0; i < x.length; i++) ss += (x[i] - mean[i]) * (x[i] - mean[i]);
            spread = Math.max(spread, Math.sqrt(ss / x.length));
        }
        Report composite = decide(mode, given, signals.size(), predict(mode, pooled, false), pooled,
                gap, spread, weak, grid, repeat);
        return new Result(composite, points);
    }

    private String calibration(R210Scan.Mode mode, boolean single) {
        return mode.name().toLowerCase(Locale.ROOT) + (single ? ".one." : ".many.");
    }

    private Fusion predict(R210Scan.Mode mode, Map<String, float[]> h, boolean single) {
        return new Fusion(data, experts.predict(h), calibration(mode, single));
    }

    private Report decide(R210Scan.Mode mode, int given, int count, Fusion f, Map<String, float[]> h,
                          double gap, double spread, boolean weak, boolean newGrid, boolean changed) {
        String prefix = mode.name().toLowerCase(Locale.ROOT) + ".";
        double score = domain.score(h, mode == R210Scan.Mode.Column, count == 1);
        double point = data.number("guard.point");
        List<Risk> flags = new ArrayList<>();
        if (score > data.number("guard.domain")) flags.add(Risk.outside);
        if (weak) flags.add(Risk.weak);
        if (gap > point || (spread > data.number("guard.spectral") && gap > point * .44)) flags.add(Risk.mismatch);
        if (f.disagreement > data.number("guard.models")) flags.add(Risk.models);

        int sure = given, shown = given, raised = 0, high = 0, limited = 0;
        boolean conflict = false;
        for (int j = 0; j < FIBERS.size(); j++) {
            if (f.p[j] >= data.d(prefix + "low")[j]) raised |= 1 << j;
            if (f.p[j] >= data.d(prefix + "high")[j]) high |= 1 << j;
            if (data.d(prefix + "limited")[j] != 0) limited |= 1 << j;
            conflict |= in(given, j) ? f.p[j] < .12 : f.p[j] > .72;
        }
        if (given != 0) {
            if (conflict) flags.add(Risk.set);
            if ((given & limited) != 0) flags.add(Risk.rare);
        } else {
            shown = strongest(raised, f.p);
            sure = high & shown;
            if ((raised & limited) != 0) flags.add(Risk.rare);
            if ((raised & ~high) != 0) flags.add(Risk.uncertain);
            if (Integer.bitCount(raised) > 5) flags.add(Risk.too_many);
            if (sure == 0) flags.add(Risk.none);
            double total = 0;
            boolean missing = false;
            int extra = 0;
            double[] ranked = f.p.clone();
            for (int j = 0; j < CLASSES; j++) {
                if (in(sure, j)) total += f.raw[j];
                else if (f.raw[j] > data.number("guard.missing")) {
                    missing = true;
                    if (f.p[j] >= .025) extra |= 1 << j;
                }
                ranked[j] += (in(sure, j) ? 2 : 0) + (in(shown, j) ? 1 : 0);
            }
            if (missing || Math.abs(total - 100) > data.number("guard.closure")) flags.add(Risk.amount);
            if (missing) shown |= extra & strongest((1 << CLASSES) - 1, ranked);
        }
        if (newGrid) flags.add(Risk.new_grid);
        if (changed) flags.add(Risk.repeats_changed);
        return new Report(data, mode, count, given, flags, score, gap, f, sure, shown, prefix, calibration(mode, count == 1));
    }

    private static int strongest(int candidates, double[] p) {
        int out = 0;
        for (int k = 0; k < 5 && candidates != 0; k++) {
            int best = Integer.numberOfTrailingZeros(candidates);
            for (int j = best + 1; j < p.length; j++) if (in(candidates, j) && p[j] > p[best]) best = j;
            out |= 1 << best;
            candidates &= ~(1 << best);
        }
        return out;
    }
}
