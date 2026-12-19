package com.mandotactil.gamepad;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.List;

/**
 * Vista que dibuja los controles táctiles y los convierte en un {@link GamepadState}.
 *
 * Modo juego:   cada dedo "adopta" el control que tocó primero y lo mantiene hasta soltarlo,
 *               así que se pueden usar varios controles a la vez (multitáctil).
 * Modo edición: arrastrar mueve el control; el resto de cambios (tamaño, asignación,
 *               añadir, borrar...) se hacen con los métodos públicos desde la barra de la actividad.
 */
public class ControlsView extends View {

    public interface StateListener {
        void onState(GamepadState state);
    }

    private static final int[] ALPHAS = {30, 50, 70, 90};

    /** Recorrido del stick (fracción del radio) y zona muerta (fracción del recorrido). */
    private static final float STICK_TRAVEL = 0.7f;
    private static final float STICK_DEADZONE = 0.08f;
    /** Zona muerta central de la cruceta (fracción del radio). */
    private static final float DPAD_DEADZONE = 0.22f;
    /**
     * Histéresis de la cruceta: para cambiar de eje (p. ej. de izquierda a arriba) el dedo debe
     * alejarse un 25 % más en el eje nuevo. Evita que parpadee entre dos direcciones cerca de la diagonal.
     */
    private static final float DPAD_STICKY = 1.25f;

    private LayoutStore.Layout layout;
    private StateListener stateListener;
    private boolean editMode;
    private ControlElement selected;
    private boolean dragging;
    private float dragDx;
    private float dragDy;

    /** Se reutiliza en cada toque para no generar basura mientras se juega. */
    private final GamepadState state = new GamepadState();

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final DashPathEffect selectionDash;

    public ControlsView(Context context) {
        super(context);
        float dp = context.getResources().getDisplayMetrics().density;
        layout = LayoutStore.load(context);

        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(2.5f * dp);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        hint.setTextAlign(Paint.Align.CENTER);
        hint.setColor(Color.WHITE);
        hint.setTextSize(14 * dp);
        selectionDash = new DashPathEffect(new float[]{12 * dp, 8 * dp}, 0);
        setHapticFeedbackEnabled(true);
    }

    public void setStateListener(StateListener l) {
        stateListener = l;
    }

    // ---------------------------------------------------------------- geometría

    private float cx(ControlElement e) {
        return e.x * getWidth();
    }

    private float cy(ControlElement e) {
        return e.y * getHeight();
    }

    private float radius(ControlElement e) {
        return e.size * Math.min(getWidth(), getHeight()) / 2f;
    }

