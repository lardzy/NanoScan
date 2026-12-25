package com.gttcgf.nanoscan.viewmodel;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.gttcgf.nanoscan.DeviceItem;
import com.gttcgf.nanoscan.data.model.DeviceLocalStatus;
import com.gttcgf.nanoscan.data.model.UserSession;
import com.gttcgf.nanoscan.data.repository.DeviceRepository;
import com.gttcgf.nanoscan.data.repository.SpectralRepository;
import com.gttcgf.nanoscan.data.repository.UserSessionRepository;
import com.gttcgf.nanoscan.ui.common.UiEvent;
import com.gttcgf.nanoscan.ui.state.DeviceDetailsUiState;

import android.os.Handler;
import android.os.Looper;

import com.gttcgf.nanoscan.screening.SpectrumRecord;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class DeviceDetailsViewModel extends AndroidViewModel {
    public static class DeviceDetailsAction {
        public enum Type {
            SHOW_TOAST,
            OPEN_SCAN,
            OPEN_SPECTRUM_PREVIEW,
            FINISH
        }

        private final Type type;
        private final String message;
        private final String fileName;
        private final DeviceItem deviceItem;
        private final boolean warmUp;

        public DeviceDetailsAction(Type type, String message, String fileName, DeviceItem deviceItem, boolean warmUp) {
            this.type = type;
            this.message = message;
            this.fileName = fileName;
            this.deviceItem = deviceItem;
            this.warmUp = warmUp;
        }

        public Type getType() {
            return type;
        }

        public String getMessage() {
            return message;
        }

        public String getFileName() {
            return fileName;
        }

        public DeviceItem getDeviceItem() {
            return deviceItem;
        }

        public boolean isWarmUp() {
            return warmUp;
        }
    }

    private final MutableLiveData<DeviceDetailsUiState> uiState = new MutableLiveData<>();
    private final MutableLiveData<UiEvent<DeviceDetailsAction>> events = new MutableLiveData<>();
    private final UserSessionRepository userSessionRepository;
    private final DeviceRepository deviceRepository;
    private final SpectralRepository spectralRepository;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final MutableLiveData<List<SpectrumRecord>> rows = new MutableLiveData<>(Collections.emptyList());
    private List<SpectrumRecord> catalog = Collections.emptyList();
    private int generation;
    private volatile int filterId;
    private String query = "";
    private SpectrumRecord.Scope scope = SpectrumRecord.Scope.CURRENT;
    private DeviceItem currentDevice;
    private String userPhoneNumber = "";

    public DeviceDetailsViewModel(@NonNull Application application) {
        super(application);
        this.userSessionRepository = new UserSessionRepository(application);
        this.deviceRepository = new DeviceRepository(application);
        this.spectralRepository = new SpectralRepository(application);
    }

    public LiveData<DeviceDetailsUiState> getUiState() {
        return uiState;
    }

    public LiveData<UiEvent<DeviceDetailsAction>> getEvents() {
        return events;
    }

    public void initialize(DeviceItem deviceItem) {
        if (currentDevice != null) return;
        this.currentDevice = deviceItem;
        UserSession session = userSessionRepository.getCurrentSession();
        this.userPhoneNumber = session.getPhoneNumber();
        uiState.setValue(DeviceDetailsUiState.initial(deviceItem));
    }

    public LiveData<List<SpectrumRecord>> getRecords() { return rows; }
    public List<SpectrumRecord> catalog() { return Collections.unmodifiableList(catalog); }

    public void filter(SpectrumRecord.Scope nextScope, String nextQuery) {
        scope = nextScope;
        query = nextQuery;
        int id = ++filterId;
        List<SpectrumRecord> snapshot = catalog;
        worker.execute(() -> {
            if (id != filterId) return;
            List<SpectrumRecord> matches = SpectrumRecord.filter(snapshot, nextScope, nextQuery);
            main.post(() -> {
                if (id == filterId) rows.setValue(matches);
            });
        });
    }

    public void refresh() {
        DeviceDetailsUiState state = uiState.getValue();
        if (state == null) return;
        int request = ++generation;
        DeviceItem target = currentDevice;
        uiState.setValue(new DeviceDetailsUiState(true, target, state.getBattery(), state.getTotalLampTime(),
                state.getReferenceUpdateDate(), state.getSpectraCount(), state.isWarmUp()));
        worker.execute(() -> {
            List<DeviceItem> devices = deviceRepository.getDevices(userPhoneNumber);
            DeviceItem latest = target;
            for (DeviceItem item : devices) {
                if (item.getDeviceMac().equalsIgnoreCase(target.getDeviceMac())) latest = item;
            }
            DeviceItem device = latest;
            DeviceLocalStatus status = deviceRepository.readDeviceLocalStatus(device.getDeviceMac());
            List<SpectrumRecord> index = spectralRepository.records(userPhoneNumber, device, devices);
            int count = 0;
            for (SpectrumRecord row : index) if (row.scope == SpectrumRecord.Scope.CURRENT) count++;
            int currentCount = count;
            main.post(() -> {
                if (request != generation) return;
                currentDevice = device;
                catalog = index;
                filter(scope, query);
                uiState.setValue(new DeviceDetailsUiState(false, device, status.getBattery(), status.getTotalLampTime(),
                        status.getReferenceUpdateTime(), currentCount, uiState.getValue().isWarmUp()));
            });
        });
    }

    @Override protected void onCleared() {
        generation++;
        filterId++;
        worker.shutdownNow();
        super.onCleared();
    }

    public void updateWarmUp(boolean warmUp) {
        DeviceDetailsUiState state = uiState.getValue();
        if (state == null) {
            return;
        }
        uiState.setValue(new DeviceDetailsUiState(state.isLoading(), state.getDeviceItem(), state.getBattery(), state.getTotalLampTime(), state.getReferenceUpdateDate(), state.getSpectraCount(), warmUp));
    }

    public void openScan() {
        DeviceDetailsUiState state = uiState.getValue();
        if (state == null) {
            return;
        }
        events.setValue(new UiEvent<>(new DeviceDetailsAction(DeviceDetailsAction.Type.OPEN_SCAN, null, null, state.getDeviceItem(), state.isWarmUp())));
    }

    public void openSpectrumPreview(String fileName) {
        events.setValue(new UiEvent<>(new DeviceDetailsAction(DeviceDetailsAction.Type.OPEN_SPECTRUM_PREVIEW, null, fileName, null, false)));
    }

    public void deleteSpectrum(SpectrumRecord record) {
        worker.execute(() -> {
            boolean deleted = spectralRepository.deleteSpectralRecord(userPhoneNumber, record);
            main.post(() -> {
                if (worker.isShutdown()) return;
                if (deleted) refresh();
                toast(deleted ? "已删除本机记录" : "未能删除，请刷新记录后重试");
            });
        });
    }

    private void toast(String message) {
        events.setValue(new UiEvent<>(new DeviceDetailsAction(DeviceDetailsAction.Type.SHOW_TOAST, message, null, null, false)));
    }

    public boolean deleteReference() {
        if (!spectralRepository.hasReference(currentDevice.getDeviceMac())) {
            toast("这台仪器没有已保存的本地参比");
            return false;
        }
        boolean deleted = spectralRepository.deleteReferenceIntensity(currentDevice.getDeviceMac());
        if (deleted) {
            refresh();
            events.postValue(new UiEvent<>(new DeviceDetailsAction(DeviceDetailsAction.Type.SHOW_TOAST, "本地参比已成功删除！", null, null, false)));
        } else {
            events.postValue(new UiEvent<>(new DeviceDetailsAction(DeviceDetailsAction.Type.SHOW_TOAST, "本地参比删除失败！", null, null, false)));
        }
        return deleted;
    }

    public boolean renameDevice(String newName) {
        boolean updated = deviceRepository.updateDeviceName(userPhoneNumber, currentDevice, newName);
        if (updated) {
            refresh();
            events.postValue(new UiEvent<>(new DeviceDetailsAction(DeviceDetailsAction.Type.SHOW_TOAST, "修改成功", null, null, false)));
        } else {
            events.postValue(new UiEvent<>(new DeviceDetailsAction(DeviceDetailsAction.Type.SHOW_TOAST, "修改失败", null, null, false)));
        }
        return updated;
    }

    public boolean deleteCurrentDevice() {
        boolean deleted = deviceRepository.deleteDevice(userPhoneNumber, currentDevice);
        if (deleted) {
            toast("已移除设备，本机光谱记录已保留");
            events.postValue(new UiEvent<>(new DeviceDetailsAction(DeviceDetailsAction.Type.FINISH, null, null, null, false)));
        } else {
            events.postValue(new UiEvent<>(new DeviceDetailsAction(DeviceDetailsAction.Type.SHOW_TOAST, "删除失败", null, null, false)));
        }
        return deleted;
    }

    public String getUserPhoneNumber() {
        return userPhoneNumber;
    }
}
