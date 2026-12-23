#!/usr/bin/env python3
"""
Write hand-made translations into res/values-<lang>/strings_*.xml.

    python3 scripts/apply_translations.py hi scripts/translations/hi_1.json [more.json …] [--ready]

Each JSON file maps a strings file name (without .xml) to {id: text}, with ids as
translate_strings.py reads them: "name", "name#plural" → {quantity: text}, "name[i]" for arrays.
Entries already in the translated file are kept unless the JSON has them. Any entry whose
placeholders (%1$s, \\n, <b>) don't match the English is skipped and listed.

--ready marks the language as finished (lang_ready = 1), which unlocks it in the language picker.
Only pass it once every strings file is translated: missing strings fall back to English.
"""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import translate_strings as T                                        # noqa: E402

RES = Path(__file__).resolve().parent.parent / "app/src/main/res"


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    ready = "--ready" in sys.argv
    if len(args) < 2:
        sys.exit(__doc__)
    tag, files = args[0], args[1:]
    folder = RES / ("values-" + T.LANGS[tag][0] if tag in T.LANGS else "values-" + tag)
    bad = []
    for jf in files:
        data = json.loads(Path(jf).read_text(encoding="utf-8"))
        for name, entries in data.items():
            src_path = RES / "values" / f"{name}.xml"
            src = T.read_source(src_path)
            out = T.read_existing(folder / f"{name}.xml")
            for k, v in entries.items():
                if k not in src:
                    bad.append(f"{name}: {k} (not in English)")
                elif T.good(src[k], v):
                    out[k] = v
                else:
                    bad.append(f"{name}: {k} (placeholders differ)")
            if name == "strings_language" and ready:
                out["lang_ready"] = "1"
            T.write(folder / f"{name}.xml", out, src_path)
            print(f"  {folder.name}/{name}.xml  {sum(1 for k in src if k in out)}/{len(src)}")
    missing = [p.stem for p in sorted((RES / "values").glob("strings*.xml")) if not (folder / p.name).exists()]
    if missing:
        print(f"Not translated yet ({len(missing)}): " + ", ".join(missing))
    if bad:
        print("Skipped:\n  " + "\n  ".join(bad))


if __name__ == "__main__":
    main()
