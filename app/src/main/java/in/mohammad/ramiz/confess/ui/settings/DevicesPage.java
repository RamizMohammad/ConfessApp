package in.mohammad.ramiz.confess.ui.settings;

import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.security.PublicKey;
import java.security.Signature;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.core.MasterKey;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.data.api.ErrorCode;
import in.mohammad.ramiz.confess.databinding.ViewRoomDeviceBinding;
import in.mohammad.ramiz.confess.databinding.ViewRoomRowBinding;
import in.mohammad.ramiz.confess.ui.auth.Biometrics;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.Note;

/**
 * The key rack: every signed-in device, and the master: the one phone that alone can sign the others out (server:
 * app/services/master_service.py). Signing a phone out drops its key in the room above ({@link KeyRack}).
 *
 * <p>Becoming master, and everything the master does (sign a device out, sign out all others,
 * step down), is confirmed with a strong biometric or the password lock. The biometric path signs a
 * server nonce with {@link MasterKey} (it only signs after the fingerprint / face check); the
 * password is checked by the server. Other devices see who the master is and can only sign
 * themselves out. With no master yet, the old rule holds: any device can sign the others out.
 */
final class DevicesPage extends RoomPage {

    private final ViewRoomDeviceBinding mine;
    private final TextView say;
    private final LinearLayout claim, others, all;
    private final ViewRoomRowBinding claimWords, retry;
    private final MaterialButton claimButton, release;
    private final Rows<JsonObject> rows;

    private long openedAt;
    private boolean busy, shown;
    private boolean hasPassword;
    private boolean masterExists, iAmMaster, masterHasKey;

    /** What to do with a proof once we have one; report the server's answer to {@link Finish}. */
    private interface ProofUse {
        void use(@NonNull JsonObject proof, @Nullable String newPublicKey, @NonNull Finish finish);
    }

    private interface Finish {
        void ok();

        void fail(@NonNull ApiException e);
    }

