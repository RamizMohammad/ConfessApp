package in.mohammad.ramiz.confess.ui.invite;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Analytics;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.data.model.InviteInfo;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.databinding.ActivityShareInviteBinding;
import in.mohammad.ramiz.confess.databinding.ViewInviteCardBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * Me → Share with friends. The person's own card — their avatar and invite code (CONF-XXXXX), plus
 * "find me as @alias" only when they switch it on (off every time the screen opens: anonymity is
 * the default) — shared as a 1080 × 1350 image with a short message and the link, straight to
 * WhatsApp / Instagram when installed, or through Android's share sheet.
 *
 * The link opens Google Play with the code in the install referrer; a friend who installs and signs
 * up is counted on the server (GET invites/me → joined) — the inviter is never told who it was.
 */
public class ShareInviteActivity extends BaseActivity {

    private static final String WHATSAPP = "com.whatsapp";
    private static final String INSTAGRAM = "com.instagram.android";
    /** The card is drawn at this size in dp and saved at 3× (Instagram's 4:5 portrait). */
    private static final int CARD_W_DP = 360, CARD_H_DP = 450;
    private static final int OUT_W = 1080, OUT_H = 1350;

    /** My code doesn't change: kept for this app run so the screen opens at once the next time. */
    @Nullable private static InviteInfo lastInfo;
    @Nullable private static String lastInfoFor;

