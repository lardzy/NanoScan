package com.gttcgf.nanoscan.screening;

import com.gttcgf.nanoscan.r210.FastScreening;
import com.gttcgf.nanoscan.r210.R210Scan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A single user-defined fabric group. Never match unrelated imports by filename. */
final class Sample {
    enum Source { DEVICE, FILE, EXAMPLE }

    final Source source;
    final String name;
    final List<R210Scan> scans;
    final List<String> labels;
    final int given;

    Sample(Source source, String name, List<R210Scan> scans, List<String> labels, int given) {
        if (scans.size() != labels.size()) throw new IllegalArgumentException("测点信息不完整");
        FastScreening.validate(scans, given);
        this.source = source;
        this.name = name;
        this.scans = Collections.unmodifiableList(new ArrayList<>(scans));
        this.labels = Collections.unmodifiableList(new ArrayList<>(labels));
        this.given = given;
    }

    Sample append(Source type, List<R210Scan> extra, List<String> files) {
        if (source != type) throw new IllegalArgumentException("请新建样品后再切换数据来源");
        List<R210Scan> all = new ArrayList<>(scans);
        List<String> names = new ArrayList<>(labels);
        all.addAll(extra);
        names.addAll(files);
        return new Sample(source, name, all, names, given);
    }

    Sample without(int index) {
        List<R210Scan> remaining = new ArrayList<>(scans);
        List<String> names = new ArrayList<>(labels);
        remaining.remove(index);
        names.remove(index);
        return new Sample(source, name, remaining, names, given);
    }

    Sample withGiven(int mask) { return new Sample(source, name, scans, labels, mask); }
    Sample named(String title) { return new Sample(source, title, scans, labels, given); }
    R210Scan.Mode mode() { return scans.get(0).mode; }
    int size() { return scans.size(); }
}
