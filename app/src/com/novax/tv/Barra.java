package com.novax.tv;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * La barra lateral (rueda del control), dibujada con vistas nativas en una capa sobre la app abierta.
 * No abre ninguna pantalla: aparece al instante, la app de atrás sigue andando y los botones los entrega el
 * servicio (BotonesService). Estilo consola: botones redondeados y una manito que señala la opción.
 */
public class Barra {

    static final int AZUL = 0xFF33B5F0;

    final BotonesService s;
    final Handler ui = new Handler(Looper.getMainLooper());

    FrameLayout raiz;                     // null = cerrada
    LinearLayout lista;
    TextView hora;
    View mano;
    String vista = "menu";
    boolean directo, oscuro, okAbajo;
    boolean eligiendo;                    // lista de entradas para escoger cuál es "la tele"
    int sel = 0, atrasAbajo = 0;
    final List<Fila> filas = new ArrayList<Fila>();

    static class Fila {
        String id, entrada;
        LinearLayout v;
        TextView nombre, valor;
        View lleno;
    }

    Barra(BotonesService servicio) { s = servicio; }

    boolean visible() { return raiz != null; }

    static boolean oscuro(Context c) { return c.getSharedPreferences("novax", Context.MODE_PRIVATE).getBoolean("oscuro", false); }
    static void ponerOscuro(Context c, boolean si) { c.getSharedPreferences("novax", Context.MODE_PRIVATE).edit().putBoolean("oscuro", si).apply(); }

    int px(float v) { return Math.round(v * s.getResources().getDisplayMetrics().widthPixels / 1920f); }

    // ------------------------------------------------------------------ abrir y cerrar

    void alternar(String cual) { if (visible()) cerrar(); else abrir(cual); }

