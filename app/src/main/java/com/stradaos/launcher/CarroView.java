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
        float sc = Math.min(getWidth() / W, getHeight() / H);
        c.save();
        c.translate((getWidth() - W * sc) / 2f, (getHeight() - H * sc) / 2f);
        c.scale(sc, sc);
        desenhar(c, giro, farol, seta != 0 && t < setaAte && (t / 380) % 2 == 0 ? seta : 0, true);
        c.restore();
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
        c.drawBitmap(rodas[quadro], RODA_X, RODA_Y, p);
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
