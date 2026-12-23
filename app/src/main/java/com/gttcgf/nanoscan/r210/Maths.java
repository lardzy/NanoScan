package com.gttcgf.nanoscan.r210;

import java.util.Arrays;

final class Maths {
    static final int CLASSES = 12; // Only the first nine are released for R210 reporting.

    static boolean in(int mask, int j) { return (mask & (1 << j)) != 0; }
    static double clip(double x, double min, double max) { return Math.max(min, Math.min(max, x)); }
    static double sigmoid(double x) { return 1 / (1 + Math.exp(-x)); }
    static double logit(double p) {
        p = clip(p, 1e-6, 1 - 1e-6);
        return Math.log(p) - Math.log1p(-p);
    }

    static double std(double[] x) {
        double mean = 0, ss = 0;
        for (double a : x) mean += a;
        mean /= x.length;
        for (double a : x) ss += (a - mean) * (a - mean);
        return Math.sqrt(ss / x.length);
    }

    static double dot(double[] a, double[] b) {
        double result = 0;
        for (int i = 0; i < a.length; i++) result += a[i] * b[i];
        return result;
    }

    static double[] close(double[] q, int mask) {
        double sum = 0;
        for (int j = 0; j < CLASSES; j++) {
            q[j] = in(mask, j) ? Math.max(1e-5, q[j]) : 0;
            sum += q[j];
        }
        for (int j = 0; j < CLASSES; j++) q[j] *= 100 / sum;
        return q;
    }

    static double[] multiply(double[] x, double[] matrix) {
        double[] out = new double[matrix.length / x.length];
        for (int i = 0, k = 0; i < x.length; i++) {
            for (int j = 0; j < out.length; j++) out[j] += x[i] * matrix[k++];
        }
        return out;
    }

    static final class Nearest {
        static final int K = 12;
        final double[] dist = new double[K];
        final int[] index = new int[K];

        Nearest() { Arrays.fill(dist, Double.POSITIVE_INFINITY); }

        void consider(int row, double distance) {
            if (distance >= dist[K - 1]) return;
            int i = K - 1;
            while (i > 0 && distance < dist[i - 1]) {
                dist[i] = dist[i - 1];
                index[i] = index[i - 1];
                i--;
            }
            dist[i] = distance;
            index[i] = row;
        }
    }
}
