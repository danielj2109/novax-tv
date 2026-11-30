package com.novax.tv;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * NOVA X TV: pantalla de inicio estilo consola para un televisor con Google TV (sin root).
 * La interfaz es la página assets/inicio.html; aquí está solo lo que necesita Android:
 * lista de apps y sus imágenes, abrir apps/ajustes/entradas, los datos del partido y los botones del control.
 */
public class MainActivity extends Activity {

    static final String TAG = "NOVAXTV";
    static final long MANTENER = 550;                // ms para contar "amarillo mantenido"

    WebView web;                                     // null hasta que se crea (o mientras se vuelve a crear)
    FrameLayout raiz;
    Portada portada;                                 // intro o menú vacío mientras el inicio no está listo
    final Handler ui = new Handler(Looper.getMainLooper());
    final Map<String, byte[]> imagenes = new ConcurrentHashMap<String, byte[]>();
    boolean amarilloAbajo = false, amarilloLargo = false;
    BroadcastReceiver cambios;

    final Runnable largo = new Runnable() {
        @Override public void run() { amarilloLargo = true; tecla("YellowLong"); }
    };

    boolean okAbajo = false, okLargo = false;
    final Runnable okMantenido = new Runnable() {            // OK mantenido sobre un canal = moverlo
        @Override public void run() { okLargo = true; tecla("EnterLong"); }
    };

    static MainActivity activa;

    static boolean cargando() { return activa != null && activa.portada != null && activa.portada.visible(); }
    static boolean alFrente() { return activa != null && activa.hasWindowFocus(); }

