package com.gttcgf.nanoscan.data.repository;

import android.content.Context;
import android.content.SharedPreferences;

import com.gttcgf.nanoscan.LocalReferenceIntensity;
import com.gttcgf.nanoscan.NirSpectralData;
import com.gttcgf.nanoscan.DeviceItem;
import com.gttcgf.nanoscan.PredictionResultDescription;
import com.gttcgf.nanoscan.screening.SpectrumRecord;
import com.gttcgf.nanoscan.R;
import com.gttcgf.nanoscan.tools.SpectralDataUtils;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.LinkedHashMap;

public class SpectralRepository {
    private final Context appContext;

    public SpectralRepository(Context context) {
        this.appContext = context.getApplicationContext();
    }

    public List<SpectrumRecord> records(String account, DeviceItem device, List<DeviceItem> devices) {
        Map<String, String> names = new LinkedHashMap<>();
        Map<String, String> originalNames = new LinkedHashMap<>();
        for (DeviceItem item : devices) {
            names.put(item.getDeviceMac(), item.getDeviceName());
            originalNames.put(item.getDeviceMac(), item.getDeviceBluetoothName());
        }
        String mac = device.getDeviceMac();
        names.put(mac, device.getDeviceName());
        originalNames.put(mac, device.getDeviceBluetoothName());
        // Removing a pairing did not delete old spectra. Include those indexes in account-wide searches.
        String prefix = account + "_";
        String suffix = "_userSpectralFileMap.ser";
        for (String file : appContext.fileList()) {
            if (!file.startsWith(prefix) || !file.endsWith(suffix) || file.length() <= prefix.length() + suffix.length()) continue;
            String key = file.substring(prefix.length(), file.length() - suffix.length());
            if (android.bluetooth.BluetoothAdapter.checkBluetoothAddress(key.toUpperCase(Locale.ROOT))) {
                names.putIfAbsent(key, "已移除的仪器");
            }
        }
        List<SpectrumRecord> rows = SpectrumRecord.saved(appContext.getNoBackupFilesDir(), account, mac, names);
        for (Map.Entry<String, String> item : names.entrySet()) {
            for (Map.Entry<String, PredictionResultDescription> legacy :
                    loadSpectralIndex(account, item.getKey()).entrySet()) {
                rows.add(SpectrumRecord.legacy(legacy.getKey(), legacy.getValue(), item.getValue(),
                        item.getKey(), mac.equalsIgnoreCase(item.getKey()), originalNames.get(item.getKey())));
            }
        }
        rows.sort(SpectrumRecord.NEWEST);
        return rows;
    }

    public LinkedHashMap<String, PredictionResultDescription> loadSpectralIndex(String account, String device) {
        try {
            return SpectralDataUtils.readIndex(appContext, account, device);
        } catch (IOException | RuntimeException error) {
            android.util.Log.w("NanoScan", "跳过无法读取的旧光谱索引", error);
            return new LinkedHashMap<>();
        }
    }

    public boolean deleteSpectralRecord(String account, SpectrumRecord record) {
        if (record.isQuick()) return record.deleteSaved(appContext.getNoBackupFilesDir(), account);
        return SpectralDataUtils.deleteRecord(appContext, account, record.legacyMac, record.legacyFile);
    }

    public boolean saveSpectrum(String userPhoneNumber, NirSpectralData nirSpectralData) {
        return SpectralDataUtils.saveSpectrumFileToLocal(appContext, userPhoneNumber, nirSpectralData);
    }

    public LocalReferenceIntensity loadReferenceIntensity(String deviceMac) {
        try (FileInputStream fis = appContext.openFileInput(appContext.getString(R.string.file_localReferenceIntensity, deviceMac));
             ObjectInputStream ois = new ObjectInputStream(fis)) {
            LocalReferenceIntensity referenceIntensity = (LocalReferenceIntensity) ois.readObject();
            if (referenceIntensity.getDeviceMAC().equals(deviceMac)) {
                return referenceIntensity;
            }
        } catch (IOException | ClassNotFoundException ignored) {
        }
        return null;
    }

    public boolean saveReferenceIntensity(String deviceMac, LocalReferenceIntensity referenceIntensity) {
        try (FileOutputStream fos = appContext.openFileOutput(appContext.getString(R.string.file_localReferenceIntensity, deviceMac), Context.MODE_PRIVATE);
             ObjectOutputStream oos = new ObjectOutputStream(fos)) {
            oos.writeObject(referenceIntensity);
            if (referenceIntensity != null && referenceIntensity.getUpDateTime() != null) {
                String updateTime = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                        .format(referenceIntensity.getUpDateTime());
                SharedPreferences preferences = appContext.getSharedPreferences(deviceMac, Context.MODE_PRIVATE);
                preferences.edit()
                        .putString(appContext.getString(R.string.pref_app_reference_update_time), updateTime)
                        .apply();
            }
            return true;
        } catch (IOException exception) {
            return false;
        }
    }

    public boolean hasReference(String deviceMac) {
        return new File(appContext.getFilesDir(), appContext.getString(R.string.file_localReferenceIntensity, deviceMac)).isFile();
    }

    public boolean deleteReferenceIntensity(String deviceMac) {
        File referenceFile = new File(appContext.getFilesDir(), appContext.getString(R.string.file_localReferenceIntensity, deviceMac));
        boolean deleted = referenceFile.delete();
        if (deleted) {
            SharedPreferences preferences = appContext.getSharedPreferences(deviceMac, Context.MODE_PRIVATE);
            preferences.edit().remove(appContext.getString(R.string.pref_app_reference_update_time)).apply();
        }
        return deleted;
    }
}
