package in.mohammad.ramiz.confess.letty.android;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;

import androidx.annotation.NonNull;

import in.mohammad.ramiz.confess.letty.Catalog;
import in.mohammad.ramiz.confess.ui.avatar.AvatarStudioActivity;
import in.mohammad.ramiz.confess.ui.books.write.MyBooksActivity;
import in.mohammad.ramiz.confess.ui.entry.GuidelinesActivity;
import in.mohammad.ramiz.confess.ui.me.DraftsActivity;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.people.BlockedActivity;
import in.mohammad.ramiz.confess.ui.settings.AppearanceActivity;
import in.mohammad.ramiz.confess.ui.settings.DevicesActivity;
import in.mohammad.ramiz.confess.ui.settings.EditProfileActivity;
import in.mohammad.ramiz.confess.ui.settings.FeatureRequestActivity;
import in.mohammad.ramiz.confess.ui.settings.MeArrangeActivity;
import in.mohammad.ramiz.confess.ui.settings.NotificationSettingsActivity;
import in.mohammad.ramiz.confess.ui.settings.PasswordActivity;
import in.mohammad.ramiz.confess.ui.settings.SecurityActivity;
import in.mohammad.ramiz.confess.ui.settings.SettingsActivity;
import in.mohammad.ramiz.confess.ui.tour.Tour;

/** Opens the screen behind a catalog entry ("screen" in settings_catalog.json). */
public final class Screens {

    private Screens() { }

    public static void open(@NonNull Activity a, @NonNull Catalog.Setting s) {
        String screen = s.screen == null ? "" : s.screen;
        // The bottom bar moved out of Appearance into its own screen; the catalog (versioned with
        // the Letty model) still says AppearanceActivity for nav_* settings.
        if (s.id != null && s.id.startsWith("nav_")) screen = "NavBarSettingsActivity";
        switch (screen) {
            case "AppearanceActivity": go(a, AppearanceActivity.class); break;
            case "MePage": go(a, MeArrangeActivity.class); break;
            case "NavBarSettingsActivity": go(a, in.mohammad.ramiz.confess.ui.settings.NavBarSettingsActivity.class); break;
            case "SecurityActivity": go(a, SecurityActivity.class); break;
            case "PasswordActivity": go(a, PasswordActivity.class); break;
            case "NotificationSettingsActivity": go(a, NotificationSettingsActivity.class); break;
            case "MessageSettingsActivity": Nav.messageSettings(a); break;
            case "EditProfileActivity": go(a, EditProfileActivity.class); break;
            case "AvatarStudioActivity": go(a, AvatarStudioActivity.class); break;
            case "BlockedActivity": go(a, BlockedActivity.class); break;
            case "DevicesActivity": go(a, DevicesActivity.class); break;
            case "FeatureRequestActivity": go(a, FeatureRequestActivity.class); break;
            case "GuidelinesActivity": go(a, GuidelinesActivity.class); break;
            case "TourActivity": Tour.open(a); break;
            case "DraftsActivity": go(a, DraftsActivity.class); break;
            case "MyBooksActivity": go(a, MyBooksActivity.class); break;
            case "web:/privacy":
                a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(SettingsActivity.WEBSITE_URL + "privacy")));
                break;
            default:
                // the reader sheet, sign out, delete account, "how to block": all live in Settings
                go(a, SettingsActivity.class);
        }
    }

    private static void go(Activity a, Class<?> c) { a.startActivity(new Intent(a, c)); }
}
