package com.gttcgf.nanoscan;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import com.gttcgf.nanoscan.ui.OpticPanelFragment;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.adapter.FragmentStateAdapter;

import com.google.android.material.tabs.TabLayoutMediator;
import com.gttcgf.nanoscan.databinding.FragmentSpectralPreviewBinding;
import com.gttcgf.nanoscan.tools.SpectralDataUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Four original curves for capture-only and server-prediction records. */
public class SpectralPreviewDialogFragment extends OpticPanelFragment {
    static final String PREDICT = "spectral.preview.predict";
    private TabLayoutMediator tabs;
    private FragmentSpectralPreviewBinding binding;

    public static SpectralPreviewDialogFragment newInstance(Bundle args) {
        SpectralPreviewDialogFragment fragment = new SpectralPreviewDialogFragment();
        fragment.setArguments(args);
        return fragment;
    }

    @Override public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup parent, Bundle saved) {
        binding = FragmentSpectralPreviewBinding.inflate(inflater, parent, false);
        binding.btnButtonCancel.setOnClickListener(v -> dismiss());
        float density = getResources().getDisplayMetrics().density;
        int chartDp = Math.min(410, Math.max(204, getResources().getConfiguration().screenHeightDp / 2));
        binding.vpSpectralChartPages.getLayoutParams().height = Math.round(chartDp * density);
        Bundle args = requireArguments();
        NirSpectralData data = SpectralDataUtils.readNirSpectralDataFromFile(requireContext(),
                args.getString("userPhoneNumber", ""), args.getString("fileName", ""));
        if (data == null || !(readable(data.getmAbsorbanceFloat()) || readable(data.getmReflectanceFloat())
                || readable(data.getmIntensityFloat()) || readable(data.getmReferenceFloat()))) {
            binding.tvPreviewResult.setText(R.string.library_missing);
            binding.spectralTabLayout.setVisibility(View.GONE);
            binding.vpSpectralChartPages.setVisibility(View.GONE);
            return binding.getRoot();
        }
        if (data.getCaptureName() != null) {
            binding.tvPreviewResult.setText(getString(R.string.library_capture_preview,
                    data.getCaptureName(), displayTime(data.getDateTime())));
        } else {
            binding.tvPreviewResult.setText(getString(R.string.spectrum_predict_result_preview,
                    displayTime(data.getDateTime()), data.getPredictResultsDescription()));
        }
        if (requireActivity() instanceof DeviceDetailsActivity) {
            binding.previewPredict.setVisibility(View.VISIBLE);
            binding.previewPredict.setOnClickListener(v -> {
                dismiss();
                getParentFragmentManager().setFragmentResult(PREDICT, args);
            });
        }
        int[] labels = { R.string.tab_absorbance, R.string.tab_reflectance,
                R.string.tab_intensity, R.string.tab_Reference };
        List<ArrayList<mEntry>> series = Arrays.asList(data.getmAbsorbanceFloat(), data.getmReflectanceFloat(),
                data.getmIntensityFloat(), data.getmReferenceFloat());
        binding.vpSpectralChartPages.setAdapter(new FragmentStateAdapter(this) {
            @Override public int getItemCount() { return series.size(); }
            @NonNull @Override public Fragment createFragment(int index) {
                ArrayList<mEntry> curve = series.get(index);
                return ScanResultLineChartFragment.newInstance(index, readable(curve)
                        ? SpectralDataUtils.nirSpectralDataProcessor(curve) : new ArrayList<>());
            }
        });
        tabs = new TabLayoutMediator(binding.spectralTabLayout, binding.vpSpectralChartPages,
                (tab, index) -> tab.setText(labels[index]));
        tabs.attach();
        return binding.getRoot();
    }

    private static boolean readable(List<mEntry> curve) {
        if (curve == null || curve.isEmpty()) return false;
        for (mEntry point : curve) {
            if (point == null || !Float.isFinite(point.getX()) || !Float.isFinite(point.getY())) return false;
        }
        return true;
    }

    private static String displayTime(String value) {
        if (value == null) return "—";
        try {
            return LocalDateTime.parse(value, DateTimeFormatter.ofPattern("uuuuMMdd_HHmmss", Locale.ROOT))
                    .format(DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ROOT));
        } catch (DateTimeParseException otherFormat) {
            return value;
        }
    }

    @Override public void onDestroyView() {
        if (tabs != null) tabs.detach();
        tabs = null;
        binding.vpSpectralChartPages.setAdapter(null);
        binding = null;
        super.onDestroyView();
    }
}
