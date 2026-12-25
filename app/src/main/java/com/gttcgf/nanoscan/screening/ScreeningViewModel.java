package com.gttcgf.nanoscan.screening;

import android.app.Application;
import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.MutableLiveData;

import com.gttcgf.nanoscan.data.repository.UserSessionRepository;
import com.gttcgf.nanoscan.NirSpectralData;
import com.gttcgf.nanoscan.tools.SpectralDataUtils;
import com.gttcgf.nanoscan.r210.FastScreening;
import com.gttcgf.nanoscan.r210.R210Scan;
import com.gttcgf.nanoscan.ui.common.UiEvent;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One draft per host activity. Only a completed, validated operation can replace it. */
public final class ScreeningViewModel extends AndroidViewModel {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final DateTimeFormatter CAPTURE_TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS", Locale.ROOT);
    // Accessed exclusively on WORKER. Contains no scans or account state.
    private static FastScreening engine;

    static final class State {
        final Sample sample;
        final FastScreening.Result result;
        final boolean saved;
        final String progress;

        State(Sample sample, FastScreening.Result result, boolean saved, String progress) {
            this.sample = sample;
            this.result = result;
            this.saved = saved;
            this.progress = progress;
        }
    }

    private static final State EMPTY = new State(null, null, false, null);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final MutableLiveData<State> current = new MutableLiveData<>(EMPTY);
    static final class Notice {
        final String text;
        final boolean returnToLibrary;

        Notice(String text, boolean returnToLibrary) {
            this.text = text;
            this.returnToLibrary = returnToLibrary;
        }
    }

    private final MutableLiveData<UiEvent<Notice>> messages = new MutableLiveData<>();
    private final MutableLiveData<UiEvent<List<RecordStore.Entry>>> history = new MutableLiveData<>();
    private final RecordStore store;
    private final String account;
    private boolean cleared;

    public ScreeningViewModel(@NonNull Application app) {
        super(app);
        account = new UserSessionRepository(app).getCurrentSession().getPhoneNumber();
        store = new RecordStore(app.getNoBackupFilesDir(), account);
    }

    LiveData<State> state() { return current; }
    LiveData<UiEvent<Notice>> messages() { return messages; }
    LiveData<UiEvent<List<RecordStore.Entry>>> history() { return history; }
    State snapshot() { return current.getValue(); }
    public boolean busy() { return snapshot().progress != null; }
    public int pointCount() { return snapshot().sample == null ? 0 : snapshot().sample.size(); }
    public boolean deviceSample() { return pointCount() > 0 && snapshot().sample.source == Sample.Source.DEVICE; }
    public void observeStatus(LifecycleOwner host, Runnable listener) {
        current.observe(host, ignored -> listener.run());
    }

    private interface Work { State execute() throws IOException; }

    private void run(String progress, Work work) {
        run(progress, false, work);
    }

    private void run(String progress, boolean openingRecord, Work work) {
        if (busy()) return;
        State previous = snapshot();
        current.setValue(new State(previous.sample, previous.result, previous.saved, progress));
        WORKER.execute(() -> {
            try {
                State next = work.execute();
                main.post(() -> { if (!cleared) current.setValue(next); });
            } catch (IOException | RuntimeException failure) {
                String detail = failure instanceof IllegalArgumentException || failure instanceof IOException
                        ? failure.getMessage() : null;
                main.post(() -> {
                    if (cleared) return;
                    current.setValue(previous);
                    String reason = detail == null ? "操作失败，请核对文件和仪器状态" : detail;
                    if (previous.result != null) reason += "\n已保留上一次结果。";
                    messages.setValue(new UiEvent<>(new Notice(reason, openingRecord)));
                });
            }
        });
    }

    private State analyze(Sample sample, boolean saved) throws IOException {
        Application app = getApplication();
        if (engine == null) engine = new FastScreening(name -> app.getAssets().open("r210/" + name));
        return new State(sample, engine.analyze(sample.scans, sample.given), saved, null);
    }

    public void device(R210Scan scan, boolean append) {
        device(scan, append, null);
    }

    public void device(R210Scan scan, boolean append, String mac) {
        Sample previous = snapshot().sample;
        String device = Sample.deviceKey(mac);
        // The point index changes after a removal. Keep its recording time stable in the chart and export.
        String label = "采集于 " + LocalTime.now().format(CAPTURE_TIME);
        run("正在本机分析光谱…", () -> {
            List<R210Scan> scans = Collections.singletonList(scan);
            List<String> names = Collections.singletonList(label);
            if (append && previous == null) throw new IllegalArgumentException("原样品已关闭，请重新采集");
            Sample sample = append ? previous.append(Sample.Source.DEVICE, scans, names, device)
                    : new Sample(Sample.Source.DEVICE, "仪器样品", scans, names, 0, device);
            return analyze(sample, false);
        });
    }

