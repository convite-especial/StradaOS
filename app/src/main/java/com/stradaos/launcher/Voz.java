package com.stradaos.launcher;

import android.annotation.TargetApi;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Corsário: voz SIN internet con Vosk (Apache 2.0). El modelo pequeño en portugués (~31 MB) se baja una sola vez y queda
 * en la memoria de la app. Se escucha con un vocabulario cerrado (números, reais, litros, gasolina, etanol, sim, não…):
 * así acierta mucho más que libre y el modelo pequeño anda bien en una pantalla de carro.
 *
 * Android 5+ (la librería); en 4.x {@link #pode()} da false y la app sigue con el reconocedor del sistema, si hay.
 */
final class Voz {
    private Voz() { }

    static final String URL_MODELO = "https://alphacephei.com/vosk/models/vosk-model-small-pt-0.3.zip";
    static final String PASTA = "vosk-pt";

    interface Ouvinte {
        void parcial(String texto);
        void fim(String texto);          // "" si no se oyó nada
        void erro(String msg);
    }

    interface Progresso {
        void em(int pct);
        void fim(String erro);           // null = listo
    }

    static boolean pode() { return android.os.Build.VERSION.SDK_INT >= 21; }

    static File pasta(Context c) { return new File(c.getFilesDir(), PASTA); }

    static boolean temModelo(Context c) { return new File(pasta(c), "am/final.mdl").exists() || new File(pasta(c), "conf/model.conf").exists(); }

    private static volatile boolean baixando;

    static boolean baixando() { return baixando; }

    /** Baja y descomprime el modelo (en un hilo). */
    static void baixar(final Context c, final Progresso p) {
        if (baixando) return;
        baixando = true;
        final Handler ui = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() { public void run() {
            String erro = null;
            File tmp = new File(c.getFilesDir(), PASTA + ".tmp");
            try {
                apagar(tmp);
                HttpURLConnection h = (HttpURLConnection) new URL(URL_MODELO).openConnection();
                h.setConnectTimeout(15000);
                h.setReadTimeout(30000);
                h.setInstanceFollowRedirects(true);
                long total = h.getContentLength();
                InputStream in = new BufferedInputStream(h.getInputStream());
                final long[] lido = {0};
                InputStream contado = new java.io.FilterInputStream(in) {
                    int ult = -1;
                    @Override public int read(byte[] b, int o, int n) throws java.io.IOException {
                        int r = super.read(b, o, n);
                        if (r > 0) lido[0] += r;
                        return r;
                    }
                };
                ZipInputStream z = new ZipInputStream(contado);
                ZipEntry e;
                byte[] buf = new byte[64 * 1024];
                int ultPct = -1;
                while ((e = z.getNextEntry()) != null) {
                    String nome = e.getName();
                    int barra = nome.indexOf('/');
                    if (barra >= 0) nome = nome.substring(barra + 1);      // sin la carpeta de arriba del zip
                    if (nome.length() == 0 || nome.contains("..")) continue;
                    File f = new File(tmp, nome);
                    if (e.isDirectory()) { f.mkdirs(); continue; }
                    f.getParentFile().mkdirs();
                    FileOutputStream os = new FileOutputStream(f);
                    int r;
                    while ((r = z.read(buf)) > 0) {
                        os.write(buf, 0, r);
                        if (total > 0) {
                            final int pct = (int) (lido[0] * 100 / total);
                            if (pct != ultPct) { ultPct = pct; ui.post(new Runnable() { public void run() { p.em(pct); } }); }
                        }
                    }
                    os.close();
                }
                z.close();
                File dst = pasta(c);
                apagar(dst);
                if (!tmp.renameTo(dst)) throw new Exception("não deu para salvar");
                if (!temModelo(c)) throw new Exception("arquivo incompleto");
            } catch (Throwable t) {
                erro = t.getMessage() != null ? t.getMessage() : t.toString();
                apagar(tmp);
            }
            baixando = false;
            final String fe = erro;
            ui.post(new Runnable() { public void run() { p.fim(fe); } });
        }}, "voz-modelo").start();
    }

    static void apagar(File f) {
        if (f == null || !f.exists()) return;
        File[] fs = f.listFiles();
        if (fs != null) for (File x : fs) apagar(x);
        f.delete();
    }

    /** Lo que se puede decir (el modelo solo «oye» estas palabras). */
    static String gramatica() {
        String[] w = {"zero", "um", "uma", "dois", "duas", "três", "quatro", "cinco", "seis", "meia", "sete", "oito", "nove", "dez",
            "onze", "doze", "treze", "catorze", "quatorze", "quinze", "dezesseis", "dezessete", "dezoito", "dezenove", "vinte",
            "trinta", "quarenta", "cinquenta", "sessenta", "setenta", "oitenta", "noventa", "cem", "cento", "duzentos",
            "trezentos", "quatrocentos", "quinhentos", "seiscentos", "setecentos", "oitocentos", "novecentos", "mil",
            "e", "vírgula", "ponto", "reais", "real", "centavos", "litros", "litro", "o", "a", "de", "por",
            "gasolina", "aditivada", "comum", "etanol", "álcool", "abasteci", "coloquei", "enchi", "completei", "tanque",
            "cheio", "completo", "sim", "não", "isso", "cancela", "[unk]"};
        JSONArray a = new JSONArray();
        for (String s : w) a.put(s);
        return a.toString();
    }

    // ── escuchar ──

    private static Object modelo;     // org.vosk.Model (Object: que Android 4 no cargue la clase)
    private static Object servico;    // org.vosk.android.SpeechService

    static void ouvir(final Context c, final Ouvinte o) {
        if (!pode() || !temModelo(c)) { o.erro("sem modelo"); return; }
        final Handler ui = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() { public void run() {
            try { Impl.ouvir(c, o, ui); }
            catch (final Throwable t) { ui.post(new Runnable() { public void run() { o.erro(String.valueOf(t.getMessage())); } }); }
        }}, "voz").start();
    }

    static void parar() {
        try { if (servico != null) Impl.parar(); } catch (Throwable ignored) { }
    }

    /** Lo que usa Vosk, aparte: Android 4 nunca lo carga. */
    @TargetApi(21)
    private static final class Impl {
        static void ouvir(Context c, final Ouvinte o, final Handler ui) throws Exception {
            synchronized (Voz.class) {
                if (modelo == null) modelo = new org.vosk.Model(pasta(c).getAbsolutePath());
            }
            parar();
            org.vosk.Recognizer r = new org.vosk.Recognizer((org.vosk.Model) modelo, 16000f, gramatica());
            final org.vosk.android.SpeechService s = new org.vosk.android.SpeechService(r, 16000f);
            servico = s;
            final StringBuilder dito = new StringBuilder();
            final boolean[] feito = {false};
            s.startListening(new org.vosk.android.RecognitionListener() {
                public void onPartialResult(String j) { final String t = texto(j, "partial"); if (t.length() > 0) o.parcial(t); }
                public void onResult(String j) {
                    String t = texto(j, "text");
                    if (t.length() > 0) {
                        if (dito.length() > 0) dito.append(' ');
                        dito.append(t);
                        // una frase completa ya alcanza: se termina
                        if (feito[0]) return;
                        feito[0] = true;
                        final String fim = dito.toString();
                        parar();
                        o.fim(fim);
                    }
                }
                public void onFinalResult(String j) {
                    String t = texto(j, "text");
                    if (t.length() > 0) { if (dito.length() > 0) dito.append(' '); dito.append(t); }
                    if (feito[0]) return;
                    feito[0] = true;
                    final String fim = dito.toString();
                    parar();
                    o.fim(fim);
                }
                public void onError(Exception e) { if (feito[0]) return; feito[0] = true; parar(); o.erro(String.valueOf(e.getMessage())); }
                public void onTimeout() { if (feito[0]) return; feito[0] = true; final String fim = dito.toString(); parar(); o.fim(fim); }
            }, 10000);
        }

        static void parar() {
            Object s = servico;
            servico = null;
            if (s != null) {
                try { ((org.vosk.android.SpeechService) s).stop(); } catch (Throwable ignored) { }
                try { ((org.vosk.android.SpeechService) s).shutdown(); } catch (Throwable ignored) { }
            }
        }

        static String texto(String json, String k) {
            try { return new JSONObject(json).optString(k, "").replace("[unk]", "").trim(); } catch (Throwable e) { return ""; }
        }
    }
}
