package com.gttcgf.nanoscan.ui;

/**
 * Three independent SDK transfers, each with its own units and total. The last
 * point is reserved for the instrument status acknowledgement, never a timer.
 */
public final class TransferProgress {
    public enum Part { COEFFICIENT, MATRIX, CONFIGURATION }
    public static final int UNKNOWN = -1;
    private int percent = UNKNOWN;

    public int update(Part part, int received, int total) {
        if (total <= 0 || received < 0) return UNKNOWN;
        int step = part.ordinal()*33;
        int fraction = (int)(33L * Math.min(received, total) / total);
        percent = Math.max(percent, step + fraction);
        return percent;
    }
}
