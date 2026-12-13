package in.mohammad.ramiz.confess.letty.android;

import android.content.Context;

import androidx.annotation.NonNull;

import java.util.Objects;

import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.letty.Agent;
import in.mohammad.ramiz.confess.letty.Catalog;
import in.mohammad.ramiz.confess.ui.books.reader.ReaderPrefs;
import in.mohammad.ramiz.confess.ui.components.PaperTone;
import in.mohammad.ramiz.confess.ui.feed.Bursts;
import in.mohammad.ramiz.confess.ui.feed.CardText;
import in.mohammad.ramiz.confess.ui.home.NavBar;
import in.mohammad.ramiz.confess.core.LockPrefs;

/**
 * Letty ↔ the app's real settings. Catalog values ("caveat", "airy", true, 17…) map to the
 * stored codes through the catalog's "code" field.
 *
 * This build changes the settings stored on the phone. Settings kept on the server (notification
 * types, message settings, push on/off) report canChange = false, so Letty opens their screen.
 */
public final class SettingsBridge implements Agent.SettingsStore {

    private final Context c;
    private final Catalog catalog;

    public SettingsBridge(@NonNull Context context, @NonNull Catalog catalog) {
        this.c = context.getApplicationContext();
        this.catalog = catalog;
    }

    @Override
    public boolean canChange(String id) {
        switch (id) {
            case "card_text_size": case "card_text_spacing": case "card_text_font":
            case "paper_tone": case "text_tone": case "burst_mode": case "nav_labels": case "nav_animate":
            case "reader_text_size": case "reader_spacing": case "reader_font": case "reader_theme":
            case "reader_lines": case "reader_justify": case "reader_volume_keys": case "reader_turn":
            case "reader_brightness": case "autolock": case "private_screen": case "shake_to_lock":
                return true;
            default:
                return false;
        }
    }

    @Override
    public Object get(String id) {
        ReaderPrefs r;
        switch (id) {
            case "card_text_size": return CardText.size(c);
            case "card_text_spacing": return byCode(id, CardText.spacing(c));
            case "card_text_font": return byCode(id, CardText.font(c));
            case "paper_tone": return PaperTone.get(c);
            case "text_tone": return PaperTone.text(c);
            case "burst_mode": return byCode(id, Bursts.mode(c));
            case "nav_labels": return byCode(id, NavBar.labels(c));
            case "nav_animate": return NavBar.animationsOn(c);
            case "reader_text_size": return ReaderPrefs.load(c).sizeSp;
            case "reader_spacing": return byCode(id, ReaderPrefs.load(c).spacing);
            case "reader_font": return byCode(id, ReaderPrefs.load(c).font);
            case "reader_theme": return byCode(id, ReaderPrefs.load(c).theme);
            case "reader_lines": return ReaderPrefs.load(c).lines;
            case "reader_justify": return ReaderPrefs.load(c).justify;
            case "reader_volume_keys": return ReaderPrefs.load(c).volumeKeys;
            case "reader_turn": return byCode(id, ReaderPrefs.load(c).turn);
            case "reader_brightness": r = ReaderPrefs.load(c); return r.brightness;
            case "autolock": return byCode(id, LockPrefs.timeoutMs(c));
            case "private_screen": return LockPrefs.secureScreen(c);
            case "shake_to_lock": return LockPrefs.shakeToLock(c);
            case "password_lock": {
                Me me = SessionManager.get().cachedMe();
                return me != null && me.hasPassword;
            }
            default:
                Catalog.Setting s = catalog.get(id);
                return s == null ? null : s.def;
        }
    }

    @Override
    public boolean set(String id, Object v) {
        if (!canChange(id)) return false;
        try {
            ReaderPrefs r;
            switch (id) {
                case "card_text_size": CardText.setSize(c, (Integer) v); return true;
                case "card_text_spacing": CardText.setSpacing(c, code(id, v)); return true;
                case "card_text_font": CardText.setFont(c, code(id, v)); return true;
                case "paper_tone": PaperTone.set(c, (Integer) v); return true;
                case "text_tone": PaperTone.setText(c, (Integer) v); return true;
                case "burst_mode": Bursts.setMode(c, code(id, v)); return true;
                case "nav_labels": NavBar.setLabels(c, code(id, v)); return true;
                case "nav_animate": NavBar.setAnimationsOn(c, (Boolean) v); return true;
                case "reader_text_size": r = ReaderPrefs.load(c); r.sizeSp = (Integer) v; r.save(c); return true;
                case "reader_spacing": r = ReaderPrefs.load(c); r.spacing = code(id, v); r.save(c); return true;
                case "reader_font": r = ReaderPrefs.load(c); r.font = code(id, v); r.save(c); return true;
                case "reader_theme": r = ReaderPrefs.load(c); r.theme = code(id, v); r.save(c); return true;
                case "reader_lines": r = ReaderPrefs.load(c); r.lines = (Boolean) v; r.save(c); return true;
                case "reader_justify": r = ReaderPrefs.load(c); r.justify = (Boolean) v; r.save(c); return true;
                case "reader_volume_keys": r = ReaderPrefs.load(c); r.volumeKeys = (Boolean) v; r.save(c); return true;
                case "reader_turn": r = ReaderPrefs.load(c); r.turn = code(id, v); r.save(c); return true;
                case "reader_brightness": r = ReaderPrefs.load(c); r.brightness = (Integer) v; r.save(c); return true;
                case "autolock": LockPrefs.setTimeoutMs(c, ((Number) codeObj(id, v)).longValue()); return true;
                case "private_screen": LockPrefs.setSecureScreen(c, (Boolean) v); return true;
                case "shake_to_lock": LockPrefs.setShakeToLock(c, (Boolean) v); return true;
                default: return false;
            }
        } catch (ClassCastException | NullPointerException e) {
            return false;
        }
    }

    /** Stored code → catalog value ("caveat"); unknown codes fall back to the catalog default. */
    private Object byCode(String id, long code) {
        Catalog.Setting s = catalog.get(id);
        for (Catalog.Value v : s.values) {
            if (v.code instanceof Number && ((Number) v.code).longValue() == code) return v.v;
        }
        return s.def;
    }

    private int code(String id, Object value) { return ((Number) codeObj(id, value)).intValue(); }

    private Object codeObj(String id, Object value) {
        for (Catalog.Value v : catalog.get(id).values) if (Objects.equals(v.v, value)) return v.code;
        throw new NullPointerException("no code for " + id + "=" + value);
    }
}
