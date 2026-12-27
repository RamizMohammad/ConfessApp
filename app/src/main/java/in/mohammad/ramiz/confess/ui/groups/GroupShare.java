package in.mohammad.ramiz.confess.ui.groups;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.model.Groups;
import in.mohammad.ramiz.confess.databinding.ViewGroupStoryBinding;
import in.mohammad.ramiz.confess.ui.components.Say;

/** The ways a group's link goes out of the app. */
final class GroupShare {

    private static final String WHATSAPP = "com.whatsapp", INSTAGRAM = "com.instagram.android";

    private GroupShare() { }

    @NonNull
    private static String says(@NonNull Context c, @NonNull Groups.Whole g) {
        return c.getString(g.keeper ? R.string.group_share_mine : R.string.group_share, g.name, g.link);
    }

    /** A message with the link in it. */
    static void whatsapp(@NonNull Activity a, @NonNull Groups.Whole g) {
        go(a, new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, says(a, g)), WHATSAPP);
    }

    static void copy(@NonNull Context c, @NonNull Groups.Whole g) {
        ClipboardManager cm = c.getSystemService(ClipboardManager.class);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(g.name, g.link));
    }

    /** Fill the picture; its faces need a moment before {@link #instagram}. Nobody's own Confess face is on it, nor mine. */
    static void picture(@NonNull ViewGroupStoryBinding v, @NonNull Groups.Whole g) {
        List<Groups.Card> far = new ArrayList<>();
        String[] moods = {null, null, null, "listen", "advice", "heartbreak", "happy", "vent", "listen"};
        for (String m : moods) {
            Groups.Card c = null;
            if (m != null) {
                c = new Groups.Card();
                c.id = m;
                c.mood = m;
            }
            far.add(c);
        }
        v.valley.stand(far);
        v.name.setText(g.name);
        v.line.setText(g.line);
        List<Groups.Person> others = new ArrayList<>();
        for (Groups.Person p : g.members) if (!p.id.equals(g.me) && p.alias == null) others.add(p);
        v.ring.setMood(g.mood);
        v.ring.show(others, null);
    }

    /** The picture for a story; the link is copied for Instagram's link sticker. */
    static void instagram(@NonNull Activity a, @NonNull View picture, @NonNull Groups.Whole g) {
        int w = picture.getWidth(), h = picture.getHeight();
        if (w == 0 || h == 0) return;
        Bitmap bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.scale(1080f / w, 1920f / h);
        picture.draw(c);
        copy(a, g);
        new Thread(() -> {
            Uri uri = save(a, bmp);
            a.runOnUiThread(() -> {
                if (!GroupUi.alive(a)) return;
                if (uri == null) {
                    whatsapp(a, g);                   // no room for the picture: the link still goes
                    return;
                }
                Say.ok(a, R.string.group_copied_story);
                Intent send = new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                send.setClipData(ClipData.newRawUri("", uri));
                go(a, send, INSTAGRAM);
            });
        }, "group-picture").start();
    }

    /** Straight to the app; without it, whatever the phone has. */
    private static void go(@NonNull Activity a, @NonNull Intent send, @NonNull String app) {
        try {
            a.startActivity(new Intent(send).setPackage(app));
        } catch (ActivityNotFoundException e) {
            a.startActivity(Intent.createChooser(send, null));
        }
    }

    @Nullable
    private static Uri save(@NonNull Context c, @NonNull Bitmap bmp) {
        try {
            File dir = new File(c.getCacheDir(), "share");
            if (!dir.exists() && !dir.mkdirs()) return null;
            File f = new File(dir, "confess_group.png");
            try (FileOutputStream out = new FileOutputStream(f)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            return FileProvider.getUriForFile(c, c.getPackageName() + ".share", f);
        } catch (IOException | IllegalArgumentException e) {
            return null;
        } finally {
            bmp.recycle();
        }
    }
}
