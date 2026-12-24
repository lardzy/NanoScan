package com.gttcgf.nanoscan;

import android.graphics.Bitmap;
import android.view.View;
import android.view.inspector.WindowInspector;

import androidx.annotation.RequiresApi;
import androidx.test.platform.app.InstrumentationRegistry;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

import static org.junit.Assert.assertTrue;

/** Optional screenshots stay in the isolated app's cache and never enter the release build. */
public final class VisualChecks {
    private VisualChecks() {}

    public static boolean captureLayout() {
        return "true".equals(InstrumentationRegistry.getArguments().getString("captureLayout"));
    }

    /** Pacing for optional emulator screen recordings only. Never delays the real scan flow. */
    public static boolean previewMotion() {
        return "true".equals(InstrumentationRegistry.getArguments().getString("previewMotion"));
    }

    public static void holdForPreview(long millis) {
        if (previewMotion()) android.os.SystemClock.sleep(millis);
    }

    public static void screenshot(String state) throws IOException {
        if (!captureLayout()) return;
        android.os.SystemClock.sleep(690);
        android.app.Instrumentation runner = InstrumentationRegistry.getInstrumentation();
        Bitmap screen = runner.getUiAutomation().takeScreenshot();
        File cache = runner.getTargetContext().getCacheDir();
        try (FileOutputStream out = new FileOutputStream(new File(cache, state + ".png"))) {
            assertTrue(screen.compress(Bitmap.CompressFormat.PNG, 100, out));
        } finally {
            screen.recycle();
        }
    }

    @RequiresApi(29)
    public static <T extends View> T window(int id) {
        for (View root : WindowInspector.getGlobalWindowViews()) {
            T child = root.findViewById(id);
            if (child != null && child.isShown() && child.isAttachedToWindow()) return child;
        }
        throw new AssertionError("Missing view " + Integer.toHexString(id));
    }
}
