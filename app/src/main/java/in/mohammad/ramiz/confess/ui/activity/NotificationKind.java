package in.mohammad.ramiz.confess.ui.activity;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.model.Notification;

/** What each kind of notification looks like: its window and badge share a colour. */
final class NotificationKind {

    private NotificationKind() { }

    static boolean known(@Nullable String type) {
        return type != null && (type.equals(Notification.TYPE_LIKE) || reply(type) || type.equals(Notification.TYPE_FOLLOW)
                || type.equals(Notification.TYPE_MENTION) || type.equals(Notification.TYPE_POST) || type.equals(Notification.TYPE_ECHO)
                || type.equals(Notification.TYPE_UPDATE) || ours(type));
    }

    /** Somebody's words to me: a response on my confession, or an answer to my response. */
    static boolean reply(@Nullable String type) {
        return Notification.TYPE_COMMENT.equals(type) || Notification.TYPE_ANSWER.equals(type);
    }

    /** From Confess itself, about one of my confessions. */
    static boolean ours(@NonNull String type) {
        return type.equals(Notification.TYPE_COVERED) || type.equals(Notification.TYPE_REMOVED);
    }

    static int colour(@NonNull String type) {
        switch (type) {
            case Notification.TYPE_LIKE: return 0xFFF0907E;
            case Notification.TYPE_COMMENT:
            case Notification.TYPE_ANSWER: return 0xFFA3CDA9;
            case Notification.TYPE_FOLLOW: return 0xFFB9A9EE;
            case Notification.TYPE_MENTION: return 0xFFF6C078;
            case Notification.TYPE_ECHO: return 0xFFA3CDA9;
            case Notification.TYPE_UPDATE:
            case Notification.TYPE_POST: return 0xFFFFE0A6;
            default: return 0xFFA29EAA;
        }
    }

    @DrawableRes
    static int icon(@NonNull String type) {
        switch (type) {
            case Notification.TYPE_LIKE: return R.drawable.ic_heart_filled;
            case Notification.TYPE_COMMENT:
            case Notification.TYPE_ANSWER: return R.drawable.ic_message;
            case Notification.TYPE_FOLLOW: return R.drawable.ic_user;
            case Notification.TYPE_MENTION: return R.drawable.ic_at_sign;
            case Notification.TYPE_ECHO: return R.drawable.ic_users;
            case Notification.TYPE_UPDATE: return R.drawable.ic_feather;
            case Notification.TYPE_POST: return R.drawable.ic_letters;
            default: return R.drawable.ic_shield;
        }
    }

    /** Why a confession was taken down. */
    @StringRes
    static int reason(@Nullable String label) {
        switch (label == null ? "" : label) {
            case "religious_hate": return R.string.notif_why_religion;
            case "sexual_threat": return R.string.notif_why_sexual;
            case "national_offense": return R.string.notif_why_nation;
            case "personal_info": return R.string.notif_why_private;
            case "child_safety": return R.string.notif_why_child;
            case "violent_threat": return R.string.notif_why_threat;
            case "self_harm_promotion": return R.string.notif_why_harm;
            default: return R.string.notif_why_other;
        }
    }
}