    private ActivityShareInviteBinding b;
    private ViewInviteCardBinding card;
    @Nullable private InviteInfo info;
    @Nullable private Me me;
    private boolean showAlias;                                   // off by default, every time
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityShareInviteBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.bottom, true);
        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        me = SessionManager.get().cachedMe();
        card = ViewInviteCardBinding.inflate(getLayoutInflater(), b.cardHost, false);
        b.cardHost.addView(card.getRoot(), 0);
        b.cardHost.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> fitCard());
        bindCard(card);

        b.aliasRow.setOnClickListener(v -> {
            showAlias = !showAlias;
            b.aliasSwitch.setChecked(showAlias);
            Haptics.tick(this);
            bindCard(card);
        });
        b.aliasRow.setVisibility(me != null && me.alias != null ? View.VISIBLE : View.GONE);

        setUpTarget(b.toWhatsapp, WHATSAPP);
        setUpTarget(b.toInstagram, INSTAGRAM);
        b.toMore.setOnClickListener(v -> share(null, "more"));
        b.share.setOnClickListener(v -> share(null, "share"));
        b.copy.setOnClickListener(v -> copyLink());
        b.error.setOnClickListener(v -> load());

        String who = me != null ? me.id : null;
        if (lastInfo != null && who != null && who.equals(lastInfoFor)) show(lastInfo);
        load();
    }

    @Override
    protected void onDestroy() {
        io.shutdown();
        super.onDestroy();
    }

    // ── Data ──────────────────────────────────────────────────────────────

    private void load() {
        b.error.setVisibility(View.GONE);
        if (info == null) b.cardLoading.setVisibility(View.VISIBLE);
        Calls.enqueue(ApiClient.api().myInvites(), new ApiCallback<InviteInfo>() {
            @Override
            public void onSuccess(InviteInfo data) {
                if (isFinishing() || isDestroyed() || data == null || data.code == null) return;
                lastInfo = data;
                lastInfoFor = me != null ? me.id : null;
                show(data);
            }

            @Override
            public void onError(ApiException error) {
                if (isFinishing() || isDestroyed()) return;
                b.cardLoading.setVisibility(View.GONE);
                if (info == null) b.error.setVisibility(View.VISIBLE);   // a saved code keeps working
            }
        });
    }

    private void show(@NonNull InviteInfo data) {
        info = data;
        b.cardLoading.setVisibility(View.GONE);
        b.error.setVisibility(View.GONE);
        bindCard(card);
        b.joined.setVisibility(View.VISIBLE);
        b.joined.setText(data.joined > 0
                ? getResources().getQuantityString(R.plurals.invite_joined, data.joined, data.joined)
                : getString(R.string.invite_joined_none));
        for (View v : new View[]{b.share, b.copy, b.toWhatsapp, b.toInstagram, b.toMore}) v.setEnabled(true);
    }

    // ── The card ──────────────────────────────────────────────────────────

    private void bindCard(@NonNull ViewInviteCardBinding c) {
        c.avatar.setAvatar(me != null ? me.avatar : null);
        boolean alias = showAlias && me != null && me.alias != null;
        c.alias.setVisibility(alias ? View.VISIBLE : View.GONE);
        if (alias) c.alias.setText(getString(R.string.invite_card_alias, me.alias));
        c.code.setText(info != null && info.code != null ? info.code : "CONF-·····");
    }

    /** The preview: the real card, scaled down to the screen's width. */
    private void fitCard() {
        View v = card.getRoot();
        int avail = b.cardHost.getWidth();
        int w = dp(CARD_W_DP), h = dp(CARD_H_DP);
        if (avail <= 0) return;
        float s = Math.min(1f, avail / (float) w);
        v.setPivotX(0f);
        v.setPivotY(0f);
        v.setScaleX(s);
        v.setScaleY(s);
        v.setTranslationX((avail - w * s) / 2f);
        int hostH = Math.round(h * s);
        if (b.cardHost.getLayoutParams().height != hostH) {
            b.cardHost.getLayoutParams().height = hostH;
            b.cardHost.post(() -> b.cardHost.requestLayout());
        }
    }

    /** A fresh copy of the card drawn into a 1080 × 1350 picture (never the scaled preview). */
    @NonNull
    private Bitmap renderCard() {
        ViewInviteCardBinding c = ViewInviteCardBinding.inflate(getLayoutInflater());
        bindCard(c);
        View v = c.getRoot();
        int w = dp(CARD_W_DP), h = dp(CARD_H_DP);
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        Bitmap bmp = Bitmap.createBitmap(OUT_W, OUT_H, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.drawColor(ContextCompat.getColor(this, R.color.ink));   // no see-through corners in chats
        canvas.scale(OUT_W / (float) w, OUT_H / (float) h);
        v.draw(canvas);
        return bmp;
    }

    // ── Sharing ───────────────────────────────────────────────────────────

    /** WhatsApp / Instagram straight away, with their own icon — only when installed. */
    private void setUpTarget(@NonNull MaterialButton button, @NonNull String pkg) {
        Drawable icon = appIcon(pkg);
        if (icon == null) return;
        button.setIcon(icon);
        button.setVisibility(View.VISIBLE);
        button.setOnClickListener(v -> share(pkg, pkg.equals(WHATSAPP) ? "whatsapp" : "instagram"));
    }

    @Nullable
    private Drawable appIcon(@NonNull String pkg) {
        try {
            return getPackageManager().getApplicationIcon(pkg);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private void share(@Nullable String pkg, @NonNull String target) {
        InviteInfo data = info;
        if (data == null || data.code == null) return;
        Haptics.tick(this);
        Bitmap bmp = renderCard();
        String text = message(data);
        io.execute(() -> {
            Uri uri = save(bmp);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                Intent send = new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, text);
                if (uri != null) {
                    send.setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    send.setClipData(ClipData.newRawUri("", uri));         // returns void: not chainable
                } else {
                    send.setType("text/plain");                      // the picture failed: the link still goes
                }
                Bundle ev = new Bundle();
                ev.putString("target", target);
                ev.putString("alias", showAlias ? "on" : "off");
                Analytics.event("invite_share", ev);
                if (pkg != null) {
                    try {
                        startActivity(new Intent(send).setPackage(pkg));
                        return;
                    } catch (ActivityNotFoundException ignored) { }  // fall through to the share sheet
                }
                startActivity(Intent.createChooser(send, getString(R.string.invite_chooser)));
            });
        });
    }

    @Nullable
    private Uri save(@NonNull Bitmap bmp) {
        try {
            File dir = new File(getCacheDir(), "share");
            if (!dir.exists() && !dir.mkdirs()) return null;
            File f = new File(dir, "confess_invite.png");
            try (FileOutputStream out = new FileOutputStream(f)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            return FileProvider.getUriForFile(this, getPackageName() + ".share", f);
        } catch (IOException | IllegalArgumentException e) {
            return null;
        } finally {
            bmp.recycle();
        }
    }

    @NonNull
    private String message(@NonNull InviteInfo data) {
        String link = data.link != null ? data.link : "";
        return showAlias && me != null && me.alias != null
                ? getString(R.string.invite_message_alias, data.code, link, me.alias)
                : getString(R.string.invite_message, data.code, link);
    }

    private void copyLink() {
        InviteInfo data = info;
        if (data == null) return;
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(getString(R.string.invite_chooser), message(data)));
        Haptics.tick(this);
        Bundle ev = new Bundle();
        ev.putString("target", "copy");
        ev.putString("alias", showAlias ? "on" : "off");
        Analytics.event("invite_share", ev);
        Note.ok(b.root, R.string.invite_copied, Snackbar.LENGTH_SHORT).setAnchorView(b.bottom).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
