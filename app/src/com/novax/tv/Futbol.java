package com.novax.tv;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Datos del Real Madrid desde las direcciones públicas de ESPN (las mismas de NOVA X en la caja), guardados en caché. */
public class Futbol {

    static final String BASE = "https://site.api.espn.com/apis/";
    static final String MADRID = "86";
    static final long FRESCO = 10 * 60 * 1000L;     // no volver a pedir antes de 10 minutos

    /** Bloquea: llamar desde otro hilo. Devuelve el JSON que usa la página, o null si no hay nada. */
    static synchronized String json(Context c) {
        try {
            JSONObject todo = new JSONObject();
            todo.put("liga", competencia(c, "esp.1"));
            todo.put("ucl", competencia(c, "uefa.champions"));
            return todo.toString();
        } catch (Exception e) {
            Log.w("NOVAXTV", "futbol: " + e);
            return null;
        }
    }

    static JSONObject competencia(Context c, String liga) throws Exception {
        String calendario = "site/v2/sports/soccer/" + liga + "/teams/" + MADRID + "/schedule";
        List<JSONObject> proximos = eventos(pedir(c, calendario + "?fixture=true"));
        List<JSONObject> jugados = eventos(pedir(c, calendario));
        long ahora = System.currentTimeMillis();

        JSONObject mejor = null;
        long mejorHora = Long.MAX_VALUE;
        List<JSONObject> candidatos = new ArrayList<JSONObject>(proximos);
        candidatos.addAll(jugados);
        for (JSONObject e : candidatos) {
            String estado = estado(e);
            long t = hora(e.optString("date"));
            if ("in".equals(estado)) { mejor = e; break; }
            if ("post".equals(estado) || t + 3 * 3600 * 1000L < ahora) continue;
            if (t < mejorHora) { mejor = e; mejorHora = t; }
        }

        JSONObject r = new JSONObject();
        if (mejor != null) {
            JSONObject p = new JSONObject();
            JSONArray cs = mejor.getJSONArray("competitions").getJSONObject(0).getJSONArray("competitors");
            boolean vivo = "in".equals(estado(mejor));
            for (int i = 0; i < cs.length(); i++) {
                JSONObject t = cs.getJSONObject(i);
                JSONObject eq = equipo(t.getJSONObject("team"));
                if (vivo) eq.put("goles", marcador(t));
                p.put("home".equals(t.optString("homeAway")) ? "local" : "visit", eq);
            }
            p.put("ms", hora(mejor.optString("date")));
            p.put("vivo", vivo);
            r.put("prox", p);
        }

        List<JSONObject> hechos = new ArrayList<JSONObject>();
        for (JSONObject e : jugados) if ("post".equals(estado(e))) hechos.add(e);
        Collections.sort(hechos, new Comparator<JSONObject>() {
            @Override public int compare(JSONObject a, JSONObject b) { return Long.compare(hora(b.optString("date")), hora(a.optString("date"))); }
        });
        JSONArray ultimos = new JSONArray();
        for (int i = 0; i < Math.min(5, hechos.size()); i++) {
            JSONArray cs = hechos.get(i).getJSONArray("competitions").getJSONObject(0).getJSONArray("competitors");
            JSONObject yo = null, otro = null;
            for (int k = 0; k < cs.length(); k++) {
                JSONObject t = cs.getJSONObject(k);
                if (MADRID.equals(t.getJSONObject("team").optString("id"))) yo = t; else otro = t;
            }
            if (yo == null || otro == null) continue;
            int a = numero(marcador(yo)), b = numero(marcador(otro));
            JSONObject u = new JSONObject();
            JSONObject eq = equipo(otro.getJSONObject("team"));
            u.put("r", a > b ? "G" : a == b ? "E" : "P");
            u.put("m", a + " - " + b);
            u.put("rival", eq.optString("n"));
            u.put("l", eq.optString("l"));
            u.put("casa", "home".equals(yo.optString("homeAway")));
            ultimos.put(u);
        }
        r.put("ultimos", ultimos);
        r.put("tabla", tabla(pedir(c, "v2/sports/soccer/" + liga + "/standings")));
        return r;
    }

