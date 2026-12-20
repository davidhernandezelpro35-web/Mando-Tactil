package com.mandotactil.gamepad;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Guarda y carga la disposición de controles (JSON en SharedPreferences). */
final class LayoutStore {

    private static final String PREFS = "mando_tactil";
    private static final String KEY = "layout";

    static final class Layout {
        final List<ControlElement> elements = new ArrayList<>();
        /** Opacidad de los controles, en porcentaje. */
        int alpha = 70;
    }

    /** Lado máximo (px) con el que se guardan los PNG de los botones. */
    private static final int MAX_IMAGE_PX = 256;

    private LayoutStore() {
    }

    // ---------------------------------------------------------------- imágenes de botones

    static File imageFile(Context ctx, String name) {
        return new File(new File(ctx.getFilesDir(), "btn_images"), name);
    }

    /**
     * Copia la imagen elegida por el usuario a la carpeta privada de la app (reducida si es
     * muy grande, y conservando la transparencia). Devuelve el nombre del archivo o null si falla.
     */
    static String saveImage(Context ctx, Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
                if (in == null) {
                    return null;
                }
                BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }
            int sample = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_IMAGE_PX) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bmp;
            try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
                if (in == null) {
                    return null;
                }
                bmp = BitmapFactory.decodeStream(in, null, opts);
            }
            if (bmp == null) {
                return null;
            }
            int big = Math.max(bmp.getWidth(), bmp.getHeight());
            if (big > MAX_IMAGE_PX) {
                float k = MAX_IMAGE_PX / (float) big;
                bmp = Bitmap.createScaledBitmap(bmp, Math.max(1, Math.round(bmp.getWidth() * k)),
                        Math.max(1, Math.round(bmp.getHeight() * k)), true);
            }
            String name = "img_" + System.currentTimeMillis() + ".png";
            File f = imageFile(ctx, name);
            File dir = f.getParentFile();
            if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
                return null;
            }
            try (FileOutputStream out = new FileOutputStream(f)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            return name;
        } catch (IOException | RuntimeException | OutOfMemoryError ex) {
            return null;
        }
    }

    static void deleteImage(Context ctx, String name) {
        if (name != null) {
            //noinspection ResultOfMethodCallIgnored
            imageFile(ctx, name).delete();
        }
    }

    static Layout load(Context ctx) {
        String raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null);
        if (raw != null) {
            try {
                JSONObject root = new JSONObject(raw);
                Layout layout = new Layout();
                layout.alpha = Math.max(10, Math.min(100, root.optInt("alpha", 70)));
                JSONArray arr = root.getJSONArray("elements");
                for (int i = 0; i < arr.length(); i++) {
                    layout.elements.add(ControlElement.fromJson(arr.getJSONObject(i)));
                }
                return layout;
            } catch (JSONException ignored) {
                // JSON dañado: se vuelve a la disposición por defecto
            }
        }
        return defaults();
    }

    static void save(Context ctx, Layout layout) {
        try {
            JSONArray arr = new JSONArray();
            for (ControlElement e : layout.elements) {
                arr.put(e.toJson());
            }
            JSONObject root = new JSONObject();
            root.put("alpha", layout.alpha);
            root.put("elements", arr);
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit().putString(KEY, root.toString()).apply();
        } catch (JSONException ignored) {
            // no debería ocurrir con datos numéricos
        }
    }

    /** Disposición tipo mando de consola, pensada para pantalla apaisada. */
    static Layout defaults() {
        Layout l = new Layout();
        List<ControlElement> e = l.elements;

        e.add(new ControlElement(ControlElement.STICK, 0.14f, 0.46f, 0.36f, 0));
        e.add(new ControlElement(ControlElement.DPAD, 0.32f, 0.76f, 0.30f, 0));
        e.add(new ControlElement(ControlElement.STICK, 0.66f, 0.74f, 0.36f, 1));

        // Botones de cara: A=0, B=1, X=2, Y=3
        e.add(button(0.860f, 0.670f, 0.17f, 0)); // A
        e.add(button(0.955f, 0.460f, 0.17f, 1)); // B
        e.add(button(0.765f, 0.460f, 0.17f, 2)); // X
        e.add(button(0.860f, 0.250f, 0.17f, 3)); // Y

        // Hombros y gatillos: LB=4, RB=5, LT=6, RT=7
        e.add(button(0.06f, 0.09f, 0.13f, 6));
        e.add(button(0.17f, 0.09f, 0.13f, 4));
        e.add(button(0.83f, 0.09f, 0.13f, 5));
        e.add(button(0.94f, 0.09f, 0.13f, 7));

        // SELECT=10, START=11, HOME=12
        e.add(button(0.42f, 0.14f, 0.11f, 10));
        e.add(button(0.50f, 0.14f, 0.11f, 12));
        e.add(button(0.58f, 0.14f, 0.11f, 11));
        return l;
    }

    private static ControlElement button(float x, float y, float size, int code) {
        return new ControlElement(ControlElement.BUTTON, x, y, size, code);
    }
}