    /** La barra cambió entre claro y oscuro: que el menú se entere aunque siga a la vista. */
    static void refrescarModo() { if (activa != null) activa.js("window.refrescarModo&&refrescarModo()"); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        activa = this;
        raiz = new FrameLayout(this);
        raiz.setBackgroundColor(Color.BLACK);
        setContentView(raiz);
        portada = new Portada(this, raiz);
        portada.poner(Portada.estreno(this));        // la intro, si es la primera vez desde que se prendió
        ui.postDelayed(crear, 150);                  // (crearla de una vez dejaba la pantalla en negro mientras tanto)

        cambios = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) { imagenes.clear(); js("window.recargarApps&&recargarApps()"); }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addDataScheme("package");
        registerReceiver(cambios, f);
    }

    // ------------------------------------------------------------------ la página y la pantalla de carga

    final Runnable crear = new Runnable() {
        @Override public void run() { if (web == null && !isDestroyed()) { crearWeb(); portada.ponerVideo(); } }
    };

    void crearWeb() {
        portada.paginaNueva();
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setUseWideViewPort(true);          // la página se diseña a 1920 de ancho y la vista la ajusta a la pantalla
        s.setLoadWithOverviewMode(true);
        s.setTextZoom(100);                  // el tamaño de letra del televisor no debe deformar el diseño
        web.addJavascriptInterface(new Puente(), "NOVA");
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("novax.app".equals(u.getHost())) return imagen(u.getPathSegments());
                return null;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }   // nunca salir de la página
            // si el televisor se queda sin memoria y cierra la página, se carga de nuevo (si no, se caía la app)
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                Log.w(TAG, "se cerro la pagina (memoria): cargando de nuevo");
                if (v == web) {
                    raiz.removeView(web);
                    web.destroy();
                    web = null;
                    portada.poner(false);
                    ui.post(crear);
                }
                return true;
            }
        });
        raiz.addView(web, 0, new FrameLayout.LayoutParams(-1, -1));      // debajo de la pantalla de carga
        web.requestFocus();
        web.loadUrl("file:///android_asset/inicio.html");
    }

    @Override protected void onDestroy() {
        if (activa == this) activa = null;
        if (cambios != null) try { unregisterReceiver(cambios); } catch (Exception ignored) {}
        portada.soltar();
        super.onDestroy();
    }

    @Override public void onWindowFocusChanged(boolean con) {
        super.onWindowFocusChanged(con);
        if (con) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
            if (web != null) web.requestFocus();
        }
    }

    // al volver de una app la página se muestra solo cuando ya está pintada (si no, se asoma un cuadro viejo o a medias)
    final Runnable mostrar = new Runnable() {
        @Override public void run() { if (web != null) web.setAlpha(1f); }
    };

    @Override protected void onResume() {
        super.onResume();
        if (web == null) return;                               // aún se está creando
        web.onResume();
        ui.postDelayed(mostrar, 700);                          // por si el aviso de "ya pinté" no llega
        ui.post(new Runnable() { @Override public void run() {
            if (web == null) return;
            web.evaluateJavascript("window.alVolver&&alVolver()", new ValueCallback<String>() {
                @Override public void onReceiveValue(String r) {
                    if (web != null) web.postVisualStateCallback(0, new WebView.VisualStateCallback() {
                        @Override public void onComplete(long id) { ui.post(mostrar); }
                    });
                }
            });
        } });
    }

    @Override protected void onStop() {
        ui.removeCallbacks(mostrar);
        if (web != null) web.setAlpha(0f);
        if (portada.conVideo()) portada.finVideo();       // que no siga sonando detrás de otra app
        super.onStop();
    }

    @Override protected void onPause() {
        ui.removeCallbacks(largo);
        amarilloAbajo = false;
        ui.removeCallbacks(okMantenido);
        okAbajo = false;
        js("window.alSalir&&alSalir()");
        super.onPause();
    }

    @Override protected void onNewIntent(Intent i) {          // botón Casita estando ya en el inicio
        super.onNewIntent(i);
        if (i != null && i.hasCategory(Intent.CATEGORY_HOME)) tecla("Home");
    }

    @Override public void onBackPressed() { tecla("Escape"); }   // el inicio nunca se cierra

    void js(final String codigo) {
        ui.post(new Runnable() { @Override public void run() { if (web != null) web.evaluateJavascript(codigo, null); } });
    }

    void tecla(String n) { js("window.tecla&&tecla('" + n + "')"); }

    // ------------------------------------------------------------------ botones del control

    static String nombre(int c) {
        switch (c) {
            case KeyEvent.KEYCODE_DPAD_UP: return "ArrowUp";
            case KeyEvent.KEYCODE_DPAD_DOWN: return "ArrowDown";
            case KeyEvent.KEYCODE_DPAD_LEFT: return "ArrowLeft";
            case KeyEvent.KEYCODE_DPAD_RIGHT: return "ArrowRight";
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER: return "Enter";
            case KeyEvent.KEYCODE_BACK: return "Escape";
            case KeyEvent.KEYCODE_PROG_RED: return "Red";
            case KeyEvent.KEYCODE_PROG_GREEN: return "Green";
            case KeyEvent.KEYCODE_PROG_BLUE: return "Blue";
            case KeyEvent.KEYCODE_CHANNEL_UP: return "ChUp";
            case KeyEvent.KEYCODE_CHANNEL_DOWN: return "ChDown";
            default: return null;
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int c = e.getKeyCode();
        boolean abajo = e.getAction() == KeyEvent.ACTION_DOWN;
        if (portada.visible() && (nombre(c) != null || c == KeyEvent.KEYCODE_PROG_YELLOW)) {   // cargando: nada se abre a ciegas
            String n = nombre(c);
            if (portada.conVideo() && abajo && e.getRepeatCount() == 0 && ("Enter".equals(n) || "Escape".equals(n))) portada.finVideo();   // saltar la intro
            return true;
        }
        if (c == KeyEvent.KEYCODE_PROG_YELLOW) {          // un toque = tarjeta; mantenido = pantalla del partido
            if (abajo) {
                if (e.getRepeatCount() == 0) { amarilloAbajo = true; amarilloLargo = false; ui.removeCallbacks(largo); ui.postDelayed(largo, MANTENER); }
            } else {
                ui.removeCallbacks(largo);
                if (amarilloAbajo && !amarilloLargo) tecla("Yellow");
                amarilloAbajo = false;
            }
            return true;
        }
        if (c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER || c == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            if (abajo) {
                if (e.getRepeatCount() == 0) { okAbajo = true; okLargo = false; ui.removeCallbacks(okMantenido); ui.postDelayed(okMantenido, 600); }
            } else {
                ui.removeCallbacks(okMantenido);
                if (okAbajo && !okLargo) tecla("Enter");        // un "soltado" sin su "apretado" (al volver de una app) no cuenta
                okAbajo = false;
            }
            return true;
        }
        String n = nombre(c);
        if (n == null) return super.dispatchKeyEvent(e);
        if (abajo && (e.getRepeatCount() == 0 || n.startsWith("Arrow"))) tecla(n);
        return true;
    }

    // ------------------------------------------------------------------ imágenes de las apps

    ResolveInfo actividad(String pkg) {
        PackageManager pm = getPackageManager();
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            List<ResolveInfo> r = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(cat).setPackage(pkg), 0);
            if (!r.isEmpty()) return r.get(0);
        }
        return null;
    }

    Drawable bandera(String pkg) {
        PackageManager pm = getPackageManager();
        ResolveInfo r = actividad(pkg);
        if (r == null) return null;
        Drawable d = r.activityInfo.loadBanner(pm);
        if (d == null) d = r.activityInfo.applicationInfo.loadBanner(pm);
        return d;
    }

    /** /img/paquete = imagen ancha oficial de la app; /ico/paquete = su ícono. */
    WebResourceResponse imagen(List<String> ruta) {
        try {
            if (ruta.size() < 2) return null;
            String tipo = ruta.get(0), pkg = ruta.get(1), clave = tipo + "/" + pkg;
            byte[] png = imagenes.get(clave);
            File archivo = null;                       // copia guardada: al prender no hay que volver a dibujarlas
            if (png == null) {
                long cambio = getPackageManager().getPackageInfo(pkg, 0).lastUpdateTime;
                archivo = new File(getCacheDir(), tipo + "_" + pkg + "_" + cambio + ".png");
                png = leer(archivo);
                if (png != null) imagenes.put(clave, png);
            }
            if (png == null) {
                boolean ancha = "img".equals(tipo);
                Drawable d;
                if (ancha) d = bandera(pkg);
                else { ResolveInfo r = actividad(pkg); d = r == null ? null : r.loadIcon(getPackageManager()); }
                if (d == null) return null;
                int w = ancha ? 640 : 256, h = ancha ? 360 : 256;
                Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                d = d.mutate();
                d.setBounds(0, 0, w, h);
                d.draw(new Canvas(bm));
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                bm.compress(Bitmap.CompressFormat.PNG, 100, o);
                bm.recycle();
                png = o.toByteArray();
                imagenes.put(clave, png);
                guardar(archivo, png);
            }
            return new WebResourceResponse("image/png", null, new ByteArrayInputStream(png));
        } catch (Exception e) {
            Log.w(TAG, "imagen: " + e);
            return null;
        }
    }

    static byte[] leer(File f) {
        if (!f.isFile()) return null;
        try (DataInputStream en = new DataInputStream(new FileInputStream(f))) {
            byte[] b = new byte[(int) f.length()];
            en.readFully(b);
            return b.length > 0 ? b : null;
        } catch (Exception e) { return null; }
    }

    static void guardar(File f, byte[] b) {                 // primero a un archivo aparte: nunca queda a medias
        File t = new File(f.getPath() + "." + Thread.currentThread().getId());
        try (FileOutputStream sal = new FileOutputStream(t)) { sal.write(b); }
        catch (Exception e) { t.delete(); return; }
        if (!t.renameTo(f)) t.delete();
    }

    // ------------------------------------------------------------------ lo que la página le pide a Android

    boolean arrancar(Intent i) {
        if (i == null) return false;
        try { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); return true; }
        catch (Exception e) { Log.w(TAG, "abrir: " + e); return false; }
    }

    class Puente {

        @JavascriptInterface public String apps() {
            JSONArray lista = new JSONArray();
            try {
                PackageManager pm = getPackageManager();
                Map<String, ResolveInfo> todas = new LinkedHashMap<String, ResolveInfo>();
                for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
                    for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(cat), 0))
                        if (!todas.containsKey(r.activityInfo.packageName)) todas.put(r.activityInfo.packageName, r);
                }
                for (Map.Entry<String, ResolveInfo> en : todas.entrySet()) {
                    if (en.getKey().equals(getPackageName())) continue;
                    JSONObject a = new JSONObject();
                    a.put("p", en.getKey());
                    a.put("n", String.valueOf(en.getValue().loadLabel(pm)));
                    a.put("b", en.getValue().activityInfo.banner != 0 || en.getValue().activityInfo.applicationInfo.banner != 0);
                    lista.put(a);
                }
            } catch (Exception e) { Log.w(TAG, "apps: " + e); }
            return lista.toString();
        }

        @JavascriptInterface public boolean abrir(String pkg) {
            PackageManager pm = getPackageManager();
            Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
            if (i == null) i = pm.getLaunchIntentForPackage(pkg);
            return arrancar(i);
        }

        @JavascriptInterface public boolean ajustes(String cual) { return Tv.ajustes(MainActivity.this, cual); }

        @JavascriptInterface public String entradas() { return Tv.entradas(MainActivity.this); }

        @JavascriptInterface public boolean abrirEntrada(String id) { return Tv.abrirEntrada(MainActivity.this, id); }

        /** Abre la barra lateral (también la abre la rueda del control). */
        @JavascriptInterface public boolean barra() {
            if (BotonesService.listo == null) return false;
            ui.post(new Runnable() { @Override public void run() { if (BotonesService.listo != null) BotonesService.listo.barra(null); } });
            return true;
        }

        /** La página avisa que el menú ya está completo: se puede quitar la portada. */
        @JavascriptInterface public void listo() { ui.post(new Runnable() { @Override public void run() { portada.paginaLista(); } }); }

        @JavascriptInterface public String intro() { return Portada.cual(MainActivity.this); }

        /** Cambia la intro (clara u oscura) y la muestra una vez. */
        @JavascriptInterface public void cambiarIntro() {
            Portada.cambiar(MainActivity.this);
            ui.post(new Runnable() { @Override public void run() { portada.poner(true); portada.paginaLista(); portada.ponerVideo(); } });
        }

        @JavascriptInterface public boolean oscuro() { return Barra.oscuro(MainActivity.this); }

        @JavascriptInterface public void ponerOscuro(boolean si) { Barra.ponerOscuro(MainActivity.this, si); }

        @JavascriptInterface public void futbol() {
            new Thread(new Runnable() { @Override public void run() {
                final String datos = Futbol.json(MainActivity.this);
                if (datos != null) js("window.recibirFutbol&&recibirFutbol(" + datos + ")");
            } }).start();
        }
    }
}