    void abrir(String cual) {
        long t0 = android.os.SystemClock.uptimeMillis();
        eligiendo = "tele".equals(cual);
        directo = eligiendo || "entradas".equals(cual);
        vista = directo ? "entradas" : "menu";
        sel = 0; okAbajo = false; atrasAbajo = 0;
        raiz = new FrameLayout(s);
        dibujar();
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(px(750), WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.END;
        lp.windowAnimations = 0;
        try { ((WindowManager) s.getSystemService(Context.WINDOW_SERVICE)).addView(raiz, lp); }
        catch (Exception e) { Log.w("NOVAXTV", "barra: " + e); raiz = null; return; }
        ui.postDelayed(refresco, 5000);
        Log.i("NOVAXTV", "barra abierta en " + (android.os.SystemClock.uptimeMillis() - t0) + " ms");
    }

    void cerrar() {
        ui.removeCallbacks(refresco);
        if (raiz == null) return;
        try { ((WindowManager) s.getSystemService(Context.WINDOW_SERVICE)).removeViewImmediate(raiz); } catch (Exception ignored) {}
        raiz = null;
        filas.clear();
        Log.i("NOVAXTV", "barra cerrada");
    }

    final Runnable refresco = new Runnable() {
        @Override public void run() { if (visible()) { actualizar(); ui.postDelayed(this, 5000); } }
    };

    // ------------------------------------------------------------------ dibujo

    int texto() { return oscuro ? 0xFFCFD4E0 : 0xFF5D6472; }

    TextView letra(float tam, int color) {
        TextView t = new TextView(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(tam));
        t.setTextColor(color);
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        return t;
    }

    GradientDrawable boton(boolean elegido) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                oscuro ? new int[]{0xFF333846, 0xFF222631} : new int[]{0xFFFFFFFF, 0xFFDDE0E7});
        g.setCornerRadius(px(35));
        g.setStroke(px(elegido ? 6 : 5), elegido ? AZUL : (oscuro ? 0xFF3B4050 : 0xFFB7BCC7));
        return g;
    }

    /** Crea toda la barra (al abrir, al cambiar de vista o de modo). */
    void dibujar() {
        oscuro = oscuro(s);
        raiz.removeAllViews();
        filas.clear();

        FrameLayout panel = new FrameLayout(s);
        panel.setBackgroundColor(oscuro ? 0xFF14161C : 0xFFEAECF1);
        raiz.addView(panel, new FrameLayout.LayoutParams(px(690), -1, Gravity.END));

        View borde = new View(s);
        borde.setBackgroundColor(AZUL);
        panel.addView(borde, new FrameLayout.LayoutParams(px(8), -1, Gravity.START));

        FrameLayout cab = new FrameLayout(s);
        cab.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                oscuro ? new int[]{0xFF333846, 0xFF222631} : new int[]{0xFFFFFFFF, 0xFFDDE0E7}));
        panel.addView(cab, new FrameLayout.LayoutParams(-1, px(134), Gravity.TOP));
        TextView titulo = letra(42, texto());
        titulo.setText(eligiendo ? "¿Cuál es tu tele?" : "entradas".equals(vista) ? "Entradas" : "cerrar".equals(vista) ? "Cerrar una app" : "Menú rápido");
        FrameLayout.LayoutParams lt = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL | Gravity.START);
        lt.leftMargin = px(54);
        cab.addView(titulo, lt);
        hora = letra(46, texto());
        FrameLayout.LayoutParams lh = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL | Gravity.END);
        lh.rightMargin = px(46);
        cab.addView(hora, lh);
        View raya = new View(s);
        raya.setBackgroundColor(AZUL);
        FrameLayout.LayoutParams lr = new FrameLayout.LayoutParams(-1, px(6), Gravity.TOP);
        lr.topMargin = px(134);
        panel.addView(raya, lr);

        lista = new LinearLayout(s);
        lista.setOrientation(LinearLayout.VERTICAL);
        lista.setClipChildren(false);
        FrameLayout.LayoutParams ll = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        ll.topMargin = px(164); ll.leftMargin = px(44); ll.rightMargin = px(36);
        panel.setClipChildren(false);
        panel.addView(lista, ll);

        if ("entradas".equals(vista)) {
            try {
                JSONArray a = new JSONArray(Tv.entradas(s));
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    Fila f = fila("entrada", o.optString("n"));
                    f.entrada = o.optString("id");
                    f.valor.setText(o.optBoolean("conectada") ? "Conectada ›" : "›");
                }
            } catch (Exception e) { Log.w("NOVAXTV", "entradas: " + e); }
            fila("volver", "Volver").valor.setText("‹");
        } else if ("cerrar".equals(vista)) {
            PackageManager pm = s.getPackageManager();
            for (String p : BotonesService.recientes) {
                try { fila("app", String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(p, 0)))).entrada = p; }
                catch (PackageManager.NameNotFoundException ignored) {}          // ya la desinstalaron
            }
            fila("apps", "Todas las apps");
            fila("volver", "Volver").valor.setText("‹");
        } else {
            fila("red", "Internet");
            fila("volumen", "Volumen");
            fila("entradas", "Entradas HDMI");
            fila("imagen", "Imagen");
            fila("sonido", "Sonido");
            fila("apagaren", "Temporizador");
            fila("modo", "Modo");
            fila("todos", "Todos los ajustes");
            fila("cerrar", "Cerrar una app");
            fila("inicio", "Ir al inicio");
            fila("apagar", "Apagar");
        }

        TextView pie = letra(22, texto());
        pie.setAlpha(.65f);
        pie.setText(eligiendo ? "El botón de la tele irá a la que elijas" : directo ? "ATRÁS para cerrar" : "Rueda o ATRÁS para cerrar");
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = px(14);
        panel.addView(pie, lp);

        mano = new Mano(s, px(80));
        raiz.addView(mano, new FrameLayout.LayoutParams(px(80), px(95), Gravity.TOP | Gravity.START));

        actualizar();
        marcar();
    }

    Fila fila(String id, String nombre) {
        Fila f = new Fila();
        f.id = id;
        f.v = new LinearLayout(s);
        f.v.setGravity(Gravity.CENTER_VERTICAL);
        f.v.setPadding(px(32), 0, px(32), 0);
        f.nombre = letra(31, texto());
        f.nombre.setText(nombre);
        f.nombre.setEllipsize(TextUtils.TruncateAt.END);
        f.v.addView(f.nombre, new LinearLayout.LayoutParams(0, -2, 1));
        if ("volumen".equals(id)) {
            FrameLayout pista = new FrameLayout(s);
            GradientDrawable fondo = new GradientDrawable();
            fondo.setColor(0x55788296); fondo.setCornerRadius(px(7));
            pista.setBackground(fondo);
            f.lleno = new View(s);
            GradientDrawable azul = new GradientDrawable();
            azul.setColor(AZUL); azul.setCornerRadius(px(7));
            f.lleno.setBackground(azul);
            pista.addView(f.lleno, new FrameLayout.LayoutParams(0, -1));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(px(170), px(14));
            p.rightMargin = px(14);
            f.v.addView(pista, p);
        }
        f.valor = letra(27, texto());
        f.valor.setAlpha(.8f);
        f.valor.setText("›");
        f.v.addView(f.valor, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, px(70));
        l.bottomMargin = px(10);
        lista.addView(f.v, l);
        filas.add(f);
        return f;
    }

    /** Pone al día lo que cambia solo: hora, internet, volumen y temporizador. */
    void actualizar() {
        if (!visible()) return;
        Date ahora = new Date();
        String h = new SimpleDateFormat("h:mm", Locale.US).format(ahora);
        java.util.Calendar c = java.util.Calendar.getInstance();
        hora.setText(h + (c.get(java.util.Calendar.HOUR_OF_DAY) < 12 ? " a. m." : " p. m."));
        for (Fila f : filas) {
            if ("red".equals(f.id)) {
                ConnectivityManager cm = (ConnectivityManager) s.getSystemService(Context.CONNECTIVITY_SERVICE);
                NetworkInfo ni = cm.getActiveNetworkInfo();
                boolean ok = ni != null && ni.isConnected();
                String t = "●  " + (!ok ? "Sin conexión" : ni.getType() == ConnectivityManager.TYPE_ETHERNET ? "Cable · conectado" : "WiFi · conectado") + " ›";
                SpannableString sp = new SpannableString(t);
                sp.setSpan(new ForegroundColorSpan(ok ? 0xFF2E9E4F : 0xFFD0483A), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                f.valor.setText(sp);
            } else if ("volumen".equals(f.id)) {
                AudioManager am = (AudioManager) s.getSystemService(Context.AUDIO_SERVICE);
                int v = am.getStreamVolume(AudioManager.STREAM_MUSIC), max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                if (am.isStreamMute(AudioManager.STREAM_MUSIC)) v = 0;
                f.valor.setText(v + "  ◀ ▶");
                FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) f.lleno.getLayoutParams();
                p.width = max > 0 ? px(170) * v / max : 0;
                f.lleno.setLayoutParams(p);
            } else if ("apagaren".equals(f.id)) {
                int m = BotonesService.minutosParaApagar();
                f.valor.setText(m > 0 ? "apaga en " + m + " min" : "No");
            } else if ("modo".equals(f.id)) {
                f.valor.setText(oscuro ? "Oscuro" : "Claro");
            } else if ("inicio".equals(f.id)) {
                f.valor.setText("⌂");
            }
        }
    }

    void marcar() {
        for (int i = 0; i < filas.size(); i++) {
            Fila f = filas.get(i);
            boolean el = i == sel;
            f.v.setBackground(boton(el));
            f.v.setScaleX(el ? 1.035f : 1f);
            f.v.setScaleY(el ? 1.035f : 1f);
        }
        mano.setTranslationX(px(4));
        mano.setTranslationY(px(164 + sel * 80 + 14));
    }

    // ------------------------------------------------------------------ botones

    /** true = el botón es de la barra y no debe llegar a la app. */
    boolean tecla(KeyEvent e) {
        if (!visible() || filas.isEmpty()) return false;
        int c = e.getKeyCode();
        boolean abajo = e.getAction() == KeyEvent.ACTION_DOWN;
        Fila f = filas.get(Math.max(0, Math.min(sel, filas.size() - 1)));
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (abajo && sel > 0) { sel--; marcar(); }
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (abajo && sel < filas.size() - 1) { sel++; marcar(); }
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if ("volumen".equals(f.id)) {
                    if (abajo) {
                        AudioManager am = (AudioManager) s.getSystemService(Context.AUDIO_SERVICE);
                        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, c == KeyEvent.KEYCODE_DPAD_RIGHT ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0);
                        actualizar();
                    }
                } else if (c == KeyEvent.KEYCODE_DPAD_LEFT) {
                    if (abajo) atrasAbajo = c; else if (atrasAbajo == c) atras();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (abajo) { if (e.getRepeatCount() == 0) okAbajo = true; }
                else if (okAbajo) { okAbajo = false; elegir(f); }
                return true;
            case KeyEvent.KEYCODE_BACK:                    // actúa al soltar, para que la app no reciba medio botón
                if (abajo) atrasAbajo = c; else if (atrasAbajo == c) atras();
                return true;
            case KeyEvent.KEYCODE_HOME:
                if (!abajo) cerrar();
                return false;
            default:
                return false;
        }
    }

    void atras() {
        if (!"menu".equals(vista) && !directo) {
            sel = "cerrar".equals(vista) ? 8 : 2;          // la fila desde la que se entró
            vista = "menu"; dibujar();
        } else cerrar();
    }

    void elegir(Fila f) {
        String id = f.id;
        if ("red".equals(id) || "imagen".equals(id) || "sonido".equals(id) || "todos".equals(id)) { cerrar(); Tv.ajustes(s, id); }
        else if ("entradas".equals(id)) { vista = "entradas"; sel = 0; dibujar(); }
        else if ("entrada".equals(id)) {
            String e = f.entrada;
            if (eligiendo) s.getSharedPreferences("novax", Context.MODE_PRIVATE).edit().putString("hdmi_tv", e).apply();
            cerrar();
            Tv.abrirEntrada(s, e);
        }
        else if ("volver".equals(id)) atras();
        else if ("cerrar".equals(id)) { vista = "cerrar"; sel = 0; dibujar(); }
        else if ("app".equals(id)) { String p = f.entrada; cerrar(); s.fichaDe(p); }
        else if ("apps".equals(id)) { cerrar(); Tv.ajustes(s, "apps"); }
        else if ("apagaren".equals(id)) { BotonesService.siguienteTemporizador(); actualizar(); }
        else if ("modo".equals(id)) { ponerOscuro(s, !oscuro); dibujar(); MainActivity.refrescarModo(); }
        else if ("inicio".equals(id)) { cerrar(); s.performGlobalAction(BotonesService.GLOBAL_ACTION_HOME); }
        else if ("apagar".equals(id)) { cerrar(); s.apagarYa(); }
    }

    /** La manito: la punta del dedo mira hacia la opción elegida. */
    static class Mano extends View {
        final Paint relleno = new Paint(Paint.ANTI_ALIAS_FLAG), borde = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path forma = new Path();
        final float k;

        Mano(Context c, int ancho) {
            super(c);
            k = ancho / 80f;
            relleno.setColor(0xFFFFFFFF);
            borde.setColor(0xFF2B6CB0);
            borde.setStyle(Paint.Style.STROKE);
            borde.setStrokeWidth(3.5f);
            borde.setStrokeJoin(Paint.Join.ROUND);
            forma.moveTo(22, 6);
            forma.cubicTo(22, 0, 32, 0, 32, 6);
            forma.lineTo(32, 30);
            forma.cubicTo(34, 26, 41, 27, 41, 32);
            forma.cubicTo(43, 28, 50, 30, 50, 35);
            forma.cubicTo(53, 32, 59, 34, 59, 39);
            forma.lineTo(59, 52);
            forma.cubicTo(59, 66, 51, 74, 38, 74);
            forma.cubicTo(28, 74, 23, 70, 18, 61);
            forma.lineTo(8, 44);
            forma.cubicTo(5, 38, 13, 34, 17, 39);
            forma.lineTo(22, 46);
            forma.close();
        }

        @Override protected void onDraw(Canvas c) {
            c.save();
            c.scale(k, k);
            c.rotate(38, 32, 38);
            c.drawPath(forma, relleno);
            c.drawPath(forma, borde);
            c.restore();
        }
    }
}
