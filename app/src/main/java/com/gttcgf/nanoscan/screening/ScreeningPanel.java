package com.gttcgf.nanoscan.screening;

import android.content.res.Configuration;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gttcgf.nanoscan.R;
import com.gttcgf.nanoscan.databinding.DialogScreeningBinding;
import com.gttcgf.nanoscan.ui.OpticalView;
import com.gttcgf.nanoscan.r210.FastScreening;
import com.gttcgf.nanoscan.r210.R210Scan;
import com.gttcgf.nanoscan.r210.Report;

import java.util.Locale;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static com.gttcgf.nanoscan.screening.ScreenViews.*;

final class ScreeningPanel {
    interface Actions {
        void files();
        void example(R210Scan.Mode mode, boolean pair);
        void chooseFibers();
        void select(int index);
        void details(Report report);
        void remove(int index);
        void nextSample();
        void appendMeasurement();
        void appendRecord();
        void export();
        void copy();
    }

    private final DialogScreeningBinding binding;
    private final LinearLayout body;
    private final ScreenViews ui;
    private final Actions action;
    private final boolean device;
    private final boolean library;
    private boolean wide;
    private static final int[] BARS = {0xff2265d7, 0xff009587, 0xff8864ce, 0xffc07c1b, 0xffb45582};

    ScreeningPanel(DialogScreeningBinding binding, Actions actions, boolean device, boolean library) {
        this.binding = binding;
        binding.analysisArt.setScene(OpticalView.Scene.ANALYZE);
        body = binding.body;
        ui = new ScreenViews(body.getContext());
        action = actions;
        this.device = device;
        this.library = library;
    }

    void show(ScreeningViewModel.State state, int selected) {
        Configuration window = body.getResources().getConfiguration();
        wide = window.orientation == Configuration.ORIENTATION_LANDSCAPE && window.screenWidthDp >= 560;
        boolean busy = state.progress != null;
        binding.back.setEnabled(!library || !busy);
        binding.busy.setVisibility(busy ? View.VISIBLE : View.GONE);
        binding.progress.setText(state.progress);
        binding.history.setVisibility(device ? View.GONE : View.VISIBLE);
        binding.history.setEnabled(!busy);
        binding.save.setVisibility(state.sample == null ? View.GONE : View.VISIBLE);
        binding.save.setText(state.saved ? "已保存" : "保存");
        binding.save.setEnabled(!busy && !state.saved);
        binding.save.setTextColor(state.saved ? SUB : BLUE);
        binding.actions.setVisibility(!busy && state.sample != null && !wide ? View.VISIBLE : View.GONE);
        binding.side.setVisibility(wide && state.sample != null ? View.VISIBLE : View.GONE);
        if (busy) return;
        binding.actions.removeAllViews();
        binding.rail.removeAllViews();
        body.removeAllViews();
        if (state.sample == null) empty();
        else result(state.sample, state.result, selected);
        binding.scroll.scrollTo(0, 0);
    }

    private void empty() {
        LinearLayout intro = ui.card(body);
        LinearLayout head = ui.group(true);
        ui.flex(head, ui.text("NIR-R210", 15, BLUE, true), 0);
        head.addView(ui.tag("本机离线", GREEN, MINT));
        ui.add(intro, head, 0);
        ui.add(intro, ui.text("同一样品，单条或多条光谱", 21, INK, true), 18);
        ui.add(intro, ui.text("可同时选取正反面或不同位置的原始 CSV。请将 Column 与 Hadamard 分开分析。", 14, SUB, false), 9);
        ui.add(intro, ui.button("导入光谱 CSV", true, v -> action.files()), 20);
        ui.add(body, ui.text("试用示例", 18, INK, true), 24);
        ui.add(body, ui.text("用内置光谱体验筛查，无需连接仪器。", 14, SUB, false), 4);
        for (R210Scan.Mode mode : R210Scan.Mode.values()) {
            LinearLayout sample = ui.card(body);
            LinearLayout label = ui.group(true);
            ui.flex(label, ui.text(mode.name(), 18, INK, true), 0);
            label.addView(ui.tag("228 点", BLUE, PALE));
            ui.add(sample, label, 0);
            LinearLayout actions = ui.group(true);
            ui.flex(actions, ui.button("单条", false, v -> action.example(mode, false)), 0);
            ui.flex(actions, ui.button("双测点", true, v -> action.example(mode, true)), 10);
            ui.add(sample, actions, 14);
        }
        ui.add(body, ui.text("支持 9 类纤维，每个样品最多报告 5 种组分。默认自动识别，也可指定完整的纤维清单。", 13, SUB, false), 20);
        footer();
    }

