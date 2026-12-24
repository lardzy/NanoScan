package com.gttcgf.nanoscan.ui;

import android.app.Activity;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.StringRes;

import com.gttcgf.nanoscan.R;

import java.util.function.Predicate;

/** Show inline help only after submission. Never obscure a half-entered value with a popup. */
public final class AccountField implements TextWatcher {
    private final EditText input;
    private final TextView error;
    private final Predicate<String> validator;
    private final int message;
    private View advanceTo;

    public AccountField(EditText input, TextView error, Predicate<String> validator, @StringRes int message) {
        this.input = input;
        this.error = error;
        this.validator = validator;
        this.message = message;
        input.addTextChangedListener(this);
    }

    public AccountField advancePhoneTo(View next) {
        advanceTo = next;
        return this;
    }

    public boolean validate() {
        if (validator.test(input.getText().toString())) return true;
        error.setText(message);
        error.setVisibility(View.VISIBLE);
        input.requestFocus();
        error.post(() -> {
            android.graphics.Rect bounds = new android.graphics.Rect();
            error.getDrawingRect(bounds);
            error.requestRectangleOnScreen(bounds);
        });
        return false;
    }

    @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
    @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}

    @Override public void afterTextChanged(Editable value) {
        if (error.getVisibility() == View.VISIBLE && validator.test(value.toString())) {
            error.setVisibility(View.GONE);
        }
        if (advanceTo != null && input.hasFocus() && value.length() == 11 && validator.test(value.toString())) {
            advanceTo.requestFocus();
        }
    }

    public static void passwordToggle(Activity page, EditText password, Runnable beforeShow) {
        ImageButton toggle = page.findViewById(R.id.password_toggle);
        toggle.setOnClickListener(v -> {
            boolean show = password.getTransformationMethod() instanceof PasswordTransformationMethod;
            if (show && beforeShow != null) beforeShow.run();
            password.setTransformationMethod(show ? HideReturnsTransformationMethod.getInstance()
                    : PasswordTransformationMethod.getInstance());
            password.setSelection(password.length());
            toggle.setImageResource(show ? R.drawable.baseline_visibility_24 : R.drawable.baseline_visibility_off_24);
            toggle.setContentDescription(page.getString(show ? R.string.account_hide : R.string.account_show));
        });
    }
}
