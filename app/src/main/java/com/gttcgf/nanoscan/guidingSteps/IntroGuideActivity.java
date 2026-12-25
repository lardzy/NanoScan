package com.gttcgf.nanoscan.guidingSteps;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.viewpager2.widget.ViewPager2;

import com.gttcgf.nanoscan.DeviceListActivity;
import com.gttcgf.nanoscan.MainActivity;
import com.gttcgf.nanoscan.R;
import com.gttcgf.nanoscan.databinding.ActivityIntroGuideBinding;

public final class IntroGuideActivity extends AppCompatActivity {
    private static final String REPLAY = "guide.replay";
    private ActivityIntroGuideBinding binding;
    private boolean replay;

    public static Intent replay(Context context) {
        return new Intent(context, IntroGuideActivity.class).putExtra(REPLAY, true);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        EdgeToEdge.enable(this);
        binding = ActivityIntroGuideBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        replay = getIntent().getBooleanExtra(REPLAY, false);
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left,bars.top,bars.right,bars.bottom);
            return insets;
        });
        GuideStepAdapter adapter = new GuideStepAdapter();
        binding.viewPager.setAdapter(adapter);
        binding.skip.setText(replay ? R.string.optic_back_home : R.string.optic_skip);
        binding.skip.setOnClickListener(v -> leave(false));
        binding.previousStep.setOnClickListener(v -> previous());
        binding.nextStep.setOnClickListener(v -> {
            int next = binding.viewPager.getCurrentItem() + 1;
            if (next == adapter.getItemCount()) leave(!replay);
            else binding.viewPager.setCurrentItem(next);
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { previous(); }
        });
        binding.viewPager.setPageTransformer((page, position) ->
                page.setAlpha(1f-.42f*Math.min(1f, Math.abs(position))));
        binding.viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override public void onPageSelected(int index) {
                updateNavigation(index,adapter.getItemCount());
                binding.viewPager.post(() -> adapter.select(binding.viewPager.getCurrentItem()));
            }
        });
        updateNavigation(binding.viewPager.getCurrentItem(),adapter.getItemCount());
    }

    @Override protected void onRestoreInstanceState(Bundle state) {
        super.onRestoreInstanceState(state);
        // Restore the back button before the first measure. ViewPager2 can otherwise
        // reveal it during layout, leaving a zero-width button until the next swipe.
        updateNavigation(binding.viewPager.getCurrentItem(), binding.viewPager.getAdapter().getItemCount());
    }

    private void updateNavigation(int page, int count) {
        boolean last = page == count-1;
        binding.previousStep.setVisibility(page == 0 ? View.GONE : View.VISIBLE);
        binding.nextStep.setText(!last ? R.string.next_step :
                replay ? R.string.optic_guide_done : R.string.optic_bind);
        binding.nextStep.setIconResource(last && replay ? R.drawable.optic_check : R.drawable.optic_arrow);
    }

    private void previous() {
        int page = binding.viewPager.getCurrentItem();
        if (page > 0) binding.viewPager.setCurrentItem(page-1);
        else leave(false);
    }

    private void leave(boolean addInstrument) {
        if (isFinishing()) return;
        if (!replay) {
            getSharedPreferences("default", MODE_PRIVATE).edit()
                    .putBoolean(getString(R.string.pref_first_run), false).apply();
            // Make the home page the back destination even if Bluetooth setup is cancelled.
            startActivity(new Intent(this, MainActivity.class));
            if (addInstrument) startActivity(DeviceListActivity.addNearby(this));
        }
        finish();
    }
}
