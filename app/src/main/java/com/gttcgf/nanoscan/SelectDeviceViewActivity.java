package com.gttcgf.nanoscan;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;

import com.ISCSDK.ISCNIRScanSDK;
import com.gttcgf.nanoscan.data.model.UserSession;
import com.gttcgf.nanoscan.databinding.ActivitySelectDeviceViewBinding;
import com.gttcgf.nanoscan.databinding.NearbyStatusBinding;
import com.gttcgf.nanoscan.ui.state.SelectDeviceUiState;
import com.gttcgf.nanoscan.ui.state.SelectDeviceUiState.Phase;
import com.gttcgf.nanoscan.viewmodel.SelectDeviceViewModel;

import java.util.ArrayList;

public class SelectDeviceViewActivity extends AppCompatActivity {
    private static final String TAG = "SelectDeviceViewActivit";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayList<ISCNIRScanSDK.NanoDevice> nanoDeviceList = new ArrayList<>();
    private ActivitySelectDeviceViewBinding binding;
    private NearbyStatusBinding status;
    private SelectDeviceViewModel viewModel;
    private NanoScanAdapter nanoScanAdapter;
    private BluetoothLeScanner scanner;
    private ScanCallback callback;
    private String nameFilter;
    private final ActivityResultLauncher<String[]> permission = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), result -> startSearch());
    private final ActivityResultLauncher<Intent> settings = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> startSearch());

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivitySelectDeviceViewBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ViewCompat.setOnApplyWindowInsetsListener(binding.main, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        viewModel = new ViewModelProvider(this).get(SelectDeviceViewModel.class);
        nameFilter = ISCNIRScanSDK.getStringPref(this, ISCNIRScanSDK.SharedPreferencesKeys.DeviceFilter, "NIR");
        binding.header.deviceTitle.setText(R.string.optic_bind);
        binding.header.imageButtonBack.setOnClickListener(v -> finish());
        status = NearbyStatusBinding.inflate(getLayoutInflater(), binding.lvNanoDevices, false);
        status.discoveryArt.setClipToOutline(true);
        // Putting the visual above the results in the same list keeps both reachable in landscape.
        binding.lvNanoDevices.addHeaderView(status.getRoot(), null, false);
        nanoScanAdapter = new NanoScanAdapter(this, nanoDeviceList);
        binding.lvNanoDevices.setAdapter(nanoScanAdapter);
        binding.lvNanoDevices.setOnItemClickListener((parent, view, position, id) -> {
            Object item = parent.getItemAtPosition(position);
            if (!(item instanceof ISCNIRScanSDK.NanoDevice)) return;
            ISCNIRScanSDK.NanoDevice device = (ISCNIRScanSDK.NanoDevice) item;
            stopSearch();
            viewModel.discovery(Phase.FINISHED);
            confirmationDialog(device.getNanoMac(), device.getNanoName());
        });
        viewModel.getUiState().observe(this, this::render);
        viewModel.getEvents().observe(this, event -> {
            SelectDeviceViewModel.SelectDeviceAction action = event == null ? null : event.getContentIfNotHandled();
            if (action == null) return;
            switch (action.getType()) {
                case SHOW_TOAST:
                    Toast.makeText(this, action.getMessage(), Toast.LENGTH_LONG).show();
                    break;
                case FINISH_WITH_RESULT:
                    Intent result = new Intent().putExtra("NAME", action.getDeviceName())
                            .putExtra("MAC", action.getMacAddress()).putExtra("DEVICE_TOKEN", action.getToken());
                    setResult(Activity.RESULT_OK, result);
                    GeneralMessageDialogFragment.newInstance(GeneralMessageDialogFragment.MESSAGE_TYPE_CHECK,
                            getString(R.string.device_added_successfully),
                            getString(R.string.device_added_successfully_content, action.getDeviceName()))
                            .show(getSupportFragmentManager(), "Device added successfully");
                    break;
            }
        });
        if (savedInstanceState == null && !NearbyAccess.available(this)) {
            permission.launch(NearbyAccess.permissions());
        } else if (savedInstanceState == null || viewModel.getUiState().getValue().getPhase() == Phase.SEARCHING) {
            startSearch();
        }
    }

    private void render(SelectDeviceUiState state) {
        nanoDeviceList.clear();
        nanoDeviceList.addAll(state.getDevices());
        nanoScanAdapter.notifyDataSetChanged();
        boolean busy = state.getPhase() == Phase.SEARCHING;
        status.discoveryArt.setActive(busy);
        status.searchHelp.setVisibility(nanoDeviceList.isEmpty() &&
                (busy || state.getPhase() == Phase.FINISHED || state.getPhase() == Phase.FAILED)
                ? View.VISIBLE : View.GONE);
        binding.retryDiscovery.setVisibility(busy || state.getPhase() == Phase.IDLE ? View.GONE : View.VISIBLE);
        binding.retryDiscovery.setText(R.string.nearby_again);
        binding.retryDiscovery.setOnClickListener(v -> startSearch());
        switch (state.getPhase()) {
            case PERMISSION_DENIED:
                describe(R.string.nearby_request, NearbyAccess.explanation());
                binding.retryDiscovery.setText(R.string.nearby_grant);
                binding.retryDiscovery.setOnClickListener(v -> settings.launch(NearbyAccess.settings(this)));
                break;
            case BLUETOOTH_OFF:
                describe(R.string.nearby_bt, R.string.scan_enable_bt);
                binding.retryDiscovery.setText(R.string.nearby_settings);
                binding.retryDiscovery.setOnClickListener(v -> settings.launch(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
                break;
            case FAILED:
                describe(R.string.nearby_failed, R.string.nearby_try);
                break;
            case IDLE:
                describe(R.string.nearby_request, NearbyAccess.explanation());
                break;
            default:
                if (nanoDeviceList.isEmpty()) {
                    if (busy) describe(R.string.nearby_searching, R.string.scan_turn_on);
                    else describe(R.string.nearby_empty, R.string.nearby_try);
                } else {
                    status.discoveryTitle.setText(getString(R.string.nearby_found, nanoDeviceList.size()));
                    status.discoveryTip.setText(R.string.scan_select_hint);
                }
        }
    }

    private void describe(int title, int tip) {
        status.discoveryTitle.setText(title);
        status.discoveryTip.setText(tip);
    }

    @SuppressLint("MissingPermission")
    private void startSearch() {
        if (isFinishing() || isDestroyed()) return;
        stopSearch();
        if (!NearbyAccess.available(this)) {
            viewModel.discovery(Phase.PERMISSION_DENIED);
            return;
        }
        BluetoothManager manager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        try {
            scanner = adapter == null ? null : adapter.getBluetoothLeScanner();
            if (scanner == null) {
                viewModel.discovery(Phase.BLUETOOTH_OFF);
                return;
            }
            callback = new ScanCallback() {
                @Override public void onScanResult(int callbackType, ScanResult result) {
                    if (callback != this || result.getScanRecord() == null) return;
                    try {
                        BluetoothDevice device = result.getDevice();
                        String name = device.getName();
                        if (name != null && name.contains(nameFilter)) {
                            viewModel.onDeviceFound(new ISCNIRScanSDK.NanoDevice(device, result.getRssi(),
                                    result.getScanRecord().getBytes()));
                        }
                    } catch (SecurityException revoked) {
                        endSearch(Phase.PERMISSION_DENIED);
                    }
                }

                @Override public void onScanFailed(int code) {
                    if (callback == this) endSearch(Phase.FAILED);
                }
            };
            viewModel.discovery(Phase.SEARCHING);
            binding.lvNanoDevices.setSelection(0);
            scanner.startScan(callback);
            handler.postDelayed(() -> endSearch(Phase.FINISHED), ISCNIRScanSDK.SCAN_PERIOD);
        } catch (SecurityException revoked) {
            endSearch(Phase.PERMISSION_DENIED);
        } catch (IllegalStateException disabled) {
            endSearch(Phase.BLUETOOTH_OFF);
        }
    }

    private void endSearch(Phase phase) {
        stopSearch();
        viewModel.discovery(phase);
    }

    @SuppressLint("MissingPermission")
    private void stopSearch() {
        handler.removeCallbacksAndMessages(null);
        ScanCallback previous = callback;
        callback = null;
        try {
            if (scanner != null && previous != null) scanner.stopScan(previous);
        } catch (SecurityException | IllegalStateException unavailable) {
            Log.i(TAG, "蓝牙已关闭或权限已撤回", unavailable);
        }
        scanner = null;
    }

    @Override protected void onStop() {
        if (callback != null) {
            if (isChangingConfigurations()) stopSearch();
            else endSearch(Phase.FINISHED);
        }
        super.onStop();
    }

    public void confirmationDialog(String mac, final String name) {
        if (viewModel.authorizeDeviceLocallyForDeveloper(name, mac)) {
            Log.d(TAG, "开发者会话已跳过设备联网授权：" + mac);
            return;
        }

        UserSession session = viewModel.getCurrentSession();
        Bundle bundle = new Bundle();
        bundle.putString("username", session.getPhoneNumber());
        bundle.putString("password", session.getPassword());
        bundle.putString("pcode", session.getIpAddress());
        bundle.putString("mcode", mac);
        bundle.putString("token", session.getToken());

        DevicePermissionCheckFragment checkFragment = DevicePermissionCheckFragment.newInstance(bundle, new DevicePermissionCheckFragment.VerifyDevicePermissionCallback() {
            @Override
            public void onSuccess(String token) {
                if (!token.isEmpty()) {
                    viewModel.onDeviceAuthorized(name, mac, token);
                }
            }

            @Override
            public void onFailed() {
            }
        });
        checkFragment.show(getSupportFragmentManager(), "DevicePermissionCheckFragment");
    }
}
