package com.gttcgf.nanoscan.screening;

import com.ISCSDK.ISCNIRScanSDK;
import com.ISCSDK.ISCNIRScanSDK.ScanConfigInfo;

import org.junit.rules.ExternalResource;

/** The public SDK keeps one process-wide configuration and measurement, even across activities. */
final class SdkState extends ExternalResource {
    private final double[] wavelengths = ISCNIRScanSDK.Interpret_wavelength;
    private final int[] intensity = ISCNIRScanSDK.Interpret_intensity;
    private final int[] raw = ISCNIRScanSDK.Interpret_uncalibratedIntensity;
    private final int length = ISCNIRScanSDK.Interpret_length;
    private final byte[] name = ScanConfigInfo.configName.clone();
    private final byte[] serial = ScanConfigInfo.scanConfigSerialNumber.clone();
    private final byte[] sections = ScanConfigInfo.numSections.clone();
    private final byte[] types = ScanConfigInfo.sectionScanType.clone();
    private final byte[] widths = ScanConfigInfo.sectionWidthPx.clone();
    private final int[] patterns = ScanConfigInfo.sectionNumPatterns.clone();
    private final int[] repeats = ScanConfigInfo.sectionNumRepeats.clone();
    private final int[] start = ScanConfigInfo.sectionWavelengthStartNm.clone();
    private final int[] end = ScanConfigInfo.sectionWavelengthEndNm.clone();
    private final int[] exposure = ScanConfigInfo.sectionExposureTime.clone();
    private final int type = ScanConfigInfo.write_scanType;
    private final int index = ScanConfigInfo.write_scanConfigIndex;
    private final int repeat = ScanConfigInfo.write_numRepeat;
    private final byte count = ScanConfigInfo.write_numSections;

    @Override protected void after() {
        ISCNIRScanSDK.Interpret_wavelength = wavelengths;
        ISCNIRScanSDK.Interpret_intensity = intensity;
        ISCNIRScanSDK.Interpret_uncalibratedIntensity = raw;
        ISCNIRScanSDK.Interpret_length = length;
        ScanConfigInfo.configName = name;
        ScanConfigInfo.scanConfigSerialNumber = serial;
        ScanConfigInfo.numSections = sections;
        ScanConfigInfo.sectionScanType = types;
        ScanConfigInfo.sectionWidthPx = widths;
        ScanConfigInfo.sectionNumPatterns = patterns;
        ScanConfigInfo.sectionNumRepeats = repeats;
        ScanConfigInfo.sectionWavelengthStartNm = start;
        ScanConfigInfo.sectionWavelengthEndNm = end;
        ScanConfigInfo.sectionExposureTime = exposure;
        ScanConfigInfo.write_scanType = type;
        ScanConfigInfo.write_scanConfigIndex = index;
        ScanConfigInfo.write_numRepeat = repeat;
        ScanConfigInfo.write_numSections = count;
    }
}
