package com.gttcgf.nanoscan.r210;

import java.util.Map;

import static com.gttcgf.nanoscan.r210.Maths.*;

/** Optical coverage: PCA residuals, 7th distance and a local ridge fit in each view. */
final class Domain {
    private final ModelData model;

    Domain(ModelData model) { this.model = model; }

    double score(Map<String, float[]> h, boolean column, boolean single) {
        double[] center = model.d("risk.center"), scale = model.d("risk.width");
        double sum = 0, max = -Double.MAX_VALUE;
        int i = 0;
        for (String key : Experts.RISK_VIEWS) {
            String prefix = "risk." + key;
            double[] x = Features.centered(h.get(key), model.d(prefix + "_mu"));
            double[] pc = multiply(x, model.d(prefix + "_rot")), sd = model.d(prefix + "_scale");
            double[] metric = new double[7];
            double ss = dot(x, x);
            for (int j = 0; j < pc.length; j++) {
                ss -= pc[j] * pc[j];
                if (j % 16 == 15) metric[j / 16] = Math.sqrt(Math.max(1e-15, ss));
                pc[j] = (float) (pc[j] / sd[j]);
            }
            neighbourhood(pc, model.f(prefix + "_lib"), metric);
            for (double value : metric) {
                double z = (Math.log(Math.max(value, 1e-9)) - center[i]) / scale[i];
                sum += z;
                max = Math.max(z, max);
                i++;
            }
        }
        double threshold = model.d("risk.threshold")[(column ? 0 : 2) + (single ? 1 : 0)];
        return Math.max(0, .6 * sum / i + .4 * max) / threshold;
    }

    private static void neighbourhood(double[] query, float[] library, double[] metrics) {
        Nearest nearest = new Nearest();
        int width = query.length, n = Nearest.K;
        for (int row = 0, k = 0; k < library.length; row++) {
            double d = 0;
            for (double z : query) {
                double delta = z - library[k++];
                d += delta * delta;
            }
            nearest.consider(row, d);
        }
        double[][] a = new double[n][width];
        double[] b = query.clone();
        for (int j = 0; j < width; j++) {
            double mean = 0;
            for (int i = 0; i < n; i++) mean += library[nearest.index[i] * width + j] / (double) n;
            b[j] -= mean;
            for (int i = 0; i < n; i++) a[i][j] = library[nearest.index[i] * width + j] - mean;
        }
        double[][] gram = new double[n][n];
        double[] weights = new double[n];
        double variance = 0;
        for (int i = 0; i < n; i++) {
            weights[i] = dot(a[i], b);
            for (int j = 0; j <= i; j++) gram[i][j] = dot(a[i], a[j]);
            variance += gram[i][i] / n;
        }
        variance = Math.max(variance, 1e-9);
        for (int i = 0; i < n; i++) gram[i][i] += .08 * variance;
        solve(gram, weights);
        double[] residual = b.clone();
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < width; j++) residual[j] -= weights[i] * a[i][j];
        }
        metrics[3] = Math.sqrt(nearest.dist[6]);
        metrics[4] = Math.sqrt(dot(residual, residual));
        metrics[5] = metrics[4] / Math.sqrt(variance);
        metrics[6] = Math.sqrt(dot(b, b) / variance);
    }

    // In-place Cholesky solve for the regularised positive-definite 12 x 12 Gram matrix.
    private static void solve(double[][] a, double[] y) {
        for (int i = 0; i < y.length; i++) {
            for (int j = 0; j <= i; j++) {
                double v = a[i][j];
                for (int k = 0; k < j; k++) v -= a[i][k] * a[j][k];
                a[i][j] = i == j ? Math.sqrt(v) : v / a[j][j];
            }
            for (int j = 0; j < i; j++) y[i] -= a[i][j] * y[j];
            y[i] /= a[i][i];
        }
        for (int i = y.length - 1; i >= 0; i--) {
            for (int j = i + 1; j < y.length; j++) y[i] -= a[j][i] * y[j];
            y[i] /= a[i][i];
        }
    }

    static boolean weak(float[] signal) {
        double[] x = new double[signal.length], diff = new double[signal.length - 2];
        for (int i = 0; i < x.length; i++) {
            if (signal[i] < -.16 || signal[i] > 2.3) return true;
            x[i] = signal[i];
            if (i > 1) diff[i - 2] = x[i] - 2 * x[i - 1] + x[i - 2];
        }
        return std(diff) > .018 || std(x) < .007;
    }
}
