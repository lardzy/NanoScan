package com.gttcgf.nanoscan.ui;

import android.app.Dialog;
import android.os.Bundle;
import android.view.Window;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

/** A compact, scrollable dialog. Subclasses own the semantics of back and cancellation. */
public abstract class OpticPanelFragment extends DialogFragment {
    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state) {
        Dialog dialog = super.onCreateDialog(state);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(false);
        OpticDialogs.fit(dialog);
        return dialog;
    }

    @Override public void onStart() {
        super.onStart();
        OpticDialogs.fit(requireDialog());
    }
}
