package in.mohammad.ramiz.confess.ui.settings;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;

import com.google.android.material.snackbar.Snackbar;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.security.PublicKey;
import java.security.Signature;
import java.util.Locale;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.core.MasterKey;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.data.api.ErrorCode;
import in.mohammad.ramiz.confess.databinding.ActivityDevicesBinding;
import in.mohammad.ramiz.confess.databinding.ItemDeviceBinding;
import in.mohammad.ramiz.confess.ui.auth.Biometrics;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * Settings → Lock & privacy → Devices. Every signed-in device, and the master device: the one
 * phone that alone can sign the others out (server: app/services/master_service.py).
 *
 * <p>Becoming master, and everything the master does (sign a device out, sign out all others,
 * step down), is confirmed with a strong biometric or the password lock. The biometric path signs a
 * server nonce with {@link MasterKey} (it only signs after the fingerprint / face check); the
 * password is checked by the server. Other devices see who the master is and can only sign
 * themselves out. With no master yet, the old rule holds: any device can sign the others out.
 */
public class DevicesActivity extends BaseActivity {

    private ActivityDevicesBinding b;

    private boolean busy;
    private boolean hasPassword;
    private boolean masterExists, iAmMaster, masterHasKey, canClaim, stale;
    @Nullable private String masterName;

    /** What to do with a proof once we have one; report the server's answer to {@link Finish}. */
    private interface ProofUse {
        void use(@NonNull JsonObject proof, @Nullable String newPublicKey, @NonNull Finish finish);
    }

    private interface Finish {
        void ok();

        void fail(@NonNull ApiException e);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityDevicesBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.scroll, false);
        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        b.refresh.setColorSchemeColors(ContextCompat.getColor(this, R.color.amber));
        b.refresh.setProgressBackgroundColorSchemeColor(ContextCompat.getColor(this, R.color.surface_high));
        b.refresh.setOnRefreshListener(this::load);

        b.masterAction.setOnClickListener(v -> claim());
        b.masterRelease.setOnClickListener(v -> confirmRelease());
        b.signOutAll.setOnClickListener(v -> confirmSignOutAll());
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    // ── Load / render ─────────────────────────────────────────────────────

