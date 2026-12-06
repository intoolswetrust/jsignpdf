---
name: translate
description: Find missing JSignPdf translations in messages_*.properties, fill them in with one parallel subagent per language, validate MessageFormat quoting and placeholders, and suggest a PR. Use when the user runs /translate or asks to complete or update translations.
---

# Translate

Bundles live in `engines/api/src/main/resources/net/sf/jsignpdf/translations/` (UTF-8). `messages.properties` (English) is the source. The helper validates and writes the files; nobody edits them by hand.

```bash
T=.claude/skills/translate/scripts/translations.py
python3 -I $T status              # missing / stale / invalid per language
python3 -I $T export LANG OUT     # missing keys as JSON {key: english}
python3 -I $T apply LANG IN       # validate JSON {key: translation}, insert in English key order
python3 -I $T check [LANG ...]    # validate existing entries; ERRORs fail, warnings don't
```

Regional variants such as `pt_BR` only override their parent (`pt`), so `status` never lists them as missing.

## Steps

1. Ask the user to commit and push pending Weblate changes and lock the component (or confirm nothing is pending), so the PR does not conflict with Weblate. Run `status` from the repo root. Stop if nothing is missing. Report pre-existing `check` ERRORs to the user, but don't fix them unasked.
2. For each language with missing keys, `export` to `<scratchpad>/translate/<lang>.json`.
3. Spawn one `general-purpose` subagent per language **in a single message**, so they run in parallel, with the prompt below.
4. When all of them have finished, run `status` and `check`, then `git diff --stat`. Run `mvn -pl jsignpdf -am test -Dtest=FxTranslationsTest -Dsurefire.failIfNoSpecifiedTests=false`.
5. Report per-language counts and anything a subagent flagged. Suggest a PR: branch `translations-<date>`, title "Fill in missing translations", and a body listing the languages and key counts. The body should say the strings are machine-translated and need native-speaker review on Weblate. Do not stage, commit or push unless the user asks.

## Subagent prompt

> Translate the JSignPdf UI strings in `<scratchpad>/translate/<lang>.json` from English to `<language name>` (`<lang>`). Write `<scratchpad>/translate/<lang>.out.json` with the same keys, then run `python3 -I .claude/skills/translate/scripts/translations.py apply <lang> <scratchpad>/translate/<lang>.out.json` from the repo root. If it reports errors, nothing was written: fix the errors and rerun until it succeeds. Edit nothing else.
>
> Rules:
> - Match the existing terminology and tone of `engines/api/src/main/resources/net/sf/jsignpdf/translations/messages_<lang>.properties`. Grep it for terms such as keystore, alias, signature, timestamp, certificate.
> - Values are raw `.properties` text: keep `\n`, `\t` and other escapes exactly as written, and use no literal line breaks. Write non-ASCII characters directly (UTF-8), not as `\uXXXX`.
> - Keep every `{0}`, `{1}` … placeholder. You may reorder them for the grammar.
> - **Quotes (java.text.MessageFormat).** If the English value contains a `{n}` placeholder or `''`, the text goes through MessageFormat. There, every literal ASCII apostrophe must be written as `''`, and `'{0}'` must be written `''{0}''`; a single `'` silently drops text. If the English value has neither, use a single `'`, never `''`. Typographic quotes (’ „ “ « » 「 」) need no escaping, so prefer the ones your language normally uses.
> - Keep a single `&` mnemonic marker in `gui.*` values that have one in English, placed before a letter of the translated word.
> - Leave untranslated: CLI options (`--keystore-provider`), property names (`buffering.mode`), file names, code values, and product names (JSignPdf, PKCS#11, PAdES, DSS, OCSP, CRL, TSA).
> - Reply with the number of keys written and any strings you were unsure about.
