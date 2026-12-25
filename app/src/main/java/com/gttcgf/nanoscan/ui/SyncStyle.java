package com.gttcgf.nanoscan.ui;

import android.content.Context;

/** A display preference for this app. It has no relationship to SDK scan modes. */
public enum SyncStyle {
    BEAM, ORBIT;

    private static final String FILE = "optics";
    private static final String ORBIT_ENABLED = "sync.orbit";

    public static SyncStyle read(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(ORBIT_ENABLED, false)
                ? ORBIT : BEAM;
    }

    public void apply(Context context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
                .putBoolean(ORBIT_ENABLED, this == ORBIT).apply();
    }
}
