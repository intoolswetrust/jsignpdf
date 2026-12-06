#!/usr/bin/env python3
"""Find, export, validate and insert missing JSignPdf translations.

  translations.py status              missing/stale/invalid counts per language
  translations.py export LANG OUT     write missing keys of LANG as JSON {key: english}
  translations.py apply LANG IN       validate JSON {key: translation} and insert into LANG
  translations.py check [LANG ...]    validate existing translations

Values are raw .properties text (escapes such as \\n kept as written), UTF-8.
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
DIR = ROOT / "engines/api/src/main/resources/net/sf/jsignpdf/translations"
EN = DIR / "messages.properties"
PLACEHOLDER = re.compile(r"\{(\d+)[^}]*\}")


def parse(path):
    return parse_lines(path.read_text(encoding="utf-8").splitlines())


def parse_lines(lines):
    """Return ({key: raw_value}, [(key, first_line, last_line)]) for .properties lines."""
    values, spans, i = {}, [], 0
    while i < len(lines):
        start, line = i, lines[i]
        stripped = line.lstrip()
        if not stripped or stripped[0] in "#!":
            i += 1
            continue
        logical = stripped
        while (len(logical) - len(logical.rstrip("\\"))) % 2 == 1 and i + 1 < len(lines):
            i += 1
            logical = logical[:-1] + lines[i].lstrip()
        m = re.match(r"((?:[^=:\s\\]|\\.)+)\s*[=:]?\s*(.*)$", logical)
        if m:
            values[m.group(1)] = m.group(2)
            spans.append((m.group(1), start, i))
        i += 1
    return values, spans


def lang_file(lang):
    return DIR / f"messages_{lang}.properties"


def languages():
    return sorted(p.stem[len("messages_"):] for p in DIR.glob("messages_*.properties"))


def missing_keys(lang, en):
    """Keys to translate. A regional variant (pt_BR) only overrides its parent (pt), which falls back for the rest."""
    covered = set(parse(lang_file(lang))[0])
    parent = lang_file(lang.split("_")[0])
    if "_" in lang and parent.exists():
        return []
    return [k for k in en if k not in covered]


def is_message_format(en_value):
    return bool(PLACEHOLDER.search(en_value)) or "''" in en_value


def validate(key, en_value, value):
    """Return (errors, warnings) for one translated value."""
    errors, warnings = [], []
    if not isinstance(value, str):
        return ["value is not a JSON string"], warnings
    if (len(value) - len(value.rstrip("\\"))) % 2 == 1:
        errors.append("trailing backslash would join the next line; write \\\\ for a literal one")
    if "\n" in value or "\r" in value:
        errors.append("literal line break; use \\n")
    if not value.strip():
        errors.append("empty value")
    want = sorted(set(PLACEHOLDER.findall(en_value)))
    got = sorted(set(PLACEHOLDER.findall(value)))
    if want != got:
        errors.append(f"placeholders {got} differ from English {want}")
    if is_message_format(en_value):
        if "'" in value.replace("''", ""):
            errors.append("MessageFormat text: a literal ' must be doubled ('')")
    elif "''" in value:
        errors.append("not a MessageFormat text: use a single ' (no doubling)")
    if key.startswith("gui.") and "&" in en_value and len(re.findall(r"&[^&]", value)) != 1:
        warnings.append("Swing mnemonic: expected exactly one & before a character")
    if en_value.count("\\n") != value.count("\\n"):
        warnings.append("number of \\n differs from English")
    return errors, warnings


def cmd_status():
    en = parse(EN)[0]
    print(f"{'lang':8} {'missing':>7} {'stale':>5} {'invalid':>7}")
    for lang in languages():
        values = parse(lang_file(lang))[0]
        invalid = sum(1 for k, v in values.items() if k in en and validate(k, en[k], v)[0])
        stale = sum(1 for k in values if k not in en)
        print(f"{lang:8} {len(missing_keys(lang, en)):7} {stale:5} {invalid:7}")


def cmd_export(lang, out):
    en = parse(EN)[0]
    data = {k: en[k] for k in missing_keys(lang, en)}
    Path(out).write_text(json.dumps(data, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    print(f"{lang}: {len(data)} missing keys -> {out}")


def cmd_apply(lang, src):
    en = parse(EN)[0]
    data = json.loads(Path(src).read_text(encoding="utf-8"))
    errors = []
    for key, value in data.items():
        if key not in en:
            errors.append(f"{key}: not in messages.properties")
            continue
        found, warnings = validate(key, en[key], value)
        errors += [f"{key}: {e}" for e in found]
        for w in warnings:
            print(f"warning {key}: {w}")
    if errors:
        print("Nothing written. Fix these and rerun:\n" + "\n".join(errors))
        sys.exit(1)

    path = lang_file(lang)
    lines = path.read_text(encoding="utf-8").splitlines()
    order = list(en)
    for key in (k for k in order if k in data):
        existing = {k: (a, b) for k, a, b in parse_lines(lines)[1]}
        if key in existing:
            a, b = existing[key]
            lines[a:b + 1] = [f"{key}={data[key]}"]
            continue
        pos = order.index(key)
        before = next((existing[k][1] + 1 for k in reversed(order[:pos]) if k in existing), None)
        after = next((existing[k][0] for k in order[pos + 1:] if k in existing), len(lines))
        lines.insert(before if before is not None else after, f"{key}={data[key]}")
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"{lang}: wrote {len(data)} entries to {path.relative_to(ROOT)}")


def cmd_check(langs):
    en = parse(EN)[0]
    failed = False
    for lang in langs or languages():
        for key, value in parse(lang_file(lang))[0].items():
            if key not in en:
                print(f"{lang} {key}: stale (not in English)")
                continue
            found, warnings = validate(key, en[key], value)
            failed |= bool(found)
            for e in found:
                print(f"{lang} {key}: ERROR {e}")
            for w in warnings:
                print(f"{lang} {key}: warning {w}")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    args = sys.argv[1:]
    if args[:1] == ["status"]:
        cmd_status()
    elif args[:1] == ["export"] and len(args) == 3:
        cmd_export(args[1], args[2])
    elif args[:1] == ["apply"] and len(args) == 3:
        cmd_apply(args[1], args[2])
    elif args[:1] == ["check"]:
        cmd_check(args[1:])
    else:
        sys.exit(__doc__)