    private ControlElement hit(float x, float y, boolean onlyFree) {
        List<ControlElement> list = layout.elements;
        for (int i = list.size() - 1; i >= 0; i--) {
            ControlElement e = list.get(i);
            if (onlyFree && e.isActive()) {
                continue;
            }
            float reach = radius(e) * (e.type == ControlElement.STICK ? 1.2f : 1.1f);
            float dx = x - cx(e);
            float dy = y - cy(e);
            if (dx * dx + dy * dy <= reach * reach) {
                return e;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- lectura de los controles

    /** Recalcula la salida (stick o cruceta) de un control a partir de la posición de su dedo. */
    private void track(ControlElement e) {
        if (e.type == ControlElement.STICK) {
            trackStick(e);
        } else if (e.type == ControlElement.DPAD) {
            trackDpad(e);
        }
    }

    private void trackStick(ControlElement e) {
        float travel = radius(e) * STICK_TRAVEL;
        float dx = (e.px - cx(e)) / travel;
        float dy = (e.py - cy(e)) / travel;
        float len = (float) Math.hypot(dx, dy);
        if (len < STICK_DEADZONE) {
            e.vx = 0f;
            e.vy = 0f;
            return;
        }
        if (len > 1f) {
            dx /= len;
            dy /= len;
        }
        e.vx = dx;
        e.vy = dy;
    }

    /**
     * La cruceta solo admite UNA dirección (arriba, abajo, izquierda o derecha): gana el eje
     * en el que el dedo está más lejos del centro, con histéresis para no oscilar en la diagonal.
     */
    private void trackDpad(ControlElement e) {
        float dx = e.px - cx(e);
        float dy = e.py - cy(e);
        float dead = radius(e) * DPAD_DEADZONE;
        if (dx * dx + dy * dy < dead * dead) {
            e.hat = 0;
            return;
        }
        float ax = Math.abs(dx);
        float ay = Math.abs(dy);
        boolean horizontal;
        if (e.hat == 0) {
            horizontal = ax > ay;
        } else if (e.hat == GamepadState.HAT_E || e.hat == GamepadState.HAT_W) {
            horizontal = ay <= ax * DPAD_STICKY;
        } else {
            horizontal = ax > ay * DPAD_STICKY;
        }
        if (horizontal) {
            e.hat = dx > 0 ? GamepadState.HAT_E : GamepadState.HAT_W;
        } else {
            e.hat = dy > 0 ? GamepadState.HAT_S : GamepadState.HAT_N;
        }
    }

    private void pushState() {
        state.clear();
        List<ControlElement> list = layout.elements;
        for (int i = 0, n = list.size(); i < n; i++) {
            ControlElement e = list.get(i);
            if (!e.isActive()) {
                continue;
            }
            switch (e.type) {
                case ControlElement.BUTTON:
                    state.press(e.code);
                    break;
                case ControlElement.STICK: {
                    int ax = Math.round(e.vx * 127f);
                    int ay = Math.round(e.vy * 127f);
                    if (e.code == 0) {
                        state.lx = ax;
                        state.ly = ay;
                    } else {
                        state.rx = ax;
                        state.ry = ay;
                    }
                    break;
                }
                case ControlElement.DPAD:
                    if (e.hat != 0) {
                        state.hat = e.hat;
                    }
                    break;
                default:
                    break;
            }
        }
        if (stateListener != null) {
            stateListener.onState(state);
        }
    }

    private void releaseElements() {
        List<ControlElement> list = layout.elements;
        for (int i = 0, n = list.size(); i < n; i++) {
            list.get(i).release();
        }
    }

    /** Suelta todos los controles (evita botones "pegados" al pausar o cambiar de modo). */
    public void releaseAll() {
        releaseElements();
        pushState();
        invalidate();
    }

    // ---------------------------------------------------------------- edición (API pública)

    public void setEditMode(boolean on) {
        releaseAll();
        editMode = on;
        selected = null;
        dragging = false;
        invalidate();
    }

    public ControlElement getSelected() {
        return selected;
    }

    private void changed() {
        LayoutStore.save(getContext(), layout);
        invalidate();
    }

    public ControlElement addElement(int type, int code) {
        float size = type == ControlElement.BUTTON ? 0.14f
                : type == ControlElement.DPAD ? 0.30f : 0.34f;
        ControlElement e = new ControlElement(type, 0.5f, 0.5f, size, code);
        layout.elements.add(e);
        selected = e;
        changed();
        return e;
    }

    public void deleteSelected() {
        if (selected != null) {
            layout.elements.remove(selected);
            selected = null;
            changed();
        }
    }

    public void resizeSelected(float factor) {
        if (selected != null) {
            selected.size = ControlElement.clamp(selected.size * factor,
                    ControlElement.MIN_SIZE, ControlElement.MAX_SIZE);
            changed();
        }
    }

    public void setSelectedCode(int code) {
        if (selected != null) {
            selected.code = code;
            changed();
        }
    }

    public void resetDefaults() {
        releaseAll();
        layout = LayoutStore.defaults();
        selected = null;
        changed();
    }

    /** Cambia la opacidad de los controles al siguiente valor y devuelve el porcentaje. */
    public int cycleAlpha() {
        int next = ALPHAS[0];
        for (int alpha : ALPHAS) {
            if (layout.alpha < alpha) {
                next = alpha;
                break;
            }
        }
        layout.alpha = next;
        changed();
        return next;
    }

    // ---------------------------------------------------------------- toques

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        return editMode ? editTouch(e) : playTouch(e);
    }

    private boolean playTouch(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                int idx = e.getActionIndex();
                ControlElement el = hit(e.getX(idx), e.getY(idx), true);
                if (el != null) {
                    el.press(e.getPointerId(idx), e.getX(idx), e.getY(idx));
                    track(el);
                    if (el.type == ControlElement.BUTTON) {
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    }
                }
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                List<ControlElement> list = layout.elements;
                for (int i = 0, n = list.size(); i < n; i++) {
                    ControlElement el = list.get(i);
                    if (!el.isActive()) {
                        continue;
                    }
                    int idx = e.findPointerIndex(el.pointerId());
                    if (idx >= 0) {
                        el.px = e.getX(idx);
                        el.py = e.getY(idx);
                        track(el);
                    }
                }
                break;
            }
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP: {
                int id = e.getPointerId(e.getActionIndex());
                List<ControlElement> list = layout.elements;
                for (int i = 0, n = list.size(); i < n; i++) {
                    if (list.get(i).isHeldBy(id)) {
                        list.get(i).release();
                    }
                }
                break;
            }
            case MotionEvent.ACTION_CANCEL:
                releaseElements();
                break;
            default:
                break;
        }
        pushState();
        invalidate();
        return true;
    }

