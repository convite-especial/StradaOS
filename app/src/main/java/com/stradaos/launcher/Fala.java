package com.stradaos.launcher;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Corsário: entiende lo que el conductor dice en portugués para el Diario de bordo, sin internet (el texto llega del
 * reconocedor de voz Vosk o del de Google). Java puro, sin Android, para probarlo en la computadora.
 *
 * Ejemplos: «abasteci cem reais, gasolina a seis e vinte» → R$ 100, R$ 6,20/L, 16,13 L, gasolina.
 * «quarenta litros de etanol a quatro e trinta e nove» → 40 L, R$ 4,39/L, R$ 175,60, etanol.
 * «enchi o tanque, cento e oitenta e dois reais» → R$ 182, tanque cheio.
 */
final class Fala {
    private Fala() { }

    private static final Locale PT = new Locale("pt", "BR");

    /** Lo que se entendió. NaN = no se dijo (o no se pudo calcular). */
    static final class Abastecimento {
        double valor = Double.NaN, preco = Double.NaN, litros = Double.NaN;
        String combustivel;          // "gasolina", "etanol" o null
        boolean cheio;               // «enchi», «completei», «tanque cheio»
        Boolean resposta;            // sim / não, si solo se contestó eso

        /** Completa lo que falta con los otros dos (valor = litros × preço). */
        void completar() {
            if (Double.isNaN(litros) && !Double.isNaN(valor) && !Double.isNaN(preco) && preco > 0) litros = valor / preco;
            else if (Double.isNaN(valor) && !Double.isNaN(litros) && !Double.isNaN(preco)) valor = litros * preco;
            else if (Double.isNaN(preco) && !Double.isNaN(valor) && !Double.isNaN(litros) && litros > 0) preco = valor / litros;
        }

        /** Alcanza para guardarlo: al menos el valor o los litros. */
        boolean util() { return !Double.isNaN(valor) || !Double.isNaN(litros); }

        @Override public String toString() {
            return String.format(Locale.US, "valor=%.2f preco=%.2f litros=%.2f comb=%s cheio=%s resp=%s",
                valor, preco, litros, combustivel, cheio, resposta);
        }
    }

    // ── números falados ──

    private static final Map<String, Integer> NUM = new HashMap<String, Integer>();
    static {
        String[][] t = {
            {"zero", "0"}, {"um", "1"}, {"uma", "1"}, {"dois", "2"}, {"duas", "2"}, {"tres", "3"}, {"quatro", "4"},
            {"cinco", "5"}, {"seis", "6"}, {"meia", "6"}, {"sete", "7"}, {"oito", "8"}, {"nove", "9"}, {"dez", "10"},
            {"onze", "11"}, {"doze", "12"}, {"treze", "13"}, {"catorze", "14"}, {"quatorze", "14"}, {"quinze", "15"},
            {"dezesseis", "16"}, {"dezasseis", "16"}, {"dezessete", "17"}, {"dezoito", "18"}, {"dezenove", "19"},
            {"vinte", "20"}, {"trinta", "30"}, {"quarenta", "40"}, {"cinquenta", "50"}, {"cincoenta", "50"},
            {"sessenta", "60"}, {"setenta", "70"}, {"oitenta", "80"}, {"noventa", "90"}, {"cem", "100"}, {"cento", "100"},
            {"duzentos", "200"}, {"duzentas", "200"}, {"trezentos", "300"}, {"trezentas", "300"},
            {"quatrocentos", "400"}, {"quinhentos", "500"}, {"seiscentos", "600"}, {"setecentos", "700"},
            {"oitocentos", "800"}, {"novecentos", "900"}, {"mil", "1000"},
        };
        for (String[] p : t) NUM.put(p[0], Integer.valueOf(p[1]));
    }

    /** 3 = centenas, 2 = decenas (y 10-19), 1 = unidades. */
    private static int ordem(int v) { return v >= 100 ? 3 : v >= 10 ? 2 : 1; }

    /** Sin acentos, minúsculas, signos como espacios (pero «6,20» y «6.20» quedan juntos). */
    static String normalizar(String s) {
        String t = s.toLowerCase(PT);
        t = java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        t = t.replace("r$", " reais_antes ");
        t = t.replaceAll("(\\d)[.,](\\d)", "$1#$2");          // decimal en cifras
        t = t.replaceAll("[^a-z0-9#_ ]", " ");
        return t.replace('#', '.').replaceAll("\\s+", " ").trim();
    }

