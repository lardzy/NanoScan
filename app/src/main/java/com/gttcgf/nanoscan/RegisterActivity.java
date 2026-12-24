package com.gttcgf.nanoscan;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.DialogFragment;

import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;
import com.gttcgf.nanoscan.data.network.ApiClient;
import com.gttcgf.nanoscan.data.network.ApiErrorParser;
import com.gttcgf.nanoscan.ui.AccountField;
import com.gttcgf.nanoscan.tools.InputDataVerificationUtils;
import com.gttcgf.nanoscan.tools.PortraitCaptureActivity;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class RegisterActivity extends AppCompatActivity {
    private AccountField phoneField, passwordField, captchaField, deviceField;
    private EditText phone_number, sms_verification_code, password, check_code;
    private ProgressBar progress;
    private Button register_button;
    private ImageButton imageButton_back;
    private TextView get_verification_code, register;
    private Handler handler;
    private int fetchCaptchaSecondsRemaining;
    // 用于获取短信验证码按钮的倒计时
    private final Runnable updateCountdownRunnable = new Runnable() {
        @Override
        public void run() {
            if (fetchCaptchaSecondsRemaining > 0) {
                get_verification_code.setEnabled(false);
                get_verification_code.setText(getString(R.string.account_countdown, fetchCaptchaSecondsRemaining));
                fetchCaptchaSecondsRemaining--;
                handler.postDelayed(this, 1000);
            } else {
                get_verification_code.setEnabled(register_button.isEnabled());
                get_verification_code.setText(getResources().getString(R.string.get_verification_code));
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_register);

        handler = new Handler(Looper.getMainLooper());
        // 初始化布局组件
        initialComponent();
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.ime() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });
    }

    // 将扫描授权码赋值到文本框。
    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        IntentResult result = IntentIntegrator.parseActivityResult(requestCode, resultCode, data);
        if (result != null) {
            if (result.getContents() == null) {
                Toast.makeText(this, "扫描取消", Toast.LENGTH_LONG).show();
            } else {
                check_code.setText(result.getContents());
                check_code.setSelection(check_code.getText().length());
            }
        } else {
            super.onActivityResult(requestCode, resultCode, data);
        }
    }

    // 初始化布局组件
    private void initialComponent() {
        phone_number = findViewById(R.id.phone_number);
        sms_verification_code = findViewById(R.id.sms_verification_code);
        password = findViewById(R.id.password);
        check_code = findViewById(R.id.check_code);
        register_button = findViewById(R.id.register_button);
        imageButton_back = findViewById(R.id.imageButton_back);
        get_verification_code = findViewById(R.id.get_verification_code);
        register = findViewById(R.id.register);
        progress = findViewById(R.id.progress);

        phoneField = new AccountField(phone_number, findViewById(R.id.phone_error),
                InputDataVerificationUtils::phoneNumberInputVerification, R.string.account_phone_error)
                .advancePhoneTo(sms_verification_code);
        passwordField = new AccountField(password, findViewById(R.id.password_error),
                InputDataVerificationUtils::passwordInputVerification, R.string.account_password_error);
        captchaField = new AccountField(sms_verification_code, findViewById(R.id.code_error),
                InputDataVerificationUtils::smsVerificationCodeVerification, R.string.account_code_error);
        deviceField = new AccountField(check_code, findViewById(R.id.device_code_error),
                InputDataVerificationUtils::checkCodeVerification, R.string.account_device_error);
        password.setAutofillHints("newPassword");
        AccountField.passwordToggle(this, password, null);
        findViewById(R.id.scan_qr).setOnClickListener(v -> {
            IntentIntegrator integrator = new IntentIntegrator(this);
            integrator.setOrientationLocked(true);
            integrator.setCaptureActivity(PortraitCaptureActivity.class);
            integrator.initiateScan();
        });
        imageButton_back.setOnClickListener(v -> finish());
        register.setOnClickListener(v -> {
            startActivity(new Intent(this, LoginActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
            finish();
        });

        getSupportFragmentManager().setFragmentResultListener(VerificationCodeDialogFragment.RESULT,
                this, (key, result) -> {
                    String code = result.getString("code", "");
                    if (!code.isEmpty()) {
                        sms_verification_code.setText(code);
                        startCountingDown(5);
                    }
                });
        // 获取验证码按钮的点击事件
        get_verification_code.setOnClickListener(v -> {
            if (!phoneField.validate() || getSupportFragmentManager().isStateSaved()
                    || getSupportFragmentManager().findFragmentByTag("VerificationCodeDialogFragment") != null) return;

            DialogFragment df = VerificationCodeDialogFragment.newInstance(phone_number.getText().toString());
            // 显示弹窗
            df.show(getSupportFragmentManager(), "VerificationCodeDialogFragment");

        });

        register_button.setOnClickListener(v -> {
            if (!checkComponents()) return;
            setComponentsEnabled(false);
            try {
                serverVerification();
            } catch (JSONException e) {
                registrationFailed(getString(R.string.account_review));
            }
        });
    }

    private void registrationFailed(String message) {
        runOnUiThread(() -> {
            if (isDestroyed() || isFinishing()) return;
            setComponentsEnabled(true);
            sms_verification_code.setText("");
            if (getSupportFragmentManager().isStateSaved()) return;
            GeneralMessageDialogFragment error = GeneralMessageDialogFragment.newInstance(
                    GeneralMessageDialogFragment.MESSAGE_TYPE_ERROR, getString(R.string.account_error),
                    message == null || message.trim().isEmpty() ? getString(R.string.account_review) : message);
            error.setDialogFinishActivity(false);
            error.show(getSupportFragmentManager(), "register.error");
        });
    }

    private void registrationComplete(String token) {
        runOnUiThread(() -> {
            if (isDestroyed() || isFinishing()) return;
            getSharedPreferences("default", MODE_PRIVATE).edit()
                    .putString(getString(R.string.pref_user_phone_number), phone_number.getText().toString())
                    .putString(getString(R.string.pref_user_password), password.getText().toString())
                    .putString(getString(R.string.pref_user_token), token).apply();
            Toast.makeText(this, "注册成功", Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(updateCountdownRunnable);
        super.onDestroy();
    }

    private void startCountingDown(int i) {
        if (i <= 0) {
            return;
        }
        fetchCaptchaSecondsRemaining = i;
        handler.removeCallbacks(updateCountdownRunnable);
        handler.post(updateCountdownRunnable);
    }

    private boolean checkComponents() {
        return phoneField.validate() && captchaField.validate()
                && passwordField.validate() && deviceField.validate();
    }

    // 将注册信息发送至服务器进行验证。
    private void serverVerification() throws JSONException {
        String uri = ApiClient.BASE_URL + "/users/register";
        MediaType JSON = MediaType.get("application/json");
        JSONObject jsonObject = new JSONObject();
        JSONObject userObject = new JSONObject();
        jsonObject.put("username", phone_number.getText().toString());
        jsonObject.put("password", password.getText().toString());
        jsonObject.put("captcha", sms_verification_code.getText().toString());
        jsonObject.put("deviceauthorizationcode", check_code.getText().toString());
        userObject.put("user", jsonObject);
        String json = userObject.toString();
        RequestBody body = RequestBody.create(json, JSON);
        Request request = new Request.Builder()
                .url(uri)
                .post(body)
                .build();

        registrationCall(request).enqueue(new Callback() {
            @Override public void onFailure(@NonNull Call call, @NonNull IOException e) {
                registrationFailed(getString(R.string.account_network_error));
            }

            @Override public void onResponse(@NonNull Call call, @NonNull Response response) {
                try (Response reply = response) {
                    String text = reply.body() == null ? "" : reply.body().string();
                    if (reply.code() != 201) {
                        registrationFailed(ApiErrorParser.parse(text));
                        return;
                    }
                    JSONObject user = new JSONObject(text).getJSONObject("user");
                    String token = user.getString("token");
                    if (user.getString("username").isEmpty() || token.isEmpty()) {
                        registrationFailed(getString(R.string.account_data_error));
                        return;
                    }
                    registrationComplete(token);
                } catch (IOException | JSONException e) {
                    registrationFailed(getString(R.string.account_data_error));
                }
            }
        });
    }

    protected Call registrationCall(Request request) {
        return ApiClient.getClient().newCall(request);
    }

    private void setComponentsEnabled(boolean enabled) {
        phone_number.setEnabled(enabled);
        sms_verification_code.setEnabled(enabled);
        password.setEnabled(enabled);
        findViewById(R.id.password_toggle).setEnabled(enabled);
        check_code.setEnabled(enabled);
        findViewById(R.id.scan_qr).setEnabled(enabled);
        get_verification_code.setEnabled(enabled && fetchCaptchaSecondsRemaining <= 0);
        register.setEnabled(enabled);
        register_button.setEnabled(enabled);
        register_button.setText(enabled ? getString(R.string.phone_number_register) : "");
        progress.setVisibility(enabled ? View.GONE : View.VISIBLE);
    }
}
