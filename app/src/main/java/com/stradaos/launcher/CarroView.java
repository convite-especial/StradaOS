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
 * Corsário: el auto del perfil, dibujado en tres cuartos de frente (un sedán compacto, dibujo propio, sin marcas). Las
 * ruedas giran con la velocidad del GPS, el farol se enciende de noche y la seta parpadea cuando el GPS ve una curva.
 * Abajo, un brillo del color de acento.
 *
 * Las capas salen de un generador (SVG de prueba + esta tabla): cada una es un trazado en un cuadro de 1150 × 620 con
 * color fijo, un tono de la carrocería ({@link #tom}) o un degradado lineal.
 */
final class CarroView extends View {

    /** Chumbo (prata escuro). */
    static final int CHUMBO = 0xFF5E636A;
    static final float W = 1180, H = 620;

    int acento = 0xFFFF8A1F;
    private int cor = CHUMBO;
    private float kmh;
    private boolean farol;
    private int seta;                 // -1 izquierda, 1 derecha, 0 nada
    private long setaAte;
    private float giro;               // ángulo de las ruedas
    private long ultimo;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Camada[] camadas;

    CarroView(Context c) {
        super(c);
        setLayerType(LAYER_TYPE_SOFTWARE, null);      // BlurMaskFilter
        camadas = montar();
    }

    void cor(int c) { cor = c; camadas = montar(); invalidate(); }
    int cor() { return cor; }
    void velocidade(float v) { kmh = Math.max(0, v); invalidate(); }
    void farol(boolean on) { farol = on; invalidate(); }
    /** dir: -1 / 1; dura unos segundos. */
    void seta(int dir) { seta = dir; setaAte = SystemClock.uptimeMillis() + 4000; invalidate(); }

    /** Farol: de 18 h a 6 h (el auto no tiene sensor). */
    static boolean noite() {
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return h >= 18 || h < 6;
    }

    /** Tono de la carrocería: k > 0 más claro (hacia blanco), k < 0 más oscuro. */
    int tom(float k) { return k >= 0 ? clarear(cor, k) : escurecer(cor, -k); }

    // ── las capas ──

    static final int SOLIDA = 0, DEGRADE = 1, LINHA = 2, RODAS = 3;

    final class Camada {
        final int tipo;
        final Path path;
        int cor;
        float larg;
        Shader shader;

        Camada(String marca) { tipo = RODAS; path = null; }
        Camada(String d, int cor) { tipo = SOLIDA; path = svg(d); this.cor = cor; }
        Camada(String d, int cor, float larg) { tipo = LINHA; path = svg(d); this.cor = cor; this.larg = larg; }
        Camada(String d, float x0, float y0, float x1, float y1, int[] cores, float[] pos) {
            tipo = DEGRADE; path = svg(d);
            shader = new LinearGradient(x0, y0, x1, y1, cores, pos, Shader.TileMode.CLAMP);
        }
    }

    private Camada[] montar() {
        return new Camada[]{
        new Camada("WHEELS"),
        new Camada("M40,345 C46,298 80,272 112,262 L300,182 L705,222 L1052,170 L1150,160 C1166,170 1172,250 1166,328 L1100,356 C1090,285 996,285 990,410 L706,478 C704,372 522,372 515,540 C380,556 150,546 60,522 C40,478 35,400 40,345 Z", 0, 170, 0, 560, new int[]{tom(0.3f), tom(0.08f), tom(0.0f), tom(-0.45f)}, new float[]{0f, 0.3f, 0.6f, 1f}),
        new Camada("M560,330 L705,222 L1052,170 L1150,160 C1166,170 1172,250 1166,328 L1100,356 C1090,285 996,285 990,410 L706,478 C700,400 640,372 600,372 Z", 0, 170, 0, 480, new int[]{tom(0.38f), tom(0.12f), tom(-0.12f), tom(-0.4f)}, new float[]{0f, 0.25f, 0.6f, 1f}),
        new Camada("M112,262 L300,182 L655,215 C610,260 575,300 548,330 C420,318 250,300 100,282 Z", 200, 180, 400, 330, new int[]{tom(0.42f), tom(0.15f), tom(0.0f)}, new float[]{0f, 0.5f, 1f}),
        new Camada("M548,330 C600,300 650,260 705,222", tom(0.7f), 3f),
        new Camada("M100,282 C250,300 420,318 548,330", tom(-0.35f), 2.5f),
        new Camada("M40,345 C46,298 80,282 100,282 C250,300 420,318 548,330 C560,360 545,420 530,470 C380,472 180,462 45,440 Z", 0, 290, 0, 470, new int[]{tom(0.25f), tom(-0.05f), tom(-0.2f)}, new float[]{0f, 0.5f, 1f}),
        new Camada("M300,182 L432,64 L760,60 L880,54 L975,80 L1052,160 L705,222 Z", 0, 55, 0, 222, new int[]{0xFF3D4652, 0xFF1A1E24, 0xFF0C0E11}, new float[]{0f, 0.5f, 1f}),
        new Camada("M360,170 L470,70 L560,68 L455,185 Z", 0x1FFFFFFF),
        new Camada("M490,190 L590,66 L630,66 L530,195 Z", 0x12FFFFFF),
        new Camada("M432,64 C600,42 830,38 975,78 L972,84 C830,48 600,52 436,70 Z", 0, 36, 0, 76, new int[]{tom(0.7f), tom(0.3f)}, new float[]{0.0f, 1.0f}),
        new Camada("M700,222 L748,60 L768,60 L722,219 Z", tom(-0.2f)),
        new Camada("M876,54 L892,55 L900,200 L884,202 Z", 0xFF15171A),
        new Camada("M975,80 L992,82 L1068,158 L1050,161 Z", tom(0.2f)),
        new Camada("M1050,161 L1068,156 C1100,150 1140,150 1158,158 L1150,166 L1052,170 Z", 0, 148, 0, 172, new int[]{tom(0.7f), tom(0.1f)}, new float[]{0.0f, 1.0f}),
        new Camada("M705,222 L1052,168", 0xFF101214, 4f),
        new Camada("M300,182 L432,64 L446,64 L318,184 Z", tom(0.35f)),
        new Camada("M728,180 C760,166 815,163 832,172 C838,190 832,205 820,210 L750,224 C736,220 728,200 728,180 Z", 0, 165, 0, 224, new int[]{0xFF2A2D31, 0xFF0D0E10}, new float[]{0.0f, 1.0f}),
        new Camada("M720,225 C716,300 712,390 708,476", 0xAA000000, 2.5f),
        new Camada("M893,200 C892,270 892,340 893,432", 0xAA000000, 2.5f),
        new Camada("M1005,182 C1010,230 1012,270 1010,300", 0x88000000, 2f),
        new Camada("M860,238 L890,233 L890,244 L860,249 Z", tom(-0.4f)),
        new Camada("M995,216 L1020,212 L1020,222 L995,226 Z", tom(-0.4f)),
        new Camada("M732,372 L1080,282 L1082,293 L734,384 Z", 0xFF16181B),
        new Camada("M706,470 L990,402 L990,414 L708,484 Z", 0, 400, 0, 484, new int[]{tom(-0.3f), tom(-0.6f)}, new float[]{0.0f, 1.0f}),
        new Camada("M1150,166 C1160,170 1168,200 1168,240 L1140,246 C1142,215 1140,190 1132,168 Z", 0, 166, 0, 246, new int[]{0xFFFF5A4A, 0xFF8E1C1C}, new float[]{0.0f, 1.0f}),
        new Camada("M1166,290 C1170,305 1169,322 1166,330 L1100,356 L1100,340 Z", 0, 290, 0, 352, new int[]{tom(0.2f), tom(-0.4f)}, new float[]{0.0f, 1.0f}),
        new Camada("M95,305 L300,317 C305,335 302,358 296,372 L92,362 C86,345 88,320 95,305 Z", 0xFF121315),
        new Camada("M95,305 L300,317", tom(0.75f), 7f),
        new Camada("M96,330 L300,338", 0xFF2C2F33, 2.5f),
        new Camada("M96,343 L300,351", 0xFF2C2F33, 2.5f),
        new Camada("M96,356 L300,364", 0xFF2C2F33, 2.5f),
        new Camada("M184,326 L208,328 L206,336 L184,334 Z", tom(0.5f)),
        new Camada("M305,328 L492,332 C494,350 488,372 476,392 L335,398 C318,388 306,360 305,328 Z", 0, 328, 0, 398, new int[]{0xFFE6EAF0, 0xFF9EA6B0}, new float[]{0.0f, 1.0f}),
        new Camada("M318,340 L470,342 L462,385 L340,388 Z", 0x33000000),
        new Camada("LAMP"),
        new Camada("M44,300 C60,292 86,288 96,292 C94,312 92,330 88,346 L50,342 C44,330 42,314 44,300 Z", 0, 290, 0, 346, new int[]{0xFFE0E4EA, 0xFF9AA2AC}, new float[]{0.0f, 1.0f}),
        new Camada("M45,440 C180,462 380,472 530,470", tom(0.5f), 3f),
        new Camada("M88,470 L312,480 C310,495 306,510 300,522 L94,512 C88,500 86,485 88,470 Z", 0xFF0F1012),
        new Camada("M60,462 C64,480 68,500 74,512 L50,505 C46,490 46,476 50,462 Z", 0xFF0F1012),
        new Camada("M108,416 L220,420 L218,470 L108,466 Z", 0, 416, 0, 470, new int[]{0xFFF3F4F6, 0xFFD0D3D8}, new float[]{0.0f, 1.0f}),
        new Camada("M108,416 L220,420 L220,430 L108,426 Z", 0xFF2154B8),
        new Camada("M352,500 C352,486 368,478 386,480 C400,484 404,500 398,514 C386,522 364,520 352,512 Z", 0xFF1B1D20),
        new Camada("M360,500 C362,490 372,486 384,488 C394,492 396,502 392,510 C382,515 368,514 360,508 Z", 0, 486, 0, 515, new int[]{0xFFDFE3E8, 0xFF8D949C}, new float[]{0.0f, 1.0f}),
        new Camada("M575,380 L598,374 L598,384 L576,390 Z", 0xFFB86A14)
        };
    }

    /** Trazado SVG con comandos absolutos M, L, C, Q y Z. */
    static Path svg(String d) {
        Path p = new Path();
        String[] t = d.replace(",", " ").trim().split("\\s+");
        char cmd = 'M';
        int i = 0;
        while (i < t.length) {
            String s = t[i];
            if (Character.isLetter(s.charAt(0))) { cmd = s.charAt(0); s = s.substring(1); if (s.length() == 0) { i++; if (cmd == 'Z') { p.close(); } continue; } t[i] = s; }
            switch (cmd) {
                case 'M': p.moveTo(f(t[i]), f(t[i + 1])); i += 2; cmd = 'L'; break;
                case 'L': p.lineTo(f(t[i]), f(t[i + 1])); i += 2; break;
                case 'Q': p.quadTo(f(t[i]), f(t[i + 1]), f(t[i + 2]), f(t[i + 3])); i += 4; break;
                case 'C': p.cubicTo(f(t[i]), f(t[i + 1]), f(t[i + 2]), f(t[i + 3]), f(t[i + 4]), f(t[i + 5])); i += 6; break;
                default: i++;
            }
        }
        return p;
    }

    private static float f(String s) { return Float.parseFloat(s); }

    // ── el dibujo ──

    @Override protected void onDraw(Canvas c) {
        long t = SystemClock.uptimeMillis();
        if (ultimo != 0) {
            float dt = Math.min(0.1f, (t - ultimo) / 1000f);
            // rueda de ~0,29 m de radio: ω = v / r (en grados por segundo)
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
        p.reset(); p.setAntiAlias(true);
        // brilho de acento e sombra embaixo
        if (brilho) {
            p.setColor(Aurora.a(acento, 0.45f));
            p.setMaskFilter(new BlurMaskFilter(30, BlurMaskFilter.Blur.NORMAL));
            c.drawOval(new RectF(30, 515, 1160, 610), p);
        }
        p.setColor(0xB0000000);
        p.setMaskFilter(new BlurMaskFilter(16, BlurMaskFilter.Blur.NORMAL));
        c.drawOval(new RectF(70, 515, 1100, 590), p);
        p.setMaskFilter(null);

        // facho dos faróis no chão
        if (farol) {
            p.setShader(new RadialGradient(260, 590, 360, new int[]{0x66FFF3C4, 0x00FFF3C4}, null, Shader.TileMode.CLAMP));
            c.save(); c.scale(1f, 0.25f, 260, 590); c.drawCircle(260, 590, 360, p); c.restore();
            p.setShader(null);
        }

        for (Camada k : camadas) {
            p.setShader(null); p.setStyle(Paint.Style.FILL); p.setStrokeWidth(0);
            if (k.tipo == RODAS) { roda(c, 606, 494, 86, 110); roda(c, 1040, 366, 62, 88); continue; }
            if (k.tipo == SOLIDA) p.setColor(k.cor);
            else if (k.tipo == DEGRADE) { p.setColor(Color.BLACK); p.setShader(k.shader); }
            else { p.setColor(k.cor); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(k.larg); p.setStrokeCap(Paint.Cap.ROUND); }
            c.drawPath(k.path, p);
        }
        p.setShader(null); p.setStyle(Paint.Style.FILL);

        // lâmpadas dos faróis
        p.setColor(farol ? 0xFFFFF7DC : 0xFFD4D9DF);
        c.drawCircle(350, 362, 20, p);
        c.drawCircle(420, 364, 22, p);
        c.drawCircle(70, 318, 12, p);
        if (farol) {
            p.setColor(0xCCFFF0B8);
            p.setMaskFilter(new BlurMaskFilter(26, BlurMaskFilter.Blur.NORMAL));
            c.drawCircle(385, 362, 46, p);
            c.drawCircle(70, 318, 26, p);
            c.drawCircle(376, 500, 22, p);          // milha
            p.setMaskFilter(null);
        }
        // seta (pisca): canto do farol, repetidor do para-lama e uma flecha em cima
        if (setaAcesa != 0) {
            p.setColor(0xFFFFA51F);
            p.setMaskFilter(new BlurMaskFilter(16, BlurMaskFilter.Blur.NORMAL));
            if (setaAcesa < 0) { c.drawCircle(470, 362, 22, p); c.drawCircle(588, 382, 18, p); }
            else { c.drawCircle(56, 320, 20, p); c.drawCircle(1155, 205, 18, p); }
            p.setMaskFilter(null);
            p.setColor(0xFFFFB238);
            Path a = new Path();
            float cx = 575, cy = 22, d = setaAcesa;
            a.moveTo(cx + 44 * d, cy); a.lineTo(cx + 12 * d, cy - 20); a.lineTo(cx + 12 * d, cy - 8); a.lineTo(cx - 44 * d, cy - 8);
            a.lineTo(cx - 44 * d, cy + 8); a.lineTo(cx + 12 * d, cy + 8); a.lineTo(cx + 12 * d, cy + 20); a.close();
            c.drawPath(a, p);
        }
        // lanterna acesa à noite
        if (farol) {
            p.setColor(0x99FF2A2A);
            p.setMaskFilter(new BlurMaskFilter(14, BlurMaskFilter.Blur.NORMAL));
            c.drawCircle(1155, 210, 16, p);
            p.setMaskFilter(null);
        }
    }

    /** Rueda vista de lado-frente: elipse; el aro gira en su propio círculo (radio 100) y se aplasta. */
    private void roda(Canvas c, float cx, float cy, float rx, float ry) {
        p.setColor(0xFF050506);
        c.drawOval(new RectF(cx - 4 - rx - 8, cy - 10 - ry - 10, cx - 4 + rx + 8, cy - 10 + ry + 10), p);   // caixa de roda
        p.setColor(0xFF0E0F11);
        c.drawOval(new RectF(cx - rx, cy - ry, cx + rx, cy + ry), p);                                        // pneu
        c.save();
        c.translate(cx + 4, cy);
        c.scale(rx / 100f, ry / 100f);
        c.rotate(giro);
        p.setShader(new RadialGradient(-14, -14, 72, new int[]{0xFFE4E7EB, 0xFF9198A1}, null, Shader.TileMode.CLAMP));
        c.drawCircle(0, 0, 66, p);                                                                          // calota
        p.setShader(null);
        p.setColor(0xFF2A2D32);
        for (int i = 0; i < 8; i++) {
            double a = Math.toRadians(i * 45);
            c.drawCircle((float) Math.cos(a) * 42, (float) Math.sin(a) * 42, 8, p);
        }
        p.setColor(0xFF5C6168);
        c.drawCircle(0, 0, 14, p);
        p.setColor(acento);
        c.drawCircle(0, -56, 4, p);                                                                          // marquinha: dá pra ver girar
        c.restore();
    }

    /** El dibujo quieto, de fondo transparente, para la foto de Tu vehículo. */
    static Bitmap foto(Context ctx, int cor, int acento) {
        CarroView v = new CarroView(ctx);
        v.acento = acento;
        v.cor(cor);
        int w = 920, h = (int) (w * H / W);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(w / W, w / W);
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
