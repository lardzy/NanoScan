package com.gttcgf.nanoscan.r210;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Desktop JVM harness. Never compiled into the application. */
public final class ParityRunner {
    private static void emit(Report r) {
        int shown = 0, sure = 0, flags = 0;
        double[] q = new double[9], p = new double[9], display = new double[9];
        for (Report.Component c : r.components) {
            int j = FastScreening.FIBERS.indexOf(c.fiber);
            shown |= 1 << j;
            if (!c.grade.equals("疑似组分")) sure |= 1 << j;
            q[j] = c.amount;
            display[j] = c.displayAmount;
            p[j] = c.confidence;
        }
        for (Report.Risk risk : r.risks) flags |= 1 << risk.ordinal();
        System.out.println(shown + "," + sure + "," + flags + "," + (r.closed ? 1 : 0) + "," +
                r.domain + "," + r.pointGap + "," + r.modelGap + "," +
                Arrays.toString(p).replaceAll("[\\[\\] ]", "") + "," + Arrays.toString(q).replaceAll("[\\[\\] ]", "")
                + "," + Arrays.toString(display).replaceAll("[\\[\\] ]", ""));
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("--raw")) {
            BufferedReader files = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
            String path;
            while ((path = files.readLine()) != null) {
                try (InputStream in = new FileInputStream(path)) {
                    R210Scan scan = R210Scan.read(in);
                    System.out.println(scan.mode.name().toLowerCase(Locale.ROOT) + "," + scan.signalId + ","
                            + scan.gridId + "," + scan.repeats);
                }
            }
            return;
        }
        String root = "app/src/main/assets/r210/";
        FastScreening fast = new FastScreening(file -> new FileInputStream(root + file));
        if (args.length == 0) {
            for (String mode : new String[]{"column", "hadamard"}) {
                List<R210Scan> scans = new ArrayList<>();
                for (int i = 1; i <= 2; i++) {
                    try (InputStream in = new FileInputStream(root + "examples/" + mode + "-0" + i + ".csv")) {
                        R210Scan scan = R210Scan.read(in);
                        System.out.println(scan.gridId + " " + scan.signalId);
                        scans.add(scan);
                    }
                }
                FastScreening.Result result = fast.analyze(scans, 0);
                for (Report r : Arrays.asList(result.points.get(0), result.points.get(1), result.combined)) {
                    System.out.printf(Locale.ROOT, "%s %d %s %.5f %.5f %.5f%n", r.mode, r.count, r.risks, r.domain, r.pointGap, r.modelGap);
                    for (Report.Component c : r.components) {
                        System.out.printf(Locale.ROOT, "%s %s %.6f %.6f %s%n", c.fiber, c.grade, c.amount, c.confidence, c.percent());
                    }
                }
            }
            return;
        }
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(new FileInputStream(args[0])))) {
            int n = input.readInt();
            for (int i = 0; i < n; i++) {
                R210Scan.Mode mode = R210Scan.Mode.values()[input.readInt()];
                int count = input.readInt(), given = input.readInt();
                List<float[]> x = new ArrayList<>();
                for (int j = 0; j < count; j++) {
                    float[] v = new float[R210Scan.WIDTH];
                    for (int k = 0; k < v.length; k++) v[k] = input.readFloat();
                    x.add(v);
                }
                FastScreening.Result r = fast.evaluate(mode, x, given, new boolean[count], new boolean[count]);
                emit(r.combined);
                if (count > 1) for (Report p : r.points) emit(p);
            }
        }
    }
}
