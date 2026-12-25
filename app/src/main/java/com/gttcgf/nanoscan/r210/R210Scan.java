package com.gttcgf.nanoscan.r210;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** A validated, single-section 228-point acquisition. Labels and ADC footers are never model inputs. */
public final class R210Scan {
    public static final int POINTS = 228;
    static final int WIDTH = 224;
    public enum Mode { Column, Hadamard }
    private static final String BEGIN = "***Scan Data***", END = "***End of Scan Data***";
    private static final String COLUMNS = "Wavelength (nm),Absorbance (AU),Reference Signal (unitless),Sample Signal (unitless)";
    public final Mode mode;
    public final int repeats;
    public final String gridId, signalId;
    private final double[] wave, absorbance, reference, sample;
    final float[] signal;

    private R210Scan(Mode mode, int repeats, double[] wave, double[] au, double[] ref, double[] sample) {
        this.mode = mode;
        this.repeats = repeats;
        this.wave = wave;
        absorbance = au;
        reference = ref;
        this.sample = sample;
        require(repeats >= 0 && repeats < 1000000, "请核对仪器内部重复次数");
        validate();
        ByteBuffer axis = ByteBuffer.allocate(8 * POINTS).order(ByteOrder.LITTLE_ENDIAN);
        axis.asDoubleBuffer().put(wave);
        gridId = ModelData.hex(ModelData.sha256().digest(axis.array()));
        signal = new float[WIDTH];
        // Match the frozen Python reader: cast AU to float before linear interpolation.
        for (int i = 0, j = 0; i < WIDTH; i++) {
            double x = 902 + i * (798.0 / (WIDTH - 1));
            while (j < POINTS - 2 && wave[j + 1] < x) j++;
            double a = (float) au[j], b = (float) au[j + 1];
            signal[i] = (float) (a + (b - a) / (wave[j + 1] - wave[j]) * (x - wave[j]));
        }
        ByteBuffer data = ByteBuffer.allocate(4 * WIDTH).order(ByteOrder.LITTLE_ENDIAN);
        data.asFloatBuffer().put(signal);
        signalId = ModelData.hex(ModelData.sha256().digest(data.array()));
    }

    public double wavelength(int i) { return wave[i]; }
    public double absorbance(int i) { return absorbance[i]; }

    public static R210Scan fromDevice(String model, String config, int sections, int type,
                                      int resolution, int repeats, byte[] error, int length,
                                      double[] wavelength, int[] reference, int[] sample) {
        require(sections == 1 && resolution == POINTS && length == POINTS, "请使用单区间、228 点的扫描配置");
        require(type == 0 || type == 1, "请选择 Column 或 Hadamard 模式");
        Mode mode = checkMode(model, config, type == 0 ? "Column" : "Hadamard");
        require(error != null && error.length >= 20, "未读到设备状态，请重新连接仪器");
        for (int i = 0; i < 20; i++) require(error[i] == 0, "手持仪报告错误，请检查设备后重测");
        require(wavelength != null && sample != null && reference != null
                && wavelength.length >= POINTS && reference.length >= POINTS && sample.length >= POINTS,
                "测量数据或参比不完整，请重新采集");
        double[] ref = new double[POINTS], src = new double[POINTS], au = new double[POINTS];
        for (int i = 0; i < POINTS; i++) {
            ref[i] = reference[i];
            src[i] = sample[i];
            au[i] = (float) -Math.log10(src[i] / ref[i]);
        }
        return new R210Scan(mode, repeats, Arrays.copyOf(wavelength, POINTS), au, ref, src);
    }

    /** An archived measurement has its own reference and AU. Never consult current SDK state. */
    public static R210Scan fromRecord(Mode mode, int repeats, double[] wave, double[] au,
                                      double[] reference, double[] sample) {
        require(mode != null, "记录缺少扫描模式");
        for (double[] column : new double[][]{wave, au, reference, sample}) {
            require(column != null && column.length == POINTS, "仅支持完整的 228 点光谱记录");
        }
        return new R210Scan(mode, repeats, wave.clone(), au.clone(), reference.clone(), sample.clone());
    }

    /** Canonical unlabelled CSV for local drafts, saved samples and export. */
    public byte[] csv() {
        StringBuilder out = new StringBuilder("***Scan Config Information***\nScan Config Type:,Slew,Num Section:,1\n");
        out.append("Section Config Type:,").append(mode).append("\nDigital Resolution:,228\n");
        if (repeats > 0) out.append("Num Repeats:,").append(repeats).append('\n');
        out.append("***General Information***\nModel Name:,NIR-R210\n").append(BEGIN).append('\n').append(COLUMNS).append('\n');
        for (int i = 0; i < POINTS; i++) {
            out.append(wave[i]).append(',').append(absorbance[i]).append(',').append(reference[i]).append(',')
                    .append(sample[i]).append('\n');
        }
        return out.append(END).append('\n').toString().getBytes(StandardCharsets.UTF_8);
    }

