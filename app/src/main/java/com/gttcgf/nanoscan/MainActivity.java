package com.gttcgf.nanoscan;

import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.widget.Toast;
import android.widget.LinearLayout;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.gttcgf.nanoscan.databinding.ActivityMainBinding;
import com.gttcgf.nanoscan.screening.ScreeningDialog;
import com.gttcgf.nanoscan.viewmodel.MainViewModel;
import com.gttcgf.nanoscan.guidingSteps.IntroGuideActivity;

import java.util.ArrayList;

public class MainActivity extends AppCompatActivity implements View.OnClickListener {
    private static final String TAG = "MainActivity";

    private ActivityMainBinding binding;
    private MainActivityDeviceListAdapter deviceListAdapter;
    private MainViewModel viewModel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(R.style.Theme_NanoScan);
        super.onCreate(savedInstanceState);
        Log.e(TAG, "主界面-onCreate called");

        Window window = getWindow();
        window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        window.setStatusBarColor(Color.TRANSPARENT);
        EdgeToEdge.enable(this);
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);

        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        layoutForWindow(getResources().getConfiguration());

        viewModel = new ViewModelProvider(this).get(MainViewModel.class);

        initComponent();
        observeViewModel();

        ViewCompat.setOnApplyWindowInsetsListener(binding.main, (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        Log.e(TAG, "主界面-onResume called!");
        viewModel.refresh();
    }

    private void initComponent() {
        binding.etSearch.setEnabled(false);
        binding.ibShutdown.setOnClickListener(this);
        binding.ibAddDevice.setOnClickListener(this);
        binding.ibAccount.setOnClickListener(this);

        binding.fastScreening.setOnClickListener(v -> ScreeningDialog.showOn(this));
        binding.fastScreening.setClipToOutline(true);
        binding.homeGuide.setOnClickListener(v -> startActivity(IntroGuideActivity.replay(this)));
        binding.homeHistory.setOnClickListener(v -> ScreeningDialog.showHistoryOn(this));
        binding.clearSearch.setOnClickListener(v -> binding.etSearch.setText(""));
        // Once the keyboard has resized the viewport, show the first match as well as the query.
        binding.homeScroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t >= ob - ot || !binding.etSearch.hasFocus()) return;
            int target = binding.homeSecondary.getTop();
            if (v.getHeight() < 230 * getResources().getDisplayMetrics().density) {
                target += binding.homeSearch.getTop();
            }
            binding.homeScroll.scrollTo(0, target);
        });
        binding.etSearch.setOnEditorActionListener((view, action, key) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            WindowInsetsControllerCompat bars = ViewCompat.getWindowInsetsController(view);
            if (bars != null) bars.hide(WindowInsetsCompat.Type.ime());
            binding.main.requestFocus();
            return true;
        });
        binding.emptyAction.setOnClickListener(v -> {
            if (viewModel.hasDevices()) binding.etSearch.setText("");
            else startActivity(DeviceListActivity.addNearby(this));
        });
        binding.main.requestFocus();
        binding.rvDevicesList.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false));

        deviceListAdapter = new MainActivityDeviceListAdapter(new ArrayList<>());
        binding.rvDevicesList.setAdapter(deviceListAdapter);
        deviceListAdapter.setOnItemClickListener(position -> viewModel.onDeviceClicked(position));

        binding.etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence charSequence, int i, int i1, int i2) {
            }

            @Override
            public void onTextChanged(CharSequence charSequence, int i, int i1, int i2) {
                binding.clearSearch.setVisibility(charSequence.length() == 0 ? View.GONE : View.VISIBLE);
                viewModel.filter(charSequence.toString());
            }

            @Override
            public void afterTextChanged(Editable editable) {
            }
        });

        enableAllComponent(false);
    }

    private void observeViewModel() {
        viewModel.getUiState().observe(this, state -> {
            deviceListAdapter.updateDeviceList(state.getDevices());
            boolean hasDevices = viewModel.hasDevices();
            boolean showSearch = hasDevices && !state.isLoading();
            binding.pbDevicesList.setVisibility(state.isLoading() ? View.VISIBLE : View.GONE);
            binding.ibAddDevice.setVisibility(showSearch ? View.VISIBLE : View.GONE);
            binding.homeSearch.setVisibility(showSearch ? View.VISIBLE : View.GONE);
            binding.emptyDevices.setVisibility(state.isEmpty() && !state.isLoading() ? View.VISIBLE : View.GONE);
            binding.tvDevicesListEmpty.setText(hasDevices ? R.string.optic_none : R.string.optic_no_instrument);
            binding.emptyArt.setVisibility(hasDevices ? View.GONE : View.VISIBLE);
            binding.emptyTip.setVisibility(hasDevices ? View.GONE : View.VISIBLE);
            binding.emptyAction.setText(hasDevices ? R.string.optic_reset : R.string.optic_bind);
            binding.emptyAction.setIconResource(hasDevices ? R.drawable.optic_close : R.drawable.optic_add);
            if (!hasDevices && !state.isLoading() && binding.etSearch.length() > 0) binding.etSearch.setText("");
            enableAllComponent(state.isInteractionsEnabled());
        });

        viewModel.getEvents().observe(this, event -> {
            MainViewModel.MainAction action = event != null ? event.getContentIfNotHandled() : null;
            if (action == null) {
                return;
            }
            switch (action.getType()) {
                case OPEN_USER_AGREEMENT:
                    startActivity(new Intent(this, UserAgreementActivity.class));
                    finish();
                    break;
                case OPEN_LOGIN:
                    startActivity(new Intent(this, LoginActivity.class));
                    finish();
                    break;
                case OPEN_DEVICE_DETAILS:
                    Intent detailIntent = new Intent(this, DeviceDetailsActivity.class);
                    detailIntent.putExtra("deviceItem", action.getDeviceItem());
                    startActivity(detailIntent);
                    break;
                case SHOW_TOAST:
                    if (action.getMessage() != null && !action.getMessage().isEmpty()) {
                        Toast.makeText(this, action.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                    break;
            }
        });
    }

    private void enableAllComponent(boolean enable) {
        binding.ibShutdown.setEnabled(enable);
        binding.homeGuide.setEnabled(enable);
        binding.homeHistory.setEnabled(enable);
        binding.emptyAction.setEnabled(enable);
        binding.ibAccount.setEnabled(enable);
        binding.ibAddDevice.setEnabled(enable);
        binding.fastScreening.setEnabled(enable);
        binding.etSearch.setEnabled(enable);
        binding.rvDevicesList.setEnabled(enable);
        deviceListAdapter.setClickable(enable);
    }

    @Override
    public void onClick(View view) {
        if (view.getId() == R.id.ib_shutdown) {
            finish();
        } else if (view.getId() == R.id.ib_add_device) {
            startActivity(new Intent(this, DeviceListActivity.class));
        } else if (view.getId() == R.id.ib_account) {
            startActivity(new Intent(this, UserProfileActivity.class));
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        Log.e(TAG, "主界面-onPause called!");
    }

    @Override
    protected void onStop() {
        super.onStop();
        Log.e(TAG, "主界面-onStop called!");
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Log.e(TAG, "主界面-onDestroy called!");
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        layoutForWindow(newConfig);
        Log.e(TAG, "主界面-onConfigurationChanged called。newConfig:" + newConfig.orientation);
    }

    private void layoutForWindow(Configuration config) {
        boolean split = config.screenWidthDp >= 680;
        int gap = Math.round(getResources().getDisplayMetrics().density * 18);
        binding.homeColumns.setOrientation(split ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        binding.homeColumns.setBaselineAligned(false);
        for (View section : new View[]{binding.homePrimary, binding.homeSecondary}) {
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) section.getLayoutParams();
            params.width = split ? 0 : LinearLayout.LayoutParams.MATCH_PARENT;
            params.weight = split ? 1 : 0;
            boolean second = section == binding.homeSecondary;
            params.topMargin = second && !split ? gap : 0;
            params.setMarginStart(second && split ? gap : 0);
            section.setLayoutParams(params);
        }
        binding.homeHeader.setMinimumHeight(config.screenHeightDp < 520 ? gap * 3 : gap * 4);
    }

    public static class StoreCalibration {
        public static String device;
        public static byte[] storrefCoeff;
        public static byte[] storerefMatrix;
    }
}
