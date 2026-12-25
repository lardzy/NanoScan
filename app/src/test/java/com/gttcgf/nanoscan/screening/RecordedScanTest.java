package com.gttcgf.nanoscan.screening;

import com.gttcgf.nanoscan.NirSpectralData;
import com.gttcgf.nanoscan.PredictionResultDescription;
import com.gttcgf.nanoscan.mEntry;
import com.gttcgf.nanoscan.r210.R210Scan;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.*;

public final class RecordedScanTest {
    private static final String MAC = "02:00:00:00:01:00";

    private static class Fixture {
        final NirSpectralData data;
        final R210Scan live;

        Fixture(String file, boolean exact) throws Exception {
            R210Scan input;
            try (FileInputStream stream = new FileInputStream("src/main/assets/r210/examples/" + file + ".csv")) {
                input = R210Scan.read(stream);
            }
            int n = R210Scan.POINTS, i = 0;
            double[] wave = new double[n];
            int[] reference = new int[n], signal = new int[n];
            data = new NirSpectralData(MAC, new ArrayList<>(), new ArrayList<>(), new ArrayList<>(),
                    new ArrayList<>(), new ArrayList<>(), "session");
            for (String line : new String(input.csv(), StandardCharsets.UTF_8).split("\n")) {
                if (!Character.isDigit(line.charAt(0))) continue;
                String[] fields = line.split(",");
                wave[i] = input.wavelength(i);
                float x = (float) wave[i];
                int ref = reference[i] = (int) Double.parseDouble(fields[2]);
                int raw = signal[i] = (int) Double.parseDouble(fields[3]);
                data.getmReferenceFloat().add(new mEntry(x, ref));
                data.getmIntensityFloat().add(new mEntry(x, raw));
                data.getmReflectanceFloat().add(new mEntry(x, (float) raw / ref));
                data.getmAbsorbanceFloat().add(new mEntry(x, (float) -Math.log10((double) raw / ref)));
                i++;
            }
            assertEquals(n, i);
            String mode = input.mode.name();
            live = R210Scan.fromDevice("NIR-R210", mode, 1, input.mode == R210Scan.Mode.Column ? 0 : 1,
                    n, input.repeats, new byte[20], n, wave, reference, signal);
            data.labelCapture("正面", mode);
            if (exact) data.recordAcquisition(mode, input.repeats, wave, null);
            wave[0] = 0;
        }

        SpectrumRecord row() {
            return SpectrumRecord.legacy(data.getFileNamePrefix(),
                    new PredictionResultDescription(data.getDateTime(), "", data.getCaptureName(), data.getCaptureMode()),
                    "样机", MAC, true, "NIR-R210");
        }
    }

