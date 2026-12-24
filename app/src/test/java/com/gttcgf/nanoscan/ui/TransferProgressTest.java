package com.gttcgf.nanoscan.ui;

import org.junit.Test;

import static com.gttcgf.nanoscan.ui.TransferProgress.Part.*;
import static org.junit.Assert.*;

public class TransferProgressTest {
    @Test public void eachTransferUsesItsOwnActualPacketTotal() {
        TransferProgress progress = new TransferProgress();
        assertEquals(0, progress.update(COEFFICIENT, 0, 150));
        assertEquals(11, progress.update(COEFFICIENT, 50, 150));
        assertEquals(33, progress.update(COEFFICIENT, 150, 150));
        assertEquals(49, progress.update(MATRIX, 1000, 2000));
        assertEquals(66, progress.update(MATRIX, 2000, 2000));
        assertEquals(77, progress.update(CONFIGURATION, 1, 3));
        assertEquals(99, progress.update(CONFIGURATION, 3, 3));
    }

    @Test public void missingSizeIsIndeterminateAndStalePacketsDoNotGoBackwards() {
        TransferProgress progress = new TransferProgress();
        assertEquals(TransferProgress.UNKNOWN, progress.update(MATRIX, 0, 0));
        assertEquals(TransferProgress.UNKNOWN, progress.update(CONFIGURATION, 1, -1));
        assertEquals(66, progress.update(MATRIX, 1, 1)); // cached calibration
        assertEquals(66, progress.update(COEFFICIENT, 1, 2));
        assertEquals(82, progress.update(CONFIGURATION, Integer.MAX_VALUE / 2, Integer.MAX_VALUE));
        assertEquals(99, progress.update(CONFIGURATION, 10, 9));
    }
}
