package com.stradaos.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.location.Location;

import java.util.ArrayList;

/**
 * Corsário: ¿abasteció? Con el GPS y las gasolineras del mapa sin conexión (amenity=fuel): si el auto queda parado más
 * de 2 minutos a menos de {@link #RAIO_M} m de una, al volver a andar abre el Diario preguntando «Abasteceu? Quanto?».
 *
 * La pantalla se apaga al sacar la llave (pós-chave): el momento en que se paró queda guardado, así que apagar el auto
 * en la gasolinera y volver a encenderlo cuenta como tiempo parado. Paradas de más de {@link #MAX_MS} no preguntan
 * (auto guardado cerca de una gasolinera).
 */
final class Posto {
    private Posto() { }

    static final double RAIO_M = 75;
    static final long MIN_MS = 120000L, MAX_MS = 45 * 60000L;
    static final float PARADO_KMH = 3f, ANDANDO_KMH = 12f;

    private static volatile boolean buscando;

    static boolean ligado(SharedPreferences p) { return p.getBoolean("posto_auto", true); }

    /** Cada lectura del GPS (también con la pantalla de inicio detrás de otras apps). */
    static void passo(final Context c, Location l) {
        final SharedPreferences p = Obd.prefs(c);
        if (!ligado(p) || l == null) return;
        float kmh = l.hasSpeed() ? l.getSpeed() * 3.6f : -1;
        long agora = System.currentTimeMillis();
        double lat = l.getLatitude(), lon = l.getLongitude();
        boolean temParada = p.contains("posto_p_t");
        double pLat = Double.longBitsToDouble(p.getLong("posto_p_lat", 0)), pLon = Double.longBitsToDouble(p.getLong("posto_p_lon", 0));
        double longe = temParada ? OfflineMap.distM(lat, lon, pLat, pLon) : 0;

        if (kmh >= 0 && kmh < PARADO_KMH) {
            if (!temParada || longe > 40) {
                // parada nueva
                p.edit().putLong("posto_p_t", agora).putLong("posto_p_lat", Double.doubleToLongBits(lat))
                    .putLong("posto_p_lon", Double.doubleToLongBits(lon)).remove("posto_nome").remove("posto_ok").apply();
                return;
            }
            long parado = agora - p.getLong("posto_p_t", agora);    // cuenta también el rato con la pantalla apagada
            if (parado >= MIN_MS && !p.contains("posto_ok") && !buscando) {
                buscando = true;
                final double la = lat, lo = lon;
                new Thread(new Runnable() { public void run() {
                    try {
                        String nome = perto(la, lo);
                        p.edit().putBoolean("posto_ok", nome != null).putString("posto_nome", nome != null ? nome : "").apply();
                    } catch (Throwable ignored) {
                    } finally { buscando = false; }
                }}, "posto").start();
            }
            return;
        }
        if (kmh >= ANDANDO_KMH && temParada && longe > 100) {
            final long parado = agora - p.getLong("posto_p_t", agora);
            final boolean sabe = p.contains("posto_ok"), noPosto = p.getBoolean("posto_ok", false);
            final String nome0 = p.getString("posto_nome", "");
            final double la = pLat, lo = pLon;
            p.edit().remove("posto_p_t").remove("posto_ok").remove("posto_nome").apply();
            if (parado < MIN_MS || parado > MAX_MS + 10 * 60000L) return;
            if (sabe) { if (noPosto) perguntar(c, nome0); return; }
            // se apagó la pantalla antes de los 2 minutos: se averigua ahora con el lugar de la parada
            new Thread(new Runnable() { public void run() {
                try { String n = perto(la, lo); if (n != null) perguntar(c, n); } catch (Throwable ignored) { }
            }}, "posto").start();
        }
    }

    /** Nombre de la gasolinera más cercana (o «Posto») a menos de RAIO_M, o null. */
    static String perto(double lat, double lon) {
        OfflineMap m = LiveMapView.fileMap;
        if (m == null) return null;
        ArrayList<OfflineMap.SearchHit> hs = m.searchOffline(null, "fuel", lat, lon, 8);
        OfflineMap.SearchHit best = null;
        for (OfflineMap.SearchHit h : hs) {
            double d = OfflineMap.distM(lat, lon, h.lat, h.lon);
            if (d <= RAIO_M && (best == null || d < OfflineMap.distM(lat, lon, best.lat, best.lon))) best = h;
        }
        if (best == null) return null;
        String n = best.name;
        return n == null || n.startsWith("Estaci") ? "Posto" : n;
    }

    static void perguntar(Context c, String nome) {
        try {
            c.startActivity(new Intent(c, DiarioActivity.class).putExtra("perguntar", true).putExtra("posto", nome)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        } catch (Throwable ignored) { }
    }
}
