package com.stradaos.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Corsário: la pantalla del Diario de bordo. El auto dibujado (ruedas, farol y seta), el consumo y la autonomía, y el
 * botón grande del micrófono: «abasteci cem reais, gasolina a seis e vinte» y listo. Sin internet, si el reconocedor
 * de voz no está disponible, el abastecimiento queda pendiente (con el km y la hora) y se completa después.
 *
 * Extra «perguntar»: abre ya preguntando (lo usa el aviso de «¿Abasteció?» al salir de una gasolinera).
 */
public class DiarioActivity extends Activity implements TextToSpeech.OnInitListener {

    static final int BG = 0xFF0D0B08, PANEL = 0xFF15110C, EDGE = 0xFF2A2218, GOLD = 0xFFC9A45C, TEXT = 0xFFF1E6D2, DIM = 0xFF9C8F7A;
    static final int VOZ = 41;

    private float u = 1f;
    private int acento;
    private CarroView carro;
    private TextView tAuto, tGas, tEt, tOdo, tCompensa, tPend;
    private LinearLayout lista;
    private TextToSpeech tts;
    private boolean ttsOk;
    private LocationManager lm;
    private float rumoAnt = -1;
    private long rumoT;
    private final Handler h = new Handler();
    /** El que se está completando (pendiente o nuevo). */
    private Diario.Entrada atual;
    /** Abierto solo por el aviso de la gasolinera: al terminar se cierra y vuelve a lo de antes (Android Auto, mapa). */
    private boolean daPergunta;
    private String posto;

    static int acento(Context c) { return Obd.prefs(c).getInt("corsario_acento", 0xFFFF8A1F); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        I18n.init(this, Obd.prefs(this));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        DisplayMetrics dm = getResources().getDisplayMetrics();
        u = Math.min(dm.widthPixels / 1280f, dm.heightPixels / 720f) * 1.0f;
        if (u <= 0) u = 1;
        acento = acento(this);
        tts = new TextToSpeech(this, this, Voz.motor(this));
        build();
        lerPergunta(getIntent());
        if (!daPergunta && getIntent() != null && getIntent().getBooleanExtra("ouvir", false))
            h.postDelayed(new Runnable() { public void run() { atual = null; ouvir(); } }, 500);
        if (daPergunta)
            h.postDelayed(new Runnable() { public void run() { falar("Abasteceu? Quanto?"); h.postDelayed(new Runnable() { public void run() { ouvir(); } }, 1800); } }, 600);
    }

    private void lerPergunta(Intent i) {
        daPergunta = i != null && i.getBooleanExtra("perguntar", false);
        posto = i != null ? i.getStringExtra("posto") : null;
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        lerPergunta(i);
        if (!daPergunta && i.getBooleanExtra("ouvir", false)) h.postDelayed(new Runnable() { public void run() { atual = null; ouvir(); } }, 400);
        if (daPergunta) h.postDelayed(new Runnable() { public void run() { falar("Abasteceu? Quanto?"); h.postDelayed(new Runnable() { public void run() { ouvir(); } }, 1800); } }, 400);
    }

    /** Tras contestar al aviso de la gasolinera, se cierra solo. */
    private void fimPergunta() {
        if (!daPergunta) return;
        daPergunta = false;
        h.postDelayed(new Runnable() { public void run() { finish(); } }, 6000);
    }

    @Override public void onInit(int status) {
        if (status == TextToSpeech.SUCCESS) {
            try { tts.setLanguage(new Locale("pt", "BR")); } catch (Throwable ignored) { }
            ttsOk = true;
        }
    }