    private void load() {
        Calls.enqueue(ApiClient.api().sessions(), new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject d) {
                b.refresh.setRefreshing(false);
                render(d);
            }

            @Override public void onError(ApiException e) {
                b.refresh.setRefreshing(false);
                sayError(e);
            }
        });
    }

    private static boolean bool(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e != null && !e.isJsonNull() && e.getAsBoolean();
    }

    private static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
    }

    private String deviceName(JsonObject s) {
        String device = str(s, "device");
        if ("web".equals(str(s, "platform"))) return getString(R.string.devices_web);
        return device.isEmpty() ? getString(R.string.devices_unknown) : device;
    }

    private void render(JsonObject d) {
        hasPassword = bool(d, "hasPassword");
        iAmMaster = bool(d, "isMe");
        canClaim = bool(d, "canClaim");
        stale = bool(d, "stale");
        JsonElement m = d.get("master");
        masterExists = m != null && m.isJsonObject();
        masterHasKey = masterExists && bool(m.getAsJsonObject(), "hasKey");
        masterName = masterExists ? deviceName(m.getAsJsonObject()) : null;
        boolean canProve = hasPassword || Biometrics.available(this);

        // Master card
        b.masterCard.setVisibility(View.VISIBLE);
        b.masterAction.setVisibility(View.GONE);
        b.masterRelease.setVisibility(View.GONE);
        if (iAmMaster) {
            b.masterTitle.setText(R.string.devices_master_me_title);
            b.masterBody.setText(R.string.devices_master_me_body);
            b.masterRelease.setVisibility(View.VISIBLE);
        } else if (masterExists) {
            b.masterTitle.setText(getString(R.string.devices_master_other_title, masterName));
            if (stale && canClaim) {
                b.masterBody.setText(canProve ? R.string.devices_master_stale_body : R.string.devices_master_needs_lock);
                b.masterAction.setText(R.string.devices_take_over);
                b.masterAction.setVisibility(View.VISIBLE);
                b.masterAction.setEnabled(canProve);
            } else {
                b.masterBody.setText(R.string.devices_master_other_body);
            }
        } else {
            b.masterTitle.setText(R.string.devices_master_none_title);
            b.masterBody.setText(canProve ? R.string.devices_master_none_body : R.string.devices_master_needs_lock);
            b.masterAction.setText(R.string.devices_make_master);
            b.masterAction.setVisibility(canClaim ? View.VISIBLE : View.GONE);
            b.masterAction.setEnabled(canProve);
        }

        // Devices
        boolean mayRevoke = !masterExists || iAmMaster;
        b.list.removeAllViews();
        JsonArray rows = d.has("sessions") && d.get("sessions").isJsonArray() ? d.getAsJsonArray("sessions") : new JsonArray();
        int others = 0;
        LayoutInflater inf = getLayoutInflater();
        for (int i = 0; i < rows.size(); i++) {
            JsonObject s = rows.get(i).getAsJsonObject();
            boolean current = bool(s, "current");
            if (!current) others++;
            ItemDeviceBinding r = ItemDeviceBinding.inflate(inf, b.list, false);
            r.divider.setVisibility(i == 0 ? View.GONE : View.VISIBLE);
            boolean web = "web".equals(str(s, "platform"));
            r.icon.setImageResource(web ? R.drawable.ic_globe : R.drawable.ic_smartphone);
            String name = deviceName(s);
            r.name.setText(name);
            r.master.setVisibility(bool(s, "master") ? View.VISIBLE : View.GONE);

            String rel = Formats.relative(str(s, "lastUsedAt"));
            if (!rel.isEmpty()) rel = rel.substring(0, 1).toLowerCase(Locale.getDefault()) + rel.substring(1);
            String platform = web ? getString(R.string.devices_web) : capitalize(str(s, "platform"));
            String version = str(s, "appVersion");
            String meta = version.isEmpty() || web ? getString(R.string.devices_meta, platform, rel)
                    : getString(R.string.devices_meta_version, platform, version, rel);
            if (current) meta = getString(R.string.devices_this) + " · " + meta;
            r.meta.setText(meta);
            if (current) r.icon.setColorFilter(ContextCompat.getColor(this, R.color.amber));

            boolean showSignOut = !current && mayRevoke;
            r.signOut.setVisibility(showSignOut ? View.VISIBLE : View.GONE);
            String id = str(s, "id");
            r.signOut.setOnClickListener(v -> confirmSignOut(id, name));
            b.list.addView(r.getRoot());
        }
        b.onlyMaster.setVisibility(masterExists && !iAmMaster && others > 0 ? View.VISIBLE : View.GONE);
        b.signOutAll.setVisibility(mayRevoke && others > 0 ? View.VISIBLE : View.GONE);
    }

    private static String capitalize(String s) {
        if (s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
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
                    Haptics.click(DevicesActivity.this);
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
        ConfessDialog.with(this)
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
        ConfessDialog.with(this)
                .icon(R.drawable.ic_log_out)
                .title(R.string.devices_sign_out_title)
                .body(getString(R.string.devices_sign_out_body, name))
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
        ConfessDialog.with(this)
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
                Haptics.click(DevicesActivity.this);
                if (n == 1) {
                    say(R.string.devices_done_signed_out);
                } else {
                    int count = data.has("revoked") ? data.get("revoked").getAsInt() : 0;
                    Note.ok(b.getRoot(), getResources().getQuantityString(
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
        boolean bio = Biometrics.available(this) && (claiming || (iAmMaster && masterHasKey));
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
                String nonce = str(c, "nonce"), sid = str(c, "sessionId");
                BiometricPrompt prompt = new BiometricPrompt(DevicesActivity.this,
                        ContextCompat.getMainExecutor(DevicesActivity.this),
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
                        .setTitle(getString(R.string.devices_bio_title))
                        .setSubtitle(getString(subtitle))
                        .setNegativeButtonText(getString(hasPassword ? R.string.devices_use_password : R.string.action_cancel))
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
        ConfessDialog.with(this)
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
                    if (claiming && Biometrics.available(this)) {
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
                                d.error(getString(R.string.error_wrong_password));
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
        if (!iAmMaster || !Biometrics.available(this)) return;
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
        Note.ok(b.getRoot(), res, Snackbar.LENGTH_SHORT).show();
    }

    private void sayError(@NonNull ApiException e) {
        Note.bad(b.getRoot(), e.userMessage(this), Snackbar.LENGTH_LONG).show();
    }
}
