package com.gttcgf.nanoscan.screening;

import com.gttcgf.nanoscan.PredictionResultDescription;

import java.io.File;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Immutable device history row. Filters apply to saved metadata, never to raw spectra. */
public final class SpectrumRecord {
    public enum Scope { ALL, CURRENT, UNASSIGNED }

    private static final DateTimeFormatter OLD = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.ROOT);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
    private static final Pattern SEPARATORS = Pattern.compile("[-_/:.年月日时分秒]");
    public static final Comparator<SpectrumRecord> NEWEST = Comparator.comparingLong((SpectrumRecord r) -> r.time)
            .reversed().thenComparing(r -> r.name);

    public final String name, date, detail, summary;
    public final String legacyFile, legacyMac;
    final String captureMode;
    final boolean knownR210;
    public final Scope scope;
    private final String keywords;
    private final long time;
    final RecordStore.Entry entry;

    private SpectrumRecord(String name, long time, String detail, String summary, String terms,
                           Scope scope, RecordStore.Entry entry, String legacyFile, String legacyMac,
                           String captureMode, boolean knownR210) {
        this.name = name;
        this.time = time;
        date = time > 0 ? DATE.format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())) : "时间未知";
        this.detail = detail;
        this.summary = summary;
        this.scope = scope;
        this.entry = entry;
        this.legacyFile = legacyFile;
        this.legacyMac = legacyMac;
        this.captureMode = captureMode;
        this.knownR210 = knownR210;
        keywords = normalize(name + " " + date + " " + detail + " " + summary + " " + terms);
    }

    public static List<SpectrumRecord> saved(File root, String account, String currentMac,
                                             Map<String, String> devices) {
        List<SpectrumRecord> records = new ArrayList<>();
        String current = Sample.deviceKey(currentMac);
        Map<String, String> names = new java.util.HashMap<>();
        for (Map.Entry<String, String> device : devices.entrySet()) {
            names.put(Sample.deviceKey(device.getKey()), device.getValue());
        }
        for (RecordStore.Entry e : new RecordStore(root, account).list()) {
            Scope scope = e.deviceId.isEmpty() ? Scope.UNASSIGNED :
                    current.equals(e.deviceId) ? Scope.CURRENT : Scope.ALL;
            String source;
            switch (e.source) {
                case FILE: source = "文件导入"; break;
                case EXAMPLE: source = "内置示例"; break;
                default:
                    source = e.deviceId.isEmpty() ? "仪器采集 · 未关联" :
                            names.getOrDefault(e.deviceId, "其他仪器");
            }
            String detail = source + "  ·  " + e.mode + "  ·  " + e.count + " 条光谱";
            if (!e.status.isEmpty() && !"筛查完成".equals(e.status)) detail += "  ·  " + e.status;
            String terms = "本机快筛 " + e.terms + (e.count > 1 ? " 多点 整布" : " 单点");
            records.add(new SpectrumRecord(e.name, e.time, detail, e.summary, terms, scope, e, null, null, null, false));
        }
        return records;
    }

    public static SpectrumRecord legacy(String file, PredictionResultDescription prediction, String deviceName,
                                        String deviceMac, boolean current) {
        return legacy(file, prediction, deviceName, deviceMac, current, deviceName);
    }

    public static SpectrumRecord legacy(String file, PredictionResultDescription prediction, String deviceName,
                                        String deviceMac, boolean current, String originalName) {
        long time = 0;
        String timestamp = prediction.getDateTime();
        if (timestamp != null) {
            try {
                time = LocalDateTime.parse(timestamp, OLD).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            } catch (DateTimeParseException ignored) {
                // The original filename remains searchable even for records with no valid clock.
            }
        }
        String result = prediction.getPredictResult();
        String name = prediction.getCaptureName();
        boolean known = "NIR-R210".equalsIgnoreCase(originalName);
        String mode = prediction.getCaptureMode();
        if (name != null && !name.isEmpty()) {
            String detail = deviceName + (mode == null || mode.isEmpty() ? "" : " · " + mode) + " · 单点";
            return new SpectrumRecord(name, time, detail, "仅采集光谱", file + " 1 条光谱 原始光谱 未做预测",
                    current ? Scope.CURRENT : Scope.ALL, null, file, deviceMac, mode, known);
        }
        return new SpectrumRecord("光谱 " + (timestamp == null ? file : timestamp),
                time, deviceName + (mode == null || mode.isEmpty() ? "  ·  旧版记录" : "  ·  " + mode)
                + "  ·  1 条光谱", result == null ? "" : result,
                file + " 单点", current ? Scope.CURRENT : Scope.ALL, null, file, deviceMac, mode, known);
    }

    public boolean isQuick() { return entry != null; }

    String pointLabel() { return name + " · " + date; }

    public boolean deleteSaved(File root, String account) {
        return isQuick() && new RecordStore(root, account).delete(entry);
    }

    private static String normalize(String value) {
        String lower = Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        return SEPARATORS.matcher(lower).replaceAll("");
    }

    public static List<SpectrumRecord> filter(List<SpectrumRecord> records, Scope scope, String query) {
        String[] terms = normalize(query).trim().split("\\s+");
        List<SpectrumRecord> result = new ArrayList<>();
        next: for (SpectrumRecord record : records) {
            if (scope != Scope.ALL && scope != record.scope) continue;
            for (String term : terms) if (!record.keywords.contains(term)) continue next;
            result.add(record);
        }
        return result;
    }
}
