package com.stradaos.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/**
 * Corsário: el auto del perfil. Imágenes hechas de un modelo 3D del Corsa Sedan (pintado de cinza chumbo metálico,
 * vista de tres cuartos de frente): la carrocería con el hueco de las ruedas y 8 cuadros de las ruedas girando (45° cada
 * uno), que van debajo. Las ruedas giran con la velocidad del GPS; de noche se encienden faroles, milha y lanterna; la
 * seta parpadea cuando el GPS ve una curva. Abajo, un brillo del color de acento.
 *
 * Todo se dibuja en el cuadro de las imágenes (715 × 400); las ruedas van en (60, 135).
 */
final class CarroView extends View {

    static final float W = 715, H = 400, RODA_X = 60, RODA_Y = 135;
    // dónde están las luces en la imagen
    static final float[] FAROL_PERTO = {205, 251}, FAROL_LONGE = {36, 211}, MILHA = {172, 338}, LANTERNA = {688, 136};

    private static final android.graphics.ColorFilter RODA_ESCURA = new android.graphics.LightingColorFilter(0xFFB4B4B8, 0);
    private static Bitmap corpo;
    private static Bitmap[] rodas;

    int acento = 0xFFFF8A1F;
    private float kmh;
    private boolean farol;
    private int seta;                 // -1 izquierda (lado de cerca), 1 derecha (lado de lejos), 0 nada
    private long setaAte;
    private float giro;               // ángulo de las ruedas
    private long ultimo;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    CarroView(Context c) {
        super(c);
        setLayerType(LAYER_TYPE_SOFTWARE, null);      // BlurMaskFilter
        carregar(c);
        synchronized (VIVOS) { VIVOS.add(new java.lang.ref.WeakReference<CarroView>(this)); }
    }

    // ── en el inicio: todos los autos visibles siguen al GPS del inicio ──

    private static final java.util.ArrayList<java.lang.ref.WeakReference<CarroView>> VIVOS = new java.util.ArrayList<java.lang.ref.WeakReference<CarroView>>();
    private static float rumoAnt = -1;
    private static long rumoT;

    /** Cada lectura del GPS del inicio: velocidad (ruedas) y curvas (seta). */
    static void gps(android.location.Location l) {
        float kmh = l.hasSpeed() ? l.getSpeed() * 3.6f : 0;
        if (kmh < 2) kmh = 0;
        int seta = 0;
        if (l.hasBearing() && kmh > 8) {
            long t = System.currentTimeMillis();
            if (rumoAnt >= 0 && t - rumoT < 3000) {
                float d = l.getBearing() - rumoAnt;
                if (d > 180) d -= 360;
                if (d < -180) d += 360;
                float porS = d / Math.max(0.5f, (t - rumoT) / 1000f);
                if (Math.abs(porS) > 9) seta = porS > 0 ? 1 : -1;
            }
            rumoAnt = l.getBearing(); rumoT = t;
        }
        synchronized (VIVOS) {
            for (int i = VIVOS.size() - 1; i >= 0; i--) {
                CarroView v = VIVOS.get(i).get();
                if (v == null) { VIVOS.remove(i); continue; }
                v.velocidade(kmh);
                v.farol(noite());
                if (seta != 0) v.seta(seta);
            }
        }
    }

    // ── resumen del Diario debajo del auto, y el micrófono (en el inicio) ──

    private boolean resumo;
    private String linha;
    private long linhaEm;
    private final RectF mic = new RectF();

    void resumo(boolean on) {
        resumo = on;
        setClickable(on);
    }

    private String linha() {
        long t = SystemClock.uptimeMillis();
        if (linha != null && t - linhaEm < 30000) return linha;
        linhaEm = t;
        try {
            Context c = getContext();
            StringBuilder b = new StringBuilder();
            if (Diario.pendente(c) != null) b.append("Abastecimento pendente · toque no microfone");
            else {
                double aut = Diario.autonomia(c);
                if (!Double.isNaN(aut)) b.append("Autonomia ≈ ").append(Diario.num(aut, 0)).append(" km");
                Diario.Media m = Diario.media(c, Diario.ultimoCombustivel(c));
                if (!Double.isNaN(m.kmPorL)) b.append(b.length() > 0 ? "  ·  " : "").append(Diario.num(m.kmPorL, 1)).append(" km/L");
                if (b.length() == 0) b.append("Diário de Bordo");
            }
            linha = b.toString();
        } catch (Throwable e) { linha = ""; }
        return linha;
    }

