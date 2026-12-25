package com.gttcgf.nanoscan.guidingSteps;

import android.content.res.Configuration;
import android.view.LayoutInflater;
import android.view.Gravity;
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
        b.optics.setScene(SCENES[index]);
        b.optics.setActive(index == current);
    }

    static final class Page extends RecyclerView.ViewHolder {
        final GuidePageBinding binding;
        Page(GuidePageBinding b) {
            super(b.getRoot());
            binding = b;
            Configuration config = itemView.getResources().getConfiguration();
            float dp = itemView.getResources().getDisplayMetrics().density;
            boolean split = config.screenWidthDp >= 600 ||
                    (config.orientation == Configuration.ORIENTATION_LANDSCAPE && config.screenWidthDp >= 480);
            boolean shortRow = split && config.screenHeightDp < 480;
            boolean compact = shortRow || (!split && (config.screenHeightDp < 630 ||
                    config.fontScale > 1.45f || (config.screenHeightDp < 730 && config.fontScale > 1.15f)));
            LinearLayout.LayoutParams art = (LinearLayout.LayoutParams) b.optics.getLayoutParams();
            LinearLayout.LayoutParams copy = (LinearLayout.LayoutParams) b.copy.getLayoutParams();
            if (split) {
                b.guideContent.setOrientation(LinearLayout.HORIZONTAL);
                b.guideContent.setBaselineAligned(false);
                copy.topMargin = 0;
                copy.setMarginStart((int) ((shortRow ? 14 : 20)*dp));
                copy.width = art.width = 0;
                copy.weight = shortRow ? .58f : .5f;
                art.weight = 1 - copy.weight;
                // Let the viewport decide the height after system bars and navigation.
                // A fixed minimum here used to hide the lower measurement marker.
                if (shortRow) {
                    b.guideContent.setPaddingRelative((int)(16*dp), 0, (int)(16*dp), 0);
                    b.copy.setPaddingRelative((int)(4*dp), 0, (int)(4*dp), 0);
                    b.guideNumber.setTextSize(13);
                    art.height = ViewGroup.LayoutParams.MATCH_PARENT;
                } else {
                    art.height = (int) (Math.min(410, config.screenHeightDp-192)*dp);
                }
            } else {
                b.guideContent.setGravity(Gravity.TOP);
                b.guideContent.setPaddingRelative((int) (20*dp),
                        (int) (Math.max(8, Math.min(54, (config.screenHeightDp-660)*.24f))*dp),
                        (int) (20*dp), (int) (10*dp));
                if (compact) copy.topMargin = (int)(13*dp);
                float share = config.fontScale > 1.45f ? .17f : compact ? .24f : .43f;
                art.height = (int) (Math.max(86, Math.min(420, config.screenHeightDp * share)) * dp);
            }
            if (compact) {
                ((LinearLayout.LayoutParams)b.guideTitle.getLayoutParams()).topMargin = (int)((shortRow ? 3 : 6)*dp);
                ((LinearLayout.LayoutParams)b.guideContentText.getLayoutParams()).topMargin = (int)((shortRow ? 5 : 8)*dp);
                b.guideTitle.setTextSize(20);
                b.guideContentText.setTextSize(14);
                b.guideContentText.setLineSpacing((shortRow ? 2 : 3)*dp, 1);
            }
        }
    }
}
