package com.stradaos.launcher;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/** Necesario para leer las sesiones multimedia en Android 5+ (el usuario lo activa en "Acceso a notificaciones"). */
public class MediaListener extends NotificationListenerService {
    static boolean connected;

    // Corsário: la carátula de la notificación del reproductor (Metrolist y otras apps con Media3 mandan a la sesión
    // solo un enlace de internet; la notificación trae la imagen ya bajada, así se ve también sin internet)
    static final java.util.HashMap<String, android.graphics.Bitmap> ARTE = new java.util.HashMap<String, android.graphics.Bitmap>();

    static synchronized android.graphics.Bitmap arte(String pkg) { return pkg != null ? ARTE.get(pkg) : null; }

    private void guardarArte(StatusBarNotification n) {
        if (!isMedia(n)) return;
        android.graphics.Bitmap b = null;
        android.app.Notification no = n.getNotification();
        try {
            if (android.os.Build.VERSION.SDK_INT >= 23 && no.getLargeIcon() != null) {
                android.graphics.drawable.Drawable d = no.getLargeIcon().loadDrawable(this);
                if (d instanceof android.graphics.drawable.BitmapDrawable) b = ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
            }
        } catch (Throwable ignored) { }
        if (b == null) try { b = no.largeIcon; } catch (Throwable ignored) { }
        if (b == null) try { Object o = no.extras.get(android.app.Notification.EXTRA_LARGE_ICON); if (o instanceof android.graphics.Bitmap) b = (android.graphics.Bitmap) o; } catch (Throwable ignored) { }
        if (b == null) return;
        boolean mudou;
        synchronized (MediaListener.class) { mudou = ARTE.get(n.getPackageName()) != b; ARTE.put(n.getPackageName(), b); }
        if (mudou) try { MediaWatcher.kick(this); } catch (Throwable ignored) { }
    }

    static boolean isMedia(StatusBarNotification n) {
        try { return n.getNotification().extras.containsKey(android.app.Notification.EXTRA_MEDIA_SESSION); }
        catch (Throwable e) { return false; }
    }

    /** 2.30 (#50): anota las apps de Android Auto / CarPlay con notificación (ver Projection). */
    private static void note(StatusBarNotification n) {
        String p = n.getPackageName();
        if (!Projection.isProjection(p)) return;
        Projection.any.add(p);
        Projection.note(p, n.getNotification());
        if (isMedia(n)) Projection.media.add(p);
    }

    @Override public void onListenerConnected() {
        connected = true;
        MediaWatcher.kick(this);
        try {
            Projection.clear();
            StatusBarNotification[] a = getActiveNotifications();
            if (a != null) for (StatusBarNotification n : a) { note(n); guardarArte(n); }
        } catch (Throwable ignored) { }
    }
    @Override public void onListenerDisconnected() { connected = false; Projection.clear(); }
    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        try { note(sbn); } catch (Throwable ignored) { }
        try { guardarArte(sbn); } catch (Throwable ignored) { }
    }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) {
        try {
            String p = sbn.getPackageName();
            if (!Projection.isProjection(p)) return;
            StatusBarNotification[] a = getActiveNotifications();
            boolean still = false, media = false;
            if (a != null) for (StatusBarNotification n : a) if (p.equals(n.getPackageName())) { still = true; if (isMedia(n)) media = true; }
            if (!still) Projection.any.remove(p);
            if (!media) Projection.media.remove(p);
        } catch (Throwable e) {
            Projection.any.remove(sbn.getPackageName());
            Projection.media.remove(sbn.getPackageName());
        }
    }
}
