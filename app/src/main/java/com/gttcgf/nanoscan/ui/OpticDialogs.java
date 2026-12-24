package com.gttcgf.nanoscan.ui;

import android.app.Dialog;
import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;
import androidx.lifecycle.LifecycleOwner;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.gttcgf.nanoscan.DeviceItem;
import com.gttcgf.nanoscan.R;
import com.gttcgf.nanoscan.databinding.ModifyDeviceInformationDialogLayoutBinding;
import com.gttcgf.nanoscan.databinding.OpticChoiceBinding;
import com.gttcgf.nanoscan.databinding.OpticChoiceListBinding;
import com.gttcgf.nanoscan.databinding.OpticSampleNameBinding;

import java.util.function.Consumer;
import java.util.function.Predicate;

/** Consistent transient choices and forms. Long-lived operations use DialogFragment. */
public final class OpticDialogs {
    private OpticDialogs() {}

    public static MaterialAlertDialogBuilder alert(Context context) {
        return builder(context, R.style.OpticDialogTheme);
    }

    public static MaterialAlertDialogBuilder warning(Context context) {
        return builder(context, R.style.OpticDialogWarningTheme);
    }

    private static MaterialAlertDialogBuilder builder(Context context, int theme) {
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        int inset = Math.max(Math.round(metrics.density * 16),
                Math.round((metrics.widthPixels - 420 * metrics.density) / 2));
        int vertical = Math.round(metrics.density * 12);
        return new MaterialAlertDialogBuilder(context, theme) {
            @Override public AlertDialog create() {
                AlertDialog dialog = super.create();
                if (context instanceof LifecycleOwner) {
                    Lifecycle lifecycle = ((LifecycleOwner) context).getLifecycle();
                    LifecycleEventObserver close = (owner, event) -> {
                        if (event == Lifecycle.Event.ON_DESTROY) dialog.dismiss();
                    };
                    lifecycle.addObserver(close);
                    dialog.setOnDismissListener(ignored -> lifecycle.removeObserver(close));
                }
                return dialog;
            }
        }.setBackground(androidx.appcompat.content.res.AppCompatResources.getDrawable(context, R.drawable.optic_dialog))
                .setBackgroundInsetStart(inset).setBackgroundInsetEnd(inset)
                .setBackgroundInsetTop(vertical).setBackgroundInsetBottom(vertical);
    }

    /** Use after DialogFragment attaches its window. ScrollView bounds tall forms and large text. */
    public static void fit(Dialog dialog) {
        Window window = dialog.getWindow();
        if (window == null) return;
        DisplayMetrics display = window.getContext().getResources().getDisplayMetrics();
        int width = Math.min(Math.round(420 * display.density),
                display.widthPixels - Math.round(32 * display.density));
        window.setWindowAnimations(R.style.OpticDialogMotion);
        window.setBackgroundDrawableResource(R.drawable.optic_dialog);
        window.setDimAmount(.36f);
        window.setGravity(Gravity.CENTER);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static final class Choice {
        final int icon, title;
        final CharSequence detail;
        final Runnable action;

        public Choice(@DrawableRes int icon, @StringRes int title, CharSequence detail, Runnable action) {
            this.icon = icon;
            this.title = title;
            this.detail = detail;
            this.action = action;
        }
    }

    /** A negative selected index denotes two distinct, equally available actions. */
    public static void choose(Context host, @StringRes int title, int selected, Choice first, Choice second) {
        OpticChoiceListBinding form = OpticChoiceListBinding.inflate(LayoutInflater.from(host));
        AlertDialog dialog = alert(host).setTitle(title).setView(form.getRoot())
                .setNegativeButton(R.string.cancel, null).create();
        bind(dialog, form.first, first, selected == 0);
        bind(dialog, form.second, second, selected == 1);
        dialog.show();
    }

    private static void bind(AlertDialog dialog, OpticChoiceBinding ui, Choice option, boolean selected) {
        View card = ui.getRoot();
        ui.choiceIcon.setImageResource(option.icon);
        ui.choiceTitle.setText(option.title);
        ui.choiceNote.setText(option.detail);
        card.setFocusable(true);
        card.setSelected(selected);
        card.setClipToOutline(true);
        if (selected) {
            card.setBackgroundResource(R.drawable.optic_selected);
            ui.choiceMarker.setImageResource(R.drawable.optic_check);
            ui.choiceMarker.setImageTintList(card.getContext().getColorStateList(R.color.optical_blue));
        }
        card.setOnClickListener(v -> {
            if (!dialog.isShowing()) return;
            dialog.dismiss();
            option.action.run();
        });
    }

    public static void sampleName(Context host, String title, String detail, String initial, Consumer<String> save) {
        OpticSampleNameBinding form = OpticSampleNameBinding.inflate(LayoutInflater.from(host));
        form.sampleDetail.setText(detail);
        form.sampleName.setText(initial);
        editor(host, title, form.getRoot(), form.sampleName, form.inputError, 64, name -> {
            save.accept(name);
            return true;
        });
    }

    public static void device(Context host, DeviceItem item, Predicate<String> rename, @Nullable Runnable remove) {
        ModifyDeviceInformationDialogLayoutBinding form =
                ModifyDeviceInformationDialogLayoutBinding.inflate(LayoutInflater.from(host));
        form.deviceNameInput.setText(item.getDeviceName());
        form.deviceTypeInput.setText(item.getDeviceType());
        form.deviceInfoInput.setText(item.getDeviceMac());
        AlertDialog dialog = editor(host, host.getString(R.string.library_info), form.getRoot(),
                form.deviceNameInput, form.inputError, 20, name -> name.equals(item.getDeviceName()) || rename.test(name));
        if (remove != null) {
            form.removeDevice.setVisibility(View.VISIBLE);
            form.removeDevice.setOnClickListener(v -> {
                dialog.dismiss();
                remove.run();
            });
        }
    }

    private static AlertDialog editor(Context host, String title, View content, EditText input, TextView error,
                                      int limit, Predicate<String> save) {
        AlertDialog dialog = alert(host).setTitle(title).setView(content)
                .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.screening_save, null).show();
        View accept = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable value) { error.setVisibility(View.GONE); }
        });
        accept.setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty() || name.length() > limit) {
                input.requestFocus();
                error.setText(input.getHint());
                error.setVisibility(View.VISIBLE);
            } else if (save.test(name)) {
                dialog.dismiss();
            }
        });
        input.setOnEditorActionListener((view, action, key) ->
                action == EditorInfo.IME_ACTION_DONE && accept.performClick());
        return dialog;
    }
}
