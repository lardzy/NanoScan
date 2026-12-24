package com.gttcgf.nanoscan;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.widget.EditText;

import androidx.fragment.app.DialogFragment;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.MonitoringInstrumentation;
import androidx.test.runner.intercepting.SingleActivityFactory;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;

import static com.gttcgf.nanoscan.VisualChecks.screenshot;
import static org.junit.Assert.*;

/** Runs the actual forms. No verification message, external connection or account is created. */
@RunWith(AndroidJUnit4.class)
public final class AccountUiTest {
    private final MonitoringInstrumentation runner =
            (MonitoringInstrumentation) InstrumentationRegistry.getInstrumentation();

    @Test public void loginUsesInlineFeedbackAndAccessiblePasswordControl() throws Exception {
        runner.interceptActivityUsing(new SingleActivityFactory<LoginActivity>(LoginActivity.class) {
            @Override protected LoginActivity create(Intent intent) {
                return new LoginActivity() {
                    @Override public void getIpAddress(IpAddressCallback callback) {
                        callback.onSuccess("127.0.0.1");
                    }

                    @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                        return super.getSharedPreferences("default".equals(name) ? "test.login.form" : name, mode);
                    }
                };
            }
        });
        try (ActivityScenario<LoginActivity> page = ActivityScenario.launch(LoginActivity.class)) {
            screenshot("account-login");
            page.onActivity(host -> {
                EditText phone = host.findViewById(R.id.phone_number);
                EditText password = host.findViewById(R.id.password);
                phone.setText("13");
                assertFalse(host.findViewById(R.id.phone_error).isShown());
                host.findViewById(R.id.login_button).performClick();
                assertTrue(host.findViewById(R.id.phone_error).isShown());
                assertNull(phone.getError());
                phone.setText("13800000000");
                assertFalse(host.findViewById(R.id.phone_error).isShown());
                password.setText("test");
                host.findViewById(R.id.login_button).performClick();
                assertTrue(host.findViewById(R.id.password_error).isShown());
                host.findViewById(R.id.password_toggle).performClick();
                assertFalse(password.getTransformationMethod() instanceof PasswordTransformationMethod);
                host.findViewById(R.id.password_toggle).performClick();
                assertTrue(password.getTransformationMethod() instanceof PasswordTransformationMethod);
                assertTrue(host.findViewById(R.id.password_error).isShown());
            });
            screenshot("account-login-error");
            page.onActivity(host -> {
                ((EditText) host.findViewById(R.id.password)).setText("fixture0");
                assertFalse(host.findViewById(R.id.password_error).isShown());
                host.findViewById(R.id.forgot_password).performClick();
            });
            screenshot("account-help");
        } finally {
            runner.useDefaultInterceptingActivityFactory();
        }
    }

    private static final class LocalRegistration extends RegisterActivity {
        final AtomicReference<String> requestBody = new AtomicReference<>();
        @Override protected Call registrationCall(Request request) {
            return new OkHttpClient.Builder().addInterceptor(chain -> {
                Buffer body = new Buffer();
                if (chain.request().body() == null) throw new IOException("Missing test body");
                chain.request().body().writeTo(body);
                requestBody.set(body.readUtf8());
                return new Response.Builder().protocol(Protocol.HTTP_1_1).request(chain.request())
                        .code(201).message("fixture")
                        .body(ResponseBody.create(MediaType.parse("application/json"), "{}")).build();
            }).build().newCall(request);
        }
    }

    @Test public void registrationKeepsEditedCodeAndHandlesAnInvalidReply() throws Exception {
        runner.interceptActivityUsing(new SingleActivityFactory<RegisterActivity>(RegisterActivity.class) {
            @Override protected RegisterActivity create(Intent intent) { return new LocalRegistration(); }
        });
        try (ActivityScenario<RegisterActivity> page = ActivityScenario.launch(RegisterActivity.class)) {
            screenshot("account-register");
            page.onActivity(host -> {
                assertTrue(host instanceof LocalRegistration);
                host.findViewById(R.id.get_verification_code).performClick();
                assertTrue(host.findViewById(R.id.phone_error).isShown());
                ((EditText) host.findViewById(R.id.phone_number)).setText("13800000000");
                host.findViewById(R.id.register_button).performClick();
                assertTrue(host.findViewById(R.id.code_error).isShown());
                android.os.Bundle result = new android.os.Bundle();
                result.putString("code", "DEMO42");
                host.getSupportFragmentManager().setFragmentResult(VerificationCodeDialogFragment.RESULT, result);
                EditText code = host.findViewById(R.id.sms_verification_code);
                assertEquals("DEMO42", code.getText().toString());
                code.setText("FORM12");
                ((EditText) host.findViewById(R.id.password)).setText("fixture0");
                host.findViewById(R.id.register_button).performClick();
                assertTrue(host.findViewById(R.id.device_code_error).isShown());
                assertTrue(host.findViewById(R.id.scan_qr).isEnabled());
            });
            screenshot("account-code");
            AtomicReference<String> body = new AtomicReference<>();
            page.onActivity(host -> {
                ((EditText) host.findViewById(R.id.check_code)).setText("DEMO");
                host.findViewById(R.id.register_button).performClick();
                assertFalse(host.findViewById(R.id.register_button).isEnabled());
            });
            long end = SystemClock.uptimeMillis() + 5000;
            while (body.get() == null && SystemClock.uptimeMillis() < end) {
                page.onActivity(host -> {
                    DialogFragment error = (DialogFragment) host.getSupportFragmentManager()
                            .findFragmentByTag("register.error");
                    if (error == null || !error.requireDialog().isShowing()) return;
                    assertFalse(host.isFinishing());
                    assertTrue(host.findViewById(R.id.register_button).isEnabled());
                    assertEquals(View.GONE, host.findViewById(R.id.progress).getVisibility());
                    body.set(((LocalRegistration) host).requestBody.get());
                });
                if (body.get() == null) SystemClock.sleep(40);
            }
            assertNotNull(body.get());
            assertEquals("FORM12", new JSONObject(body.get()).getJSONObject("user").getString("captcha"));
            screenshot("account-register-error");
        } finally {
            runner.useDefaultInterceptingActivityFactory();
        }
    }
}
