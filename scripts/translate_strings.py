#!/usr/bin/env python3
"""
Translate Confess's app strings with Gemini (Settings → Language).

Reads every app/src/main/res/values/strings*.xml and writes the same files into the language
folders (values-hi/, values-b+zh+Hans/ …). Placeholders (%1$s, %d, \\n, <b>…</b>) are checked
after each answer; a string that comes back broken is retried once, then left out, so Android
shows the English one instead of a broken one. Marks each finished language ready
(lang_ready = 1), which makes it pickable in the app.

    pip install google-genai
    export GEMINI_API_KEY=...            # the same key the server uses
    python3 scripts/translate_strings.py --langs hi                # one language
    python3 scripts/translate_strings.py --langs all               # every language
    python3 scripts/translate_strings.py --langs hi --only-missing # just strings added since

Then read through the result in the app (or with a native speaker) before shipping.
"""
import argparse
import json
import os
import re
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app" / "src" / "main" / "res"

# tag → (resource folder qualifier, English name). Keep in step with AppLanguage.ALL and locales_config.xml.
LANGS = {
    "hi": ("hi", "Hindi"), "bn": ("bn", "Bengali"), "mr": ("mr", "Marathi"), "ta": ("ta", "Tamil"),
    "te": ("te", "Telugu"), "kn": ("kn", "Kannada"), "gu": ("gu", "Gujarati"), "ml": ("ml", "Malayalam"),
    "pa": ("pa", "Punjabi (Gurmukhi)"), "ur": ("ur", "Urdu"),
    "es-419": ("b+es+419", "Latin American Spanish"), "es": ("es", "Spanish (Spain)"),
    "pt-BR": ("pt-rBR", "Brazilian Portuguese"), "fr": ("fr", "French"), "de": ("de", "German"),
    "it": ("it", "Italian"), "nl": ("nl", "Dutch"), "pl": ("pl", "Polish"), "ru": ("ru", "Russian"),
    "uk": ("uk", "Ukrainian"), "tr": ("tr", "Turkish"), "ar": ("ar", "Arabic"), "fa": ("fa", "Persian (Farsi)"),
    "id": ("in", "Indonesian"), "ms": ("ms", "Malay"), "fil": ("b+fil", "Filipino"), "vi": ("vi", "Vietnamese"),
    "th": ("th", "Thai"), "ja": ("ja", "Japanese"), "ko": ("ko", "Korean"),
    "zh-Hans": ("b+zh+Hans", "Simplified Chinese"), "zh-Hant": ("b+zh+Hant", "Traditional Chinese (Taiwan)"),
    "sw": ("sw", "Swahili"),
}

# The plural categories each language uses (CLDR). Anything not listed: one + other.
PLURALS = {
    "ja": ["other"], "ko": ["other"], "zh-Hans": ["other"], "zh-Hant": ["other"], "th": ["other"],
    "vi": ["other"], "id": ["other"], "ms": ["other"], "fil": ["one", "other"],
    "ar": ["zero", "one", "two", "few", "many", "other"],
    "ru": ["one", "few", "many", "other"], "uk": ["one", "few", "many", "other"], "pl": ["one", "few", "many", "other"],
    "fr": ["one", "many", "other"], "es": ["one", "many", "other"], "es-419": ["one", "many", "other"],
    "it": ["one", "many", "other"], "pt-BR": ["one", "many", "other"],
}

