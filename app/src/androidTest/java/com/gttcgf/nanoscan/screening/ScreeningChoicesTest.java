package com.gttcgf.nanoscan.screening;

import android.os.SystemClock;
import android.widget.TextView;

import androidx.lifecycle.ViewModelProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.gttcgf.nanoscan.DeviceListActivity;
import com.gttcgf.nanoscan.R;
import com.gttcgf.nanoscan.r210.R210Scan;

import org.junit.Test;
import org.junit.runner.RunWith;

import static com.gttcgf.nanoscan.VisualChecks.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 29)
public final class ScreeningChoicesTest {
    private static void idle() { InstrumentationRegistry.getInstrumentation().waitForIdleSync(); }

    private ScreeningDialog screen(DeviceListActivity activity) {
        return (ScreeningDialog) activity.getSupportFragmentManager().findFragmentByTag("r210.screen");
    }

    private ScreeningViewModel model(DeviceListActivity activity) {
        return new ViewModelProvider(activity).get(ScreeningViewModel.class);
    }

    private void waitForReport(ActivityScenario<DeviceListActivity> page, int mask) {
        boolean[] done = {false};
        long end = SystemClock.uptimeMillis() + 12000;
        while (!done[0] && SystemClock.uptimeMillis() < end) {
            page.onActivity(host -> {
                ScreeningViewModel.State s = model(host).snapshot();
                done[0] = s.progress == null && s.result != null && s.sample.given == mask && s.sample.size() == 2;
            });
            if (!done[0]) SystemClock.sleep(40);
        }
        assertTrue("Expected a two-point result for mask " + mask, done[0]);
        idle();
    }

    @Test public void manualAndAutomaticFiberChoicesKeepBothPoints() throws Exception {
        try (ActivityScenario<DeviceListActivity> page = ActivityScenario.launch(DeviceListActivity.class)) {
            page.onActivity(ScreeningDialog::showOn);
            idle();
            screenshot("import");
            page.onActivity(host -> screen(host).example(R210Scan.Mode.Column, true));
            waitForReport(page, 0);
            screenshot("pair");
            page.onActivity(host -> screen(host).details(model(host).snapshot().result.combined));
            idle();
            screenshot("quality");
            page.onActivity(host -> window(android.R.id.button1).performClick());
            idle();
            page.onActivity(host -> screen(host).chooseFibers());
            idle();
            page.onActivity(host -> {
                ChipGroup group = window(R.id.fibers);
                assertEquals(9, group.getChildCount());
                assertFalse(window(android.R.id.button1).isEnabled());
                for (int i = 0; i < 5; i++) {
                    Chip chip = (Chip) group.getChildAt(i);
                    assertTrue(chip.isEnabled());
                    chip.performClick();
                    assertTrue(chip.isChecked());
                }
                assertEquals(5, group.getCheckedChipIds().size());
                assertFalse(group.getChildAt(5).isEnabled());
                for (int i : new int[]{4, 2}) group.getChildAt(i).performClick();
                assertTrue(group.getChildAt(5).isEnabled());
                assertTrue(((TextView) window(R.id.fiber_count)).getText().toString().contains("3 / 5"));
            });
            screenshot("fiber");
            page.onActivity(host -> window(android.R.id.button1).performClick());
            waitForReport(page, 11);
            page.onActivity(host -> screen(host).chooseFibers());
            idle();
            page.onActivity(host -> {
                ChipGroup group = window(R.id.fibers);
                assertTrue(((Chip) group.getChildAt(3)).isChecked());
                window(R.id.recognize).performClick();
            });
            waitForReport(page, 0);
            page.onActivity(host -> {
                assertEquals(49.3, model(host).snapshot().result.combined.components.get(0).displayAmount, 0);
                screen(host).requireView().findViewById(R.id.save).performClick();
            });
            idle();
            screenshot("save-pair");
            page.onActivity(host -> window(android.R.id.button2).performClick());
            idle();
            page.onActivity(host -> assertFalse(model(host).snapshot().saved));
        }
    }
}