    private void result(Sample sample, FastScreening.Result result, int selected) {
        LinearLayout heading = ui.group(true);
        LinearLayout info = ui.group(false);
        TextView title = ui.text(sample.name, 20, INK, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        ui.add(info, title, 0);
        ui.add(info, ui.text(sample.mode() + "  ·  " + sample.size() + " 条光谱  ·  本机", 13, SUB, false), 4);
        ui.flex(heading, info, 0);
        TextView mode = ui.tag(sample.given == 0 ? "自动识别 ▾" : "指定 " + Integer.bitCount(sample.given) + " 种 ▾", BLUE, PALE);
        ui.touch(mode, PALE, 13, v -> action.chooseFibers());
        heading.addView(mode);
        LinearLayout controls = wide ? binding.rail : body;
        ui.add(controls, heading, 0);
        if (sample.size() > 1) tabs(controls, sample, selected);
        Report report = selected == 0 ? result.combined : result.points.get(selected - 1);
        summary(report, selected);
        spectra(sample, selected);

        LinearLayout options = ui.group(true);
        ui.flex(options, ui.button("复制报告", false, v -> action.copy()), 0);
        ui.flex(options, ui.button("导出光谱与报告", false, v -> action.export()), 10);
        ui.add(body, options, 18);
        footer();

        LinearLayout bar = wide ? ui.group(true) : binding.actions;
        if (wide) ui.add(controls, bar, 14);
        boolean recorded = library && sample.source == Sample.Source.DEVICE;
        ui.flex(bar, ui.button(device ? "下一样品" : recorded ? "返回记录" : "新建样品",
                false, v -> action.nextSample()), 0);
        if (device) {
            ui.flex(bar, ui.button("追加测点", true, v -> action.appendMeasurement()), 10);
        } else if (recorded && !sample.deviceId.isEmpty()) {
            View append = ui.button(ui.context.getString(R.string.library_append), true, v -> action.appendRecord());
            append.setId(R.id.record_append);
            ui.flex(bar, append, 10);
        } else if (sample.source == Sample.Source.EXAMPLE) {
            if (sample.size() == 1) ui.flex(bar, ui.button("补齐双测点", true, v -> action.example(sample.mode(), true)), 10);
            else ui.flex(bar, ui.button(selected == 0 ? "查看单点" : "返回整布", true,
                    v -> action.select(selected == 0 ? 1 : 0)), 10);
        } else if (sample.source == Sample.Source.FILE) {
            ui.flex(bar, ui.button("追加 CSV", true, v -> action.files()), 10);
        }
    }

    private void tabs(LinearLayout controls, Sample sample, int selected) {
        HorizontalScrollView scroll = new HorizontalScrollView(ui.context);
        scroll.setFillViewport(true);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setBackground(ui.fill(0xffe4ebf5, 14));
        LinearLayout row = ui.group(true);
        row.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        for (int j = 0; j <= sample.size(); j++) {
            int index = j;
            boolean active = j == selected;
            TextView t = ui.text(j == 0 ? "整布" : "测点 " + j, 14, active ? BLUE : SUB, active);
            t.setGravity(Gravity.CENTER);
            t.setPadding(ui.dp(8), 0, ui.dp(8), 0);
            t.setSelected(active);
            ui.touch(t, active ? WHITE : 0x00ffffff, 11, v -> action.select(index));
            if (sample.size() <= 2) ui.flex(row, t, 0);
            else row.addView(t, ui.dp(90), WRAP_CONTENT);
            if (active && sample.size() > 2) {
                scroll.post(() -> scroll.scrollTo(Math.max(0, t.getLeft() - (scroll.getWidth() - t.getWidth()) / 2), 0));
            }
        }
        scroll.addView(row, MATCH_PARENT, WRAP_CONTENT);
        ui.add(controls, scroll, 14);
    }

    private void summary(Report report, int selected) {
        boolean alert = !report.risks.isEmpty();
        LinearLayout card = ui.card(body);
        LinearLayout head = ui.group(true);
        String title = selected > 0 ? "测点 " + selected + " 含量" : report.count == 1 ? "单点含量"
                : alert ? "整布参考含量" : "整布含量";
        ui.flex(head, ui.text(title, 18, INK, true), 0);
        head.addView(ui.tag(report.status(), alert ? AMBER : GREEN, alert ? SAND : MINT));
        ui.add(card, head, 0);

        if (report.risks.contains(Report.Risk.mismatch)) {
            TextView notice = ui.text(String.format(Locale.ROOT,
                    "测点预测相差最多 %.1f 个百分点。面料可能分布不均，请结合各测点复核整布含量。", report.pointGap), 14, AMBER, true);
            notice.setPadding(ui.dp(12), ui.dp(11), ui.dp(12), ui.dp(11));
            notice.setBackground(ui.fill(SAND, 12));
            ui.add(card, notice, 12);
        }
        for (int i = 0; i < report.components.size(); i++) component(card, report.components.get(i), i);
        if (report.components.isEmpty()) ui.add(card, ui.text("未识别到可报告组分，请补测。", 15, AMBER, true), 20);
        ui.line(card, 17);
        for (Report.Risk risk : report.risks) {
            if (risk != Report.Risk.mismatch) ui.add(card, ui.text("• " + risk.text, 13, AMBER, false), 8);
        }
        ui.add(card, ui.text(report.explanation(), 13, SUB, false), 10);
        TextView details = ui.text("置信度说明与质量指标  ›", 14, BLUE, true);
        details.setGravity(Gravity.CENTER_VERTICAL);
        ui.touch(details, WHITE, 8, v -> action.details(report));
        ui.add(card, details, 2);
        card.setPadding(ui.dp(17), ui.dp(16), ui.dp(17), ui.dp(4));
    }

    private void component(LinearLayout card, Report.Component c, int index) {
        LinearLayout row = ui.group(true);
        ui.flex(row, ui.text(c.fiber, 17, INK, true), 0);
        row.addView(ui.text(c.percent(), 23, INK, true));
        ui.add(card, row, 17);
        FrameLayout track = new FrameLayout(ui.context);
        track.setBackground(ui.fill(0xffeaf0f8, 6));
        View value = new View(ui.context);
        value.setBackground(ui.fill(BARS[index], 6));
        track.addView(value, 0, MATCH_PARENT);
        track.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            int width = Math.round((float) ((r - l) * c.displayAmount / 100));
            if (value.getLayoutParams().width != width) {
                value.setLayoutParams(new FrameLayout.LayoutParams(width, MATCH_PARENT));
            }
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH_PARENT, ui.dp(8));
        p.topMargin = ui.dp(7);
        card.addView(track, p);
        LinearLayout meta = ui.group(true);
        boolean suspect = c.grade.equals("疑似组分");
        meta.addView(ui.tag(c.grade, suspect ? AMBER : BLUE, suspect ? SAND : PALE));
        ui.flex(meta, ui.text("置信度 " + c.confidenceText() + (c.limited ? " · 样本有限" : ""), 13, SUB, false), 9);
        ui.add(card, meta, 8);
    }

