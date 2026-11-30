package com.novax.tv;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Botones del control en cualquier app:
 *  - rueda: abre o cierra la barra lateral (el televisor la mandaba al inicio de Google, que NOVA X TV reemplaza);
 *  - rojo: temporizador directo (15, 30, 60, 90 minutos o apagado), con un letrero en pantalla;
 *  - verde: abre o cierra la lista de entradas HDMI;
 *  - botón de la tele: va directo a la entrada elegida como televisión (mantenido: elegirla);
 *  - botón del muñequito: abre las cuentas del televisor;
 *  - encendido: sale la despedida y el televisor se apaga del todo (se nota porque la pantalla se apaga).
 * Los demás botones siguen de largo. No lee el contenido de la pantalla ni guarda lo que se pulsa;
 * solo anota (en memoria) qué apps se han abierto, para poder ofrecerlas en "Cerrar una app".
 * También lleva el temporizador de apagado (apaga el televisor desde el menú de energía del sistema).
 */
public class BotonesService extends AccessibilityService {

    static BotonesService listo;
    static final List<String> recientes = new ArrayList<String>();    // apps usadas desde que se prendió, la última primero
    static final int[] MINUTOS = {0, 1, 15, 30, 60, 90, 120};     // en la barra; 1 minuto sirve para probarlo
    static final int[] RAPIDO = {0, 15, 30, 60, 90};              // con el botón rojo
    static int elegido = 0;                      // minutos elegidos
    static long apagarA = 0;                     // elapsedRealtime en que toca apagar; 0 = no
    static final Handler ui = new Handler(Looper.getMainLooper());
    static final int PERFIL = 288;                // KEYCODE_PROFILE_SWITCH (Android 10 en adelante)
    long ultimaRueda = 0, ultimoColor = 0, ultimoOtro = 0;
    TextView letrero;
    Barra panel;

    static final Runnable avisar = new Runnable() {
        @Override public void run() { if (listo != null) listo.letrero("El televisor se apaga en 1 minuto", 8000); }
    };
    static final Runnable dormir = new Runnable() {
        @Override public void run() { apagarA = 0; elegido = 0; if (listo != null) listo.pararYApagar(); }
    };
    final Runnable quitar = new Runnable() {
        @Override public void run() { quitarLetrero(); }
    };

