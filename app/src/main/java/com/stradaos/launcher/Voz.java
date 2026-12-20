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

    /**
     * Voz natural sin internet: si está instalado un motor de voz neural (sherpa-onnx con Piper, SherpaTTS), StradaOS
     * habla con él aunque el sistema no deje elegirlo como predeterminado; si no, null = el motor del sistema.
     */
    static final String[] MOTORES = {"com.k2fsa.sherpa.onnx.tts.engine", "org.woheller69.ttsengine"};

    static String motor(Context c) {
        if (!Obd.prefs(c).getBoolean("voz_natural", true)) return null;
        for (String m : MOTORES) {
            try { c.getPackageManager().getPackageInfo(m, 0); return m; } catch (Throwable ignored) { }
        }
        return null;
    }

    static boolean pode() { return android.os.Build.VERSION.SDK_INT >= 21; }

    static File pasta(Context c) { return new File(c.getFilesDir(), PASTA); }

    static boolean temModelo(Context c) { return ehModelo(pasta(c)); }

    /** Formato nuevo (am/, conf/) o el viejo del modelo pt 0.3 (final.mdl y HCLr.fst sueltos). */
    static boolean ehModelo(File d) {
        return new File(d, "am/final.mdl").exists() || new File(d, "conf/model.conf").exists()
            || (new File(d, "final.mdl").exists() && new File(d, "HCLr.fst").exists());
    }

    private static volatile boolean baixando;

    static boolean baixando() { return baixando; }

    /** De dónde se baja: la copia en GitHub (más estable) y, si falla, el sitio de Vosk. */
    static final String[] FONTES = {
        "https://github.com/convite-especial/StradaOS/releases/download/voz-pt/vosk-model-small-pt-0.3.zip",
        URL_MODELO
    };

    /**
     * Baja el modelo (en un hilo): primero a un archivo (si se corta, sigue desde donde quedó, hasta 5 veces por
     * fuente), revisa que sea un zip completo y recién ahí lo descomprime.
     */
    static void baixar(final Context c, final Progresso p) {
        if (baixando) return;
        baixando = true;
        final Handler ui = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() { public void run() {
            String erro = null;
            File zip = new File(c.getFilesDir(), PASTA + ".zip.part");
            File tmp = new File(c.getFilesDir(), PASTA + ".tmp");
            try {
                String ult = null;
                boolean ok = false;
                for (String fonte : FONTES) {
                    zip.delete();
                    for (int tent = 0; tent < 5 && !ok; tent++) {
                        try {
                            baixarArquivo(fonte, zip, ui, p);
                            ok = zipValido(zip);
                            if (!ok) { ult = "o servidor não mandou o arquivo certo"; zip.delete(); break; }
                        } catch (Throwable t) {
                            ult = t.getMessage() != null ? t.getMessage() : t.toString();
                            try { Thread.sleep(2000L * (tent + 1)); } catch (InterruptedException ignored) { }
                        }
                    }
                    if (ok) break;
                }
                if (!ok) throw new Exception(ult != null ? ult : "não deu para baixar");
                apagar(tmp);
                descompactar(zip, tmp);
                File raiz = acharRaiz(tmp, 0);
                if (raiz == null) throw new Exception("arquivo incompleto");
                File dst = pasta(c);
                apagar(dst);
                if (!raiz.renameTo(dst)) throw new Exception("não deu para salvar");
                apagar(tmp);
                zip.delete();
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

    /** Baja a un archivo; si ya hay una parte, pide el resto (Range). */
    private static void baixarArquivo(String url, File dst, Handler ui, final Progresso p) throws Exception {
        long tem = dst.exists() ? dst.length() : 0;
        HttpURLConnection h = null;
        // GitHub manda a otro servidor: se siguen las redirecciones a mano (también entre dominios)
        for (int i = 0; i < 6; i++) {
            h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(20000);
            h.setReadTimeout(40000);
            h.setInstanceFollowRedirects(false);
            h.setRequestProperty("User-Agent", "StradaOS");
            if (tem > 0) h.setRequestProperty("Range", "bytes=" + tem + "-");
            int code = h.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = h.getHeaderField("Location");
                h.disconnect();
                if (loc == null) throw new Exception("redirecionamento sem destino");
                url = new URL(new URL(url), loc).toString();
                continue;
            }
            break;
        }
        int code = h.getResponseCode();
        if (code == 416) return;                          // ya estaba completo
        if (code != 200 && code != 206) throw new Exception("HTTP " + code);
        boolean continua = code == 206;
        if (!continua) tem = 0;
        long resto = h.getContentLength();
        final long total = resto > 0 ? tem + resto : -1;
        InputStream in = new BufferedInputStream(h.getInputStream());
        FileOutputStream os = new FileOutputStream(dst, continua);
        byte[] buf = new byte[64 * 1024];
        long lido = tem;
        int r, ultPct = -1;
        try {
            while ((r = in.read(buf)) > 0) {
                os.write(buf, 0, r);
                lido += r;
                if (total > 0) {
                    final int pct = (int) (lido * 100 / total);
                    if (pct != ultPct) { ultPct = pct; ui.post(new Runnable() { public void run() { p.em(pct); } }); }
                }
            }
        } finally {
            os.close();
            in.close();
            h.disconnect();
        }
        if (total > 0 && lido < total) throw new Exception("a conexão caiu");
    }

    /** Empieza con «PK» y se puede abrir como zip. */
    private static boolean zipValido(File f) {
        if (!f.exists() || f.length() < 1024 * 1024) return false;
        java.util.zip.ZipFile z = null;
        try {
            z = new java.util.zip.ZipFile(f);
            return z.size() > 0;
        } catch (Throwable t) {
            return false;
        } finally {
            try { if (z != null) z.close(); } catch (Throwable ignored) { }
        }
    }

    private static void descompactar(File zip, File dst) throws Exception {
        java.util.zip.ZipFile z = new java.util.zip.ZipFile(zip);
        try {
            java.util.Enumeration<? extends ZipEntry> en = z.entries();
            byte[] buf = new byte[64 * 1024];
            String base = dst.getCanonicalPath() + File.separator;
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                File f = new File(dst, e.getName());
                if (!f.getCanonicalPath().startsWith(base)) continue;
                if (e.isDirectory()) { f.mkdirs(); continue; }
                f.getParentFile().mkdirs();
                InputStream in = z.getInputStream(e);
                FileOutputStream os = new FileOutputStream(f);
                int r;
                try { while ((r = in.read(buf)) > 0) os.write(buf, 0, r); } finally { os.close(); in.close(); }
            }
        } finally { z.close(); }
    }

    /** La carpeta que tiene el modelo (con «am» o «conf»), esté donde esté dentro del zip. */
    private static File acharRaiz(File d, int nivel) {
        if (ehModelo(d)) return d;
        if (nivel > 3) return null;
        File[] l = d.listFiles();
        if (l == null) return null;
        for (File f : l) if (f.isDirectory()) { File r = acharRaiz(f, nivel + 1); if (r != null) return r; }
        return null;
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
