package in.mohammad.ramiz.confess.ui.onboarding;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.Spanned;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.chip.Chip;

import java.security.SecureRandom;
import java.text.DateFormatSymbols;
import java.time.LocalDate;
import java.time.Period;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.GuidelinesReminder;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.ErrorCode;
import in.mohammad.ramiz.confess.data.api.Pending;
import in.mohammad.ramiz.confess.data.model.AliasAvailability;
import in.mohammad.ramiz.confess.data.model.Gender;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.model.RegisterRequest;
import in.mohammad.ramiz.confess.data.repo.AuthRepository;
import in.mohammad.ramiz.confess.databinding.ActivityWelcomeBinding;
import in.mohammad.ramiz.confess.databinding.StepBirthdayBinding;
import in.mohammad.ramiz.confess.databinding.StepFaceBinding;
import in.mohammad.ramiz.confess.databinding.StepLockBinding;
import in.mohammad.ramiz.confess.databinding.StepNameBinding;
import in.mohammad.ramiz.confess.databinding.StepPromisesBinding;
import in.mohammad.ramiz.confess.databinding.ViewJoinPromiseBinding;
import in.mohammad.ramiz.confess.ui.auth.Biometrics;
import in.mohammad.ramiz.confess.ui.auth.OnboardingDraft;
import in.mohammad.ramiz.confess.ui.avatar.AvatarStudioActivity;
import in.mohammad.ramiz.confess.ui.base.Router;
import in.mohammad.ramiz.confess.ui.components.AuraAvatarView;
import in.mohammad.ramiz.confess.ui.components.AvatarGallery;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec;
import in.mohammad.ramiz.confess.ui.components.CardPanel;
import in.mohammad.ramiz.confess.ui.components.CardPanel.Stand;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.DetailsForm;
import in.mohammad.ramiz.confess.ui.components.DuskView;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.entry.GuidelinesActivity;
import in.mohammad.ramiz.confess.ui.util.Motion;
import in.mohammad.ramiz.confess.ui.util.SimpleTextWatcher;
import retrofit2.Call;

/**
 * Joining, on the same page as welcome: one question per step, while the evening goes on behind them
 * and their paper card fills in.
 *
 *   promises → name → birthday → face → lock → going in
 *
 *  - promises: five short ones (18+ is in the button); the full guidelines are a tap away
 *  - name: 3 to 15 of [A-Za-z0-9_], checked live: free, taken (with free ones to tap) or not allowed
 *  - birthday: wheels, 18+ (the law asks for it), and an optional phone number
 *  - face: eight ready-made looks; Female / Male (optional) only suggests faces, and is kept private
 *  - lock: an optional password (8 to 64), and opening with a fingerprint
 *  - going in: the card goes into an envelope while the account is created (POST auth/register); the
 *    light comes out of its seal once the server said yes, otherwise the envelope gives the card back
 *    and the step with the problem opens
 *
 * What they chose lives in {@link OnboardingDraft} (memory only), so the page can be drawn again.
 */
public final class JoinFlow {

    public interface Host {
        /** They went back out of it: welcome again. */
        void leftJoining();
    }

    private static final int PROMISES = 0, NAME = 1, BIRTHDAY = 2, FACE = 3, LOCK = 4, GOING = 5;
    private static final String S_STEP = "join_step";
    private static final DuskView.Look[] LOOKS = {DuskView.PROMISES, DuskView.NAME, DuskView.BIRTHDAY, DuskView.FACE, DuskView.LOCK};
    private static final Stand[] STANDS = {new Stand(236, -1, 1f, 0f), new Stand(230, 126, .86f, -2f),
            new Stand(262, 158, .94f, 2f), new Stand(282, 172, 1f, -1.5f), new Stand(298, 176, 1f, 1.5f)};
    private static final Pattern ALIAS = Pattern.compile("^[A-Za-z0-9_]{3,15}$");
    private static final long DEBOUNCE_MS = 450;

    private final AppCompatActivity activity;
    private final ActivityWelcomeBinding b;
    private final Host host;
    private final CardPanel panel;
    private final AuthRepository auth = new AuthRepository();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SecureRandom random = new SecureRandom();
    private final View[] pages = new View[5], fills = new View[5];
    private final ActivityResultLauncher<Intent> studio;
    private int step = -1;

