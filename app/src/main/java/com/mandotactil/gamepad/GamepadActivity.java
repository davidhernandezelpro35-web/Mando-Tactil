package com.mandotactil.gamepad;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Pantalla del mando: controles táctiles a pantalla completa, con modo de edición. */
public class GamepadActivity extends Activity {

    private HidGamepad hid;
    private ControlsView pad;
    private TextView status;
    private TextView menuButton;
    private View toolbar;
    private boolean editing;

    private final HidGamepad.Listener listener = this::refreshStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        getWindow().setAttributes(lp);

        hid = HidGamepad.get(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);

        pad = new ControlsView(this);
        pad.setStateListener(s -> hid.send(s));
        root.addView(pad, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Estado de la conexión (arriba, centrado)
        status = new TextView(this);
        status.setTextSize(11);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(10), dp(2), dp(10), dp(2));
        status.setBackground(Ui.shape(0x66000000, dp(10)));
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        slp.topMargin = dp(2);
        root.addView(status, slp);

        // Botón de menú (abajo, centrado)
        menuButton = new TextView(this);
        menuButton.setText("☰");
        menuButton.setTextSize(22);
        menuButton.setTextColor(Color.WHITE);
        menuButton.setGravity(Gravity.CENTER);
        menuButton.setBackground(Ui.shape(0x66000000, dp(24)));
        menuButton.setOnClickListener(v -> showMenu());
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(dp(48), dp(48),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        mlp.bottomMargin = dp(8);
        root.addView(menuButton, mlp);

        buildToolbar(root);
        setContentView(root);
    }

    private void buildToolbar(FrameLayout root) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(4), dp(8), dp(4));

        addTool(bar, "＋ Añadir", Ui.SECONDARY, v -> showAddDialog());
        addTool(bar, "Asignar", Ui.SECONDARY, v -> showAssignDialog());
        addTool(bar, "Tamaño −", Ui.SECONDARY, v -> {
            if (hasSelection()) {
                pad.resizeSelected(1f / 1.1f);
            }
        });
        addTool(bar, "Tamaño ＋", Ui.SECONDARY, v -> {
            if (hasSelection()) {
                pad.resizeSelected(1.1f);
            }
        });
        addTool(bar, "Borrar", Ui.SECONDARY, v -> {
            if (hasSelection()) {
                pad.deleteSelected();
            }
        });
        addTool(bar, "Opacidad", Ui.SECONDARY, v ->
                Toast.makeText(this, "Opacidad " + pad.cycleAlpha() + " %", Toast.LENGTH_SHORT).show());
        addTool(bar, "Restaurar", Ui.SECONDARY, v -> new AlertDialog.Builder(this)
                .setTitle("Restaurar controles")
                .setMessage("Se perderá tu diseño y volverá el original.")
                .setPositiveButton("Restaurar", (d, w) -> pad.resetDefaults())
                .setNegativeButton("Cancelar", null)
                .show());
        addTool(bar, "✔ Listo", Ui.PRIMARY, v -> setEditing(false));

        // Si no caben todos los botones, la barra se desplaza en horizontal.
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setBackground(Ui.shape(0xDD000000, dp(14)));
        scroll.setVisibility(View.GONE);
        scroll.addView(bar);
        toolbar = scroll;

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = dp(6);
        lp.leftMargin = dp(8);
        lp.rightMargin = dp(8);
        root.addView(scroll, lp);
    }

    private void addTool(LinearLayout bar, String label, int style, View.OnClickListener l) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(3);
        lp.rightMargin = dp(3);
        bar.addView(Ui.chip(this, label, style, l), lp);
    }

    private int dp(int v) {
        return Ui.dp(this, v);
    }

    // ---------------------------------------------------------------- menús

    private void showMenu() {
        new AlertDialog.Builder(this)
                .setTitle("Mando")
                .setItems(new String[]{"Editar controles", "Salir del mando"}, (d, which) -> {
                    if (which == 0) {
                        setEditing(true);
                    } else {
                        finish();
                    }
                })
                .show();
    }

    private void setEditing(boolean on) {
        editing = on;
        pad.setEditMode(on);
        toolbar.setVisibility(on ? View.VISIBLE : View.GONE);
        menuButton.setVisibility(on ? View.GONE : View.VISIBLE);
    }

    private boolean hasSelection() {
        if (pad.getSelected() == null) {
            Toast.makeText(this, "Toca un control para seleccionarlo", Toast.LENGTH_SHORT).show();
            return false;
        }
        return true;
    }

    private void showAddDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Añadir control")
                .setItems(new String[]{"Botón", "Cruceta", "Stick izquierdo", "Stick derecho"},
                        (d, which) -> {
                            if (which == 0) {
                                pad.addElement(ControlElement.BUTTON, 0);
                                showAssignDialog();
                            } else if (which == 1) {
                                pad.addElement(ControlElement.DPAD, 0);
                            } else {
                                pad.addElement(ControlElement.STICK, which == 2 ? 0 : 1);
                            }
                        })
                .show();
    }

    private void showAssignDialog() {
        ControlElement s = pad.getSelected();
        if (s == null) {
            hasSelection();
            return;
        }
        if (s.type == ControlElement.BUTTON) {
            new AlertDialog.Builder(this)
                    .setTitle("¿Qué botón es?")
                    .setItems(GamepadState.NAMES, (d, which) -> pad.setSelectedCode(which))
                    .show();
        } else if (s.type == ControlElement.STICK) {
            new AlertDialog.Builder(this)
                    .setTitle("Stick")
                    .setItems(new String[]{"Stick izquierdo", "Stick derecho"},
                            (d, which) -> pad.setSelectedCode(which))
                    .show();
        } else {
            Toast.makeText(this, "La cruceta siempre envía la cruz digital", Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------------------------------------------------------- estado / ciclo de vida

    private void refreshStatus() {
        status.setText(hid.statusText());
        status.setTextColor(hid.isConnected() ? 0xFF81C784 : 0xFFFFB74D);
    }

    @Override
    protected void onStart() {
        super.onStart();
        hid.addListener(listener);
        refreshStatus();
    }

    @Override
    protected void onStop() {
        hid.removeListener(listener);
        pad.releaseAll();
        super.onStop();
    }

    @Override
    public void onBackPressed() {
        if (editing) {
            setEditing(false);
        } else {
            super.onBackPressed();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideSystemUi();
        }
    }

    @SuppressWarnings("deprecation")
    private void hideSystemUi() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }
}
