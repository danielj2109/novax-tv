package com.novax.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.Surface;
import android.view.TextureView;
import android.widget.FrameLayout;

/**
 * Lo que se ve mientras el inicio no está listo. La primera vez tras prender el televisor es la intro de NOVA X
 * (con sonido); en las demás cargas, el menú vacío dibujado. También muestra la intro al cambiarla en Ajustes.
 * Se quita (fundiéndose) cuando la página ya está completa y el video terminó.
 */
class Portada {

    private final MainActivity a;
    private final FrameLayout raiz;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private FrameLayout vista;                     // null = no hay portada
    private MediaPlayer video;
    private boolean paginaLista = false, videoListo = true, faltaVideo = false;
    private long desde;

    Portada(MainActivity actividad, FrameLayout fondo) { a = actividad; raiz = fondo; }

    // ------------------------------------------------------------------ cuál intro

    private static SharedPreferences datos(Context c) { return c.getSharedPreferences("novax", Context.MODE_PRIVATE); }

    /** "clara" u "oscura". Mientras no se elija una, va con el modo del menú. */
    static String cual(Context c) { return datos(c).getString("intro", Barra.oscuro(c) ? "oscura" : "clara"); }

    static void cambiar(Context c) { datos(c).edit().putString("intro", "oscura".equals(cual(c)) ? "clara" : "oscura").apply(); }

    private static int encendidas(Context c) { return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, 0); }

    /** true la primera vez que se abre el inicio desde que se prendió el televisor. */
    static boolean estreno(Context c) { return datos(c).getInt("intro_arranque", -1) != encendidas(c); }

    // ------------------------------------------------------------------ poner y quitar

    boolean visible() { return vista != null; }

    boolean conVideo() { return vista != null && !videoListo; }

    void poner(boolean conVideo) {
        ui.removeCallbacksAndMessages(null);
        soltar();
        if (vista == null) {
            vista = new FrameLayout(a);
            raiz.addView(vista, new FrameLayout.LayoutParams(-1, -1));
            desde = SystemClock.uptimeMillis();
        } else vista.removeAllViews();
        faltaVideo = conVideo;
        videoListo = !conVideo;
        if (conVideo) vista.setBackgroundColor(Color.BLACK);
        else vista.setBackgroundResource(Barra.oscuro(a) ? R.drawable.menu_oscuro : R.drawable.menu_claro);
        ui.postDelayed(forzar, 25000);             // por si la página nunca avisa
    }

    /** Arranca el video (después de crear la página, para que no se trabe). */
    void ponerVideo() {
        if (!faltaVideo || vista == null) return;
        faltaVideo = false;
        TextureView lienzo = new TextureView(a);
        lienzo.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) { if (!videoListo) reproducir(s); }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) { }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { return true; }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture s) { }
        });
        vista.addView(lienzo, new FrameLayout.LayoutParams(-1, -1));
        ui.postDelayed(videoTarde, 9000);
    }

    private void reproducir(SurfaceTexture s) {
        try {
            final MediaPlayer m = new MediaPlayer();
            video = m;
            m.setSurface(new Surface(s));
            int recurso = "oscura".equals(cual(a)) ? R.raw.intro_oscura : R.raw.intro_clara;
            m.setDataSource(a, Uri.parse("android.resource://" + a.getPackageName() + "/" + recurso));
            m.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer p) {
                    if (video != p) return;
                    p.start();
                    datos(a).edit().putInt("intro_arranque", encendidas(a)).apply();
                    Log.i("NOVAXTV", "intro " + cual(a) + " en marcha");
                }
            });
            m.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer p) { Log.i("NOVAXTV", "intro terminada"); finVideo(); }
            });
            m.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer p, int que, int extra) { Log.w("NOVAXTV", "intro: error " + que + " " + extra); finVideo(); return true; }
            });
            m.prepareAsync();
        } catch (Exception e) {
            Log.w("NOVAXTV", "intro: " + e);
            finVideo();
        }
    }

    /** El video terminó o se saltó (queda su último cuadro hasta que la página esté lista). */
    void finVideo() {
        ui.removeCallbacks(videoTarde);
        faltaVideo = false;
        videoListo = true;
        try { if (video != null && video.isPlaying()) video.pause(); } catch (Exception ignored) {}
        intentar();
    }

    void paginaNueva() { paginaLista = false; }

    void paginaLista() { paginaLista = true; intentar(); }

    private final Runnable videoTarde = new Runnable() { @Override public void run() { finVideo(); } };

    private final Runnable forzar = new Runnable() { @Override public void run() { paginaLista = true; finVideo(); } };

    private void intentar() {
        if (vista == null || !paginaLista || !videoListo) return;
        ui.removeCallbacksAndMessages(null);
        final FrameLayout v = vista;
        final MediaPlayer m = video;
        vista = null;
        video = null;
        v.animate().alpha(0f).setDuration(350);
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override public void run() { raiz.removeView(v); if (m != null) m.release(); }
        }, 400);
        Log.i("NOVAXTV", "inicio listo en " + (SystemClock.uptimeMillis() - desde) + " ms");
        a.js("window.cortinaFuera&&cortinaFuera()");
    }

    void soltar() {
        if (video != null) { video.release(); video = null; }
    }
}