    /** Made in the activity's onCreate (it registers for the avatar studio's answer). */
    public JoinFlow(@NonNull AppCompatActivity activity, @NonNull ActivityWelcomeBinding b, @NonNull Host host) {
        this.activity = activity;
        this.b = b;
        this.host = host;
        panel = new CardPanel(b.panel, b.steps, b.card, 48);
        studio = activity.registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), res -> {
            if (res.getResultCode() != AppCompatActivity.RESULT_OK || res.getData() == null) return;
            String spec = res.getData().getStringExtra(AvatarStudioActivity.EXTRA_SPEC);
            if (AvatarSpec.isSpec(spec) && face != null) choose(spec, true);
        });
        b.back.setOnClickListener(v -> back());
        for (int i = 0; i < 5; i++) {
            FrameLayout line = new FrameLayout(activity);
            line.setBackgroundResource(R.drawable.bg_step_line);
            line.setBackgroundTintList(ColorStateList.valueOf(0x33FFFFFF));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.setMarginStart(dp(6));
            View fill = new View(activity);
            fill.setBackgroundResource(R.drawable.bg_step_line);
            fill.setBackgroundTintList(ContextCompat.getColorStateList(activity, R.color.amber));
            fill.setPivotX(0f);
            fill.setScaleX(0f);
            line.addView(fill, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            b.lines.addView(line, lp);
            fills[i] = fill;
        }
    }

    public boolean active() {
        return step >= 0;
    }

    public void insets(int status, int navigation, int ime) {
        panel.insets(status, navigation, ime);
    }

    /** A new Google account, and its token is in the draft: the first step. */
    public void start() {
        show(PROMISES, true);
    }

    public void save(@NonNull Bundle out) {
        if (step >= 0) out.putInt(S_STEP, Math.min(step, LOCK));
    }

    /** The page is drawn again (language, theme): go on where they were, or false when they weren't joining. */
    public boolean restore(@Nullable Bundle state) {
        int was = state == null ? -1 : state.getInt(S_STEP, -1);
        if (was < 0) return false;
        OnboardingDraft d = OnboardingDraft.get();
        if (d == null || d.googleIdToken == null) {           // the app was closed meanwhile, and the token with it
            Say.bad(activity, R.string.register_expired);
            return false;
        }
        if (AvatarSpec.isSpec(d.avatar)) chosen = AvatarSpec.parse(d.avatar).encode();
        if (was > NAME && d.alias == null) was = NAME;
        if (was > BIRTHDAY && d.dob == null) was = BIRTHDAY;
        show(was, false);
        return true;
    }

    public void destroy() {
        handler.removeCallbacksAndMessages(null);
        if (checking != null) checking.cancel();
        if (registering != null) registering.cancel();
    }

    /** One step back; out of the first one, welcome again. */
    public void back() {
        if (step == GOING) return;                            // the envelope is on its way
        if (step <= PROMISES) {
            leave();
            return;
        }
        show(step - 1, true);
    }

    private void leave() {
        hideKeyboard();
        OnboardingDraft.clear();
        handler.removeCallbacksAndMessages(null);
        step = -1;
        panel.leave();
        away(b.card);
        away(b.stepBar);
        for (int i = 0; i < pages.length; i++) pages[i] = null;       // someone else may join next
        name = null;
        birthday = null;
        face = null;
        lock = null;
        chosen = null;
        build = 0;
        handler.postDelayed(b.steps::removeAllViews, 340);
        host.leftJoining();
    }

    private void away(@NonNull View v) {
        v.animate().cancel();
        v.animate().alpha(0f).setDuration(200).withEndAction(() -> v.setVisibility(View.INVISIBLE)).start();
    }

    // ── From step to step ────────────────────────────────────────────────────

    private void show(int to, boolean animate) {
        boolean first = step < 0;
        if (first) handler.removeCallbacksAndMessages(null);
        View old = step >= 0 && step < GOING ? pages[step] : null;
        if (first) b.steps.removeAllViews();
        if (to != NAME && to != LOCK) hideKeyboard();
        View page = page(to);
        step = to;
        if (page.getParent() == null) b.steps.addView(page);
        for (View p : pages) {
            if (p == null || p == page || p == old) continue;
            p.animate().cancel();
            p.setVisibility(View.GONE);
        }
        if (old != null && old != page) {
            old.animate().cancel();
            if (animate && Motion.enabled()) {
                old.animate().alpha(0f).setDuration(130).withEndAction(() -> old.setVisibility(View.GONE)).start();
            } else {
                old.setVisibility(View.GONE);
            }
        }
        page.animate().cancel();
        page.setAlpha(1f);
        page.setVisibility(View.VISIBLE);
        ViewGroup column = page.findViewById(R.id.column), bottom = page.findViewById(R.id.bottom);
        page.<androidx.core.widget.NestedScrollView>findViewById(R.id.scroll).scrollTo(0, 0);
        panel.stand(STANDS[to], column, bottom, animate);
        if (animate) rise(column, bottom);
        if (animate) b.dusk.go(LOOKS[to]); else b.dusk.set(LOOKS[to]);

        b.stepBar.animate().cancel();
        b.stepBar.setVisibility(View.VISIBLE);
        b.stepBar.animate().alpha(1f).setDuration(animate ? 260 : 0).start();
        for (int i = 0; i < fills.length; i++) {
            fills[i].animate().scaleX(i <= to ? 1f : 0f).setInterpolator(Motion.ARRIVE).setDuration(animate ? 420 : 0).start();
        }
        b.lines.setContentDescription(activity.getString(R.string.join_step, to + 1));
        ViewCompat.setAccessibilityPaneTitle(page, activity.getString(R.string.join_step, to + 1));

        card(to, animate);
        if (to == NAME && (name.aliasInput.getText() == null || name.aliasInput.getText().length() == 0)) {
            handler.postDelayed(() -> {
                if (step == NAME) showKeyboard(name.aliasInput);
            }, animate ? 460 : 0);
        }
    }

    /** What the paper card shows on this step. */
    private void card(int to, boolean animate) {
        OnboardingDraft d = OnboardingDraft.get();
        if (to == PROMISES) {
            if (b.card.getVisibility() == View.VISIBLE) away(b.card);
            return;
        }
        if (to != LOCK) b.card.sealed(false);
        b.card.name(to == NAME ? typed() : d == null ? "" : d.alias);
        b.card.turn(to == BIRTHDAY, animate);
        String now = chosen;
        if (now == null) b.card.face(null, false);
        else {
            if (animate && to == FACE) handler.postDelayed(() -> b.card.face(now, true), 420);
            else b.card.face(now, false);
        }
        if (b.card.getVisibility() == View.VISIBLE) return;
        if (animate) handler.postDelayed(() -> {
            if (step == to && b.card.getVisibility() != View.VISIBLE) b.card.post(panel::deal);
        }, 120);
        else b.card.setVisibility(View.VISIBLE);
    }

    /** The lines of a page come up one after another; the buttons last. */
    private void rise(@NonNull ViewGroup column, @NonNull ViewGroup bottom) {
        if (!Motion.enabled()) return;
        int n = 0;
        for (ViewGroup g : new ViewGroup[]{column, bottom}) {
            for (int i = 0; i < g.getChildCount(); i++) {
                View v = g.getChildAt(i);
                if (v.getVisibility() != View.VISIBLE) continue;
                v.animate().cancel();
                v.setAlpha(0f);
                v.setTranslationY(dp(18));
                v.animate().alpha(1f).translationY(0f).setStartDelay(110 + 45L * n++).setDuration(320).setInterpolator(Motion.ARRIVE).start();
            }
        }
    }

    @NonNull
    private View page(int which) {
        if (pages[which] == null) {
            switch (which) {
                case PROMISES: pages[which] = promises(); break;
                case NAME: pages[which] = name(); break;
                case BIRTHDAY: pages[which] = birthday(); break;
                case FACE: pages[which] = face(); break;
                default: pages[which] = lock(); break;
            }
        }
        return pages[which];
    }

    @Nullable
    private OnboardingDraft draft() {
        OnboardingDraft d = OnboardingDraft.get();
        if (d != null && d.googleIdToken != null) return d;
        Say.bad(activity, R.string.register_expired);
        leave();
        return null;
    }

    // ── 1 · Five promises ────────────────────────────────────────────────────

    private View promises() {
        StepPromisesBinding p = StepPromisesBinding.inflate(activity.getLayoutInflater(), b.steps, false);
        promise(p.promise1, R.drawable.ic_eye_off, R.string.promise_1, R.string.promise_1_sub);
        promise(p.promise2, R.drawable.ic_heart, R.string.promise_2, R.string.promise_2_sub);
        promise(p.promise3, R.drawable.ic_shield, R.string.promise_3, R.string.promise_3_sub);
        promise(p.promise4, R.drawable.ic_lightbulb, R.string.promise_4, R.string.promise_4_sub);
        promise(p.promise5, R.drawable.ic_book, R.string.promise_5, R.string.promise_5_sub);
        p.read.setOnClickListener(v -> activity.startActivity(new Intent(activity, GuidelinesActivity.class)));
        p.promise.setOnClickListener(v -> {
            OnboardingDraft d = draft();
            if (d == null || step != PROMISES) return;
            d.guidelinesAccepted = true;
            GuidelinesReminder.markSeen(activity);
            Haptics.click(activity);
            show(NAME, true);
        });
        return p.getRoot();
    }

    private void promise(@NonNull ViewJoinPromiseBinding row, @DrawableRes int icon, @StringRes int title, @StringRes int body) {
        row.icon.setImageResource(icon);
        row.title.setText(title);
        row.body.setText(body);
    }

    // ── 2 · The name ─────────────────────────────────────────────────────────

    private enum Check { RULES, CHECKING, FREE, TAKEN, NOT_ALLOWED, OFFLINE }

    @Nullable private StepNameBinding name;
    @Nullable private Call<AliasAvailability> checking;
    private Check check = Check.RULES;
    private String checkedAlias = "";
    /** Last answer for checkedAlias (reason, and free ones like it). */
    @Nullable private AliasAvailability answer;

    private View name() {
        StepNameBinding n = StepNameBinding.inflate(activity.getLayoutInflater(), b.steps, false);
        name = n;
        // Only characters the server takes (a space becomes an underscore)
        InputFilter allowed = (CharSequence src, int start, int end, Spanned dest, int dStart, int dEnd) -> {
            StringBuilder out = new StringBuilder();
            boolean changed = false;
            for (int i = start; i < end; i++) {
                char c = src.charAt(i);
                if (Character.isLetterOrDigit(c) && c < 128 || c == '_') out.append(c);
                else {
                    if (c == ' ') out.append('_');
                    changed = true;
                }
            }
            return changed ? out.toString() : null;
        };
        n.aliasInput.setFilters(new InputFilter[]{allowed, new InputFilter.LengthFilter(15)});
        n.aliasInput.addTextChangedListener(new SimpleTextWatcher(t -> typed(t.trim())));
        n.aliasInput.setOnEditorActionListener((v, action, event) -> {
            if (n.next.isEnabled()) nameNext();
            return true;
        });
        n.shuffle.setOnClickListener(v -> {
            Haptics.tick(activity);
            ideas(AliasSuggestions.next(3));
        });
        n.next.setOnClickListener(v -> nameNext());
        ideas(AliasSuggestions.next(3));
        OnboardingDraft d = OnboardingDraft.get();
        if (d != null && d.alias != null) n.aliasInput.setText(d.alias);
        return n.getRoot();
    }

    @NonNull
    private String typed() {
        return name == null || name.aliasInput.getText() == null ? "" : name.aliasInput.getText().toString().trim();
    }

    private void typed(@NonNull String alias) {
        handler.removeCallbacks(ask);
        if (checking != null) checking.cancel();
        checkedAlias = "";
        if (step == NAME) b.card.name(alias);
        if (!ALIAS.matcher(alias).matches()) {
            checked(Check.RULES, null);
            return;
        }
        checked(Check.CHECKING, null);
        handler.postDelayed(ask, DEBOUNCE_MS);
    }

    private final Runnable ask = this::askServer;

    private void askServer() {
        String alias = typed();
        checking = auth.aliasAvailable(alias, new ApiCallback<AliasAvailability>() {
            @Override
            public void onSuccess(AliasAvailability a) {
                if (name == null || !alias.equals(typed())) return;       // they went on typing
                checkedAlias = alias;
                checked(!a.valid ? Check.RULES : !a.isAllowed() ? Check.NOT_ALLOWED : a.available ? Check.FREE : Check.TAKEN, a);
                if (check == Check.NOT_ALLOWED || check == Check.TAKEN) Haptics.reject(activity);
            }

            @Override
            public void onError(ApiException e) {
                if (name != null && alias.equals(typed())) checked(Check.OFFLINE, null);
            }
        });
    }

    private void checked(@NonNull Check now, @Nullable AliasAvailability a) {
        StepNameBinding n = name;
        if (n == null) return;
        boolean hadFree = check == Check.TAKEN;
        check = now;
        answer = a;
        List<String> free = new ArrayList<>();
        if (now == Check.TAKEN && a != null && a.suggestions != null) {
            for (String s : a.suggestions) if (s != null && ALIAS.matcher(s).matches()) free.add(s);
        }
        switch (now) {
            case CHECKING: says(activity.getString(R.string.alias_checking), R.color.text_secondary, 0); break;
            case FREE: says(activity.getString(R.string.join_name_yours), R.color.sage, R.drawable.ic_check); break;
            case TAKEN: says(activity.getString(free.isEmpty() ? R.string.join_name_taken_only : R.string.join_name_taken), R.color.brick_text, 0); break;
            case NOT_ALLOWED: says(reason(a), R.color.brick_text, 0); break;
            case OFFLINE: says(activity.getString(R.string.join_name_offline), R.color.text_secondary, R.drawable.ic_wifi_off); break;
            default: says(activity.getString(R.string.join_name_rules), R.color.text_secondary, 0); break;
        }
        if (!free.isEmpty()) ideas(free.toArray(new String[0]));
        else if (hadFree) ideas(AliasSuggestions.next(3));
        n.shuffle.setVisibility(free.isEmpty() ? View.VISIBLE : View.GONE);
        n.aliasLayout.setBoxStrokeColorStateList(ContextCompat.getColorStateList(activity,
                now == Check.TAKEN || now == Check.NOT_ALLOWED ? R.color.brick_text : R.color.sl_input_stroke));
        n.next.setEnabled(now == Check.FREE);
        if (step == NAME) panel.again();
    }

    private void says(@NonNull CharSequence text, @ColorRes int color, @DrawableRes int icon) {
        if (name == null) return;
        int c = ContextCompat.getColor(activity, color);
        name.status.setText(text);
        name.status.setTextColor(c);
        name.status.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
        name.status.setCompoundDrawableTintList(ColorStateList.valueOf(c));
    }

    /** Not allowed: one calm line on why. */
    @NonNull
    private String reason(@Nullable AliasAvailability a) {
        String why = a == null ? null : a.reason;
        @StringRes int res = AliasAvailability.REASON_IDENTITY.equals(why) ? R.string.alias_not_allowed_identity
                : AliasAvailability.REASON_HATEFUL.equals(why) ? R.string.alias_not_allowed_hateful
                : AliasAvailability.REASON_OFFENSIVE.equals(why) ? R.string.alias_not_allowed_offensive : 0;
        return res != 0 ? activity.getString(res) : a != null && a.message != null ? a.message : activity.getString(R.string.alias_not_allowed);
    }

    private void ideas(@NonNull String[] names) {
        if (name == null) return;
        name.ideas.removeAllViews();
        for (String s : names) {
            Chip chip = new Chip(activity);
            chip.setText(s);
            chip.setCheckable(false);
            chip.setOnClickListener(v -> {
                Haptics.tick(activity);
                name.aliasInput.setText(s);
                name.aliasInput.setSelection(s.length());
            });
            name.ideas.addView(chip);
        }
    }

    private void nameNext() {
        OnboardingDraft d = draft();
        if (d == null || step != NAME || check != Check.FREE || !checkedAlias.equals(typed())) return;
        d.alias = checkedAlias;
        Haptics.click(activity);
        show(BIRTHDAY, true);
    }

    // ── 3 · The birthday ─────────────────────────────────────────────────────

    @Nullable private StepBirthdayBinding birthday;
    private int firstYear;
    /** They turned a wheel: until then the date on them is only where they start. */
    private boolean turned;

    private View birthday() {
        StepBirthdayBinding p = StepBirthdayBinding.inflate(activity.getLayoutInflater(), b.steps, false);
        birthday = p;
        int thisYear = LocalDate.now().getYear();
        firstYear = thisYear - 100;
        LocalDate at = LocalDate.of(thisYear - 24, 6, 15);
        OnboardingDraft d = OnboardingDraft.get();
        turned = false;
        if (d != null && d.dob != null) {
            try {
                at = LocalDate.parse(d.dob);
                turned = true;
            } catch (RuntimeException ignored) {
                // start over
            }
        }
        Locale l = locale();
        List<String> days = new ArrayList<>(), months = new ArrayList<>(), years = new ArrayList<>();
        for (int i = 1; i <= 31; i++) days.add(String.format(l, "%d", i));
        String[] names = DateFormatSymbols.getInstance(l).getMonths();
        for (int i = 0; i < 12; i++) months.add(names[i]);
        for (int i = firstYear; i <= thisYear; i++) years.add(String.format(l, "%d", i));
        p.day.setup(activity.getString(R.string.wheel_day), days, at.getDayOfMonth() - 1, this::wheel);
        p.month.setup(activity.getString(R.string.wheel_month), months, at.getMonthValue() - 1, this::wheel);
        p.year.setup(activity.getString(R.string.wheel_year), years, at.getYear() - firstYear, this::wheel);

        p.phoneRow.setOnClickListener(v -> {
            p.phoneRow.setVisibility(View.GONE);
            p.phoneLayout.setVisibility(View.VISIBLE);
            panel.again();
            showKeyboard(p.phoneInput);
        });
        p.phoneInput.addTextChangedListener(new SimpleTextWatcher(t -> p.phoneLayout.setError(null)));
        if (d != null && d.phone != null && !d.phone.isEmpty()) {
            p.phoneRow.setVisibility(View.GONE);
            p.phoneLayout.setVisibility(View.VISIBLE);
            p.phoneInput.setText(d.phone);
        }
        p.whyAsk.setOnClickListener(v -> {
            boolean phone = p.phoneLayout.getVisibility() == View.VISIBLE;
            ConfessDialog.with(activity)
                    .icon(R.drawable.ic_help)
                    .title(phone ? R.string.details_phone_why_title : R.string.details_dob_why_title)
                    .body(phone ? R.string.details_phone_why_body : R.string.details_dob_why_body)
                    .single()
                    .primary(R.string.details_got_it, ConfessDialog::dismiss)
                    .show();
        });
        p.next.setOnClickListener(v -> birthdayNext());
        date();
        return p.getRoot();
    }

    private void wheel(int index, boolean byHand) {
        StepBirthdayBinding p = birthday;
        if (p == null) return;
        if (byHand) turned = true;
        int last = YearMonth.of(firstYear + p.year.picked(), p.month.picked() + 1).lengthOfMonth();
        if (p.day.picked() >= last) p.day.turnTo(last - 1);              // no 31 February
        date();
    }

    @NonNull
    private LocalDate picked(@NonNull StepBirthdayBinding p) {
        YearMonth m = YearMonth.of(firstYear + p.year.picked(), p.month.picked() + 1);
        return m.atDay(Math.min(p.day.picked() + 1, m.lengthOfMonth()));
    }

    private static boolean grownUp(@NonNull LocalDate born) {
        return Period.between(born, LocalDate.now()).getYears() >= DetailsForm.MIN_AGE;
    }

    /** The date on the wheels, on the back of the card and in the words above. */
    private void date() {
        StepBirthdayBinding p = birthday;
        if (p == null) return;
        LocalDate born = picked(p);
        boolean ok = grownUp(born);
        b.card.born(turned ? DateTimeFormatter.ofPattern("d MMMM yyyy", locale()).format(born) : "");
        young(turned && !ok);
        p.next.setEnabled(turned && ok);
    }

    private void young(boolean on) {
        if (birthday == null) return;
        birthday.why.setText(on ? R.string.join_young : R.string.join_birthday_sub);
        birthday.why.setTextColor(ContextCompat.getColor(activity, on ? R.color.brick_text : R.color.text_soft));
        if (step == BIRTHDAY) panel.again();
    }

    private void birthdayNext() {
        OnboardingDraft d = draft();
        StepBirthdayBinding p = birthday;
        if (d == null || p == null || step != BIRTHDAY) return;
        LocalDate born = picked(p);
        if (!turned || !grownUp(born)) return;
        String raw = p.phoneInput.getText() == null ? "" : p.phoneInput.getText().toString().trim(), phone = "";
        if (p.phoneLayout.getVisibility() == View.VISIBLE && !raw.isEmpty()) {
            phone = DetailsForm.normalize(raw);
            if (phone == null) {
                Haptics.reject(activity);
                p.phoneLayout.setError(activity.getString(R.string.join_phone_wrong));
                panel.again();
                return;
            }
        }
        d.dob = born.toString();
        d.phone = phone;
        Haptics.click(activity);
        show(FACE, true);
    }

    // ── 4 · The face ─────────────────────────────────────────────────────────

    /** The faces on the two choices: same skin and backdrop, so the difference is the person. */
    private static final String FEMALE = "av1:k3.a0.h13.c1.e0.i0.b0.n0.m11.s0.f0.r1.g0.x0.y0.o8.d13.p0.z0.u3";
    private static final String MALE = "av1:k3.a4.h2.c0.e0.i0.b0.n0.m11.s0.f7.r0.g0.x0.y2.o3.d13.p0.z0.u6";

    @Nullable private StepFaceBinding face;
    /** What will be sent ("av1:…"). */
    @Nullable private String chosen;
    /** Who they say they are, and which faces to offer: 1 female, 2 male (the builds of AvatarSpec), 0 not said. */
    private int build;
    private final List<Integer> shown = new ArrayList<>();
    private final List<View> cells = new ArrayList<>();

    private View face() {
        StepFaceBinding p = StepFaceBinding.inflate(activity.getLayoutInflater(), b.steps, false);
        face = p;
        OnboardingDraft d = OnboardingDraft.get();
        build = d == null ? 0 : d.avatarBuild;
        chosen = d != null && AvatarSpec.isSpec(d.avatar) ? AvatarSpec.parse(d.avatar).encode() : null;
        p.femaleFace.setAvatar(FEMALE);
        p.maleFace.setAvatar(MALE);
        p.female.setOnClickListener(v -> who(1));
        p.male.setOnClickListener(v -> who(2));
        p.shuffle.setOnClickListener(v -> {
            Haptics.tick(activity);
            boolean own = AvatarGallery.indexOf(chosen) < 0;
            looks(false);
            choose(own ? chosen : AvatarGallery.spec(shown.get(0)), !own);
        });
        p.own.setOnClickListener(v -> studio.launch(AvatarStudioActivity.intent(activity, chosen, true)
                .putExtra(AvatarStudioActivity.EXTRA_BUILD, build)));
        p.next.setOnClickListener(v -> {
            if (draft() == null || step != FACE) return;
            Haptics.click(activity);
            show(LOCK, true);
        });
        markWho();
        looks(true);
        choose(chosen == null ? AvatarGallery.spec(shown.get(0)) : chosen, false);
        return p.getRoot();
    }

    /** Tapping the picked one again takes it back. The face only changes when it's one of the other ones. */
    private void who(int tapped) {
        build = build == tapped ? 0 : tapped;
        OnboardingDraft d = OnboardingDraft.get();
        if (d != null) d.avatarBuild = build;
        markWho();
        looks(true);
        AvatarSpec now = AvatarSpec.parse(chosen);
        boolean fits = build == 0 || AvatarSpec.build(now.get(AvatarSpec.Part.BODY)) == build;
        if (fits) choose(chosen, false);
        else if (AvatarGallery.indexOf(chosen) >= 0) choose(AvatarGallery.spec(shown.get(0)), true);
        else choose(now.as(build).encode(), true);            // one they made: keep what they made
        Haptics.tick(activity);
    }

    private void markWho() {
        if (face == null) return;
        face.female.setSelected(build == 1);
        face.male.setSelected(build == 2);
    }

    /** Eight looks, other ones each time; {@code keep}: the one they have stays in sight. */
    private void looks(boolean keep) {
        StepFaceBinding p = face;
        if (p == null) return;
        p.faces.removeAllViews();
        cells.clear();
        shown.clear();
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < AvatarGallery.size(); i++) if (build == 0 || AvatarGallery.build(i) == build) all.add(i);
        Collections.shuffle(all, random);
        Integer mine = chosen == null ? -1 : AvatarGallery.indexOf(chosen);
        if (all.remove(mine) && keep) all.add(0, mine);
        shown.addAll(all.subList(0, Math.min(8, all.size())));
        int face = dp(62), ring = dp(72), gap = dp(5);
        for (int i = 0; i < shown.size(); i++) {
            int look = shown.get(i);
            FrameLayout cell = new FrameLayout(activity);
            FrameLayout round = new FrameLayout(activity);
            round.setBackgroundResource(R.drawable.bg_face_picked);
            AuraAvatarView v = new AuraAvatarView(activity);
            v.setAvatar(AvatarGallery.spec(look));
            v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            round.addView(v, new FrameLayout.LayoutParams(face, face, Gravity.CENTER));
            cell.addView(round, new FrameLayout.LayoutParams(ring, ring, Gravity.CENTER));
            cell.setContentDescription(AvatarGallery.name(activity, look));
            cell.setOnClickListener(x -> choose(AvatarGallery.spec(look), true));
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.height = ring + gap;
            p.faces.addView(cell, lp);
            cells.add(cell);
            if (!keep && Motion.enabled()) {                  // dealt anew
                v.setScaleX(.8f);
                v.setScaleY(.8f);
                v.setAlpha(0f);
                v.animate().scaleX(1f).scaleY(1f).alpha(1f).setStartDelay(22L * i).setDuration(240).setInterpolator(Motion.SPRING).start();
            }
        }
    }

    private void choose(@Nullable String spec, boolean byHand) {
        if (spec == null || face == null) return;
        chosen = AvatarSpec.parse(spec).encode();
        OnboardingDraft d = OnboardingDraft.get();
        if (d != null) d.avatar = chosen;
        int look = AvatarGallery.indexOf(chosen);
        for (int i = 0; i < cells.size(); i++) cells.get(i).setSelected(shown.get(i) == look);
        face.own.setText(look >= 0 ? R.string.join_face_own : R.string.avs_edit);
        if (byHand) {
            Haptics.tick(activity);
            b.card.face(chosen, true);
        } else if (step == FACE) {
            b.card.face(chosen, false);
        }
    }

    // ── 5 · The lock ─────────────────────────────────────────────────────────

    @Nullable private StepLockBinding lock;
    /** We flip the switch ourselves (so it doesn't ask for a finger again). */
    private boolean settingFinger;

    private View lock() {
        StepLockBinding p = StepLockBinding.inflate(activity.getLayoutInflater(), b.steps, false);
        lock = p;
        p.fingerRow.setVisibility(Biometrics.available(activity) ? View.VISIBLE : View.GONE);
        p.passwordInput.addTextChangedListener(new SimpleTextWatcher(t -> {
            strength(t);
            p.seal.setEnabled(t.length() >= 8);
        }));
        p.passwordInput.setOnEditorActionListener((v, action, event) -> {
            if (p.seal.isEnabled()) seal();
            return true;
        });
        p.finger.setOnCheckedChangeListener((v, on) -> {
            if (!on || settingFinger) return;                 // only someone turning it on proves it's their finger
            finger(false);
            Biometrics.prompt(activity, activity.getString(R.string.bio_prompt_title), activity.getString(R.string.bio_prompt_subtitle),
                    new Biometrics.Callback() {
                        @Override
                        public void onSuccess() {
                            Haptics.click(activity);
                            finger(true);
                        }

                        @Override
                        public void onFailure(@NonNull CharSequence why) {
                            Say.bad(activity, R.string.bio_failed);
                        }
                    });
        });
        p.seal.setOnClickListener(v -> seal());
        p.skip.setOnClickListener(v -> {
            OnboardingDraft d = draft();
            if (d == null || step != LOCK) return;
            d.password = null;
            d.biometricEnabled = false;
            b.card.sealed(false);
            goIn();
        });
        OnboardingDraft d = OnboardingDraft.get();
        if (d != null && d.password != null) {
            p.passwordInput.setText(d.password);
            finger(d.biometricEnabled);
        }
        strength(password());
        return p.getRoot();
    }

    private void finger(boolean on) {
        if (lock == null) return;
        settingFinger = true;
        lock.finger.setChecked(on);
        settingFinger = false;
    }

    @NonNull
    private String password() {
        return lock == null || lock.passwordInput.getText() == null ? "" : lock.passwordInput.getText().toString();
    }

    private void strength(@NonNull String pw) {
        StepLockBinding p = lock;
        if (p == null) return;
        int s = howStrong(pw);
        @ColorRes int on = s <= 1 ? R.color.brick_text : s == 2 ? R.color.amber : R.color.sage;
        View[] segs = {p.seg1, p.seg2, p.seg3};
        for (int i = 0; i < 3; i++) segs[i].setBackgroundTintList(ContextCompat.getColorStateList(activity, i < s ? on : R.color.line));
        boolean enough = pw.length() >= 8;
        p.strength.setText(!enough ? R.string.join_lock_min : s == 1 ? R.string.strength_weak : s == 2 ? R.string.strength_fair : R.string.strength_strong);
        p.strength.setTextColor(ContextCompat.getColor(activity, enough ? on : R.color.text_secondary));
    }

    /** 0 empty, 1 weak, 2 fair, 3 strong. */
    private static int howStrong(@NonNull String pw) {
        if (pw.isEmpty()) return 0;
        if (pw.length() < 8) return 1;
        int score = pw.length() >= 12 ? 2 : 1;
        boolean lower = false, upper = false, digit = false, symbol = false;
        for (char c : pw.toCharArray()) {
            if (Character.isLowerCase(c)) lower = true;
            else if (Character.isUpperCase(c)) upper = true;
            else if (Character.isDigit(c)) digit = true;
            else symbol = true;
        }
        if (lower && upper || digit && (lower || upper)) score++;
        if (symbol) score++;
        return Math.min(3, score);
    }

    /** The password is the seal: pressed onto the card, and in they go. */
    private void seal() {
        OnboardingDraft d = draft();
        if (d == null || lock == null || step != LOCK || password().length() < 8) return;
        d.password = password();
        d.biometricEnabled = lock.finger.isChecked();
        boolean up = panel.keyboardUp();
        hideKeyboard();
        step = GOING;                                         // nothing else can be tapped now
        handler.postDelayed(() -> b.card.press(() -> {
            Haptics.click(activity);
            handler.postDelayed(this::goIn, Motion.enabled() ? 360 : 0);
        }), up && Motion.enabled() ? 300 : 0);
    }

    // ── Going in ─────────────────────────────────────────────────────────────

    @Nullable private Pending registering;
    /** What to do with the server's answer, once the envelope has the card. */
    @Nullable private Runnable then;
    private boolean taken;

    private void goIn() {
        OnboardingDraft d = draft();
        if (d == null) return;
        step = GOING;
        taken = false;
        then = null;
        hideKeyboard();
        View page = pages[LOCK];
        if (page != null) page.animate().alpha(0f).setDuration(160).start();
        panel.leave();
        away(b.stepBar);
        b.dusk.go(DuskView.GOING_IN);
        b.card.seal().animate().alpha(0f).setDuration(220).start();       // the envelope carries it from here
        float x = (b.root.getWidth() - b.card.getWidth()) / 2f, y = b.root.getHeight() * .46f - dp(124);
        long ms = Motion.enabled() ? 600 : 0;
        b.card.setAlpha(1f);
        b.card.animate().translationX(x).translationY(y).rotation(0f).scaleX(1f).scaleY(1f).setInterpolator(Motion.ARRIVE)
                .setDuration(ms).withEndAction(this::take).start();
        register(d);
    }

    private void take() {
        if (step != GOING) return;
        b.envelope.take(b.card, true, () -> Haptics.click(activity), () -> { });
        b.card.setVisibility(View.INVISIBLE);
        b.making.setAlpha(0f);
        b.making.setTranslationY(b.root.getHeight() * .46f + Math.min(b.root.getWidth() * .6f, dp(280)) * .69f + dp(44));
        b.making.setVisibility(View.VISIBLE);
        b.making.animate().alpha(1f).setStartDelay(260).setDuration(260).start();
        taken = true;
        if (then != null) then.run();
        then = null;
    }

    private void answered(@NonNull Runnable what) {
        if (taken) what.run(); else then = what;
    }

    private void register(@NonNull OnboardingDraft d) {
        String look = chosen != null ? chosen : d.avatar != null ? d.avatar : AvatarGallery.spec(0);
        RegisterRequest body = new RegisterRequest(d.googleIdToken, d.alias, look, "", d.password, d.biometricEnabled);
        body.dob = d.dob;
        body.phone = d.phone == null || d.phone.isEmpty() ? null : d.phone;
        body.gender = d.avatarBuild == 1 ? Gender.FEMALE : d.avatarBuild == 2 ? Gender.MALE : null;
        registering = auth.register(body, new ApiCallback<Me>() {
            @Override
            public void onSuccess(Me me) {
                answered(JoinFlow.this::arrive);
            }

            @Override
            public void onError(ApiException e) {
                if (!e.is(ErrorCode.ACCOUNT_EXISTS)) {
                    answered(() -> problem(e));
                    return;
                }
                // Joined from another phone meanwhile: just sign in
                auth.login(d.googleIdToken, new ApiCallback<Me>() {
                    @Override
                    public void onSuccess(Me me) {
                        answered(JoinFlow.this::arrive);
                    }

                    @Override
                    public void onError(ApiException err) {
                        answered(() -> problem(err));
                    }
                });
            }
        });
    }

    /** They're in: the light comes out of the seal, and Home is in it. */
    private void arrive() {
        b.envelope.done(() -> {
            Haptics.click(activity);
            b.making.animate().alpha(0f).setStartDelay(0).setDuration(140).start();
            float[] at = b.envelope.sealAt();
            b.light.from(at[0], at[1], 700, () -> {
                OnboardingDraft.clear();
                Router.toApp(activity);
            });
        });
    }

    /** Not this time: the envelope opens, the card is back, and so is the step it's about. */
    private void problem(@NonNull ApiException e) {
        b.making.animate().alpha(0f).setStartDelay(0).setDuration(140).withEndAction(() -> b.making.setVisibility(View.GONE)).start();
        b.envelope.giveBack(() -> {
            Haptics.reject(activity);
            b.card.seal().setAlpha(1f);
            b.card.sealed(false);
            b.card.setAlpha(1f);
            b.card.setVisibility(View.VISIBLE);
            OnboardingDraft d = OnboardingDraft.get();
            if (e.is(ErrorCode.INVALID_CREDENTIALS) || e.is(ErrorCode.UNAUTHORIZED) || d == null) {
                Say.bad(activity, R.string.register_expired);          // Google's token lives about an hour
                leave();
            } else if (e.is(ErrorCode.ALIAS_TAKEN) || e.is(ErrorCode.ALIAS_NOT_ALLOWED)) {
                Say.bad(activity, e.is(ErrorCode.ALIAS_TAKEN) ? R.string.register_alias_taken : R.string.register_alias_not_allowed);
                show(NAME, true);
                typed(typed());                               // ask again: it says why, and what's free
            } else if (e.is(ErrorCode.AGE_RESTRICTED)) {      // nothing was created
                show(BIRTHDAY, true);
                young(true);
                if (birthday != null) birthday.next.setEnabled(false);
            } else {
                Say.bad(activity, e.userMessage(activity));
                show(LOCK, true);
            }
        });
    }

    // ── Small things ─────────────────────────────────────────────────────────

    private void showKeyboard(@NonNull View field) {
        field.requestFocus();
        WindowCompat.getInsetsController(activity.getWindow(), field).show(WindowInsetsCompat.Type.ime());
    }

    private void hideKeyboard() {
        View f = activity.getCurrentFocus();
        if (f != null) f.clearFocus();
        WindowCompat.getInsetsController(activity.getWindow(), b.root).hide(WindowInsetsCompat.Type.ime());
    }

    @NonNull
    private Locale locale() {
        return activity.getResources().getConfiguration().getLocales().get(0);
    }

    private int dp(float v) {
        return Math.round(v * activity.getResources().getDisplayMetrics().density);
    }
}
