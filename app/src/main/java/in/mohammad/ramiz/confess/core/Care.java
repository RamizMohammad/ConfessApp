package in.mohammad.ramiz.confess.core;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.telephony.TelephonyManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;
import java.util.regex.Pattern;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.Say;

/**
 * Somebody writes that they want to die or hurt themselves. Nothing is refused and nothing is reported: before the
 * words go out there's one card with a number to call, and "go on" is always there. Read on the phone, in English,
 * Hindi and Hinglish; the server has the same list and also reads between the lines (Post.care).
 */
public final class Care {

    private static final Pattern HEAVY = Pattern.compile(
            "kill(?:ing)? my ?self|\\bkms\\b|end(?:ing)? my (?:own )?life|tak(?:e|ing) my (?:own )?life|suicid(?:e|al)"
                    + "|(?:want|wanna|ready) (?:to )?die\\b|wish i (?:was|were) dead|better off dead|don['’]?t want to (?:live|be alive|wake up)"
                    + "|no reason to live|(?:cut(?:ting)?|hurt(?:ing)?|harm(?:ing)?) my ?self|self[- ]?harm"
                    + "|khud ?kushi|khud ?ko (?:maar|khatam|nuksaan)|(?:marna|mar jana) chaht[aie]|jeena nahi+n? chaht[aie]|jeene ka man nahi+n?"
                    + "|जीना नहीं चाहत|मरना चाहत|मर जाना चाहत|आत्महत्या|ख़ुदकुशी|खुदकुशी|(?:खुद|ख़ुद) को (?:मार|खत्म|ख़त्म|नुकसान)|जीने का मन नहीं",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private Care() { }

    public static boolean heavy(@Nullable CharSequence words) {
        return words != null && HEAVY.matcher(words).find();
    }

    /** The free line of the country this phone is in, as people there write it; null = we don't know one. */
    @Nullable
    public static String number(@NonNull Context c) {
        switch (country(c)) {
            case "in": return "14416";                    // Tele-MANAS
            case "us":
            case "ca": return "988";
            case "gb":
            case "ie": return "116 123";                  // Samaritans
            case "au": return "13 11 14";                 // Lifeline
            case "nz": return "1737";
            default: return null;
        }
    }

    @NonNull
    private static String country(@NonNull Context c) {
        TelephonyManager t = (TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
        String is = t == null ? null : t.getNetworkCountryIso();
        if (is == null || is.isEmpty()) is = t == null ? null : t.getSimCountryIso();
        if (is == null || is.isEmpty()) is = Locale.getDefault().getCountry();
        return is.toLowerCase(Locale.ROOT);
    }

    /** The dialler with the number in it (nothing is called by itself), or the page that finds a line anywhere. */
    public static void reach(@NonNull Context c) {
        String n = number(c);
        try {
            c.startActivity(n != null ? new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + n.replace(" ", "")))
                    : new Intent(Intent.ACTION_VIEW, Uri.parse("https://findahelpline.com")));
        } catch (android.content.ActivityNotFoundException e) {
            Say.tell(c, n != null ? n : "findahelpline.com");
        }
    }

    /** "Call 14416", or "Find someone to talk to". */
    @NonNull
    public static String button(@NonNull Context c) {
        String n = number(c);
        return n == null ? c.getString(R.string.care_find) : c.getString(R.string.care_call, n);
    }

    /** Before the words go out. {@code on} = they want to go on all the same. */
    public static void ask(@NonNull Context c, @NonNull Runnable on) {
        card(c).secondary(R.string.care_go_on, on).show();
    }

    /** After it, when it only turned out on the server. */
    public static void tell(@NonNull Context c) {
        card(c).secondary(R.string.care_not_now, null).show();
    }

    @NonNull
    private static ConfessDialog card(@NonNull Context c) {
        String n = number(c);
        return ConfessDialog.with(c)
                .letty(R.drawable.letty_pose_hug)
                .title(R.string.care_title)
                .body(n == null ? c.getString(R.string.care_body_find) : c.getString(R.string.care_body, n))
                .primary(button(c), d -> {
                    d.dismiss();
                    reach(c);
                });
    }
}
