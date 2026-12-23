package com.gttcgf.nanoscan.screening;

import android.app.Application;
import android.app.Instrumentation;
import android.os.SystemClock;
import android.util.Log;

import androidx.lifecycle.Observer;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.ISCSDK.ISCNIRScanSDK;
import com.gttcgf.nanoscan.r210.FastScreening;
import com.gttcgf.nanoscan.r210.R210Scan;
import com.gttcgf.nanoscan.r210.Report;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

/** Uses only packaged examples and mock sensor arrays. No login, BLE or network. */
@RunWith(AndroidJUnit4.class)
public class OfflineScreeningTest {
    private final Instrumentation test = InstrumentationRegistry.getInstrumentation();
    private final Application app = (Application) test.getTargetContext().getApplicationContext();

    private R210Scan example(String file) throws IOException {
        try (InputStream in = app.getAssets().open("r210/examples/" + file + ".csv")) {
            return R210Scan.read(in);
        }
    }

    @Test public void packagedModelRunsBothModes() throws Exception {
        List<R210Scan> column = Arrays.asList(example("column-01"), example("column-02"));
        List<R210Scan> hadamard = Arrays.asList(example("hadamard-01"), example("hadamard-02"));
        long start = SystemClock.elapsedRealtime();
        FastScreening engine = new FastScreening(file -> app.getAssets().open("r210/" + file));
        long loaded = SystemClock.elapsedRealtime();
        Report report = engine.analyze(column, 0).combined;
        long first = SystemClock.elapsedRealtime();
        assertEquals(49.312, report.components.get(0).amount, .002);
        assertEquals(46.2, report.components.get(1).displayAmount, 0);
        assertEquals(4.5, report.components.get(2).displayAmount, 0);
        assertEquals(76.6, engine.analyze(hadamard, 0).combined.components.get(0).displayAmount, 0);
        long[] single = new long[9], pair = new long[9];
        for (int i = 0; i < pair.length; i++) {
            long t = SystemClock.elapsedRealtime();
            assertEquals(52.7, engine.analyze(column.subList(0, 1), 0).combined.components.get(0).displayAmount, 0);
            single[i] = SystemClock.elapsedRealtime() - t;
            t = SystemClock.elapsedRealtime();
            assertEquals(49.3, engine.analyze(column, 0).combined.components.get(0).displayAmount, 0);
            pair[i] = SystemClock.elapsedRealtime() - t;
        }
        Arrays.sort(single);
        Arrays.sort(pair);
        Log.i("NanoScanParity", "ms load=" + (loaded - start) + " firstPair=" + (first - loaded)
                + " medianSingle=" + single[4] + " medianPair=" + pair[4] + " n=9");
    }

    static ISCNIRScanSDK.ScanResults sensorData(R210Scan input) {
        String block = new String(input.csv(), StandardCharsets.UTF_8).split("Sample Signal \\(unitless\\)\n")[1];
        String[] rows = block.split("\n");
        double[] wave = new double[228];
        int[] reference = new int[228], signal = new int[228];
        for (int i = 0; i < wave.length; i++) {
            String[] values = rows[i].split(",");
            wave[i] = Double.parseDouble(values[0]);
            reference[i] = (int) Double.parseDouble(values[2]);
            signal[i] = (int) Double.parseDouble(values[3]);
        }
        return new ISCNIRScanSDK.ScanResults(wave, reference, signal, 228);
    }

    private static R210Scan sensor(R210Scan input, boolean localReference) {
        ISCNIRScanSDK.ScanResults measured = sensorData(input);
        int[] reference = measured.getIntensity();
        if (localReference) measured.setIntensity(new int[228]);
        byte type = (byte) (input.mode == R210Scan.Mode.Column ? 0 : 1);
        return R210DeviceReader.read("NIR-R210", measured, localReference ? reference : measured.getIntensity(),
                new byte[20], (input.mode.name() + " 1\0").getBytes(StandardCharsets.UTF_8),
                new byte[]{1}, new byte[]{type}, new int[]{228}, new int[]{6});
    }

    private ScreeningViewModel.State request(ScreeningViewModel vm, Runnable action) throws Exception {
        CountDownLatch finished = new CountDownLatch(1);
        Observer<ScreeningViewModel.State> observer = s -> {
            if (s.progress == null) finished.countDown();
        };
        test.runOnMainSync(() -> {
            action.run();
            vm.state().observeForever(observer);
        });
        assertTrue(finished.await(30, TimeUnit.SECONDS));
        test.runOnMainSync(() -> vm.state().removeObserver(observer));
        return vm.snapshot();
    }

    @Test public void sdkSnapshotAndSessionKeepMeasurementsSeparate() throws Exception {
        R210Scan first = sensor(example("column-01"), false);
        R210Scan second = sensor(example("column-02"), true);
        R210Scan other = sensor(example("hadamard-01"), false);
        ScreeningViewModel vm = new ScreeningViewModel(app);
        assertEquals(1, request(vm, () -> vm.device(first, false)).sample.size());
        ScreeningViewModel.State pair = request(vm, () -> vm.device(second, true));
        assertEquals(2, pair.sample.size());
        assertEquals(49.3, pair.result.combined.components.get(0).displayAmount, 0);
        assertEquals(35.2, pair.result.points.get(1).components.get(1).displayAmount, 0);
        assertSame(pair, request(vm, () -> vm.device(first, true)));
        assertSame(pair, request(vm, () -> vm.device(other, true)));
        assertEquals(11, request(vm, () -> vm.setGiven(11)).result.combined.given);
        ScreeningViewModel.State next = request(vm, () -> vm.device(other, false));
        assertEquals(1, next.sample.size());
        assertEquals(0, next.sample.given);
        assertEquals(77.1, next.result.combined.components.get(0).displayAmount, 0);
    }

    @Test public void repeatMeasurementAfterRemovalRetainsOtherPointAndFiberList() throws Exception {
        R210Scan first = sensor(example("column-01"), false);
        R210Scan second = sensor(example("column-02"), true);
        ScreeningViewModel vm = new ScreeningViewModel(app);
        request(vm, () -> vm.device(first, false));
        request(vm, () -> vm.device(second, true));
        ScreeningViewModel.State original = request(vm, () -> vm.setGiven(11));
        ScreeningViewModel.State remaining = request(vm, () -> vm.remove(0));
        assertEquals(1, remaining.sample.size());
        assertEquals(original.sample.labels.get(1), remaining.sample.labels.get(0));
        assertEquals(second.signalId, remaining.sample.scans.get(0).signalId);
        ScreeningViewModel.State again = request(vm, () -> vm.device(first, true));
        assertEquals(2, again.sample.size());
        assertEquals(11, again.result.combined.given);
        assertEquals(remaining.sample.labels.get(0), again.sample.labels.get(0));
        assertNotEquals(again.sample.labels.get(0), again.sample.labels.get(1));
        assertEquals(original.result.combined.components.get(0).amount,
                again.result.combined.components.get(0).amount, .00001);
        assertEquals(original.result.points.get(1).components.get(0).amount,
                again.result.points.get(0).components.get(0).amount, .00001);
        String text = RecordStore.describe(again.sample, again.result);
        assertTrue(text.contains("测点 1 · " + original.sample.labels.get(1)));
        assertFalse(text.contains("测点 2 · " + original.sample.labels.get(1)));
    }
}
