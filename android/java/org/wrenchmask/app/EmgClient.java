package org.wrenchmask.app;

import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.Context;
import android.os.*;
import java.util.*;

/** Independent BLE connection to the EMG peripheral. All state runs on main. */
final class EmgClient {
    static final UUID SERVICE = UUID.fromString("ca713100-31df-4eed-9291-342981d73100");
    static final UUID STATE = UUID.fromString("ca713101-31df-4eed-9291-342981d73100");
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    interface Listener {
        void status(String text);
        void sample(boolean smile, int envelope);
    }
    private final Context context;
    private final BluetoothAdapter adapter;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private boolean scanning;
    private final Runnable timeout = () -> close("EMG не отвечает. Подключи снова.");

    EmgClient(Context context, BluetoothAdapter adapter, Listener listener) {
        this.context = context;
        this.adapter = adapter;
        this.listener = listener;
    }

    void connect() {
        close("Поиск Wrench-EMG…");
        try {
            if (adapter == null || !adapter.isEnabled()) {
                listener.status("Включи Bluetooth.");
                return;
            }
            scanner = adapter.getBluetoothLeScanner();
            if (scanner == null) {
                listener.status("Поиск EMG недоступен.");
                return;
            }
            scanning = true;
            scanner.startScan(Collections.singletonList(
                    new ScanFilter.Builder().setServiceUuid(new ParcelUuid(SERVICE)).build()),
                    new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scan);
            main.postDelayed(timeout, 12000);
        } catch (Exception e) {
            close("Ошибка EMG: " + e.getMessage());
        }
    }

    private void stopScan() {
        if (scanning && scanner != null) {
            try { scanner.stopScan(scan); } catch (Exception ignored) {}
        }
        scanning = false;
    }

    void close(String message) {
        main.removeCallbacks(timeout);
        stopScan();
        BluetoothGatt old = gatt;
        gatt = null;
        if (old != null) {
            try { old.disconnect(); old.close(); } catch (Exception ignored) {}
        }
        listener.status(message);
    }

    private final ScanCallback scan = new ScanCallback() {
        @Override public void onScanResult(int type, ScanResult result) {
            main.post(() -> {
                if (!scanning) return;
                stopScan();
                listener.status("Подключение к Wrench-EMG…");
                try {
                    gatt = result.getDevice().connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE);
                    main.removeCallbacks(timeout);
                    main.postDelayed(timeout, 15000);
                } catch (Exception e) { close("Ошибка EMG: " + e.getMessage()); }
            });
        }
        @Override public void onScanFailed(int error) {
            main.post(() -> { if (scanning) close("Ошибка поиска EMG: " + error); });
        }
    };

    private void receive(BluetoothGatt g, byte[] bytes) {
        main.post(() -> {
            if (g != gatt || bytes.length != 4 || bytes[0] != 1
                    || (bytes[1] != 0 && bytes[1] != 1)) return;
            int envelope = (bytes[2] & 255) | ((bytes[3] & 255) << 8);
            if (envelope > 4095) return;
            main.removeCallbacks(timeout);
            main.postDelayed(timeout, 3000);
            listener.sample(bytes[1] == 1, envelope);
        });
    }

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
            main.post(() -> {
                if (g != gatt) { g.close(); return; }
                if (status != BluetoothGatt.GATT_SUCCESS || state == BluetoothProfile.STATE_DISCONNECTED) {
                    close("Связь с EMG потеряна. Подключи снова.");
                } else if (state == BluetoothProfile.STATE_CONNECTED) {
                    try {
                        if (!g.discoverServices()) close("Не удалось прочитать сервис EMG.");
                    } catch (Exception e) { close("Ошибка сервиса EMG."); }
                }
            });
        }
        @SuppressWarnings("deprecation")
        @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
            main.post(() -> {
                if (g != gatt) return;
                try {
                    BluetoothGattService service = g.getService(SERVICE);
                    BluetoothGattCharacteristic state = service == null ? null : service.getCharacteristic(STATE);
                    BluetoothGattDescriptor descriptor = state == null ? null : state.getDescriptor(CCCD);
                    if (status != 0 || descriptor == null || !g.setCharacteristicNotification(state, true)) {
                        close("Нужна прошивка MyoWareSmileBLE.");
                        return;
                    }
                    boolean accepted;
                    if (Build.VERSION.SDK_INT >= 33) {
                        accepted = g.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                                == BluetoothStatusCodes.SUCCESS;
                    } else {
                        descriptor.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                        accepted = g.writeDescriptor(descriptor);
                    }
                    if (!accepted) close("Не удалось включить данные EMG.");
                } catch (Exception e) { close("Ошибка подписки EMG: " + e.getMessage()); }
            });
        }
        @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
            main.post(() -> {
                if (g != gatt) return;
                if (status != 0) close("Ошибка подписки EMG: " + status);
                else listener.status("EMG подключён. Ожидание сигнала…");
            });
        }
        @SuppressWarnings("deprecation")
        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            if (STATE.equals(c.getUuid())) {
                byte[] bytes = c.getValue();
                if (bytes != null) receive(g, bytes.clone());
            }
        }
        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value) {
            if (STATE.equals(c.getUuid())) receive(g, value.clone());
        }
    };
}
