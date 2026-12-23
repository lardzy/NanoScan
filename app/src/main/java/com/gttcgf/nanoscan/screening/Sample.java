package com.gttcgf.nanoscan.screening;

import com.gttcgf.nanoscan.r210.FastScreening;
import com.gttcgf.nanoscan.r210.R210Scan;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** A single user-defined fabric group. Never match unrelated imports by filename. */
final class Sample {
    enum Source { DEVICE, FILE, EXAMPLE }

    final Source source;
    final String deviceId;
    final String name;
    final List<R210Scan> scans;
    final List<String> labels;
    final int given;

    Sample(Source source, String name, List<R210Scan> scans, List<String> labels, int given) {
        this(source, name, scans, labels, given, "");
    }

    Sample(Source source, String name, List<R210Scan> scans, List<String> labels, int given, String deviceId) {
        if (scans.size() != labels.size()) throw new IllegalArgumentException("测点信息不完整");
        FastScreening.validate(scans, given);
        this.source = source;
        this.deviceId = source == Source.DEVICE ? deviceId : "";
        this.name = name;
        this.scans = Collections.unmodifiableList(new ArrayList<>(scans));
        this.labels = Collections.unmodifiableList(new ArrayList<>(labels));
        this.given = given;
    }

    // Saved only in the private index. Legacy archives have no device identifier.
    static String deviceKey(String mac) {
        if (mac == null || mac.trim().isEmpty()) return "";
        String normalized = mac.trim().toUpperCase(Locale.ROOT).replace('-', ':');
        return UUID.nameUUIDFromBytes(normalized.getBytes(StandardCharsets.UTF_8)).toString();
    }

    Sample append(Source type, List<R210Scan> extra, List<String> files) {
        return append(type, extra, files, "");
    }

    Sample append(Source type, List<R210Scan> extra, List<String> files, String device) {
        if (source != type) throw new IllegalArgumentException("请新建样品后再切换数据来源");
        if (!deviceId.equals(device)) throw new IllegalArgumentException("无法确认来自同一台仪器，请新建样品");
        List<R210Scan> all = new ArrayList<>(scans);
        List<String> names = new ArrayList<>(labels);
        all.addAll(extra);
        names.addAll(files);
        return new Sample(source, name, all, names, given, deviceId);
    }

    Sample without(int index) {
        List<R210Scan> remaining = new ArrayList<>(scans);
        List<String> names = new ArrayList<>(labels);
        remaining.remove(index);
        names.remove(index);
        return new Sample(source, name, remaining, names, given, deviceId);
    }

    Sample withGiven(int mask) { return new Sample(source, name, scans, labels, mask, deviceId); }
    Sample named(String title) { return new Sample(source, title, scans, labels, given, deviceId); }
    R210Scan.Mode mode() { return scans.get(0).mode; }
    int size() { return scans.size(); }
}
