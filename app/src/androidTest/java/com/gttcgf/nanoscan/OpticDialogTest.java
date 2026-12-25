package com.gttcgf.nanoscan;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.fragment.app.DialogFragment;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.viewpager2.widget.ViewPager2;

import com.gttcgf.nanoscan.guidingSteps.IntroGuideActivity;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

import static com.gttcgf.nanoscan.VisualChecks.*;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 29)
public final class OpticDialogTest {
    private static void idle() {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    private static void checkGuideFrame(ActivityScenario<IntroGuideActivity> guide) {
        if (!"true".equals(InstrumentationRegistry.getArguments().getString("expectAllControls"))) return;
        idle();
        guide.onActivity(host -> {
            ViewPager2 pager = host.findViewById(R.id.viewPager);
            RecyclerView pages = (RecyclerView) pager.getChildAt(0);
            RecyclerView.ViewHolder current = pages.findViewHolderForAdapterPosition(pager.getCurrentItem());
            assertNotNull(current);
            for (int id : new int[]{R.id.optics, R.id.guide_title, R.id.guide_content_text}) {
                View element = current.itemView.findViewById(id);
                Rect visible = new Rect();
                assertTrue(element.getGlobalVisibleRect(visible));
                assertEquals(host.getResources().getResourceEntryName(id), element.getHeight(), visible.height());
            }
        });
    }

    @Test public void guidePreservesPageAndReplayAction() throws Exception {
        Intent intent = IntroGuideActivity.replay(InstrumentationRegistry.getInstrumentation().getTargetContext());
        try (ActivityScenario<IntroGuideActivity> guide = ActivityScenario.launch(intent)) {
            guide.onActivity(host -> {
                assertFalse(host.findViewById(R.id.previous_step).isShown());
                assertEquals(host.getString(R.string.optic_back_home), ((TextView) host.findViewById(R.id.skip)).getText());
            });
            screenshot("guide-start");
            checkGuideFrame(guide);
            guide.onActivity(host -> ((ViewPager2) host.findViewById(R.id.viewPager)).setCurrentItem(1, false));
            idle();
            guide.recreate();
            idle();
            guide.onActivity(host -> {
                ViewPager2 pager = host.findViewById(R.id.viewPager);
                assertEquals(1, pager.getCurrentItem());
                View previous = host.findViewById(R.id.previous_step);
                View next = host.findViewById(R.id.next_step);
                assertTrue(previous.isShown() && previous.getWidth() > 0);
                assertTrue(next.getRight() <= ((View) next.getParent()).getWidth());
            });
            screenshot("guide-cloth");
            checkGuideFrame(guide);
            guide.onActivity(host -> ((ViewPager2) host.findViewById(R.id.viewPager)).setCurrentItem(2, false));
            idle();
            guide.onActivity(host -> assertEquals(host.getString(R.string.optic_guide_done),
                    ((TextView) host.findViewById(R.id.next_step)).getText()));
            screenshot("guide-report");
            checkGuideFrame(guide);
        }
    }

    @Test public void newUserAndReplayHaveDistinctExits() {
        try (ActivityScenario<IntroGuideActivity> guide = ActivityScenario.launch(IntroGuideActivity.class)) {
            guide.onActivity(host -> {
                assertEquals(host.getString(R.string.optic_skip), ((TextView) host.findViewById(R.id.skip)).getText());
                ((ViewPager2) host.findViewById(R.id.viewPager)).setCurrentItem(2, false);
            });
            idle();
            guide.onActivity(host -> assertEquals(host.getString(R.string.optic_bind),
                    ((TextView) host.findViewById(R.id.next_step)).getText()));
        }
    }

    @Test public void authorizationErrorsStayInlineAndConnectionHelpSurvivesRotation() throws Exception {
        try (ActivityScenario<DeviceListActivity> page = ActivityScenario.launch(DeviceListActivity.class)) {
            page.onActivity(host -> DevicePermissionCheckFragment.create("NIR-R210", "02:00:00:00:00:01")
                    .showNow(host.getSupportFragmentManager(), "test.permission"));
            idle();
            page.onActivity(host -> {
                assertTrue(window(R.id.scan_qr).isEnabled());
                window(R.id.button_confirm).performClick();
                assertTrue(window(R.id.input_error).isShown());
                assertTrue(window(R.id.button_cancel).isEnabled());
            });
            screenshot("permission");
            page.onActivity(host -> window(R.id.button_cancel).performClick());
            idle();
            page.onActivity(host -> {
                GeneralMessageDialogFragment error = GeneralMessageDialogFragment.newInstance(
                        GeneralMessageDialogFragment.MESSAGE_TYPE_ERROR, "未收到仪器状态",
                        "未添加本次测点。请确认蓝牙连接并检查仪器状态，然后重测。已有结果保留。");
                error.setDialogFinishActivity(false);
                error.showNow(host.getSupportFragmentManager(), "test.error");
            });
            idle();
            screenshot("message");
            page.onActivity(host -> window(R.id.btn_accept).performClick());
            idle();
            page.onActivity(host -> {
                assertFalse(host.isFinishing());
                DeviceNotConnectedDialogFragment.newInstance().showNow(host.getSupportFragmentManager(), "help");
            });
            idle();
            screenshot("help-start");
            page.onActivity(host -> assertStep(host, R.string.troubleshooting_prompt_text_step_1));
            page.onActivity(host -> ((ViewPager2) window(R.id.vp_course_example)).setCurrentItem(1, false));
            page.recreate();
            idle();
            page.onActivity(host -> assertEquals(1, ((ViewPager2) window(R.id.vp_course_example)).getCurrentItem()));
            screenshot("help-indicators");
            page.onActivity(host -> assertStep(host, R.string.troubleshooting_prompt_text_step_2));
            page.onActivity(host -> ((ViewPager2) window(R.id.vp_course_example)).setCurrentItem(2, false));
            idle();
            page.onActivity(host -> assertEquals(host.getString(R.string.dialog_exit_scan),
                    ((TextView) window(R.id.next_check)).getText()));
            screenshot("help-end");
            page.onActivity(host -> assertStep(host, R.string.troubleshooting_prompt_text_step_3));
        }
    }

    private void assertStep(DeviceListActivity host, int resource) {
        TextView hint = window(R.id.tv_describe);
        assertEquals(host.getString(resource), hint.getText());
        assertTrue(hint.getWidth() > 0 && hint.getHeight() > 0);
        assertTrue(window(R.id.check_step).getWidth() > 0);
    }

    /** The interceptor handles the whole request locally. No socket or account is used. */
    public static final class LocalChallenge extends VerificationCodeDialogFragment {
        private final AtomicInteger sequence = new AtomicInteger();
        @Override protected Call newRequest(String phone) {
            OkHttpClient local = new OkHttpClient.Builder().addInterceptor(chain -> {
                Bitmap image = Bitmap.createBitmap(290, 82, Bitmap.Config.ARGB_8888);
                Canvas paper = new Canvas(image);
                paper.drawColor(Color.WHITE);
                Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                paint.setColor(Color.rgb(35, 78, 155));
                paint.setTextSize(43);
                paint.setLetterSpacing(.16f);
                paper.drawText("DEMO42", 38, 56, paint);
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                image.compress(Bitmap.CompressFormat.PNG, 100, bytes);
                image.recycle();
                return new Response.Builder().protocol(Protocol.HTTP_1_1).request(chain.request())
                        .code(sequence.getAndIncrement() == 0 ? 503 : 200).message("fixture")
                        .body(ResponseBody.create(MediaType.parse("image/png"), bytes.toByteArray())).build();
            }).build();
            return local.newCall(new Request.Builder().url("https://fixture.invalid").build());
        }
    }

    @Test public void captchaCanRetryAndDeliverOnlyAValidResult() throws Exception {
        String[] delivered = {null};
        try (ActivityScenario<DeviceListActivity> page = ActivityScenario.launch(DeviceListActivity.class)) {
            page.onActivity(host -> {
                host.getSupportFragmentManager().setFragmentResultListener(
                        VerificationCodeDialogFragment.RESULT, host, (key, result) -> delivered[0] = result.getString("code"));
                DialogFragment dialog = new LocalChallenge();
                dialog.setArguments(new Bundle());
                dialog.showNow(host.getSupportFragmentManager(), "test.challenge");
            });
            waitUntil(page, R.id.captcha_retry);
            screenshot("challenge-failed");
            page.onActivity(host -> {
                assertFalse(window(R.id.button_confirm).isEnabled());
                window(R.id.refresh_code).performClick();
            });
            waitUntil(page, R.id.imageViewVerificationCode);
            screenshot("challenge-ready");
            page.onActivity(host -> {
                EditText text = window(R.id.editTextVerificationInput);
                text.setText("short");
                window(R.id.button_confirm).performClick();
                assertTrue(window(R.id.input_error).isShown());
                assertNull(delivered[0]);
                text.setText("DEMO42");
                window(R.id.button_confirm).performClick();
            });
            assertEquals("DEMO42", delivered[0]);
        }
    }

    private static void waitUntil(ActivityScenario<DeviceListActivity> page, int id) {
        long end = SystemClock.uptimeMillis() + 6000;
        boolean[] ready = {false};
        while (!ready[0] && SystemClock.uptimeMillis() < end) {
            idle();
            page.onActivity(host -> {
                View root = host.getSupportFragmentManager().findFragmentByTag("test.challenge").requireView();
                ready[0] = root.findViewById(id).isShown();
            });
            if (!ready[0]) SystemClock.sleep(40);
        }
        assertTrue("Challenge UI never reached the expected state", ready[0]);
    }
}