    DevicesPage(@NonNull SettingsActivity a) {
        super(a, RoomView.DEVICES);
        LinearLayout p = plate();
        mine = ViewRoomDeviceBinding.inflate(LayoutInflater.from(a), p, true);
        mine.icon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(a, R.color.amber)));
        crown(mine.master);

        say = text(0, R.style.TextAppearance_Confess_Support, R.color.text_soft);
        say.setTextSize(14);
        say.setPadding(px(4), 0, px(4), 0);
        add(say);

        claim = plate();
        claimWords = row(claim, R.drawable.ic_crown, R.string.devices_master_none_title, R.string.devices_master_none_body, null);
        claimWords.icon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(a, R.color.amber)));
        claimButton = (MaterialButton) LayoutInflater.from(a).inflate(R.layout.view_room_paper, claim, false);
        claimButton.setOnClickListener(v -> claim());
        claim.addView(claimButton);

        others = group(R.string.devices_also);
        rows = new Rows<>(others, s -> RoomThings.text(s, "id"), new Rows.Look<JsonObject>() {
            @NonNull
            @Override
            public View make(@NonNull ViewGroup in) {
                ViewRoomDeviceBinding r = ViewRoomDeviceBinding.inflate(LayoutInflater.from(a), in, false);
                crown(r.master);
                return r.getRoot();
            }

            @Override
            public void bind(@NonNull View row, @NonNull JsonObject s) {
                other(ViewRoomDeviceBinding.bind(row), s);
            }
        });

        all = plate();
        red(row(all, R.drawable.ic_log_out, R.string.devices_sign_out_all, 0, this::confirmSignOutAll));

        LinearLayout foot = new LinearLayout(a);
        foot.setGravity(Gravity.CENTER);
        release = (MaterialButton) LayoutInflater.from(a).inflate(R.layout.view_room_link, foot, false);
        release.setText(R.string.devices_release);
        release.setTextColor(ContextCompat.getColor(a, R.color.text_secondary));
        release.setOnClickListener(v -> confirmRelease());
        foot.addView(release);
        add(foot);

        LinearLayout again = plate();
        retry = row(again, R.drawable.ic_refresh, R.string.action_retry, 0, this::load);

        for (int i = 1; i < column.getChildCount(); i++) column.getChildAt(i).setVisibility(View.GONE);
        came(RoomThings.DEVICES);
    }

    /** "Master", with its crown. */
    private void crown(@NonNull TextView badge) {
        Drawable d = ContextCompat.getDrawable(a, R.drawable.ic_crown);
        if (d == null) return;
        d = d.mutate();
        d.setTint(ContextCompat.getColor(a, R.color.amber_light));
        d.setBounds(0, 0, px(15), px(15));
        badge.setCompoundDrawablesRelative(d, null, null, null);
    }

    @Override
    protected void opened() {
        openedAt = SystemClock.elapsedRealtime();
        load();
    }

    @Override
    protected void onResume() {
        // Back from another screen: a lock may have been set there
        if (a.at() == id && SystemClock.elapsedRealtime() - openedAt > 1500) load();
    }

    // ── Load / render ─────────────────────────────────────────────────────

    private void load() {
        a.ask(RoomThings.DEVICES, e -> {
            if (a.at() != id) return;
            sayError(e);
            if (!shown) ((View) retry.row.getParent()).setVisibility(View.VISIBLE);
        });
    }

    private String deviceName(JsonObject s) {
        String device = RoomThings.text(s, "device");
        if ("web".equals(RoomThings.text(s, "platform"))) return a.getString(R.string.devices_web);
        return device.isEmpty() ? a.getString(R.string.devices_unknown) : device;
    }

    @Override
    protected void came(int what) {
        JsonObject d = a.things().devices;
        if (what != RoomThings.DEVICES || d == null) return;
        hasPassword = RoomThings.is(d, "hasPassword");
        iAmMaster = RoomThings.is(d, "isMe");
        boolean canClaim = RoomThings.is(d, "canClaim"), stale = RoomThings.is(d, "stale");
        JsonElement m = d.get("master");
        masterExists = m != null && m.isJsonObject();
        masterHasKey = masterExists && RoomThings.is(m.getAsJsonObject(), "hasKey");
        String masterName = masterExists ? deviceName(m.getAsJsonObject()) : "";
        boolean canProve = hasPassword || Biometrics.available(a);

        List<JsonObject> phones = a.things().phones();
        ((View) mine.row.getParent()).setVisibility(View.GONE);
        if (!phones.isEmpty() && RoomThings.is(phones.get(0), "current")) {
            JsonObject me = phones.remove(0);
            ((View) mine.row.getParent()).setVisibility(View.VISIBLE);
            mine.name.setText(deviceName(me));
            String version = RoomThings.text(me, "appVersion");
            mine.about.setText(version.isEmpty() ? a.getString(R.string.devices_this) : a.getString(R.string.devices_this_version, version));
            mine.master.setVisibility(iAmMaster ? View.VISIBLE : View.GONE);
        }
        boolean alone = phones.isEmpty(), takes = canClaim && (!masterExists || !iAmMaster && stale), mayRevoke = !masterExists || iAmMaster;

        say.setVisibility(alone || masterExists && !takes ? View.VISIBLE : View.GONE);
        say.setText(alone ? a.getString(R.string.devices_say_alone) : iAmMaster ? a.getString(R.string.devices_say_master)
                : a.getString(R.string.devices_say_other, masterName));

        claim.setVisibility(takes ? View.VISIBLE : View.GONE);
        claimWords.title.setText(masterExists ? a.getString(R.string.devices_master_stale_title, masterName) : a.getString(R.string.devices_master_none_title));
        claimWords.subtitle.setText(!canProve ? R.string.devices_master_needs_lock : masterExists ? R.string.devices_master_stale_body
                : R.string.devices_master_none_body);
        claimButton.setText(masterExists ? R.string.devices_take_over : R.string.devices_make_master);
        claimButton.setEnabled(canProve);
        claimButton.setAlpha(canProve ? 1f : DIM);

        boolean here = shown && a.at() == id;
        rows.set(phones, here);
        // The last one slides away first, then its plate goes
        View group = (View) others.getParent();
        if (alone && here && group.getVisibility() == View.VISIBLE) group.postDelayed(() -> {
            if (a.things().phones().size() < 2) group.setVisibility(View.GONE);
        }, 380);
        else group.setVisibility(alone ? View.GONE : View.VISIBLE);
        all.setVisibility(mayRevoke && !alone ? View.VISIBLE : View.GONE);
        ((View) release.getParent()).setVisibility(iAmMaster ? View.VISIBLE : View.GONE);
        ((View) retry.row.getParent()).setVisibility(View.GONE);
        if (!shown) {
            shown = true;
            if (a.at() == id) enter(true, 0);
        }
    }

    private void other(@NonNull ViewRoomDeviceBinding r, @NonNull JsonObject s) {
        boolean web = "web".equals(RoomThings.text(s, "platform")), master = RoomThings.is(s, "master");
        r.icon.setImageResource(web ? R.drawable.ic_globe : R.drawable.ic_smartphone);
        String name = deviceName(s), version = RoomThings.text(s, "appVersion"), id = RoomThings.text(s, "id");
        CharSequence ago = Formats.ago(a, RoomThings.text(s, "lastUsedAt"));
        r.name.setText(name);
        r.about.setText(version.isEmpty() || web ? ago : a.getString(R.string.devices_meta_version, ago, version));
        r.master.setVisibility(master ? View.VISIBLE : View.GONE);
        r.out.setVisibility(!masterExists || iAmMaster ? View.VISIBLE : View.GONE);
        r.out.setContentDescription(a.getString(R.string.devices_sign_out_cd, name));
        r.out.setOnClickListener(v -> confirmSignOut(id, name));
    }

    // ── Actions ───────────────────────────────────────────────────────────

    private void claim() {
        if (busy) return;
        prove("claim", null, true, R.string.devices_bio_claim, (proof, newKey, f) -> {
            JsonObject body = new JsonObject();
            body.add("proof", proof);
            if (newKey != null) body.addProperty("publicKey", newKey);
            Calls.enqueue(ApiClient.api().claimMaster(body), new ApiCallback<JsonObject>() {
                @Override public void onSuccess(JsonObject data) {
                    f.ok();
                    Haptics.click(a);
                    say(R.string.devices_done_master);
                    load();
                }

                @Override public void onError(ApiException e) {
                    f.fail(e);
                    load();
                }
            });
        });
    }

    private void confirmRelease() {
        if (busy) return;
        ConfessDialog.with(a)
                .icon(R.drawable.ic_crown)
                .title(R.string.devices_release_title)
                .body(R.string.devices_release_body)
                .primary(R.string.devices_release, d -> {
                    d.dismiss();
                    prove("release", "-", false, R.string.devices_release, (proof, newKey, f) -> {
                        Calls.enqueue(ApiClient.api().releaseMaster(wrap(proof)), new ApiCallback<JsonObject>() {
                            @Override public void onSuccess(JsonObject data) {
                                f.ok();
                                MasterKey.delete();
                                say(R.string.devices_done_released);
                                load();
                            }

                            @Override public void onError(ApiException e) {
                                f.fail(e);
                            }
                        });
                    });
                })
                .secondary(R.string.action_cancel, null)
                .show();
    }

    private void confirmSignOut(@NonNull String id, @NonNull String name) {
        if (busy) return;
        ConfessDialog.with(a)
                .icon(R.drawable.ic_log_out)
                .title(R.string.devices_sign_out_title)
                .body(a.getString(R.string.devices_sign_out_body, name))
                .danger()
                .primary(R.string.devices_sign_out, d -> {
                    d.dismiss();
                    if (!masterExists) {
                        busy = true;
                        Calls.enqueue(ApiClient.api().deleteSession(id), signedOut(null, 1));
                        return;
                    }
                    prove("revoke", id, false, R.string.devices_sign_out, (proof, newKey, f) ->
                            Calls.enqueue(ApiClient.api().signOutDevice(id, wrap(proof)), signedOut(f, 1)));
                })
                .secondary(R.string.action_cancel, null)
                .show();
    }

    private void confirmSignOutAll() {
        if (busy) return;
        ConfessDialog.with(a)
                .icon(R.drawable.ic_log_out)
                .title(R.string.devices_sign_out_all_title)
                .body(R.string.devices_sign_out_all_body)
                .danger()
                .primary(R.string.devices_sign_out, d -> {
                    d.dismiss();
                    if (!masterExists) {
                        busy = true;
                        Calls.enqueue(ApiClient.api().signOutOthers(new JsonObject()), signedOut(null, -1));
                        return;
                    }
                    prove("revoke_others", "-", false, R.string.devices_sign_out_all, (proof, newKey, f) ->
                            Calls.enqueue(ApiClient.api().signOutOthers(wrap(proof)), signedOut(f, -1)));
                })
                .secondary(R.string.action_cancel, null)
                .show();
    }

    /** n = 1: one device; -1: read {revoked} from the reply. */
    private ApiCallback<JsonObject> signedOut(@Nullable Finish f, int n) {
        return new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject data) {
                busy = false;
                if (f != null) f.ok();
                Haptics.click(a);
                if (n == 1) {
                    say(R.string.devices_done_signed_out);
                } else {
                    int count = data.has("revoked") ? data.get("revoked").getAsInt() : 0;
                    Note.ok(a.root(), a.getResources().getQuantityString(
                            R.plurals.devices_done_signed_out_n, count, count), Snackbar.LENGTH_SHORT).show();
                }
                load();
            }

            @Override public void onError(ApiException e) {
                busy = false;
                if (f != null) f.fail(e);
                else sayError(e);
                if (e.is(ErrorCode.MASTER_ONLY)) load();          // someone became master meanwhile
            }
        };
    }

    private static JsonObject wrap(JsonObject proof) {
        JsonObject body = new JsonObject();
        body.add("proof", proof);
        return body;
    }

    // ── Proof: biometric (Keystore signature) or password ─────────────────

    /**
     * Gets a proof for {@code action}, then hands it to {@code use}. Biometric first when this phone
     * can (claiming: a new key is made; otherwise only when the server holds this phone's key);
     * "Use password" or no usable key → the password lock.
     */
    private void prove(@NonNull String action, @Nullable String target, boolean claiming,
                       @StringRes int subtitle, @NonNull ProofUse use) {
        boolean bio = Biometrics.available(a) && (claiming || (iAmMaster && masterHasKey));
        if (bio) {
            PublicKey pub = null;
            if (claiming) {
                try {
                    pub = MasterKey.create();
                } catch (Exception e) {
                    pub = null;
                }
            }
            Signature sig = (!claiming || pub != null) ? MasterKey.signer() : null;
            if (sig != null) {
                biometric(action, claiming ? MasterKey.keyId(pub) : target, sig, pub, claiming, subtitle, use);
                return;
            }
        }
        password(action, claiming, use);
    }

    private void biometric(@NonNull String action, @Nullable String target, @NonNull Signature sig,
                           @Nullable PublicKey pub, boolean claiming, @StringRes int subtitle,
                           @NonNull ProofUse use) {
        busy = true;
        JsonObject body = new JsonObject();
        body.addProperty("action", action);
        Calls.enqueue(ApiClient.api().masterChallenge(body), new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject c) {
                String nonce = RoomThings.text(c, "nonce"), sid = RoomThings.text(c, "sessionId");
                BiometricPrompt prompt = new BiometricPrompt(a,
                        ContextCompat.getMainExecutor(a),
                        new BiometricPrompt.AuthenticationCallback() {
                            @Override
                            public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                                BiometricPrompt.CryptoObject co = result.getCryptoObject();
                                String signature;
                                try {
                                    signature = MasterKey.sign(co.getSignature(),
                                            MasterKey.message(action, sid, target, nonce));
                                } catch (Exception e) {
                                    busy = false;
                                    password(action, claiming, use);
                                    return;
                                }
                                JsonObject proof = new JsonObject();
                                proof.addProperty("nonce", nonce);
                                proof.addProperty("signature", signature);
                                use.use(proof, pub != null ? MasterKey.encode(pub) : null, new Finish() {
                                    @Override public void ok() { busy = false; }

                                    @Override public void fail(@NonNull ApiException e) {
                                        busy = false;
                                        sayError(e);
                                    }
                                });
                            }

                            @Override
                            public void onAuthenticationError(int code, @NonNull CharSequence msg) {
                                busy = false;
                                if (code == BiometricPrompt.ERROR_NEGATIVE_BUTTON && hasPassword) {
                                    password(action, claiming, use);
                                }
                            }
                        });
                BiometricPrompt.PromptInfo info = new BiometricPrompt.PromptInfo.Builder()
                        .setTitle(a.getString(R.string.devices_bio_title))
                        .setSubtitle(a.getString(subtitle))
                        .setNegativeButtonText(a.getString(hasPassword ? R.string.devices_use_password : R.string.action_cancel))
                        .setConfirmationRequired(true)
                        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                        .build();
                prompt.authenticate(info, new BiometricPrompt.CryptoObject(sig));
            }

            @Override public void onError(ApiException e) {
                busy = false;
                sayError(e);
            }
        });
    }

    private void password(@NonNull String action, boolean claiming, @NonNull ProofUse use) {
        if (!hasPassword) {
            say(R.string.devices_master_needs_lock);
            return;
        }
        ConfessDialog.with(a)
                .icon(R.drawable.ic_lock)
                .title(R.string.devices_password_title)
                .body(R.string.devices_password_body)
                .password(R.string.password_current_hint)
                .primary(R.string.devices_continue, d -> {
                    String pw = d.text();
                    if (pw.isEmpty()) return;
                    d.busy(true);
                    busy = true;
                    JsonObject proof = new JsonObject();
                    proof.addProperty("password", pw);
                    // Claiming with the password still registers a key, so next time a finger will do.
                    String newKey = null;
                    if (claiming && Biometrics.available(a)) {
                        try {
                            newKey = MasterKey.encode(MasterKey.create());
                        } catch (Exception ignored) {
                            newKey = null;
                        }
                    }
                    use.use(proof, newKey, new Finish() {
                        @Override public void ok() {
                            busy = false;
                            d.done(null);
                            if (!claiming && !"release".equals(action)) rekeyIfNeeded(pw);
                        }

                        @Override public void fail(@NonNull ApiException e) {
                            busy = false;
                            d.busy(false);
                            if (e.is(ErrorCode.WRONG_PASSWORD)) {
                                d.error(a.getString(R.string.error_wrong_password));
                            } else {
                                d.dismiss();
                                sayError(e);
                            }
                        }
                    });
                })
                .secondary(R.string.action_cancel, null)
                .show();
    }

    /**
     * The master just proved itself with the password because this phone had no usable key (none
     * registered, or fingerprints changed). Quietly register a fresh one so a finger works next time.
     */
    private void rekeyIfNeeded(@NonNull String password) {
        if (!iAmMaster || !Biometrics.available(a)) return;
        if (masterHasKey && MasterKey.exists() && MasterKey.signer() != null) return;
        String key;
        try {
            key = MasterKey.encode(MasterKey.create());
        } catch (Exception e) {
            return;
        }
        JsonObject proof = new JsonObject();
        proof.addProperty("password", password);
        JsonObject body = new JsonObject();
        body.add("proof", proof);
        body.addProperty("publicKey", key);
        Calls.enqueue(ApiClient.api().claimMaster(body), new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject data) { masterHasKey = true; }

            @Override public void onError(ApiException e) { }
        });
    }

    // ── Bits ──────────────────────────────────────────────────────────────

    private void say(@StringRes int res) {
        Note.ok(a.root(), res, Snackbar.LENGTH_SHORT).show();
    }

    private void sayError(@NonNull ApiException e) {
        Note.bad(a.root(), e.userMessage(a), Snackbar.LENGTH_LONG).show();
    }
}