    /** Un número encontrado en la frase, con dónde empieza y termina (en palabras). */
    static final class Num {
        final double v; final int ini, fim;
        Num(double v, int ini, int fim) { this.v = v; this.ini = ini; this.fim = fim; }
        @Override public String toString() { return v + "@" + ini + "-" + fim; }
    }

    /**
     * Junta los números de la frase. «cento e vinte e cinco» = 125; «seis e vinte» = 6,20 (después de las unidades,
     * una decena ya no puede sumarse: son los centavos, como se dice el precio del litro); «seis vírgula vinte» = 6,20;
     * «duzentos reais e cinquenta centavos» = 200,50.
     */
    static List<Num> numeros(String[] w) {
        List<Num> out = new ArrayList<Num>();
        int i = 0;
        while (i < w.length) {
            if (w[i].matches("\\d+(\\.\\d+)?")) {
                out.add(new Num(Double.parseDouble(w[i]), i, i));
                i++;
                continue;
            }
            Integer first = NUM.get(w[i]);
            if (first == null) { i++; continue; }
            int ini = i;
            long inteiro = 0, grupo = 0;
            int ultima = 4;                  // orden de la última palabra sumada (4 = nada aún)
            int j = i;
            boolean decimal = false, viaE = false;
            StringBuilder dec = new StringBuilder();   // los centavos, como se dicen: «vinte»=20, «dois nove»=29, «zero nove»=09
            int decUlt = 4;
            while (j < w.length) {
                String p = w[j];
                Integer v = NUM.get(p);
                if (v == null) {
                    // «e» entre números; «virgula»/«ponto» abre los decimales
                    if (("e".equals(p)) && j + 1 < w.length && NUM.containsKey(w[j + 1])) { j++; continue; }
                    if (("virgula".equals(p) || "ponto".equals(p)) && !decimal && j + 1 < w.length && NUM.containsKey(w[j + 1])) {
                        decimal = true; j++; continue;
                    }
                    break;
                }
                int val = v.intValue();
                if (decimal) {
                    if (val >= 100 || dec.length() >= 2 && decUlt != 2) break;
                    if (val >= 10) {
                        if (dec.length() > 0) break;
                        dec.append(val); decUlt = val < 20 ? 1 : 2;
                    } else if (decUlt == 2) {
                        dec.setCharAt(dec.length() - 1, (char) ('0' + val)); decUlt = 1;   // «vinte e nove»
                    } else {
                        dec.append(val); decUlt = 1;                                     // «dois nove», «zero nove»
                    }
                    j++;
                    continue;
                }
                if (val == 1000) {
                    inteiro += (grupo == 0 ? 1 : grupo) * 1000; grupo = 0; ultima = 4; j++;
                    continue;
                }
                if (ultima != 4 && ordem(val) >= ultima) {
                    // ya no se puede sumar: lo que sigue son los centavos («seis e vinte»)
                    if (inteiro + grupo < 100 && "e".equals(w[j - 1])) { decimal = true; viaE = true; continue; }
                    break;
                }
                grupo += val; ultima = val >= 10 && val < 20 ? 1 : ordem(val);   // 10-19 ocupan decenas y unidades
                j++;
            }
            double valor = inteiro + grupo;
            if (decimal && dec.length() > 0) {
                String d = dec.toString();
                if (viaE && d.length() == 1) d = "0" + d;                       // «seis e nove» = 6,09
                valor += Double.parseDouble("0." + d);
            }
            out.add(new Num(valor, ini, j - 1));
            i = j;
        }
        // «… reais e cinquenta centavos»: los centavos se suman al número anterior
        for (int k = 1; k < out.size(); k++) {
            Num c = out.get(k);
            if (c.fim + 1 < w.length && w[c.fim + 1].startsWith("centavo") && c.v < 100) {
                Num a = out.get(k - 1);
                out.set(k - 1, new Num(a.v + c.v / 100.0, a.ini, c.fim + 1));
                out.remove(k);
                k--;
            }
        }
        return out;
    }

    private static boolean tem(String[] w, int i, String... ps) {
        if (i < 0 || i >= w.length) return false;
        for (String p : ps) if (w[i].equals(p) || (p.endsWith("*") && w[i].startsWith(p.substring(0, p.length() - 1)))) return true;
        return false;
    }

