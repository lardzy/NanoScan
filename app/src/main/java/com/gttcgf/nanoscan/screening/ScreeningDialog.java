package com.gttcgf.nanoscan.screening;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;

import com.gttcgf.nanoscan.ui.OpticDialogs;
import com.gttcgf.nanoscan.R;
import com.gttcgf.nanoscan.databinding.DialogScreeningBinding;
import com.gttcgf.nanoscan.r210.R210Scan;
import com.gttcgf.nanoscan.r210.Report;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.function.Consumer;
import java.util.List;
import java.util.Locale;

/** Shared full-screen surface for offline files and the live instrument. */
public final class ScreeningDialog extends DialogFragment implements ScreeningPanel.Actions {
    private static final String TAG = "r210.screen";
    private ScreeningViewModel vm;
    private ScreeningPanel panel;
    private int selected;
    private final ActivityResultLauncher<String[]> picker = registerForActivityResult(
            new ActivityResultContracts.OpenMultipleDocuments(), uris -> {
                if (uris.isEmpty()) return;
                selected = 0;
                if (uris.size() == 1 && vm.pointCount() == 0) vm.files(uris);
                else ask(false, "合并同一样品", "此次选择 " + uris.size() + " 条，合计 " + (vm.pointCount() + uris.size())
                        + " 条。请确认来自同一块面料、同一扫描模式。", "合并分析", () -> vm.files(uris));
            });
    private final ActivityResultLauncher<String> exporter = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/zip"), this::onExport);

    public interface Instrument {
        void prepareNextMeasurement(boolean sameSample);
    }

    public interface Library {
        List<SpectrumRecord> savedSpectra();
    }

    public static final String RECORDS_CHANGED = "screening.records.changed";

    public static void preview(FragmentActivity host, SpectrumRecord row) {
        if (row.isQuick()) open(host, model -> model.open(row.entry));
    }

    public static void predict(FragmentActivity host, SpectrumRecord row) {
        if (row.isQuick()) {
            preview(host, row);
            return;
        }
        if (row.captureMode == null) {
            // Older server records did not store mode. The shape or filename cannot identify it.
            OpticDialogs.choose(host, R.string.library_mode_title, -1,
                    new OpticDialogs.Choice(R.drawable.optic_wave, R.string.library_mode_column,
                            "仅当原始记录来自 NIR-R210 的 Column 模式时选择。",
                            () -> open(host, model -> model.recorded(row, R210Scan.Mode.Column, false))),
                    new OpticDialogs.Choice(R.drawable.optic_layers, R.string.library_mode_hadamard,
                            "仅当原始记录来自 NIR-R210 的 Hadamard 模式时选择。不确定请取消。",
                            () -> open(host, model -> model.recorded(row, R210Scan.Mode.Hadamard, false))));
            return;
        }
        Runnable start = () -> open(host, model -> model.recorded(row, null, false));
        if (!row.knownR210 && !row.captureMode.isEmpty()) {
            OpticDialogs.alert(host).setTitle("确认仪器型号")
                    .setMessage("无法从设备名称确认型号。请仅在「" + row.name + "」由 NIR-R210 采集时继续。")
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton("确认并预测", (d, w) -> start.run()).show();
        } else start.run();
    }

    private static void open(FragmentActivity host, Consumer<ScreeningViewModel> load) {
        ScreeningViewModel model = new ViewModelProvider(host).get(ScreeningViewModel.class);
        if (model.busy() || host.getSupportFragmentManager().findFragmentByTag(TAG) != null) return;
        Runnable open = () -> {
            if (host.isFinishing() || host.getSupportFragmentManager().isStateSaved() || model.busy()) return;
            load.accept(model);
            showOn(host);
        };
        ScreeningViewModel.State old = model.snapshot();
        // An automatic single-point result is reproducible from the original file.
        // Confirm before losing edits or a manually assembled multi-point draft.
        boolean unchanged = host instanceof Library && old.sample != null &&
                old.sample.source == Sample.Source.DEVICE && old.sample.size() == 1 && old.sample.given == 0;
        if (!unchanged && old.sample != null && !old.saved && old.sample.source != Sample.Source.EXAMPLE) {
            OpticDialogs.warning(host).setTitle("当前样品尚未保存")
                    .setMessage("继续打开其他记录会放弃当前草稿。")
                    .setNegativeButton("返回草稿", (dialog, which) -> showOn(host))
                    .setPositiveButton("继续打开", (dialog, which) -> open.run()).show();
        } else open.run();
    }

