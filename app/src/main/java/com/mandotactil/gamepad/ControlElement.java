package com.mandotactil.gamepad;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Un control táctil del mando. Posición y tamaño se guardan relativos a la pantalla
 * para que el diseño se adapte a cualquier resolución:
 *   x, y  = centro, como fracción del ancho / alto (0..1)
 *   size  = diámetro, como fracción del lado más corto de la pantalla
 */
final class ControlElement {

    static final int BUTTON = 0;
    static final int DPAD = 1;
    static final int STICK = 2;

    /** Formas del BUTTON: círculo o rectángulo de esquinas redondeadas. */
    static final int SHAPE_CIRCLE = 0;
    static final int SHAPE_RECT = 1;
    /** Ancho del rectángulo = alto * RECT_ASPECT. */
    static final float RECT_ASPECT = 1.8f;
    /** Esquinas del rectángulo: fracción de su alto. */
    static final float RECT_CORNER = 0.32f;
    static final int MAX_TEXT = 12;

    static final float MIN_SIZE = 0.06f;
    static final float MAX_SIZE = 0.7f;
    static final float MIN_POS = 0.02f;
    static final float MAX_POS = 0.98f;

    private static final int NO_POINTER = -1;

    int type;
    float x;
    float y;
    float size;
    /** BUTTON: índice en GamepadState.NAMES. STICK: 0 = izquierdo, 1 = derecho. */
    int code;
    /** BUTTON: SHAPE_CIRCLE o SHAPE_RECT. En un rectángulo, size es el alto. */
    int shape = SHAPE_CIRCLE;
    /** BUTTON: texto propio (null = usa el nombre del botón). */
    String text;
    /** BUTTON: nombre del PNG propio guardado por LayoutStore (null = sin imagen). */
    String image;

    // Estado temporal de toque (no se guarda)
    private int pointerId = NO_POINTER;
    /** Posición del dedo que sujeta el control. */
    float px;
    float py;
    /** STICK: desplazamiento normalizado (-1..1), ya con zona muerta. */
    float vx;
    float vy;
    /** DPAD: dirección activa (GamepadState.HAT_*), 0 = ninguna. Nunca hay dos a la vez. */
    int hat;

    ControlElement(int type, float x, float y, float size, int code) {
        this.type = type;
        this.x = x;
        this.y = y;
        this.size = size;
        this.code = code;
    }

    static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    boolean isActive() {
        return pointerId != NO_POINTER;
    }

    boolean isHeldBy(int id) {
        return pointerId == id;
    }

    void press(int id, float x, float y) {
        pointerId = id;
        px = x;
        py = y;
        vx = 0f;
        vy = 0f;
        hat = 0;
    }

    void release() {
        pointerId = NO_POINTER;
        vx = 0f;
        vy = 0f;
        hat = 0;
    }

    int pointerId() {
        return pointerId;
    }

    boolean isRect() {
        return type == BUTTON && shape == SHAPE_RECT;
    }

    /** Texto que se dibuja en el botón; "" si solo lleva imagen. */
    String label() {
        if (type == BUTTON) {
            if (text != null) {
                return text;
            }
            return image != null ? "" : GamepadState.NAMES[code];
        }
        if (type == STICK) {
            return code == 0 ? "L" : "R";
        }
        return "";
    }

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("type", type);
        o.put("x", x);
        o.put("y", y);
        o.put("size", size);
        o.put("code", code);
        if (type == BUTTON) {
            o.put("shape", shape);
            if (text != null) {
                o.put("text", text);
            }
            if (image != null) {
                o.put("image", image);
            }
        }
        return o;
    }

    static ControlElement fromJson(JSONObject o) throws JSONException {
        int type = o.getInt("type");
        if (type < BUTTON || type > STICK) {
            throw new JSONException("tipo inválido");
        }
        int code = o.optInt("code", 0);
        if (type == BUTTON && (code < 0 || code >= GamepadState.NAMES.length)) {
            code = 0;
        }
        if (type == STICK && code != 1) {
            code = 0;
        }
        float x = clamp((float) o.getDouble("x"), MIN_POS, MAX_POS);
        float y = clamp((float) o.getDouble("y"), MIN_POS, MAX_POS);
        float size = clamp((float) o.getDouble("size"), MIN_SIZE, MAX_SIZE);
        ControlElement e = new ControlElement(type, x, y, size, code);
        if (type == BUTTON) {
            e.shape = o.optInt("shape", SHAPE_CIRCLE) == SHAPE_RECT ? SHAPE_RECT : SHAPE_CIRCLE;
            String t = o.optString("text", "");
            e.text = t.isEmpty() ? null : t;
            String img = o.optString("image", "");
            // solo nombres simples: nunca rutas
            e.image = img.matches("[A-Za-z0-9_]+\\.png") ? img : null;
        }
        return e;
    }
}
