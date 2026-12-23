package com.gttcgf.nanoscan.r210;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static com.gttcgf.nanoscan.r210.Maths.*;

/** Frozen R210 fast graph. Each group has one vote regardless of its seed/member count. */
final class Experts {
    static final String[] RISK_VIEWS = {"snv", "d9", "s13"};
    final String[] groups;
    private final ModelData model;

    Experts(ModelData model) {
        this.model = model;
        groups = model.value("groups").split(",");
    }

    interface Conditional { double[] apply(int mask); }

    static final class Head {
        final double[] p = new double[CLASSES], q = new double[CLASSES];
        final double[] raw;
        double[] neighbours;
        Conditional conditional;

        Head(boolean neural) { raw = neural ? new double[CLASSES] : null; }
    }

    Map<String, float[]> encode(float[] signal) {
        Features f = new Features(model, signal);
        Map<String, float[]> out = new HashMap<>();
        for (String key : RISK_VIEWS) out.put(key, f.view(key, 0));
        for (String group : groups) {
            if (model.value(group + ".start") == null) {
                out.put(group, f.project(group));
            } else {
                for (int i = 0; i < 3; i++) {
                    String prefix = group + "." + i + ".";
                    out.put(prefix, encodeMlp(prefix, f.network(group, prefix), group.equals("resmlp")));
                }
            }
        }
        return out;
    }

    Head[] predict(Map<String, float[]> h) {
        Head[] heads = new Head[groups.length];
        for (int i = 0; i < heads.length; i++) {
            String group = groups[i];
            if (group.equals("batchkernel")) heads[i] = neural(group, h, true);
            else if (h.containsKey(group)) heads[i] = kernel(group, h.get(group));
            else heads[i] = neural(group, h, false);
        }
        return heads;
    }

    private float[] linear(float[] x, String name) {
        float[] matrix = model.f(name + ".weight");
        return affine(x, matrix, model.f(name + ".bias"), 0, matrix.length / x.length);
    }

    private static float[] affine(float[] x, float[] matrix, float[] bias, int member, int width) {
        float[] y = new float[width];
        int offset = member * width, k = offset * x.length;
        for (int i = 0; i < width; i++) {
            double sum = bias == null ? 0 : bias[offset + i];
            for (float v : x) sum += (double) matrix[k++] * v;
            y[i] = (float) sum;
        }
        return y;
    }

    private float[] norm(float[] x, String name) {
        float[] mean = model.f(name + ".running_mean"), variance = model.f(name + ".running_var");
        float[] scale = model.f(name + ".weight"), bias = model.f(name + ".bias");
        float[] y = new float[x.length];
        for (int i = 0; i < x.length; i++) {
            double v = (x[i] - mean[i]) / Math.sqrt(variance[i] + 1e-5);
            y[i] = (float) (scale == null ? v : v * scale[i] + bias[i]);
        }
        return y;
    }

    private static float[] silu(float[] x) {
        for (int i = 0; i < x.length; i++) x[i] *= sigmoid(x[i]);
        return x;
    }

    private float[] encodeMlp(String prefix, float[] x, boolean residual) {
        String base = prefix + "encoder.head.";
        x = silu(norm(linear(x, base + "1"), base + "2"));
        if (!residual) {
            x = silu(norm(linear(x, base + "5"), base + "6"));
            return silu(norm(linear(x, base + "9"), base + "10"));
        }
        for (int block = 4; block <= 5; block++) {
            String b = base + block + ".";
            float[] y = norm(x, b + "net.0");
            y = linear(silu(linear(y, b + "net.1")), b + "net.4");
            float[] gain = model.f(b + "gain");
            for (int j = 0; j < x.length; j++) x[j] += gain[j] * y[j];
        }
        return silu(norm(linear(norm(x, base + "6"), base + "7"), base + "8"));
    }

    private float[] batchMlp(float[] features, String prefix, int member) {
        float[] h = features.clone();
        for (int i = 0; i < 3; i++) {
            String name = prefix + "layers." + i + ".";
            float[] input = model.f(name + "input");
            for (int j = 0; j < h.length; j++) h[j] *= input[member * h.length + j];
            h = norm(linear(h, name + "fc"), name + "normal");
            float[] gain = model.f(name + "gain"), shift = model.f(name + "shift");
            for (int j = 0; j < h.length; j++) {
                int k = member * h.length + j;
                h[j] = h[j] * gain[k] + shift[k];
            }
            silu(h);
        }
        return h;
    }

    private void addSoftmax(double[] out, float[] logits, float[] delta, int mask, int count) {
        double max = -Double.MAX_VALUE;
        double[] v = new double[CLASSES];
        for (int j = 0; j < CLASSES; j++) {
            v[j] = in(mask, j) ? logits[CLASSES + j] + (delta == null ? 0 : delta[j]) : -1e4;
            max = Math.max(max, v[j]);
        }
        double sum = 0;
        for (int j = 0; j < CLASSES; j++) sum += (v[j] = Math.exp(v[j] - max));
        for (int j = 0; j < CLASSES; j++) out[j] += 100 * v[j] / sum / count;
    }

