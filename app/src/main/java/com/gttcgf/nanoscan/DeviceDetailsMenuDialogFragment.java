package com.gttcgf.nanoscan;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.gttcgf.nanoscan.databinding.DeviceDetailMenuDialogBinding;

public final class DeviceDetailsMenuDialogFragment extends BottomSheetDialogFragment {
    static final String KEY = "device.menu";
    static final String ACTION = "action";

    static DeviceDetailsMenuDialogFragment create(String name) {
        DeviceDetailsMenuDialogFragment sheet = new DeviceDetailsMenuDialogFragment();
        Bundle args = new Bundle();
        args.putString("name", name);
        sheet.setArguments(args);
        return sheet;
    }

    @Override public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup parent, Bundle state) {
        DeviceDetailMenuDialogBinding menu = DeviceDetailMenuDialogBinding.inflate(inflater, parent, false);
        menu.menuTitle.setText(requireArguments().getString("name"));
        menu.menuCancel.setOnClickListener(v -> dismiss());
        for (View item : new View[] { menu.menuSearch, menu.menuInfo, menu.menuConnect, menu.menuMotion,
                menu.menuReference, menu.menuForget }) {
            item.setOnClickListener(v -> {
                Bundle result = new Bundle();
                result.putInt(ACTION, v.getId());
                dismiss();
                getParentFragmentManager().setFragmentResult(KEY, result);
            });
        }
        return menu.getRoot();
    }

    @Override public void onStart() {
        super.onStart();
        BottomSheetBehavior<?> behavior = ((BottomSheetDialog) requireDialog()).getBehavior();
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
    }
}
