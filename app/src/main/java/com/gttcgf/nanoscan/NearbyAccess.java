package com.gttcgf.nanoscan;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.ContextCompat;

/** Shared by first-time discovery and reconnect after a permission was revoked. */
final class NearbyAccess {
    private NearbyAccess() {}

    static String[] permissions() {
        // This application declares neverForLocation and does not advertise as a peripheral.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return new String[] { Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT };
        }
        return new String[] { Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION };
    }

    static boolean available(Context context) {
        for (String permission : permissions()) {
            if (ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED) return false;
        }
        return true;
    }

    static int explanation() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? R.string.nearby_permission : R.string.nearby_location;
    }

    static Intent settings(Context context) {
        return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.getPackageName()));
    }
}
