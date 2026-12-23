package com.gttcgf.nanoscan.r210;

import java.util.Arrays;

import static com.gttcgf.nanoscan.r210.Maths.*;

/** Classifier stack, mode/point-count calibration and conditional mass reconciliation. */
final class Fusion {
    private final ModelData model;
    private final Experts.Head[] heads;
    final double[] raw = new double[CLASSES], p = new double[CLASSES], neuralQ = new double[CLASSES];
    double disagreement;

    Fusion(ModelData model, Experts.Head[] heads, String calibration) {
        this.model = model;
        this.heads = heads;
        Experts.Head kernel = null;
        for (Experts.Head head : heads) if (head.neighbours != null) kernel = head;
        if (kernel == null) throw new IllegalStateException("缺少核回归模型");
        for (int j = 0; j < CLASSES; j++) {
            int count = 0;
            double min = 100, max = 0;
            for (Experts.Head head : heads) {
                if (head.raw == null) continue;
                count++;
                min = Math.min(min, head.q[j]);
                max = Math.max(max, head.q[j]);
                neuralQ[j] += head.q[j];
                raw[j] += head.raw[j];
            }
            neuralQ[j] /= count;
            disagreement = Math.max(disagreement, max - min);
            raw[j] = clip(.92 * raw[j] / count + .08 * kernel.q[j], 0, 100);
            if (j < FastScreening.FIBERS.size()) p[j] = identify(j, kernel.neighbours[j], calibration + j);
        }
    }

    private double identify(int j, double nearby, String key) {
        int n = heads.length;
        double[] mass = new double[n], logits = new double[n];
        for (int i = 0; i < n; i++) {
            mass[i] = heads[i].q[j];
            logits[i] = logit(clip(heads[i].p[j], 1e-5, 1 - 1e-5));
        }
        Arrays.sort(mass);
        double[] evidence = Arrays.copyOf(logits, n + 4);
        evidence[n] = Math.log1p(mass[n / 2]);
        evidence[n + 1] = Math.min(5, std(logits));
        evidence[n + 2] = Math.min(4, Math.log1p(std(mass)));
        evidence[n + 3] = clip(logit(nearby), -5, 5);
        double[] local = model.d("id.local");
        double shift = 0;
        for (int i = 0; i < evidence.length; i++) shift += local[j * evidence.length + i] * evidence[i];
        double probability = sigmoid(dot(evidence, model.d("id.base")) + model.d("id.bias")[j] + clip(shift, -2, 2));
        double[] logistic = model.d(key), x = model.d(key + ".x");
        if (logistic != null) probability = sigmoid(logit(probability) * logistic[0] + logistic[1]);
        if (x != null) probability = .7 * interpolate(x, model.d(key + ".y"), probability) + .3 * probability;
        return clip(probability, .00001, .99999);
    }

    private static double interpolate(double[] x, double[] y, double v) {
        int i = 0;
        while (i < x.length && x[i] <= v) i++;
        if (i == 0) return y[0];
        if (i == x.length) return y[i - 1];
        return y[i - 1] + (v - x[i - 1]) * (y[i] - y[i - 1]) / (x[i] - x[i - 1]);
    }

    double[] amounts(int mask) {
        double[] q = new double[CLASSES];
        int count = Integer.bitCount(mask), n = heads.length;
        if (count == 1) {
            q[Integer.numberOfTrailingZeros(mask)] = 100;
            return q;
        }
        double[][] parts = new double[n][];
        double[] weights = model.d("reg.weights");
        for (int i = 0; i < n; i++) {
            parts[i] = close(heads[i].conditional.apply(mask), mask);
            for (int j = 0; j < CLASSES; j++) q[j] += weights[i] * parts[i][j];
        }
        close(q, mask);

        // Apply the linear correction without materialising the sparse 12 x 218 design.
        double[] coef = model.d("reg.coef"), delta = new double[CLASSES];
        double total = 0, root = 0;
        for (int j = 0; j < CLASSES; j++) {
            if (!in(mask, j)) continue;
            double[] diff = new double[n];
            for (int i = 0; i < n; i++) diff[i] = parts[i][j];
            double spread = std(diff);
            for (int i = 0; i < n; i++) diff[i] = clip(diff[i] - q[j], -10, 10);
            double[] desc = {1, Math.exp(-q[j] / 8), (50 - q[j]) / 50,
                    .7 * clip(Math.log1p(spread), 0, 3), .5 * clip(count - 2, 0, 2)};
            int k = 0;
            for (double v : desc) delta[j] += .3 * v * coef[k++];
            for (double v : desc) for (double d : diff) delta[j] += v * d * coef[k++];
            k += j * (desc.length + n);
            for (double v : desc) delta[j] += .45 * v * coef[k++];
            for (double d : diff) delta[j] += .45 * d * coef[k++];
            total += delta[j];
            root += Math.sqrt(q[j]);
        }
        for (int j = 0; j < CLASSES; j++) q[j] += clip(delta[j] - total * Math.sqrt(q[j]) / root, -4, 4);
        return close(q, mask);
    }
}
