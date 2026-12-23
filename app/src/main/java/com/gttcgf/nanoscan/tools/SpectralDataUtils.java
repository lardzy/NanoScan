package com.gttcgf.nanoscan.tools;

import android.content.Context;
import android.util.Log;
import android.util.AtomicFile;

import com.github.mikephil.charting.data.Entry;
import com.gttcgf.nanoscan.mEntry;
import com.gttcgf.nanoscan.DeviceItem;
import com.gttcgf.nanoscan.NirSpectralData;
import com.gttcgf.nanoscan.PredictionResultDescription;
import com.gttcgf.nanoscan.R;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class SpectralDataUtils {
    private static final String TAG = "SpectralDataUtils";
    public static final int STORAGE_MAXIMUM = 10000;
    private SpectralDataUtils() {
        throw new UnsupportedOperationException("Utility class");
    }

    // A legacy index belongs to one account and one instrument. Never reuse the last screen's map.
    private static AtomicFile index(Context context, String phone, String device) {
        return new AtomicFile(new File(context.getFilesDir(),
                context.getString(R.string.file_userSpectralFileMap, phone, device)));
    }

    public static synchronized LinkedHashMap<String, PredictionResultDescription> readIndex(
            Context context, String phone, String device) throws IOException {
        LinkedHashMap<String, PredictionResultDescription> entries = new LinkedHashMap<>();
        if (phone.isEmpty() || device.isEmpty()) return entries;
        AtomicFile file = index(context, phone, device);
        if (!file.getBaseFile().exists()) return entries;
        try (ObjectInputStream stream = new ObjectInputStream(file.openRead())) {
            Object data = stream.readObject();
            if (!(data instanceof Map)) throw new IOException("光谱索引格式有误");
            for (Map.Entry<?, ?> item : ((Map<?, ?>) data).entrySet()) {
                if (!(item.getKey() instanceof String) || !(item.getValue() instanceof PredictionResultDescription)) {
                    throw new IOException("光谱索引条目有误");
                }
                entries.put((String) item.getKey(), (PredictionResultDescription) item.getValue());
            }
        } catch (ClassNotFoundException e) {
            throw new IOException("无法识别光谱索引", e);
        }
        return entries;
    }

    private static void writeIndex(AtomicFile file, LinkedHashMap<String, PredictionResultDescription> entries)
            throws IOException {
        FileOutputStream stream = file.startWrite();
        try {
            ObjectOutputStream output = new ObjectOutputStream(stream);
            output.writeObject(entries);
            output.flush();
            file.finishWrite(stream);
        } catch (IOException | RuntimeException error) {
            file.failWrite(stream);
            throw error;
        }
    }

    public static synchronized boolean saveSpectrumFileToLocal(Context context, String phone, NirSpectralData data) {
        if (phone.isEmpty() || data == null) return false;
        String id = data.getFileNamePrefix();
        if (id == null || id.isEmpty()) return false;
        String device = data.getDeviceMAC();
        File dir = new File(context.getFilesDir(), phone);
        if (!dir.isDirectory() && !dir.mkdirs()) return false;
        File scan = new File(dir, context.getString(R.string.file_nirSpectralData, id));
        try {
            LinkedHashMap<String, PredictionResultDescription> entries = readIndex(context, phone, device);
            if (!scan.createNewFile()) return false;
            String evict = null;
            try {
                try (ObjectOutputStream out = new ObjectOutputStream(new FileOutputStream(scan))) {
                    out.writeObject(data);
                }
                if (entries.size() >= STORAGE_MAXIMUM) {
                    evict = entries.keySet().iterator().next();
                    entries.remove(evict);
                }
                entries.put(id, new PredictionResultDescription(data.getDateTime(), data.getPredictResultsDescription(),
                        data.getCaptureName(), data.getCaptureMode()));
                writeIndex(index(context, phone, device), entries);
            } catch (IOException | RuntimeException error) {
                if (!scan.delete()) Log.w(TAG, "未能清理未保存的光谱");
                throw error;
            }
            if (evict != null) deleteNirSpectralDataFile(context, phone, evict);
            return true;
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "本机光谱保存失败", error);
            return false;
        }
    }

    public static synchronized boolean deleteRecord(Context context, String phone, String device, String id) {
        try {
            LinkedHashMap<String, PredictionResultDescription> entries = readIndex(context, phone, device);
            PredictionResultDescription previous = entries.remove(id);
            if (previous == null) return false;
            AtomicFile file = index(context, phone, device);
            File scan = new File(new File(context.getFilesDir(), phone),
                    context.getString(R.string.file_nirSpectralData, id));
            writeIndex(file, entries);
            if (!scan.exists() || scan.delete()) return true;
            // Restore the index if deletion of the data failed.
            entries.put(id, previous);
            writeIndex(file, entries);
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "本机光谱删除失败", error);
        }
        return false;
    }

    // 根据手机号、文件全名，读取红外光谱文件（文件包含图谱、预测结果）
    public static NirSpectralData readNirSpectralDataFromFile(Context context, String userPhoneNumber, String fileName) {
        // 光谱文件夹路径名称格式为手机号
        if (!userPhoneNumber.isEmpty() && !fileName.isEmpty()) {
            File userDir = new File(context.getFilesDir(), userPhoneNumber);
            File NirSpectralDataFile = new File(userDir, context.getString(R.string.file_nirSpectralData, fileName));
            try (
                    FileInputStream fis = new FileInputStream(NirSpectralDataFile);
                    ObjectInputStream ois = new ObjectInputStream(fis)
            ) {
                return (NirSpectralData) ois.readObject();
            } catch (IOException | ClassNotFoundException | ClassCastException e) {
                Log.e(TAG, "readNirSpectralDataFromFile: 未根据索引找到光谱文件");
                return null;
            }
        } else {
            return null;
        }
    }

    // 将NirSpectralData里面的mEntry对象ArrayList集合，转换为图表的Entry对象ArrayList集合。
    public static ArrayList<Entry> nirSpectralDataProcessor(ArrayList<mEntry> mEntries) {
        if (mEntries != null) {
            ArrayList<Entry> entry = new ArrayList<>();
            for (mEntry mEntry : mEntries) {
                entry.add(new Entry(mEntry.getX(), mEntry.getY()));
            }
            return entry;
        } else {
            return null;
        }
    }

    // 根据手机号、文件名删除本地红外光谱文件
    public static boolean deleteNirSpectralDataFile(Context context, String phoneNumber, String fileName) {
        Log.d(TAG, "deleteNirSpectralDataFile: deleteNirSpectralDataFile called.");
        if (phoneNumber.isEmpty() || fileName.isEmpty()) {
            return false;
        } else {
            File file = new File(context.getFilesDir(), phoneNumber);
            File NirSpectralDataFile = new File(file, context.getString(R.string.file_nirSpectralData, fileName));
            return NirSpectralDataFile.delete();
        }
    }

    // 从本地序列化文件读取设备集合对象
    public static List<DeviceItem> readDeviceListFromFile(Context context, String
            userPhoneNumber) {
        // 文件中读取到的所有的设备列表
        List<DeviceItem> loadedDeviceList = new ArrayList<>();
        // 筛选出的当前用户的设备列表
        List<DeviceItem> itemList = new ArrayList<>();

        try (FileInputStream fis = context.openFileInput(context.getString(R.string.file_deviceItem, userPhoneNumber));
             ObjectInputStream ois = new ObjectInputStream(fis)) {
            Log.d(TAG, "主界面-设备列表文件读取成功！");
            loadedDeviceList = (List<DeviceItem>) ois.readObject();
        } catch (IOException | ClassNotFoundException e) {
            Log.e(TAG, "主界面-设备列表文件不存在或读取失败！");
        }
        // 只读取当前用户的设备
        if (!loadedDeviceList.isEmpty()) {
            for (int i = 0; i < loadedDeviceList.size(); i++) {
                DeviceItem deviceItem = loadedDeviceList.get(i);
                if (deviceItem.getUser().equals(userPhoneNumber)) {
                    itemList.add(loadedDeviceList.get(i));
                }
            }
        }
        return itemList;
    }

    // 将设备列表写入文件
    public static boolean writeDeviceListToFile(Context context, String
            userPhoneNumber, List<DeviceItem> itemList) {
        try (FileOutputStream fos = context.openFileOutput(context.getString(R.string.file_deviceItem, userPhoneNumber), 0);
             ObjectOutputStream oos = new ObjectOutputStream(fos)) {
            oos.writeObject(itemList);
            Log.d(TAG, "设备列表界面-设备列表配置文件已写入本地");
        } catch (IOException e) {
            Log.e(TAG, "设备列表界面-配置信息写入失败，请检查设备存储空间！");
            return false;
        }
        return true;
    }

}