    @Override protected void onResume() {
        super.onResume();
        atualizar();
        carro.farol(CarroView.noite());
        try {
            lm = (LocationManager) getSystemService(LOCATION_SERVICE);
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, gps);
        } catch (Throwable ignored) { }
    }

    @Override protected void onPause() {
        Voz.parar();
        if (tOuvindo != null) tOuvindo.setVisibility(View.GONE);
        try { if (lm != null) lm.removeUpdates(gps); } catch (Throwable ignored) { }
        super.onPause();
    }

    @Override protected void onDestroy() {
        try { tts.shutdown(); } catch (Throwable ignored) { }
        super.onDestroy();
    }

    private final LocationListener gps = new LocationListener() {
        public void onLocationChanged(Location l) {
            float kmh = l.hasSpeed() ? l.getSpeed() * 3.6f : 0;
            carro.velocidade(kmh < 2 ? 0 : kmh);
            carro.farol(CarroView.noite());
            // curva: el rumbo cambia más de 9°/s andando → la seta de ese lado
            if (l.hasBearing() && kmh > 8) {
                long t = System.currentTimeMillis();
                if (rumoAnt >= 0 && t - rumoT < 3000) {
                    float d = l.getBearing() - rumoAnt;
                    if (d > 180) d -= 360;
                    if (d < -180) d += 360;
                    float porS = d / Math.max(0.5f, (t - rumoT) / 1000f);
                    if (Math.abs(porS) > 9) carro.seta(porS > 0 ? 1 : -1);
                }
                rumoAnt = l.getBearing(); rumoT = t;
            }
        }
        public void onStatusChanged(String p, int s, Bundle b) { }
        public void onProviderEnabled(String p) { }
        public void onProviderDisabled(String p) { }
    };

    // ───────────────────────── la pantalla ─────────────────────────

    private int px(float v) { return Math.round(v * u); }

    private TextView tv(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sp * u * 1.25f);
        t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif-condensed", bold ? Typeface.BOLD : Typeface.NORMAL));
        return t;
    }

    private GradientDrawable painel(int cor, int borda, float raio) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(cor);
        g.setCornerRadius(raio * u);
        g.setStroke(Math.max(1, px(1.5f)), borda);
        return g;
    }

    private void build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(24), px(14), px(24), px(14));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // barra de arriba
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView voltar = tv("‹  Voltar", 20, DIM, true);
        voltar.setPadding(px(4), px(6), px(24), px(6));
        voltar.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { finish(); } });
        top.addView(voltar);
        TextView tit = tv("DIÁRIO DE BORDO", 24, GOLD, true);
        tit.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        if (android.os.Build.VERSION.SDK_INT >= 21) tit.setLetterSpacing(0.18f);
        top.addView(tit, new LinearLayout.LayoutParams(0, -2, 1));
        TextView cfg = tv("Tanque: " + Diario.num(Diario.tanque(this), 0) + " L", 16, DIM, false);
        cfg.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { perguntarTanque(); } });
        cfg.setPadding(px(16), px(6), px(4), px(6));
        top.addView(cfg);
        col.addView(top);

        LinearLayout corpo = new LinearLayout(this);
        col.addView(corpo, new LinearLayout.LayoutParams(-1, 0, 1));

        // esquerda: o carro e os números
        LinearLayout esq = new LinearLayout(this);
        esq.setOrientation(LinearLayout.VERTICAL);
        corpo.addView(esq, new LinearLayout.LayoutParams(0, -1, 1.15f));
        carro = new CarroView(this);
        carro.acento = acento;
        carro.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { menuCarro(); return true; } });
        esq.addView(carro, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout nums = new LinearLayout(this);
        nums.setBaselineAligned(false);
        esq.addView(nums, new LinearLayout.LayoutParams(-1, -2));
        tAuto = caixa(nums, "AUTONOMIA");
        tGas = caixa(nums, "GASOLINA");
        tEt = caixa(nums, "ETANOL");
        tOdo = tv("", 15, DIM, false);
        tOdo.setPadding(px(6), px(10), 0, 0);
        tOdo.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { perguntarKm(); } });
        esq.addView(tOdo);

        // direita: microfone, pendente, compensa, lista
        LinearLayout dir = new LinearLayout(this);
        dir.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(0, -1, 1);
        dl.leftMargin = px(22);
        corpo.addView(dir, dl);

        TextView mic = tv("🎤  FALAR ABASTECIMENTO", 22, Color.BLACK, true);
        mic.setGravity(Gravity.CENTER);
        GradientDrawable mg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{clarear(acento, 0.25f), acento});
        mg.setCornerRadius(18 * u);
        mic.setBackground(mg);
        mic.setPadding(px(10), px(22), px(10), px(22));
        mic.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { atual = null; ouvir(); } });
        dir.addView(mic, new LinearLayout.LayoutParams(-1, -2));
        TextView dica = tv("Ex.: «abasteci cem reais, gasolina a seis e vinte» · «enchi o tanque, quarenta litros de etanol a quatro e trinta»", 14, DIM, false);
        dica.setPadding(px(4), px(8), px(4), px(4));
        dir.addView(dica);
        TextView dig = tv("⌨  Digitar", 16, GOLD, true);
        dig.setPadding(px(4), px(4), px(4), px(10));
        dig.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { atual = null; digitar(); } });
        dir.addView(dig);

        tPend = tv("", 17, Color.BLACK, true);
        tPend.setBackground(painel(0xFFFFB238, 0xFFFFB238, 12));
        tPend.setPadding(px(14), px(10), px(14), px(10));
        tPend.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { atual = Diario.pendente(DiarioActivity.this); ouvir(); } });
        dir.addView(tPend, new LinearLayout.LayoutParams(-1, -2));

        tCompensa = tv("", 16, TEXT, false);
        tCompensa.setBackground(painel(PANEL, EDGE, 12));
        tCompensa.setPadding(px(14), px(10), px(14), px(10));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
        cl.topMargin = px(8);
        dir.addView(tCompensa, cl);

        ScrollView sv = new ScrollView(this);
        lista = new LinearLayout(this);
        lista.setOrientation(LinearLayout.VERTICAL);
        sv.addView(lista);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, 0, 1);
        sl.topMargin = px(8);
        dir.addView(sv, sl);

        tOuvindo = tv("", 26, Color.WHITE, true);
        tOuvindo.setGravity(Gravity.CENTER);
        tOuvindo.setBackgroundColor(0xE6000000);
        tOuvindo.setVisibility(View.GONE);
        tOuvindo.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { /* tapa la pantalla mientras escucha */ } });
        root.addView(tOuvindo, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
    }

    private TextView caixa(LinearLayout pai, String rotulo) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(painel(PANEL, EDGE, 14));
        c.setPadding(px(14), px(10), px(14), px(12));
        TextView r = tv(rotulo, 13, GOLD, true);
        if (android.os.Build.VERSION.SDK_INT >= 21) r.setLetterSpacing(0.15f);
        c.addView(r);
        TextView v = tv("—", 26, TEXT, true);
        c.addView(v);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.rightMargin = px(10);
        pai.addView(c, lp);
        return v;
    }

    private void atualizar() {
        double aut = Diario.autonomia(this);
        tAuto.setText(Double.isNaN(aut) ? "—" : "≈ " + Diario.num(aut, 0) + " km");
        tAuto.setTextColor(!Double.isNaN(aut) && aut < 60 ? 0xFFFF5A3C : TEXT);
        Diario.Media g = Diario.media(this, "gasolina"), e = Diario.media(this, "etanol");
        tGas.setText(fmtMedia(g));
        tEt.setText(fmtMedia(e));
        float odo = Diario.odometro(this);
        tOdo.setText(Float.isNaN(odo) ? "Toque aqui para escrever o km do painel (uma vez só): sem ele não dá para calcular o consumo"
            : "Hodômetro ≈ " + Diario.num(odo, 0) + " km (GPS) · toque para corrigir");

        Diario.Entrada p = Diario.pendente(this);
        tPend.setVisibility(p == null ? View.GONE : View.VISIBLE);
        if (p != null) tPend.setText("⛽  Abastecimento pendente de " + data(p.quando) + " — toque e fale quanto foi");

        double pg = Diario.ultimoPreco(this, "gasolina"), pe = Diario.ultimoPreco(this, "etanol");
        String cmp = Diario.compensaEtanol(this, pg, pe);
        tCompensa.setText(cmp != null ? "⚖  " + cmp
            : "⚖  Compensa etanol? Fale o preço dos dois quando abastecer, ou toque aqui para comparar agora.");
        tCompensa.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { comparar(); } });

        lista.removeAllViews();
        List<Diario.Entrada> l = Diario.todas(this);
        if (l.isEmpty()) {
            TextView t = tv("Nenhum abastecimento ainda. Na próxima vez, toque no microfone e fale.", 16, DIM, false);
            t.setPadding(px(6), px(14), px(6), px(6));
            lista.addView(t);
        }
        for (final Diario.Entrada x : l) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.VERTICAL);
            r.setBackground(painel(PANEL, x.pendente ? 0xFFFFB238 : EDGE, 12));
            r.setPadding(px(14), px(8), px(14), px(8));
            String l1 = data(x.quando) + (x.posto != null && x.posto.length() > 0 ? " · " + x.posto : "") + (x.combustivel != null ? " · " + x.combustivel : "") + (x.cheio ? " · tanque cheio" : "")
                + (x.pendente ? " · PENDENTE" : "");
            r.addView(tv(l1, 14, x.pendente ? 0xFFFFB238 : GOLD, true));
            String l2 = (Double.isNaN(x.valor) ? "" : Fala.reais(x.valor) + "   ")
                + (Double.isNaN(x.litros) ? "" : Diario.num(x.litros, 2) + " L   ")
                + (Double.isNaN(x.preco) ? "" : "R$ " + Diario.num(x.preco, 2) + "/L   ")
                + (Float.isNaN(x.km) ? "" : Diario.num(x.km, 0) + " km");
            r.addView(tv(l2.length() > 0 ? l2 : "toque para completar", 17, TEXT, false));
            r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { menuEntrada(x); } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = px(6);
            lista.addView(r, lp);
        }
    }

    private static String fmtMedia(Diario.Media m) {
        if (Double.isNaN(m.kmPorL)) return "—";
        return Diario.num(m.kmPorL, 1) + " km/L" + (Double.isNaN(m.reaisPorKm) ? "" : "\nR$ " + Diario.num(m.reaisPorKm, 2) + "/km");
    }

    private static String data(long t) { return new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date(t)); }

    // ───────────────────────── voz ─────────────────────────

    void falar(String s) {
        if (!ttsOk) return;
        try {
            if (android.os.Build.VERSION.SDK_INT >= 21) tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "diario");
            else tts.speak(s, TextToSpeech.QUEUE_FLUSH, null);
        } catch (Throwable ignored) { }
    }

    static final int REQ_MIC = 51;
    private TextView tOuvindo;

    private void ouvir() {
        // 1) voz sin internet (Vosk), si la pantalla la puede usar
        if (Voz.pode()) {
            if (android.os.Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_MIC);
                return;
            }
            if (Voz.temModelo(this)) { ouvirOffline(); return; }
            if (!daPergunta) { oferecerModelo(); return; }
        }
        // 2) el reconocedor del sistema (Google), si hay
        sistema();
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        if (req != REQ_MIC) return;
        if (res.length > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) ouvir();
        else Toast.makeText(this, "Sem permissão do microfone não dá para ouvir. Pode digitar.", Toast.LENGTH_LONG).show();
    }

    private void ouvirOffline() {
        tOuvindo.setText("🎤  Pode falar…\nex.: cem reais, gasolina a seis e vinte");
        tOuvindo.setVisibility(View.VISIBLE);
        Voz.ouvir(this, new Voz.Ouvinte() {
            public void parcial(String t) { tOuvindo.setText("🎤  " + t); }
            public void fim(String t) {
                tOuvindo.setVisibility(View.GONE);
                if (t == null || t.trim().length() == 0) {
                    guardarPendente();
                    falar("Não ouvi nada. Ficou pendente: toque no microfone e fale de novo.");
                    atualizar();
                    fimPergunta();
                    return;
                }
                processar(Fala.entender(t));
            }
            public void erro(String m) {
                tOuvindo.setVisibility(View.GONE);
                Toast.makeText(DiarioActivity.this, "Erro na voz offline: " + m, Toast.LENGTH_LONG).show();
                sistema();
            }
        });
    }

    /** Baja una vez el paquete de voz en portugués. */
    private void oferecerModelo() {
        new AlertDialog.Builder(this).setTitle("Voz sem internet")
            .setMessage("Para entender o que você fala sem internet, o app precisa baixar uma vez o pacote de voz em português (uns 31 MB). "
                + "Depois funciona sempre, até no Paraguai.\n\nConecte a multimídia num Wi-Fi (ou no roteador do celular) e toque em Baixar.")
            .setPositiveButton("Baixar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { baixarModelo(); } })
            .setNegativeButton("Agora não", null).show();
    }

    private void baixarModelo() {
        tOuvindo.setText("Baixando a voz offline… 0%");
        tOuvindo.setVisibility(View.VISIBLE);
        Voz.baixar(this, new Voz.Progresso() {
            public void em(int pct) { tOuvindo.setText("Baixando a voz offline… " + pct + "%"); }
            public void fim(String erro) {
                tOuvindo.setVisibility(View.GONE);
                if (erro != null) {
                    new AlertDialog.Builder(DiarioActivity.this).setTitle("Não deu para baixar")
                        .setMessage("Confira se a multimídia está na internet e tente de novo.\n\n(" + erro + ")")
                        .setPositiveButton("Tentar de novo", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { baixarModelo(); } })
                        .setNegativeButton("Cancelar", null).show();
                    return;
                }
                falar("Pronto. Agora eu entendo você sem internet.");
                Toast.makeText(DiarioActivity.this, "Voz offline pronta!", Toast.LENGTH_LONG).show();
            }
        });
    }

    private void sistema() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR");
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, "Quanto abasteceu?");
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
        i.putExtra("android.speech.extra.PREFER_OFFLINE", true);
        try { startActivityForResult(i, VOZ); }
        catch (ActivityNotFoundException e) { semVoz(); }
        catch (Throwable e) { semVoz(); }
    }


    /** Sin reconocedor: queda pendiente y se puede escribir. */
    private void semVoz() {
        guardarPendente();
        Toast.makeText(this, "Sem reconhecimento de voz agora: ficou pendente. Pode digitar ou falar depois.", Toast.LENGTH_LONG).show();
        if (daPergunta) { falar("Ficou anotado como pendente. Depois você me fala o valor."); fimPergunta(); atualizar(); return; }
        if (Voz.pode() && !Voz.temModelo(this)) { oferecerModelo(); return; }
        digitar();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != VOZ) return;
        ArrayList<String> r = data != null ? data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS) : null;
        if (res != RESULT_OK || r == null || r.isEmpty()) {
            // sin internet el reconocedor de Google suele fallar aquí
            guardarPendente();
            if (daPergunta) falar("Ficou anotado como pendente. Depois você me fala o valor.");
            fimPergunta();
            atualizar();
            return;
        }
        // de las opciones del reconocedor, la primera que tenga un valor
        Fala.Abastecimento melhor = null;
        for (String s : r) {
            Fala.Abastecimento a = Fala.entender(s);
            if (a.util()) { melhor = a; break; }
            if (melhor == null) melhor = a;
        }
        processar(melhor);
    }

    private void processar(Fala.Abastecimento a) {
        if (a == null) return;
        if (Boolean.FALSE.equals(a.resposta)) {
            // «não»: no abasteció. Si era un pendiente, se borra.
            if (atual != null && atual.pendente) Diario.apagar(this, atual);
            falar("Tudo bem.");
            atual = null; atualizar();
            fimPergunta();
            return;
        }
        if (!a.util()) {
            guardarPendente();
            falar("Não entendi o valor. Ficou pendente: toque no microfone e fale de novo, por exemplo: cem reais, a seis e vinte.");
            atualizar();
            fimPergunta();
            return;
        }
        boolean novo = atual == null;
        Diario.Entrada e = novo ? Diario.nova(this) : atual;
        Diario.Entrada velha = atual;
        e.aplicar(a);
        if (e.posto == null && posto != null && posto.length() > 0) e.posto = posto;
        if (e.combustivel == null) e.combustivel = Diario.ultimoCombustivel(this);
        if (novo) Diario.adicionar(this, e); else Diario.substituir(this, velha, e);
        atual = null;
        String fala = Fala.confirmacao(a);
        double aut = Diario.autonomia(this);
        if (!Double.isNaN(aut)) fala += " Autonomia de uns " + Math.round(aut / 10) * 10 + " quilômetros.";
        falar(fala);
        Toast.makeText(this, fala, Toast.LENGTH_LONG).show();
        atualizar();
        fimPergunta();
    }

    private void guardarPendente() {
        if (atual != null) return;                 // ya existe
        Diario.Entrada p = Diario.pendente(this);
        if (p != null && System.currentTimeMillis() - p.quando < 3600000L) { atual = p; return; }
        Diario.Entrada e = Diario.nova(this);
        e.pendente = true;
        if (posto != null && posto.length() > 0) e.posto = posto;
        Diario.adicionar(this, e);
        atual = e;
    }

    // ───────────────────────── a mano ─────────────────────────

    private void digitar() {
        final EditText et = new EditText(this);
        et.setHint("100 reais gasolina 6,20  ·  ou  40 litros etanol 4,39");
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this).setTitle("Abastecimento").setView(et)
            .setPositiveButton("Salvar", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                processar(Fala.entender(et.getText().toString()));
            }})
            .setNegativeButton("Cancelar", null).show();
    }

    private void menuEntrada(final Diario.Entrada x) {
        String[] op = {"Falar de novo (corrigir)", "Digitar (corrigir)", x.cheio ? "Não foi tanque cheio" : "Foi tanque cheio",
            "gasolina".equals(x.combustivel) ? "Era etanol" : "Era gasolina", "Apagar"};
        new AlertDialog.Builder(this).setTitle(data(x.quando)).setItems(op, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                if (w == 0) { atual = x; ouvir(); }
                else if (w == 1) { atual = x; digitar(); }
                else if (w == 2) { Diario.Entrada n = copia(x); n.cheio = !x.cheio; Diario.substituir(DiarioActivity.this, x, n); atualizar(); }
                else if (w == 3) { Diario.Entrada n = copia(x); n.combustivel = "gasolina".equals(x.combustivel) ? "etanol" : "gasolina"; Diario.substituir(DiarioActivity.this, x, n); atualizar(); }
                else { Diario.apagar(DiarioActivity.this, x); atualizar(); }
            }}).show();
    }

    private static Diario.Entrada copia(Diario.Entrada x) {
        try { return Diario.Entrada.of(x.json()); } catch (Throwable e) { return x; }
    }

    private void perguntarTanque() {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setText(Diario.num(Diario.tanque(this), 0));
        new AlertDialog.Builder(this).setTitle("Capacidade do tanque (litros)").setView(et)
            .setPositiveButton("OK", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                try { Obd.prefs(DiarioActivity.this).edit().putFloat(Diario.TANK, Float.parseFloat(et.getText().toString())).apply(); } catch (Throwable ignored) { }
                build(); atualizar();
            }}).setNegativeButton("Cancelar", null).show();
    }

    private void perguntarKm() {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        float o = Diario.odometro(this);
        if (!Float.isNaN(o)) et.setText(String.valueOf(Math.round(o)));
        new AlertDialog.Builder(this).setTitle("Km do painel do carro").setView(et)
            .setPositiveButton("OK", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                try {
                    float km = Float.parseFloat(et.getText().toString());
                    Obd.prefs(DiarioActivity.this).edit().putFloat("odo_base_km", km).putFloat("odo_gps_m", 0).apply();
                } catch (Throwable ignored) { }
                atualizar();
            }}).setNegativeButton("Cancelar", null).show();
    }

    private void comparar() {
        final EditText g = new EditText(this), e = new EditText(this);
        g.setHint("Gasolina (ex.: 6,20)"); e.setHint("Etanol (ex.: 4,39)");
        g.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(px(20), px(8), px(20), 0);
        l.addView(g); l.addView(e);
        new AlertDialog.Builder(this).setTitle("Compensa etanol?").setView(l)
            .setPositiveButton("Calcular", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) {
                try {
                    double pg = Double.parseDouble(g.getText().toString().replace(',', '.'));
                    double pe = Double.parseDouble(e.getText().toString().replace(',', '.'));
                    String r = Diario.compensaEtanol(DiarioActivity.this, pg, pe);
                    if (r != null) { tCompensa.setText("⚖  " + r); falar(r); }
                } catch (Throwable ignored) { }
            }}).setNegativeButton("Cancelar", null).show();
    }

    private void menuCarro() {
        new AlertDialog.Builder(this).setTitle("Seu carro")
            .setItems(new String[]{"Usar o carro como foto de «Seu veículo»"}, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int w) {
                try {
                    CarPhoto.save(DiarioActivity.this, CarroView.foto(DiarioActivity.this, acento));
                    Obd.prefs(DiarioActivity.this).edit().putBoolean("corsario_foto_nova", true).apply();
                    Toast.makeText(DiarioActivity.this, "Pronto: o carro virou a foto do seu veículo", Toast.LENGTH_LONG).show();
                } catch (Throwable e) {
                    Toast.makeText(DiarioActivity.this, "Não deu para salvar a foto", Toast.LENGTH_LONG).show();
                }
            }}).show();
    }

    static int clarear(int c, float f) {
        return Color.rgb(Color.red(c) + (int) ((255 - Color.red(c)) * f), Color.green(c) + (int) ((255 - Color.green(c)) * f),
            Color.blue(c) + (int) ((255 - Color.blue(c)) * f));
    }
}