STYLE = """You translate the user interface of Confess, an anonymous confession app (like a warm, private
diary that strangers can read), from English into {lang}.

Voice: warm, gentle, informal, never robotic or corporate. Talk to the reader as a friend would
(informal "you": tum in Hindi/Urdu, tú in Spanish, du in German, tu in French, ты in Russian...).
Short UI text stays short: a button stays one or two words. Use words people actually text with.

Keep exactly as they are, never translated: Confess, Letty, Whispers (the private messages feature),
GIF, @alias style mentions, URLs, emoji.
Keep every placeholder exactly and the same number of times: %1$s %2$d %s %d %% and the two
characters \\n (a line break) and any <b>…</b>, <i>…</i> or other tags. You may move them to where the
grammar needs them.
"felt" / "Felt" in this app is a reaction to a confession (like a heart), not the past tense of "feel".
A "Journey" is a 4-week plan of daily tasks; "points" are game points, not money.

You get a JSON object of id → English text. Answer with a JSON object of the same ids → {lang} text.
For ids ending in "#plural", the value is an object of plural forms; answer with an object holding
exactly these categories for {lang}: {cats}."""

PH = re.compile(r"%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[sdfxXc]|%%|\\n|<[^>]+>")


def placeholders(s):
    return sorted(PH.findall(s))


def unescape(s):
    """Android resource text → plain text (keeps \\n as the two characters)."""
    s = s or ""
    t = s.strip()
    if len(t) >= 2 and t[0] == '"' and t[-1] == '"':
        s = t[1:-1]                                                # quoted: spaces inside are meant
    else:
        s = t
    s = s.replace("\\u0020", " ")
    return s.replace("\\'", "'").replace('\\"', '"').replace("\\@", "@").replace("\\?", "?")


TAG = re.compile(r"(<[^>]+>)")


def escape(s):
    """Plain text → Android resource text (tags like <b> kept as markup)."""
    parts = TAG.split(s)
    for i, part in enumerate(parts):
        if i % 2:                                                  # a tag: leave it
            continue
        part = part.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        part = part.replace("\\'", "'").replace("'", "\\'")
        part = re.sub(r'(?<!\\)"', '\\"', part)
        parts[i] = part
    s = "".join(parts)
    if s.startswith("@") or s.startswith("?"):
        s = "\\" + s
    if s != s.strip():                                             # keep leading / trailing spaces
        s = '"' + s + '"'
    return s


def inner_xml(el):
    """The element's text with any child tags (<b>…</b>) kept as markup."""
    parts = [el.text or ""]
    for ch in el:
        parts.append(ET.tostring(ch, encoding="unicode"))
    return "".join(parts)


def read_source(path):
    """id → text for one strings file: strings, plurals (as dicts) and arrays (as id[i])."""
    out = {}
    tree = ET.parse(path)
    for el in tree.getroot():
        name = el.get("name")
        if not name or el.get("translatable") == "false" or name == "lang_ready":
            continue
        if el.tag == "string":
            out[name] = unescape(inner_xml(el))
        elif el.tag == "plurals":
            out[name + "#plural"] = {it.get("quantity"): unescape(inner_xml(it)) for it in el.findall("item")}
        elif el.tag == "string-array":
            for i, it in enumerate(el.findall("item")):
                out[f"{name}[{i}]"] = unescape(inner_xml(it))
    return out


def read_existing(path):
    if not path.exists():
        return {}
    return read_source(path)


def ask(client, model, lang_tag, lang_name, batch):
    cats = ", ".join(PLURALS.get(lang_tag, ["one", "other"]))
    prompt = STYLE.format(lang=lang_name, cats=cats) + "\n\n" + json.dumps(batch, ensure_ascii=False, indent=0)
    from google.genai import types
    for attempt in range(3):
        try:
            r = client.models.generate_content(
                model=model, contents=prompt,
                config=types.GenerateContentConfig(response_mime_type="application/json", temperature=0.3))
            return json.loads(r.text)
        except Exception as e:                                    # network, rate limit or bad JSON: wait, retry
            print(f"    retry ({e.__class__.__name__}: {str(e)[:80]})")
            time.sleep(4 * (attempt + 1))
    return {}


def good(src, got):
    if isinstance(src, dict):
        if not isinstance(got, dict) or "other" not in got:
            return False
        want = placeholders(src.get("other", ""))
        return all(isinstance(v, str) and v.strip() and placeholders(v) == want for v in got.values())
    return isinstance(got, str) and got.strip() != "" and placeholders(got) == placeholders(src)


