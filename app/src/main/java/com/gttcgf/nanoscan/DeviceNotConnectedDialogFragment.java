package com.gttcgf.nanoscan;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.viewpager2.widget.ViewPager2;

import com.gttcgf.nanoscan.databinding.FragmentDeviceNotConnectedDialogLayoutBinding;
import com.gttcgf.nanoscan.ui.OpticPanelFragment;

public final class DeviceNotConnectedDialogFragment extends OpticPanelFragment {
    private static final int[] STEPS = {R.string.troubleshooting_prompt_text_step_1,
            R.string.troubleshooting_prompt_text_step_2, R.string.troubleshooting_prompt_text_step_3};

    public static DeviceNotConnectedDialogFragment newInstance() {
        return new DeviceNotConnectedDialogFragment();
    }

    @Override public void onCreate(@Nullable Bundle saved) {
        super.onCreate(saved);
        setCancelable(false);
    }

    @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                                       @Nullable Bundle state) {
        FragmentDeviceNotConnectedDialogLayoutBinding ui =
                FragmentDeviceNotConnectedDialogLayoutBinding.inflate(inflater, container, false);
        ViewPager2 pages = ui.vpCourseExample;
        pages.setClipToOutline(true);
        pages.setAdapter(new DeviceNotConnectedTutorialAdapter());
        ui.previousCheck.setOnClickListener(v -> pages.setCurrentItem(pages.getCurrentItem() - 1));
        ui.nextCheck.setOnClickListener(v -> {
            if (pages.getCurrentItem() == STEPS.length - 1) requireActivity().finish();
            else pages.setCurrentItem(pages.getCurrentItem() + 1);
        });
        ui.buttonQuit.setOnClickListener(v -> requireActivity().finish());
        // The pager may deliver its first or restored selection during measure. Give the
        // labels a size immediately and apply the restored page after layout has settled.
        describe(ui, pages.getCurrentItem());
        pages.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override public void onPageSelected(int position) {
                pages.post(() -> {
                    if (pages.isAttachedToWindow()) describe(ui, pages.getCurrentItem());
                });
            }
        });
        return ui.getRoot();
    }

    private void describe(FragmentDeviceNotConnectedDialogLayoutBinding ui, int index) {
        boolean last = index == STEPS.length - 1;
        ui.tvDescribe.setText(STEPS[index]);
        ui.checkStep.setText(getString(R.string.dialog_check_step, index + 1, STEPS.length));
        ui.previousCheck.setVisibility(index == 0 ? View.GONE : View.VISIBLE);
        ui.nextCheck.setText(last ? R.string.dialog_exit_scan : R.string.dialog_next);
    }
}
