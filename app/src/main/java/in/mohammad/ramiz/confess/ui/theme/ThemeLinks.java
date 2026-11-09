package in.mohammad.ramiz.confess.ui.theme;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.browser.customtabs.CustomTabsIntent;

import in.mohammad.ramiz.confess.ui.home.HomeActivity;
import in.mohammad.ramiz.confess.ui.nav.Nav;

/**
 * Where a theme banner goes. In-app paths open the screen; https links (only confessapp.in /
 * mohammadramiz.in — the server refuses others) open in a Custom Tab. Anything unknown: nothing.
 *
 *   /feed  /books  /me              that tab           /write  /compose   the composer
 *   /messages  /notifications  /search  /settings  /drafts  /my-books
 *   /p/<postId>  /u/<alias>  /b/<bookId>
 */
public final class ThemeLinks {

    private ThemeLinks() { }

    public static void open(@NonNull Context ctx, @Nullable String link) {
        if (link == null || link.isEmpty()) return;
        try {
            if (link.startsWith("https://")) {
                new CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(ctx, Uri.parse(link));
                return;
            }
            String[] p = Uri.parse(link).getPath() == null ? new String[0]
                    : Uri.parse(link).getPath().replaceAll("^/+|/+$", "").split("/");
            String head = p.length > 0 ? p[0] : "";
            String arg = p.length > 1 ? p[1] : null;
            switch (head) {
                case "feed": case "books": case "me":
                    if (ctx instanceof HomeActivity) ((HomeActivity) ctx).openTab(head);
                    break;
                case "write": case "compose":
                    if (ctx instanceof HomeActivity) ((HomeActivity) ctx).openComposer(); else Nav.compose(ctx);
                    break;
                case "messages": Nav.messages(ctx); break;
                case "notifications": Nav.notifications(ctx); break;
                case "search": Nav.search(ctx); break;
                case "settings": Nav.settings(ctx); break;
                case "drafts": Nav.drafts(ctx); break;
                case "my-books": Nav.myBooks(ctx); break;
                case "p": if (arg != null) Nav.post(ctx, arg, false); break;
                case "u": if (arg != null) Nav.profile(ctx, arg); break;
                case "b": if (arg != null) Nav.book(ctx, arg); break;
                default: break;
            }
        } catch (RuntimeException ignored) {
            // A bad link does nothing rather than crash.
        }
    }
}