    @Override public boolean onTouchEvent(android.view.MotionEvent e) {
        if (!resumo) return super.onTouchEvent(e);
        if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) return true;
        if (e.getAction() == android.view.MotionEvent.ACTION_UP) {
            boolean noMic = mic.width() > 0 && e.getX() >= mic.left - 20 && e.getX() <= mic.right + 20 && e.getY() >= mic.top - 20 && e.getY() <= mic.bottom + 20;
            try {
                getContext().startActivity(new android.content.Intent(getContext(), DiarioActivity.class)
                    .putExtra("ouvir", noMic).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Throwable ignored) { }
            linha = null;
            return true;
        }
        return super.onTouchEvent(e);
    }

    static synchronized void carregar(Context c) {
        if (corpo != null) return;
        try {
            corpo = BitmapFactory.decodeResource(c.getResources(), R.drawable.corsa_corpo);
            int[] ids = {R.drawable.corsa_roda_0, R.drawable.corsa_roda_1, R.drawable.corsa_roda_2, R.drawable.corsa_roda_3,
                R.drawable.corsa_roda_4, R.drawable.corsa_roda_5, R.drawable.corsa_roda_6, R.drawable.corsa_roda_7};
            Bitmap[] r = new Bitmap[ids.length];
            for (int i = 0; i < ids.length; i++) r[i] = BitmapFactory.decodeResource(c.getResources(), ids[i]);
            rodas = r;
        } catch (Throwable e) { corpo = null; rodas = null; }
    }

    void velocidade(float v) { kmh = Math.max(0, v); invalidate(); }
    void farol(boolean on) { farol = on; invalidate(); }
    /** dir: -1 / 1; dura unos segundos. */
    void seta(int dir) { seta = dir; setaAte = SystemClock.uptimeMillis() + 4000; invalidate(); }

    /** Farol: de 18 h a 6 h (el auto no tiene sensor). */
    static boolean noite() {
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return h >= 18 || h < 6;
    }

    @Override protected void onDraw(Canvas c) {
        long t = SystemClock.uptimeMillis();
        if (ultimo != 0) {
            float dt = Math.min(0.1f, (t - ultimo) / 1000f);
            // rueda de ~0,29 m de radio: ω = v / r (grados por segundo); arriba de ~25 km/h se ve borrosa igual
            giro = (giro + (kmh / 3.6f) / 0.29f * dt * 57.3f) % 360;
        }
        ultimo = t;
        float faixa = resumo ? Math.min(getHeight() * 0.27f, 40 * getResources().getDisplayMetrics().density) : 0;   // micrófono grande: se acierta andando
        float sc = Math.min(getWidth() / W, (getHeight() - faixa) / H);
        if (resumo) farol = noite();
        c.save();
        c.translate((getWidth() - W * sc) / 2f, (getHeight() - faixa - H * sc) / 2f);
        c.scale(sc, sc);
        desenhar(c, giro, farol, seta != 0 && t < setaAte && (t / 380) % 2 == 0 ? seta : 0, true);
        c.restore();
        if (resumo) desenharResumo(c, faixa);
        if (seta != 0 && t >= setaAte) seta = 0;
        if (kmh > 0.5f || seta != 0) postInvalidateOnAnimation();
    }

