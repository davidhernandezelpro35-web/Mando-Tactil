package com.mandotactil.gamepad;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.widget.Button;

/** Paleta y piezas de interfaz compartidas por las dos pantallas (sin XML ni librerías). */
final class Ui {

    static final int BG = 0xFF121212;
    static final int CARD = 0xFF1E1E1E;
    static final int FIELD = 0xFF2C2C2C;
    static final int ACCENT = 0xFF4DA6FF;
    static final int ON_ACCENT = 0xFF08213B;
    static final int TEXT = 0xFFFFFFFF;
    static final int TEXT_DIM = 0xFFB0B0B0;
    static final int OK = 0xFF81C784;
    static final int WARN = 0xFFFFB74D;
    static final int IDLE = 0xFF757575;

    static final int PRIMARY = 0;
    static final int SECONDARY = 1;
    static final int FLAT = 2;

    private Ui() {
    }

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable shape(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    static GradientDrawable oval(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    /** Botón grande de la pantalla principal. */
    static Button button(Context c, String label, int style, View.OnClickListener l) {
        return styled(c, label, style, 15, 48, 16, 12, l);
    }

    /** Botón compacto para la barra de edición. */
    static Button chip(Context c, String label, int style, View.OnClickListener l) {
        return styled(c, label, style, 12, 36, 12, 18, l);
    }

    private static Button styled(Context c, String label, int style, float textSp, int minHeightDp,
                                 int padHDp, int radiusDp, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(textSp);
        b.setStateListAnimator(null); // sin sombra: diseño plano
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(c, minHeightDp));
        b.setMinimumHeight(dp(c, minHeightDp));
        b.setPadding(dp(c, padHDp), 0, dp(c, padHDp), 0);
        b.setTypeface(Typeface.DEFAULT, style == PRIMARY ? Typeface.BOLD : Typeface.NORMAL);
        b.setTextColor(style == PRIMARY ? ON_ACCENT : style == FLAT ? ACCENT : TEXT);

        int bg = style == PRIMARY ? ACCENT : style == SECONDARY ? FIELD : Color.TRANSPARENT;
        float radius = dp(c, radiusDp);
        Drawable mask = shape(Color.WHITE, radius);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), shape(bg, radius), mask));
        b.setOnClickListener(l);
        return b;
    }
}