    @Override public void onDismiss(@NonNull android.content.DialogInterface dialog) {
        if (isAdded()) getParentFragmentManager().setFragmentResult(RECORDS_CHANGED, new Bundle());
        super.onDismiss(dialog);
    }

    public static void showHistoryOn(FragmentActivity host) {
        showOn(host);
        if (host.getSupportFragmentManager().findFragmentByTag(TAG) instanceof ScreeningDialog) {
            new ViewModelProvider(host).get(ScreeningViewModel.class).showHistory();
        }
    }

    public static void showOn(FragmentActivity host) {
        FragmentManager manager = host.getSupportFragmentManager();
        if (!manager.isStateSaved() && manager.findFragmentByTag(TAG) == null && !host.isFinishing()) {
            new ScreeningDialog().showNow(manager, TAG);
        }
    }

    @Override public void onCreate(@Nullable Bundle saved) {
        super.onCreate(saved);
        setStyle(STYLE_NORMAL, R.style.ScreeningFullScreen);
        vm = new ViewModelProvider(requireActivity()).get(ScreeningViewModel.class);
        if (saved != null) selected = saved.getInt("point");
    }

    @Override public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("point", selected);
    }

    @Override public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup parent, Bundle saved) {
        DialogScreeningBinding binding = DialogScreeningBinding.inflate(inflater, parent, false);
        panel = new ScreeningPanel(binding, this, instrument(), requireActivity() instanceof Library);
        binding.back.setOnClickListener(v -> dismiss());
        binding.history.setOnClickListener(v -> vm.showHistory());
        binding.save.setOnClickListener(v -> save());
        return binding.getRoot();
    }

    @Override public void onViewCreated(@NonNull View view, Bundle state) {
        vm.state().observe(getViewLifecycleOwner(), update -> {
            if (requireActivity() instanceof Library) setCancelable(!vm.busy());
            if (selected > vm.pointCount() || vm.pointCount() < 2) selected = 0;
            panel.show(update, selected);
        });
        vm.messages().observe(getViewLifecycleOwner(), event -> {
            ScreeningViewModel.Notice notice = event.getContentIfNotHandled();
            if (notice == null) return;
            // Never leave the previous sample visible as the result of a failed card tap.
            if (notice.returnToLibrary) dismiss();
            OpticDialogs.alert(requireContext()).setTitle(notice.returnToLibrary ? "无法预测这条光谱" : "快速筛查")
                    .setMessage(notice.text).setPositiveButton("知道了", null).show();
        });
        vm.history().observe(getViewLifecycleOwner(), event -> {
            List<RecordStore.Entry> entries = event.getContentIfNotHandled();
            if (entries != null) history(entries);
        });
    }

    @Override public void onDestroyView() {
        panel = null;
        super.onDestroyView();
    }

    @Override public void onConfigurationChanged(@NonNull Configuration config) {
        super.onConfigurationChanged(config);
        if (panel != null) panel.show(vm.snapshot(), selected);
    }

    private boolean instrument() { return requireActivity() instanceof Instrument; }

    private void ask(boolean destructive, String title, String message, String yes, Runnable action) {
        (destructive ? OpticDialogs.warning(requireContext()) : OpticDialogs.alert(requireContext()))
                .setTitle(title).setMessage(message)
                .setNegativeButton("取消", null).setPositiveButton(yes, (dialog, which) -> action.run()).show();
    }

    private void toast(String text) { Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show(); }

    private void save() {
        Sample sample = vm.snapshot().sample;
        if (sample == null || vm.busy()) return;
        String timestamp = new SimpleDateFormat("MM-dd HHmmss", Locale.ROOT).format(new Date());
        boolean copy = requireActivity() instanceof Library && sample.source == Sample.Source.DEVICE;
        String title = getString(R.string.screening_save_as, sample.name, timestamp);
        if (title.length() > 64) title = sample.name;
        OpticDialogs.sampleName(requireContext(), copy ? "另存预测结果" : "保存到本机",
                copy ? "将结果和 " + sample.size() + " 条光谱存为新的筛查记录，原始记录保持不变。"
                        : "保存整布结果与 " + sample.size() + " 条原始光谱。可在首页「筛查记录」中查看。",
                title, vm::save);
    }

    private void history(List<RecordStore.Entry> list) {
        ScreeningDialogs.history(requireContext(), list, entry -> replaceDraft(() -> {
            selected = 0;
            vm.open(entry);
        }));
    }

    private void replaceDraft(Runnable action) {
        ScreeningViewModel.State s = vm.snapshot();
        if (s.sample != null && !s.saved && s.sample.source != Sample.Source.EXAMPLE) {
            ask(true, "离开当前样品", "当前样品尚未保存，继续将放弃本次草稿。", "继续", action);
        } else action.run();
    }

    @Override public void files() {
        // Vendor file managers sometimes advertise CSV as application/octet-stream.
        picker.launch(new String[]{"*/*"});
    }

    @Override public void example(R210Scan.Mode mode, boolean pair) {
        selected = 0;
        vm.example(mode, pair);
    }

    @Override public void chooseFibers() {
        Sample sample = vm.snapshot().sample;
        if (sample == null || vm.busy()) return;
        ScreeningDialogs.fibers(requireContext(), sample.given, mask -> {
            selected = 0;
            vm.setGiven(mask);
        });
    }

    @Override public void select(int index) {
        if (vm.busy()) return;
        selected = index;
        panel.show(vm.snapshot(), index);
    }

    @Override public void details(Report report) {
        ScreeningDialogs.quality(requireContext(), report);
    }

    @Override public void remove(int index) {
        ask(true, "移除测点 " + (index + 1), vm.pointCount() == 1 ? "这会清空当前样品的草稿。" : "将使用剩余测点重新筛查，已保存的记录不变。",
                "移除", () -> {
                    selected = 0;
                    vm.remove(index);
                    if (instrument() && vm.pointCount() == 0) {
                        ((Instrument) requireActivity()).prepareNextMeasurement(false);
                        dismiss();
                    }
                });
    }

    @Override public void nextSample() {
        if (requireActivity() instanceof Library && vm.deviceSample()) {
            dismiss();
            return;
        }
        replaceDraft(() -> {
            selected = 0;
            vm.clear();
            if (instrument()) {
                ((Instrument) requireActivity()).prepareNextMeasurement(false);
                dismiss();
            }
        });
    }

    @Override public void appendMeasurement() {
        ((Instrument) requireActivity()).prepareNextMeasurement(true);
        dismiss();
    }

    @Override public void appendRecord() {
        Sample sample = vm.snapshot().sample;
        if (vm.busy() || sample == null || !(requireActivity() instanceof Library)) return;
        List<SpectrumRecord> candidates = RecordedScan.candidates(sample, ((Library) requireActivity()).savedSpectra());
        ScreeningDialogs.points(requireContext(), candidates, row ->
                ask(false, "合并同一样品", "将「" + row.name + "」作为第 " + (sample.size() + 1)
                        + " 个测点加入「" + sample.name + "」。请确认来自同一块面料。",
                        "合并预测", () -> {
                            if (vm.snapshot().sample != sample) return;
                            selected = 0;
                            vm.recorded(row, null, true);
                        }));
    }

    @Override public void export() {
        String name = vm.snapshot().sample.name.replaceAll("[\\\\/:*?\"<>|]", "_");
        exporter.launch(name + "-R210.zip");
    }

    private void onExport(Uri uri) { if (uri != null) vm.export(uri); }

    @Override public void copy() {
        ClipboardManager clipboard = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        ScreeningViewModel.State s = vm.snapshot();
        clipboard.setPrimaryClip(ClipData.newPlainText("NanoScan", RecordStore.describe(s.sample, s.result)));
        toast("已复制整份报告");
    }
}