    /** Entiende una frase de abastecimiento (o un «sim»/«não» suelto). */
    static Abastecimento entender(String frase) {
        Abastecimento a = new Abastecimento();
        if (frase == null) return a;
        String n = normalizar(frase);
        String[] w = n.length() == 0 ? new String[0] : n.split(" ");

        for (String p : w) {
            if (p.equals("gasolina") || p.equals("aditivada") || p.equals("comum")) a.combustivel = "gasolina";
            if (p.equals("etanol") || p.equals("alcool")) a.combustivel = "etanol";
            if (p.equals("enchi") || p.equals("completei") || p.equals("cheio") || p.equals("completo") || p.equals("encher")) a.cheio = true;
        }

        List<Num> nums = numeros(w);
        List<Num> soltos = new ArrayList<Num>();
        for (Num x : nums) {
            int d = x.fim + 1, e = x.ini - 1;
            boolean litroDepois = tem(w, d, "litro*") || (tem(w, d, "o", "por", "cada") && tem(w, d + 1, "litro*"))
                || (tem(w, d, "reais", "real") && (tem(w, d + 1, "o", "por", "cada") && tem(w, d + 2, "litro*")));
            boolean litrosQtd = tem(w, d, "litros", "litro") && !tem(w, e, "a", "por");
            boolean precoAntes = tem(w, e, "a", "por", "preco", "precinho") || (tem(w, e - 1, "litro*") && tem(w, e, "a", "por", "de"));
            boolean reaisDepois = tem(w, d, "reais", "real", "conto", "contos", "pila", "pilas") || tem(w, e, "reais_antes");
            if (litrosQtd && !precoAntes && x.v >= 1) { if (Double.isNaN(a.litros)) a.litros = x.v; }
            else if (precoAntes || (litroDepois && x.v < 15)) { if (Double.isNaN(a.preco)) a.preco = x.v; }
            else if (reaisDepois) {
                if (x.v < 15 && !Double.isNaN(a.valor)) { if (Double.isNaN(a.preco)) a.preco = x.v; }
                else if (Double.isNaN(a.valor)) a.valor = x.v;
                else soltos.add(x);
            }
            else soltos.add(x);
        }
        // números sin pista: el chico (menos de R$ 15) es el precio del litro; el grande, el valor
        for (Num x : soltos) {
            if (x.v > 0 && x.v < 15 && Double.isNaN(a.preco)) a.preco = x.v;
            else if (x.v >= 15 && Double.isNaN(a.valor)) a.valor = x.v;
            else if (x.v >= 1 && Double.isNaN(a.litros)) a.litros = x.v;
        }

        if (nums.isEmpty()) {
            for (String p : w) {
                if (p.equals("sim") || p.equals("abasteci") || p.equals("isso") || p.equals("certo") || p.equals("confirma") || p.equals("pode")) a.resposta = Boolean.TRUE;
                if (p.equals("nao") || p.equals("cancela") || p.equals("errado")) { a.resposta = Boolean.FALSE; break; }
            }
        }
        a.completar();
        return a;
    }

    /** «R$ 100,00» */
    static String reais(double v) { return String.format(PT, "R$ %.2f", v); }

    /** Lo que la app dice en voz alta al guardar: «Anotado: 16 litros de gasolina, cem reais.» (cifras: el TTS las lee). */
    static String confirmacao(Abastecimento a) {
        Locale br = PT;
        List<String> partes = new ArrayList<String>();
        String comb = a.combustivel == null ? "" : " de " + a.combustivel;
        if (!Double.isNaN(a.litros)) { partes.add(String.format(br, "%.1f", a.litros).replace(",0", "") + " litros" + comb); comb = ""; }
        if (!Double.isNaN(a.valor)) { partes.add(String.format(br, "%.2f", a.valor).replace(",00", "") + " reais" + comb); comb = ""; }
        if (!Double.isNaN(a.preco)) partes.add("a " + String.format(br, "%.2f", a.preco) + " o litro");
        if (a.cheio) partes.add("tanque cheio");
        if (partes.isEmpty()) return "Não entendi o valor. Fala de novo, por exemplo: cem reais, a seis e vinte.";
        StringBuilder b = new StringBuilder("Anotado: ");
        for (int k = 0; k < partes.size(); k++) b.append(k == 0 ? "" : ", ").append(partes.get(k));
        return b.append('.').toString();
    }
}
