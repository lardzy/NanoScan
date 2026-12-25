package com.gttcgf.nanoscan.screening;

import android.content.Context;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.gttcgf.nanoscan.R;
import com.gttcgf.nanoscan.databinding.DialogFibersBinding;
import com.gttcgf.nanoscan.databinding.OpticHistoryRowBinding;
import com.gttcgf.nanoscan.r210.FastScreening;
import com.gttcgf.nanoscan.r210.Report;
import com.gttcgf.nanoscan.ui.OpticDialogs;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;

import static com.gttcgf.nanoscan.screening.ScreenViews.*;

/** Transient views of the existing screening result. Changing a fiber list takes explicit confirmation. */
final class ScreeningDialogs {
    private ScreeningDialogs() {}

    static void history(Context context, List<RecordStore.Entry> list, Consumer<RecordStore.Entry> open) {
        MaterialAlertDialogBuilder dialog = OpticDialogs.alert(context).setTitle(R.string.dialog_history_title)
                .setNegativeButton("关闭", null);
        if (list.isEmpty()) {
            dialog.setMessage("尚未保存样品。完成筛查后点「保存」，就能在这里查看整布结果与各个测点。");
        } else {
            SimpleDateFormat time = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT);
            rows(context, dialog, list, entry -> entry.name,
                    entry -> context.getString(R.string.dialog_history_detail, entry.mode, entry.count),
                    entry -> time.format(new Date(entry.time)), open);
        }
        dialog.show();
    }

    static void points(Context context, List<SpectrumRecord> list, Consumer<SpectrumRecord> open) {
        MaterialAlertDialogBuilder dialog = OpticDialogs.alert(context).setTitle(R.string.library_add_point)
                .setNegativeButton(R.string.cancel, null);
        if (list.isEmpty()) {
            dialog.setMessage("没有可追加的记录。请用同一台仪器、同一扫描模式采集并保存其他测点。");
        } else {
            rows(context, dialog, list, row -> row.name, row -> row.detail, row -> row.date, open);
        }
        dialog.show();
    }

    private static <T> void rows(Context context, MaterialAlertDialogBuilder dialog, List<T> list,
                                 Function<T, String> title, Function<T, String> detail,
                                 Function<T, String> date, Consumer<T> open) {
        dialog.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return list.size(); }
            @Override public T getItem(int position) { return list.get(position); }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int index, View recycled, ViewGroup parent) {
                OpticHistoryRowBinding item = recycled == null
                        ? OpticHistoryRowBinding.inflate(LayoutInflater.from(context), parent, false)
                        : OpticHistoryRowBinding.bind(recycled);
                T entry = getItem(index);
                item.recordTitle.setText(title.apply(entry));
                item.recordDetail.setText(detail.apply(entry));
                item.recordDate.setText(date.apply(entry));
                return item.getRoot();
            }
        }, (ignored, index) -> open.accept(list.get(index)));
    }

    static void fibers(Context context, int given, IntConsumer commit) {
        LayoutInflater inflater = LayoutInflater.from(context);
        DialogFibersBinding content = DialogFibersBinding.inflate(inflater);
        ChipGroup choices = content.fibers;
        for (int i = 0; i < FastScreening.FIBERS.size(); i++) {
            Chip chip = (Chip) inflater.inflate(R.layout.optic_fiber_chip, choices, false);
            chip.setId(View.generateViewId());
            chip.setText(FastScreening.FIBERS.get(i));
            choices.addView(chip);
            chip.setChecked((given & (1 << i)) != 0);
        }
        AlertDialog dialog = OpticDialogs.alert(context).setTitle(R.string.dialog_fiber_manual)
                .setView(content.getRoot()).setNegativeButton(R.string.cancel, null)
                .setPositiveButton("确定", (d, i) -> commit.accept(selection(choices))).show();
        View confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Runnable update = () -> {
            int count = Integer.bitCount(selection(choices));
            content.fiberCount.setText(context.getString(R.string.dialog_fiber_count, count));
            confirm.setEnabled(count > 0 && count <= 5);
            for (int i = 0; i < choices.getChildCount(); i++) {
                Chip chip = (Chip) choices.getChildAt(i);
                chip.setEnabled(count < 5 || chip.isChecked());
            }
        };
        choices.setOnCheckedStateChangeListener((parent, ids) -> update.run());
        update.run();
        content.recognize.setOnClickListener(v -> {
            dialog.dismiss();
            commit.accept(0);
        });
    }

    private static int selection(ChipGroup choices) {
        int mask = 0;
        for (int i = 0; i < choices.getChildCount(); i++) {
            if (((Chip) choices.getChildAt(i)).isChecked()) mask |= 1 << i;
        }
        return mask;
    }

    static void quality(Context context, Report report) {
        ScreenViews ui = new ScreenViews(context);
        ScrollView scroll = new ScrollView(context);
        LinearLayout body = ui.group(false);
        body.setPadding(ui.dp(22), ui.dp(12), ui.dp(22), ui.dp(4));
        scroll.addView(body);
        LinearLayout stats = ui.group(false);
        stats.setPadding(ui.dp(13), ui.dp(12), ui.dp(13), ui.dp(12));
        stats.setBackground(ui.fill(report.domain > 1 ? SAND : PALE, 15));
        metric(ui, stats, "适用域得分", String.format(Locale.ROOT, "%.3f", report.domain));
        metric(ui, stats, "模型最大差异", points(report.modelGap));
        if (report.count > 1) metric(ui, stats, "测点最大差异", points(report.pointGap));
        ui.add(body, stats, 0);
        ui.add(body, ui.text("适用域得分超过 1 时需复核。", 13, report.domain > 1 ? AMBER : SUB, false), 6);
        ui.add(body, ui.text("置信度反映纤维存在的可能性。含量误差需单独评估，超出训练条件时请谨慎解读。", 14, SUB, false), 14);
        boolean available = false;
        for (Report.Component fiber : report.components) {
            if (fiber.errorP90 == null) continue;
            if (!available) {
                ui.add(body, ui.text("同类校准样本的历史误差", 16, INK, true), 18);
                ui.add(body, ui.text("下列数值为绝对误差的第 90 百分位。", 13, SUB, false), 4);
            }
            available = true;
            metric(ui, body, fiber.fiber + " · " + fiber.errorSamples + " 例", points(fiber.errorP90));
        }
        ui.add(body, ui.text(available ? "历史误差不能保证本次样品的精度。" : "本次条件下不提供历史误差范围。",
                13, SUB, false), 12);
        OpticDialogs.alert(context).setTitle("质量指标").setView(scroll).setPositiveButton("关闭", null).show();
    }

    private static String points(double value) {
        return String.format(Locale.ROOT, "%.1f 个百分点", value);
    }

    private static void metric(ScreenViews ui, LinearLayout parent, String name, String value) {
        boolean narrow = ui.context.getResources().getConfiguration().screenWidthDp < 350
                || ui.context.getResources().getConfiguration().fontScale > 1.15f;
        LinearLayout row = ui.group(!narrow);
        TextView label = ui.text(name, 14, SUB, false);
        TextView number = ui.text(value, 15, INK, true);
        if (narrow) {
            ui.add(row, label, 0);
            ui.add(row, number, 2);
        } else {
            ui.flex(row, label, 0);
            number.setGravity(Gravity.END);
            row.addView(number);
        }
        ui.add(parent, row, parent.getChildCount() == 0 ? 0 : 10);
    }
}