    public static R210Scan read(InputStream input) throws IOException {
        if (input == null) throw new IOException("无法打开所选文件");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = input.read(buf)) != -1) {
            require(bytes.size() + n <= 4 * 1024 * 1024, "单条光谱文件不能超过 4 MiB");
            bytes.write(buf, 0, n);
        }
        String csv = bytes.toString("UTF-8").replace("\uFEFF", "").replace("\r\n", "\n").replace('\r', '\n');
        int begin = csv.indexOf(BEGIN), end = csv.indexOf(END);
        require(begin >= 0 && end > begin && begin == csv.lastIndexOf(BEGIN) && end == csv.lastIndexOf(END),
                "请选择一份完整的 NIR-R210 原始 CSV");
        Map<String, String> params = header(csv.substring(0, begin));
        Mode mode = checkMode(params.get("model name"), params.get("scan config name"), params.get("section config type"));
        require("1".equals(params.getOrDefault("num section", "1"))
                && "228".equals(params.get("digital resolution")), "只支持单区间、228 点的原始导出");
        String details = params.getOrDefault("error details", "").toLowerCase(Locale.ROOT);
        require(!details.contains("battery low"), "手持仪电量过低，请充电后重测");
        require(params.getOrDefault("error status", "0").matches("(0[xX])?0+")
                && params.getOrDefault("error code", "0").matches("(0[xX])?0+")
                && (details.isEmpty() || details.equals("none") || details.equals("not found")),
                "手持仪报告错误，请检查仪器后重测");
        String reps = params.getOrDefault("num repeats", "");
        require(reps.isEmpty() || reps.matches("[1-9][0-9]{0,5}"), "内部重复次数无效");
        String[] rows = csv.substring(begin + BEGIN.length(), end).replaceFirst("^[, \\t\\n]+", "").trim().split("\n");
        require(rows.length == POINTS + 1, "扫描区需要 228 行光谱数据");
        require(COLUMNS.equalsIgnoreCase(String.join(",", fields(rows[0]))), "需要波长、吸光度、参比和样品信号四列");
        double[][] data = new double[4][POINTS];
        for (int i = 0; i < POINTS; i++) {
            String[] values = fields(rows[i + 1]);
            require(values.length == 4, "第 " + (i + 1) + " 个波长的数据列数错误");
            try {
                for (int j = 0; j < 4; j++) data[j][i] = Double.parseDouble(values[j]);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("第 " + (i + 1) + " 个波长包含无效数值");
            }
        }
        return new R210Scan(mode, reps.isEmpty() ? 0 : Integer.parseInt(reps), data[0], data[1], data[2], data[3]);
    }

    private static String[] fields(String line) {
        String[] fields = line.trim().split(",");
        for (int i = 0; i < fields.length; i++) fields[i] = fields[i].trim();
        return fields;
    }

    private static Map<String, String> header(String text) {
        Map<String, String> out = new HashMap<>();
        for (String line : text.split("\n")) {
            String[] row = fields(line);
            for (int i = 0; i + 1 < row.length; i++) {
                String key = row[i].toLowerCase(Locale.ROOT).replaceFirst(":$", "");
                if (key.isEmpty() || key.startsWith("*")) continue;
                if (i == 0 || key.equals("error status") || key.equals("error code") || key.equals("error details")) {
                    require(!out.containsKey(key), "扫描配置重复，请核对文件");
                    out.put(key, row[i + 1]);
                } else if (key.equals("num section")) {
                    out.putIfAbsent(key, row[i + 1]);
                }
            }
        }
        return out;
    }

    private static Mode checkMode(String model, String config, String type) {
        require(model != null && "NIR-R210".equalsIgnoreCase(model.trim()), "快速筛查仅支持 NIR-R210 手持仪");
        for (Mode mode : Mode.values()) {
            if (!mode.name().equalsIgnoreCase(type)) continue;
            String first = config == null ? "" : config.trim().split("\\s+")[0];
            require(!("Column".equalsIgnoreCase(first) || "Hadamard".equalsIgnoreCase(first))
                    || first.equalsIgnoreCase(type), "配置名称与扫描模式不一致");
            return mode;
        }
        throw new IllegalArgumentException("请选择 Column 或 Hadamard 模式");
    }

    private void validate() {
        require(wave[0] >= 898 && wave[0] <= 902 && wave[POINTS - 1] >= 1700 && wave[POINTS - 1] <= 1704,
                "波长需覆盖 902–1700 nm");
        double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
        double[] second = new double[POINTS - 2];
        int run = 1;
        for (int i = 0; i < POINTS; i++) {
            double v = absorbance[i];
            require(Double.isFinite(v) && Double.isFinite(reference[i]) && Double.isFinite(sample[i])
                    && reference[i] > 0 && sample[i] > 0, "存在无效数值或非正信号，请重测");
            require(Math.abs(v - (Math.log10(reference[i]) - Math.log10(sample[i]))) <= 1e-4,
                    "吸光度与参比、样品信号不符");
            min = Math.min(min, v);
            max = Math.max(max, v);
            if (i > 0) {
                double step = wave[i] - wave[i - 1];
                require(step >= 2.4 && step <= 5.7, "波长网格异常，请使用仪器原始导出");
                require(Math.abs(v - absorbance[i - 1]) <= .30, "光谱跳变过大，请重测");
                run = v == absorbance[i - 1] ? run + 1 : 1;
                require(run < 22, "光谱存在长段恒定值，请检查饱和或缺段");
            }
            if (i > 1) second[i - 2] = v - 2 * absorbance[i - 1] + absorbance[i - 2];
        }
        require(max - min >= 1e-4 && Maths.std(absorbance) >= 1e-5, "光谱近乎恒定，请重测");
        require(min >= -1 && max <= 5 && Maths.std(second) <= .05, "信号越界或噪声过强，请重测");
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalArgumentException(message);
    }
}