    @Override protected void onServiceConnected() {
        listo = this;
        Log.i("NOVAXTV", "servicio de botones listo");
        panel = new Barra(this);
        despedida = new Despedida(this);
        registerReceiver(pantalla, new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF));
    }

    @Override public void onDestroy() {
        quitarLetrero();
        if (panel != null) panel.cerrar();
        if (despedida != null) despedida.quitar();
        try { unregisterReceiver(pantalla); } catch (Exception ignored) {}
        if (listo == this) listo = null;
        super.onDestroy();
    }

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        int c = e.getKeyCode();
        if (apagando) {
            if (c == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_DOWN) {   // solo Atrás cancela
                boolean conMenu = enMenu && menuAlFrente;
                cancelarApagado();
                return !conMenu;                  // con el menú abierto, Atrás sigue de largo para cerrarlo
            }
            if (enMenu) return true;              // es un instante: que nada mueva la selección
        }
        // se actúa al apretar (no al soltar) para que responda de inmediato
        boolean apretado = e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0;
        // en este control la rueda llega como KEYCODE_FOCUS (scan 240)
        if (c == KeyEvent.KEYCODE_FOCUS || c == KeyEvent.KEYCODE_SETTINGS) {
            if (apretado) {
                // este control manda cada toque dos veces (unos 0,18 s aparte): la repetición no debe cerrar lo que se acaba de abrir
                long ahora = SystemClock.uptimeMillis();
                boolean repetida = ahora - ultimaRueda < 600;
                ultimaRueda = ahora;
                if (!repetida) { Log.i("NOVAXTV", "boton rueda"); barra(null); }
            }
            return true;
        }
        if (c == KeyEvent.KEYCODE_PROG_RED || c == KeyEvent.KEYCODE_PROG_GREEN) {
            if (apretado) {
                long ahora = SystemClock.uptimeMillis();
                boolean repetida = ahora - ultimoColor < 350;
                ultimoColor = ahora;
                if (!repetida) {
                    Log.i("NOVAXTV", c == KeyEvent.KEYCODE_PROG_RED ? "boton rojo: temporizador" : "boton verde: entradas");
                    if (c == KeyEvent.KEYCODE_PROG_RED) {
                        siguiente(RAPIDO);
                        letrero(elegido == 0 ? "Temporizador apagado" : "Temporizador: el televisor se apaga en " + elegido + " min", 2800);
                    } else barra("entradas");
                    if (c == KeyEvent.KEYCODE_PROG_RED && panel != null) panel.actualizar();
                }
            }
            return true;
        }
        // el botón de la tele y el del muñequito: el televisor se los mandaba al inicio de Google, que NOVA X TV reemplaza
        boolean tele = c == KeyEvent.KEYCODE_GUIDE || c == KeyEvent.KEYCODE_TV;
        boolean cuenta = c == KeyEvent.KEYCODE_NOTIFICATION || c == KeyEvent.KEYCODE_ALL_APPS || c == PERFIL;
        if (tele) {                                      // toque: ir a la tele; mantenido: elegir la entrada
            if (apretado) {
                Log.i("NOVAXTV", "boton tele " + KeyEvent.keyCodeToString(c));
                teleAbajo = true;
                ui.removeCallbacks(teleMantenida);
                ui.postDelayed(teleMantenida, 700);
            } else if (e.getAction() == KeyEvent.ACTION_UP && teleAbajo) {
                teleAbajo = false;
                ui.removeCallbacks(teleMantenida);
                long ahora = SystemClock.uptimeMillis();
                boolean repetida = ahora - ultimoOtro < 600;
                ultimoOtro = ahora;
                if (!repetida) irALaTele();
            }
            return true;
        }
        if (cuenta) {
            if (apretado) {
                Log.i("NOVAXTV", "boton cuenta " + KeyEvent.keyCodeToString(c));
                if (panel != null) panel.cerrar();
                if (!Tv.ajustes(this, "cuentas")) letrero("No pude abrir las cuentas", 3000);
            }
            return true;
        }
        return panel != null && panel.tecla(e);      // con la barra abierta, flechas, OK y Atrás son suyos
    }

    /** Abre la barra (en una vista concreta si se pide) o la cierra si ya estaba abierta. */
    void barra(String vista) { if (panel != null) panel.alternar(vista); }

    // solo se entera de qué app quedó al frente (el nombre del paquete), para ofrecerla en "Cerrar una app"
    @Override public void onAccessibilityEvent(AccessibilityEvent ev) {
        CharSequence nombre = ev.getPackageName();
        if (ev.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || nombre == null) return;
        String p = nombre.toString();
        if (!p.equals(getPackageName())) {
            String clase = String.valueOf(ev.getClassName());
            menuAlFrente = p.equals("com.android.systemui") && clase.contains("ActionsDialog");
            if (p.equals("com.android.systemui")) Log.i("NOVAXTV", "ventana del sistema: " + clase);
            if (apagando && enMenu && menuAlFrente) { ui.removeCallbacks(confirmar); ui.postDelayed(confirmar, Math.max(ASENTAR, despedida.falta())); }
        }
        if (p.equals(getPackageName()) || p.equals("com.android.tv.settings") || (!recientes.isEmpty() && p.equals(recientes.get(0)))) return;
        PackageManager pm = getPackageManager();
        if (pm.getLeanbackLaunchIntentForPackage(p) == null && pm.getLaunchIntentForPackage(p) == null) return;
        recientes.remove(p);
        recientes.add(0, p);
        while (recientes.size() > 7) recientes.remove(recientes.size() - 1);
    }

    /** Abre la ficha de la app en los ajustes: ahí está "Forzar detención", la única forma de cerrarla de verdad. */
    void fichaDe(String paquete) {
        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", paquete, null));
        if (Tv.arrancar(this, i)) letrero("Baja a «Forzar detención» y pulsa OK", 6000);
        else letrero("No pude abrir la ficha de la app", 3000);
    }

    @Override public void onInterrupt() { }

    // ------------------------------------------------------------------ letrero encima de la app

    int px(float v) { return Math.round(v * getResources().getDisplayMetrics().widthPixels / 1920f); }

    void letrero(String texto, long ms) {
        try {
            if (letrero == null) {
                TextView t = new TextView(this);
                GradientDrawable fondo = new GradientDrawable();
                fondo.setColor(0xFFFFFFFF);
                fondo.setCornerRadius(px(60));
                fondo.setStroke(px(6), 0xFF33B5F0);
                t.setBackground(fondo);
                t.setTextColor(0xFF4A505C);
                t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(40));
                t.setPadding(px(60), px(24), px(60), px(24));
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT);
                lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                lp.y = px(60);
                ((WindowManager) getSystemService(WINDOW_SERVICE)).addView(t, lp);
                letrero = t;
            }
            letrero.setText(texto);
            ui.removeCallbacks(quitar);
            ui.postDelayed(quitar, ms);
        } catch (Exception e) { Log.w("NOVAXTV", "letrero: " + e); }
    }

    void quitarLetrero() {
        ui.removeCallbacks(quitar);
        if (letrero == null) return;
        try { ((WindowManager) getSystemService(WINDOW_SERVICE)).removeView(letrero); } catch (Exception ignored) {}
        letrero = null;
    }

    // ------------------------------------------------------------------ botón de la tele

    boolean teleAbajo = false;
    final Runnable teleMantenida = new Runnable() {               // mantenerlo = volver a elegir la entrada
        @Override public void run() { teleAbajo = false; elegirTele(); }
    };

    /** Un toque: va directo a la entrada donde está la televisión (la primera vez pregunta cuál es). */
    void irALaTele() {
        if (panel != null && panel.visible()) { panel.cerrar(); return; }
        String id = getSharedPreferences("novax", MODE_PRIVATE).getString("hdmi_tv", null);
        if (id != null && Tv.abrirEntrada(this, id)) letrero("Para cambiar de entrada, mantén el botón de la tele", 3000);
        else elegirTele();
    }

    void elegirTele() {
        if (panel == null) return;
        panel.cerrar();
        panel.abrir("tele");
    }

    // ------------------------------------------------------------------ botón de encendido

    // Ese botón no llega a las apps: el televisor se va a reposo antes. Se nota porque la pantalla se apaga; entonces
    // se vuelve a prender, sale la despedida y se apaga del todo. Frenos para que nunca quede en un círculo: no actúa
    // recién prendido, ni dos veces seguidas, ni cuando el reposo lo pidió la propia app.
    static final long RECIEN_PRENDIDO = 90000, ENTRE_APAGADOS = 40000;
    long ignorarPantallaHasta = 0;

    static final long PRENDER = 250;             // espera antes de preparar el video (prepararlo toma otro segundo)

    /** Prende la pantalla (Android pide para esto el permiso de "encender la pantalla"). */
    boolean despertar() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "novax:despedida").acquire(20000);
            return true;
        } catch (Exception e) { Log.w("NOVAXTV", "despertar: " + e); return false; }
    }

    final Runnable revisarPantalla = new Runnable() {
        @Override public void run() {
            boolean prendida = ((PowerManager) getSystemService(POWER_SERVICE)).isInteractive();
            Log.i("NOVAXTV", "pantalla prendida: " + prendida);
            if (!prendida && apagando) despertar();
        }
    };

    final android.content.BroadcastReceiver pantalla = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context c, Intent i) { seApagoLaPantalla(); }
    };

    void seApagoLaPantalla() {
        long ahora = SystemClock.elapsedRealtime();
        if (ahora < RECIEN_PRENDIDO || ahora < ignorarPantallaHasta) return;
        ignorarPantallaHasta = ahora + ENTRE_APAGADOS;
        Log.i("NOVAXTV", "boton de encendido: apagado completo");
        if (!despertar()) return;                // no se pudo: queda en reposo, como antes
        cancelarApagado();
        apagando = enMenu = true;
        esperas = intentos = 0;
        pararSonido();
        if (panel != null) panel.cerrar();
        despedida.poner(PRENDER);                // negro de una vez; el video, cuando la pantalla ya está
        performGlobalAction(GLOBAL_ACTION_HOME);
        ui.postDelayed(revisarPantalla, 800);
        ui.postDelayed(abrirMenu, PRENDER + TAPADO);
    }

    // ------------------------------------------------------------------ apagar

    // Apagado de verdad (al prender vuelve a salir Challenger y Google TV). Una app no puede apagar el televisor
    // directamente: abre el menú de energía del sistema, que viene con "Apagar" señalado, y pulsa OK ella misma.
    // Se apaga solo: nadie tiene que elegir nada.
    static final int OK_DEL_SISTEMA = 20;        // GLOBAL_ACTION_DPAD_CENTER (existe desde Android 13)
    static final long AVISO = 5000;              // temporizador: segundos para cancelar con Atrás
    static final long ASENTAR = 800;             // lo que se deja al menú antes de pulsar OK
    static final long TAPADO = 2100;             // en este momento del video ya se puede abrir el menú por debajo
    Despedida despedida;
    boolean apagando = false;                    // hay un apagado en marcha
    boolean enMenu = false;                      // el menú de energía se está abriendo o ya está
    boolean menuAlFrente = false;                // lo que hay al frente es el menú de energía
    int esperas = 0, intentos = 0;

    /** La animación de apagado tapa la pantalla; el menú del sistema se abre debajo. */
    final Runnable despedir = new Runnable() {
        @Override public void run() {
            if (!apagando) return;
            quitarLetrero();
            enMenu = true;                        // desde aquí no se deja mover nada
            despedida.poner(0);
            performGlobalAction(GLOBAL_ACTION_HOME);
            ui.postDelayed(abrirMenu, TAPADO);
        }
    };

    final Runnable abrirMenu = new Runnable() {
        @Override public void run() {
            if (!apagando) return;
            despedida.tapar();
            // si el inicio todavía está cargando, el menú se cerraría solo: se espera
            if (MainActivity.cargando() && esperas++ < 20) { ui.postDelayed(this, 1000); return; }
            menuAlFrente = false;
            if (!performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)) { fallar(); return; }
            ui.removeCallbacks(confirmar);
            ui.postDelayed(confirmar, 4000);          // si el menú avisa que ya salió, se confirma antes
        }
    };

    final Runnable confirmar = new Runnable() {
        @Override public void run() {
            if (!apagando) return;
            // el OK solo se da si el menú está encima; si el inicio tiene el control, el menú ya no está
            if (!menuAlFrente || MainActivity.alFrente()) {
                enMenu = false;
                if (intentos++ < 2) { Log.w("NOVAXTV", "apagar: el menu no esta, se abre otra vez"); ui.postDelayed(abrirMenu, 500); }
                else fallar();
                return;
            }
            apagando = enMenu = false;               // antes de pulsar, para no atajar el propio OK
            Log.i("NOVAXTV", "apagar: pulsando Apagar " + performGlobalAction(OK_DEL_SISTEMA));
            ui.postDelayed(destapar, 15000);
        }
    };

    /** Si después de pulsar Apagar el televisor sigue prendido, se quita la capa negra. */
    final Runnable destapar = new Runnable() {
        @Override public void run() { despedida.quitar(); Log.w("NOVAXTV", "apagar: se quita la capa"); }
    };

    void pararSonido() {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_STOP));
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_STOP));
        } catch (Exception e) { Log.w("NOVAXTV", "parar: " + e); }
    }

    /** Apagar ya (la opción de la barra). */
    void apagarYa() {
        cancelarApagado();
        apagando = true;
        esperas = intentos = 0;
        pararSonido();
        ui.post(despedir);
    }

    void cancelarApagado() {
        if (!apagando) return;
        apagando = enMenu = false;
        ui.removeCallbacks(despedir);
        ui.removeCallbacks(abrirMenu);
        ui.removeCallbacks(confirmar);
        despedida.quitar();
        quitarLetrero();
        Log.i("NOVAXTV", "apagar: cancelado");
    }

    /** Respaldo por si el menú no aparece: al menos queda en reposo. */
    void fallar() {
        apagando = enMenu = false;
        despedida.quitar();
        quitarLetrero();
        ignorarPantallaHasta = SystemClock.elapsedRealtime() + ENTRE_APAGADOS;   // este reposo es nuestro
        Log.w("NOVAXTV", "apagar: no salio el menu, queda en reposo " + reposo());
    }

    /** Fin del temporizador: parar lo que suena, salir al inicio, avisar y apagar. (Si ya estaba en reposo no se
     *  hace nada. Android 14 no deja que una app cierre a las demás: al apagar de verdad se cierran todas.) */
    void pararYApagar() {
        Log.i("NOVAXTV", "temporizador: fin");
        cancelarApagado();
        quitarLetrero();
        if (!((PowerManager) getSystemService(POWER_SERVICE)).isInteractive()) return;
        pararSonido();
        if (panel != null) panel.cerrar();
        performGlobalAction(GLOBAL_ACTION_HOME);
        apagando = true;
        esperas = intentos = 0;
        letrero("El televisor se apaga en 5 segundos (ATRÁS cancela)", AVISO);
        ui.postDelayed(despedir, AVISO);
    }

    static boolean reposo() {
        return listo != null && listo.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
    }

    /** Pasa al siguiente tiempo de la lista (el primero mayor que el elegido; después del último, apagado). */
    static void siguiente(int[] lista) {
        int nuevo = 0;
        for (int m : lista) if (m > elegido) { nuevo = m; break; }
        elegido = nuevo;
        ui.removeCallbacks(avisar);
        ui.removeCallbacks(dormir);
        long ms = elegido * 60000L;
        if (ms == 0) { apagarA = 0; return; }
        apagarA = SystemClock.elapsedRealtime() + ms;
        if (ms > 60000) ui.postDelayed(avisar, ms - 60000);
        ui.postDelayed(dormir, ms);
    }

    static void siguienteTemporizador() { siguiente(MINUTOS); }

    static int minutosParaApagar() {
        return apagarA == 0 ? 0 : (int) Math.max(1, Math.ceil((apagarA - SystemClock.elapsedRealtime()) / 60000.0));
    }
}
