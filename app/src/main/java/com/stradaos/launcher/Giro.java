package com.stradaos.launcher;

/**
 * Corsário: RPM estimadas sin OBD (el Corsa solo da el PID 01, sin RPM). Con la velocidad del GPS y la relación de cada
 * marcha del Corsa 1.4 (175/70 R14, ~1,887 m de circunferencia; diferencial 4,19; marchas 3,73 · 2,14 · 1,41 · 1,12 ·
 * 0,89) se calcula cuántas RPM daría cada marcha, y se adivina en qué marcha va el conductor:
 *  - parado: neutro, ralentí;
 *  - al arrancar o al volver el GPS: la marcha más baja que quede por debajo del punto de cambio;
 *  - al pasar el punto de cambio se enciende la luz; si sigue acelerando 1,5 s (o pasa 30 % del punto) se supone que
 *    cambió y sube una marcha;
 *  - por debajo de ~1400 RPM se supone que redujo.
 * Es una estimación: no sabe si el conductor estira la marcha o si va en punto muerto.
 */
final class Giro {
    static final float MAX = 7000, RALENTI = 850;
    /** RPM por cada km/h en 1.ª…5.ª (índice 1…5). */
    static final float[] K = new float[6];
    static {
        float[] marcha = {0, 3.73f, 2.14f, 1.41f, 1.12f, 0.89f};
        float dif = 4.19f, circ = 1.887f;
        for (int i = 1; i <= 5; i++) K[i] = (1000f / 60f) / circ * marcha[i] * dif;   // (km/h → m/min) / circ · relación
    }

    float troca = 2500;      // punto de cambio
    int marcha;              // 0 = neutro
    float rpm = RALENTI;
    boolean luz;             // encendida: hora de subir una marcha
    private long acimaDesde; // desde cuándo está pasado el punto de cambio
    private long ultimo;

    /** Cada lectura de velocidad (km/h, o NaN sin GPS). t en ms. */
    void velocidade(float kmh, long t) {
        if (Float.isNaN(kmh) || kmh < 3) {
            marcha = 0; rpm = RALENTI; luz = false; acimaDesde = 0; ultimo = t;
            return;
        }
        boolean longe = ultimo == 0 || t - ultimo > 10000;   // sin lecturas hace rato: volver a adivinar
        ultimo = t;
        if (marcha == 0 || longe) marcha = inicial(kmh);
        // reducir: con las RPM muy bajas
        while (marcha > 1 && kmh * K[marcha] < 1400 && kmh * K[marcha - 1] < troca * 1.15f) marcha--;
        float r = kmh * K[marcha];
        if (marcha < 5 && r >= troca) {
            if (acimaDesde == 0) acimaDesde = t;
            if (t - acimaDesde >= 1500 || r >= troca * 1.3f) {
                marcha++;
                acimaDesde = 0;
                r = kmh * K[marcha];
            }
        } else acimaDesde = 0;
        rpm = Math.max(marcha == 1 ? RALENTI + kmh * 25 : RALENTI, Math.min(MAX, r));   // 1.ª con embrague al arrancar
        luz = marcha < 5 && rpm >= troca - 100;
    }

    /** La marcha más baja que queda por debajo del punto de cambio. */
    int inicial(float kmh) {
        for (int g = 1; g <= 5; g++) if (kmh * K[g] < troca) return g;
        return 5;
    }

    /** Velocidad a la que cada marcha llega al punto de cambio (para el texto de ajustes). */
    String tabela() {
        StringBuilder b = new StringBuilder();
        for (int g = 1; g <= 4; g++) {
            if (b.length() > 0) b.append(" · ");
            b.append(g).append("ª ").append(Math.round(troca / K[g])).append(" km/h");
        }
        return b.toString();
    }
}
