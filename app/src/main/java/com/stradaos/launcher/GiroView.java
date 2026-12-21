package com.stradaos.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/**
 * Corsário: conta-giros estimado del inicio, con brillo (aro de 0 a 7000 RPM, zona roja desde 6000, marca del punto de
 * cambio, aguja brillante, la marcha al centro), la velocidad en grande y la luz de cambio que parpadea cuando conviene
 * subir una marcha. Las RPM salen de {@link Giro} (velocidad del GPS + marcha adivinada): es una estimación.
 *
 * Ancho y bajo (recuadro del inicio de siempre): el aro a la izquierda y la velocidad a la derecha. Alto: el aro
 * centrado con la velocidad adentro.
 */
final class GiroView extends View {

    static boolean ligado(SharedPreferences p) { return p.getBoolean("giro_on", true); }
    static float troca(SharedPreferences p) { return p.getFloat("giro_troca", 2500); }

    final Giro giro = new Giro();
    int acento = 0xFFFF8A1F;
    int texto = Color.WHITE;
    private String unidade = "km/h";
    private float mostrada;          // velocidad en la unidad de la pantalla
    private boolean ok;
    private float agulha = Giro.RALENTI;
    private long ultimo, luzDesde;
    private final float d;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), brilho = new Paint(Paint.ANTI_ALIAS_FLAG),
        txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private static final float INI = 150, VARRE = 240;

    GiroView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        setLayerType(LAYER_TYPE_SOFTWARE, null);   // BlurMaskFilter
        txt.setTextAlign(Paint.Align.CENTER);
        giro.troca = troca(Obd.prefs(c));
    }

    void unidade(boolean mph) { unidade = mph ? "mph" : "km/h"; }

    /** kmh: para las RPM; mostrada: el número que se ve (puede ser mph o corregido). */
    void velocidade(float kmh, float mostrada, boolean ok) {
        this.ok = ok;
        this.mostrada = mostrada;
        giro.velocidade(ok ? kmh : Float.NaN, SystemClock.uptimeMillis());
        invalidate();
    }

    private float ang(float rpm) { return INI + VARRE * Math.max(0, Math.min(1, rpm / Giro.MAX)); }

    private static int mistura(int a, int b, float f) {
        f = Math.max(0, Math.min(1, f));
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | ((int) (ar + (br - ar) * f) << 16) | ((int) (ag + (bg - ag) * f) << 8) | (int) (ab + (bb - ab) * f);
    }

    /** Color del giro: acento, naranja pasado el punto de cambio, rojo en la zona roja. */
    private int cor(float rpm) {
        if (rpm >= 6000) return 0xFFFF2D2D;
        if (rpm >= giro.troca) return mistura(acento, 0xFFFF6A00, (rpm - giro.troca) / Math.max(1, 6000 - giro.troca));
        return acento;
    }

    @Override protected void onDraw(Canvas c) {
        long agora = SystemClock.uptimeMillis();
        float dt = ultimo == 0 ? 0.016f : Math.min(0.1f, (agora - ultimo) / 1000f);
        ultimo = agora;
        float alvo = giro.rpm;
        agulha += (alvo - agulha) * (1f - (float) Math.exp(-dt / 0.35f));
        boolean anima = Math.abs(alvo - agulha) > 5 || (giro.luz && (luzDesde == 0 || agora - luzDesde < 720));

        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        boolean largo = w > h * 1.5f;
        float diam = largo ? Math.min(h - 6 * d, w * 0.56f) : Math.min(w, h) - 8 * d;
        float cx = largo ? 4 * d + diam / 2 : w / 2, cy = h / 2 + (largo ? 0 : 4 * d);
        float rad = diam / 2 - 6 * d;
        float esp = Math.max(4 * d, rad * 0.11f);
        r.set(cx - rad, cy - rad, cx + rad, cy + rad);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.BUTT);

        // pista
        p.setStrokeWidth(esp);
        p.setColor(0x26FFFFFF);
        c.drawArc(r, INI, VARRE, false, p);
        // zona roja
        p.setColor(0x66FF2D2D);
        c.drawArc(r, ang(6000), INI + VARRE - ang(6000), false, p);

        // giro con brillo
        float fim = ang(agulha);
        int cor = cor(agulha);
        brilho.setStyle(Paint.Style.STROKE);
        brilho.setStrokeWidth(esp * 1.6f);
        brilho.setColor(cor);
        brilho.setAlpha(150);
        brilho.setMaskFilter(new BlurMaskFilter(esp * 1.2f, BlurMaskFilter.Blur.NORMAL));
        c.drawArc(r, INI, fim - INI, false, brilho);
        p.setColor(cor);
        c.drawArc(r, INI, fim - INI, false, p);

        // marcas y números (0…7)
        txt.setTextSize(Math.max(9 * d, rad * 0.2f));
        txt.setTypeface(Typeface.DEFAULT_BOLD);
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i <= 14; i++) {
            float rpm = i * 500, a = (float) Math.toRadians(ang(rpm));
            boolean mil = i % 2 == 0;
            float r1 = rad - esp / 2 - 2 * d, r2 = r1 - (mil ? rad * 0.13f : rad * 0.07f);
            p.setStrokeWidth(mil ? 2 * d : 1.2f * d);
            p.setColor(rpm >= 6000 ? 0xFFFF4A4A : mil ? texto : 0x99FFFFFF);
            c.drawLine(cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1,
                cx + (float) Math.cos(a) * r2, cy + (float) Math.sin(a) * r2, p);
            if (mil && rad > 34 * d) {
                float rn = r2 - txt.getTextSize() * 0.75f;
                txt.setColor(rpm >= 6000 ? 0xFFFF4A4A : 0xCCFFFFFF);
                c.drawText(String.valueOf(i / 2), cx + (float) Math.cos(a) * rn,
                    cy + (float) Math.sin(a) * rn + txt.getTextSize() * 0.36f, txt);
            }
        }
        // marca del punto de cambio
        float at = (float) Math.toRadians(ang(giro.troca));
        p.setStrokeWidth(3 * d);
        p.setColor(0xFF39FF7A);
        c.drawLine(cx + (float) Math.cos(at) * (rad + esp / 2 + 1 * d), cy + (float) Math.sin(at) * (rad + esp / 2 + 1 * d),
            cx + (float) Math.cos(at) * (rad - esp / 2 - 1 * d), cy + (float) Math.sin(at) * (rad - esp / 2 - 1 * d), p);

        // aguja brillante
        float aa = (float) Math.toRadians(fim), ra = rad - esp / 2 - 1 * d, rb = rad * 0.22f;
        float x1 = cx + (float) Math.cos(aa) * rb, y1 = cy + (float) Math.sin(aa) * rb;
        float x2 = cx + (float) Math.cos(aa) * ra, y2 = cy + (float) Math.sin(aa) * ra;
        brilho.setStrokeWidth(5 * d);
        brilho.setStrokeCap(Paint.Cap.ROUND);
        brilho.setColor(cor);
        brilho.setAlpha(200);
        brilho.setMaskFilter(new BlurMaskFilter(4 * d, BlurMaskFilter.Blur.NORMAL));
        c.drawLine(x1, y1, x2, y2, brilho);
        p.setStrokeWidth(2.2f * d);
        p.setColor(Color.WHITE);
        c.drawLine(x1, y1, x2, y2, p);
        // centro con la marcha
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF15171B);
        c.drawCircle(cx, cy, rb, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f * d);
        p.setColor(cor);
        c.drawCircle(cx, cy, rb, p);
        String m = !ok ? "–" : giro.marcha == 0 ? "N" : String.valueOf(giro.marcha);
        txt.setTextSize(rb * 1.25f);
        txt.setColor(giro.luz ? 0xFF39FF7A : texto);
        c.drawText(m, cx, cy + rb * 0.44f, txt);

        // velocidad y luz de cambio
        // luz de cambio: dos pulsos al encenderse y después fija (sin parpadear todo el tiempo)
        if (giro.luz && luzDesde == 0) luzDesde = agora;
        if (!giro.luz) luzDesde = 0;
        long dl = agora - luzDesde;
        boolean pulsando = giro.luz && dl < 720;
        boolean pisca = giro.luz && (!pulsando || (dl / 180) % 2 == 0);
        String vel = ok ? String.valueOf(Math.round(mostrada < 2 ? 0 : mostrada)) : "--";
        if (largo) {
            float x0 = cx + diam / 2 + 6 * d, cw = w - x0 - 4 * d, mx = x0 + cw / 2;
            float big = Math.min(h * 0.42f, cw * 0.42f);
            txt.setTextSize(big);
            txt.setColor(texto);
            txt.setShadowLayer(8 * d, 0, 0, cor);
            float yv = h * 0.30f + big * 0.5f;
            c.drawText(vel, mx, yv, txt);
            txt.clearShadowLayer();
            txt.setTypeface(Typeface.DEFAULT);
            txt.setTextSize(Math.max(10 * d, big * 0.26f));
            txt.setColor(0x99FFFFFF);
            c.drawText(unidade + "  ·  ≈" + Math.round(agulha / 100) * 100 + " rpm", mx, yv + txt.getTextSize() * 1.3f, txt);
            luzTroca(c, x0 + 4 * d, h - 26 * d, x0 + cw - 4 * d, h - 6 * d, pisca);
        } else {
            float big = rad * 0.42f;
            txt.setTextSize(big);
            txt.setColor(texto);
            txt.setShadowLayer(8 * d, 0, 0, cor);
            c.drawText(vel, cx, cy + rad * 0.62f, txt);
            txt.clearShadowLayer();
            txt.setTypeface(Typeface.DEFAULT);
            txt.setTextSize(Math.max(9 * d, big * 0.3f));
            txt.setColor(0x99FFFFFF);
            c.drawText(unidade, cx, cy + rad * 0.62f + txt.getTextSize() * 1.2f, txt);
            float lw = Math.min(w * 0.5f, 110 * d);
            luzTroca(c, cx - lw / 2, 2 * d, cx + lw / 2, 20 * d, pisca);
        }
        if (anima) postInvalidateOnAnimation();
    }

    /** Píldora «▲ TROCA»: apagada, o verde brillante que parpadea. */
    private void luzTroca(Canvas c, float l, float t, float rr, float b, boolean acesa) {
        r.set(l, t, rr, b);
        float rad = (b - t) / 2;
        p.setStyle(Paint.Style.FILL);
        if (acesa) {
            brilho.setStyle(Paint.Style.FILL);
            brilho.setColor(0xFF39FF7A);
            brilho.setAlpha(170);
            brilho.setMaskFilter(new BlurMaskFilter(7 * d, BlurMaskFilter.Blur.NORMAL));
            c.drawRoundRect(r, rad, rad, brilho);
            brilho.setStyle(Paint.Style.STROKE);
            p.setColor(0xFF39FF7A);
        } else p.setColor(0x1FFFFFFF);
        c.drawRoundRect(r, rad, rad, p);
        txt.setTypeface(Typeface.DEFAULT_BOLD);
        txt.setTextSize((b - t) * 0.6f);
        txt.setColor(acesa ? 0xFF06210F : 0x66FFFFFF);
        c.drawText(!acesa ? I18n.t("RPM estimadas") : "▲ " + I18n.t("CAMBIA") + " " + (giro.marcha + 1) + "ª",
            (l + rr) / 2, (t + b) / 2 + txt.getTextSize() * 0.36f, txt);
    }
}