    private void spectra(Sample sample, int selected) {
        LinearLayout card = ui.card(body);
        LinearLayout head = ui.group(true);
        ui.flex(head, ui.text("原始光谱", 17, INK, true), 0);
        head.addView(ui.text("吸光度 AU  /  波长 nm", 12, SUB, false));
        ui.add(card, head, 0);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH_PARENT, ui.dp(152));
        p.topMargin = ui.dp(14);
        card.addView(new SpectrumPlot(ui.context, sample.scans, selected), p);
        for (int i = 0; i < sample.size(); i++) {
            int index = i;
            LinearLayout row = ui.group(true);
            TextView name = ui.text("●  " + (i + 1) + "   " + sample.labels.get(i), 13, SpectrumPlot.color(i), false);
            name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            name.setSingleLine();
            name.setGravity(Gravity.CENTER_VERTICAL);
            if (sample.size() > 1) ui.touch(name, WHITE, 8, v -> action.select(index + 1));
            ui.flex(row, name, 0);
            TextView remove = ui.text("移除", 13, SUB, false);
            remove.setGravity(Gravity.CENTER);
            remove.setMinimumWidth(ui.dp(48));
            remove.setContentDescription("移除测点 " + (i + 1));
            ui.touch(remove, WHITE, 8, v -> action.remove(index));
            row.addView(remove);
            ui.add(card, row, 3);
        }
        card.setPadding(ui.dp(17), ui.dp(16), ui.dp(17), ui.dp(5));
    }

    private void footer() {
        TextView note = ui.text(FastScreening.VERSION + "  ·  快速筛查\n仅供筛查参考，正式结论请使用适用的检测方法确认。", 12, SUB, false);
        note.setGravity(Gravity.CENTER);
        ui.add(body, note, 20);
    }
}
