package com.gttcgf.nanoscan.screening;

import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.view.View;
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
import com.gttcgf.nanoscan.ScanViewActivity;
import com.gttcgf.nanoscan.r210.R210Scan;
import com.gttcgf.nanoscan.sdk.ScanSdkRepository;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

/** Exercises the actual scan activity on an isolated emulator. Only the BLE transport is simulated. */
@RunWith(AndroidJUnit4.class)
public final class CaptureFlowTest {
    @org.junit.Rule public final SdkState sdkState = new SdkState();

    private final MonitoringInstrumentation runner =
            (MonitoringInstrumentation) InstrumentationRegistry.getInstrumentation();
    private final Context context = runner.getTargetContext();

    private static boolean captureLayout() {
        return "true".equals(InstrumentationRegistry.getArguments().getString("captureLayout"));
    }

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
            if (captureLayout()) new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(deliver, 2100);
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

    @Test public void twoScansThroughBroadcastsAndExplicitAppend() throws Exception {
        verifyPair(false);
    }

    @Test public void lateStatusCannotAddAnUnverifiedPointAndRetryWorks() throws Exception {
        verifyPair(true);
    }

    private void verifyPair(boolean interrupt) throws Exception {
        ISCNIRScanSDK.ScanResults[] data = new ISCNIRScanSDK.ScanResults[3];
        for (int i = 0; i < 2; i++) {
            try (InputStream in = context.getAssets().open("r210/examples/column-0" + (i + 1) + ".csv")) {
                data[i] = OfflineScreeningTest.sensorData(R210Scan.read(in));
            }
        }
        data[2] = data[1]; // Retry the second measurement after the lost status.
        Transport fake = new Transport(context, data);
        runner.interceptActivityUsing(new SingleActivityFactory<ScanViewActivity>(ScanViewActivity.class) {
            @Override protected ScanViewActivity create(Intent launch) {
                return new ScanViewActivity() {
                    @Override protected ScanSdkRepository createScanSdkRepository() { return fake; }
                };
            }
        });
        Intent launch = new Intent(context, ScanViewActivity.class).putExtra("deviceItem",
                new DeviceItem("test", 0, "NIR-R210", "NIR-R210", "00:00:00:00:00:01", ""));
        try (ActivityScenario<ScanViewActivity> scenario = ActivityScenario.launch(launch)) {
            connect(scenario, fake);
            scan(scenario, 1);
            reportView(scenario, "52.7%", false);
            reportView(scenario, "追加测点", true);
            scenario.onActivity(host -> assertEquals("同一样品 · 第 2 条",
                    ((TextView) host.findViewById(R.id.screening_state)).getText().toString()));
            if (interrupt) verifyTimedOutAppend(scenario, fake);
            scan(scenario, 2);
            reportView(scenario, "49.3%", false);
            reportView(scenario, "测点 2", true);
            reportView(scenario, "35.2%", false);
            assertEquals(interrupt ? 3 : 2, fake.count);
        } finally {
            runner.useDefaultInterceptingActivityFactory();
        }
    }

    private void connect(ActivityScenario<ScanViewActivity> scenario, Transport fake) throws Exception {
        scenario.onActivity(host -> {
            assertFalse(host.findViewById(R.id.start_scan_button).isEnabled());
            assertFalse(host.findViewById(R.id.screening_controls).isShown());
        });
        runner.waitForIdleSync();
        screenshot("connecting");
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
        scenario.onActivity(host -> {
            TextView text = host.findViewById(R.id.tv_load_calibration);
            assertTrue(text.isShown());
            assertFalse(host.findViewById(R.id.screening_controls).isShown());
            Rect message = new Rect(), modes = new Rect();
            assertTrue(text.getGlobalVisibleRect(message));
            assertTrue(host.findViewById(R.id.rv_function_list).getGlobalVisibleRect(modes));
            assertTrue(message.bottom <= modes.top);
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
            assertEquals("90%", ((TextView) host.findViewById(R.id.tv_battery_level_value)).getText().toString());
            assertTrue(host.findViewById(R.id.start_scan_button).isEnabled());
        });
        runner.waitForIdleSync();
        screenshot("ready");
    }

    private void screenshot(String state) throws IOException {
        if (!captureLayout()) return;
        // Let the window transition finish before taking the optional visual evidence.
        android.os.SystemClock.sleep(700);
        Bitmap screen = runner.getUiAutomation().takeScreenshot();
        try (FileOutputStream out = new FileOutputStream(new File(context.getCacheDir(), state + ".png"))) {
            assertTrue(screen.compress(Bitmap.CompressFormat.PNG, 100, out));
        } finally {
            screen.recycle();
        }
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
