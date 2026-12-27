package in.mohammad.ramiz.confess.ui.settings;

import android.animation.ValueAnimator;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.snackbar.Snackbar;
import com.google.gson.JsonObject;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.ErrorCode;
import in.mohammad.ramiz.confess.data.model.Gender;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.data.theme.ThemeTokens;
import in.mohammad.ramiz.confess.databinding.ViewRoomAboutBinding;
import in.mohammad.ramiz.confess.databinding.ViewRoomHeadBinding;
import in.mohammad.ramiz.confess.databinding.ViewRoomPhoneBinding;
import in.mohammad.ramiz.confess.databinding.ViewRoomRowBinding;
import in.mohammad.ramiz.confess.databinding.ViewRoomSaveBinding;
import in.mohammad.ramiz.confess.databinding.ViewRoomTwoBinding;
import in.mohammad.ramiz.confess.ui.avatar.AvatarStudioActivity;
import in.mohammad.ramiz.confess.ui.avatar.ConmojiActivity;
import in.mohammad.ramiz.confess.ui.components.AuraAvatarView;
import in.mohammad.ramiz.confess.ui.components.AvatarGallery;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.Conmoji;
import in.mohammad.ramiz.confess.ui.components.DetailsForm;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.components.PaperTone;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.nav.Travel;
import in.mohammad.ramiz.confess.ui.util.Motion;
import in.mohammad.ramiz.confess.ui.util.SimpleTextWatcher;

/**
 * My picture on the wall ({@link HangingPicture}): its front is what others see (face, name, a line about me), its back
 * is what only I see (email, birthday, phone, gender). One Save for both, there only while something has changed.
 *
 *  - Face: one of twelve, made in the avatar studio, or a Conmoji. An old photo, an aura or an early Conmoji stays as it
 *    is until another face is picked.
 *  - The line: checked by the server; what's wrong with it is said under it. While it's written, the paper stands over
 *    the keyboard and the picture waits, small, beside the name.
 *  - Birthday: picked once, 18 and over. The name can't be changed at all.
 */
final class PicturePage extends RoomPage {

    private static final int FACES = 12, MOST = 50;
    private static final int[] GENDER_NAMES = {R.string.avatar_female, R.string.avatar_male, R.string.room_pic_gender_none};
    private static final String[] GENDERS = {Gender.FEMALE, Gender.MALE, Gender.NONE};
    private static final String SUPPORT = "support@confessapp.in";
    private static final String KEEP = "room_pic_", OWN = "own";
    private static final Interpolator MOVE = new PathInterpolator(.4f, 0f, .2f, 1f);
    /** While writing: the picture's size, and in the room's units where its middle, the name and the paper are. */
    private static final float SMALL = .42f, SMALL_X = 67, SMALL_Y = 127, NAME_X = 114, NAME_Y = 129, PAPER_Y = 200;

    private final UserRepository users = new UserRepository();
    private final HangingPicture picture;
    private final TextView alias;
    private final Choice sides, gender;
    private final FrameLayout both;
    private final LinearLayout others, mine, row;
    private final HorizontalScrollView shelf;
    private final ViewRoomHeadBinding pick;
    private final ViewRoomTwoBinding two;
    private final ViewRoomAboutBinding about;
    private final ViewRoomRowBinding email, birthday;
    private final ViewRoomPhoneBinding phone;
    private final ViewRoomSaveBinding save;
    private final View foot;

    /** As the server has it. */
    @NonNull private String savedFace = "", savedLine = "", savedPhone = "", savedGender = Gender.NONE;
    @Nullable private LocalDate savedBirthday;
    private boolean known;
    /** As it is here. */
    @NonNull private String face = "", chosenGender = Gender.NONE;
    @Nullable private LocalDate newBirthday;

    private final List<String> faces = new ArrayList<>();
    private boolean filling, saving, saveShown;
    /** Pixels of one unit of the room, how far down it starts, and what's free beside it. */
    private float u, edge;
    private int drop;
    /** 0 = as usual … 1 = the paper is over the keyboard. */
    private float written;
    private boolean writing;
    @Nullable private ValueAnimator lifting;
    private int keys;

