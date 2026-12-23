package com.gttcgf.nanoscan.screening;

import com.gttcgf.nanoscan.r210.FastScreening;
import com.gttcgf.nanoscan.r210.R210Scan;
import com.gttcgf.nanoscan.r210.Report;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** A self-contained archive per explicitly saved sample, in the current account's private folder. */
final class RecordStore {
    private final File dir;

    RecordStore(File root, String account) {
        dir = new File(root, "r210/" + UUID.nameUUIDFromBytes(account.getBytes(StandardCharsets.UTF_8)));
    }

    static final class Entry {
        private final File file;
        final String title;
        final long time;

        Entry(File file, Properties props) {
            this.file = file;
            time = file.lastModified();
            title = props.getProperty("name") + "  ·  " + props.getProperty("mode") + "  ·  " + props.getProperty("count") + " 条";
        }
    }

    List<Entry> list() {
        File[] files = dir.listFiles((folder, name) -> name.endsWith(".zip"));
        List<Entry> out = new ArrayList<>();
        if (files == null) return out;
        for (File file : files) {
            try (ZipFile zip = new ZipFile(file)) {
                out.add(new Entry(file, metadata(zip)));
            } catch (IOException | IllegalArgumentException ignored) {
                // One damaged record must not hide other measurements.
            }
        }
        out.sort(Comparator.comparingLong((Entry r) -> r.time).reversed());
        return out;
    }

    private static InputStream entry(ZipFile zip, String name) throws IOException {
        ZipEntry item = zip.getEntry(name);
        if (item == null) throw new IOException("记录缺少 " + name);
        return zip.getInputStream(item);
    }

    private static Properties metadata(ZipFile zip) throws IOException {
        Properties p = new Properties();
        try (InputStream in = entry(zip, "sample.properties")) {
            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return p;
    }

    Sample open(Entry rec) throws IOException {
        try (ZipFile zip = new ZipFile(rec.file)) {
            Properties p = metadata(zip);
            List<R210Scan> scans = new ArrayList<>();
            List<String> names = new ArrayList<>();
            int n = Integer.parseInt(p.getProperty("count"));
            for (int i = 0; i < n; i++) {
                try (InputStream in = entry(zip, filename(i))) {
                    scans.add(R210Scan.read(in));
                    names.add(p.getProperty("point." + i));
                }
            }
            return new Sample(Sample.Source.valueOf(p.getProperty("source")), p.getProperty("name"),
                    scans, names, Integer.parseInt(p.getProperty("given")));
        }
    }

    void save(Sample sample, FastScreening.Result result) throws IOException {
        Files.createDirectories(dir.toPath());
        File temp = File.createTempFile("sample-", ".partial", dir);
        try {
            write(new FileOutputStream(temp), sample, result);
            Files.move(temp.toPath(), new File(dir, UUID.randomUUID() + ".zip").toPath());
        } finally {
            Files.deleteIfExists(temp.toPath());
        }
    }

    private static String filename(int i) { return String.format(Locale.ROOT, "scan-%02d.csv", i + 1); }

    static void write(OutputStream target, Sample sample, FastScreening.Result result) throws IOException {
        if (target == null) throw new IOException("无法写入所选位置");
        try (ZipOutputStream out = new ZipOutputStream(new BufferedOutputStream(target))) {
            Properties p = new Properties();
            p.setProperty("model", FastScreening.VERSION);
            p.setProperty("source", sample.source.name());
            p.setProperty("mode", sample.mode().name());
            p.setProperty("name", sample.name);
            p.setProperty("count", String.valueOf(sample.size()));
            p.setProperty("given", String.valueOf(sample.given));
            for (int i = 0; i < sample.size(); i++) p.setProperty("point." + i, sample.labels.get(i));
            out.putNextEntry(new ZipEntry("sample.properties"));
            OutputStreamWriter writer = new OutputStreamWriter(out, StandardCharsets.UTF_8);
            p.store(writer, "NanoScan R210");
            writer.flush();
            out.closeEntry();
            for (int i = 0; i < sample.size(); i++) {
                out.putNextEntry(new ZipEntry(filename(i)));
                out.write(sample.scans.get(i).csv());
                out.closeEntry();
            }
            out.putNextEntry(new ZipEntry("report.txt"));
            out.write(describe(sample, result).getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
    }

    static String describe(Sample sample, FastScreening.Result result) {
        StringBuilder text = new StringBuilder("NanoScan · 近红外快速筛查\n");
        if (sample.source == Sample.Source.EXAMPLE) text.append("内置演示样品\n");
        text.append(sample.name).append("  |  ").append(sample.mode()).append("  |  ")
                .append(sample.size()).append(" 条光谱  |  ").append(FastScreening.VERSION).append('\n');
        append(text, sample.size() == 1 ? "单点筛查" : "整布参考含量", result.combined);
        if (sample.size() > 1) {
            for (int i = 0; i < sample.size(); i++) {
                append(text, "测点 " + (i + 1) + " · " + sample.labels.get(i), result.points.get(i));
            }
        }
        return text.append("\n置信度表示纤维存在的证据。含量误差另行评估。仅供筛查，正式结论请用适用的检测方法确认。\n").toString();
    }

    private static void append(StringBuilder text, String title, Report report) {
        text.append("\n").append(title).append(" · ").append(report.status()).append('\n');
        if (report.count > 1) {
            text.append(String.format(Locale.ROOT, "测点最大预测差异 %.1f 个百分点\n", report.pointGap));
        }
        for (Report.Component c : report.components) {
            text.append(c.fiber).append("  ").append(c.percent()).append("  ").append(c.grade)
                    .append("  置信度 ").append(c.confidenceText());
            if (c.limited) text.append("  样本有限");
            text.append('\n');
        }
        text.append(report.explanation()).append('\n');
        for (Report.Risk risk : report.risks) text.append("• ").append(risk.text).append('\n');
    }
}
