package com.gttcgf.nanoscan.r210;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import static com.gttcgf.nanoscan.r210.Maths.in;

/** One composite or one individual-location result, including high-variance fabrics. */
public final class Report {
    public enum Risk {
        outside("谱形偏离训练分布，可能含未覆盖的纤维或特殊整理。"),
        weak("信号幅度或噪声异常，请检查测试条件。"),
        mismatch("测点差异大，请核对布样和位置，分别查看各测点。"),
        models("不同模型的定量判断差异大。"),
        set("光谱证据与指定清单有冲突，请核对纤维种类。"),
        rare("涉及参考样本不足的纤维，含量误差尚未充分验证。"),
        uncertain("有疑似组分，请复核种类和含量。"),
        too_many("候选超过 5 项，仅显示证据最强的 5 项。"),
        none("没有足够证据确认完整组分，请补测。"),
        amount("独立含量估计与组分判断不一致。"),
        new_grid("波长网格尚未验证，请用化学实测布样核查。"),
        repeats_changed("内部重复次数缺失或有变化，建议设为 6 后重测。");

        public final String text;
        Risk(String text) { this.text = text; }
    }

    public static final class Component {
        public final String fiber, grade;
        public final double confidence;
        public final double amount, displayAmount;
        public final Double errorP90;
        public final int errorSamples;
        public final boolean limited;

        Component(int id, String grade, double p, double amount, double display, boolean limited, double[] band) {
            this.fiber = FastScreening.FIBERS.get(id);
            this.grade = grade;
            confidence = p;
            this.amount = amount;
            displayAmount = display;
            this.limited = limited;
            boolean usable = band != null && band[2 * id] >= 0;
            errorP90 = usable ? band[2 * id] : null;
            errorSamples = usable ? (int) band[2 * id + 1] : 0;
        }

        public String percent() {
            return String.format(Locale.ROOT, "%.1f%%", displayAmount);
        }

        public String confidenceText() {
            if (confidence >= .9995) return ">99.9%";
            if (confidence < .0005) return "<0.1%";
            return String.format(Locale.ROOT, "%.1f%%", 100 * confidence);
        }
    }

    public final List<Component> components;
    public final List<Risk> risks;
    public final int count, given;
    public final boolean closed;
    public final double domain, pointGap, modelGap;
    public final R210Scan.Mode mode;

    Report(ModelData model, R210Scan.Mode mode, int count, int given, List<Risk> risks,
           double domain, double gap, Fusion result, int sure, int shown, String prefix, String calibration) {
        this.mode = mode;
        this.count = count;
        this.given = given;
        this.risks = Collections.unmodifiableList(risks);
        this.domain = domain;
        pointGap = gap;
        modelGap = result.disagreement;
        // Unlike the desktop stop rule at 72 pp, an uneven surface retains a
        // whole-sample estimate. Only a supplied complete list can close it.
        closed = risks.isEmpty() || given != 0;
        double[] q = closed ? result.amounts(sure) : result.raw;
        List<Integer> order = new ArrayList<>();
        for (int j = 0; j < FastScreening.FIBERS.size(); j++) if (in(shown, j)) order.add(j);
        order.sort((a, b) -> Double.compare(q[b] + result.p[b] * 1e-7, q[a] + result.p[a] * 1e-7));
        double[] display = rounded(order, q, closed);
        boolean uncalibrated = risks.contains(Risk.outside) || risks.contains(Risk.weak)
                || risks.contains(Risk.mismatch) || risks.contains(Risk.new_grid) || risks.contains(Risk.repeats_changed);
        List<Component> items = new ArrayList<>();
        for (int j : order) {
            boolean confirmed = in(sure, j);
            boolean limited = model.d(prefix + "limited")[j] > 0 || model.d(prefix + "support")[j] < 30;
            String grade = given != 0 ? "指定组分" : confirmed ? "确定组分" : "疑似组分";
            String role = given != 0 ? "given" : risks.isEmpty() ? "auto" : !confirmed ? "suspect" : null;
            boolean showBand = !uncalibrated && !limited && role != null
                    && (given == 0 || (risks.isEmpty() && order.size() > 1));
            if (!Double.isFinite(result.p[j]) || !(q[j] >= 0 && q[j] <= 100.0001)) {
                throw new ArithmeticException("筛查结果超出范围，请重测");
            }
            items.add(new Component(j, grade, result.p[j], q[j], display[j],
                    limited, showBand ? model.d(calibration + role) : null));
        }
        components = Collections.unmodifiableList(items);
    }

    public String status() {
        if (risks.contains(Risk.mismatch)) return "测点差异大";
        if (!risks.isEmpty()) return "建议复核";
        return given == 0 ? "筛查完成" : "条件定量";
    }

    public String explanation() {
        if (given != 0) return components.size() == 1 ? "指定单一纤维时，100% 由清单决定，不能验证纯度。"
                : "以下含量以指定纤维清单完整、正确为前提。";
        if (!closed) return "含量为独立参考值，未补齐至 100%。差额不能当作未知纤维含量。";
        return count == 1 ? "单点结果无法判断整布均匀性，建议在反面或其他位置补测。" : "已融合各测点特征，含量合计 100%。";
    }

    private static double[] rounded(List<Integer> order, double[] q, boolean closed) {
        double[] out = new double[q.length];
        if (!closed) {
            for (int j : order) out[j] = Math.rint(q[j] * 10) / 10;
            return out;
        }
        int remaining = 1000;
        for (int j : order) {
            out[j] = Math.floor(q[j] * 10);
            remaining -= (int) out[j];
        }
        if (remaining < 0 || remaining > order.size()) throw new ArithmeticException("含量合计异常，请重测");
        List<Integer> rank = new ArrayList<>(order);
        rank.sort((a, b) -> Double.compare(q[b] * 10 - out[b], q[a] * 10 - out[a]));
        for (int i = 0; i < remaining; i++) out[rank.get(i)]++;
        for (int j : order) out[j] /= 10;
        return out;
    }
}
