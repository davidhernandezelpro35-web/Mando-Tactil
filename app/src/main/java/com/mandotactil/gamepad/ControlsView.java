package com.mandotactil.gamepad;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
    private final RectF rect = new RectF();
    /** PNG de los botones ya cargados (se decodifican una sola vez, no al dibujar cada fotograma). */
    private final Map<String, Bitmap> bitmaps = new HashMap<>();
    private final Set<String> brokenImages = new HashSet<>();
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

    /** Medio ancho: igual al radio en círculos; en rectángulos es mayor que el medio alto. */
    private float halfW(ControlElement e) {
        return e.isRect() ? radius(e) * ControlElement.RECT_ASPECT : radius(e);
    }

    private ControlElement hit(float x, float y, boolean onlyFree) {
        List<ControlElement> list = layout.elements;
        for (int i = list.size() - 1; i >= 0; i--) {
            ControlElement e = list.get(i);
            if (onlyFree && e.isActive()) {
                continue;
            }
            float dx = x - cx(e);
            float dy = y - cy(e);
            if (e.isRect()) {
                if (Math.abs(dx) <= halfW(e) * 1.1f && Math.abs(dy) <= radius(e) * 1.1f) {
                    return e;
                }
                continue;
            }
            float reach = radius(e) * (e.type == ControlElement.STICK ? 1.2f : 1.1f);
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

    /** Crea un botón ya configurado (el asistente de la actividad llama aquí al terminar). */
    public ControlElement addButton(int code, int shape, String text, String image) {
        ControlElement e = new ControlElement(ControlElement.BUTTON, 0.5f, 0.5f, 0.14f, code);
        e.shape = shape;
        e.text = text;
        e.image = image;
        layout.elements.add(e);
        selected = e;
        changed();
        return e;
    }

    public void setSelectedShape(int shape) {
        if (selected != null && selected.type == ControlElement.BUTTON) {
            selected.shape = shape;
            changed();
        }
    }

    /** Texto propio del botón seleccionado; null o vacío = vuelve al nombre del botón. */
    public void setSelectedText(String text) {
        if (selected != null && selected.type == ControlElement.BUTTON) {
            selected.text = text == null || text.trim().isEmpty() ? null : text.trim();
            changed();
        }
    }

    /** PNG propio del botón seleccionado (ya guardado con LayoutStore); null = quitarlo. */
    public void setSelectedImage(String image) {
        if (selected == null || selected.type != ControlElement.BUTTON) {
            LayoutStore.deleteImage(getContext(), image); // sin botón al que asignarla: no dejar el archivo huérfano
            return;
        }
        if (selected.image != null && !selected.image.equals(image)) {
            dropImage(selected.image);
        }
        selected.image = image;
        changed();
    }

    private void dropImage(String name) {
        Bitmap b = bitmaps.remove(name);
        if (b != null) {
            b.recycle();
        }
        brokenImages.remove(name);
        LayoutStore.deleteImage(getContext(), name);
    }

    public void deleteSelected() {
        if (selected != null) {
            if (selected.image != null) {
                dropImage(selected.image);
            }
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
        for (ControlElement el : layout.elements) {
            if (el.image != null) {
                dropImage(el.image);
            }
        }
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
                if (selected.isRect()) {
                    float m = radius(selected) * 0.18f;
                    rect.set(cx(selected) - halfW(selected) - m, cy(selected) - radius(selected) - m,
                            cx(selected) + halfW(selected) + m, cy(selected) + radius(selected) + m);
                    float cr = radius(selected) * 2f * ControlElement.RECT_CORNER + m;
                    c.drawRoundRect(rect, cr, cr, stroke);
                } else {
                    c.drawCircle(cx(selected), cy(selected), radius(selected) * 1.18f, stroke);
                }
                stroke.setPathEffect(null);
            }
            hint.setAlpha(220);
            c.drawText("Modo edición: arrastra un control para moverlo", getWidth() / 2f,
                    getHeight() * 0.30f, hint);
        }
    }

    /** PNG del botón, cargado la primera vez que se necesita; null si no existe o está dañado. */
    private Bitmap imageOf(ControlElement e) {
        if (e.image == null || brokenImages.contains(e.image)) {
            return null;
        }
        Bitmap b = bitmaps.get(e.image);
        if (b == null) {
            File f = LayoutStore.imageFile(getContext(), e.image);
            b = f.isFile() ? BitmapFactory.decodeFile(f.getAbsolutePath()) : null;
            if (b == null) {
                brokenImages.add(e.image);
                return null;
            }
            bitmaps.put(e.image, b);
        }
        return b;
    }

    private void drawButton(Canvas c, ControlElement e, int a) {
        float x = cx(e);
        float y = cy(e);
        float r = radius(e);
        boolean on = e.isActive();
        float k = on ? 0.94f : 1f; // al pulsar, el botón se encoge un poco
        float hw = halfW(e) * k;
        float hh = r * k;
        float corner = r * 2f * ControlElement.RECT_CORNER;

        fill.setStyle(Paint.Style.FILL);
        fill.setColor(colorFor(e.code));
        fill.setAlpha(on ? 255 : (int) (a * 0.6f));
        stroke.setColor(Color.WHITE);
        stroke.setAlpha(a);
        if (e.isRect()) {
            rect.set(x - hw, y - hh, x + hw, y + hh);
            c.drawRoundRect(rect, corner, corner, fill);
            rect.set(x - halfW(e), y - r, x + halfW(e), y + r);
            c.drawRoundRect(rect, corner, corner, stroke);
        } else {
            c.drawCircle(x, y, hh, fill);
            c.drawCircle(x, y, r, stroke);
        }

        // PNG propio: se ajusta dentro del botón sin deformarse
        Bitmap img = imageOf(e);
        if (img != null) {
            float boxW = e.isRect() ? hw * 2f * 0.84f : hh * 2f * 0.72f;
            float boxH = e.isRect() ? hh * 2f * 0.84f : hh * 2f * 0.72f;
            float sc = Math.min(boxW / img.getWidth(), boxH / img.getHeight());
            float w = img.getWidth() * sc;
            float h = img.getHeight() * sc;
            rect.set(x - w / 2f, y - h / 2f, x + w / 2f, y + h / 2f);
            // los pixel-art pequeños se ven nítidos; el resto, suavizado
            fill.setFilterBitmap(Math.max(img.getWidth(), img.getHeight()) > 64);
            fill.setAlpha(on ? 255 : Math.max(a, 200));
            c.drawBitmap(img, null, rect, fill);
            fill.setFilterBitmap(false);
        }

        String label = e.label();
        if (!label.isEmpty()) {
            float maxW = (e.isRect() ? hw : hh) * 2f * 0.86f;
            float ts = Math.min(hh * (e.isRect() ? 1.0f : 0.9f), maxW / (label.length() * 0.62f));
            text.setTextSize(ts);
            text.setColor(Color.WHITE);
            text.setAlpha(Math.max(a, 170));
            // el texto no puede salirse del botón aunque tenga muchas letras
            while (ts > 8f && text.measureText(label) > maxW) {
                ts *= 0.92f;
                text.setTextSize(ts);
            }
            // con imagen, el texto va abajo con un contorno oscuro para que se lea
            float ty = img != null ? y + hh * 0.62f : y;
            if (img != null) {
                text.setStyle(Paint.Style.STROKE);
                text.setStrokeWidth(ts * 0.18f);
                text.setColor(0xFF000000);
                c.drawText(label, x, ty + ts * 0.35f, text);
                text.setStyle(Paint.Style.FILL);
                text.setColor(Color.WHITE);
            }
            c.drawText(label, x, ty + ts * 0.35f, text);
        }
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