    private Head neural(String group, Map<String, float[]> features, boolean batch) {
        int members = batch ? 6 : 3;
        float[][] h = new float[members][], logits = new float[members][];
        String[] names = new String[members];
        Head head = new Head(true);
        for (int m = 0; m < members; m++) {
            String prefix = names[m] = batch ? group + "." : group + "." + m + ".";
            h[m] = batch ? batchMlp(features.get(group), prefix, m) : features.get(prefix);
            logits[m] = batch ? affine(h[m], model.f(prefix + "read.w"), model.f(prefix + "read.b"), m, 41)
                    : linear(h[m], prefix + "output");
            for (int j = 0; j < CLASSES; j++) {
                head.p[j] += sigmoid(logits[m][j]) / members;
                head.raw[j] += sigmoid(logits[m][2 * CLASSES + j]) * 100 / members;
            }
            addSoftmax(head.q, logits[m], null, -1, members);
        }
        // The supplied or confirmed list enters only this second-stage regressor.
        head.conditional = mask -> {
            double[] out = new double[CLASSES];
            for (int m = 0; m < members; m++) {
                String prefix = names[m];
                float[] v = Arrays.copyOf(h[m], h[m].length + CLASSES);
                for (int j = 0; j < CLASSES; j++) v[h[m].length + j] = in(mask, j) ? 3 : 0;
                float[] hidden = silu(linear(v, prefix + "cond.0"));
                float[] delta = batch ? affine(hidden, model.f(prefix + "delta.w"), model.f(prefix + "delta.b"), m, CLASSES)
                        : linear(hidden, prefix + "cond.3");
                addSoftmax(out, logits[m], delta, mask, members);
            }
            return out;
        };
        return head;
    }

    private Head kernel(String group, float[] features) {
        boolean global = group.equals("kernel");
        String prefix = group + ".";
        double[] reference = model.d(prefix + "ref");
        float[] labels = model.f(prefix + "mask");
        double[] similarities = new double[labels.length];
        double width = model.number(prefix + "width");
        Nearest nearest = new Nearest();
        for (int r = 0, k = 0; r < labels.length; r++) {
            double d = 0;
            for (float z : features) {
                double diff = reference[k++] - z;
                d += diff * diff;
            }
            d /= width;
            if (global) {
                nearest.consider(r, d);
                similarities[r] = .6 * Math.exp(-.6 * d) + .3 * Math.exp(-5 * d) + .1 * Math.exp(-30 * d);
            } else {
                double t = 2 * Math.sqrt(d);
                similarities[r] = (1 + t) * Math.exp(-t);
            }
        }
        Head head = new Head(false);
        double[] raw = multiply(similarities, model.d(prefix + "coeff")), prior = model.d(prefix + "prior");
        for (int j = 0; j < CLASSES; j++) {
            head.p[j] = clip(raw[j] + prior[j], 0, 1);
            head.q[j] = clip((raw[j + CLASSES] + prior[j + CLASSES]) * 100, 0, 100);
        }
        if (global) {
            head.neighbours = new double[CLASSES];
            double sum = 0;
            for (int i = 0; i < Nearest.K; i++) {
                double w = 1 / Math.pow(Math.max(1e-6, nearest.dist[i]), 1.5);
                sum += w;
                int label = (int) labels[nearest.index[i]];
                for (int j = 0; j < CLASSES; j++) if (in(label, j)) head.neighbours[j] += w;
            }
            for (int j = 0; j < CLASSES; j++) head.neighbours[j] /= sum;
        }
        head.conditional = mask -> {
            int count = Integer.bitCount(mask);
            double rho = model.number(prefix + "rho");
            double[] conditioned = new double[labels.length];
            for (int r = 0; r < labels.length; r++) {
                int label = (int) labels[r];
                double overlap = Integer.bitCount(label & mask) / Math.sqrt(count * Math.max(1, Integer.bitCount(label)));
                conditioned[r] = similarities[r] * (1 - rho + rho * overlap * overlap * overlap);
            }
            double[] q = multiply(conditioned, model.d(prefix + "beta"));
            double[] bias = model.d(prefix + "bias");
            for (int j = 0; j < CLASSES; j++) {
                if (global) q[j] = 100 * (q[j] + 1.0 / count);
                else {
                    double v = q[j] + bias[j];
                    if (group.equals("localdetail")) v = Math.pow(Math.sin(clip(v, 0, Math.PI / 2)), 2);
                    q[j] = clip(100 * v, .01, 100);
                }
            }
            return close(q, mask);
        };
        return head;
    }
}
