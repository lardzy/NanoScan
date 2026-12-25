package com.gttcgf.nanoscan.screening;

import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.View;
import android.os.Bundle;
import android.os.SystemClock;
import android.widget.EditText;
import androidx.annotation.RequiresApi;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.filters.SdkSuppress;
import androidx.viewpager2.widget.ViewPager2;
import android.widget.TextView;

import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.MonitoringInstrumentation;
import androidx.test.runner.intercepting.SingleActivityFactory;

import com.ISCSDK.ISCNIRScanSDK;
import com.gttcgf.nanoscan.DeviceItem;
import com.gttcgf.nanoscan.GeneralMessageDialogFragment;
import com.gttcgf.nanoscan.R;
import com.gttcgf.nanoscan.SpectralPreviewDialogFragment;
import com.gttcgf.nanoscan.data.repository.SpectralRepository;
import com.gttcgf.nanoscan.tools.SpectralDataUtils;
import java.util.Collections;
import java.util.List;
import com.gttcgf.nanoscan.ScanViewActivity;
import com.gttcgf.nanoscan.r210.R210Scan;
import com.gttcgf.nanoscan.sdk.ScanSdkRepository;
import com.gttcgf.nanoscan.ui.OpticalView;
import com.gttcgf.nanoscan.ui.SyncStyle;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static com.gttcgf.nanoscan.VisualChecks.*;
import static org.junit.Assert.*;

/** Exercises the actual scan activity on an isolated emulator. Only the BLE transport is simulated. */
@RunWith(AndroidJUnit4.class)
public final class CaptureFlowTest {
    @org.junit.Rule public final SdkState sdkState = new SdkState();

    private final MonitoringInstrumentation runner =
            (MonitoringInstrumentation) InstrumentationRegistry.getInstrumentation();
    private final Context context = runner.getTargetContext();

    private static final class Transport extends ScanSdkRepository {
        private final LocalBroadcastManager broadcasts;
        private final ISCNIRScanSDK.ScanResults[] sequence;
        int count;
        boolean holdStatus;

        Transport(Context app, ISCNIRScanSDK.ScanResults[] sequence) {
            super(app);
            this.sequence = sequence;
            broadcasts = LocalBroadcastManager.getInstance(app);
        }

        @Override public void bindService(Context c, ServiceConnection sc) {}
        @Override public void unbindService(Context c, ServiceConnection sc) {}
        @Override public void setPhysicalButton(ISCNIRScanSDK.PhysicalButton state) {}

        @Override public void startScan() {
            ISCNIRScanSDK.ScanResults data = sequence[count++];
            ISCNIRScanSDK.Interpret_wavelength = data.getWavelength();
            ISCNIRScanSDK.Interpret_intensity = data.getIntensity();
            ISCNIRScanSDK.Interpret_uncalibratedIntensity = data.getUncalibratedIntensity();
            ISCNIRScanSDK.Interpret_length = data.getLength();
            ISCNIRScanSDK.ScanConfigInfo.configName = "Column 1".getBytes(StandardCharsets.UTF_8);
            ISCNIRScanSDK.ScanConfigInfo.numSections = new byte[]{1};
            ISCNIRScanSDK.ScanConfigInfo.sectionScanType = new byte[]{0};
            ISCNIRScanSDK.ScanConfigInfo.sectionNumPatterns = new int[]{228};
            ISCNIRScanSDK.ScanConfigInfo.sectionNumRepeats = new int[]{6};
            Runnable deliver = () -> broadcasts.sendBroadcast(new Intent(ISCNIRScanSDK.SCAN_DATA));
            if (previewMotion() || captureLayout()) new android.os.Handler(android.os.Looper.getMainLooper())
                    .postDelayed(deliver, previewMotion() ? 3400 : 2100);
            else deliver.run();
        }

        @Override public void getDeviceStatus() {
            if (holdStatus) return;
            broadcasts.sendBroadcast(new Intent(ISCNIRScanSDK.ACTION_STATUS)
                    .putExtra(ISCNIRScanSDK.EXTRA_BATT, 90)
                    .putExtra(ISCNIRScanSDK.EXTRA_ERR_BYTE, new byte[20])
                    .putExtra(ISCNIRScanSDK.EXTRA_DEV_STATUS_BYTE, new byte[4]));
        }
    }