    PicturePage(@NonNull SettingsActivity a) {
        super(a, RoomView.PICTURE);
        scroll.still = true;
        column.setClipChildren(false);
        space.setClipChildren(false);
        picture = new HangingPicture(a);
        space.addView(picture, new FrameLayout.LayoutParams(0, 0, Gravity.LEFT | Gravity.TOP));
        picture.on(this::studio, () -> side(!picture.turned(), true));

        alias = text(0, R.style.TextAppearance_Confess_Section, R.color.text_primary);
        alias.setTextSize(24);
        alias.setTypeface(android.graphics.Typeface.create(alias.getTypeface(), 700, false));
        alias.setMaxLines(1);
        alias.setEllipsize(TextUtils.TruncateAt.END);
        alias.setShadowLayer(12, 0, 2, 0x99000000);
        ViewCompat.setAccessibilityHeading(alias, true);
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        at.gravity = Gravity.CENTER_HORIZONTAL;
        column.addView(alias, at);

        sides = choice(new int[]{R.string.room_pic_front, R.string.room_pic_back}, 0, i -> side(i == 1, true));
        LinearLayout.LayoutParams ss = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ss.topMargin = px(14);
        column.addView(sides.view, ss);

        both = new FrameLayout(a);
        both.setClipChildren(false);
        add(both);
        others = panel();
        mine = panel();
        mine.setVisibility(View.GONE);

        // What others see
        LayoutInflater in = LayoutInflater.from(a);
        pick = head(others, R.string.room_pic_pick, R.string.room_pic_shuffle, this::shuffle);
        pick.act.setIconResource(R.drawable.ic_shuffle);
        pick.act.setIconGravity(com.google.android.material.button.MaterialButton.ICON_GRAVITY_TEXT_START);
        pick.act.setIconSize(px(18));
        pick.act.setIconPadding(px(7));
        shelf = new HorizontalScrollView(a);
        shelf.setHorizontalScrollBarEnabled(false);
        shelf.setClipToPadding(false);
        shelf.setPadding(px(14), 0, px(14), 0);
        shelf.setOverScrollMode(View.OVER_SCROLL_NEVER);
        row = new LinearLayout(a);
        row.setClipChildren(false);
        shelf.addView(row);
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(70));
        wide.setMargins(px(-20), 0, px(-20), 0);                    // on to the edges of the screen
        others.addView(shelf, wide);
        two = ViewRoomTwoBinding.inflate(in, others, false);
        two.make.setOnClickListener(v -> studio());
        two.conmoji.setOnClickListener(v -> {
            if (!saving) a.conmoji.launch(ConmojiActivity.intent(a, face, false));
        });
        others.addView(two.getRoot(), under(14));
        name(R.string.room_pic_make, two.make);
        about = ViewRoomAboutBinding.inflate(in, others, false);
        others.addView(about.card, under(20));
        name(R.string.room_pic_about, about.card);
        // One sentence, on as many lines as it needs, and the keyboard's key says Done
        about.line.setHorizontallyScrolling(false);
        about.line.setMaxLines(3);
        about.line.addTextChangedListener(new SimpleTextWatcher(t -> {
            count();
            wrong(null);
            changed();
        }));
        about.line.setOnFocusChangeListener((v, has) -> write(has));
        done(about.line);
        about.card.setOnClickListener(v -> keyboardFor(about.line));

        // Only me
        ViewRoomHeadBinding h = head(mine, R.string.room_pic_private, R.string.room_pic_why, this::why);
        h.name.setTextColor(ContextCompat.getColor(a, R.color.text_secondary));
        LinearLayout p = plateIn(mine, 0);
        email = row(p, R.drawable.ic_mail_open, R.string.room_pic_email, 0, null);
        email.subtitle.setVisibility(View.VISIBLE);
        email.subtitle.setSingleLine(true);
        email.subtitle.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        locked(email, true);
        birthday = row(p, R.drawable.ic_calendar, R.string.room_pic_birthday, R.string.room_pic_birthday_add, this::birthday);
        phone = ViewRoomPhoneBinding.inflate(in, p, true);
        name(R.string.room_pic_phone, phone.row);
        phone.number.addTextChangedListener(new SimpleTextWatcher(t -> {
            phone.wrong.setVisibility(View.GONE);
            changed();
        }));
        phone.number.setOnFocusChangeListener((v, has) -> {
            if (!has && !phoneFine()) phone.wrong.setVisibility(View.VISIBLE);
            if (has && keys > 0) reach();
        });
        done(phone.number);
        p = plateIn(mine, 12);
        p.setPadding(px(16), px(16), px(16), px(16));
        gender = choice(GENDER_NAMES, 2, i -> {
            chosenGender = GENDERS[i];
            changed();
        });
        line(p, R.string.room_pic_gender, gender.view);

        // The last row can come out from under Save. And the focus goes here when the keyboard does
        foot = new View(a);
        foot.setFocusableInTouchMode(true);
        foot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        foot.setDefaultFocusHighlightEnabled(false);
        column.addView(foot, new LinearLayout.LayoutParams(1, px(76)));

