package com.gttcgf.nanoscan.ui;

import android.animation.ValueAnimator;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.StringRes;
import androidx.core.widget.NestedScrollView;

import com.gttcgf.nanoscan.R;
import com.gttcgf.nanoscan.databinding.ActivityScanViewBinding;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Keeps decorative optics, connection messages and measured plots mutually exclusive. */
public final class ScanStage {
    private final ActivityScanViewBinding ui;
    private final TransferProgress progress = new TransferProgress();
    private boolean connected;
    private boolean acquiring;
    private boolean hasPlot;

    /** Split the existing hierarchy before attachment. The chart and the controls
     * scroll independently so that wrapped labels cannot push progress out of view. */
    public static void arrange(ActivityScanViewBinding ui) {
        if (!ui.main.getResources().getBoolean(R.bool.scan_two_panes)) return;

        ui.main.setOrientation(LinearLayout.HORIZONTAL);
        ui.main.setBaselineAligned(false);
        ui.scanScroll.setLayoutParams(new LinearLayout.LayoutParams(0, MATCH_PARENT, .46f));

        LinearLayout settings = new LinearLayout(ui.main.getContext());
        settings.setOrientation(LinearLayout.VERTICAL);
        settings.setGravity(Gravity.CENTER_VERTICAL);
        for (View item : new View[] {ui.llTopComponents, ui.llPredictResult,
                ui.screeningControls, ui.saveCapture, ui.rvFunctionList}) {
            ui.scanBody.removeView(item);
            settings.addView(item);
        }
        NestedScrollView scroll = new NestedScrollView(ui.main.getContext());
        scroll.setFillViewport(true);
        scroll.addView(settings, MATCH_PARENT, WRAP_CONTENT);

        LinearLayout actions = new LinearLayout(ui.main.getContext());
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        ui.main.removeView(ui.startScanButton);
        actions.addView(ui.startScanButton);
        ui.main.addView(actions, new LinearLayout.LayoutParams(0, MATCH_PARENT, .54f));
    }

    public ScanStage(ActivityScanViewBinding ui, String device) {
        this.ui = ui;
        ui.optics.setSyncStyle(SyncStyle.read(ui.getRoot().getContext()));
        ui.scanCharts.setClipToOutline(true);
        ui.tvLoadCalibration.setText(ui.getRoot().getResources().getString(R.string.scan_looking, device));
        ui.startScanButton.setEnabled(false);
        ui.startScanButton.setText(R.string.scan_not_ready);
    }

    public boolean isConnected() { return connected; }

    public boolean interactive() { return connected && !acquiring; }

    public void failed() {
        connected = false;
        ui.optics.setActive(false);
        ui.transferTitle.setGravity(Gravity.CENTER);
        ui.transferTitle.setText(R.string.dialog_no_connection);
        ui.tvLoadCalibrationValue.setVisibility(View.GONE);
        ui.transferTrack.setVisibility(View.GONE);
        ui.tvLoadCalibration.setVisibility(View.GONE);
        ui.startScanButton.setEnabled(false);
        ui.startScanButton.setText(R.string.scan_not_connected);
    }

    public void syncing(boolean preheat) {
        if (connected) return;
        ui.optics.setScene(OpticalView.Scene.SYNC);
        ui.transferTitle.setText(preheat ? R.string.scan_warming : R.string.scan_sync);
        ui.tvLoadCalibration.setText(R.string.connected_to_the_device);
    }

    public void packet(TransferProgress.Part part, int received, int total) {
        if (connected) return;
        int percent = progress.update(part, received, total);
        boolean known = percent != TransferProgress.UNKNOWN;
        ui.transferTitle.setText(R.string.scan_sync);
        ui.transferTitle.setGravity(known ? Gravity.START : Gravity.CENTER);
        ui.tvLoadCalibrationValue.setVisibility(known ? View.VISIBLE : View.GONE);
        ui.transferTrack.setVisibility(known ? View.VISIBLE : View.GONE);
        if (known) {
            ui.tvLoadCalibrationValue.setText(ui.getRoot().getResources().getString(R.string.connecting_progress, percent));
            ui.transferTrack.setProgressCompat(percent, ValueAnimator.areAnimatorsEnabled());
        }
    }

    public void connected() {
        connected = true;
        ui.llLoadCalibration.setVisibility(View.GONE);
        ui.acquisition.setVisibility(View.VISIBLE);
    }

    public void ready(boolean reference) {
        if (!interactive()) return;
        ui.startScanButton.setText(reference ? R.string.scan_ref_mode : R.string.start_scan_button);
        if (!hasPlot) {
            show(OpticalView.Scene.READY, R.string.scan_ready,
                    reference ? R.string.scan_ref_hint : R.string.scan_ready_hint);
        }
    }

    public void prepare(boolean reference) {
        acquiring = true;
        ui.startScanButton.setText(R.string.scan_busy);
        show(reference ? OpticalView.Scene.REFERENCE : OpticalView.Scene.CAPTURE,
                R.string.scan_preparing, reference ? R.string.scan_hold_reference : R.string.scan_hold);
        ui.scanScroll.scrollTo(0,0);
    }

    public void capture(boolean reference) {
        ui.phase.setText(reference ? R.string.scan_ref_in_progress : R.string.scan_in_progress);
    }

    public void received() {
        if (acquiring) show(OpticalView.Scene.ANALYZE, R.string.scan_received, R.string.scan_status);
    }

    public void predicting() {
        show(OpticalView.Scene.ANALYZE, R.string.scan_predicting, R.string.scan_awaiting_server);
    }

    public void plotAvailable() { hasPlot = true; }

    public void finish(boolean reference) {
        acquiring = false;
        ready(reference);
        if (!connected || !hasPlot) return;
        ui.motionPanel.setVisibility(View.GONE);
        if (ui.scanCharts.getVisibility() != View.VISIBLE) {
            ui.scanCharts.setVisibility(View.VISIBLE);
            if (ValueAnimator.areAnimatorsEnabled()) {
                ui.scanCharts.setAlpha(.5f);
                ui.scanCharts.animate().alpha(1).setDuration(190).start();
            }
        }
    }

    private void show(OpticalView.Scene scene, @StringRes int title, @StringRes int hint) {
        ui.scanCharts.animate().cancel();
        ui.scanCharts.setAlpha(1f);
        ui.scanCharts.setVisibility(View.GONE);
        ui.motionPanel.setVisibility(View.VISIBLE);
        ui.optics.setScene(scene);
        ui.phase.setText(title);
        ui.phaseHint.setText(hint);
    }
}
