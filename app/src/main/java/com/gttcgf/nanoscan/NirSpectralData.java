package com.gttcgf.nanoscan;

import java.io.Serializable;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class NirSpectralData implements Serializable {
    // 版本
    private static final long serialVersionUID = 1L;
    // Added without changing the legacy serial UID. Older records have no capture label.
    private String captureName, captureMode;
    // Optional since 0.12. Float chart coordinates cannot reproduce the SDK grid hash.
    // The original serial UID lets old measurements keep null/zero here.
    private double[] captureWavelengths;
    private int captureRepeats;
    private String screeningIssue;
    private final String deviceMAC;
    // 光谱横坐标
    private final ArrayList<String> mXValues;
    // 吸光度
    private final ArrayList<mEntry> mAbsorbanceFloat;
    // 反射率
    private final ArrayList<mEntry> mReflectanceFloat;
    // 光谱强度数据（即为原始数据）
    private final ArrayList<mEntry> mIntensityFloat;
    // 参比
    private final ArrayList<mEntry> mReferenceFloat;
    private List<PredictResult> predictResults = new ArrayList<>();
    private final String predictSessionUUID;
    private String fileNamePrefix, dateTime;


    public NirSpectralData(String deviceMAC, ArrayList<String> mXValues, ArrayList<mEntry> mAbsorbanceFloat, ArrayList<mEntry> mReflectanceFloat, ArrayList<mEntry> mIntensityFloat, ArrayList<mEntry> mReferenceFloat, String predictSessionUUID) {
        this.deviceMAC = deviceMAC;
        this.mXValues = new ArrayList<>(mXValues);
        this.mAbsorbanceFloat = mAbsorbanceFloat;
        this.mReflectanceFloat = mReflectanceFloat;
        this.mIntensityFloat = mIntensityFloat;
        this.mReferenceFloat = mReferenceFloat;
        this.predictSessionUUID = predictSessionUUID;
        createFileName();
    }

    private void createFileName() {
        Date date = new Date();
        SimpleDateFormat simpleDateFormat = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault());
        String formatDate = simpleDateFormat.format(date);
        dateTime = formatDate;
        fileNamePrefix = deviceMAC + "_" + formatDate;
    }

    public ArrayList<String> getmXValues() {
        return mXValues;
    }

    public ArrayList<mEntry> getmAbsorbanceFloat() {
        return mAbsorbanceFloat;
    }

    public ArrayList<mEntry> getmReflectanceFloat() {
        return mReflectanceFloat;
    }

    public ArrayList<mEntry> getmIntensityFloat() {
        return mIntensityFloat;
    }

    public ArrayList<mEntry> getmReferenceFloat() {
        return mReferenceFloat;
    }

    public List<PredictResult> getPredictResults() {
        return predictResults;
    }

    public String getPredictSessionUUID() {
        return predictSessionUUID;
    }

    public String getFileNamePrefix() {
        return fileNamePrefix;
    }

    public String getDeviceMAC() {
        return deviceMAC;
    }

    public void labelCapture(String name, String mode) {
        captureName = name;
        captureMode = mode;
    }

    public String getCaptureName() { return captureName; }
    public String getCaptureMode() { return captureMode; }

    public void recordAcquisition(String mode, int repeats, double[] wavelengths, String issue) {
        captureMode = mode;
        captureRepeats = repeats;
        captureWavelengths = wavelengths == null ? null : wavelengths.clone();
        screeningIssue = issue;
    }

    public double[] getCaptureWavelengths() {
        return captureWavelengths == null ? null : captureWavelengths.clone();
    }
    public int getCaptureRepeats() { return captureRepeats; }
    public String getScreeningIssue() { return screeningIssue; }

    public void setPredictResults(List<PredictResult> predictResults) {
        this.predictResults = predictResults;
    }

    public String getDateTime() {
        return dateTime;
    }

    public String getPredictResultsDescription() {
        if (predictResults != null) {
            StringBuilder sb = new StringBuilder();
            for (PredictResult predictResult : predictResults) {
                sb.append(predictResult.getMaterial());
                sb.append(":");
                sb.append(predictResult.getPercentage());
                sb.append(";");
            }
            return sb.toString();
        } else {
            return null;
        }
    }
}
