package com.mandotactil.gamepad;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** Pantalla principal: activa el mando Bluetooth, lo hace visible y abre el mando táctil. */
public class MainActivity extends Activity {

    private static final int REQ_PERMISSIONS = 1;

    private HidGamepad hid;
    private TextView statusView;
    private View statusDot;
    private Button activateButton;
    /** Acción que esperaba a que el usuario concediera los permisos de Bluetooth. */
    private Runnable pendingAction;

    private final HidGamepad.Listener listener = this::refresh;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        hid = HidGamepad.get(this);

        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(24), dp(20), dp(24));

        col.addView(buildHeader());
        col.addView(buildStatusCard(), params(20));

        activateButton = Ui.button(this, "Activar mando", Ui.PRIMARY, v -> withPermissions(this::activate));
        col.addView(buildStep(1, "Activar",
                "Registra el teléfono como un mando Bluetooth.",
                activateButton,
                Ui.button(this, "Detener mando", Ui.FLAT, v -> hid.stop())), params(16));

        col.addView(buildStep(2, "Emparejar",
                "Hazlo visible y búscalo desde el otro dispositivo (PC, TV, otro móvil), "
                        + "o conéctate a uno que ya hayas emparejado.",
                Ui.button(this, "Hacerlo visible", Ui.SECONDARY, v -> withPermissions(this::makeDiscoverable)),
                Ui.button(this, "Conectar a un dispositivo emparejado", Ui.SECONDARY,
                        v -> withPermissions(this::chooseDevice)),
                Ui.button(this, "Ajustes de Bluetooth", Ui.FLAT,
                        v -> startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)))), params(12));

        col.addView(buildStep(3, "Jugar",
                "Abre el mando en pantalla completa. Desde ☰ puedes personalizar los controles.",
                Ui.button(this, "Abrir mando táctil", Ui.PRIMARY,
                        v -> startActivity(new Intent(this, GamepadActivity.class)))), params(12));

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setFillViewport(true);
        scroll.addView(col);
        setContentView(scroll);
    }

    // ---------------------------------------------------------------- construcción de la interfaz

    private int dp(int v) {
        return Ui.dp(this, v);
    }

    private LinearLayout.LayoutParams params(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        return lp;
    }

    private TextView label(CharSequence text, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) {
            t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        return t;
    }

    private View buildHeader() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        row.addView(icon, new LinearLayout.LayoutParams(dp(64), dp(64)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(label("Mando Táctil", 26, Ui.TEXT, true));
        TextView sub = label("Tu teléfono como mando de juego Bluetooth", 14, Ui.TEXT_DIM, false);
        sub.setPadding(0, dp(2), 0, 0);
        titles.addView(sub);

        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(14);
        row.addView(titles, tlp);
        return row;
    }

    private View buildStatusCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(Ui.shape(Ui.CARD, dp(16)));

        statusDot = new View(this);
        statusDot.setBackground(Ui.oval(Ui.IDLE));
        card.addView(statusDot, new LinearLayout.LayoutParams(dp(12), dp(12)));

        statusView = label("", 15, Ui.TEXT, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        slp.leftMargin = dp(12);
        card.addView(statusView, slp);
        return card;
    }

    private View buildStep(int number, String title, String description, View... actions) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(Ui.shape(Ui.CARD, dp(16)));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView badge = label(String.valueOf(number), 13, Ui.ON_ACCENT, true);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(Ui.oval(Ui.ACCENT));
        head.addView(badge, new LinearLayout.LayoutParams(dp(26), dp(26)));

        TextView name = label(title, 17, Ui.TEXT, true);
        name.setPadding(dp(12), 0, 0, 0);
        head.addView(name);
        card.addView(head);

        TextView desc = label(description, 14, Ui.TEXT_DIM, false);
        card.addView(desc, params(8));

        for (View action : actions) {
            card.addView(action, params(10));
        }
        return card;
    }

    // ---------------------------------------------------------------- permisos y acciones

    private boolean hasBluetoothPermissions() {
        if (Build.VERSION.SDK_INT < 31) {
            return true;
        }
        return checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED;
    }

    /** Ejecuta la acción ya mismo si hay permisos; si no, los pide y la ejecuta al concederlos. */
    private void withPermissions(Runnable action) {
        if (hasBluetoothPermissions()) {
            action.run();
            return;
        }
        pendingAction = action;
        requestPermissions(new String[]{
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_ADVERTISE}, REQ_PERMISSIONS);
    }

    private void activate() {
        if (!hid.isBluetoothOn()) {
            startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));
            return;
        }
        hid.start();
    }

    private void makeDiscoverable() {
        if (!hid.isRegistered()) {
            toast("Primero pulsa «Activar mando»");
            return;
        }
        Intent i = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
        i.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300);
        startActivity(i);
    }

    private void chooseDevice() {
        final List<BluetoothDevice> devices = hid.pairedDevices();
        if (devices.isEmpty()) {
            toast("No hay dispositivos emparejados");
            return;
        }
        String[] names = new String[devices.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = HidGamepad.nameOf(devices.get(i));
        }
        new AlertDialog.Builder(this)
                .setTitle("Conectar a…")
                .setItems(names, (d, which) -> hid.connect(devices.get(which)))
                .show();
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_PERMISSIONS) {
            return;
        }
        Runnable action = pendingAction;
        pendingAction = null;
        if (hasBluetoothPermissions()) {
            if (action != null) {
                action.run();
            }
        } else {
            Toast.makeText(this, "Sin permisos de Bluetooth no se puede crear el mando",
                    Toast.LENGTH_LONG).show();
        }
    }

    // ---------------------------------------------------------------- ciclo de vida

    private void refresh() {
        statusView.setText(hid.statusText());
        int color = hid.isConnected() ? Ui.OK : hid.isRegistered() ? Ui.WARN : Ui.IDLE;
        ((GradientDrawable) statusDot.getBackground()).setColor(color);
        activateButton.setText(hid.isRegistered() ? "Mando activo ✓" : "Activar mando");
    }

    @Override
    protected void onStart() {
        super.onStart();
        hid.addListener(listener);
        refresh();
    }

    @Override
    protected void onStop() {
        hid.removeListener(listener);
        super.onStop();
    }
}
