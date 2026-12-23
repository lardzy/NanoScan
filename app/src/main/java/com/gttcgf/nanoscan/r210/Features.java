package com.gttcgf.nanoscan.r210;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.gttcgf.nanoscan.r210.Maths.clip;

/** Per-shot normalized views and compact latent vectors. No final percentages are pooled. */
final class Features {
    private final ModelData model;
    private final float[] raw;
    private final Map<String, float[]> views = new HashMap<>();

    Features(ModelData model, float[] raw) {
        this.model = model;
        this.raw = raw;
    }

    float[] view(String name, int start) {
        String key = start + ":" + name;
        float[] data = views.get(key);
        if (data != null) return data;
        float[] x = start == 0 ? raw : Arrays.copyOfRange(raw, start, raw.length);
        switch (name) {
            case "raw": data = x; break;
            case "snv": data = snv(x); break;
            case "detrend": data = snv(detrend(x)); break;
            default: data = snv(derivative(x, name));
        }
        views.put(key, data);
        return data;
    }

    private float[] detrend(float[] x) {
        float[] q = model.f("qr");
        double[] h = new double[3];
        for (int i = 0; i < x.length; i++) {
            for (int j = 0; j < 3; j++) h[j] += (double) x[i] * q[i * 3 + j];
        }
        float[] result = x.clone();
        for (int i = 0; i < x.length; i++) {
            double fit = 0;
            for (int j = 0; j < 3; j++) fit += (float) h[j] * q[i * 3 + j];
            result[i] -= (float) fit;
        }
        return result;
    }

    private float[] derivative(float[] x, String name) {
        double[] op = model.d("sg." + name);
        int n = Integer.parseInt(name.substring(1));
        float[] out = new float[x.length];
        for (int i = 0; i < x.length; i++) {
            int start = Math.max(0, Math.min(i - n / 2, x.length - n));
            int offset = (i - start) * n;
            double sum = 0;
            for (int j = 0; j < n; j++) sum += op[offset + j] * x[start + j];
            out[i] = (float) sum;
        }
        return out;
    }

    // NumPy's contiguous float32 pairwise reduction, including its tail order.
    private static float sum(float[] x, int start, int n) {
        if (n > 128) {
            int half = n / 2 / 8 * 8;
            return sum(x, start, half) + sum(x, start + half, n - half);
        }
        float[] a = new float[8];
        int i = 0;
        for (; i < n - n % 8; i += 8) {
            for (int j = 0; j < 8; j++) a[j] += x[start + i + j];
        }
        float s = ((a[0] + a[1]) + (a[2] + a[3])) + ((a[4] + a[5]) + (a[6] + a[7]));
        for (; i < n; i++) s += x[start + i];
        return s;
    }

    private static float[] snv(float[] x) {
        float mean = sum(x, 0, x.length) / x.length;
        float[] out = new float[x.length];
        for (int j = 0; j < x.length; j++) out[j] = (x[j] - mean) * (x[j] - mean);
        float scale = Math.max(1e-8f, (float) Math.sqrt(sum(out, 0, x.length) / x.length));
        for (int j = 0; j < x.length; j++) out[j] = (x[j] - mean) / scale;
        return out;
    }

    float[] network(String group, String prefix) {
        int start = Integer.parseInt(model.value(group + ".start"));
        float[] mu = model.f(prefix + "mu"), sd = model.f(prefix + "sd");
        float[] v = new float[mu.length];
        int i = 0;
        for (String key : model.value(group + ".channels").split(",")) {
            for (float x : view(key, start)) {
                v[i] = (float) clip((x - mu[i]) / sd[i], -10, 10);
                i++;
            }
        }
        return v;
    }

    float[] project(String group) {
        String prefix = group + ".";
        String[] channels = model.value(prefix + "channels").split(",");
        int n = 0;
        for (String key : channels) n += model.d(prefix + key + "_rot").length / raw.length;
        float[] result = new float[n];
        int i = 0;
        boolean batch = group.equals("batchkernel");
        for (String key : channels) {
            double[] x = centered(view(key, 0), model.d(prefix + key + "_center"));
            for (double z : Maths.multiply(x, model.d(prefix + key + "_rot"))) {
                result[i++] = (float) (batch ? clip(z, -7, 7) : z);
            }
        }
        return result;
    }

    static double[] centered(float[] raw, double[] mu) {
        double[] x = new double[raw.length];
        for (int i = 0; i < x.length; i++) x[i] = raw[i] - mu[i];
        return x;
    }

    static Map<String, float[]> pool(List<Map<String, float[]>> scans) {
        if (scans.size() == 1) return scans.get(0);
        Map<String, float[]> out = new HashMap<>();
        for (String key : scans.get(0).keySet()) {
            int n = scans.get(0).get(key).length;
            double[] sums = new double[n];
            for (Map<String, float[]> shot : scans) {
                float[] vector = shot.get(key);
                for (int j = 0; j < n; j++) sums[j] += vector[j];
            }
            float[] mean = new float[n];
            for (int j = 0; j < n; j++) mean[j] = (float) (sums[j] / scans.size());
            out.put(key, mean);
        }
        return out;
    }
}