    private boolean editTouch(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                selected = hit(e.getX(), e.getY(), false);
                dragging = selected != null;
                if (selected != null) {
                    dragDx = cx(selected) - e.getX();
                    dragDy = cy(selected) - e.getY();
                }
                invalidate();
                break;
            case MotionEvent.ACTION_MOVE:
                if (dragging && selected != null && getWidth() > 0 && getHeight() > 0) {
                    selected.x = ControlElement.clamp((e.getX() + dragDx) / getWidth(),
                            ControlElement.MIN_POS, ControlElement.MAX_POS);
                    selected.y = ControlElement.clamp((e.getY() + dragDy) / getHeight(),
                            ControlElement.MIN_POS, ControlElement.MAX_POS);
                    invalidate();
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    LayoutStore.save(getContext(), layout);
                }
                dragging = false;
                break;
            default:
                break;
        }
        return true;
    }

    // ---------------------------------------------------------------- dibujo

    private static int colorFor(int code) {
        switch (code) {
            case 0:
                return 0xFF4CAF50; // A verde
            case 1:
                return 0xFFE53935; // B rojo
            case 2:
                return 0xFF1E88E5; // X azul
            case 3:
                return 0xFFFDD835; // Y amarillo
            default:
                return 0xFF9E9E9E;
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int a = layout.alpha * 255 / 100;
        List<ControlElement> list = layout.elements;
        for (int i = 0, n = list.size(); i < n; i++) {
            ControlElement e = list.get(i);
            switch (e.type) {
                case ControlElement.BUTTON:
                    drawButton(c, e, a);
                    break;
                case ControlElement.STICK:
                    drawStick(c, e, a);
                    break;
                case ControlElement.DPAD:
                    drawDpad(c, e, a);
                    break;
                default:
                    break;
            }
        }
        if (editMode) {
            if (selected != null) {
                stroke.setColor(0xFFFFEB3B);
                stroke.setAlpha(255);
                stroke.setPathEffect(selectionDash);
                c.drawCircle(cx(selected), cy(selected), radius(selected) * 1.18f, stroke);
                stroke.setPathEffect(null);
            }
            hint.setAlpha(220);
            c.drawText("Modo edición: arrastra un control para moverlo", getWidth() / 2f,
                    getHeight() * 0.30f, hint);
        }
    }

    private void drawButton(Canvas c, ControlElement e, int a) {
        float x = cx(e);
        float y = cy(e);
        float r = radius(e);
        boolean on = e.isActive();

        fill.setStyle(Paint.Style.FILL);
        fill.setColor(colorFor(e.code));
        fill.setAlpha(on ? 255 : (int) (a * 0.6f));
        c.drawCircle(x, y, on ? r * 0.94f : r, fill);

        stroke.setColor(Color.WHITE);
        stroke.setAlpha(a);
        c.drawCircle(x, y, r, stroke);

        String label = e.label();
        float ts = Math.min(r * 0.9f, r * 2.2f / label.length());
        text.setTextSize(ts);
        text.setColor(Color.WHITE);
        text.setAlpha(Math.max(a, 170));
        c.drawText(label, x, y + ts * 0.35f, text);
    }

    private void drawStick(Canvas c, ControlElement e, int a) {
        float x = cx(e);
        float y = cy(e);
        float r = radius(e);

        fill.setStyle(Paint.Style.FILL);
        fill.setColor(Color.WHITE);
        fill.setAlpha(a / 4);
        c.drawCircle(x, y, r, fill);
        stroke.setColor(Color.WHITE);
        stroke.setAlpha(a);
        c.drawCircle(x, y, r, stroke);

        float kx = x + e.vx * r * STICK_TRAVEL;
        float ky = y + e.vy * r * STICK_TRAVEL;
        fill.setColor(0xFF455A64);
        fill.setAlpha(e.isActive() ? 255 : (int) (a * 0.9f));
        c.drawCircle(kx, ky, r * 0.38f, fill);
        stroke.setAlpha(a);
        c.drawCircle(kx, ky, r * 0.38f, stroke);

        float ts = r * 0.3f;
        text.setTextSize(ts);
        text.setColor(Color.WHITE);
        text.setAlpha(Math.max(a, 170));
        c.drawText(e.label(), kx, ky + ts * 0.35f, text);
    }

    private void drawDpad(Canvas c, ControlElement e, int a) {
        float x = cx(e);
        float y = cy(e);
        float r = radius(e);
        float h = r * 0.31f; // medio ancho de cada brazo

        // Cruz completa
        path.reset();
        path.moveTo(x - h, y - r);
        path.lineTo(x + h, y - r);
        path.lineTo(x + h, y - h);
        path.lineTo(x + r, y - h);
        path.lineTo(x + r, y + h);
        path.lineTo(x + h, y + h);
        path.lineTo(x + h, y + r);
        path.lineTo(x - h, y + r);
        path.lineTo(x - h, y + h);
        path.lineTo(x - r, y + h);
        path.lineTo(x - r, y - h);
        path.lineTo(x - h, y - h);
        path.close();

        fill.setStyle(Paint.Style.FILL);
        fill.setColor(Color.WHITE);
        fill.setAlpha(a / 3);
        c.drawPath(path, fill);
        stroke.setColor(Color.WHITE);
        stroke.setAlpha(a);
        c.drawPath(path, stroke);

        // Brazo pulsado (solo puede haber uno)
        if (e.hat != 0) {
            fill.setAlpha(230);
            switch (e.hat) {
                case GamepadState.HAT_N:
                    c.drawRect(x - h, y - r, x + h, y - h, fill);
                    break;
                case GamepadState.HAT_S:
                    c.drawRect(x - h, y + h, x + h, y + r, fill);
                    break;
                case GamepadState.HAT_W:
                    c.drawRect(x - r, y - h, x - h, y + h, fill);
                    break;
                case GamepadState.HAT_E:
                    c.drawRect(x + h, y - h, x + r, y + h, fill);
                    break;
                default:
                    break;
            }
        }

        // Flechas (oscuras sobre el brazo pulsado, claras en los demás)
        float mid = (r + h) / 2f;
        float s = h * 0.45f;
        drawArrow(c, x, y - mid, 0, -1, s, e.hat == GamepadState.HAT_N, a);
        drawArrow(c, x, y + mid, 0, 1, s, e.hat == GamepadState.HAT_S, a);
        drawArrow(c, x - mid, y, -1, 0, s, e.hat == GamepadState.HAT_W, a);
        drawArrow(c, x + mid, y, 1, 0, s, e.hat == GamepadState.HAT_E, a);
    }

    /** Triángulo centrado en (ax, ay) que apunta hacia (dirX, dirY). */
    private void drawArrow(Canvas c, float ax, float ay, float dirX, float dirY, float s,
                           boolean pressed, int a) {
        float bx = ax - dirX * s * 0.6f;
        float by = ay - dirY * s * 0.6f;
        path.reset();
        path.moveTo(ax + dirX * s, ay + dirY * s);
        path.lineTo(bx - dirY * s, by + dirX * s);
        path.lineTo(bx + dirY * s, by - dirX * s);
        path.close();
        fill.setColor(pressed ? 0xFF263238 : Color.WHITE);
        fill.setAlpha(pressed ? 255 : Math.max(a, 140));
        c.drawPath(path, fill);
    }
}
