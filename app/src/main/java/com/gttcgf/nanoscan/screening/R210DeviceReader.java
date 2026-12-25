package com.gttcgf.nanoscan.screening;

import com.ISCSDK.ISCNIRScanSDK;
import com.gttcgf.nanoscan.r210.R210Scan;

import java.nio.charset.StandardCharsets;

/** Bridge the ISC SDK's sample-side settings and the actually selected reference. */
public final class R210DeviceReader {
    private R210DeviceReader() {}

    /** Preserve the capture label even for a spectrum that cannot be screened. */
    public static String singleSectionMode() {
        byte[] sections = ISCNIRScanSDK.ScanConfigInfo.numSections;
        byte[] types = ISCNIRScanSDK.ScanConfigInfo.sectionScanType;
        if (sections == null || sections.length == 0 || sections[0] != 1
                || types == null || types.length == 0) return "";
        return types[0] == 0 ? "Column" : types[0] == 1 ? "Hadamard" : "";
    }

    public static R210Scan read(String model, ISCNIRScanSDK.ScanResults measured, int[] reference, byte[] error) {
        return read(model, measured, reference, error,
                ISCNIRScanSDK.ScanConfigInfo.configName, ISCNIRScanSDK.ScanConfigInfo.numSections,
                ISCNIRScanSDK.ScanConfigInfo.sectionScanType, ISCNIRScanSDK.ScanConfigInfo.sectionNumPatterns,
                ISCNIRScanSDK.ScanConfigInfo.sectionNumRepeats);
    }

    static R210Scan read(String model, ISCNIRScanSDK.ScanResults measured, int[] reference, byte[] error,
                         byte[] name, byte[] sections, byte[] types, int[] patterns, int[] repeats) {
        if (measured == null || sections == null || sections.length == 0 || types == null || types.length == 0
                || patterns == null || patterns.length == 0) {
            throw new IllegalArgumentException("扫描配置不完整，请重新连接仪器");
        }
        int length = 0;
        if (name != null) while (length < name.length && name[length] != 0) length++;
        String config = length > 0 ? new String(name, 0, length, StandardCharsets.UTF_8) : "";
        return R210Scan.fromDevice(model, config, sections[0], types[0], patterns[0],
                repeats == null || repeats.length == 0 ? 0 : repeats[0], error, measured.getLength(),
                measured.getWavelength(), reference, measured.getUncalibratedIntensity());
    }
}
