package com.gttcgf.nanoscan.guidingSteps;

import android.content.res.Configuration;
import android.view.LayoutInflater;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.gttcgf.nanoscan.R;
import com.gttcgf.nanoscan.databinding.GuidePageBinding;
import com.gttcgf.nanoscan.ui.OpticalView;

final class GuideStepAdapter extends RecyclerView.Adapter<GuideStepAdapter.Page> {
    private static final int[] TITLES = {R.string.optic_intro_device, R.string.optic_intro_samples,
            R.string.optic_intro_report};
    private static final int[] TEXT = {R.string.optic_intro_pair, R.string.optic_intro_measure,
            R.string.optic_intro_screen};
    private static final OpticalView.Scene[] SCENES = {OpticalView.Scene.CONNECT, OpticalView.Scene.POINTS,
            OpticalView.Scene.CAPTURE};
    private int current;

    @Override public int getItemCount() { return TITLES.length; }

    void select(int index) {
        if (index == current) return;
        int previous = current;
        current = index;
        notifyItemChanged(previous, "visibility");
        notifyItemChanged(current, "visibility");
    }

    @NonNull @Override public Page onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        return new Page(GuidePageBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override public void onBindViewHolder(@NonNull Page page, int index) {
        GuidePageBinding b = page.binding;
        b.guideNumber.setText(b.getRoot().getResources().getString(R.string.optic_guide_label, index+1, getItemCount()));
        b.guideTitle.setText(TITLES[index]);
        b.guideContentText.setText(TEXT[index]);
        if (index == 1) b.cloth.setImageResource(R.drawable.optic_cloth);
        b.cloth.setVisibility(index == 1 ? View.VISIBLE : View.GONE);
        b.optics.setScene(SCENES[index]);
        b.optics.setActive(index == current);
    }

    static final class Page extends RecyclerView.ViewHolder {
        final GuidePageBinding binding;
        Page(GuidePageBinding b) {
            super(b.getRoot());
            binding = b;
            b.art.setClipToOutline(true);
            Configuration config = itemView.getResources().getConfiguration();
            float dp = itemView.getResources().getDisplayMetrics().density;
            boolean split = config.screenWidthDp >= 600;
            LinearLayout.LayoutParams art = (LinearLayout.LayoutParams) b.art.getLayoutParams();
            if (split) {
                b.guideContent.setOrientation(LinearLayout.HORIZONTAL);
                b.guideContent.setBaselineAligned(false);
                LinearLayout.LayoutParams copy = (LinearLayout.LayoutParams) b.copy.getLayoutParams();
                copy.topMargin = 0;
                copy.setMarginStart((int) (20*dp));
                copy.width = art.width = 0;
                copy.weight = art.weight = 1;
                art.height = (int) (Math.max(160, Math.min(410, config.screenHeightDp-192))*dp);
            } else {
                b.guideContent.setGravity(Gravity.TOP);
                b.guideContent.setPaddingRelative((int) (20*dp),
                        (int) (Math.max(8, Math.min(54, (config.screenHeightDp-660)*.24f))*dp),
                        (int) (20*dp), (int) (10*dp));
                boolean compact = config.screenHeightDp < 630 ||
                        (config.screenHeightDp < 730 && config.fontScale > 1.15f);
                if (compact) {
                    ((LinearLayout.LayoutParams)b.copy.getLayoutParams()).topMargin = (int)(13*dp);
                    ((LinearLayout.LayoutParams)b.guideTitle.getLayoutParams()).topMargin = (int)(6*dp);
                    ((LinearLayout.LayoutParams)b.guideContentText.getLayoutParams()).topMargin = (int)(8*dp);
                    b.guideTitle.setTextSize(20);
                    b.guideContentText.setTextSize(14);
                    b.guideContentText.setLineSpacing(3*dp,1);
                }
                art.height = (int) (Math.max(100, Math.min(420, config.screenHeightDp *
                        (compact ? .24f : .43f)))*dp);
            }
        }
    }
}
