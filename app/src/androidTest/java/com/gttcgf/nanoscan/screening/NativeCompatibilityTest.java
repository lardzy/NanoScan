package com.gttcgf.nanoscan.screening;

import android.system.Os;
import android.system.OsConstants;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.ISCSDK.ISCNIRScanSDK;
import com.ISCSDK.ISCNIRScanSDK.ScanConfigInfo;
import com.ISCSDK.ISCNIRScanSDK.ScanConfiguration;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.nio.charset.StandardCharsets;

import static org.junit.Assert.*;

/** Exercise the shipping JNI library with the public SDK. No BLE calls or instrument writes. */
@RunWith(AndroidJUnit4.class)
public final class NativeCompatibilityTest {
    @org.junit.Rule public final SdkState sdkState = new SdkState();

    @Test public void encodeAndDecodeR210Configuration() throws Exception {
        long page = Os.sysconf(OsConstants._SC_PAGESIZE);
        Log.i("NanoScanJNI", "page=" + page);
        System.loadLibrary("dlpspec");
        for (int mode = 0; mode < 2; mode++) {
            ScanConfigInfo input = new ScanConfigInfo();
            byte[] name = "TestR210".getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(name, 0, ScanConfigInfo.configName, 0, name.length);
            ScanConfigInfo.configName[name.length] = 0;
            byte[] serial = "00000000".getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(serial, 0, ScanConfigInfo.scanConfigSerialNumber, 0, serial.length);
            ScanConfigInfo.write_scanType = 2;
            ScanConfigInfo.write_scanConfigIndex = 255;
            ScanConfigInfo.write_numSections = 1;
            ScanConfigInfo.write_numRepeat = 6;
            ScanConfigInfo.sectionScanType[0] = (byte) mode;
            ScanConfigInfo.sectionWavelengthStartNm[0] = 900;
            ScanConfigInfo.sectionWavelengthEndNm[0] = 1700;
            ScanConfigInfo.sectionWidthPx[0] = 7;
            ScanConfigInfo.sectionNumPatterns[0] = 228;
            ScanConfigInfo.sectionExposureTime[0] = 0;
            byte[] encoded = ISCNIRScanSDK.WriteScanConfiguration(input);
            assertNotNull(encoded);
            assertTrue(encoded.length > 0);
            ScanConfiguration output = ISCNIRScanSDK.GetScanConfiguration(encoded);
            assertNotNull(output);
            Log.i("NanoScanJNI", "page=" + page + " mode=" + mode + " bytes=" + encoded.length
                    + " type=" + output.getScanType() + " config=" + output.getConfigName());
            assertTrue(output.getConfigName().startsWith("TestR210"));
            assertEquals(mode, output.getSectionScanType()[0]);
            assertEquals(900, output.getSectionWavelengthStartNm()[0]);
            assertEquals(1700, output.getSectionWavelengthEndNm()[0]);
            assertEquals(228, output.getSectionNumPatterns()[0]);
        }
    }
}
