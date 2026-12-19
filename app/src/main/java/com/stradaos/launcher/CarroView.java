package com.stradaos.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/**
 * Corsário: el auto del perfil, dibujado (un sedán compacto de tres volúmenes visto de lado, dibujo propio). Las ruedas
 * giran con la velocidad del GPS, el farol se enciende de noche y la seta parpadea cuando el GPS ve una curva. Abajo,
 * un brillo del color de acento.
 */
final class CarroView extends View {

    /** Chumbo (grafito). */
    static final int CHUMBO = 0xFF555A61;

    int cor = CHUMBO, acento = 0xFFFF8A1F;
    private float kmh;
    private boolean farol;
    private int seta;                 // -1 izquierda, 1 derecha, 0 nada
    private long setaAte;
    private float giro;               // ángulo de las ruedas
    private long ultimo;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path corpo = new Path(), vidro = new Path();

    CarroView(Context c) {
        super(c);
        setLayerType(LAYER_TYPE_SOFTWARE, null);      // BlurMaskFilter
        montar();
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

    // ── el dibujo, en un cuadro de 1000 × 340 (de frente a la derecha) ──
    static final float W = 1000, H = 340, RODA_Y = 262, RODA_R = 64, ARCO_R = 76, RODA_T = 205, RODA_D = 795;

    private void montar() {
        Path b = corpo;
        b.moveTo(24, 254);
        b.lineTo(12, 196);
        b.quadTo(14, 168, 40, 158);           // tampa do porta-malas
        b.lineTo(205, 144);
        b.lineTo(258, 140);
        b.quadTo(296, 80, 352, 52);           // vidro traseiro
        b.quadTo(450, 40, 560, 46);           // teto
        b.quadTo(622, 72, 702, 136);          // para-brisa
        b.quadTo(800, 146, 900, 162);         // capô
        b.quadTo(968, 170, 982, 190);
        b.lineTo(992, 222);
        b.quadTo(992, 252, 968, 256);
        b.lineTo(RODA_D + ARCO_R + 6, 256);
        b.arcTo(new RectF(RODA_D - ARCO_R, RODA_Y - ARCO_R, RODA_D + ARCO_R, RODA_Y + ARCO_R), 0, -180, false);
        b.lineTo(RODA_T + ARCO_R, 256);
        b.arcTo(new RectF(RODA_T - ARCO_R, RODA_Y - ARCO_R, RODA_T + ARCO_R, RODA_Y + ARCO_R), 0, -180, false);
        b.close();

        Path v = vidro;
        v.moveTo(275, 138);
        v.quadTo(310, 86, 358, 62);
        v.quadTo(450, 52, 548, 56);
        v.quadTo(606, 80, 676, 136);
        v.close();
    }

    @Override protected void onDraw(Canvas c) {
        long t = SystemClock.uptimeMillis();
        if (ultimo != 0) {
            float dt = Math.min(0.1f, (t - ultimo) / 1000f);
            // rueda de ~0,29 m de radio: ω = v / r
            giro = (giro + (kmh / 3.6f) / 0.29f * dt * 57.3f) % 360;
        }
        ultimo = t;
        float sc = Math.min(getWidth() / W, getHeight() / (H + 30));
        c.save();
        c.translate((getWidth() - W * sc) / 2f, (getHeight() - (H + 30) * sc) / 2f);
        c.scale(sc, sc);
        desenhar(c, giro, farol, seta != 0 && t < setaAte && (t / 380) % 2 == 0 ? seta : 0, true);
        c.restore();
        if (seta != 0 && t >= setaAte) seta = 0;
        if (kmh > 0.5f || seta != 0) postInvalidateOnAnimation();
    }

    void desenhar(Canvas c, float giro, boolean farol, int setaAcesa, boolean brilho) {
        // sombra e brilho de acento embaixo
        p.reset(); p.setAntiAlias(true);
        if (brilho) {
            p.setShader(new RadialGradient(500, 300, 520, new int[]{Aurora.a(acento, 0.55f), Aurora.a(acento, 0f)}, null, Shader.TileMode.CLAMP));
            c.save(); c.scale(1f, 0.12f, 500, 300); c.drawCircle(500, 300, 520, p); c.restore();
            p.setShader(null);
        }
        p.setColor(0x99000000);
        p.setMaskFilter(new BlurMaskFilter(14, BlurMaskFilter.Blur.NORMAL));
        c.drawOval(new RectF(40, 300, 960, 330), p);
        p.setMaskFilter(null);

        // farol: o facho na frente
        if (farol) {
            p.setShader(new LinearGradient(985, 190, 1000 + 260, 230, new int[]{0xCCFFF3C4, 0x00FFF3C4}, null, Shader.TileMode.CLAMP));
            Path f = new Path(); f.moveTo(984, 178); f.lineTo(1000 + 300, 150); f.lineTo(1000 + 300, 290); f.lineTo(984, 206); f.close();
            c.drawPath(f, p);
            p.setShader(null);
        }

        // carroceria com reflexo
        p.setShader(new LinearGradient(0, 60, 0, 260,
            new int[]{clarear(cor, 0.45f), clarear(cor, 0.12f), cor, escurecer(cor, 0.45f)},
            new float[]{0f, 0.35f, 0.62f, 1f}, Shader.TileMode.CLAMP));
        c.drawPath(corpo, p);
        p.setShader(null);
        // vincos laterais
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.5f);
        p.setColor(Aurora.a(Color.WHITE, 0.22f));
        c.drawLine(30, 186, 980, 194, p);
        p.setColor(Aurora.a(Color.BLACK, 0.35f));
        c.drawLine(30, 190, 980, 198, p);
        // portas
        p.setColor(Aurora.a(Color.BLACK, 0.45f)); p.setStrokeWidth(2f);
        c.drawLine(470, 60, 468, 248, p);
        c.drawLine(682, 140, 700, 244, p);
        c.drawLine(286, 142, 290, 240, p);
        p.setStyle(Paint.Style.FILL);
        // maçanetas
        p.setColor(escurecer(cor, 0.5f));
        c.drawRoundRect(new RectF(420, 158, 452, 166), 4, 4, p);
        c.drawRoundRect(new RectF(632, 158, 664, 166), 4, 4, p);
        // frisos pretos (para-choques e soleira)
        p.setColor(0xFF1C1D20);
        c.drawRoundRect(new RectF(8, 214, 70, 236), 6, 6, p);
        c.drawRoundRect(new RectF(930, 220, 994, 240), 6, 6, p);
        c.drawRect(RODA_T + ARCO_R + 4, 246, RODA_D - ARCO_R - 4, 256, p);

        // vidros
        p.setShader(new LinearGradient(0, 64, 0, 140, new int[]{0xFF3A4350, 0xFF15181D}, null, Shader.TileMode.CLAMP));
        c.drawPath(vidro, p);
        p.setShader(null);
        p.setColor(Aurora.a(Color.WHITE, 0.10f));
        Path rf = new Path(); rf.moveTo(380, 62); rf.lineTo(440, 58); rf.lineTo(400, 136); rf.lineTo(340, 136); rf.close();
        c.drawPath(rf, p);
        p.setColor(escurecer(cor, 0.35f));
        c.drawRect(462, 52, 478, 138, p);    // coluna B
        // retrovisor
        p.setColor(escurecer(cor, 0.2f));
        c.drawRoundRect(new RectF(664, 118, 700, 140), 8, 8, p);

        // farol dianteiro
        p.setColor(farol ? 0xFFFFF6D8 : 0xFFB9C2CC);
        Path fd = new Path(); fd.moveTo(940, 170); fd.lineTo(980, 182); fd.lineTo(986, 202); fd.lineTo(944, 196); fd.close();
        c.drawPath(fd, p);
        if (farol) {
            p.setColor(0xAAFFF0B0); p.setMaskFilter(new BlurMaskFilter(18, BlurMaskFilter.Blur.NORMAL));
            c.drawCircle(966, 188, 26, p); p.setMaskFilter(null);
        }
        // lanterna traseira
        p.setColor(farol ? 0xFFFF2A2A : 0xFF8E1C1C);
        c.drawRoundRect(new RectF(12, 166, 46, 196), 6, 6, p);
        if (farol) {
            p.setColor(0x88FF2020); p.setMaskFilter(new BlurMaskFilter(16, BlurMaskFilter.Blur.NORMAL));
            c.drawCircle(26, 182, 22, p); p.setMaskFilter(null);
        }
        // seta (pisca): os dois cantos e uma flecha em cima
        if (setaAcesa != 0) {
            p.setColor(0xFFFFA51F); p.setMaskFilter(new BlurMaskFilter(14, BlurMaskFilter.Blur.NORMAL));
            c.drawCircle(980, 210, 20, p); c.drawCircle(30, 200, 18, p); c.drawCircle(560, 200, 12, p);
            p.setMaskFilter(null);
            p.setColor(0xFFFFB238);
            Path a = new Path();
            float cx = 500, cy = 18, d = setaAcesa;
            a.moveTo(cx + 40 * d, cy); a.lineTo(cx + 10 * d, cy - 20); a.lineTo(cx + 10 * d, cy - 8); a.lineTo(cx - 40 * d, cy - 8);
            a.lineTo(cx - 40 * d, cy + 8); a.lineTo(cx + 10 * d, cy + 8); a.lineTo(cx + 10 * d, cy + 20); a.close();
            c.drawPath(a, p);
        }

        roda(c, RODA_T, giro);
        roda(c, RODA_D, giro);
    }

