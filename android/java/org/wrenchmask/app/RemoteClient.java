package org.wrenchmask.app;

import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.Context;
import android.os.*;
import java.util.*;

/** Independent BLE connection to the remote. All state runs on main. */
final class RemoteClient {
    static final UUID SERVICE = UUID.fromString("ca713200-31df-4eed-9291-342981d73200");
    static final UUID STATE = UUID.fromString("ca713201-31df-4eed-9291-342981d73200");
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    interface Listener {
        void status(String text);
        void pressed(int button);
        void connected(boolean value);
    }
    private final Context context;
    private final BluetoothAdapter adapter;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private boolean scanning;
    private final RemoteCounters counters = new RemoteCounters();
    private final Runnable timeout = () -> close("Пульт не отвечает. Подключи снова.");

    RemoteClient(Context context, BluetoothAdapter adapter, Listener listener) {
        this.context = context;
        this.adapter = adapter;
        this.listener = listener;
    }

    void connect() {
        close("Поиск Wrench-Remote…");
        try {
            if (adapter == null || !adapter.isEnabled()) {
                listener.status("Включи Bluetooth.");
                return;
            }
            scanner = adapter.getBluetoothLeScanner();
            if (scanner == null) {
                listener.status("Поиск пульта недоступен.");
                return;
            }
            scanning = true;
            scanner.startScan(Collections.singletonList(
                    new ScanFilter.Builder().setServiceUuid(new ParcelUuid(SERVICE)).build()),
                    new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scan);
            main.postDelayed(timeout, 12000);
        } catch (Exception e) {
            close("Ошибка пульта: " + e.getMessage());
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
        counters.reset();
        listener.connected(false);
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
                listener.status("Подключение к Wrench-Remote…");
                try {
                    gatt = result.getDevice().connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE);
                    main.removeCallbacks(timeout);
                    main.postDelayed(timeout, 15000);
                } catch (Exception e) { close("Ошибка пульта: " + e.getMessage()); }
            });
        }
        @Override public void onScanFailed(int error) {
            main.post(() -> { if (scanning) close("Ошибка поиска пульта: " + error); });
        }
    };

    private void receive(BluetoothGatt g, byte[] bytes) {
        main.post(() -> {
            if (g != gatt) return;
            int pressed = counters.accept(bytes);
            if (pressed < 0) return;
            main.removeCallbacks(timeout);
            main.postDelayed(timeout, 3000);
            for (int i = 0; i < 6; i++) {
                if ((pressed & (1 << i)) != 0) listener.pressed(i);
            }
        });
    }
    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
            main.post(() -> {
                if (g != gatt) { g.close(); return; }
                if (status != BluetoothGatt.GATT_SUCCESS || state == BluetoothProfile.STATE_DISCONNECTED) {
                    close("Связь с пультом потеряна. Подключи снова.");
                } else if (state == BluetoothProfile.STATE_CONNECTED) {
                    try {
                        if (!g.discoverServices()) close("Не удалось прочитать сервис пульта.");
                    } catch (Exception e) { close("Ошибка сервиса пульта."); }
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
                        close("Нужна прошивка WrenchRemoteBLE4.");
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
                    if (!accepted) close("Не удалось включить данные пульта.");
                } catch (Exception e) { close("Ошибка подписки пульта: " + e.getMessage()); }
            });
        }
        @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
            main.post(() -> {
                if (g != gatt) return;
                if (status != 0) close("Ошибка подписки пульта: " + status);
                else { listener.connected(true); listener.status("Пульт подключён. Нажми кнопку."); }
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

