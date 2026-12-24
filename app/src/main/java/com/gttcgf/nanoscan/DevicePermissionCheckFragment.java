package com.gttcgf.nanoscan;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;
import com.gttcgf.nanoscan.data.common.RepositoryCallback;
import com.gttcgf.nanoscan.data.model.UserSession;
import com.gttcgf.nanoscan.data.repository.DeviceRepository;
import com.gttcgf.nanoscan.data.repository.UserSessionRepository;
import com.gttcgf.nanoscan.databinding.FragmentSelectDeviceViewDialogBinding;
import com.gttcgf.nanoscan.tools.PortraitCaptureActivity;
import com.gttcgf.nanoscan.ui.OpticPanelFragment;

/** Manual entry and QR scanning share one validation and submission path. */
public final class DevicePermissionCheckFragment extends OpticPanelFragment {
    public static final String AUTHORIZED = "instrument.authorized";
    private FragmentSelectDeviceViewDialogBinding ui;

    public static DevicePermissionCheckFragment create(String name, String address) {
        DevicePermissionCheckFragment dialog = new DevicePermissionCheckFragment();
        Bundle args = new Bundle();
        args.putString("name", name);
        args.putString("mcode", address);
        dialog.setArguments(args);
        return dialog;
    }

    public static final class Authorization extends ViewModel implements RepositoryCallback<String> {
        final MutableLiveData<Boolean> pending = new MutableLiveData<>(false);
        final MutableLiveData<String> token = new MutableLiveData<>();
        final MutableLiveData<String> error = new MutableLiveData<>();

        @Override public void onSuccess(String value) {
            if (value == null || value.isEmpty()) onError(null);
            else token.postValue(value);
        }

        @Override public void onError(String message) {
            error.postValue(message == null || message.trim().isEmpty() ? "授权失败，请核对机身授权码" : message);
            pending.postValue(false);
        }
    }

    @Override public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        setCancelable(false);
    }

    @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                                       @Nullable Bundle saved) {
        ui = FragmentSelectDeviceViewDialogBinding.inflate(inflater, parent, false);
        return ui.getRoot();
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle saved) {
        String address = requireArguments().getString("mcode", "");
        Authorization state = new ViewModelProvider(this).get(Authorization.class);
        ui.tvDialogSubtitle.setText(getString(R.string.nano_confirmation_msg, address));
        ui.scanQr.setOnClickListener(v -> {
            IntentIntegrator integrator = IntentIntegrator.forSupportFragment(this);
            integrator.setOrientationLocked(true);
            integrator.setCaptureActivity(PortraitCaptureActivity.class);
            integrator.initiateScan();
        });
        ui.buttonCancel.setOnClickListener(v -> dismiss());
        ui.buttonConfirm.setOnClickListener(v -> {
            if (Boolean.TRUE.equals(state.pending.getValue())) return;
            String code = ui.checkCode.getText().toString().trim();
            if (!code.matches("[a-zA-Z0-9]{3,16}")) {
                state.error.setValue("授权码应为 3 至 16 位英文字母或数字");
                ui.checkCode.requestFocus();
                return;
            }
            state.error.setValue(null);
            state.pending.setValue(true);
            UserSession user = new UserSessionRepository(requireContext()).getCurrentSession();
            new DeviceRepository(requireContext().getApplicationContext()).authorizeDevice(
                    user.getPhoneNumber(), user.getPassword(), user.getIpAddress(), address, user.getToken(), code, state);
        });
        ui.checkCode.setOnEditorActionListener((v, action, key) ->
                action == EditorInfo.IME_ACTION_DONE && ui.buttonConfirm.performClick());
        state.pending.observe(getViewLifecycleOwner(), waiting -> {
            ui.checkCode.setEnabled(!waiting);
            ui.scanQr.setEnabled(!waiting);
            ui.buttonConfirm.setEnabled(!waiting);
            ui.buttonConfirm.setText(waiting ? "" : getString(R.string.confirm));
            ui.buttonCancel.setEnabled(!waiting);
            ui.buttonConfirmProgress.setVisibility(waiting ? View.VISIBLE : View.GONE);
        });
        state.error.observe(getViewLifecycleOwner(), message -> {
            ui.inputError.setText(message);
            ui.inputError.setVisibility(message == null ? View.GONE : View.VISIBLE);
        });
        state.token.observe(getViewLifecycleOwner(), token -> {
            Bundle result = new Bundle(requireArguments());
            result.putString("token", token);
            getParentFragmentManager().setFragmentResult(AUTHORIZED, result);
            dismiss();
        });
    }

    @Override public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        IntentResult result = IntentIntegrator.parseActivityResult(requestCode, resultCode, data);
        if (result == null) super.onActivityResult(requestCode, resultCode, data);
        else if (ui != null && result.getContents() != null) {
            ui.checkCode.setText(result.getContents());
            ui.checkCode.setSelection(ui.checkCode.length());
            ui.inputError.setVisibility(View.GONE);
        }
    }

    @Override public void onDestroyView() {
        ui = null;
        super.onDestroyView();
    }
}