def write(path, entries, source_path):
    """Write a translated file in the source file's order."""
    src = ET.parse(source_path).getroot()
    lines = ['<?xml version="1.0" encoding="utf-8"?>',
             "<!-- Translated by scripts/translate_strings.py (Gemini). Fix wording here: a rerun with the only-missing option keeps it. -->",
             "<resources>"]
    for el in src:
        name = el.get("name")
        if not name:
            continue
        if name == "lang_ready" and "lang_ready" in entries:
            lines.append('    <string name="lang_ready">1</string>')
        elif el.tag == "string" and name in entries:
            lines.append(f'    <string name="{name}">{escape(entries[name])}</string>')
        elif el.tag == "plurals" and name + "#plural" in entries:
            lines.append(f'    <plurals name="{name}">')
            for q, v in entries[name + "#plural"].items():
                lines.append(f'        <item quantity="{q}">{escape(v)}</item>')
            lines.append("    </plurals>")
        elif el.tag == "string-array":
            n = len(el.findall("item"))
            items = [entries.get(f"{name}[{i}]") for i in range(n)]
            if all(i is not None for i in items):
                lines.append(f'    <string-array name="{name}">')
                lines += [f"        <item>{escape(i)}</item>" for i in items]
                lines.append("    </string-array>")
    lines.append("</resources>")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--langs", required=True, help="comma-separated tags (hi,ta,pt-BR) or 'all'")
    ap.add_argument("--only-missing", action="store_true", help="keep what's translated; add only new strings")
    ap.add_argument("--model", default=os.environ.get("TRANSLATE_MODEL", "gemini-3.5-flash"))
    ap.add_argument("--batch", type=int, default=80)
    args = ap.parse_args()

    key = os.environ.get("GEMINI_API_KEY")
    if not key:
        sys.exit("Set GEMINI_API_KEY (the same key the server uses).")
    from google import genai
    client = genai.Client(api_key=key)

    tags = list(LANGS) if args.langs == "all" else [t.strip() for t in args.langs.split(",") if t.strip()]
    for t in tags:
        if t not in LANGS:
            sys.exit(f"Unknown language {t}. Known: {', '.join(LANGS)}")
    sources = sorted(p for p in (RES / "values").glob("strings*.xml"))

    for tag in tags:
        qual, name = LANGS[tag]
        print(f"\n== {name} ({tag}) → values-{qual}/")
        broken_total = 0
        for src_path in sources:
            src = read_source(src_path)
            out_path = RES / f"values-{qual}" / src_path.name
            have = read_existing(out_path) if args.only_missing else {}
            todo = {k: v for k, v in src.items() if k not in have and (v if isinstance(v, str) else True)}
            done = dict((k, v) for k, v in have.items() if k in src)
            ids = list(todo)
            for i in range(0, len(ids), args.batch):
                batch = {k: todo[k] for k in ids[i:i + args.batch]}
                got = ask(client, args.model, tag, name, batch)
                bad = {k: v for k, v in batch.items() if not good(v, got.get(k))}
                if bad:                                            # one more go for the broken ones
                    again = ask(client, args.model, tag, name, bad)
                    for k in bad:
                        if good(bad[k], again.get(k)):
                            got[k] = again[k]
                for k, v in batch.items():
                    if good(v, got.get(k)):
                        done[k] = got[k]
                    else:
                        broken_total += 1
                        print(f"    left in English: {src_path.name}:{k}")
            if src_path.name == "strings_language.xml":
                done["lang_ready"] = "1"
            if done:
                write(out_path, done, src_path)
            print(f"  {src_path.name}: {len(done)}/{len(src)}")
        print(f"== {name}: done ({broken_total} left in English)")


if __name__ == "__main__":
    main()
