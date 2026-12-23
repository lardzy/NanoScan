package com.gttcgf.nanoscan.r210;

import org.junit.BeforeClass;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class FastScreeningTest {
    private static final File ROOT = new File("src/main/assets/r210");
    private static FastScreening engine;
    private static R210Scan a, b, c, d;

    @BeforeClass public static void setup() throws IOException {
        engine = new FastScreening(file -> new FileInputStream(new File(ROOT, file)));
        a = example("column-01");
        b = example("column-02");
        c = example("hadamard-01");
        d = example("hadamard-02");
    }

    private static R210Scan example(String name) throws IOException {
        try (InputStream in = new FileInputStream(new File(ROOT, "examples/" + name + ".csv"))) {
            return R210Scan.read(in);
        }
    }

    private static R210Scan parse(String csv) throws IOException {
        return R210Scan.read(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));
    }

    @Test public void columnCombinesFeaturesAndRetainsPointOrder() {
        FastScreening.Result r = engine.analyze(Arrays.asList(a, b), 0);
        assertTrue(r.combined.closed);
        assertTrue(r.combined.risks.isEmpty());
        assertEquals(2, r.points.size());
        assertEquals(52.7, r.points.get(0).components.get(0).displayAmount, 0);
        assertEquals(35.2, r.points.get(1).components.get(1).displayAmount, 0);
        assertEquals("聚酯纤维", r.combined.components.get(0).fiber);
        assertEquals(49.312, r.combined.components.get(0).amount, .002);
        assertEquals(.99787, r.combined.components.get(0).confidence, .0001);
        assertEquals(46.2, r.combined.components.get(1).displayAmount, 0);
        assertEquals(4.5, r.combined.components.get(2).displayAmount, 0);
        assertNotNull(r.combined.components.get(0).errorP90);
        assertEquals(8.438, r.combined.pointGap, .002);
        FastScreening.Result reversed = engine.analyze(Arrays.asList(b, a), 0);
        assertEquals(r.combined.components.get(0).amount, reversed.combined.components.get(0).amount, 0);
        assertEquals(35.2, reversed.points.get(0).components.get(1).displayAmount, 0);
    }

    @Test public void hadamardHasIndependentCalibration() {
        FastScreening.Result r = engine.analyze(Arrays.asList(c, d), 0);
        assertEquals("锦纶", r.combined.components.get(0).fiber);
        assertEquals(76.6, r.combined.components.get(0).displayAmount, 0);
        assertEquals(23.4, r.combined.components.get(1).displayAmount, 0);
        assertEquals(77.1, r.points.get(0).components.get(0).displayAmount, 0);
        assertEquals(.1768, r.combined.domain, .0002);
        assertTrue(r.combined.risks.isEmpty());
    }

    @Test public void suppliedListCannotAlterIdentification() {
        List<R210Scan> scans = Collections.singletonList(a);
        Report auto = engine.analyze(scans, 0).combined;
        Report given = engine.analyze(scans, 1).combined;
        assertTrue(given.risks.contains(Report.Risk.set));
        assertTrue(given.closed);
        assertEquals("指定组分", given.components.get(0).grade);
        assertEquals(100, given.components.get(0).displayAmount, 0);
        assertEquals(auto.components.get(0).confidence, given.components.get(0).confidence, 0);
        assertNull(given.components.get(0).errorP90);
        assertThrows(IllegalArgumentException.class, () -> engine.analyze(scans, 63));
        assertThrows(IllegalArgumentException.class, () -> engine.analyze(scans, 1 << 9));
    }

    @Test public void highGapKeepsWholeSampleAndIndividualQuantities() {
        // Deliberate stress test using highly dissimilar 224-point signals.
        // Importing mixed instrument modes remains prohibited at the reader boundary.
        List<float[]> signals = Arrays.asList(a.signal, c.signal);
        for (int mask : new int[]{0, 1 | 2 | 8 | 16}) {
            FastScreening.Result result = engine.evaluate(R210Scan.Mode.Column, signals, mask, new boolean[2], new boolean[2]);
            Report r = result.combined;
            assertTrue(r.pointGap > 72);
            assertTrue(r.risks.contains(Report.Risk.mismatch));
            assertEquals(mask != 0, r.closed);
            assertEquals(2, result.points.size());
            assertFalse(r.components.isEmpty());
            double total = 0;
            for (Report.Component row : r.components) {
                assertTrue(row.amount > 0);
                assertNull(row.errorP90);
                total += row.displayAmount;
            }
            if (mask != 0) assertEquals(100, total, 1e-6);
        }
    }

    @Test public void readerAndSensorAgreeAndDoNotReadLabels() throws IOException {
        String csv = new String(a.csv(), StandardCharsets.UTF_8);
        assertEquals(a.signalId, parse(csv + "棉,100\n").signalId);
        assertEquals(a.gridId, parse(csv).gridId);
        assertEquals("b8b370eb197fcc6d9efaed3ba828da7e8f2b66b6f22c92b72d2c8e7a55fe5c5f", a.signalId);
        double[] wave = new double[228];
        int[] sample = new int[228], reference = new int[228];
        String[] lines = csv.split("Sample Signal \\(unitless\\)\n")[1].split("\n");
        for (int i = 0; i < 228; i++) {
            String[] row = lines[i].split(",");
            wave[i] = Double.parseDouble(row[0]);
            reference[i] = (int) Double.parseDouble(row[2]);
            sample[i] = (int) Double.parseDouble(row[3]);
        }
        R210Scan fromSdk = R210Scan.fromDevice("NIR-R210", "Column 1", 1, 0, 228, 6, new byte[20], 228, wave, reference, sample);
        wave[0] = reference[0] = sample[0] = 0;
        assertEquals(a.signalId, fromSdk.signalId);
        assertEquals(a.gridId, fromSdk.gridId);
        assertArrayEquals(fromSdk.csv(), parse(new String(fromSdk.csv(), StandardCharsets.UTF_8)).csv());
        assertThrows(IllegalArgumentException.class, () -> R210Scan.fromDevice("NIR-R210", "", 1, 0,
                228, 6, new byte[]{1}, 228, wave, reference, sample));
    }

    @Test public void malformedInputsAreNotSilentlyCombined() throws IOException {
        assertThrows(IllegalArgumentException.class, () -> engine.analyze(Arrays.asList(a, a), 0));
        assertThrows(IllegalArgumentException.class, () -> engine.analyze(Arrays.asList(a, c), 0));
        assertThrows(IllegalArgumentException.class, () -> engine.analyze(Collections.emptyList(), 0));
        String csv = new String(Files.readAllBytes(new File(ROOT, "examples/column-01.csv").toPath()), StandardCharsets.UTF_8);
        for (String damaged : Arrays.asList(csv + csv, csv.replace("NIR-R210", "other"),
                csv.replace("Column 1", "Hadamard 1"), csv.replace("228", "229"),
                csv.replace("85174.0", "0"), csv.replace("0.07031661", "0.7"),
                csv.replace("904.8701684088335", "NaN"), csv.replace("***End of Scan Data***", ""),
                csv.replace("***Scan Data***", "Error Code:,0x0001\n***Scan Data***"))) {
            assertThrows(IllegalArgumentException.class, () -> parse(damaged));
        }
        R210Scan changed = parse(csv.replace("Num Repeats:,6", "Num Repeats:,3"));
        Report r = engine.analyze(Arrays.asList(changed, b), 0).combined;
        assertTrue(r.risks.contains(Report.Risk.repeats_changed));
        assertFalse(r.closed);
        assertNull(r.components.get(0).errorP90);
    }

    @Test public void corruptedModelIsRejected() {
        assertThrows(IOException.class, () -> new FastScreening(file -> file.equals("neural.nirq")
                ? new ByteArrayInputStream(new byte[12]) : new FileInputStream(new File(ROOT, file))));
    }
}
