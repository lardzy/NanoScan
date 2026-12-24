package com.gttcgf.nanoscan;

import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

/** The descriptions are read aloud by the sibling live region. */
final class DeviceNotConnectedTutorialAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private static final int[] PHOTOS = {R.drawable.check_device_bottom, R.drawable.check_device_front,
            R.drawable.check_phone_bluetooth};

    @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        ImageView photo = new ImageView(parent.getContext());
        photo.setLayoutParams(new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        int gap = Math.round(12 * parent.getResources().getDisplayMetrics().density);
        photo.setPadding(gap, gap, gap, gap);
        photo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        photo.setImportantForAccessibility(ImageView.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return new RecyclerView.ViewHolder(photo) {};
    }

    @Override public int getItemCount() { return PHOTOS.length; }

    @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        ((ImageView) holder.itemView).setImageResource(PHOTOS[position]);
    }
}
