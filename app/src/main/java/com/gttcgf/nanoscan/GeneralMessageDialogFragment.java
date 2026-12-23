package com.gttcgf.nanoscan;

import android.app.Dialog;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

public class GeneralMessageDialogFragment extends DialogFragment {
    public static final int MESSAGE_TYPE_ERROR = 0;
    public static final int MESSAGE_TYPE_CHECK = 1;

    public static GeneralMessageDialogFragment newInstance(int type, String title, String content) {
        Bundle args = new Bundle();
        args.putInt("type", type);
        args.putString("title", title);
        args.putString("message", content);
        GeneralMessageDialogFragment fragment = new GeneralMessageDialogFragment();
        fragment.setArguments(args);
        return fragment;
    }

    public void setDialogFinishActivity(boolean finish) {
        requireArguments().putBoolean("finish", finish);
    }

    @Override
    public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        setCancelable(false);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle state) {
        Dialog dialog = super.onCreateDialog(state);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(false);
        return dialog;
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle state) {
        View view = inflater.inflate(R.layout.general_message_dialog, container, false);
        Bundle args = requireArguments();
        ((ImageView) view.findViewById(R.id.iv_icon)).setImageResource(
                args.getInt("type") == MESSAGE_TYPE_CHECK
                        ? R.drawable.baseline_check_circle_24 : R.drawable.baseline_error_24);
        ((TextView) view.findViewById(R.id.tv_title)).setText(args.getString("title"));
        ((TextView) view.findViewById(R.id.tv_message_content)).setText(args.getString("message"));
        view.findViewById(R.id.btn_accept).setOnClickListener(button -> {
            button.setEnabled(false);
            if (args.getBoolean("finish", true)) requireActivity().finish();
            dismiss();
        });
        return view;
    }

    @Override
    public void onStart() {
        super.onStart();
        Window window = requireDialog().getWindow();
        if (window == null) return;
        window.setBackgroundDrawableResource(R.drawable.rounded_rectangle);
        window.setWindowAnimations(R.style.DialogAnimation);
        window.setGravity(Gravity.BOTTOM);
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                (int) (getResources().getDisplayMetrics().heightPixels * 0.6));
    }
}
