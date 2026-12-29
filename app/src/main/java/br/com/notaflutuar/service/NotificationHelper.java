package br.com.notaflutuar.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;

import br.com.notaflutuar.R;
import br.com.notaflutuar.data.FloatingTheme;
import br.com.notaflutuar.data.LocaleHelper;
import br.com.notaflutuar.data.Note;
import br.com.notaflutuar.data.NoteDatabase;
import br.com.notaflutuar.data.PrefsManager;
import br.com.notaflutuar.ui.MainActivity;

/**
 * Notificação local única e minimalista (apenas a necessária para o serviço em primeiro plano).
 */
public final class NotificationHelper {
    public static final String CHANNEL_SERVICE = "floating_service_channel";
    private static final String LEGACY_CHANNEL_PINNED = "pinned_note_channel";

    public static final int NOTIF_ID_SERVICE = 1001;
    private static final int LEGACY_NOTIF_ID_PINNED = 1002;

    private NotificationHelper() {}

    public static void ensureChannels(Context rawContext) {
        Context context = LocaleHelper.wrapContext(rawContext);
        NotificationManager nm = (NotificationManager) rawContext.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }

        // Remove o canal antigo para manter apenas 1 notificação/canal no Android
        nm.deleteNotificationChannel(LEGACY_CHANNEL_PINNED);
        nm.cancel(LEGACY_NOTIF_ID_PINNED);

        NotificationChannel serviceChannel = new NotificationChannel(
                CHANNEL_SERVICE,
                context.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_MIN
        );
        serviceChannel.setDescription(context.getString(R.string.notif_channel_desc));
        serviceChannel.setShowBadge(false);
        serviceChannel.enableVibration(false);
        serviceChannel.setSound(null, null);
        nm.createNotificationChannel(serviceChannel);
    }

    public static Notification buildServiceNotification(Context rawContext, boolean isExpanded, Note activeNote) {
        ensureChannels(rawContext);
        Context context = LocaleHelper.wrapContext(rawContext);
        PrefsManager prefs = new PrefsManager(rawContext);
        FloatingTheme theme = FloatingTheme.byId(prefs.getThemeId());

        Intent openApp = new Intent(rawContext, MainActivity.class);
        openApp.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent piOpen = PendingIntent.getActivity(
                rawContext, 10, openApp, pendingFlags());

        Intent toggleIntent = new Intent(rawContext, FloatingNoteService.class);
        toggleIntent.setAction(FloatingNoteService.ACTION_TOGGLE);
        PendingIntent piToggle = PendingIntent.getForegroundService(
                rawContext, 11, toggleIntent, pendingFlags());

        Intent stopIntent = new Intent(rawContext, FloatingNoteService.class);
        stopIntent.setAction(FloatingNoteService.ACTION_STOP);
        PendingIntent piStop = PendingIntent.getService(
                rawContext, 13, stopIntent, pendingFlags());

        Note displayNote = activeNote;
        long pinnedId = prefs.getPinnedNotifNoteId();
        if (pinnedId > 0) {
            Note pinned = NoteDatabase.getInstance(rawContext).getNoteById(pinnedId);
            if (pinned != null) {
                displayNote = pinned;
            }
        }

        String title = context.getString(R.string.app_name);
        String body = null;
        if (prefs.isShowPreviewInNotif() && displayNote != null) {
            title = displayNote.getDisplayTitle(context);
            String content = displayNote.content == null ? "" : displayNote.content.trim().replace('\n', ' ');
            if (!content.isEmpty()) {
                body = content.length() > 64 ? content.substring(0, 64) + "…" : content;
            }
        }

        Notification.Builder builder = new Notification.Builder(rawContext, CHANNEL_SERVICE);
        builder.setSmallIcon(R.drawable.ic_note)
                .setColor(theme.isLight ? Color.DKGRAY : Color.BLACK)
                .setContentTitle(title)
                .setContentIntent(piOpen)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .addAction(new Notification.Action.Builder(
                        null,
                        context.getString(isExpanded ? R.string.action_hide : R.string.action_show),
                        piToggle).build())
                .addAction(new Notification.Action.Builder(
                        null, context.getString(R.string.action_stop), piStop).build());

        if (body != null) {
            builder.setContentText(body);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }

        return builder.build();
    }

    public static void updatePinnedNoteNotification(Context rawContext, long noteId) {
        ensureChannels(rawContext);
        PrefsManager prefs = new PrefsManager(rawContext);
        if (noteId <= 0) {
            prefs.setPinnedNotifNoteId(-1L);
        } else {
            Note note = NoteDatabase.getInstance(rawContext).getNoteById(noteId);
            prefs.setPinnedNotifNoteId(note != null ? noteId : -1L);
        }
        // Mantém apenas 1 notificação ativa: atualiza a do serviço se estiver rodando
        if (FloatingNoteService.isRunning) {
            Intent svc = new Intent(rawContext, FloatingNoteService.class);
            svc.setAction(FloatingNoteService.ACTION_APPLY_STYLE);
            rawContext.startForegroundService(svc);
        }
    }

    public static void refreshPinnedNotificationIfMatches(Context context, long noteId) {
        PrefsManager prefs = new PrefsManager(context);
        if (prefs.getPinnedNotifNoteId() == noteId && noteId > 0) {
            updatePinnedNoteNotification(context, noteId);
        }
    }

    private static int pendingFlags() {
        return PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
    }
}
