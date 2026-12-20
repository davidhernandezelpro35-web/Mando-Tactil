package com.mandotactil.gamepad;

/**
 * Estado completo del mando en un instante. Se convierte en el informe HID de 9 bytes
 * que describe {@link HidGamepad}.
 *
 * Disposición del informe (sin contar el Report ID):
 *   [0..1] 16 botones (bit = usage - 1)
 *   [2]    hat / cruceta (0 = centro, 1 = N, 3 = E, 5 = S, 7 = O; la cruceta solo usa estas 4)
 *   [3]    stick izquierdo X (-127..127)
 *   [4]    stick izquierdo Y (-127..127, abajo = positivo)
 *   [5]    stick derecho X
 *   [6]    stick derecho Y
 *   [7]    gatillo izquierdo (0..255)
 *   [8]    gatillo derecho (0..255)
 */
final class GamepadState {

    static final int REPORT_ID = 1;
    static final int REPORT_SIZE = 9;

    static final int HAT_N = 1;
    static final int HAT_E = 3;
    static final int HAT_S = 5;
    static final int HAT_W = 7;

    /** Nombres de los botones asignables. El índice es el "código" que usa ControlElement. */
    static final String[] NAMES = {
            "A", "B", "X", "Y", "LB", "RB", "LT", "RT", "L3", "R3", "SELECT", "START", "HOME"
    };

    private static final int LT = 6;
    private static final int RT = 7;

    /**
     * Bit del campo de botones de cada botón. Sigue la numeración de un mando Xbox por
     * Bluetooth, que Android y Windows reconocen sin configuración (A, B, X, Y, LB, RB...).
     * -1 = gatillo analógico (no usa bit).
     */
    private static final int[] BITS = {
            0, 1, 3, 4, 6, 7, -1, -1, 13, 14, 10, 11, 12
    };

    int buttons;
    int hat;
    int lx, ly, rx, ry;
    int lt, rt;

    /** Deja el estado en reposo para poder reutilizar el mismo objeto. */
    void clear() {
        buttons = 0;
        hat = 0;
        lx = ly = rx = ry = 0;
        lt = rt = 0;
    }

    void press(int code) {
        if (code == LT) {
            lt = 255;
        } else if (code == RT) {
            rt = 255;
        } else if (code >= 0 && code < BITS.length) {
            buttons |= 1 << BITS[code];
        }
    }

    /** Escribe el informe HID en {@code out} (de {@link #REPORT_SIZE} bytes) sin crear objetos. */
    void toReport(byte[] out) {
        out[0] = (byte) buttons;
        out[1] = (byte) (buttons >> 8);
        out[2] = (byte) (hat & 0x0F);
        out[3] = (byte) lx;
        out[4] = (byte) ly;
        out[5] = (byte) rx;
        out[6] = (byte) ry;
        out[7] = (byte) lt;
        out[8] = (byte) rt;
    }
}