    static JSONArray tabla(String json) {
        List<JSONObject> filas = new ArrayList<JSONObject>();
        try {
            JSONArray ent = new JSONObject(json).getJSONArray("children").getJSONObject(0).getJSONObject("standings").getJSONArray("entries");
            for (int i = 0; i < ent.length(); i++) {
                JSONObject e = ent.getJSONObject(i);
                JSONObject f = equipo(e.getJSONObject("team"));
                JSONArray s = e.getJSONArray("stats");
                for (int k = 0; k < s.length(); k++) {
                    JSONObject x = s.getJSONObject(k);
                    String n = x.optString("name");
                    int v = (int) x.optDouble("value", 0);
                    if (n.equals("rank")) f.put("rank", v);
                    else if (n.equals("gamesPlayed")) f.put("pj", v);
                    else if (n.equals("pointDifferential")) f.put("dg", v);
                    else if (n.equals("points")) f.put("pts", v);
                }
                filas.add(f);
            }
        } catch (Exception e) { Log.w("NOVAXTV", "tabla: " + e); }
        Collections.sort(filas, new Comparator<JSONObject>() {
            @Override public int compare(JSONObject a, JSONObject b) { return a.optInt("rank") - b.optInt("rank"); }
        });
        JSONArray r = new JSONArray();
        for (JSONObject f : filas) r.put(f);
        return r;
    }

    /** {n: nombre, l: escudo (solo del servidor de imágenes de ESPN), yo: es el Madrid} */
    static JSONObject equipo(JSONObject t) throws Exception {
        JSONObject r = new JSONObject();
        String n = t.optString("displayName").replace("Internazionale", "Inter").replace("Atletico", "Atlético")
                .replace("Alaves", "Alavés").replace("Malaga", "Málaga");
        r.put("n", n);
        String url = "";
        JSONArray logos = t.optJSONArray("logos");
        if (logos != null && logos.length() > 0) url = logos.getJSONObject(0).optString("href");
        if (url.length() == 0) url = t.optString("logo");
        Uri u = Uri.parse(url);
        r.put("l", "https".equals(u.getScheme()) && "a.espncdn.com".equals(u.getHost()) ? url : "");
        r.put("yo", MADRID.equals(t.optString("id")));
        return r;
    }

    static List<JSONObject> eventos(String json) {
        List<JSONObject> l = new ArrayList<JSONObject>();
        try {
            JSONArray ev = new JSONObject(json).optJSONArray("events");
            if (ev != null) for (int i = 0; i < ev.length(); i++) l.add(ev.getJSONObject(i));
        } catch (Exception ignored) {}
        return l;
    }

    static String estado(JSONObject e) {
        try {
            JSONObject st = e.getJSONArray("competitions").getJSONObject(0).optJSONObject("status");
            if (st == null) st = e.optJSONObject("status");
            return st.getJSONObject("type").optString("state");
        } catch (Exception x) { return ""; }
    }

    static String marcador(JSONObject competidor) {
        Object s = competidor.opt("score");
        if (s instanceof JSONObject) return ((JSONObject) s).optString("displayValue", "0");
        return s == null ? "0" : String.valueOf(s);
    }

    static int numero(String s) { try { return Integer.parseInt(s.trim()); } catch (Exception e) { return 0; } }

    static long hora(String s) {
        for (String f : new String[]{"yyyy-MM-dd'T'HH:mm'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'"}) {
            try {
                SimpleDateFormat p = new SimpleDateFormat(f, Locale.US);
                p.setTimeZone(TimeZone.getTimeZone("UTC"));
                return p.parse(s).getTime();
            } catch (Exception ignored) {}
        }
        return 0;
    }

    static String leer(InputStream in) throws Exception {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        StringBuilder sb = new StringBuilder();
        char[] b = new char[8192];
        int n;
        while ((n = r.read(b)) > 0) sb.append(b, 0, n);
        r.close();
        return sb.toString();
    }

    static String pedir(Context c, String ruta) {
        File f = new File(c.getCacheDir(), ruta.replaceAll("[^a-zA-Z0-9]", "_") + ".json");
        try {
            if (f.exists() && System.currentTimeMillis() - f.lastModified() < FRESCO) return leer(new FileInputStream(f));
            HttpURLConnection h = (HttpURLConnection) new URL(BASE + ruta).openConnection();
            h.setConnectTimeout(8000);
            h.setReadTimeout(10000);
            h.setRequestProperty("User-Agent", "NOVA-X");
            if (h.getResponseCode() == 200) {
                String s = leer(h.getInputStream());
                FileOutputStream o = new FileOutputStream(f);
                o.write(s.getBytes("UTF-8"));
                o.close();
                return s;
            }
        } catch (Exception e) { Log.w("NOVAXTV", "pedir " + ruta + ": " + e); }
        try { return leer(new FileInputStream(f)); } catch (Exception e) { return ""; }
    }
}
