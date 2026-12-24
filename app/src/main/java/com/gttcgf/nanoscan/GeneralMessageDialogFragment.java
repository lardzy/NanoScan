package com.gttcgf.nanoscan;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.gttcgf.nanoscan.ui.OpticPanelFragment;

public class GeneralMessageDialogFragment extends OpticPanelFragment {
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

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle state) {
        View view = inflater.inflate(R.layout.general_message_dialog, container, false);
        Bundle args = requireArguments();
        boolean success = args.getInt("type") == MESSAGE_TYPE_CHECK;
        ImageView icon = view.findViewById(R.id.iv_icon);
        icon.setBackgroundResource(success ? R.drawable.optic_check_badge : R.drawable.optic_alert_badge);
        icon.setImageResource(success ? R.drawable.optic_check : R.drawable.optic_alert);
        icon.setImageTintList(requireContext().getColorStateList(success ? R.color.positive : R.color.critical));
        ((TextView) view.findViewById(R.id.tv_title)).setText(args.getString("title"));
        ((TextView) view.findViewById(R.id.tv_message_content)).setText(args.getString("message"));
        view.findViewById(R.id.btn_accept).setOnClickListener(button -> {
            button.setEnabled(false);
            if (args.getBoolean("finish", true)) requireActivity().finish();
            dismiss();
        });
        return view;
    }
}
