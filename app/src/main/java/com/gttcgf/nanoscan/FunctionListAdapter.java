package com.gttcgf.nanoscan;

import android.annotation.SuppressLint;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.CheckBox;
import android.widget.RadioButton;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.gttcgf.nanoscan.databinding.CardLayoutForScanFunctionBinding;

import java.util.List;

public final class FunctionListAdapter extends RecyclerView.Adapter<FunctionListAdapter.Mode> {
    private final List<FunctionItem> modes;
    private boolean clickable = true;

    FunctionListAdapter(List<FunctionItem> modes) { this.modes = modes; }

    @NonNull @Override public Mode onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        return new Mode(CardLayoutForScanFunctionBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override public int getItemCount() { return modes.size(); }

    @Override public void onBindViewHolder(@NonNull Mode holder, int position) {
        FunctionItem mode = modes.get(position);
        boolean on = mode.isSelected();
        CardLayoutForScanFunctionBinding b = holder.binding;
        View root = b.getRoot();
        root.setEnabled(clickable);
        root.setSelected(on);
        root.setClipToOutline(true);
        root.setContentDescription(mode.getFunctionDescription());
        root.setBackgroundResource(on ? R.drawable.optic_selected : R.drawable.optic_input);
        int color = root.getContext().getColor(on ? R.color.optical_blue : R.color.subtle_ink);
        b.ivScanFunction.setImageResource(mode.isSingleChoice() ? mode.getImageResId()
                : on ? R.drawable.baseline_check_circle_24 : R.drawable.optic_factory);
        b.ivScanFunction.setImageTintList(ColorStateList.valueOf(color));
        b.tvScanFunctionContent.setTextColor(color);
        b.tvScanFunctionContent.setText(mode.getFunctionDescription());
        root.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View v, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(v,info);
                info.setClassName((mode.isSingleChoice() ? RadioButton.class : CheckBox.class).getName());
                info.setCheckable(true);
                info.setChecked(mode.isSelected());
            }
        });
    }

    @SuppressLint("NotifyDataSetChanged")
    private void select(int position) {
        if (!clickable || position == RecyclerView.NO_POSITION) return;
        FunctionItem chosen = modes.get(position);
        if (chosen.isSingleChoice()) {
            for (FunctionItem mode : modes) if (mode.isSingleChoice()) mode.setSelected(mode == chosen);
        } else chosen.setSelected(!chosen.isSelected());
        notifyDataSetChanged();
    }

    public void setClickable(boolean enabled) {
        if (enabled == clickable) return;
        clickable = enabled;
        notifyItemRangeChanged(0,modes.size());
    }

    final class Mode extends RecyclerView.ViewHolder {
        final CardLayoutForScanFunctionBinding binding;
        Mode(CardLayoutForScanFunctionBinding b) {
            super(b.getRoot());
            binding = b;
            itemView.setOnClickListener(v -> select(getAdapterPosition()));
        }
    }
}
