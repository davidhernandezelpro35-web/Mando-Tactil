package com.mandotactil.gamepad;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Hace que el teléfono se anuncie por Bluetooth como un mando de juego HID
 * (perfil "HID Device", Android 9+) y envía los informes de estado al dispositivo
 * al que está conectado. Es un singleton para que sobreviva al cambio de actividad.
 *
 * Los permisos BLUETOOTH_CONNECT / BLUETOOTH_ADVERTISE los pide MainActivity antes de
 * llamar a estos métodos, por eso se silencia el aviso de lint.
 */
@SuppressLint("MissingPermission")
final class HidGamepad {

    interface Listener {
        void onChanged();
    }

    private static HidGamepad instance;

    static synchronized HidGamepad get(Context ctx) {
        if (instance == null) {
            instance = new HidGamepad(ctx.getApplicationContext());
        }
        return instance;
    }

    private static byte[] bytes(int... v) {
        byte[] b = new byte[v.length];
        for (int i = 0; i < v.length; i++) {
            b[i] = (byte) v[i];
        }
        return b;
    }

    /** Descriptor HID: gamepad con 16 botones, hat, 2 sticks (X,Y,Z,Rz) y 2 gatillos (Brake/Accelerator). */
    private static final byte[] DESCRIPTOR = bytes(
            0x05, 0x01,             // Usage Page (Generic Desktop)
            0x09, 0x05,             // Usage (Game Pad)
            0xA1, 0x01,             // Collection (Application)
            0x85, GamepadState.REPORT_ID, //   Report ID
            // 16 botones
            0x05, 0x09, 0x19, 0x01, 0x29, 0x10,
            0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x10, 0x81, 0x02,
            // Hat switch (4 bits, 0 = sin pulsar)
            0x05, 0x01, 0x09, 0x39,
            0x15, 0x01, 0x25, 0x08, 0x35, 0x00, 0x46, 0x3B, 0x01, 0x65, 0x14,
            0x75, 0x04, 0x95, 0x01, 0x81, 0x42,
            // Relleno de 4 bits
            0x65, 0x00, 0x75, 0x04, 0x95, 0x01, 0x81, 0x03,
            // Sticks: X, Y (izquierdo), Z, Rz (derecho)
            0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x32, 0x09, 0x35,
            0x35, 0x00, 0x45, 0x00,
            0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x04, 0x81, 0x02,
            // Gatillos: Brake (izq), Accelerator (der)
            0x05, 0x02, 0x09, 0xC5, 0x09, 0xC4,
            0x15, 0x00, 0x26, 0xFF, 0x00, 0x75, 0x08, 0x95, 0x02, 0x81, 0x02,
            0xC0                    // End Collection
    );

    private final Context ctx;
    private final BluetoothAdapter adapter;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();

    private BluetoothHidDevice hid;
    private boolean registered;
    private BluetoothDevice host;
    private String status;
    /** Último informe enviado y búfer de trabajo; se intercambian para no crear arrays en cada toque. */
    private byte[] lastReport = new byte[GamepadState.REPORT_SIZE];
    private byte[] nextReport = new byte[GamepadState.REPORT_SIZE];

    private HidGamepad(Context ctx) {
        this.ctx = ctx;
        BluetoothManager m = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
        adapter = m != null ? m.getAdapter() : null;
        status = adapter == null ? "Este dispositivo no tiene Bluetooth" : "Mando inactivo";
    }

    // ---------------------------------------------------------------- estado

    void addListener(Listener l) {
        listeners.add(l);
    }

    void removeListener(Listener l) {
        listeners.remove(l);
    }

    String statusText() {
        return status;
    }

    boolean isBluetoothOn() {
        return adapter != null && adapter.isEnabled();
    }

    boolean isRegistered() {
        return registered;
    }

    boolean isConnected() {
        return host != null;
    }

    static String nameOf(BluetoothDevice d) {
        String n = d.getName();
        return n != null && !n.isEmpty() ? n : d.getAddress();
    }

    private void setStatus(String s) {
        status = s;
        for (Listener l : listeners) {
            l.onChanged();
        }
    }

    // --------------------------------------------------------------- ciclo de vida

    /** Obtiene el perfil HID Device y registra el mando. */
    void start() {
        if (adapter == null) {
            return;
        }
        if (!adapter.isEnabled()) {
            setStatus("Bluetooth apagado: enciéndelo y vuelve a pulsar");
            return;
        }
        if (hid != null) {
            if (!registered) {
                registerApp();
            }
            return;
        }
        boolean ok = adapter.getProfileProxy(ctx, serviceListener, BluetoothProfile.HID_DEVICE);
        if (ok) {
            setStatus("Iniciando perfil HID…");
        } else {
            setStatus("Este teléfono no ofrece el perfil HID Device");
        }
    }