        save = ViewRoomSaveBinding.inflate(in, new FrameLayout(a), false);
        save.save.setOnClickListener(v -> save());
        paper();
        a.room().follow(this::stand);
    }

    @NonNull
    private LinearLayout panel() {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setClipChildren(false);
        both.addView(l, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return l;
    }

    @NonNull
    private LinearLayout.LayoutParams under(float gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(gap);
        return lp;
    }

    @NonNull
    private LinearLayout plateIn(@NonNull LinearLayout where, float gap) {
        LinearLayout p = new LinearLayout(a);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackgroundResource(R.drawable.bg_room_plate);
        p.setClipToOutline(true);
        where.addView(p, under(gap));
        return p;
    }

    @NonNull
    private ViewRoomHeadBinding head(@NonNull LinearLayout where, @StringRes int name, @StringRes int act, @NonNull Runnable tapped) {
        ViewRoomHeadBinding h = ViewRoomHeadBinding.inflate(LayoutInflater.from(a), where, true);
        h.name.setText(name);
        h.act.setText(act);
        h.act.setOnClickListener(v -> tapped.run());
        return h;
    }

    private void locked(@NonNull ViewRoomRowBinding r, boolean on) {
        r.chevron.setImageResource(on ? R.drawable.ic_lock_small : R.drawable.ic_chevron_right);
        r.chevron.setVisibility(View.VISIBLE);
    }

    private void done(@NonNull EditText field) {
        field.setOnEditorActionListener((v, action, e) -> {
            if (action != EditorInfo.IME_ACTION_DONE && (e == null || e.getKeyCode() != android.view.KeyEvent.KEYCODE_ENTER)) return false;
            hideKeyboard();
            return true;
        });
    }

    /** The paper is as bright as the person set it. */
    private void paper() {
        boolean bad = about.wrong.getVisibility() == View.VISIBLE, dark = ThemeTokens.superDark();
        GradientDrawable d = new GradientDrawable();
        int paper = PaperTone.paper(a), ink = PaperTone.ink(a), quiet = PaperTone.meta(a);
        d.setColor(paper);
        d.setCornerRadius(20 * dp);
        if (bad) d.setStroke(px(2), ContextCompat.getColor(a, R.color.brick));
        about.card.setBackground(d);
        about.name.setTextColor(quiet);
        about.count.setTextColor(quiet);
        about.line.setTextColor(ink);
        about.line.setHintTextColor(quiet);
        about.wrong.setTextColor(PaperTone.ink(0xFF9A3320, paper, PaperTone.AUTO) == 0xFF9A3320 ? 0xFF9A3320 : ContextCompat.getColor(a, R.color.brick_text));
        picture.setDark(dark);
    }

    // ── Where it hangs ───────────────────────────────────────────────────────

    @Override
    protected float roomTall() {
        return 300;
    }

    @Override
    protected void placeFront(int bar, int start) {
        int w = a.root().getWidth() > 0 ? a.root().getWidth() : a.getResources().getDisplayMetrics().widthPixels;
        u = Math.min(w / RoomView.WIDE, dp * 1.25f);
        edge = (w - RoomView.WIDE * u) / 2f;
        drop = Math.max(0, bar - Math.round(92 * u));
        picture.fit(u);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) picture.getLayoutParams();
        int left = Math.round(w / 2f - HangingPicture.NAIL_X * u) - column.getPaddingLeft(), top = drop + Math.round((202 - HangingPicture.MIDDLE) * u) - start;
        if (lp.leftMargin != left || lp.topMargin != top) {
            lp.leftMargin = left;
            lp.topMargin = top;
            picture.setLayoutParams(lp);
        }
        stand();
    }

    /** With the camera, and while writing small beside the name. */
    private void stand() {
        RoomView room = a.room();
        float small = 1f - (1f - SMALL) * written, by = scroll.getScrollY();
        picture.setScaleX(room.hungScale() * small);
        picture.setScaleY(room.hungScale() * small);
        picture.setTranslationX(room.hungX() + written * (SMALL_X - 195) * u);
        picture.setTranslationY(room.hungY() + written * ((SMALL_Y - 202) * u + by));
        picture.setAlpha(room.hungShown());
    }

    @Override
    void enter(boolean animate, long after) {
        scroll.left = false;
        if (!holds()) side(false, false);
        if (!savedFace.isEmpty() && !faces.isEmpty() && !faces.get(0).equals(savedFace)) deal();
        paper();
        super.enter(animate, after);
        if (animate) picture.postDelayed(() -> {
            if (a.at() == id) picture.sway(3);
        }, 560);
    }

    /** The rows go at once; the picture goes with the camera, back into its place on the wall. */
    @Override
    void leave(boolean animate) {
        scroll.left = true;
        hideKeyboard();
        if (!animate || !Motion.enabled() || scroll.getScrollY() > px(40)) {
            super.leave(animate);
            return;
        }
        for (int i = 1; i < column.getChildCount(); i++) {
            View v = column.getChildAt(i);
            v.animate().cancel();
            v.animate().alpha(0f).setStartDelay(0).setDuration(160).start();
        }
        scroll.postDelayed(() -> {
            if (a.at() != id) scroll.setVisibility(View.INVISIBLE);
        }, 720);
    }

    @Override
    protected void onResume() {
        paper();
    }

    // ── Two sides ────────────────────────────────────────────────────────────

    private void side(boolean back, boolean animate) {
        if (saving) {
            sides.set(picture.turned() ? 1 : 0);
            return;
        }
        boolean turns = picture.turned() != back;
        sides.set(back ? 1 : 0);
        picture.turn(back, animate);
        if (!turns && animate) return;
        if (animate) hideKeyboard();
        View in = back ? mine : others, out = back ? others : mine;
        in.animate().cancel();
        out.animate().cancel();
        in.setVisibility(View.VISIBLE);
        if (!animate || !Motion.enabled()) {
            in.setAlpha(1f);
            in.setTranslationX(0f);
            out.setVisibility(View.GONE);
            return;
        }
        float away = 80 * dp;
        in.setAlpha(0f);
        in.setTranslationX(back ? away : -away);
        in.animate().alpha(1f).translationX(0f).setDuration(460).setInterpolator(Motion.ARRIVE).start();
        out.animate().alpha(0f).translationX(back ? -away : away).setDuration(260).setInterpolator(Motion.ARRIVE)
                .withEndAction(() -> {
                    if (picture.turned() == back) out.setVisibility(View.GONE);
                }).start();
        if (back) picture.announceForAccessibility(a.getString(R.string.room_pic_private));
    }

    @Override
    void point(@StringRes int name) {
        side(name == R.string.room_pic_email || name == R.string.room_pic_birthday || name == R.string.room_pic_phone || name == R.string.room_pic_gender, true);
        super.point(name);
    }

    private void why() {
        ConfessDialog.with(a).icon(R.drawable.ic_help).title(R.string.room_pic_why).body(R.string.room_pic_why_body).single()
                .primary(R.string.details_got_it, ConfessDialog::dismiss).show();
    }

    // ── My account ───────────────────────────────────────────────────────────

    /** What I've changed here stays as I left it; everything else is as the server says. */
    @Override
    protected void render(@NonNull Me m) {
        boolean keepFace = known && faceChanged(), keepLine = known && lineChanged(), keepPhone = known && phoneChanged(),
                keepGender = known && genderChanged();
        String was = savedFace;
        boolean first = !known;
        known = true;
        savedFace = m.avatar == null ? "" : m.avatar;
        savedLine = m.about == null ? "" : m.about.trim();
        savedPhone = m.phone == null ? "" : m.phone;
        savedGender = m.gender == null ? Gender.NONE : m.gender;
        savedBirthday = day(m.dob);
        alias.setText(m.alias);
        filling = true;
        if (first || !savedFace.equals(was)) {
            if (!keepFace) {
                face = savedFace;
                picture.show(face, false);
            }
            deal();
        }
        if (!keepLine && !line().equals(savedLine)) about.line.setText(savedLine);
        if (!keepPhone && !typedPhone().equals(savedPhone)) phone.number.setText(savedPhone);
        if (!keepGender) showGender(savedGender);
        email.subtitle.setText(m.email == null ? "" : m.email);
        if (savedBirthday != null) newBirthday = null;
        showBirthday();
        count();
        filling = false;
        changed();
    }

    @Nullable
    private static LocalDate day(@Nullable String iso) {
        if (iso == null || iso.isEmpty()) return null;
        try {
            return LocalDate.parse(iso);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private boolean faceChanged() {
        return !face.isEmpty() && !face.equalsIgnoreCase(savedFace);
    }

    private boolean lineChanged() {
        return !line().equals(savedLine);
    }

    private boolean phoneChanged() {
        return !typedPhone().equals(savedPhone);
    }

    private boolean genderChanged() {
        return !chosenGender.equals(savedGender);
    }

    /** Something is there to save, or it isn't any more. */
    private void changed() {
        if (filling) return;
        showSave();
        a.backs();
    }

    private boolean dirty() {
        return known && (faceChanged() || lineChanged() || phoneChanged() || genderChanged() || newBirthday != null);
    }

    // ── My face ──────────────────────────────────────────────────────────────

    /** The faces in the row: mine as it is now, then others. */
    private void deal() {
        faces.clear();
        if (!savedFace.isEmpty()) faces.add(savedFace);
        if (faceChanged() && AvatarGallery.indexOf(face) < 0) faces.add(face);
        List<Integer> all = new ArrayList<>();
        int own = AvatarGallery.indexOf(savedFace), now = AvatarGallery.indexOf(face);
        for (int i = 0; i < AvatarGallery.size(); i++) if (i != own && i != now) all.add(i);
        Collections.shuffle(all);
        if (now >= 0 && now != own) all.add(0, now);
        for (int i = 0; i < all.size() && faces.size() < FACES; i++) faces.add(AvatarGallery.spec(all.get(i)));
        row.removeAllViews();
        for (int i = 0; i < faces.size(); i++) row.addView(tile(faces.get(i), i), new LinearLayout.LayoutParams(px(76), px(70)));
        ring();
    }

    @NonNull
    private View tile(@NonNull String spec, int at) {
        FrameLayout t = new FrameLayout(a);
        AuraAvatarView v = new AuraAvatarView(a);
        v.setLayoutParams(new FrameLayout.LayoutParams(px(64), px(64), Gravity.CENTER));
        v.setAvatar(spec);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        t.addView(v);
        View ring = new View(a);
        ring.setBackgroundResource(R.drawable.bg_room_ring);
        ring.setAlpha(0f);
        t.addView(ring, new FrameLayout.LayoutParams(px(70), px(70), Gravity.CENTER));
        int look = AvatarGallery.indexOf(spec);
        t.setContentDescription(spec.equals(savedFace) ? a.getString(R.string.room_pic_now) : look >= 0 ? AvatarGallery.name(a, look) : a.getString(R.string.room_pic_made));
        t.setOnClickListener(x -> {
            if (saving) return;
            if (Motion.enabled()) {
                t.animate().cancel();
                t.setScaleX(.9f);
                t.setScaleY(.9f);
                t.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(300).setInterpolator(Motion.SPRING).start();
            }
            choose(spec);
        });
        return t;
    }

    private void ring() {
        boolean found = false;
        for (int i = 0; i < row.getChildCount(); i++) {
            ViewGroup t = (ViewGroup) row.getChildAt(i);
            boolean on = !found && faces.get(i).equalsIgnoreCase(face);
            found |= on;
            View ring = t.getChildAt(1);
            t.setSelected(on);
            ring.animate().cancel();
            if (Motion.enabled() && t.isLaidOut()) ring.animate().alpha(on ? 1f : 0f).setDuration(200).start();
            else ring.setAlpha(on ? 1f : 0f);
        }
    }

    private void choose(@NonNull String spec) {
        if (spec.equalsIgnoreCase(face)) return;
        Haptics.tick(a);
        face = spec;
        picture.show(spec, true);
        ring();
        changed();
    }

    /** Eleven others come up, one after another; mine stays. */
    private void shuffle() {
        if (saving) return;
        Haptics.tick(a);
        deal();
        shelf.scrollTo(0, 0);
        if (!Motion.enabled()) return;
        for (int i = 0; i < row.getChildCount(); i++) {
            View t = row.getChildAt(i);
            t.setScaleX(.7f);
            t.setScaleY(.7f);
            t.animate().scaleX(1f).scaleY(1f).setStartDelay(30L * i).setDuration(300).setInterpolator(Motion.SPRING).start();
        }
    }

    /** The avatar studio, starting from this face. It travels there and back. */
    private void studio() {
        if (saving) return;
        String from = AvatarSpec.isSpec(face) ? face : Conmoji.isSpec(face) ? Conmoji.parse(face).toAvatar().encode() : null;
        Intent page = AvatarStudioActivity.intent(a, from, false);
        a.studio.launch(page, Travel.pack(a, picture.turned() ? null : picture.face(), page));
    }

    /** Back with a face from the studio or from a photo. */
    void made(@NonNull String spec) {
        String s = AvatarSpec.parse(spec).encode();
        if (s.equalsIgnoreCase(face)) return;
        side(false, false);
        face = s;
        picture.show(s, false);
        picture.sway(6);
        deal();
        shelf.scrollTo(0, 0);
        changed();
    }

    // ── The line about me ────────────────────────────────────────────────────

    @NonNull
    private String line() {
        return about.line.getText().toString().trim().replaceAll("\\s+", " ");
    }

    private void count() {
        int n = about.line.length();
        about.count.setText(n == 0 ? "" : a.getString(R.string.room_pic_count, n, MOST));
    }

    private void wrong(@Nullable CharSequence why) {
        if (why == null && about.wrong.getVisibility() == View.GONE) return;
        about.wrong.setText(why);
        about.wrong.setVisibility(why == null ? View.GONE : View.VISIBLE);
        paper();
    }

    /** The paper goes up to stand over the keyboard; what's between it and the name steps aside. And back. */
    private void write(boolean on) {
        if (writing == on) return;
        writing = on;
        scroll.held = on;
        showSave();
        if (lifting != null) lifting.cancel();
        for (View v : new View[]{alias, sides.view, both}) {         // still coming in? it's there
            v.animate().cancel();
            v.setAlpha(1f);
            v.setTranslationY(0f);
        }
        for (View v : new View[]{sides.view, pick.head, shelf, two.getRoot()}) {
            v.setVisibility(View.VISIBLE);
            v.animate().cancel();
            if (Motion.enabled()) v.animate().alpha(on ? 0f : 1f).setStartDelay(on ? 0 : 160).setDuration(240)
                    .withEndAction(() -> v.setVisibility(writing ? View.INVISIBLE : View.VISIBLE)).start();
            else {
                v.setAlpha(on ? 0f : 1f);
                v.setVisibility(on ? View.INVISIBLE : View.VISIBLE);
            }
        }
        float from = written, to = on ? 1 : 0;
        int by = scroll.getScrollY(), top = ((ViewGroup.MarginLayoutParams) scroll.getLayoutParams()).topMargin;
        float card = top + both.getTop() + others.getTop() + about.card.getTop() - by, lift = drop + PAPER_Y * u - card,
                nameX = edge + NAME_X * u - alias.getLeft(), nameY = drop + NAME_Y * u - (top + alias.getTop() + alias.getHeight() / 2f - by);
        alias.setPivotX(0f);
        alias.setPivotY(alias.getHeight() / 2f);
        if (!Motion.enabled()) {
            lifted(to, lift, nameX, nameY);
            return;
        }
        ValueAnimator l = lifting = ValueAnimator.ofFloat(from, to);
        l.setDuration(500);
        l.setInterpolator(MOVE);
        l.addUpdateListener(v -> lifted((float) v.getAnimatedValue(), lift, nameX, nameY));
        l.start();
    }

    private void lifted(float part, float lift, float nameX, float nameY) {
        written = part;
        about.card.setTranslationY(part * lift);
        alias.setTranslationX(part * nameX);
        alias.setTranslationY(part * nameY);
        alias.setScaleX(1f - .14f * part);
        alias.setScaleY(1f - .14f * part);
        stand();
    }

    // ── The keyboard ─────────────────────────────────────────────────────────

    @Override
    protected void keyboard(int tall) {
        keys = tall;
        boolean number = phone.number.hasFocus();
        ViewGroup.LayoutParams lp = foot.getLayoutParams();
        lp.height = px(76) + (number ? tall : 0);
        foot.setLayoutParams(lp);
        if (tall == 0) {
            if (about.line.hasFocus() || number) foot.requestFocus();
        } else if (number) {
            reach();
        }
    }

    /** The phone number, over the keyboard. */
    private void reach() {
        scroll.post(() -> {
            int[] at = new int[2], root = new int[2];
            phone.row.getLocationInWindow(at);
            a.root().getLocationInWindow(root);
            int under = at[1] - root[1] + phone.row.getHeight() + px(24) - (a.root().getHeight() - keys);
            if (under > 0) scroll.smoothScrollBy(0, under);
        });
    }

    private void keyboardFor(@NonNull EditText field) {
        if (saving) return;
        field.requestFocus();
        field.setSelection(field.length());
        WindowCompat.getInsetsController(a.getWindow(), field).show(WindowInsetsCompat.Type.ime());
    }

    private void hideKeyboard() {
        if (!about.line.hasFocus() && !phone.number.hasFocus()) return;
        WindowCompat.getInsetsController(a.getWindow(), about.line).hide(WindowInsetsCompat.Type.ime());
        foot.requestFocus();
    }

    // ── What only I see ──────────────────────────────────────────────────────

    private void showBirthday() {
        LocalDate d = savedBirthday != null ? savedBirthday : newBirthday;
        value(birthday, d == null ? null : DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()).format(d));
        birthday.subtitle.setTextColor(ContextCompat.getColor(a, R.color.text_secondary));
        under(birthday, savedBirthday != null ? R.string.room_pic_birthday_fix : R.string.room_pic_birthday_add);
        locked(birthday, savedBirthday != null);
    }

    private void young() {
        newBirthday = null;
        showBirthday();
        under(birthday, R.string.details_under_18);
        birthday.subtitle.setTextColor(ContextCompat.getColor(a, R.color.brick_text));
    }

    /** Picked once. After that, correcting it is asked for by email. */
    private void birthday() {
        if (saving) return;
        if (savedBirthday == null) {
            DetailsForm.pickBirthday(a, newBirthday, d -> {
                if (DetailsForm.grownUp(d)) {
                    newBirthday = d;
                    showBirthday();
                } else {
                    young();
                    Haptics.reject(a);
                }
                changed();
            });
            return;
        }
        try {
            a.startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + SUPPORT)));
        } catch (ActivityNotFoundException e) {
            Say.tell(a, SUPPORT);
        }
    }

    private void showGender(@NonNull String now) {
        chosenGender = now;
        for (int i = 0; i < GENDERS.length; i++) if (GENDERS[i].equals(now)) gender.set(i);
    }

    @NonNull
    private String typedPhone() {
        String raw = phone.number.getText().toString().trim(), n = DetailsForm.normalize(raw);
        return n == null ? raw : n;
    }

    private boolean phoneFine() {
        String raw = phone.number.getText().toString().trim();
        return raw.isEmpty() || DetailsForm.normalize(raw) != null;
    }

    // ── Save ─────────────────────────────────────────────────────────────────

    @Override
    protected View over() {
        return save.bar;
    }

    @Override
    protected void placeOver(int phoneBar) {
        int under = phoneBar + px(16);
        if (save.bar.getPaddingBottom() != under) save.bar.setPaddingRelative(px(20), px(30), px(20), under);
    }

    @Override
    protected void showFront(boolean in, boolean animate) {
        showSave();
    }

    /** It comes up when there's something to save, and goes when there isn't. */
    private void showSave() {
        boolean on = a.at() == id && !writing && (saving || dirty());
        if (saveShown == on) return;
        saveShown = on;
        View v = save.bar;
        v.animate().cancel();
        if (!Motion.enabled() || !scroll.isLaidOut()) {
            v.setAlpha(1f);
            v.setTranslationY(0f);
            v.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
            return;
        }
        if (on) {
            if (v.getVisibility() != View.VISIBLE) {
                v.setAlpha(0f);
                v.setTranslationY(120 * dp);
            }
            v.setVisibility(View.VISIBLE);
            v.animate().alpha(1f).translationY(0f).setDuration(420).setInterpolator(Motion.ARRIVE).start();
        } else {
            v.animate().alpha(0f).translationY(120 * dp).setDuration(260).setInterpolator(Motion.LEAVE).withEndAction(() -> {
                if (!saveShown) v.setVisibility(View.INVISIBLE);
            }).start();
        }
    }

    private void busy(boolean on) {
        saving = on;
        save.save.setClickable(!on);
        save.save.setText(on ? "" : a.getString(R.string.room_pic_save));
        save.save.setContentDescription(on ? a.getString(R.string.edit_saving) : null);
        save.working.setVisibility(on ? View.VISIBLE : View.GONE);
        save.tick.setVisibility(View.GONE);
        about.line.setEnabled(!on);
        phone.number.setEnabled(!on);
        sides.view.setEnabled(!on);
        gender.view.setEnabled(!on);
        for (int i = 0; i < gender.view.getChildCount(); i++) gender.view.getChildAt(i).setEnabled(!on);
        showSave();
        a.backs();
    }

    private void save() {
        if (saving) return;
        if (!phoneFine()) {
            side(true, true);
            phone.wrong.setVisibility(View.VISIBLE);
            Haptics.reject(a);
            return;
        }
        busy(true);
        if (!faceChanged()) {
            saveLine();
            return;
        }
        String f = face;
        users.updateAvatar(f, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject data) {
                savedFace = f;
                saveLine();
            }

            @Override public void onError(ApiException e) {
                failed(e);
            }
        });
    }

    private void saveLine() {
        if (a.isDestroyed()) return;
        if (!lineChanged()) {
            saveDetails();
            return;
        }
        String text = line();
        users.updateAbout(text, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject data) {
                savedLine = text;
                saveDetails();
            }

            @Override public void onError(ApiException e) {
                if (a.isDestroyed()) return;
                if (!e.is(ErrorCode.CONTENT_FLAGGED) && !e.is(ErrorCode.VALIDATION_ERROR)) {
                    failed(e);
                    return;
                }
                busy(false);
                Haptics.reject(a);
                side(false, true);
                wrong(e.userMessage(a));
                scroll.post(() -> scroll.smoothScrollTo(0, scroll.getChildAt(0).getHeight()));
            }
        });
    }

    private void saveDetails() {
        if (a.isDestroyed()) return;
        String number = typedPhone(), g = chosenGender;
        boolean newNumber = phoneChanged(), newGender = genderChanged();
        if (!newNumber && !newGender && newBirthday == null) {
            refresh();
            return;
        }
        users.saveDetails(newBirthday == null ? null : newBirthday.toString(), newNumber && !number.isEmpty() ? number : null, newNumber && number.isEmpty(),
                newGender ? g : null, new ApiCallback<Me>() {
            @Override public void onSuccess(Me fresh) {
                savedPhone = number;
                savedGender = g;
                if (newBirthday != null) savedBirthday = newBirthday;
                newBirthday = null;
                refresh();
            }

            @Override public void onError(ApiException e) {
                if (a.isDestroyed()) return;
                if (e.is(ErrorCode.AGE_RESTRICTED)) {
                    side(true, true);
                    young();
                }
                failed(e);
            }
        });
    }

    /** The room and the other pages show it too. */
    private void refresh() {
        users.me(new ApiCallback<Me>() {
            @Override public void onSuccess(Me m) {
                if (a.isDestroyed()) return;
                a.show(m);
                saved();
            }

            @Override public void onError(ApiException e) {
                if (!a.isDestroyed()) saved();
            }
        });
    }

    /** A tick, the picture sways, and one is back in the room. */
    private void saved() {
        Haptics.click(a);
        save.working.setVisibility(View.GONE);
        save.tick.setVisibility(View.VISIBLE);
        if (Motion.enabled()) {
            save.tick.setScaleX(.4f);
            save.tick.setScaleY(.4f);
            save.tick.animate().scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(Motion.SPRING).start();
        }
        picture.sway(3);
        save.bar.announceForAccessibility(a.getString(R.string.edit_saved));
        scroll.postDelayed(() -> {
            if (a.isDestroyed()) return;
            busy(false);
            if (a.at() == id) a.leave();
        }, 1000);
    }

    private void failed(@NonNull ApiException e) {
        if (a.isDestroyed()) return;
        busy(false);
        Haptics.reject(a);
        Note.bad(a.root(), e.userMessage(a), Snackbar.LENGTH_LONG).setAnchorView(save.save).show();
    }

    // ── Going away with something changed ────────────────────────────────────

    @Override
    protected boolean holds() {
        return saving || dirty();
    }

    @Override
    protected void askToLeave(@NonNull Runnable leave) {
        if (saving) return;
        ConfessDialog.with(a)
                .icon(R.drawable.ic_pencil)
                .title(R.string.edit_discard_title)
                .danger()
                .primary(R.string.edit_discard_confirm, d -> {
                    d.dismiss();
                    asSaved();
                    leave.run();
                })
                .secondary(R.string.pop_keep_editing, null)
                .show();
    }

    private void asSaved() {
        filling = true;
        boolean other = faceChanged();
        face = savedFace;
        if (other) {
            picture.show(face, false);
            deal();
        }
        about.line.setText(savedLine);
        phone.number.setText(savedPhone);
        phone.wrong.setVisibility(View.GONE);
        showGender(savedGender);
        newBirthday = null;
        showBirthday();
        filling = false;
        changed();
    }

    @Override
    protected void keep(@NonNull Bundle out) {
        if (!dirty()) return;
        out.putBoolean(KEEP + OWN, true);
        out.putString(KEEP + "face", face);
        out.putString(KEEP + "line", about.line.getText().toString());
        out.putString(KEEP + "phone", phone.number.getText().toString());
        out.putString(KEEP + "gender", chosenGender);
        out.putString(KEEP + "day", newBirthday == null ? null : newBirthday.toString());
        out.putBoolean(KEEP + "back", picture.turned());
    }

    @Override
    protected void again(@NonNull Bundle kept) {
        if (!known || !kept.getBoolean(KEEP + OWN)) return;
        filling = true;
        face = kept.getString(KEEP + "face", savedFace);
        picture.show(face, false);
        deal();
        about.line.setText(kept.getString(KEEP + "line", savedLine));
        phone.number.setText(kept.getString(KEEP + "phone", savedPhone));
        showGender(kept.getString(KEEP + "gender", savedGender));
        if (savedBirthday == null) newBirthday = day(kept.getString(KEEP + "day"));
        showBirthday();
        side(kept.getBoolean(KEEP + "back"), false);
        filling = false;
        changed();
    }
}
