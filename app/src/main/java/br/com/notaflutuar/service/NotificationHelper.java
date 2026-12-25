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
import br.com.notaflutuar.data.LocaleHelper;
import br.com.notaflutuar.data.Note;
import br.com.notaflutuar.data.NoteDatabase;
import br.com.notaflutuar.data.PrefsManager;
import br.com.notaflutuar.ui.MainActivity;
import br.com.notaflutuar.ui.NoteEditorActivity;

/**
 * Gerencia as notificações locais com suporte a PT / EN / ES.
 */
public final class NotificationHelper {
    public static final String CHANNEL_SERVICE = "floating_service_channel";
    public static final String CHANNEL_PINNED = "pinned_note_channel";

    public static final int NOTIF_ID_SERVICE = 1001;
    public static final int NOTIF_ID_PINNED = 1002;

    private NotificationHelper() {}

    public static void ensureChannels(Context rawContext) {
        Context context = LocaleHelper.wrapContext(rawContext);
        NotificationManager nm = (NotificationManager) rawContext.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }

        NotificationChannel serviceChannel = new NotificationChannel(
                CHANNEL_SERVICE,
                context.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
        );
        serviceChannel.setDescription(context.getString(R.string.notif_channel_desc));
        serviceChannel.setShowBadge(false);
        serviceChannel.enableVibration(false);
        serviceChannel.setSound(null, null);
        nm.createNotificationChannel(serviceChannel);

        NotificationChannel pinnedChannel = new NotificationChannel(
                CHANNEL_PINNED,
                context.getString(R.string.notif_pinned_channel_name),
                NotificationManager.IMPORTANCE_LOW
        );
        pinnedChannel.setDescription(context.getString(R.string.notif_pinned_channel_desc));
        pinnedChannel.setShowBadge(false);
        pinnedChannel.enableVibration(false);
        pinnedChannel.setSound(null, null);
        nm.createNotificationChannel(pinnedChannel);
    }

    public static Notification buildServiceNotification(Context rawContext, boolean isExpanded, Note activeNote) {
        ensureChannels(rawContext);
        Context context = LocaleHelper.wrapContext(rawContext);
        PrefsManager prefs = new PrefsManager(rawContext);

        Intent openApp = new Intent(rawContext, MainActivity.class);
        openApp.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent piOpen = PendingIntent.getActivity(
                rawContext, 10, openApp, pendingFlags());

        Intent toggleIntent = new Intent(rawContext, FloatingNoteService.class);
        toggleIntent.setAction(FloatingNoteService.ACTION_TOGGLE);
        PendingIntent piToggle = PendingIntent.getForegroundService(
                rawContext, 11, toggleIntent, pendingFlags());

        Intent newIntent = new Intent(rawContext, FloatingNoteService.class);
        newIntent.setAction(FloatingNoteService.ACTION_NEW_NOTE);
        PendingIntent piNew = PendingIntent.getForegroundService(
                rawContext, 12, newIntent, pendingFlags());

        Intent stopIntent = new Intent(rawContext, FloatingNoteService.class);
        stopIntent.setAction(FloatingNoteService.ACTION_STOP);
        PendingIntent piStop = PendingIntent.getService(
                rawContext, 13, stopIntent, pendingFlags());

        boolean isEdge = PrefsManager.COLLAPSE_EDGE.equals(prefs.getCollapseMode());
        String title = context.getString(R.string.notif_active_title);
        String body = isExpanded
                ? context.getString(R.string.notif_active_expanded)
                : context.getString(isEdge
                        ? R.string.notif_active_collapsed_edge
                        : R.string.notif_active_collapsed_bubble);

        if (prefs.isShowPreviewInNotif() && activeNote != null) {
            title = activeNote.getDisplayTitle(context);
            String content = activeNote.content == null ? "" : activeNote.content.trim();
            if (!content.isEmpty()) {
                body = content;
            } else {
                body = context.getString(isExpanded
                        ? R.string.notif_editing_over_apps
                        : R.string.notif_tap_show);
            }
        }

        Notification.Builder builder = new Notification.Builder(rawContext, CHANNEL_SERVICE);

        builder.setSmallIcon(R.drawable.ic_note)
                .setColor(Color.BLACK)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(piOpen)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(
                        null,
                        context.getString(isExpanded ? R.string.action_hide : R.string.action_show),
                        piToggle).build())
                .addAction(new Notification.Action.Builder(
                        null, context.getString(R.string.action_new), piNew).build())
                .addAction(new Notification.Action.Builder(
                        null, context.getString(R.string.action_stop), piStop).build());

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }

        return builder.build();
    }

    public static void updatePinnedNoteNotification(Context rawContext, long noteId) {
        ensureChannels(rawContext);
        Context context = LocaleHelper.wrapContext(rawContext);
        NotificationManager nm = (NotificationManager) rawContext.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        PrefsManager prefs = new PrefsManager(rawContext);
        if (noteId <= 0) {
            prefs.setPinnedNotifNoteId(-1L);
            nm.cancel(NOTIF_ID_PINNED);
            return;
        }
        Note note = NoteDatabase.getInstance(rawContext).getNoteById(noteId);
        if (note == null) {
            prefs.setPinnedNotifNoteId(-1L);
            nm.cancel(NOTIF_ID_PINNED);
            return;
        }

        prefs.setPinnedNotifNoteId(noteId);

        Intent editIntent = new Intent(rawContext, NoteEditorActivity.class);
        editIntent.putExtra(NoteEditorActivity.EXTRA_NOTE_ID, note.id);
        editIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent piEdit = PendingIntent.getActivity(
                rawContext, 20, editIntent, pendingFlags());

        Intent floatIntent = new Intent(rawContext, FloatingNoteService.class);
        floatIntent.setAction(FloatingNoteService.ACTION_OPEN_NOTE);
        floatIntent.putExtra(FloatingNoteService.EXTRA_NOTE_ID, note.id);
        PendingIntent piFloat = PendingIntent.getForegroundService(
                rawContext, 21, floatIntent, pendingFlags());

        String text = note.content == null || note.content.trim().isEmpty()
                ? context.getString(R.string.notif_empty_note)
                : note.content.trim();

        Notification.Builder builder = new Notification.Builder(rawContext, CHANNEL_PINNED);

        builder.setSmallIcon(R.drawable.ic_pin_filled)
                .setColor(Color.BLACK)
                .setContentTitle(note.getDisplayTitle(context))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(piEdit)
                .setOngoing(false)
                .setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(
                        null, context.getString(R.string.notif_action_float), piFloat).build());

        nm.notify(NOTIF_ID_PINNED, builder.build());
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
