package com.novax.tv;

import android.content.Context;
import android.content.Intent;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Cosas del televisor que usan el inicio y la barra lateral: abrir pantallas, ajustes y entradas HDMI. */
public class Tv {

    static boolean arrancar(Context c, Intent i) {
        if (i == null) return false;
        try { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(i); return true; }
        catch (Exception e) { Log.w("NOVAXTV", "abrir: " + e); return false; }
    }

    static boolean ajustes(Context c, String cual) {
        String a = "red".equals(cual) ? Settings.ACTION_WIFI_SETTINGS
                : "imagen".equals(cual) ? Settings.ACTION_DISPLAY_SETTINGS
                : "sonido".equals(cual) ? Settings.ACTION_SOUND_SETTINGS
                : "apps".equals(cual) ? Settings.ACTION_APPLICATION_SETTINGS
                : "cuentas".equals(cual) ? Settings.ACTION_SYNC_SETTINGS : Settings.ACTION_SETTINGS;
        return arrancar(c, new Intent(a)) || arrancar(c, new Intent(Settings.ACTION_SETTINGS));
    }

    static String entradas(final Context c) {
        JSONArray lista = new JSONArray();
        try {
            TvInputManager m = (TvInputManager) c.getSystemService(Context.TV_INPUT_SERVICE);
            List<TvInputInfo> l = new ArrayList<TvInputInfo>();
            for (TvInputInfo i : m.getTvInputList()) if (i.isPassthroughInput()) l.add(i);
            Collections.sort(l, new Comparator<TvInputInfo>() {
                @Override public int compare(TvInputInfo a, TvInputInfo b) {
                    boolean ha = a.getType() == TvInputInfo.TYPE_HDMI, hb = b.getType() == TvInputInfo.TYPE_HDMI;
                    if (ha != hb) return ha ? -1 : 1;
                    return String.valueOf(a.loadLabel(c)).compareTo(String.valueOf(b.loadLabel(c)));
                }
            });
            for (TvInputInfo i : l) {
                int estado = -1;
                try { estado = m.getInputState(i.getId()); } catch (Exception ignored) {}
                JSONObject o = new JSONObject();
                o.put("id", i.getId());
                o.put("n", String.valueOf(i.loadLabel(c)));
                o.put("conectada", estado == TvInputManager.INPUT_STATE_CONNECTED);
                lista.put(o);
            }
        } catch (Exception e) { Log.w("NOVAXTV", "entradas: " + e); }
        return lista.toString();
    }

    static boolean abrirEntrada(Context c, String id) {
        return arrancar(c, new Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(id)));
    }
}