    private static byte[] bytes(NirSpectralData data) throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (ObjectOutputStream stream = new ObjectOutputStream(buffer)) { stream.writeObject(data); }
        return buffer.toByteArray();
    }

    @Test public void savedCurvesReproduceLiveModelInputForBothModes() throws Exception {
        for (String name : Arrays.asList("column-01", "hadamard-01")) {
            Fixture f = new Fixture(name, true);
            byte[] original = bytes(f.data);
            NirSpectralData saved;
            try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(original))) {
                saved = (NirSpectralData) in.readObject();
            }
            saved.getCaptureWavelengths()[0] = 1;
            R210Scan scan = RecordedScan.read(f.row(), saved, null);
            assertArrayEquals(original, bytes(saved));
            assertEquals(f.live.gridId, scan.gridId);
            assertEquals(f.live.signalId, scan.signalId);
            assertEquals(f.live.repeats, scan.repeats);
            assertEquals(f.live.mode, scan.mode);
            assertArrayEquals(f.live.csv(), scan.csv());
        }
    }

    @Test public void oldFilesKeepActualCurvePrecisionAndUnknownRepeats() throws Exception {
        Fixture f = new Fixture("column-01", false);
        R210Scan archived = RecordedScan.read(f.row(), f.data, null);
        assertEquals(R210Scan.Mode.Column, archived.mode);
        assertEquals(0, archived.repeats);
        assertNotEquals(f.live.gridId, archived.gridId);
        assertEquals((float) f.live.wavelength(0), archived.wavelength(0), 0);
        assertEquals(f.live.absorbance(42), archived.absorbance(42), 0);
        assertArrayEquals(archived.csv(), R210Scan.read(new ByteArrayInputStream(archived.csv())).csv());
    }

    @Test public void missingModeNeedsConfirmationAndUnsupportedCapturesCannotBeRelabelled() throws Exception {
        Fixture f = new Fixture("hadamard-01", false);
        assertThrows(IllegalArgumentException.class, () -> RecordedScan.read(f.row(), f.data, R210Scan.Mode.Column));
        f.data.labelCapture(null, null);
        assertThrows(IllegalArgumentException.class, () -> RecordedScan.read(f.row(), f.data, null));
        assertEquals(R210Scan.Mode.Hadamard, RecordedScan.read(f.row(), f.data, R210Scan.Mode.Hadamard).mode);
        f.data.recordAcquisition("", 0, null, null);
        assertThrows(IllegalArgumentException.class, () -> RecordedScan.read(f.row(), f.data, R210Scan.Mode.Hadamard));
        f.data.recordAcquisition("Hadamard", 0, null, "不支持的配置");
        assertEquals("不支持的配置", assertThrows(IllegalArgumentException.class,
                () -> RecordedScan.read(f.row(), f.data, null)).getMessage());
    }

    @Test public void incompleteOrMismatchedRecordsAreNeverSentToTheEngine() throws Exception {
        Fixture f = new Fixture("column-01", true);
        SpectrumRecord row = f.row();
        assertThrows(IllegalArgumentException.class, () -> RecordedScan.read(row, null, null));
        f.data.labelCapture("正面", "Hadamard");
        assertThrows(IllegalArgumentException.class, () -> RecordedScan.read(row, f.data, null));
        f.data.labelCapture("正面", "Column");
        for (ArrayList<mEntry> curve : Arrays.asList(f.data.getmReferenceFloat(), f.data.getmIntensityFloat(),
                f.data.getmReflectanceFloat(), f.data.getmAbsorbanceFloat())) {
            mEntry original = curve.remove(1);
            assertThrows(IllegalArgumentException.class, () -> RecordedScan.read(row, f.data, null));
            curve.add(1, null);
            assertThrows(IllegalArgumentException.class, () -> RecordedScan.read(row, f.data, null));
            curve.set(1, new mEntry(original.getX() + 1, original.getY()));
            assertThrows(IllegalArgumentException.class, () -> RecordedScan.read(row, f.data, null));
            curve.set(1, new mEntry(original.getX(), original.getY() + 500));
            assertThrows(IllegalArgumentException.class, () -> RecordedScan.read(row, f.data, null));
            curve.set(1, original);
        }
        assertEquals(f.live.signalId, RecordedScan.read(row, f.data, null).signalId);
    }

    @Test public void onlyUnselectedPointsWithSameInstrumentAndModeAreOffered() throws Exception {
        Fixture first = new Fixture("column-01", true), second = new Fixture("column-02", true);
        second.data.labelCapture("反面", "Column");
        SpectrumRecord another = SpectrumRecord.legacy("other",
                new PredictionResultDescription("20261220_153023", "", "其他仪器", "Column"),
                "NIR-R210", "02:00:00:00:01:01", false);
        SpectrumRecord point = second.row();
        Sample sample = new Sample(Sample.Source.DEVICE, "样布", Collections.singletonList(first.live),
                Collections.singletonList(first.row().pointLabel()), 0, Sample.deviceKey(MAC));
        assertEquals(Collections.singletonList(point), RecordedScan.candidates(sample, Arrays.asList(first.row(),
                new Fixture("hadamard-01", true).row(), another, point)));
    }
}
