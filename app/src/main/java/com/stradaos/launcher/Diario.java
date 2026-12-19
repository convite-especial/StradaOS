package com.stradaos.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Corsário: Diario de bordo. Guarda los abastecimientos (en las preferencias «launcher», así viajan con la copia de
 * seguridad) y saca las cuentas: km/L y R$/km por combustible, si conviene el etanol y la autonomía estimada.
 *
 * El kilometraje es el del recordatorio de aceite (Mantenimientos → Kilometraje): el del tablero más lo recorrido con el
 * GPS. Un abastecimiento «pendiente» es el que el conductor no contestó (sin internet para el reconocedor de voz, por
 * ejemplo): queda con el kilometraje y la hora y se completa después.
 */
final class Diario {
    private Diario() { }

    static final String KEY = "diario_json";
    static final String TANK = "diario_tanque_l";
    /** Corsa Classic / Sedan: 54 L. Se cambia en el Diario. */
    static final float TANK_DEF = 54f;

    static final class Entrada {
        long quando;
        float km = Float.NaN;          // odómetro al abastecer
        double valor = Double.NaN, preco = Double.NaN, litros = Double.NaN;
        String combustivel;            // gasolina / etanol / null
        boolean cheio, pendente;
        String posto;

        JSONObject json() throws Exception {
            JSONObject o = new JSONObject();
            o.put("t", quando);
            if (!Float.isNaN(km)) o.put("km", km);
            if (!Double.isNaN(valor)) o.put("v", valor);
            if (!Double.isNaN(preco)) o.put("p", preco);
            if (!Double.isNaN(litros)) o.put("l", litros);
            if (combustivel != null) o.put("c", combustivel);
            if (cheio) o.put("ch", true);
            if (pendente) o.put("pe", true);
            if (posto != null) o.put("po", posto);
            return o;
        }

        static Entrada of(JSONObject o) {
            Entrada e = new Entrada();
            e.quando = o.optLong("t");
            e.km = o.has("km") ? (float) o.optDouble("km") : Float.NaN;
            e.valor = o.optDouble("v", Double.NaN);
            e.preco = o.optDouble("p", Double.NaN);
            e.litros = o.optDouble("l", Double.NaN);
            e.combustivel = o.has("c") ? o.optString("c") : null;
            e.cheio = o.optBoolean("ch");
            e.pendente = o.optBoolean("pe");
            e.posto = o.has("po") ? o.optString("po") : null;
            return e;
        }

        void aplicar(Fala.Abastecimento a) {
            valor = a.valor; preco = a.preco; litros = a.litros;
            if (a.combustivel != null) combustivel = a.combustivel;
            cheio = cheio || a.cheio;
            pendente = !a.util();
        }
    }

    static SharedPreferences prefs(Context c) { return Obd.prefs(c); }

    /** Más nueva primero. */
    static List<Entrada> todas(Context c) {
        List<Entrada> out = new ArrayList<Entrada>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString(KEY, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(Entrada.of(a.getJSONObject(i)));
        } catch (Throwable ignored) { }
        java.util.Collections.sort(out, new java.util.Comparator<Entrada>() {
            public int compare(Entrada x, Entrada y) { return x.quando < y.quando ? 1 : x.quando > y.quando ? -1 : 0; }
        });
        return out;
    }

    static void salvar(Context c, List<Entrada> l) {
        try {
            JSONArray a = new JSONArray();
            for (Entrada e : l) a.put(e.json());
            prefs(c).edit().putString(KEY, a.toString()).apply();
        } catch (Throwable ignored) { }
    }

    static void adicionar(Context c, Entrada e) {
        List<Entrada> l = todas(c);
        l.add(0, e);
        salvar(c, l);
    }

    static void substituir(Context c, Entrada velha, Entrada nova) {
        List<Entrada> l = todas(c);
        for (int i = 0; i < l.size(); i++) if (l.get(i).quando == velha.quando) { l.set(i, nova); break; }
        salvar(c, l);
    }

    static void apagar(Context c, Entrada e) {
        List<Entrada> l = todas(c);
        for (int i = 0; i < l.size(); i++) if (l.get(i).quando == e.quando) { l.remove(i); break; }
        salvar(c, l);
    }

    static Entrada pendente(Context c) {
        for (Entrada e : todas(c)) if (e.pendente) return e;
        return null;
    }

