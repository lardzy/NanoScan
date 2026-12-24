package com.gttcgf.nanoscan.ui.state;

import com.ISCSDK.ISCNIRScanSDK;

import java.util.ArrayList;
import java.util.List;

public final class SelectDeviceUiState {
    public enum Phase { IDLE, SEARCHING, FINISHED, BLUETOOTH_OFF, PERMISSION_DENIED, FAILED }

    private final Phase phase;
    private final List<ISCNIRScanSDK.NanoDevice> devices;

    public SelectDeviceUiState(Phase phase, List<ISCNIRScanSDK.NanoDevice> devices) {
        this.phase = phase;
        this.devices = new ArrayList<>(devices);
    }

    public static SelectDeviceUiState initial() {
        return new SelectDeviceUiState(Phase.IDLE, new ArrayList<>());
    }

    public Phase getPhase() { return phase; }

    public List<ISCNIRScanSDK.NanoDevice> getDevices() { return new ArrayList<>(devices); }
}
