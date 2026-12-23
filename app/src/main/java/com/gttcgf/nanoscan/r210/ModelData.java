package com.gttcgf.nanoscan.r210;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

/** Read once on a worker thread. The model has no Android or Python dependency. */
final class ModelData {
    private final Properties metadata = new Properties();
    private final Map<String, float[]> floats = new HashMap<>();
    private final Map<String, double[]> doubles = new HashMap<>();

    ModelData(FastScreening.Source assets) throws IOException {
        try (InputStreamReader in = new InputStreamReader(assets.open("model.properties"), StandardCharsets.UTF_8)) {
            metadata.load(in);
        }
        if (!FastScreening.VERSION.equals(value("version"))
                || !String.join(",", FastScreening.FIBERS).equals(value("fibers"))) {
            throw new IOException("内置模型版本与纤维清单不匹配");
        }
        for (String file : new String[]{"neural.nirq", "reference.nirq"}) {
            MessageDigest digest = sha256();
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(
                    new DigestInputStream(assets.open(file), digest), 65536))) {
                read(in);
            }
            if (!hex(digest.digest()).equals(value(file))) throw new IOException("内置模型校验失败，请重新安装");
        }
    }

    private void read(DataInputStream in) throws IOException {
        if (in.readInt() != 0x52323130 || in.readUnsignedShort() != 1) throw new IOException("模型格式错误");
        byte[] slice = new byte[65536];
        ByteBuffer buffer = ByteBuffer.wrap(slice).order(ByteOrder.LITTLE_ENDIAN);
        while (true) {
            String key = in.readUTF();
            if (key.isEmpty()) break;
            int kind = in.readUnsignedByte();
            int count = in.readInt();
            if ((kind != 'f' && kind != 'd') || count < 1 || count > 1200000
                    || floats.containsKey(key) || doubles.containsKey(key)) {
                throw new IOException("模型参数错误");
            }
            int step = kind == 'f' ? 4 : 8;
            float[] f = kind == 'f' ? new float[count] : null;
            double[] d = kind == 'd' ? new double[count] : null;
            for (int i = 0; i < count; i += slice.length / step) {
                int n = Math.min(count - i, slice.length / step);
                in.readFully(slice, 0, n * step);
                if (f != null) buffer.asFloatBuffer().get(f, i, n);
                else buffer.asDoubleBuffer().get(d, i, n);
            }
            if (f != null) floats.put(key, f);
            else doubles.put(key, d);
        }
        if (in.read() != -1) throw new IOException("模型尾部异常");
    }

    String value(String name) { return metadata.getProperty(name); }
    float[] f(String name) { return floats.get(name); }
    double[] d(String name) { return doubles.get(name); }
    double number(String name) { return d(name)[0]; }

    static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    static String hex(byte[] hash) {
        StringBuilder out = new StringBuilder();
        for (byte b : hash) out.append(Character.forDigit((b & 255) >>> 4, 16)).append(Character.forDigit(b & 15, 16));
        return out.toString();
    }
}