    void desenhar(Canvas c, float giro, boolean farol, int setaAcesa, boolean brilho) {
        p.reset(); p.setAntiAlias(true); p.setFilterBitmap(true);
        // brilho de acento e sombra embaixo
        if (brilho) {
            p.setColor(Aurora.a(acento, 0.42f));
            p.setMaskFilter(new BlurMaskFilter(26, BlurMaskFilter.Blur.NORMAL));
            Path g = new Path();
            g.moveTo(10, 330); g.lineTo(300, 395); g.lineTo(705, 280); g.lineTo(560, 250); g.close();
            c.drawPath(g, p);
        }
        p.setColor(0x99000000);
        p.setMaskFilter(new BlurMaskFilter(14, BlurMaskFilter.Blur.NORMAL));
        Path s = new Path();
        s.moveTo(30, 320); s.lineTo(290, 385); s.lineTo(690, 265); s.lineTo(560, 240); s.close();
        c.drawPath(s, p);
        p.setMaskFilter(null);

        // facho dos faróis no chão
        if (farol) {
            p.setShader(new RadialGradient(90, 370, 220, new int[]{0x55FFF3C4, 0x00FFF3C4}, null, Shader.TileMode.CLAMP));
            c.save(); c.rotate(18, 90, 370); c.scale(1f, 0.3f, 90, 370); c.drawCircle(90, 370, 220, p); c.restore();
            p.setShader(null);
        }

        if (corpo == null || rodas == null) return;
        int quadro = ((int) (giro / 45f)) & 7;
        p.setShader(null); p.setMaskFilter(null); p.setColor(0xFF000000);   // opaco: el color de la sombra dejaba el auto al 60 %
        p.setColorFilter(RODA_ESCURA);          // las llantas salían casi blancas: un poco más oscuras, como el gris de la lata
        c.drawBitmap(rodas[quadro], RODA_X, RODA_Y, p);
        p.setColorFilter(null);
        c.drawBitmap(corpo, 0, 0, p);

        if (farol) {
            luz(c, FAROL_PERTO, 0xEEFFF6DA, 34, 9);
            luz(c, FAROL_LONGE, 0xDDFFF6DA, 22, 6);
            luz(c, MILHA, 0xCCFFF3C8, 18, 5);
            luz(c, LANTERNA, 0xCCFF2A2A, 16, 4);
        }
        if (setaAcesa != 0) {
            int amb = 0xFFFFA51F;
            if (setaAcesa < 0) { luz(c, new float[]{FAROL_PERTO[0] + 22, FAROL_PERTO[1] - 4}, amb, 22, 6); luz(c, LANTERNA, amb, 16, 5); }
            else luz(c, new float[]{FAROL_LONGE[0] + 10, FAROL_LONGE[1]}, amb, 18, 5);
            // flecha em cima
            p.setColor(0xFFFFB238);
            Path a = new Path();
            float cx = W / 2, cy = 16, d = setaAcesa;
            a.moveTo(cx + 34 * d, cy); a.lineTo(cx + 10 * d, cy - 15); a.lineTo(cx + 10 * d, cy - 6); a.lineTo(cx - 34 * d, cy - 6);
            a.lineTo(cx - 34 * d, cy + 6); a.lineTo(cx + 10 * d, cy + 6); a.lineTo(cx + 10 * d, cy + 15); a.close();
            c.drawPath(a, p);
        }
    }

    private void desenharResumo(Canvas c, float faixa) {
        float d = getResources().getDisplayMetrics().density;
        float r = faixa * 0.5f;
        float cy = getHeight() - r - 1;
        // micrófono: círculo de acento a la derecha
        mic.set(getWidth() - 2 * r - 2, cy - r, getWidth() - 2, cy + r);
        p.reset(); p.setAntiAlias(true);
        p.setColor(acento);
        c.drawCircle(mic.centerX(), mic.centerY(), r, p);
        p.setColor(0xFF000000);
        float mx = mic.centerX(), my = mic.centerY(), u = r / 10f;
        c.drawRoundRect(new RectF(mx - 2.6f * u, my - 5.5f * u, mx + 2.6f * u, my + 1.5f * u), 2.6f * u, 2.6f * u, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.3f * u);
        c.drawArc(new RectF(mx - 4.2f * u, my - 3f * u, mx + 4.2f * u, my + 4f * u), 20, 140, false, p);
        c.drawLine(mx, my + 4f * u, mx, my + 6f * u, p);
        p.setStyle(Paint.Style.FILL);
        // texto
        p.setColor(0xE6FFFFFF);
        p.setTextSize(Math.min(r * 0.8f, 15 * d));
        p.setTypeface(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD));
        String s = linha();
        float maxW = mic.left - 8 * d;
        while (s.length() > 4 && p.measureText(s) > maxW) s = s.substring(0, s.length() - 2);
        c.drawText(s, 2 * d, cy + p.getTextSize() * 0.35f, p);
    }

    private void luz(Canvas c, float[] xy, int cor, float halo, float nucleo) {
        p.setShader(null);
        p.setColor(cor);
        p.setMaskFilter(new BlurMaskFilter(halo * 0.7f, BlurMaskFilter.Blur.NORMAL));
        c.drawCircle(xy[0], xy[1], halo, p);
        p.setMaskFilter(null);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(xy[0], xy[1], nucleo, p);
    }

    /** El auto quieto, de fondo transparente, para la foto de Tu vehículo (ya armado: carrocería con las ruedas). */
    static Bitmap foto(Context ctx, int acento) {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inScaled = false;
        o.inMutable = true;
        return BitmapFactory.decodeResource(ctx.getResources(), R.drawable.corsa_foto, o);
    }
}