    void example(R210Scan.Mode mode, boolean pair) {
        Sample previous = snapshot().sample;
        run("正在分析示例光谱…", () -> {
            List<R210Scan> scans = new ArrayList<>();
            List<String> names = new ArrayList<>();
            for (int i = 1; i <= (pair ? 2 : 1); i++) {
                String file = mode.name().toLowerCase(Locale.ROOT) + "-0" + i + ".csv";
                try (InputStream in = getApplication().getAssets().open("r210/examples/" + file)) {
                    scans.add(R210Scan.read(in));
                    names.add(file);
                }
            }
            int given = previous != null && previous.source == Sample.Source.EXAMPLE ? previous.given : 0;
            return analyze(new Sample(Sample.Source.EXAMPLE, mode.name() + " 示例", scans, names, given), false);
        });
    }

    void files(List<Uri> uris) {
        if (uris.isEmpty()) return;
        Sample previous = snapshot().sample;
        run("正在读取 " + uris.size() + " 条光谱…", () -> {
            ContentResolver resolver = getApplication().getContentResolver();
            List<R210Scan> scans = new ArrayList<>();
            List<String> labels = new ArrayList<>();
            for (Uri uri : uris) {
                String name = filename(resolver, uri);
                try (InputStream in = resolver.openInputStream(uri)) {
                    scans.add(R210Scan.read(in));
                    labels.add(name);
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException(name + "\n" + e.getMessage());
                }
            }
            Sample sample = previous == null
                    ? new Sample(Sample.Source.FILE, "导入样品", scans, labels, 0)
                    : previous.append(Sample.Source.FILE, scans, labels);
            return analyze(sample, false);
        });
    }

    private static String filename(ContentResolver resolver, Uri uri) {
        try (Cursor c = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getString(0);
        } catch (RuntimeException ignored) {
            // A document provider can permit reading and omit the display name.
        }
        return "导入光谱.csv";
    }

    void remove(int index) {
        Sample sample = snapshot().sample;
        if (sample.size() == 1) clear();
        else run("正在重新分析…", () -> analyze(sample.without(index), false));
    }

    void setGiven(int mask) {
        Sample sample = snapshot().sample;
        if (sample.given != mask) run("正在重新分析…", () -> analyze(sample.withGiven(mask), false));
    }

    void save(String title) {
        State state = snapshot();
        run("正在保存到本机…", () -> {
            Sample sample = state.sample.named(title);
            store.save(sample, state.result);
            return new State(sample, state.result, true, null);
        });
    }

    void showHistory() {
        WORKER.execute(() -> {
            List<RecordStore.Entry> entries = store.list();
            main.post(() -> { if (!cleared) history.setValue(new UiEvent<>(entries)); });
        });
    }

    void open(RecordStore.Entry entry) {
        run("正在读取本机记录…", () -> analyze(store.open(entry), true));
    }

    void recorded(SpectrumRecord row, R210Scan.Mode confirmed, boolean append) {
        Sample previous = snapshot().sample;
        run("正在本机预测光谱…", !append, () -> {
            Application app = getApplication();
            if (account.isEmpty() || !account.equals(new UserSessionRepository(app).getCurrentSession().getPhoneNumber())) {
                throw new IllegalArgumentException("当前账号已更改，请重新打开仪器记录。");
            }
            NirSpectralData data = SpectralDataUtils.readNirSpectralDataFromFile(app, account, row.legacyFile);
            R210Scan scan = RecordedScan.read(row, data, confirmed);
            String device = Sample.deviceKey(row.legacyMac);
            List<R210Scan> point = Collections.singletonList(scan);
            List<String> labels = Collections.singletonList(row.pointLabel());
            if (append && previous == null) throw new IllegalArgumentException("请先选择第一个测点。");
            Sample sample = append ? previous.append(Sample.Source.DEVICE, point, labels, device)
                    : new Sample(Sample.Source.DEVICE, row.name, point, labels, 0, device);
            return analyze(sample, false);
        });
    }

    void export(Uri target) {
        State state = snapshot();
        if (target == null || state.sample == null) return;
        run("正在导出测点及报告…", () -> {
            RecordStore.write(getApplication().getContentResolver().openOutputStream(target), state.sample, state.result);
            main.post(() -> { if (!cleared) messages.setValue(new UiEvent<>(new Notice("光谱和报告已导出", false))); });
            return state;
        });
    }

    void clear() { if (!busy()) current.setValue(EMPTY); }

    @Override protected void onCleared() { cleared = true; }
}
