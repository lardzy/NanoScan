package com.gttcgf.nanoscan;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.gttcgf.nanoscan.ui.OpticPanelFragment;

public final class ConfirmUpdateLocalReferenceDialogFragment extends OpticPanelFragment {
    public static final String CONFIRMED = "reference.update.confirmed";

    @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                                       @Nullable Bundle saved) {
        View view = inflater.inflate(R.layout.fragment_confirm_update_local_reference_dialog, container, false);
        view.findViewById(R.id.button_cancel).setOnClickListener(v -> dismiss());
        view.findViewById(R.id.button_confirm).setOnClickListener(v -> {
            v.setEnabled(false);
            getParentFragmentManager().setFragmentResult(CONFIRMED, new Bundle());
            dismiss();
        });
        return view;
    }
}
