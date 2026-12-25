package com.gttcgf.nanoscan.screening;

import com.gttcgf.nanoscan.NirSpectralData;
import com.gttcgf.nanoscan.PredictionResultDescription;
import com.gttcgf.nanoscan.mEntry;
import com.gttcgf.nanoscan.r210.FastScreening;
import com.gttcgf.nanoscan.r210.R210Scan;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.Assert.*;

public class RecordStoreTest {
    private static final File ROOT = new File("src/main/assets/r210");
    @Rule public TemporaryFolder dir = new TemporaryFolder();

    private R210Scan read(int i) throws IOException {
        try (InputStream in = new FileInputStream(new File(ROOT, "examples/column-0" + i + ".csv"))) {
            return R210Scan.read(in);
        }
    }

    @Test public void appendAndRemoveDoNotMutateExistingSample() throws IOException {
        R210Scan first = read(1), second = read(2);
        Sample current = new Sample(Sample.Source.DEVICE, "布A", Collections.singletonList(first),
                Collections.singletonList("正面"), 0);
        Sample pair = current.append(Sample.Source.DEVICE, Collections.singletonList(second),
                Collections.singletonList("反面"));
        assertEquals(1, current.size());
        assertEquals(2, pair.size());
        assertEquals("反面", pair.without(0).labels.get(0));
        assertEquals(first.signalId, pair.without(1).scans.get(0).signalId);
        assertThrows(IllegalArgumentException.class, () -> current.append(Sample.Source.EXAMPLE,
                Collections.singletonList(second), Collections.singletonList("示例")));
        assertThrows(IllegalArgumentException.class, () -> current.append(Sample.Source.DEVICE,
                Collections.singletonList(first), Collections.singletonList("重复")));
        assertEquals(1, current.size());
    }

