package com.gttcgf.nanoscan.screening;

import android.content.Context;
import android.content.SharedPreferences;

import static org.junit.Assert.assertTrue;

/** Restore even an absent preference before the instrumentation process exits. */
final class SyncStyleSnapshot {
    private static final String KEY = "sync.orbit";
    private final SharedPreferences settings;
    private final Boolean original;

    SyncStyleSnapshot(Context context) {
        settings = context.getSharedPreferences("optics", Context.MODE_PRIVATE);
        original = settings.contains(KEY) ? settings.getBoolean(KEY, false) : null;
    }

    void restore() {
        SharedPreferences.Editor editor = settings.edit();
        if (original == null) editor.remove(KEY);
        else editor.putBoolean(KEY, original);
        assertTrue(editor.commit());
    }
}
