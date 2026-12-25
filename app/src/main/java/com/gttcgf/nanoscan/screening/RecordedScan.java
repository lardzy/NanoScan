package com.gttcgf.nanoscan.screening;

import com.gttcgf.nanoscan.NirSpectralData;
import com.gttcgf.nanoscan.mEntry;
import com.gttcgf.nanoscan.r210.R210Scan;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Converts the four curves in a private .ser file, including pre-0.12 captures.
 * Never substitutes the last connected device's mode, reference or calibration. */
final class RecordedScan {
    private RecordedScan() {}

    static List<SpectrumRecord> candidates(Sample sample, List<SpectrumRecord> rows) {
        List<SpectrumRecord> result = new ArrayList<>();
        if (sample.deviceId.isEmpty()) return result;
        Map<String, String> keys = new HashMap<>();
        for (SpectrumRecord row : rows) {
            if (!row.isQuick() && sample.mode().name().equals(row.captureMode)
                    && sample.deviceId.equals(keys.computeIfAbsent(row.legacyMac, Sample::deviceKey))
                    && !sample.labels.contains(row.pointLabel())) {
                result.add(row);
            }
        }
        return result;
    }

    static R210Scan read(SpectrumRecord row, NirSpectralData data, R210Scan.Mode confirmedMode) {
        if (data == null) throw new IllegalArgumentException("光谱文件缺失或损坏，请刷新本机记录。");
        if (row.isQuick() || !row.legacyFile.equals(data.getFileNamePrefix())
                || !row.legacyMac.equalsIgnoreCase(data.getDeviceMAC())
                || !Objects.equals(row.captureMode, data.getCaptureMode())) {
            throw new IllegalArgumentException("光谱与记录索引不一致，请刷新本机记录。");
        }
        if (data.getScreeningIssue() != null) throw new IllegalArgumentException(data.getScreeningIssue());
        R210Scan.Mode mode = confirmedMode;
        if (row.captureMode != null) {
            if ("Column".equals(row.captureMode)) mode = R210Scan.Mode.Column;
            else if ("Hadamard".equals(row.captureMode)) mode = R210Scan.Mode.Hadamard;
            else throw new IllegalArgumentException("本机快筛仅支持单区间 Column 或 Hadamard 光谱。");
            if (confirmedMode != null && confirmedMode != mode) {
                throw new IllegalArgumentException("所选模式与采集记录不符。");
            }
        }
        if (mode == null) throw new IllegalArgumentException("请先核对原始扫描模式。");

        List<mEntry> au = data.getmAbsorbanceFloat(), reflectance = data.getmReflectanceFloat();
        List<mEntry> sample = data.getmIntensityFloat(), reference = data.getmReferenceFloat();
        int n = R210Scan.POINTS;
        double[] original = data.getCaptureWavelengths();
        if (!complete(au) || !complete(reflectance) || !complete(sample) || !complete(reference)
                || (original != null && original.length != n)) {
            throw new IllegalArgumentException("该记录缺少完整的 228 点光谱或参比，无法本机预测。");
        }
        double[] wave = new double[n], values = new double[n], src = new double[n], ref = new double[n];
        for (int i = 0; i < n; i++) {
            float x = au.get(i).getX();
            wave[i] = original == null ? x : original[i];
            if (x != (float) wave[i] || x != sample.get(i).getX() || x != reference.get(i).getX()
                    || x != reflectance.get(i).getX()) {
                throw new IllegalArgumentException("记录中的四条曲线波长不一致。");
            }
            values[i] = au.get(i).getY();
            src[i] = sample.get(i).getY();
            ref[i] = reference.get(i).getY();
            double ratio = reflectance.get(i).getY();
            if (!Double.isFinite(ratio) || ratio <= 0 || Math.abs(src[i] / ref[i] - ratio) > 1e-5 * ratio) {
                throw new IllegalArgumentException("反射率与采集时的光强、参比不一致，请检查原始光谱。");
            }
        }
        // Older files have rounded X values and zero (unknown) repeats. The engine
        // keeps its normal grid and repeat warnings when either cannot be verified.
        return R210Scan.fromRecord(mode, data.getCaptureRepeats(), wave, values, ref, src);
    }

    private static boolean complete(List<mEntry> entries) {
        return entries != null && entries.size() == R210Scan.POINTS && !entries.contains(null);
    }
}