    /** Kilometraje como lo calcula el inicio (sin lo que aún no guardó: menos de un km). NaN si nunca se configuró. */
    static float odometro(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.contains("odo_base_km")) return Float.NaN;
        return p.getFloat("odo_base_km", 0) + p.getFloat("odo_gps_m", 0) / 1000f;
    }

    static Entrada nova(Context c) {
        Entrada e = new Entrada();
        e.quando = System.currentTimeMillis();
        e.km = odometro(c);
        String ult = ultimoCombustivel(c);
        e.combustivel = ult;
        return e;
    }

    static String ultimoCombustivel(Context c) {
        for (Entrada e : todas(c)) if (e.combustivel != null) return e.combustivel;
        return null;
    }

    static float tanque(Context c) { return prefs(c).getFloat(TANK, TANK_DEF); }

    // ── las cuentas ──

    static final class Media {
        double kmPorL = Double.NaN, reaisPorKm = Double.NaN;
        double km, litros;
    }

    /**
     * Consumo «de tanque cheio a tanque cheio»: entre dos llenos, los km recorridos sobre los litros puestos después
     * del primero (incluido el segundo). Si no hay dos llenos, usa todos los abastecimientos con km: aproximado.
     */
    static Media media(Context c, String combustivel) {
        List<Entrada> l = todas(c);
        java.util.Collections.reverse(l);     // viejo → nuevo
        Media m = new Media();
        double reais = 0;
        Entrada ini = null;
        double litrosDesde = 0, reaisDesde = 0;
        boolean mistura = false;
        for (Entrada e : l) {
            if (e.pendente || Float.isNaN(e.km)) { ini = null; continue; }
            if (ini == null) { if (e.cheio) { ini = e; litrosDesde = 0; reaisDesde = 0; mistura = false; } continue; }
            litrosDesde += Double.isNaN(e.litros) ? 0 : e.litros;
            reaisDesde += Double.isNaN(e.valor) ? 0 : e.valor;
            if (combustivel != null && !combustivel.equals(e.combustivel)) mistura = true;
            if (e.cheio) {
                double km = e.km - ini.km;
                if (km > 0 && litrosDesde > 0 && !mistura) { m.km += km; m.litros += litrosDesde; reais += reaisDesde; }
                ini = e; litrosDesde = 0; reaisDesde = 0; mistura = false;
            }
        }
        if (m.litros <= 0) {
            // aproximado: del primero al último con km, los litros sin contar el primero
            Entrada a = null, b = null;
            double lit = 0, rs = 0;
            for (Entrada e : l) {
                if (e.pendente || Float.isNaN(e.km) || Double.isNaN(e.litros)) continue;
                if (combustivel != null && !combustivel.equals(e.combustivel)) continue;
                if (a == null) { a = e; continue; }
                b = e; lit += e.litros; rs += Double.isNaN(e.valor) ? 0 : e.valor;
            }
            if (a != null && b != null && b.km > a.km && lit > 0) { m.km = b.km - a.km; m.litros = lit; reais = rs; }
        }
        if (m.litros > 0 && m.km > 0) {
            m.kmPorL = m.km / m.litros;
            if (reais > 0) m.reaisPorKm = reais / m.km;
        }
        return m;
    }

    /** Preço do litro mais recente deste combustível. */
    static double ultimoPreco(Context c, String comb) {
        for (Entrada e : todas(c)) if (!e.pendente && comb.equals(e.combustivel) && !Double.isNaN(e.preco)) return e.preco;
        return Double.NaN;
    }

    /**
     * Autonomía: litros que quedan desde el último lleno (estimados) × km/L. NaN si no se puede saber.
     */
    static double autonomia(Context c) {
        List<Entrada> l = todas(c);
        float agora = odometro(c);
        if (Float.isNaN(agora)) return Double.NaN;
        Media m = media(c, null);
        if (Double.isNaN(m.kmPorL)) return Double.NaN;
        Entrada cheio = null;
        double extra = 0;                 // lo puesto después del último lleno
        for (Entrada e : l) {             // nuevo → viejo, hasta el último lleno
            if (e.pendente) continue;
            if (e.cheio) { cheio = e; break; }
            if (!Double.isNaN(e.litros)) extra += e.litros;
        }
        if (cheio == null || Float.isNaN(cheio.km)) return Double.NaN;
        double usados = Math.max(0, agora - cheio.km) / m.kmPorL;
        double resta = Math.min(tanque(c), tanque(c) + extra - usados);
        if (resta < 0) resta = 0;
        return resta * m.kmPorL;
    }

    /**
     * ¿Compensa etanol? Con los consumos medidos si los hay (relación real), si no la regla del 70 %.
     * Devuelve el texto para mostrar y decir.
     */
    static String compensaEtanol(Context c, double precoGas, double precoEt) {
        if (Double.isNaN(precoGas) || Double.isNaN(precoEt) || precoGas <= 0) return null;
        Media g = media(c, "gasolina"), e = media(c, "etanol");
        double limite = 0.70;
        boolean medido = false;
        if (!Double.isNaN(g.kmPorL) && !Double.isNaN(e.kmPorL) && g.kmPorL > 0) { limite = e.kmPorL / g.kmPorL; medido = true; }
        double rel = precoEt / precoGas;
        String pct = String.format(Locale.US, "%.0f%%", rel * 100);
        String lim = String.format(Locale.US, "%.0f%%", limite * 100);
        return (rel <= limite ? "Compensa etanol" : "Compensa gasolina") + ": o etanol custa " + pct + " da gasolina (limite "
            + lim + (medido ? ", medido no seu carro)" : ", regra dos 70%)");
    }

    static String num(double v, int casas) {
        return String.format(new Locale("pt", "BR"), "%." + casas + "f", v);
    }
}
