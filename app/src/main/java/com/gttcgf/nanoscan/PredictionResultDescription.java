package com.gttcgf.nanoscan;

import java.io.Serializable;

public class PredictionResultDescription implements Serializable {
    private static final long serialVersionUID = 1L;
    private final String dateTime, predictResult;
    private final String captureName, captureMode;

    public PredictionResultDescription(String dateTime, String predictResult) {
        this(dateTime, predictResult, null, null);
    }

    public PredictionResultDescription(String dateTime, String predictResult, String name, String mode) {
        this.dateTime = dateTime;
        this.predictResult = predictResult;
        this.captureName = name;
        this.captureMode = mode;
    }

    public String getCaptureName() { return captureName; }
    public String getCaptureMode() { return captureMode; }

    public String getDateTime() {
        return dateTime;
    }

    public String getPredictResult() {
        return predictResult;
    }
}