    private void roda(Canvas c, float x, float giro) {
        p.setColor(0xFF0E0F11);
        c.drawCircle(x, RODA_Y, RODA_R, p);                  // pneu
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3); p.setColor(0xFF26282C);
        c.drawCircle(x, RODA_Y, RODA_R - 6, p);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(x - 10, RODA_Y - 10, 46, new int[]{0xFFDADDE2, 0xFF8A9099}, null, Shader.TileMode.CLAMP));
        c.drawCircle(x, RODA_Y, 40, p);                      // aro
        p.setShader(null);
        c.save();
        c.rotate(giro, x, RODA_Y);
        p.setColor(0xFF2A2D32);
        for (int i = 0; i < 5; i++) {                        // 5 furos entre os raios
            double a = Math.toRadians(i * 72 + 36);
            c.drawCircle(x + (float) Math.cos(a) * 26, RODA_Y + (float) Math.sin(a) * 26, 9, p);
        }
        p.setColor(0xFF5C6168);
        c.drawCircle(x, RODA_Y, 11, p);
        p.setColor(acento);
        c.drawCircle(x + 0, RODA_Y - 33, 3, p);             // marquinha: dá pra ver girar
        c.restore();
    }

    /** El dibujo quieto, de fondo transparente, para la foto de Tu vehículo. */
    static Bitmap foto(Context ctx, int cor, int acento) {
        CarroView v = new CarroView(ctx);
        v.cor = cor; v.acento = acento;
        int w = 900, h = (int) (w * (H + 30) / W);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        float sc = w / W;
        c.scale(sc, sc);
        v.desenhar(c, 0, false, 0, false);
        return b;
    }

    static int clarear(int c, float f) {
        return Color.rgb(Color.red(c) + (int) ((255 - Color.red(c)) * f), Color.green(c) + (int) ((255 - Color.green(c)) * f),
            Color.blue(c) + (int) ((255 - Color.blue(c)) * f));
    }

    static int escurecer(int c, float f) {
        return Color.rgb((int) (Color.red(c) * (1 - f)), (int) (Color.green(c) * (1 - f)), (int) (Color.blue(c) * (1 - f)));
    }
}