    @Test public void savedGroupRestoresExactRawSignalsAndGivenList() throws IOException {
        RecordStore store = new RecordStore(dir.getRoot(), "one");
        Sample s = new Sample(Sample.Source.FILE, "测试样品", Arrays.asList(read(1), read(2)),
                Arrays.asList("正面.csv", "反面.csv"), 11);
        FastScreening engine = new FastScreening(file -> new FileInputStream(new File(ROOT, file)));
        FastScreening.Result r = engine.analyze(s.scans, s.given);
        store.save(s, r);
        assertTrue(new RecordStore(dir.getRoot(), "other").list().isEmpty());
        assertEquals(1, store.list().size());
        Sample restored = store.open(store.list().get(0));
        assertEquals(s.name, restored.name);
        assertEquals(s.labels, restored.labels);
        assertEquals(s.given, restored.given);
        for (int i = 0; i < s.size(); i++) assertArrayEquals(s.scans.get(i).csv(), restored.scans.get(i).csv());
        String text = RecordStore.describe(s, r);
        assertTrue(text.contains("整布参考含量"));
        assertTrue(text.contains("测点 2"));
        assertTrue(text.contains("指定组分"));
        ByteArrayOutputStream target = new ByteArrayOutputStream();
        RecordStore.write(target, s, r);
        int count = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(target.toByteArray()))) {
            for (ZipEntry item; (item = zip.getNextEntry()) != null;) {
                if (!item.getName().endsWith(".csv")) continue;
                assertEquals(s.scans.get(count++).signalId, R210Scan.read(zip).signalId);
            }
        }
        assertEquals(2, count);
    }

    @Test public void deviceIdentitySurvivesEditsButIsNeverWrittenToExport() throws IOException {
        String mac = "AA:00:10:AB:DC:10";
        String id = Sample.deviceKey(mac);
        assertEquals(id, Sample.deviceKey(" aa-00-10-ab-dc-10 "));
        Sample pair = new Sample(Sample.Source.DEVICE, "样品", Arrays.asList(read(1), read(2)),
                Arrays.asList("正面", "反面"), 0, id);
        Sample first = pair.named("样品-1").withGiven(1).without(1);
        assertEquals(id, first.deviceId);
        assertThrows(IllegalArgumentException.class, () -> first.append(Sample.Source.DEVICE,
                Collections.singletonList(read(2)), Collections.singletonList("反面"), Sample.deviceKey("B")));
        assertEquals(id, first.append(Sample.Source.DEVICE, Collections.singletonList(read(2)),
                Collections.singletonList("反面"), id).deviceId);
        FastScreening engine = new FastScreening(file -> new FileInputStream(new File(ROOT, file)));
        FastScreening.Result result = engine.analyze(pair.scans, 0);
        RecordStore store = new RecordStore(dir.getRoot(), "one");
        store.save(pair, result);
        RecordStore.Entry entry = store.list().get(0);
        assertEquals(id, store.open(entry).deviceId);
        RecordStore other = new RecordStore(dir.getRoot(), "other");
        assertThrows(IOException.class, () -> other.open(entry));
        assertFalse(other.delete(entry));
        // An exported archive has the same metadata fields as version 0.10.0.
        File old = new File(new File(dir.getRoot(), "r210").listFiles()[0], "old.zip");
        RecordStore.write(new java.io.FileOutputStream(old), pair, result);
        try (ZipInputStream zip = new ZipInputStream(new FileInputStream(old))) {
            assertEquals("sample.properties", zip.getNextEntry().getName());
            java.util.Properties props = new java.util.Properties();
            props.load(zip);
            assertNull(props.getProperty("device"));
        }
        java.nio.file.Files.write(new File(old.getParent(), "damaged.zip").toPath(), new byte[]{0, 1});
        List<SpectrumRecord> rows = SpectrumRecord.saved(dir.getRoot(), "one", mac, Collections.singletonMap(mac, "实验仪器"));
        assertEquals(2, rows.size());
        assertEquals(1, SpectrumRecord.filter(rows, SpectrumRecord.Scope.CURRENT, "实验仪器 样品 ＣｏｌＵＭＮ 正面").size());
        assertEquals(1, SpectrumRecord.filter(rows, SpectrumRecord.Scope.UNASSIGNED,
                "未关联 " + result.combined.components.get(0).fiber).size());
        assertEquals(0, SpectrumRecord.filter(rows, SpectrumRecord.Scope.ALL, "样品 Hadamard").size());
        assertEquals(0, SpectrumRecord.filter(SpectrumRecord.saved(dir.getRoot(), "one", "B", Collections.emptyMap()),
                SpectrumRecord.Scope.CURRENT, "").size());
        assertTrue(store.delete(entry));
        assertEquals(1, store.list().size());
    }

    @Test public void legacyQueryMatchesWordsDatesAndFilename() {
        SpectrumRecord old = SpectrumRecord.legacy("NIR-189_20250809_113312",
                new PredictionResultDescription("20250809_113312", "棉 70% / 涤纶 30%"), "检测室", "a", true);
        assertEquals("2025-08-09 11:33:12", old.date);
        List<SpectrumRecord> all = Collections.singletonList(old);
        for (String query : Arrays.asList("189 2025年08月09日 棉", "nIr189", "11:33 涤纶", "2025/08/09", "旧版 单点")) {
            assertEquals(query, 1, SpectrumRecord.filter(all, SpectrumRecord.Scope.CURRENT, query).size());
        }
        assertTrue(SpectrumRecord.filter(all, SpectrumRecord.Scope.UNASSIGNED, "").isEmpty());
        assertTrue(SpectrumRecord.filter(all, SpectrumRecord.Scope.ALL, "2025年08月10日").isEmpty());
    }

    @Test public void captureOnlyRestoresAllFourCurvesAndSampleLabel() throws Exception {
        ArrayList<String> wavelengths = new ArrayList<>();
        ArrayList<mEntry> absorbance = new ArrayList<>(), reflectance = new ArrayList<>();
        ArrayList<mEntry> intensity = new ArrayList<>(), reference = new ArrayList<>();
        for (int i = 0; i < 228; i++) {
            float nm = 902f + 3.5f * i;
            float signal = 20000f + i, ref = 100000f + i;
            wavelengths.add(Float.toString(nm));
            absorbance.add(new mEntry(nm, (float) -Math.log10(signal / ref)));
            reflectance.add(new mEntry(nm, signal / ref));
            intensity.add(new mEntry(nm, signal));
            reference.add(new mEntry(nm, ref));
        }
        NirSpectralData scan = new NirSpectralData("instrument", wavelengths, absorbance,
                reflectance, intensity, reference, null);
        scan.labelCapture("面料 012 正面", "Column");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(scan);
        }
        NirSpectralData restored;
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            restored = (NirSpectralData) in.readObject();
        }
        assertEquals(scan.getFileNamePrefix(), restored.getFileNamePrefix());
        assertEquals("instrument", restored.getDeviceMAC());
        assertEquals("面料 012 正面", restored.getCaptureName());
        assertEquals("Column", restored.getCaptureMode());
        assertTrue(restored.getPredictResults().isEmpty());
        assertEquals(wavelengths, restored.getmXValues());
        assertSameCurve(absorbance, restored.getmAbsorbanceFloat());
        assertSameCurve(reflectance, restored.getmReflectanceFloat());
        assertSameCurve(intensity, restored.getmIntensityFloat());
        assertSameCurve(reference, restored.getmReferenceFloat());
    }

    private static void assertSameCurve(List<mEntry> expected, List<mEntry> actual) {
        assertEquals(expected.size(), actual.size());
        for (int i = 0; i < expected.size(); i++) {
            assertEquals(expected.get(i).getX(), actual.get(i).getX(), 0f);
            assertEquals(expected.get(i).getY(), actual.get(i).getY(), 0f);
        }
    }

    @Test public void captureOnlyIndexesNameAndModeWithoutClaimingAPrediction() {
        PredictionResultDescription data = new PredictionResultDescription("20261223_135911", "",
                "面料 012 正面", "Hadamard");
        SpectrumRecord record = SpectrumRecord.legacy("scan-A", data, "仪器 A", "mac", true);
        List<SpectrumRecord> rows = Collections.singletonList(record);
        assertEquals("面料 012 正面", record.name);
        assertFalse(record.isQuick());
        assertEquals("仅采集光谱", record.summary);
        assertEquals(1, SpectrumRecord.filter(rows, SpectrumRecord.Scope.CURRENT, "未做预测").size());
        assertEquals(1, SpectrumRecord.filter(rows, SpectrumRecord.Scope.CURRENT, "仅采集 012 正面 hada").size());
        assertTrue(SpectrumRecord.filter(rows, SpectrumRecord.Scope.CURRENT, "棉").isEmpty());
    }
}
