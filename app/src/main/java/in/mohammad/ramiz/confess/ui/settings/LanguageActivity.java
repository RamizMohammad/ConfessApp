package in.mohammad.ramiz.confess.ui.settings;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.locale.AppLanguage;
import in.mohammad.ramiz.confess.databinding.ActivityLanguageBinding;
import in.mohammad.ramiz.confess.databinding.ItemLanguageBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Settings → Language: Confess in your language, apart from the phone's.
 * "Phone's language" (follow the phone) · Suggested (your phone's languages) · All languages,
 * each by its own name. One not translated yet shows "Soon" and can't be picked. Picking one
 * redraws the app in it (Android does that for every open screen).
 */
public class LanguageActivity extends BaseActivity {

    private ActivityLanguageBinding b;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityLanguageBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padTop(b.content);
        EdgeInsets.padBottom(b.scroll, true);
        b.back.setOnClickListener(v -> finish());

        b.letty.setAlpha(0f);
        b.letty.setTranslationY(-12f * getResources().getDisplayMetrics().density);
        b.letty.animate().alpha(1f).translationY(0f).setStartDelay(120).setDuration(Motion.PAGE).start();

        b.search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void afterTextChanged(Editable e) {
                render(e.toString());
            }
        });
        render("");
    }

    private void render(@NonNull String query) {
        AppLanguage.Lang chosen = AppLanguage.chosen();
        AppLanguage.Lang showing = AppLanguage.current(this);
        LayoutInflater li = LayoutInflater.from(this);
        String q = fold(query.trim());
        boolean searching = !q.isEmpty();

        // Follow the phone
        b.phoneRow.setVisibility(searching ? View.GONE : View.VISIBLE);
        b.phoneSub.setText(chosen == null ? getString(R.string.language_phone_sub, showing.nativeName)
                : getString(R.string.language_phone_off));
        b.phoneCheck.setVisibility(chosen == null ? View.VISIBLE : View.GONE);
        b.phoneRow.setOnClickListener(v -> pick(null));

        // Suggested: the phone's own languages, when Confess has them
        b.suggested.removeAllViews();
        List<AppLanguage.Lang> phone = new ArrayList<>();
        if (!searching) {
            for (AppLanguage.Lang l : AppLanguage.phoneLanguages()) if (!"en".equals(l.tag)) phone.add(l);
        }
        b.suggestedLabel.setVisibility(phone.isEmpty() ? View.GONE : View.VISIBLE);
        b.suggestedCard.setVisibility(phone.isEmpty() ? View.GONE : View.VISIBLE);
        for (AppLanguage.Lang l : phone) b.suggested.addView(row(li, l, chosen));

        // All (ready first, then coming soon), filtered by the search
        b.all.removeAllViews();
        List<AppLanguage.Lang> ready = new ArrayList<>(), soon = new ArrayList<>();
        for (AppLanguage.Lang l : AppLanguage.ALL) {
            if (searching && !fold(l.nativeName).contains(q) && !fold(l.englishName).contains(q)
                    && !l.tag.toLowerCase(Locale.ROOT).startsWith(q)) continue;
            (AppLanguage.ready(this, l) ? ready : soon).add(l);
        }
        for (AppLanguage.Lang l : ready) b.all.addView(row(li, l, chosen));
        for (AppLanguage.Lang l : soon) b.all.addView(row(li, l, chosen));
        b.empty.setVisibility(ready.isEmpty() && soon.isEmpty() ? View.VISIBLE : View.GONE);
        b.allCard.setVisibility(ready.isEmpty() && soon.isEmpty() ? View.GONE : View.VISIBLE);
    }

    @NonNull
    private View row(@NonNull LayoutInflater li, @NonNull AppLanguage.Lang l, @Nullable AppLanguage.Lang chosen) {
        ItemLanguageBinding r = ItemLanguageBinding.inflate(li, b.all, false);
        boolean ready = AppLanguage.ready(this, l);
        boolean on = chosen != null && chosen.tag.equals(l.tag);
        r.nativeName.setText(l.nativeName);
        r.nativeName.setTextDirection(l.rtl ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR);
        r.englishName.setText(l.englishName);
        r.englishName.setVisibility(l.nativeName.equals(l.englishName) ? View.GONE : View.VISIBLE);
        r.check.setVisibility(on ? View.VISIBLE : View.GONE);
        r.soon.setVisibility(ready ? View.GONE : View.VISIBLE);
        r.getRoot().setAlpha(ready ? 1f : 0.55f);
        r.getRoot().setEnabled(ready);
        r.getRoot().setContentDescription(ready ? l.nativeName + ", " + l.englishName
                : getString(R.string.language_soon_cd, l.englishName));
        if (ready) r.getRoot().setOnClickListener(v -> pick(l));
        return r.getRoot();
    }

    private void pick(@Nullable AppLanguage.Lang l) {
        AppLanguage.Lang now = AppLanguage.chosen();
        if ((l == null && now == null) || (l != null && now != null && l.tag.equals(now.tag))) return;
        Haptics.click(this);
        in.mohammad.ramiz.confess.core.Telemetry.key("app_language", l == null ? "phone" : l.tag);
        AppLanguage.set(l);                                    // the app redraws itself in it
    }

    /** Lower case, accents dropped: "francais" finds Français. */
    @NonNull
    private static String fold(@NonNull String s) {
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return n.toLowerCase(Locale.ROOT);
    }
}