    private void scan(ActivityScenario<ScanViewActivity> activity, int count) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        activity.onActivity(host -> {
            ScreeningViewModel vm = new ViewModelProvider(host).get(ScreeningViewModel.class);
            vm.state().observe(host, s -> {
                if (s.progress == null && s.result != null && s.result.combined.count == count) done.countDown();
            });
        });
        activity.onActivity(host -> {
            View start = host.findViewById(R.id.start_scan_button);
            assertTrue(start.isEnabled() && start.isShown() && start.performClick());
            assertFalse(start.isEnabled());
            assertTrue(host.findViewById(R.id.motion_panel).isShown());
            assertFalse(host.findViewById(R.id.scan_charts).isShown());
        });
        if (captureLayout()) {
            android.os.SystemClock.sleep(850);
            screenshot("capturing" + count);
        }
        assertTrue("No result after the device status callback", done.await(12, TimeUnit.SECONDS));
        runner.waitForIdleSync();
    }

    // Query the actual fragment window. This also runs on API 36.1 where the
    // older Espresso event injector references a removed platform method.
    private void reportView(ActivityScenario<ScanViewActivity> activity, String text, boolean click) {
        runner.waitForIdleSync();
        activity.onActivity(host -> {
            DialogFragment screen = (DialogFragment) host.getSupportFragmentManager().findFragmentByTag("r210.screen");
            assertNotNull(screen);
            ArrayList<View> results = new ArrayList<>();
            screen.requireView().findViewsWithText(results, text, View.FIND_VIEWS_WITH_TEXT);
            for (View view : results) {
                if (view instanceof TextView && text.contentEquals(((TextView) view).getText())
                        && view.isShown() && view.getGlobalVisibleRect(new Rect())) {
                    if (click) assertTrue(view.isEnabled() && view.performClick());
                    return;
                }
            }
            fail("Missing result field " + text);
        });
        runner.waitForIdleSync();
    }

    @Test public void savedSyncStyleReachesCalibrationAndReady() throws Exception {
        SyncStyleSnapshot previous = new SyncStyleSnapshot(context);
        SyncStyle selected = "A".equals(InstrumentationRegistry.getArguments().getString("syncStyle"))
                ? SyncStyle.BEAM : SyncStyle.ORBIT;
        selected.apply(context);
        Transport transport = new Transport(context, new ISCNIRScanSDK.ScanResults[0]);
        interceptTransport(transport);
        try (ActivityScenario<ScanViewActivity> page = ActivityScenario.launch(scanIntent())) {
            page.onActivity(host -> {
                OpticalView view = host.findViewById(R.id.optics);
                assertEquals(selected, view.getSyncStyle());
            });
            connect(page, transport);
            assertEquals(0, transport.count);
        } finally {
            runner.useDefaultInterceptingActivityFactory();
            previous.restore();
        }
    }

    @Test public void twoScansThroughBroadcastsAndExplicitAppend() throws Exception {
        verifyPair(false, false);
    }

    @Test public void interruptedServiceShowsOnlyOneErrorAndWaitsForAcknowledgement() throws Exception {
        java.util.concurrent.atomic.AtomicInteger bindings = new java.util.concurrent.atomic.AtomicInteger();
        ScanSdkRepository interrupted = new ScanSdkRepository(context) {
            @Override public void bindService(Context context, ServiceConnection connection) {
                bindings.incrementAndGet();
                connection.onNullBinding(null);
                connection.onServiceDisconnected(null);
            }
            @Override public void unbindService(Context context, ServiceConnection connection) {}
        };
        interceptTransport(interrupted);
        try (ActivityScenario<ScanViewActivity> page = ActivityScenario.launch(scanIntent())) {
            page.recreate();
            runner.waitForIdleSync();
            page.onActivity(host -> {
                int errors = 0;
                for (Fragment fragment : host.getSupportFragmentManager().getFragments()) {
                    if (fragment instanceof GeneralMessageDialogFragment) {
                        assertTrue(((DialogFragment) fragment).requireDialog().isShowing());
                        errors++;
                    }
                }
                assertEquals(1, errors);
                assertEquals(1, bindings.get());
                assertFalse(host.findViewById(R.id.start_scan_button).isEnabled());
                assertEquals(host.getString(R.string.dialog_no_connection),
                        ((TextView) host.findViewById(R.id.transfer_title)).getText().toString());
                assertFalse(host.findViewById(R.id.transfer_track).isShown());
            });
            screenshot("service-interrupted");
            page.onActivity(host -> {
                DialogFragment error = (DialogFragment) host.getSupportFragmentManager()
                        .findFragmentByTag("scan.connection.error");
                assertTrue(error.requireView().findViewById(R.id.btn_accept).performClick());
                assertTrue(host.isFinishing());
            });
        } finally {
            runner.useDefaultInterceptingActivityFactory();
        }
    }

    private void interceptTransport(ScanSdkRepository transport) {
        runner.interceptActivityUsing(new SingleActivityFactory<ScanViewActivity>(ScanViewActivity.class) {
            @Override protected ScanViewActivity create(Intent launch) {
                return new ScanViewActivity() {
                    @Override protected ScanSdkRepository createScanSdkRepository() { return transport; }
                };
            }
        });
    }

    private Intent scanIntent() {
        return new Intent(context, ScanViewActivity.class).putExtra("deviceItem",
                new DeviceItem("test", 0, "NIR-R210", "NIR-R210", "00:00:00:00:00:01", ""));
    }

    @Test public void opticalMotionRespectsSystemSettingAndInactivePages() {
        interceptTransport(new Transport(context, new ISCNIRScanSDK.ScanResults[0]));
        try (ActivityScenario<ScanViewActivity> page = ActivityScenario.launch(scanIntent())) {
            boolean motion = android.animation.ValueAnimator.areAnimatorsEnabled();
            String expected = InstrumentationRegistry.getArguments().getString("expectMotion");
            if (expected != null) assertEquals(Boolean.parseBoolean(expected), motion);
            SystemClock.sleep(560);
            assertMoving(page, motion);
            page.onActivity(host -> {
                OpticalView optics = host.findViewById(R.id.optics);
                optics.setSyncStyle(SyncStyle.ORBIT);
                optics.setScene(OpticalView.Scene.SYNC);
            });
            SystemClock.sleep(480);
            assertMoving(page, motion);
            page.onActivity(host -> ((OpticalView) host.findViewById(R.id.optics)).setActive(false));
            assertMoving(page, false);
            page.onActivity(host -> {
                OpticalView optics = host.findViewById(R.id.optics);
                optics.setScene(OpticalView.Scene.CAPTURE);
                optics.setActive(true);
            });
            assertMoving(page, motion);
            page.onActivity(host -> {
                OpticalView optics = host.findViewById(R.id.optics);
                optics.setActive(false);
                optics.setScene(OpticalView.Scene.READY);
                optics.setActive(true);
            });
            assertMoving(page, false);
        } finally {
            runner.useDefaultInterceptingActivityFactory();
        }
    }

    // Compare only the optical surface. Clock, signals and status bar are not part of the animation.
    private void assertMoving(ActivityScenario<ScanViewActivity> page, boolean moving) {
        Bitmap first = opticalFrame(page);
        SystemClock.sleep(365);
        Bitmap second = opticalFrame(page);
        try {
            assertEquals("Unexpected change in the optical surface", !moving, first.sameAs(second));
        } finally {
            first.recycle();
            second.recycle();
        }
    }

    private Bitmap opticalFrame(ActivityScenario<ScanViewActivity> page) {
        Bitmap frame = Bitmap.createBitmap(175, 175, Bitmap.Config.ARGB_8888);
        page.onActivity(host -> {
            View view = host.findViewById(R.id.optics);
            assertTrue(view.hasWindowFocus() && view.getWidth() > 0 && view.getHeight() > 0);
            Canvas canvas = new Canvas(frame);
            canvas.scale(frame.getWidth() / (float) view.getWidth(), frame.getHeight() / (float) view.getHeight());
            view.draw(canvas);
        });
        return frame;
    }

    @Test public void lateStatusCannotAddAnUnverifiedPointAndRetryWorks() throws Exception {
        verifyPair(true, false);
    }

    @Test @SdkSuppress(minSdkVersion = 29)
    public void routeChoicesReferenceCancellationRawSaveAndPreview() throws Exception {
        verifyPair(false, true);
    }

    private void verifyPair(boolean interrupt, boolean controls) throws Exception {
        ISCNIRScanSDK.ScanResults[] data = new ISCNIRScanSDK.ScanResults[3];
        for (int i = 0; i < 2; i++) {
            try (InputStream in = context.getAssets().open("r210/examples/column-0" + (i + 1) + ".csv")) {
                data[i] = OfflineScreeningTest.sensorData(R210Scan.read(in));
            }
        }
        data[2] = data[1]; // Retry the second measurement after the lost status.
        Transport fake = new Transport(context, data);
        interceptTransport(fake);
        try (ActivityScenario<ScanViewActivity> scenario = ActivityScenario.launch(scanIntent())) {
            connect(scenario, fake);
            if (controls) {
                verifyControls(scenario, fake);
                return;
            }
            scan(scenario, 1);
            reportView(scenario, "52.7%", false);
            holdForPreview(2200);
            reportView(scenario, "追加测点", true);
            scenario.onActivity(host -> assertEquals("同一样品 · 第 2 条",
                    ((TextView) host.findViewById(R.id.screening_state)).getText().toString()));
            if (interrupt) verifyTimedOutAppend(scenario, fake);
            holdForPreview(1500);
            scan(scenario, 2);
            reportView(scenario, "49.3%", false);
            holdForPreview(2600);
            reportView(scenario, "测点 2", true);
            reportView(scenario, "35.2%", false);
            holdForPreview(1800);
            assertEquals(interrupt ? 3 : 2, fake.count);
        } finally {
            runner.useDefaultInterceptingActivityFactory();
        }
    }

    private static void selectMode(ScanViewActivity host, int index) {
        RecyclerView modes = host.findViewById(R.id.rv_function_list);
        assertTrue(modes.findViewHolderForAdapterPosition(index).itemView.performClick());
    }

    @RequiresApi(29)
    private void verifyControls(ActivityScenario<ScanViewActivity> scenario, Transport fake) throws Exception {
        scenario.onActivity(host -> host.findViewById(R.id.screening_route).performClick());
        screenshot("route");
        scenario.onActivity(host -> assertTrue(window(R.id.second).performClick()));
        runner.waitForIdleSync();
        scenario.onActivity(host -> {
            assertEquals(host.getString(R.string.screening_online),
                    ((TextView) host.findViewById(R.id.screening_route)).getText().toString());
            host.findViewById(R.id.screening_route).performClick();
        });
        runner.waitForIdleSync();
        scenario.onActivity(host -> assertTrue(window(R.id.first).performClick()));
        runner.waitForIdleSync();
        scenario.onActivity(host -> {
            selectMode(host, 2);
            assertEquals(host.getString(R.string.scan_ref_mode),
                    ((TextView) host.findViewById(R.id.start_scan_button)).getText().toString());
            host.findViewById(R.id.start_scan_button).performClick();
        });
        screenshot("reference");
        scenario.onActivity(host -> window(R.id.button_cancel).performClick());
        runner.waitForIdleSync();
        assertEquals(0, fake.count);
        scenario.onActivity(host -> selectMode(host, 0));
        scan(scenario, 1);
        screenshot("one-point");
        scenario.onActivity(host -> ((DialogFragment) host.getSupportFragmentManager()
                .findFragmentByTag("r210.screen")).dismissNow());
        runner.waitForIdleSync();
        scenario.onActivity(host -> host.findViewById(R.id.start_scan_button).performClick());
        screenshot("sample-choice");
        scenario.onActivity(host -> window(android.R.id.button2).performClick());
        runner.waitForIdleSync();
        assertEquals(1, fake.count);
        verifyRawSave(scenario);
        assertEquals(2, fake.count);
    }

    @RequiresApi(29)
    private void verifyRawSave(ActivityScenario<ScanViewActivity> scenario) throws Exception {
        String account = "test-nanoscan-" + System.nanoTime();
        DeviceItem device = new DeviceItem(account, 0, "NIR-R210", "NIR-R210", "00:00:00:00:00:01", "");
        SpectralRepository repository = new SpectralRepository(context);
        try {
            scenario.onActivity(host -> {
                try {
                    Field profile = ScanViewActivity.class.getDeclaredField("userPhoneNumber");
                    profile.setAccessible(true);
                    profile.set(host, account);
                } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
                selectMode(host, 1);
                host.findViewById(R.id.start_scan_button).performClick();
            });
            awaitView(scenario, R.id.save_capture, null);
            screenshot("measured");
            scenario.onActivity(host -> {
                assertFalse(host.findViewById(R.id.motion_panel).isShown());
                assertTrue(host.findViewById(R.id.scan_charts).isShown());
                assertTrue(host.findViewById(R.id.save_capture).performClick());
            });
            runner.waitForIdleSync();
            scenario.onActivity(host -> {
                EditText name = window(R.id.sample_name);
                name.setText("   ");
                window(android.R.id.button1).performClick();
                assertTrue(window(R.id.input_error).isShown());
                name.setText("面料 A-210 · 反面");
            });
            screenshot("name");
            scenario.onActivity(host -> window(android.R.id.button1).performClick());
            awaitView(scenario, R.id.save_capture, context.getString(R.string.capture_saved));
            List<SpectrumRecord> rows = repository.records(account, device, Collections.singletonList(device));
            assertEquals(1, rows.size());
            assertEquals(1, SpectrumRecord.filter(rows, SpectrumRecord.Scope.CURRENT, "A-210 反面").size());
            assertFalse(rows.get(0).isQuick());
            SpectrumRecord capture = rows.get(0);
            R210Scan restored = RecordedScan.read(capture,
                    SpectralDataUtils.readNirSpectralDataFromFile(context, account, capture.legacyFile), null);
            try (InputStream in = context.getAssets().open("r210/examples/column-02.csv")) {
                R210Scan live = OfflineScreeningTest.sensor(R210Scan.read(in), false);
                assertArrayEquals(live.csv(), restored.csv());
                assertEquals(live.signalId, restored.signalId);
                assertEquals(live.gridId, restored.gridId);
            }
            Bundle args = new Bundle();
            args.putString("fileName", rows.get(0).legacyFile);
            args.putString("userPhoneNumber", account);
            scenario.onActivity(host -> SpectralPreviewDialogFragment.newInstance(args)
                    .showNow(host.getSupportFragmentManager(), "preview"));
            runner.waitForIdleSync();
            screenshot("preview");
            for (int page = 0; page < 4; page++) {
                int target = page;
                scenario.onActivity(host -> {
                    ViewPager2 pager = window(R.id.vp_spectral_chart_pages);
                    assertEquals(4, pager.getAdapter().getItemCount());
                    pager.setCurrentItem(target, false);
                    assertEquals(target, pager.getCurrentItem());
                });
                runner.waitForIdleSync();
            }
            scenario.onActivity(host -> window(R.id.btn_button_cancel).performClick());
        } finally {
            for (SpectrumRecord row : repository.records(account, device, Collections.singletonList(device))) {
                repository.deleteSpectralRecord(account, row);
            }
            context.deleteFile(context.getString(R.string.file_userSpectralFileMap, account, device.getDeviceMac()));
            new File(context.getFilesDir(), account).delete();
        }
    }

    private void awaitView(ActivityScenario<ScanViewActivity> scenario, int id, String expected) {
        long limit = SystemClock.uptimeMillis() + 12000;
        boolean[] ready = {false};
        while (!ready[0] && SystemClock.uptimeMillis() < limit) {
            scenario.onActivity(host -> {
                TextView text = host.findViewById(id);
                ready[0] = text.isShown() && (expected == null || expected.contentEquals(text.getText()));
            });
            if (!ready[0]) SystemClock.sleep(40);
        }
        assertTrue("Expected scan action did not become available", ready[0]);
    }

    private void connect(ActivityScenario<ScanViewActivity> scenario, Transport fake) throws Exception {
        scenario.onActivity(host -> {
            assertFalse(host.findViewById(R.id.start_scan_button).isEnabled());
            assertFalse(host.findViewById(R.id.screening_controls).isShown());
        });
        runner.waitForIdleSync();
        screenshot("connecting");
        holdForPreview(2700);
        scenario.onActivity(host -> {
            try {
                // Simulate entering calibration without starting the BLE handshake.
                java.lang.reflect.Method sync = ScanViewActivity.class.getDeclaredMethod("showLoadAnimation", boolean.class);
                sync.setAccessible(true);
                sync.invoke(host, true);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
            LocalBroadcastManager bus = LocalBroadcastManager.getInstance(host);
            TextView value = host.findViewById(R.id.tv_load_calibration_value);
            bus.sendBroadcastSync(new Intent(ISCNIRScanSDK.ACTION_REQ_CAL_COEFF)
                    .putExtra(ISCNIRScanSDK.EXTRA_REF_CAL_COEFF_SIZE_PACKET, true)
                    .putExtra(ISCNIRScanSDK.EXTRA_REF_CAL_COEFF_SIZE, 0));
            assertFalse(value.isShown());
            bus.sendBroadcastSync(new Intent(ISCNIRScanSDK.ACTION_REQ_CAL_COEFF)
                    .putExtra(ISCNIRScanSDK.EXTRA_REF_CAL_COEFF_SIZE_PACKET, true)
                    .putExtra(ISCNIRScanSDK.EXTRA_REF_CAL_COEFF_SIZE, 64));
            bus.sendBroadcastSync(new Intent(ISCNIRScanSDK.ACTION_REQ_CAL_COEFF)
                    .putExtra(ISCNIRScanSDK.EXTRA_REF_CAL_COEFF_SIZE, 32));
            assertEquals("16%", value.getText().toString());
            bus.sendBroadcastSync(new Intent(ISCNIRScanSDK.ACTION_REQ_CAL_COEFF)
                    .putExtra(ISCNIRScanSDK.EXTRA_REF_CAL_COEFF_SIZE, 32));
            bus.sendBroadcastSync(new Intent(ISCNIRScanSDK.ACTION_REQ_CAL_MATRIX)
                    .putExtra(ISCNIRScanSDK.EXTRA_REF_CAL_MATRIX_SIZE_PACKET, true)
                    .putExtra(ISCNIRScanSDK.EXTRA_REF_CAL_MATRIX_SIZE, 8192));
            bus.sendBroadcastSync(new Intent(ISCNIRScanSDK.ACTION_REQ_CAL_MATRIX)
                    .putExtra(ISCNIRScanSDK.EXTRA_REF_CAL_MATRIX_SIZE, 4096));
            assertEquals("49%", value.getText().toString());
        });
        runner.waitForIdleSync();
        screenshot("calibration");
        if (previewMotion() && InstrumentationRegistry.getArguments().containsKey("syncStyle")) {
            // Equally paced mock traffic for the two comparison clips. Stay below the
            // final matrix packet, which would ask the real SDK for its active config.
            for (int i = 0; i < 16; i++) {
                holdForPreview(520);
                scenario.onActivity(host -> LocalBroadcastManager.getInstance(host).sendBroadcastSync(
                        new Intent(ISCNIRScanSDK.ACTION_REQ_CAL_MATRIX)
                                .putExtra(ISCNIRScanSDK.EXTRA_REF_CAL_MATRIX_SIZE, 240)));
            }
            holdForPreview(1000);
        } else holdForPreview(1900);
        scenario.onActivity(host -> {
            TextView text = host.findViewById(R.id.tv_load_calibration);
            assertTrue(text.isShown());
            assertFalse(host.findViewById(R.id.screening_controls).isShown());
            Rect message = new Rect(), modes = new Rect();
            assertTrue(text.getGlobalVisibleRect(message));
            assertTrue(host.findViewById(R.id.rv_function_list).getGlobalVisibleRect(modes));
            if (host.getResources().getBoolean(R.bool.scan_two_panes)) {
                assertTrue(message.right <= modes.left || modes.right <= message.left);
            } else {
                assertTrue(message.bottom <= modes.top);
            }
            assertTrue(message.height() >= text.getLayout().getHeight());
            try {
                Field model = ScanViewActivity.class.getDeclaredField("model_name");
                model.setAccessible(true);
                model.set(host, "NIR-R210");
                Field handshake = ScanViewActivity.class.getDeclaredField("completeDeviceConnection");
                handshake.setAccessible(true);
                handshake.setBoolean(host, true);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
            fake.getDeviceStatus();
        });
        runner.waitForIdleSync();
        scenario.onActivity(host -> {
            assertNull(host.getSupportFragmentManager().findFragmentByTag("showDialog called."));
            assertEquals(host.getString(R.string.scan_ready), ((TextView) host.findViewById(R.id.phase)).getText().toString());
            assertFalse(host.findViewById(R.id.scan_charts).isShown());
            assertFalse(host.findViewById(R.id.ll_load_calibration).isShown());
            assertTrue(host.findViewById(R.id.screening_controls).isShown());
            if ("true".equals(InstrumentationRegistry.getArguments().getString("expectAllControls"))) {
                View modes = host.findViewById(R.id.rv_function_list);
                Rect visible = new Rect();
                assertTrue(modes.getGlobalVisibleRect(visible));
                assertEquals("Mode grid extends below the viewport", modes.getHeight(), visible.height());
            }
            if (host.getResources().getBoolean(R.bool.scan_two_panes)) {
                Rect stage = new Rect(), actions = new Rect();
                assertTrue(host.findViewById(R.id.scan_display).getGlobalVisibleRect(stage));
                View route = host.findViewById(R.id.screening_controls);
                assertTrue(route.getGlobalVisibleRect(actions));
                assertFalse(Rect.intersects(stage, actions));
                assertEquals(route.getHeight(), actions.height());
            }
            assertEquals("90%", ((TextView) host.findViewById(R.id.tv_battery_level_value)).getText().toString());
            assertTrue(host.findViewById(R.id.start_scan_button).isEnabled());
        });
        runner.waitForIdleSync();
        screenshot("ready");
        holdForPreview(1650);
    }

    private void verifyTimedOutAppend(ActivityScenario<ScanViewActivity> scenario, Transport fake) throws Exception {
        CountDownLatch timeout = new CountDownLatch(1);
        scenario.onActivity(host -> {
            fake.holdStatus = true;
            host.getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                    new FragmentManager.FragmentLifecycleCallbacks() {
                        @Override public void onFragmentStarted(FragmentManager manager, Fragment fragment) {
                            if (fragment instanceof GeneralMessageDialogFragment) timeout.countDown();
                        }
                    }, false);
            assertTrue(host.findViewById(R.id.start_scan_button).performClick());
        });
        assertTrue("Missing status left the capture page locked", timeout.await(22, TimeUnit.SECONDS));
        scenario.onActivity(host -> {
            DialogFragment message = (DialogFragment) host.getSupportFragmentManager()
                    .findFragmentByTag("showDialog called.");
            assertNotNull(message);
            message.dismissNow();
            fake.holdStatus = false;
            fake.getDeviceStatus();
        });
        runner.waitForIdleSync();
        scenario.onActivity(host -> {
            ScreeningViewModel vm = new ViewModelProvider(host).get(ScreeningViewModel.class);
            assertFalse(vm.busy());
            assertEquals(1, vm.pointCount());
            assertEquals(52.7, vm.snapshot().result.combined.components.get(0).displayAmount, 0);
            assertTrue(host.findViewById(R.id.start_scan_button).isEnabled());
            assertEquals("同一样品 · 第 2 条", ((TextView) host.findViewById(R.id.screening_state)).getText().toString());
        });
    }
}
