package in.mohammad.ramiz.confess.core.push;

import android.Manifest;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.DeepLink;
import in.mohammad.ramiz.confess.data.dm.DmMessage;
import in.mohammad.ramiz.confess.data.dm.DmModels;
import in.mohammad.ramiz.confess.ui.entry.LauncherActivity;

/**
 * Notifications for direct messages. The push itself carries nothing (no alias, no words):
 * the app fetched and decrypted the message, and decides here what the notification may say.
 * By default it says "New message from @alias"; the words only with Settings → Messages →
 * "Show message text". On a secure lock screen it's always just "New message".
 */
public final class DmNotify {

    private static final String PREFS = "dm_prefs";
    private static final String K_SHOW_TEXT = "show_text";

    private DmNotify() { }

    public static boolean showText(@NonNull Context c) {
        return prefs(c).getBoolean(K_SHOW_TEXT, false);
    }

    public static void setShowText(@NonNull Context c, boolean on) {
        prefs(c).edit().putBoolean(K_SHOW_TEXT, on).apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static int id(@NonNull String conv) {
        return ("dm:" + conv).hashCode();
    }

    public static void show(@NonNull Context c, @NonNull DmModels.Conv conv, @NonNull DmMessage last, int unread) {
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return;
        Push.ensureChannels(c);
        String channel = Push.channelId(c, Push.CHANNEL_MESSAGES);
        String alias = conv.with != null ? "@" + conv.with.alias : c.getString(R.string.push_default_title);
        boolean request = conv.incomingRequest();
        String title = request ? c.getString(R.string.dm_push_request_title) : alias;
        String body;
        if (showText(c) && !request) {
            body = last.isGif() ? c.getString(R.string.dm_preview_gif) : last.preview();
            if (unread > 1) body = c.getString(R.string.dm_push_more, body, unread - 1);
        } else {
            body = request ? c.getString(R.string.dm_push_request_body, alias)
                    : c.getResources().getQuantityString(R.plurals.dm_push_new, unread, unread);
        }
        Intent open = new Intent(c, LauncherActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra(DeepLink.EXTRA_DM_CONVERSATION, conv.id);
        PendingIntent tap = PendingIntent.getActivity(c, id(conv.id), open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder n = new NotificationCompat.Builder(c, channel)
                .setSmallIcon(R.drawable.ic_stat_confess)
                .setColor(ContextCompat.getColor(c, R.color.amber))
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setShowWhen(true)
                .setContentIntent(tap)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(new NotificationCompat.Builder(c, channel)
                        .setSmallIcon(R.drawable.ic_stat_confess)
                        .setColor(ContextCompat.getColor(c, R.color.amber))
                        .setContentTitle(c.getString(R.string.push_default_title))
                        .setContentText(c.getString(R.string.dm_push_private))
                        .build());
        NotificationManagerCompat.from(c).notify(id(conv.id), n.build());
    }

    /** A new device of mine waits for approval. */
    public static void deviceWaiting(@NonNull Context c) {
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return;
        Push.ensureChannels(c);
        Intent open = new Intent(c, LauncherActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra(DeepLink.EXTRA_DM_DEVICES, true);
        PendingIntent tap = PendingIntent.getActivity(c, "dm:devices".hashCode(), open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationManagerCompat.from(c).notify("dm:devices".hashCode(),
                new NotificationCompat.Builder(c, Push.channelId(c, Push.CHANNEL_MESSAGES))
                        .setSmallIcon(R.drawable.ic_stat_confess)
                        .setColor(ContextCompat.getColor(c, R.color.amber))
                        .setContentTitle(c.getString(R.string.dm_push_device_title))
                        .setContentText(c.getString(R.string.dm_push_device_body))
                        .setAutoCancel(true)
                        .setContentIntent(tap)
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .build());
    }

    public static void cancel(@NonNull Context c, @NonNull String conv) {
        NotificationManagerCompat.from(c).cancel(id(conv));
    }
}
