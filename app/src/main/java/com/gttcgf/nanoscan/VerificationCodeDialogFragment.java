package com.gttcgf.nanoscan;

import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.gttcgf.nanoscan.data.network.ApiClient;
import com.gttcgf.nanoscan.databinding.DialogVerificationCodeImageBinding;
import com.gttcgf.nanoscan.ui.OpticPanelFragment;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

public class VerificationCodeDialogFragment extends OpticPanelFragment {
    public static final String RESULT = "verification.code";
    private DialogVerificationCodeImageBinding ui;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Call request;
    private long nextRefresh;

    public static VerificationCodeDialogFragment newInstance(String phone) {
        VerificationCodeDialogFragment fragment = new VerificationCodeDialogFragment();
        Bundle args = new Bundle();
        args.putString("PHONE_NUMBER", phone);
        fragment.setArguments(args);
        return fragment;
    }

    @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                                       @Nullable Bundle saved) {
        ui = DialogVerificationCodeImageBinding.inflate(inflater, container, false);
        return ui.getRoot();
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        ui.buttonConfirm.setOnClickListener(v -> {
            if (!v.isEnabled()) return;
            String code = ui.editTextVerificationInput.getText().toString().trim();
            if (!code.matches("[a-zA-Z0-9]{6}")) {
                ui.inputError.setText("请输入 6 位英文字母或数字");
                ui.inputError.setVisibility(View.VISIBLE);
                ui.editTextVerificationInput.requestFocus();
                return;
            }
            Bundle result = new Bundle();
            result.putString("code", code);
            finish(result);
        });
        ui.editTextVerificationInput.setOnEditorActionListener((v, action, key) ->
                action == EditorInfo.IME_ACTION_DONE && ui.buttonConfirm.performClick());
        ui.buttonCancel.setOnClickListener(v -> finish(new Bundle()));
        ui.refreshCode.setClipToOutline(true);
        ui.refreshCode.setOnClickListener(v -> {
            if (request == null && SystemClock.uptimeMillis() >= nextRefresh) {
                nextRefresh = SystemClock.uptimeMillis() + 1000;
                fetch();
            }
        });
        fetch();
    }

    private void finish(Bundle result) {
        getParentFragmentManager().setFragmentResult(RESULT, result);
        dismiss();
    }

    @Override public void onCancel(@NonNull DialogInterface dialog) {
        getParentFragmentManager().setFragmentResult(RESULT, new Bundle());
        super.onCancel(dialog);
    }

    protected Call newRequest(String phone) {
        Request message = new Request.Builder().url(ApiClient.BASE_URL + "/captcha/" + phone).build();
        return ApiClient.getClient().newCall(message);
    }

    private void fetch() {
        ui.progressBar.setVisibility(View.VISIBLE);
        ui.imageViewVerificationCode.setVisibility(View.GONE);
        ui.captchaRetry.setVisibility(View.GONE);
        ui.captchaTip.setText(R.string.dialog_captcha_load);
        ui.captchaTip.setVisibility(View.VISIBLE);
        ui.editTextVerificationInput.setText("");
        ui.inputError.setVisibility(View.GONE);
        ui.buttonConfirm.setEnabled(false);
        ui.refreshCode.setEnabled(false);
        request = newRequest(requireArguments().getString("PHONE_NUMBER"));
        request.enqueue(new Callback() {
            @Override public void onFailure(@NonNull Call call, @NonNull IOException error) {
                complete(call, null);
            }

            @Override public void onResponse(@NonNull Call call, @NonNull Response response) {
                try (Response closeable = response) {
                    complete(call, closeable.isSuccessful() ? decode(closeable.body()) : null);
                } catch (IOException | JSONException | IllegalArgumentException invalid) {
                    complete(call, null);
                }
            }
        });
    }

    static Bitmap decode(@Nullable ResponseBody body) throws IOException, JSONException {
        if (body == null) return null;
        byte[] bytes;
        if (body.contentType() != null && "json".equals(body.contentType().subtype())) {
            String encoded = new JSONObject(body.string()).getString("captcha_img");
            bytes = Base64.decode(encoded.substring(encoded.indexOf(',') + 1), Base64.DEFAULT);
        } else {
            bytes = body.bytes();
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
    }

    private void complete(Call call, @Nullable Bitmap bitmap) {
        main.post(() -> {
            if (ui == null || request != call) return;
            request = null;
            boolean ready = bitmap != null;
            ui.progressBar.setVisibility(View.GONE);
            ui.imageViewVerificationCode.setImageBitmap(bitmap);
            ui.imageViewVerificationCode.setVisibility(ready ? View.VISIBLE : View.GONE);
            ui.captchaRetry.setVisibility(ready ? View.GONE : View.VISIBLE);
            ui.captchaTip.setText(R.string.dialog_captcha_refresh);
            ui.captchaTip.setVisibility(ready ? View.VISIBLE : View.GONE);
            ui.refreshCode.setContentDescription(getString(ready
                    ? R.string.dialog_captcha_refresh : R.string.dialog_captcha_retry));
            ui.buttonConfirm.setEnabled(ready);
            ui.refreshCode.setEnabled(true);
            if (!ready) nextRefresh = 0;
        });
    }

    @Override public void onDestroyView() {
        if (request != null) request.cancel();
        request = null;
        ui = null;
        super.onDestroyView();
    }
}
