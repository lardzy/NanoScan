package com.gttcgf.nanoscan;

import android.animation.ValueAnimator;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

import com.gttcgf.nanoscan.databinding.DialogSyncStyleBinding;
import com.gttcgf.nanoscan.ui.OpticPanelFragment;
import com.gttcgf.nanoscan.ui.OpticalView;
import com.gttcgf.nanoscan.ui.SyncStyle;

/** Live preview with no SDK binding. A pending choice belongs only to this window. */
public final class SyncStyleDialogFragment extends OpticPanelFragment {
    static final String KEY = "device.sync.style";
    private SyncStyle choice;

    @Override public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup parent, Bundle saved) {
        DialogSyncStyleBinding panel = DialogSyncStyleBinding.inflate(inflater, parent, false);
        choice = saved == null ? SyncStyle.read(requireContext())
                : saved.getBoolean(KEY) ? SyncStyle.ORBIT : SyncStyle.BEAM;
        if (!ValueAnimator.areAnimatorsEnabled()) panel.motionHint.setText(R.string.sync_static_hint);
        panel.motionPreview.setScene(OpticalView.Scene.SYNC);
        panel.motionChoices.setOnCheckedChangeListener((group, id) -> {
            choice = id == R.id.motion_orbit ? SyncStyle.ORBIT : SyncStyle.BEAM;
            panel.motionPreview.setSyncStyle(choice);
        });
        panel.motionChoices.check(choice == SyncStyle.ORBIT ? R.id.motion_orbit : R.id.motion_beam);
        panel.motionCancel.setOnClickListener(v -> dismiss());
        panel.motionApply.setOnClickListener(v -> {
            choice.apply(requireContext());
            dismiss();
        });
        return panel.getRoot();
    }

    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean(KEY, choice == SyncStyle.ORBIT);
    }
}
