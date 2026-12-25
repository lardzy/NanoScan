package com.gttcgf.nanoscan;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.gttcgf.nanoscan.ui.OpticDialogs;
import com.gttcgf.nanoscan.databinding.ActivityDeviceDetailsBinding;
import com.gttcgf.nanoscan.screening.ScreeningDialog;
import com.gttcgf.nanoscan.screening.SpectrumRecord;
import com.gttcgf.nanoscan.tools.DeviceUiUtils;
import com.gttcgf.nanoscan.ui.state.DeviceDetailsUiState;
import com.gttcgf.nanoscan.viewmodel.DeviceDetailsViewModel;

import java.util.List;

public class DeviceDetailsActivity extends AppCompatActivity implements ScreeningDialog.Library {
    private ActivityDeviceDetailsBinding binding;
    private DeviceDetailsViewModel viewModel;
    private RecentSpectralDataListAdapter adapter;
    private final ActivityResultLauncher<String[]> nearby = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                if (NearbyAccess.available(this)) {
                    viewModel.openScan();
                } else {
                    OpticDialogs.alert(this).setTitle(R.string.nearby_request)
                            .setMessage(NearbyAccess.explanation())
                            .setNegativeButton(R.string.cancel, null)
                            .setPositiveButton(R.string.nearby_grant, (d, w) -> startActivity(NearbyAccess.settings(this)))
                            .show();
                }
            });
    private final OnBackPressedCallback closeSearch = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { setSearch(false); }
    };

    @Override protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        DeviceItem device = (DeviceItem) getIntent().getSerializableExtra("deviceItem");
        if (device == null) {
            finish();
            return;
        }
        EdgeToEdge.enable(this);
        binding = ActivityDeviceDetailsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        viewModel = new ViewModelProvider(this).get(DeviceDetailsViewModel.class);
        viewModel.initialize(device);
        getOnBackPressedDispatcher().addCallback(this, closeSearch);
        initComponent();
        observeViewModel();
        setSearch(savedState != null && savedState.getBoolean("searching"));
    }

    @Override protected void onResume() {
        super.onResume();
        if (viewModel != null) viewModel.refresh();
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle out) {
        out.putBoolean("searching", closeSearch.isEnabled());
        super.onSaveInstanceState(out);
    }

    private void initComponent() {
        adapter = new RecentSpectralDataListAdapter(this::preview, this::predict, this::confirmDelete);
        binding.rvRecentSpectralDataList.setLayoutManager(new LinearLayoutManager(this));
        binding.rvRecentSpectralDataList.setAdapter(adapter);
        binding.rvRecentSpectralDataList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrollStateChanged(@NonNull RecyclerView list, int state) {
                if (state == RecyclerView.SCROLL_STATE_DRAGGING) hideKeyboard();
            }
        });
        binding.imageButtonBack.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        binding.imageButtonMenu.setOnClickListener(v -> showMenu());
        binding.scan.setOnClickListener(v -> viewModel.openScan());
        binding.refresh.setOnClickListener(v -> viewModel.refresh());
        binding.notPreheatToggle.setOnCheckedChangeListener((view, checked) -> viewModel.updateWarmUp(checked));
        binding.searchAction.setOnClickListener(v -> setSearch(true));
        binding.clearFilters.setOnClickListener(v -> {
            binding.scopes.check(R.id.scope_all);
            binding.searchQuery.setText("");
            hideKeyboard();
        });
        binding.searchQuery.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { applyFilter(); }
        });
        binding.scopes.setOnCheckedStateChangeListener((group, checked) -> applyFilter());
        binding.searchQuery.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            hideKeyboard();
            return true;
        });
        FragmentManager manager = getSupportFragmentManager();
        manager.setFragmentResultListener(DeviceDetailsMenuDialogFragment.KEY, this,
                (key, result) -> menuAction(result.getInt(DeviceDetailsMenuDialogFragment.ACTION)));
        manager.setFragmentResultListener(ScreeningDialog.RECORDS_CHANGED, this, (key, result) -> viewModel.refresh());
        manager.setFragmentResultListener(SpectralPreviewDialogFragment.PREDICT, this, (key, result) -> {
            String file = result.getString("fileName", "");
            if (viewModel.getUserPhoneNumber().equals(result.getString("userPhoneNumber"))) {
                for (SpectrumRecord row : savedSpectra()) {
                    if (file.equals(row.legacyFile)) {
                        predict(row);
                        return;
                    }
                }
            }
            Toast.makeText(this, "记录已更改，请刷新后重试", Toast.LENGTH_SHORT).show();
        });
    }

    private void setSearch(boolean search) {
        hideKeyboard();
        closeSearch.setEnabled(search);
        binding.header.setExpanded(true, false);
        binding.deviceTypeTitle.setText(search ? R.string.library_search : R.string.device_type_nir);
        binding.deviceDetailsLayout.setVisibility(search ? View.GONE : View.VISIBLE);
        binding.searchControls.setVisibility(search ? View.VISIBLE : View.GONE);
        binding.searchAction.setVisibility(search ? View.GONE : View.VISIBLE);
        binding.emptyTitle.setText(search ? R.string.library_no_matches : R.string.library_empty);
        binding.emptyHelp.setText(search ? R.string.library_try_again : R.string.library_empty_help);
        binding.clearFilters.setVisibility(search ? View.VISIBLE : View.GONE);
        if (!search) {
            binding.scopes.check(R.id.scope_all);
            binding.searchQuery.setText("");
        }
        applyFilter();
    }

    private void hideKeyboard() {
        binding.searchQuery.clearFocus();
        new WindowInsetsControllerCompat(getWindow(), binding.getRoot()).hide(WindowInsetsCompat.Type.ime());
    }

    private void applyFilter() {
        SpectrumRecord.Scope scope = SpectrumRecord.Scope.CURRENT;
        String query = "";
        if (closeSearch.isEnabled()) {
            int id = binding.scopes.getCheckedChipId();
            scope = id == R.id.scope_current ? SpectrumRecord.Scope.CURRENT :
                    id == R.id.scope_unassigned ? SpectrumRecord.Scope.UNASSIGNED : SpectrumRecord.Scope.ALL;
            query = String.valueOf(binding.searchQuery.getText());
        }
        viewModel.filter(scope, query);
        binding.rvRecentSpectralDataList.scrollToPosition(0);
    }

    private void renderList() {
        DeviceDetailsUiState state = viewModel.getUiState().getValue();
        if (state == null) return;
        boolean loading = state.isLoading();
        boolean search = closeSearch.isEnabled();
        binding.recordCount.setText(search ? getString(R.string.library_results, adapter.getItemCount())
                : getString(R.string.library_current_count, state.getSpectraCount()));
        binding.progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.refresh.setVisibility(loading ? View.GONE : View.VISIBLE);
        binding.emptyState.setVisibility(!loading && adapter.getItemCount() == 0 ? View.VISIBLE : View.GONE);
        binding.rvRecentSpectralDataList.setVisibility(adapter.getItemCount() == 0 ? View.GONE : View.VISIBLE);
    }

    private void observeViewModel() {
        viewModel.getRecords().observe(this, records -> {
            adapter.submit(records);
            renderList();
        });
        viewModel.getUiState().observe(this, state -> {
            binding.tvDeviceMac.setText(state.getDeviceItem().getDeviceMac());
            binding.tvDeviceName.setText(state.getDeviceItem().getDeviceName());
            binding.lightUsageDuration.setText(state.getTotalLampTime());
            binding.spectralReferenceUpdateDateValue.setText(state.getReferenceUpdateDate());
            int battery = state.getBattery();
            binding.batteryLevel.setText(battery >= 0 ? battery + "%" : "—");
            binding.batteryImage.setImageResource(DeviceUiUtils.getBatteryIconRes(Math.max(0, battery)));
            binding.batteryImage.setImageTintList(getColorStateList(battery < 0 ? R.color.subtle_ink
                    : battery < 20 ? R.color.critical : R.color.positive));
            if (binding.notPreheatToggle.isChecked() != state.isWarmUp()) {
                binding.notPreheatToggle.setChecked(state.isWarmUp());
            }
            renderList();
        });
        viewModel.getEvents().observe(this, event -> {
            DeviceDetailsViewModel.DeviceDetailsAction action = event != null ? event.getContentIfNotHandled() : null;
            if (action == null) return;
            switch (action.getType()) {
                case SHOW_TOAST:
                    Toast.makeText(this, action.getMessage(), Toast.LENGTH_SHORT).show();
                    break;
                case OPEN_SCAN:
                    if (!NearbyAccess.available(this)) {
                        nearby.launch(NearbyAccess.permissions());
                        break;
                    }
                    Intent intent = new Intent(this, ScanViewActivity.class);
                    intent.putExtra("deviceItem", action.getDeviceItem());
                    intent.putExtra("warmUp", action.isWarmUp());
                    intent.putExtra("mainFlag", true);
                    startActivity(intent);
                    break;
                case OPEN_SPECTRUM_PREVIEW:
                    Bundle args = new Bundle();
                    args.putString("userPhoneNumber", viewModel.getUserPhoneNumber());
                    args.putString("fileName", action.getFileName());
                    SpectralPreviewDialogFragment.newInstance(args).show(getSupportFragmentManager(), "光谱预览");
                    break;
                case FINISH:
                    finish();
                    break;
            }
        });
    }

    private void preview(SpectrumRecord record) {
        hideKeyboard();
        if (record.isQuick()) ScreeningDialog.preview(this, record);
        else viewModel.openSpectrumPreview(record.legacyFile);
    }

    @Override public List<SpectrumRecord> savedSpectra() { return viewModel.catalog(); }

    private void predict(SpectrumRecord record) {
        hideKeyboard();
        ScreeningDialog.predict(this, record);
    }

    private void confirmDelete(SpectrumRecord record) {
        hideKeyboard();
        OpticDialogs.warning(this).setTitle("删除本机记录？")
                .setMessage(record.name + "\n" + record.detail + "\n" + record.date
                        + "\n\n该条记录的光谱和结果将一并删除，无法撤销。")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("删除", (dialog, which) -> viewModel.deleteSpectrum(record)).show();
    }

    private void showMenu() {
        hideKeyboard();
        FragmentManager manager = getSupportFragmentManager();
        if (manager.isStateSaved() || manager.findFragmentByTag(DeviceDetailsMenuDialogFragment.KEY) != null) return;
        DeviceDetailsMenuDialogFragment.create(binding.tvDeviceName.getText().toString())
                .showNow(manager, DeviceDetailsMenuDialogFragment.KEY);
    }

    private void menuAction(int action) {
        if (action == R.id.menu_search) {
            setSearch(true);
        } else if (action == R.id.menu_connect) {
            viewModel.openScan();
        } else if (action == R.id.menu_motion) {
            new SyncStyleDialogFragment().show(getSupportFragmentManager(), SyncStyleDialogFragment.KEY);
        } else if (action == R.id.menu_info) {
            modifyDeviceInformation();
        } else if (action == R.id.menu_reference) {
            OpticDialogs.warning(this).setTitle(R.string.library_remove_reference)
                    .setMessage("将删除「" + binding.tvDeviceName.getText() + "」在本机的参比。下次测量前请重新更新参比。已保存的光谱不受影响。")
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton("删除参比", (dialog, which) -> viewModel.deleteReference()).show();
        } else if (action == R.id.menu_forget) {
            OpticDialogs.warning(this).setTitle(R.string.library_remove_device)
                    .setMessage("将从当前账号移除「" + binding.tvDeviceName.getText() + "」。本机记录会保留，以后连接需重新添加设备。")
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton("移除设备", (dialog, which) -> viewModel.deleteCurrentDevice()).show();
        }
    }

    private void modifyDeviceInformation() {
        DeviceItem item = viewModel.getUiState().getValue().getDeviceItem();
        OpticDialogs.device(this, item, viewModel::renameDevice, null);
    }
}
