package com.gttcgf.nanoscan.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.gttcgf.nanoscan.R;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.FutureTask;

import static org.junit.Assert.*;

/** Render into transparent buffers so that another opaque panel cannot hide behind a matching colour. */
@RunWith(AndroidJUnit4.class)
public final class OpticalArtworkTest {
    private static void onMain(Runnable check) throws Exception {
        FutureTask<Void> task = new FutureTask<>(check, null);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(task);
        task.get();
    }

    private static Context context() {
        return new ContextThemeWrapper(InstrumentationRegistry.getInstrumentation().getTargetContext(),
                R.style.Theme_NanoScan);
    }

    @Test public void artworkHostsLeaveThePageVisible() throws Exception {
        onMain(() -> {
            LayoutInflater inflater = LayoutInflater.from(context());
            assertNull(inflater.inflate(R.layout.activity_main, null).findViewById(R.id.fast_screening).getBackground());
            assertNull(inflater.inflate(R.layout.guide_page, null).findViewById(R.id.optics).getBackground());
            assertNull(inflater.inflate(R.layout.nearby_status, null).findViewById(R.id.discovery_art).getBackground());
            assertNull(inflater.inflate(R.layout.dialog_screening, null).findViewById(R.id.analysis_art).getBackground());
            assertNull(inflater.inflate(R.layout.dialog_sync_style, null).findViewById(R.id.motion_preview).getBackground());
            View scan = inflater.inflate(R.layout.activity_scan_view, null);
            assertNull(scan.findViewById(R.id.motion_panel).getBackground());
            assertNull(scan.findViewById(R.id.optics).getBackground());
        });
    }

    @Test public void everySceneHasColourAndTransparentSpace() throws Exception {
        onMain(() -> {
            OpticalView optics = new OpticalView(context(), null);
            optics.setActive(false);
            for (int height : new int[]{460, 156}) {
                int width = 720;
                optics.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
                optics.layout(0, 0, width, height);
                Bitmap frame = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(frame);
                for (OpticalView.Scene scene : OpticalView.Scene.values()) {
                    optics.setScene(scene);
                    frame.eraseColor(Color.TRANSPARENT);
                    optics.draw(canvas);
                    checkArt(frame, scene.name());
                }
                frame.recycle();
            }
        });
    }

    @Test public void choosingOrbitChangesOnlyConnectionAndSync() throws Exception {
        onMain(() -> {
            OpticalView optics = new OpticalView(context(), null);
            optics.setActive(false);
            assertEquals(SyncStyle.BEAM, optics.getSyncStyle());
            int width = 688, height = 520;
            optics.layout(0, 0, width, height);
            Bitmap a = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Bitmap b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            for (OpticalView.Scene scene : OpticalView.Scene.values()) {
                optics.setScene(scene);
                optics.setSyncStyle(SyncStyle.BEAM);
                a.eraseColor(Color.TRANSPARENT);
                optics.draw(new Canvas(a));
                optics.setSyncStyle(SyncStyle.ORBIT);
                b.eraseColor(Color.TRANSPARENT);
                optics.draw(new Canvas(b));
                boolean transfer = scene == OpticalView.Scene.CONNECT || scene == OpticalView.Scene.SYNC;
                assertEquals(scene.name(), !transfer, a.sameAs(b));
                checkArt(b, "B " + scene);
            }
            a.recycle();
            b.recycle();
        });
    }

    @Test public void orbitStaysClearOfTheEdgesThroughoutTheLoop() {
        for (int h : new int[]{892, 490, 168}) {
            int w = 648;
            SpectralOrbit orbit = new SpectralOrbit(w, h, 2f);
            Bitmap buffer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas screen = new Canvas(buffer);
            for (int i = 0; i < 32; i++) {
                buffer.eraseColor(Color.TRANSPARENT);
                orbit.draw(screen, i / 32f, i % 2 == 0);
                if (i < 2) checkArt(buffer, "orbit " + h + "/" + i);
                for (int x = 0; x < w; x += 4) {
                    assertEquals("top", 0, Color.alpha(buffer.getPixel(x, 0)));
                    assertEquals("bottom", 0, Color.alpha(buffer.getPixel(x, h-1)));
                }
                for (int y = 0; y < h; y += 4) {
                    assertEquals("left", 0, Color.alpha(buffer.getPixel(0, y)));
                    assertEquals("right", 0, Color.alpha(buffer.getPixel(w-1, y)));
                }
            }
            buffer.recycle();
        }
    }

    @Test public void weaveKeepsTextClearEvenWhileHighlightMoves() {
        int width = 568, height = 424, textEnd = 414, textBottom = 226, actionEnd = 306;
        SpectralWeave threads = new SpectralWeave(width, height, 2f, actionEnd);
        threads.protectText(textEnd, textBottom);
        Bitmap frame = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(frame);
        for (float time : new float[]{0f, .25f, .42f, .62f, .8f, 1f}) {
            frame.eraseColor(Color.TRANSPARENT);
            threads.draw(canvas, time);
            checkArt(frame, "home " + time);
            int[] row = new int[textEnd];
            for (int y = 0; y < height; y++) {
                int end = y < textBottom ? textEnd : actionEnd;
                frame.getPixels(row, 0, end, 0, y, end, 1);
                for (int x = 0; x < end; x++) {
                    if (Color.alpha(row[x]) != 0) fail("Thread under text at " + x + ", " + y);
                }
            }
        }
        frame.recycle();
    }

    private static void checkArt(Bitmap frame, String label) {
        int w = frame.getWidth(), h = frame.getHeight();
        int transparent = 0, colour = 0;
        for (int x : new int[]{0, w-1}) for (int y : new int[]{0, h-1}) {
            assertEquals(label, 0, Color.alpha(frame.getPixel(x, y)));
        }
        int[] pixels = new int[w * h];
        frame.getPixels(pixels, 0, w, 0, 0, w, h);
        for (int pixel : pixels) {
            if (Color.alpha(pixel) == 0) transparent++;
            if (Color.alpha(pixel) > 30 && Math.abs(Color.blue(pixel) - Color.red(pixel)) > 40) colour++;
        }
        assertTrue(label + " lacks clear space", transparent > pixels.length / 4);
        assertTrue(label + " lacks spectral lines", colour > pixels.length / 100);
    }
}
