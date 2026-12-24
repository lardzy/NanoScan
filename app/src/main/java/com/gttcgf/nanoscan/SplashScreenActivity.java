package com.gttcgf.nanoscan;

import android.animation.ValueAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.appcompat.app.AppCompatActivity;

public final class SplashScreenActivity extends AppCompatActivity {
    private View brand;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_splash_screen);
        brand = findViewById(R.id.intro_brand);
        if (ValueAnimator.areAnimatorsEnabled()) {
            brand.setAlpha(.15f);
            brand.animate().alpha(1f).setDuration(490).setInterpolator(new DecelerateInterpolator())
                    .withEndAction(this::openHome).start();
        } else openHome();
    }

    private void openHome() {
        if (isFinishing() || isDestroyed()) return;
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    @Override protected void onDestroy() {
        brand.animate().cancel();
        super.onDestroy();
    }
}
