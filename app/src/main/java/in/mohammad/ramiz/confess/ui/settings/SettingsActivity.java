package in.mohammad.ramiz.confess.ui.settings;

import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.gson.JsonObject;

import in.mohammad.ramiz.confess.BuildConfig;
import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.core.LockPrefs;
import in.mohammad.ramiz.confess.core.push.Push;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.drafts.Drafts;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.ErrorCode;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.ActivityRepository;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.databinding.ActivitySettingsBinding;
import in.mohammad.ramiz.confess.databinding.DialogTextInputBinding;
import in.mohammad.ramiz.confess.databinding.ViewSettingRowBinding;
import in.mohammad.ramiz.confess.ui.auth.Biometrics;
import in.mohammad.ramiz.confess.ui.auth.GoogleAuth;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.base.Router;
import in.mohammad.ramiz.confess.ui.dev.DesignCheckActivity;
import in.mohammad.ramiz.confess.ui.entry.GuidelinesActivity;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * S12 · Settings. Old: the 8-button grid in ProfileFragment + UpdatePassBio.
 *
 *  (card)          my aura + alias → edit profile
 *  Appearance      → paper / text tone, bursts, Me page            (AppearanceActivity)
 *  Bottom bar      → tab order, floating / docked, glass / solid   (NavBarSettingsActivity)
 *  Notifications   push on/off (server) · which kinds
 *  Lock & privacy  → password, auto-lock, fingerprint, private screen (SecurityActivity)
 *  People          blocked people
 *  Support         request a feature · guidelines · privacy policy
 *  Account         sign out · delete account (type your alias to confirm)
 *
 * Rows that open a screen show where things stand ("On · fingerprint", "Dimmed · Slider").
 */
public class SettingsActivity extends BaseActivity {

