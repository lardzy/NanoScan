package com.gttcgf.nanoscan.screening;

import android.app.Instrumentation;
import android.content.Context;
import static com.gttcgf.nanoscan.VisualChecks.screenshot;
import android.content.Intent;
import android.os.SystemClock;
import android.view.View;
import android.view.inspector.WindowInspector;
import android.widget.EditText;
import android.widget.TextView;

import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;

import com.gttcgf.nanoscan.DeviceDetailsActivity;
import com.gttcgf.nanoscan.DeviceItem;
import com.gttcgf.nanoscan.NirSpectralData;
import com.gttcgf.nanoscan.PredictResult;
import com.gttcgf.nanoscan.R;
import com.gttcgf.nanoscan.data.repository.DeviceRepository;
import com.gttcgf.nanoscan.data.repository.SpectralRepository;
import com.gttcgf.nanoscan.data.repository.UserSessionRepository;
import com.gttcgf.nanoscan.r210.FastScreening;
import com.gttcgf.nanoscan.r210.R210Scan;
import com.gttcgf.nanoscan.screening.SpectrumRecord.Scope;
import com.gttcgf.nanoscan.viewmodel.DeviceDetailsViewModel;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class DeviceLibraryTest {
    private final Instrumentation runner = InstrumentationRegistry.getInstrumentation();
    private final Context context = runner.getTargetContext();
    private final String token = UUID.randomUUID().toString();
    private final String mac = "02:00:00:00:" + token.substring(0, 2) + ":" + token.substring(2, 4);
    private final String account = new UserSessionRepository(context).getCurrentSession().getPhoneNumber();
    private final DeviceItem device = new DeviceItem(account, 0, "NIR-R210", "NIR-R210", mac, "");
    private final RecordStore store = new RecordStore(context.getNoBackupFilesDir(), account);

    private void waitFor(ActivityScenario<DeviceDetailsActivity> scenario, String description,
                         Predicate<DeviceDetailsActivity> condition) {
        long deadline = SystemClock.elapsedRealtime() + 8000;
        AtomicBoolean ready = new AtomicBoolean();
        do {
            runner.waitForIdleSync();
            scenario.onActivity(a -> ready.set(condition.test(a)));
            if (ready.get()) return;
            SystemClock.sleep(40);
        } while (SystemClock.elapsedRealtime() < deadline);
        fail(description);
    }

    private void menu(ActivityScenario<DeviceDetailsActivity> scenario, int action, boolean recreate) throws IOException {
        scenario.onActivity(host -> assertTrue(host.findViewById(R.id.imageButton_menu).performClick()));
        if (recreate) scenario.recreate();
        waitFor(scenario, "menu not shown", host -> host.getSupportFragmentManager().findFragmentByTag("device.menu") != null);
        if (recreate) screenshot("library-menu");
        scenario.onActivity(host -> {
            View menu = host.getSupportFragmentManager().findFragmentByTag("device.menu").requireView();
            assertTrue(menu.findViewById(action).performClick());
        });
        runner.waitForIdleSync();
    }

    private void dialogButton(ActivityScenario<DeviceDetailsActivity> scenario, int action) {
        waitFor(scenario, "missing confirmation", host -> {
            for (View root : WindowInspector.getGlobalWindowViews()) {
                View button = root.findViewById(action);
                if (button != null && button.isShown()) return button.performClick();
            }
            return false;
        });
    }

    private DeviceDetailsViewModel details(DeviceDetailsActivity host) {
        return new ViewModelProvider(host).get(DeviceDetailsViewModel.class);
    }

    private RecyclerView list(DeviceDetailsActivity host) {
        return host.findViewById(R.id.rv_recent_spectral_data_list);
    }

    private void filter(ActivityScenario<DeviceDetailsActivity> scenario, String term, int count) {
        scenario.onActivity(a -> ((EditText) a.findViewById(R.id.search_query)).setText(term));
        waitFor(scenario, "filter: " + term, a -> list(a).getAdapter().getItemCount() == count);
    }

    private View first(DeviceDetailsActivity host) {
        RecyclerView.ViewHolder holder = list(host).findViewHolderForAdapterPosition(0);
        return holder == null ? null : holder.itemView;
    }

    private R210Scan example(int index) throws IOException {
        try (InputStream in = context.getAssets().open("r210/examples/column-0" + index + ".csv")) {
            return R210Scan.read(in);
        }
    }

    @Test @SdkSuppress(minSdkVersion = 29)
    public void menuSearchPreviewAndConfirmedDelete() throws Exception {
        new DeviceRepository(context).saveDeviceLocalStatus(mac, 85, 22, 50, "8hr 31min 40sec", "2026-12-23 10:25:14");
        Intent intent = new Intent(context, DeviceDetailsActivity.class).putExtra("deviceItem", device);
        try (ActivityScenario<DeviceDetailsActivity> scenario = ActivityScenario.launch(intent)) {
            waitFor(scenario, "empty device", a -> a.findViewById(R.id.empty_state).isShown());
            screenshot("library-empty");
            menu(scenario, R.id.menu_reference, false);
            screenshot("library-warning");
            dialogButton(scenario, android.R.id.button2);
            menu(scenario, R.id.menu_forget, false);
            dialogButton(scenario, android.R.id.button2);
            menu(scenario, R.id.menu_info, false);
            screenshot("library-editor");
            dialogButton(scenario, android.R.id.button2);

            FastScreening engine = new FastScreening(file -> context.getAssets().open("r210/" + file));
            Sample pair = new Sample(Sample.Source.DEVICE, "面料 A-210", Arrays.asList(example(1), example(2)),
                    Arrays.asList(token, "反面"), 0, Sample.deviceKey(mac));
            FastScreening.Result result = engine.analyze(pair.scans, pair.given);
            store.save(new Sample(Sample.Source.DEVICE, "测试台 B", pair.scans, pair.labels, 0, Sample.deviceKey("B")), result);
            store.save(new Sample(Sample.Source.FILE, "导入样品 C", pair.scans, pair.labels, 0), result);
            store.save(pair, result);
            scenario.onActivity(a -> a.findViewById(R.id.refresh).performClick());
            waitFor(scenario, "only matching device", a -> first(a) != null && list(a).getAdapter().getItemCount() == 1);
            screenshot("library-home");
            menu(scenario, R.id.menu_search, true);
            waitFor(scenario, "search not opened", a -> a.findViewById(R.id.search_query).isShown()
                    && list(a).getAdapter().getItemCount() >= 3);
            filter(scenario, token, 3);
            scenario.onActivity(a -> a.findViewById(R.id.scope_unassigned).performClick());
            waitFor(scenario, "unassigned scope", a -> list(a).getAdapter().getItemCount() == 1
                    && details(a).getRecords().getValue().get(0).name.equals("导入样品 C"));
            scenario.onActivity(a -> a.findViewById(R.id.scope_all).performClick());
            filter(scenario, "Hadamard " + token, 0);
            waitFor(scenario, "no matches", a -> a.findViewById(R.id.empty_state).isShown());
            scenario.onActivity(a -> a.findViewById(R.id.clear_filters).performClick());
            waitFor(scenario, "clear filters", a -> list(a).getAdapter().getItemCount() >= 3);
            screenshot("library-search");
            filter(scenario, "A210 column " + result.combined.components.get(0).fiber, 1);
            scenario.recreate();
            waitFor(scenario, "restored filter", a -> a.findViewById(R.id.search_query).isShown()
                    && list(a).getAdapter().getItemCount() == 1 && first(a) != null);
            screenshot("library-filter");
            scenario.onActivity(a -> assertTrue(first(a).performClick()));
            waitFor(scenario, "paired result", a -> {
                ScreeningViewModel.State state = new ViewModelProvider(a).get(ScreeningViewModel.class).snapshot();
                return state.saved && state.result != null && state.sample.size() == 2
                        && state.sample.name.equals(pair.name) && state.sample.deviceId.equals(pair.deviceId);
            });
            screenshot("library-result");
            scenario.onActivity(host -> host.getSupportFragmentManager().findFragmentByTag("r210.screen")
                    .requireView().findViewById(R.id.history).performClick());
            waitFor(scenario, "history item", host -> {
                for (View root : WindowInspector.getGlobalWindowViews()) {
                    View item = root.findViewById(R.id.record_title);
                    if (item != null && item.isShown()) return true;
                }
                return false;
            });
            screenshot("library-history");
            dialogButton(scenario, android.R.id.button2);
            runner.waitForIdleSync();
            scenario.onActivity(a -> ((DialogFragment) a.getSupportFragmentManager().findFragmentByTag("r210.screen")).dismiss());
            waitFor(scenario, "back to results", a -> !details(a).getUiState().getValue().isLoading() && first(a) != null);
            scenario.onActivity(a -> assertTrue(first(a).performLongClick()));
            dialogButton(scenario, android.R.id.button2);
            assertEquals(3, store.list().stream().filter(e -> e.terms.contains(token)).count());
            scenario.onActivity(a -> assertTrue(first(a).performLongClick()));
            dialogButton(scenario, android.R.id.button1);
            waitFor(scenario, "deleted result", a -> list(a).getAdapter().getItemCount() == 0);
            assertEquals(2, store.list().stream().filter(e -> e.terms.contains(token)).count());
            scenario.onActivity(a -> a.getOnBackPressedDispatcher().onBackPressed());
            waitFor(scenario, "return to device", a -> a.findViewById(R.id.device_details_layout).isShown());
        } finally {
            for (RecordStore.Entry entry : store.list()) if (entry.terms.contains(token)) store.delete(entry);
            context.deleteSharedPreferences(mac);
        }
    }

    @Test public void legacyIndexesDoNotLeakBetweenInstruments() {
        SpectralRepository repository = new SpectralRepository(context);
        String other = "02:01:00:00:00:02";
        String user = "test-" + token;
        DeviceItem second = new DeviceItem(user, 0, "另一台", "R210", other, "");
        List<DeviceItem> devices = Arrays.asList(device, second);
        try {
            for (String id : Arrays.asList(mac, other)) {
                NirSpectralData data = new NirSpectralData(id, new ArrayList<>(), new ArrayList<>(),
                        new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), token);
                data.setPredictResults(Collections.singletonList(new PredictResult("棉", 100, token)));
                assertTrue(repository.saveSpectrum(user, data));
                assertFalse(repository.saveSpectrum(user, data));
            }
            List<SpectrumRecord> records = repository.records(user, device, devices);
            assertEquals(2, records.size());
            List<SpectrumRecord> selected = SpectrumRecord.filter(records, Scope.CURRENT, "旧版 棉");
            assertEquals(1, selected.size());
            assertTrue(repository.deleteSpectralRecord(user, selected.get(0)));
            assertEquals(0, repository.loadSpectralIndex(user, mac).size());
            assertEquals(1, repository.loadSpectralIndex(user, other).size());
            assertTrue(repository.records(user + "-other", device, devices).isEmpty());
        } finally {
            for (SpectrumRecord row : repository.records(user, device, devices)) repository.deleteSpectralRecord(user, row);
            for (String id : Arrays.asList(mac, other)) context.deleteFile(context.getString(R.string.file_userSpectralFileMap, user, id));
            new File(context.getFilesDir(), user).delete();
        }
    }
}