    void stop() {
        if (hid != null) {
            try {
                if (host != null) {
                    hid.disconnect(host);
                }
                hid.unregisterApp();
            } catch (RuntimeException ignored) {
                // el servicio Bluetooth pudo haberse reiniciado
            }
            adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid);
        }
        hid = null;
        registered = false;
        host = null;
        setStatus("Mando inactivo");
    }

    private void registerApp() {
        BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings(
                "Mando Tactil",
                "Mando virtual en pantalla tactil",
                "MandoTactil",
                BluetoothHidDevice.SUBCLASS2_GAMEPAD,
                DESCRIPTOR);
        boolean ok = hid.registerApp(sdp, null, null, ctx.getMainExecutor(), callback);
        if (!ok) {
            setStatus("No se pudo registrar el mando (¿otra app usa HID?)");
        }
    }

    // --------------------------------------------------------------- conexión

    List<BluetoothDevice> pairedDevices() {
        List<BluetoothDevice> list = new ArrayList<>();
        if (adapter != null && adapter.isEnabled()) {
            list.addAll(adapter.getBondedDevices());
        }
        return list;
    }

    void connect(BluetoothDevice device) {
        if (hid == null || !registered) {
            setStatus("Primero activa el mando");
            return;
        }
        setStatus("Conectando con " + nameOf(device) + "…");
        if (!hid.connect(device)) {
            setStatus("No se pudo iniciar la conexión con " + nameOf(device));
        }
    }

    /** Envía el estado al host; solo si cambió respecto al último informe. */
    void send(GamepadState state) {
        state.toReport(nextReport);
        if (Arrays.equals(nextReport, lastReport)) {
            return;
        }
        byte[] sent = nextReport;
        nextReport = lastReport;
        lastReport = sent;
        if (hid != null && host != null) {
            hid.sendReport(host, GamepadState.REPORT_ID, sent);
        }
    }

    // --------------------------------------------------------------- callbacks

    private final BluetoothProfile.ServiceListener serviceListener = new BluetoothProfile.ServiceListener() {
        @Override
        public void onServiceConnected(int profile, BluetoothProfile proxy) {
            if (profile == BluetoothProfile.HID_DEVICE) {
                hid = (BluetoothHidDevice) proxy;
                registerApp();
            }
        }

        @Override
        public void onServiceDisconnected(int profile) {
            if (profile == BluetoothProfile.HID_DEVICE) {
                hid = null;
                registered = false;
                host = null;
                setStatus("Perfil HID desconectado");
            }
        }
    };

    private final BluetoothHidDevice.Callback callback = new BluetoothHidDevice.Callback() {
        @Override
        public void onAppStatusChanged(BluetoothDevice pluggedDevice, boolean isRegistered) {
            registered = isRegistered;
            if (!isRegistered) {
                host = null;
                setStatus("Mando no registrado");
                return;
            }
            if (pluggedDevice != null && hid != null
                    && hid.getConnectionState(pluggedDevice) == BluetoothProfile.STATE_CONNECTED) {
                host = pluggedDevice;
                setStatus("Conectado a " + nameOf(pluggedDevice));
            } else {
                setStatus("Listo: empareja el teléfono desde el otro dispositivo");
            }
        }

        @Override
        public void onConnectionStateChanged(BluetoothDevice device, int state) {
            switch (state) {
                case BluetoothProfile.STATE_CONNECTED:
                    host = device;
                    setStatus("Conectado a " + nameOf(device));
                    if (hid != null) {
                        hid.sendReport(device, GamepadState.REPORT_ID, lastReport);
                    }
                    break;
                case BluetoothProfile.STATE_CONNECTING:
                    setStatus("Conectando con " + nameOf(device) + "…");
                    break;
                case BluetoothProfile.STATE_DISCONNECTING:
                    setStatus("Desconectando…");
                    break;
                default:
                    if (device != null && device.equals(host)) {
                        host = null;
                    }
                    setStatus("Desconectado: esperando conexión");
                    break;
            }
        }

        @Override
        public void onGetReport(BluetoothDevice device, byte type, byte id, int bufferSize) {
            if (hid != null) {
                hid.replyReport(device, type, id, lastReport);
            }
        }

        @Override
        public void onSetReport(BluetoothDevice device, byte type, byte id, byte[] data) {
            if (hid != null) {
                hid.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ);
            }
        }

        @Override
        public void onVirtualCableUnplug(BluetoothDevice device) {
            if (device != null && device.equals(host)) {
                host = null;
            }
            setStatus("El otro dispositivo desvinculó el mando");
        }
    };
}
