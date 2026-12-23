package com.gttcgf.nanoscan.screening;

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
import java.util.Arrays;
import java.util.Collections;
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
}