    private ActivitySettingsBinding b;
    private final UserRepository users = new UserRepository();
    @Nullable private Me me;
    private boolean busy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivitySettingsBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.scroll, false);
        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        SettingRows.setup(b.appearance, R.drawable.ic_eye, R.string.settings_appearance_row);
        SettingRows.setup(b.language, R.drawable.ic_globe, R.string.settings_language_row);
        SettingRows.chevron(b.language);
        b.language.row.setOnClickListener(v -> startActivity(new android.content.Intent(this, LanguageActivity.class)));
        SettingRows.setup(b.navBar, R.drawable.ic_dock, R.string.settings_navbar);
        SettingRows.subtitle(b.navBar, R.string.settings_navbar_row_sub);
        SettingRows.setup(b.reading, R.drawable.ic_book_open, R.string.settings_reading_row);
        SettingRows.setup(b.push, R.drawable.ic_bell, R.string.settings_push);
        SettingRows.setup(b.pushSystem, R.drawable.ic_settings, R.string.settings_notif_types);
        SettingRows.setup(b.security, R.drawable.ic_lock, R.string.settings_security_row);
        SettingRows.setup(b.devices, R.drawable.ic_smartphone, R.string.devices_row);
        SettingRows.subtitle(b.devices, R.string.devices_row_sub);
        SettingRows.setup(b.blocked, R.drawable.ic_ban, R.string.blocked_title);
        SettingRows.setup(b.messagesRow, R.drawable.ic_chats, R.string.dm_settings_title);
        SettingRows.subtitle(b.messagesRow, R.string.dm_settings_row_sub);
        // Check for updates (Google Play) · Rate Confess (its Play Store page)
        SettingRows.setup(b.updates, R.drawable.ic_refresh, R.string.update_row);
        SettingRows.chevron(b.updates);
        SettingRows.value(b.updates, getString(R.string.update_row_value, BuildConfig.VERSION_NAME));
        b.updates.row.setOnClickListener(v -> in.mohammad.ramiz.confess.core.AppUpdates.checkNow(this, b.getRoot()));
        SettingRows.setup(b.rate, R.drawable.ic_star, R.string.rate_row);
        SettingRows.chevron(b.rate);
        SettingRows.subtitle(b.rate, R.string.rate_row_sub);
        b.rate.row.setOnClickListener(v -> in.mohammad.ramiz.confess.core.RateApp.openStore(this));
        SettingRows.setup(b.tour, R.drawable.ic_sliders, R.string.settings_tour);
        SettingRows.chevron(b.tour);
        SettingRows.subtitle(b.tour, R.string.settings_tour_sub);
        b.tour.row.setOnClickListener(v -> in.mohammad.ramiz.confess.ui.tour.Tour.open(this));
        SettingRows.setup(b.whatsNew, R.drawable.ic_sparkles, R.string.drawer_whats_new);
        SettingRows.chevron(b.whatsNew);
        SettingRows.value(b.whatsNew, getString(R.string.whatsnew_version, BuildConfig.VERSION_NAME));
        b.whatsNew.row.setOnClickListener(v -> in.mohammad.ramiz.confess.ui.whatsnew.WhatsNewActivity.open(this, true));
        // Letty (beta): internal test builds only (LETTY_BETA=true in secrets.properties)
        // (release builds show "coming soon" on the Letty tab instead: NavBar.lettyReal)
        boolean letty = in.mohammad.ramiz.confess.ui.home.NavBar.lettyReal();
        b.lettyGroup.setVisibility(letty ? android.view.View.VISIBLE : android.view.View.GONE);
        if (letty) {
            SettingRows.setup(b.letty, R.drawable.ic_chats, R.string.letty_row);
            SettingRows.chevron(b.letty);
            SettingRows.subtitle(b.letty, R.string.letty_row_sub);
            b.letty.row.setOnClickListener(v -> startActivity(
                    new android.content.Intent(this, in.mohammad.ramiz.confess.ui.letty.LettyActivity.class)));
        }
        SettingRows.setup(b.feature, R.drawable.ic_lightbulb, R.string.settings_feature);
        SettingRows.setup(b.bugReport, R.drawable.ic_bug, R.string.settings_bug);
        SettingRows.setup(b.guidelines, R.drawable.ic_shield, R.string.settings_guidelines);
        SettingRows.setup(b.privacy, R.drawable.ic_lock, R.string.settings_privacy_policy);
        SettingRows.setup(b.signOut, R.drawable.ic_log_out, R.string.settings_sign_out);
        SettingRows.setup(b.deleteAccount, R.drawable.ic_trash, R.string.settings_delete_title);

        SettingRows.toggle(b.push);
        for (in.mohammad.ramiz.confess.databinding.ViewSettingRowBinding r : new in.mohammad.ramiz.confess.databinding.ViewSettingRowBinding[]{
                b.appearance, b.navBar, b.reading, b.pushSystem, b.security, b.devices, b.messagesRow, b.blocked, b.feature, b.bugReport, b.guidelines, b.privacy}) {
            SettingRows.chevron(r);
        }
        SettingRows.subtitle(b.appearance, R.string.settings_appearance_sub);
        SettingRows.subtitle(b.reading, R.string.settings_reading_sub);
        SettingRows.subtitle(b.push, R.string.settings_push_sub);
        SettingRows.subtitle(b.pushSystem, R.string.settings_notif_types_sub);
        SettingRows.subtitle(b.security, R.string.settings_security_sub);
        SettingRows.subtitle(b.feature, R.string.settings_feature_sub);
        SettingRows.subtitle(b.bugReport, R.string.settings_bug_sub);
        SettingRows.subtitle(b.deleteAccount, R.string.settings_delete_row_sub);
        SettingRows.danger(b.signOut, getColor(R.color.brick_text));
        SettingRows.danger(b.deleteAccount, getColor(R.color.brick_text));

        b.profileCard.setOnClickListener(v -> startActivity(new Intent(this, EditProfileActivity.class)));
        b.appearance.row.setOnClickListener(v -> startActivity(new Intent(this, AppearanceActivity.class)));
        b.navBar.row.setOnClickListener(v -> startActivity(new Intent(this, NavBarSettingsActivity.class)));
        b.reading.row.setOnClickListener(v -> in.mohammad.ramiz.confess.ui.books.reader.ReaderSettingsSheet.show(this,
                in.mohammad.ramiz.confess.ui.books.reader.ReaderPrefs.load(this),
                new in.mohammad.ramiz.confess.ui.books.reader.ReaderSettingsSheet.Listener() {
                    @Override public void onLayout() { renderReading(); }
                }));
        b.security.row.setOnClickListener(v -> startActivity(new Intent(this, SecurityActivity.class)));
        b.devices.row.setOnClickListener(v -> startActivity(new Intent(this, DevicesActivity.class)));
        b.push.row.setOnClickListener(v -> onPushTapped());
        b.pushSystem.row.setOnClickListener(v -> startActivity(new Intent(this, NotificationSettingsActivity.class)));
        b.messagesRow.row.setOnClickListener(v -> in.mohammad.ramiz.confess.ui.nav.Nav.messageSettings(this));
        b.blocked.row.setOnClickListener(v -> startActivity(
                new Intent(this, in.mohammad.ramiz.confess.ui.people.BlockedActivity.class)));
        b.feature.row.setOnClickListener(v -> startActivity(new Intent(this, FeatureRequestActivity.class)));
        b.bugReport.row.setOnClickListener(v -> startActivity(FeatureRequestActivity.bug(this)));
        b.guidelines.row.setOnClickListener(v -> startActivity(new Intent(this, GuidelinesActivity.class)
                .putExtra(GuidelinesActivity.EXTRA_READ_ONLY, true)));
        b.privacy.row.setOnClickListener(v -> openWeb("privacy"));
        b.signOut.row.setOnClickListener(v -> confirmSignOut());
        b.deleteAccount.row.setOnClickListener(v -> confirmDelete());

        b.version.setText(getString(R.string.settings_version, BuildConfig.VERSION_NAME));
        if (BuildConfig.DEBUG) {                             // test builds: every shared part of the look on one page
            b.version.setOnLongClickListener(v -> {
                startActivity(new Intent(this, DesignCheckActivity.class));
                return true;
            });
        }
        render(SessionManager.get().cachedMe());
    }

    @Override
    protected void onResume() {
        super.onResume();
        render(me != null ? me : SessionManager.get().cachedMe());   // back from a sub-screen: new summaries
        SettingRows.value(b.language, in.mohammad.ramiz.confess.data.locale.AppLanguage.current(this).nativeName);
        in.mohammad.ramiz.confess.ui.journey.JourneyPill.bind(b.journeyPill, b.journeyText, b.journeyPoints);
        refresh();
    }

    private void refresh() {
        users.me(new ApiCallback<Me>() {
            @Override public void onSuccess(Me m) { render(m); }
            @Override public void onError(ApiException e) { }
        });
    }

    /** Reading: "19 · Newsreader". */
    private void renderReading() {
        in.mohammad.ramiz.confess.ui.books.reader.ReaderPrefs r = in.mohammad.ramiz.confess.ui.books.reader.ReaderPrefs.load(this);
        SettingRows.value(b.reading, getString(R.string.settings_reading_value, r.sizeSp,
                getString(in.mohammad.ramiz.confess.ui.components.ReadingFonts.name(r.font))));
    }

    private void render(@Nullable Me m) {
        // Appearance: how bursts look, "Slider"
        int burst = in.mohammad.ramiz.confess.ui.feed.Bursts.mode(this);
        String bursts = getString(burst == in.mohammad.ramiz.confess.ui.feed.Bursts.STACK ? R.string.burst_mode_stack
                : burst == in.mohammad.ramiz.confess.ui.feed.Bursts.SEPARATE ? R.string.burst_mode_separate
                : R.string.burst_mode_slider);
        SettingRows.value(b.appearance, bursts);
        // Bottom bar: "Floating · Glass 55%" / "Docked · Solid"
        String place = getString(in.mohammad.ramiz.confess.ui.home.NavBar.floating(this)
                ? R.string.navbar_style_floating : R.string.navbar_style_attached);
        SettingRows.value(b.navBar, in.mohammad.ramiz.confess.ui.home.NavBar.material(this)
                == in.mohammad.ramiz.confess.ui.home.NavBar.MATERIAL_GLASS
                ? getString(R.string.settings_navbar_value_glass, place,
                        in.mohammad.ramiz.confess.ui.home.NavBar.glassOpacity(this))
                : getString(R.string.settings_navbar_value_solid, place));
        renderReading();
        if (m == null) return;
        me = m;
        b.avatar.setAvatar(m.avatar);
        b.avatar.setStoryAlias(m.alias);                 // my story ring (green while one is for Close friends)
        b.alias.setText("@" + m.alias);
        b.push.toggle.setChecked(m.pushEnabled);
        // Lock & privacy: "Off" / "On" / "On · fingerprint"
        SettingRows.value(b.security, !m.hasPassword ? getString(R.string.settings_security_off)
                : m.biometricEnabled ? getString(R.string.settings_security_on_bio)
                : getString(R.string.settings_security_on));
    }

    // ── Notifications ────────────────────────────────────────────────────────

    private void onPushTapped() {
        if (busy || me == null) return;
        boolean on = !me.pushEnabled;
        busy = true;
        b.push.toggle.setChecked(on);
        Haptics.tick(this);
        new ActivityRepository().setPushEnabled(on, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject data) {
                busy = false;
                say(on ? R.string.push_on_done : R.string.push_off_done);
                if (on) Push.sync(SettingsActivity.this);
                refresh();
            }
            @Override public void onError(ApiException e) {
                busy = false;
                b.push.toggle.setChecked(!on);
                sayError(e);
            }
        });
    }

    // ── Account ──────────────────────────────────────────────────────────────

    private void confirmSignOut() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.signout_title)
                .setMessage(R.string.signout_body)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.signout_confirm, (d, w) -> {
                    Push.signOut(this);
                    Router.toWelcome(this);
                })
                .show();
    }

    /** Old app deleted with one tap. Now: type your alias to confirm. */
    private void confirmDelete() {
        if (me == null) return;
        String alias = me.alias;
        DialogTextInputBinding d = DialogTextInputBinding.inflate(LayoutInflater.from(this));
        d.input.setHint(R.string.delete_account_hint);
        d.input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.delete_account_title)
                .setMessage(getString(R.string.settings_delete_body) + "\n\n" + getString(R.string.delete_account_body, alias))
                .setView(d.getRoot())
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.delete_account_confirm, null)
                .show();
        View confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        confirm.setEnabled(false);
        d.input.addTextChangedListener(new in.mohammad.ramiz.confess.ui.util.SimpleTextWatcher(t -> {
            String typed = t == null ? "" : t.toString().trim();
            if (typed.startsWith("@")) typed = typed.substring(1);
            confirm.setEnabled(typed.equalsIgnoreCase(alias));
        }));
        confirm.setOnClickListener(v -> {
            v.setEnabled(false);
            dialog.setCancelable(false);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText(R.string.delete_account_working);
            String userId = me.id;
            users.deleteAccount(new ApiCallback<JsonObject>() {
                @Override public void onSuccess(JsonObject data) {
                    dialog.dismiss();
                    Drafts.get(SettingsActivity.this).clearAll(userId);
                    GoogleAuth.signOut(SettingsActivity.this);
                    android.widget.Toast.makeText(SettingsActivity.this, R.string.delete_account_done,
                            android.widget.Toast.LENGTH_LONG).show();
                    Router.toWelcome(SettingsActivity.this);
                }
                @Override public void onError(ApiException e) {
                    dialog.setCancelable(true);
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText(R.string.delete_account_confirm);
                    v.setEnabled(true);
                    d.layout.setError(e.userMessage(SettingsActivity.this));
                }
            });
        });
    }

    // ── Messages ─────────────────────────────────────────────────────────────

    private void say(@StringRes int res) {
        Snackbar.make(b.getRoot(), res, Snackbar.LENGTH_SHORT).show();
    }

    private void sayError(ApiException e) {
        Snackbar.make(b.getRoot(), e.userMessage(this), Snackbar.LENGTH_LONG).show();
    }

    /** The Confess website — privacy policy, guidelines, child safety, delete account. */
    public static final String WEBSITE_URL = "https://www.confessapp.in/";

    /** A page on the Confess website in the browser. */
    private void openWeb(@androidx.annotation.NonNull String path) {
        String base = WEBSITE_URL;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(base + path)));
        } catch (android.content.ActivityNotFoundException e) {
            android.widget.Toast.makeText(this, base + path, android.widget.Toast.LENGTH_LONG).show();
        }
    }
}
