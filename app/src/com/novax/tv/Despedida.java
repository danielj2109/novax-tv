package com.novax.tv;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Surface;
import android.view.TextureView;
import android.view.WindowManager;
import android.widget.FrameLayout;

/**
 * El video de apagado de NOVA X, en una capa por encima de todo. Termina en negro y se queda así: por debajo se abre
 * el menú de energía del sistema y se pulsa "Apagar" sin que nada de eso se vea.
 */
class Despedida {

    static final long DURA = 4200;                 // lo que dura el video

    private final BotonesService s;
    private FrameLayout vista;                     // null = no está puesta
    private MediaPlayer video;
    private long termina;
    private final Handler ui = new Handler(Looper.getMainLooper());

    Despedida(BotonesService servicio) { s = servicio; }

    /** Con retraso 0 el video entra sobre lo que se esté viendo; con retraso, primero queda en negro ese rato. */
    void poner(long retraso) {
        quitar();
        vista = new FrameLayout(s);
        final TextureView lienzo = new TextureView(s);
        lienzo.setAlpha(0f);                       // hasta el primer cuadro se sigue viendo lo que había
        lienzo.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture t, int w, int h) { reproducir(t, lienzo); }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture t, int w, int h) { }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture t) { return true; }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture t) { }
        });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.TRANSLUCENT);
        lp.windowAnimations = 0;
        termina = SystemClock.uptimeMillis() + retraso + DURA + 600;
        try { ((WindowManager) s.getSystemService(Context.WINDOW_SERVICE)).addView(vista, lp); }
        catch (Exception e) { Log.w("NOVAXTV", "despedida: " + e); vista = null; return; }
        final FrameLayout puesta = vista;
        Runnable empezar = new Runnable() {
            @Override public void run() { if (vista == puesta) puesta.addView(lienzo, new FrameLayout.LayoutParams(-1, -1)); }
        };
        if (retraso > 0) { tapar(); ui.postDelayed(empezar, retraso); } else empezar.run();
    }

    private void reproducir(SurfaceTexture t, final TextureView lienzo) {
        if (vista == null) return;
        try {
            final MediaPlayer m = new MediaPlayer();
            video = m;
            m.setSurface(new Surface(t));
            int recurso = "oscura".equals(Portada.cual(s)) ? R.raw.apagado_oscura : R.raw.apagado_clara;
            m.setDataSource(s, Uri.parse("android.resource://" + s.getPackageName() + "/" + recurso));
            m.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer p) { if (video == p) p.start(); }
            });
            m.setOnInfoListener(new MediaPlayer.OnInfoListener() {
                @Override public boolean onInfo(MediaPlayer p, int que, int extra) {
                    if (que == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START && video == p) {
                        lienzo.animate().alpha(1f).setDuration(180);
                        termina = SystemClock.uptimeMillis() + DURA;
                        Log.i("NOVAXTV", "despedida en marcha");
                    }
                    return false;
                }
            });
            m.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer p, int que, int extra) { Log.w("NOVAXTV", "despedida: error " + que); tapar(); return true; }
            });
            m.prepareAsync();
        } catch (Exception e) {
            Log.w("NOVAXTV", "despedida: " + e);
            tapar();
        }
    }

    /** Fondo negro: pase lo que pase con el video, lo de abajo ya no se ve. */
    void tapar() { if (vista != null) vista.setBackgroundColor(Color.BLACK); }

    /** Milisegundos que le quedan al video. */
    long falta() { return Math.max(0, termina - SystemClock.uptimeMillis()); }

    void quitar() {
        ui.removeCallbacksAndMessages(null);
        if (video != null) { video.release(); video = null; }
        if (vista == null) return;
        try { ((WindowManager) s.getSystemService(Context.WINDOW_SERVICE)).removeViewImmediate(vista); } catch (Exception ignored) {}
        vista = null;
    }
}
