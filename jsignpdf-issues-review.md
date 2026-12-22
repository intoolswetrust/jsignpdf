# JSignPdf — Open Issues Review and Action Plan

**Date:** 2026-04-19 (revised 2026-08-08, 2026-08-09, 2026-09-06, 2026-12-19)
**Scope:** open issues at https://github.com/intoolswetrust/jsignpdf/issues

---

## Review team

| Expert | Domain |
|---|---|
| UX / usability | GUI layout, CLI ergonomics, error messages, i18n, accessibility, visible-signature rendering, install friction |
| Java / JVM | Java 21 compatibility, JCA/PKCS#11, BouncyCastle, threading, performance, packaging (jpackage, Flatpak), Swing vs JavaFX |
| PDF digital signatures | PAdES (B-B / B-T / B-LT / B-LTA), PKCS#7/CMS, RFC 3161 timestamping, OCSP/CRL, LTV, DSS/VRI, signature algorithms, eIDAS |
| Documentation | User manual (`website/docs/JSignPdf.adoc`), CLI `--help`, website, troubleshooting / FAQ, i18n strings, release notes |

All experts reviewed the open issues against the code on disk, flagged duplicates, and gave a priority from their domain perspective (19 issues open as of the 2026-09-06 revision; #491 and #492 added then. The 2026-12-19 revision dropped #187, #231 and #491, closed since, and added #530, #533, #534, #548 and #561). This document consolidates their verdicts — where the experts disagreed, the most informed domain wins (e.g. "is feature X in the code?" is decided by the Java or PDF-sig expert, not by UX).

---

## Priority legend

| Code | Meaning |
|---|---|
| **P0** | Correctness / compliance bug, or will break on a supported JVM — fix next release |
| **P1** | Significant friction or compliance gap — fix in this or the following milestone |
| **P2** | Valued improvement — schedule opportunistically |
| **P3** | Nice-to-have or cosmetic — accept PR, but do not plan |
| **Close** | Already covered in code/docs, not reproducible, or out of project scope |

**Effort:** S ≤ 1 day • M = 1–3 days • L = 1–2 weeks • XL > 2 weeks

---

## Executive summary

- **The LTV compliance cluster is resolved** by the EU DSS (PAdES) signing engine (PR #422). Selecting `-eng dss` produces genuine PAdES B / B-T / B-LT / B-LTA output with a real DSS dictionary, full-chain revocation, and TSA-chain revocation material — something the OpenPDF engine structurally cannot satisfy. Standalone DocTimeStamp / LTA refresh is delivered as `--timestamp-only` — see `design-doc/3.2-doc-timestamp.md`.
- **The algorithm-agility cluster (#23, #33, #255) is fixed** and no longer tracked here — see `design-doc/3.2-algorithm-agility.md`. It turned out to be mostly already solved; only the PKCS#11 PSS shape and the DSS TSA nonce needed code.
- **PKCS#11 onboarding and multi-provider support (#187, #491) are fixed** by PKCS#11 profiles (PR #519) — see `design-doc/3.3-pkcs11-profiles.md`. What remains of the cluster is environment-specific; a dedicated PKCS#11 troubleshooting page plus better diagnostics would absorb the recurring tickets at low engineering cost.
- **Visible-signature rendering** (timezone, alignment, width/height, font size) is the largest remaining user-visible cluster. Bundling them into a single "Visible Signature v2" release would close several tickets and materially raise perceived quality vs. Adobe's output.
- **The Java 25 / OpenPDF 4.0.0 switch (#561) is the next platform decision.** OpenPDF 4.0.0 is compiled for Java 25, so staying on Java 21 freezes the default engine at OpenPDF 3.0.x; Dependabot's bump (PR #564) already fails CI for that reason. It is also the natural point to resolve #243.
- **Contributors are picking up visible-signature and GUI work**: #533 (reference corner, design PR #547), #534 (password prompt) and #548 (fix PR #549) all come with an offer or a PR attached. Reviewing those quickly is cheaper than scheduling the work in-house.
- **Documentation debt is real**: several open tickets are wholly or partly "user did not find the existing docs." A FAQ / troubleshooting chapter plus focused cookbook sections (TSA, PKCS#11, LTV, install channels) would retire those without touching code.

---

## Quick-close candidates

Close-eligible conditional on verification (PR already merged or behaviour changed by OpenPDF 3 / JavaFX migration):

| # | Title | Verify |
|---|---|---|
| **#63** | `LoginException: Unable to perform password callback` | Retest — likely benign on 3.x. |
| **#139** | Comodo AAA auto-added to PKCS7 | Reporter never followed up. Close after a short investigation note in the FAQ. |

---

## LTV compliance — after the DSS engine (PR #422)

The historically dominant LTV cluster is resolved. With `-eng dss` (and `engine.dss.online.enabled=true` or local trust material for LT/LTA), JSignPdf now produces signatures that meet ETSI EN 319 142-1 baseline PAdES B-LT / B-LTA. Standalone document timestamping / LTA refresh is delivered as `--timestamp-only` (see `design-doc/3.2-doc-timestamp.md`).

**Remaining work:** none.

---

## Key-source pluggability cluster

| # | Request |
|---|---|
| **#20** | Remote signatures via web API |
| **#180** | Generic JCA provider (Azure Key Vault, AWS KMS, GCP HSM) |

**Recommendation:** start with **#180 (M, P1)** — `--provider-class`/`--provider-arg` mirrors `jarsigner`, requires no new code paths, and largely subsumes #20.

---

## Visible-signature rendering cluster

| # | Request | Priority |
|---|---|---|
| **#67** | Text alignment (left/center/right) | P2 |
| **#548** | `SIGNAME_AND_DESCRIPTION` draws the description at the fitted signer-name size — unreadable, overlapping text | P1 |
| **#99** | Font size ignored when signer name is shown — same root cause as #548 | P2 (close with #548) |
| **#165** | Width/height input (not four corners) | P2 |
| **#55** | Configurable timezone | P2 |
| **#533** | Reference corner (bottom-left / bottom-right / top-left / top-right) for the signature position, GUI and CLI | P2 |

**Recommendation — "Visible Signature v2" (M, 3–5 days):** bundle these into one release. Most are one- or two-line changes in `SignerLogic.java`, `VisibleSignatureDialog.java`, and `SignPdfForm.java`. Combined, they close several tickets and materially raise parity with Adobe's rendered signature.

**#548 / #99 — name-and-description font size (P1, S):** the reporter traced it to OpenPDF: `PdfSignatureAppearance` fits the signer name with `fitText()` on the `Font` it then reuses for the description, so the description glyphs come out at the name size while only the leading follows `-fs`. JSignPdf blocks the one OpenPDF branch that would re-fit, because `BasicSignerOptions.getL2TextFontSize()` turns any value `<= 0` into `DEFVAL_L2_FONT_SIZE` (verified). PR #549 lets a non-positive size through as auto-fit; that is the right short-term fix, provided the CLI help, the guide and the Swing spinner say what `0` means. Also report the shared-`Font` bug upstream to OpenPDF so a fixed `-fs` works too. #99 is the same bug and closes with it. The render mode is only reachable from Swing, the CLI and config files — the JavaFX GUI forces `DESCRIPTION_ONLY` (`SigningOptionsViewModel`) — which explains why few users hit it.

**#533 — reference corner (P2, S–M):** the origin stays bottom-left in PDF space and the chosen corner only changes how coordinates are converted, per page size, so presets and configs keep working. Agreed in the thread to add a corners enum to the CLI too; the contributor's design proposal is PR #547 (`design-doc/3.3-visible-signature-reference-corners.md`). Check how it interacts with negative coordinates (which already count from the opposite edge) and with the JavaFX drag-to-place overlay, which should keep working in page coordinates.

---

## PKCS#11 / hardware token cluster

Largely environment-specific. Multi-provider support (#187) and the GUI onboarding UX (#491) were delivered by PKCS#11 profiles (PR #519):

| # | Nature |
|---|---|
| **#63** | Still needs a retest on 3.x |
| **#530** | Hypersecu HYP2003 token through `WINDOWS-MY`: keystore load fails, then `Keyset does not exist` when signing (P2) |
| **#184** | Windows batch-mode hang after unregister — real bug in `PKCS11Utils.unregisterProviders` (now `Pkcs11Profiles.unregisterAll()`) (P1) |

**Recommendation:** fix **#184** in code (this is a reproducible Windows bug, not user env) and invest in a dedicated **PKCS#11 troubleshooting chapter** (`docs/pkcs11.md`) covering driver paths per OS, headless servers, login modes, and common errors. This one doc page will absorb the majority of PKCS#11 support issues at low cost.

**#530 — HYP2003 via Windows-MY (P2, S):** most likely not a JSignPdf bug. `Keyset does not exist` (`0x80090016`) comes from SunMSCAPI's `signHash`, and the reporter's `certutil -scinfo` shows only an `AT_KEYEXCHANGE` key and a provider-mapping error — the vendor's CSP is not exposing the key to CAPI the way Java asks for it. The same failure on 2.2.0 (Java 11) and 3.2.1 (Java 21) points at the middleware, not at a JSignPdf regression. Answer with the workaround: a PKCS#11 profile pointing at the vendor's PKCS#11 module (the reporter already has `HYP2003csp11IND.dll`, which by its name is that module), now easy to set up with PKCS#11 profiles. On our side, two cheap things: the load-time message (`NullPointerException: Keystore was not loaded successfully…`) should not surface as an NPE, and the troubleshooting page should name the `Keyset does not exist` → "use the token's PKCS#11 library" path.

---

## Platform: Java 25 and OpenPDF 4.0.0

| # | Request | Priority |
|---|---|---|
| **#561** | Raise the minimum Java to 25 and bump OpenPDF to 4.0.0 | P1 |
| **#243** | `sun.misc.Unsafe` warnings from OpenPDF's `MappedRandomAccessFile` | P2 (verify against OpenPDF 4.0.0) |

**#561 (P1, M):** the issue already lists the touch points — `maven.compiler.release` and `openpdf.version` in `pom.xml` (now 21 and 3.0.7), `Bootstrap.MIN_JAVA`, the four workflows, Zulu+FX 25 for jpackage, the `openjdk25` Flatpak extension, installer scripts, and the docs (README, guide, website, AGENTS.md) plus a release note. Points to settle before starting:

- **Who it breaks.** Native installers and Flatpak bundle their runtime, so only cross-platform ZIP users on Java 21–24 have to act. The bootstrap launcher's version check must name Java 25 in its message. Call it out at the top of the release notes; it may justify a major version.
- **OpenPDF 4.0.0 API changes.** Check the OpenPDF engine, `openpdf-renderer` (PDF preview) and the visible-signature code against the 4.0 release notes, and rerun the signing tests on both engines.
- **Other dependencies on 25.** JavaFX (the build pins `openjfx.version` 21; the screenshot path already notes that 23 is needed for CJK), DSS, BouncyCastle and the Monocle headless tests.
- **Close the dependabot PR #564** once this lands, and recheck #243: if OpenPDF 4 no longer calls `Unsafe::invokeCleaner`, close it.

Columns: **Status** — `close` (see quick-close list), `valid` (open, action needed), `docs` (resolvable by documentation), `cluster` (tracked in a cluster above), `partial` (partly covered by the DSS engine PR #422); **E** effort S/M/L/XL; **Pri** priority.

| # | Title (short) | Status | E | Pri | Recommendation |
|---|---|---|---|---|---|
| 20 | Remote signatures via web API | cluster | L | P2 | Subsumed by #180 (JCA provider). |
| 30 | Sign multiple docs in GUI | valid | M | P2 | Multi-select in JavaFX file chooser. CLI already supports it. |
| 51 | Remove "Contact (optional)" | valid | S | P3 | Low priority — `/ContactInfo` is still a valid PAdES field; consider keeping but de-emphasizing. |
| 55 | Timezone of signature date | cluster | S | P2 | Visible Signature v2. |
| 63 | LoginException with PKCS11 | close? | S | P3 | Retest; add log suppression if cosmetic. |
| 67 | Visible signature alignment | cluster | S | P2 | Visible Signature v2. |
| 99 | Font size ignored with signer name | cluster | S | P2 | Same root cause as #548; close together. |
| 139 | Comodo AAA auto-added | close? | S | P3 | Reporter silent; investigate once, add FAQ, close. |
| 140 | Validate-only mode | valid | XL | P2 | Out of historical focus; if pursued, delegate to EU DSS or PDFBox rather than re-implement. |
| 148 | Show equivalent CLI in GUI | valid | M | P2 | High-value learning aid; nice-to-have. |
| 165 | Width/height for visible sig | cluster | S | P2 | Visible Signature v2. |
| 180 | JCA provider support | cluster | M | P1 | Key-source pluggability — `--provider-class`/`--provider-arg`. |
| 184 | Batch-mode hangs after PKCS11 | valid | M | P1 | `AuthProvider.logout()`, replace the fixed post-unregister sleep in `Pkcs11Profiles.unregisterAll()`; force `System.exit` on CLI. |
| 243 | `sun.misc.Unsafe` deprecation | valid | S | P2 | Track OpenPDF upstream; bump `openpdf.version` when fix lands. **Will be P0 on a future JDK.** Recheck as part of #561 (OpenPDF 4.0.0). |
| 349 | Translate website | valid | M | P3 | Website i18n (Docusaurus i18n). Community-PR-friendly; not planned. |
| 492 | Export/Import presets via GUI | valid | M | P2 | GUI wrapper over the existing properties-based config (load/save named preset files); optional bundled eIDAS/EU default presets. Pairs well with `-eng dss` PAdES defaults. |
| 530 | HYP2003 token fails via Windows-MY | docs | S | P2 | Middleware/CSP issue, not a regression; reply with a PKCS#11 profile on the vendor DLL as the workaround. Replace the NPE-style load error with a plain message; add to `docs/pkcs11.md`. |
| 533 | Reference corner for signature position | cluster | S–M | P2 | Visible Signature v2. Contributor-driven; review design PR #547, then GUI dropdown + CLI enum. |
| 534 | Prompt for missing keystore password at sign time | valid | S | P2 | JavaFX only, only for password-protected types (PKCS12, JKS, JCEKS); tell "not set" apart from an intentionally empty password; cancel aborts without writing output. Leaves "Store passwords" unchanged. Contributor offered a PR. |
| 548 | Name-and-description renders description at name size | cluster | S | P1 | Visible Signature v2, but ship ahead of it. Review PR #549 (non-positive size = auto-fit) and report the shared-`Font` bug to OpenPDF. Closes #99. |
| 561 | Java 25 + OpenPDF 4.0.0 | valid | M | P1 | See the Platform section. Breaks ZIP users on Java 21–24; settle the version number and recheck #243. |

---

## Cross-cutting themes

1. **LTV was the single most valuable engineering investment — now delivered.** Six tickets, from 2019 onward, converged on the same gap; the DSS engine (PR #422) closed five of them outright, and `--timestamp-only` closed the last.
2. **Error messages are the cheapest UX upgrade.** Several tickets surface stack traces where a one-line user-facing message would do (e.g. the residual #63 login noise, or the NPE-worded keystore load failure in #530). Adding a thin user-facing error layer pays off across dozens of tickets.
3. **CLI ↔ GUI feature parity** (#30, #148, #548 — name-and-description mode is not reachable from JavaFX at all) — the CLI has options the GUI lacks and vice versa. A small parity audit exposes most of them.
4. **Packaging has quietly matured**: Flatpak, Windows jpackage with bundled JRE, macOS DMG. Several "it doesn't run" issues (#184, and #172 which was closed on these grounds) can be retired by steering users toward the bundled installer rather than `java -jar`.
5. **Swing/JavaFX duality**: JavaFX is now the default GUI. Several Swing-only tickets (#30, #51, #67, #165) should first be verified against the FX code path before being worked on — some may already be moot.
6. **Documentation discoverability** is a silent source of issues: #30 is partially "user didn't find the docs." A FAQ plus cookbook pages (TSA, PKCS#11, LTV, install channels) would absorb most of them.

---

## Suggested roadmap

| Milestone | Contents | Effort | Closes |
|---|---|---|---|
| **3.1 — DSS engine (PAdES)** | EU DSS signing engine: PAdES B / T / LT / LTA, DSS dictionary, full-chain + TSA-chain revocation, TSA hash hardening, `--pades-level`, `--overwrite` (PR #422) | delivered | LTV cluster |
| **3.2 — Algorithm agility + Key-source pluggability** | Algorithm agility delivered (#23, #33, #255 — see `design-doc/3.2-algorithm-agility.md`). Remaining: `--provider-class`/`--provider-arg` (#180), remote signing hook (#20) | ~1 week | #20, #180 |
| **3.3 — Visible Signature v2 + GUI parity** | #548 + #99 (font size, PR #549 — ship first), #533 (reference corner, PR #547), #534 (password prompt), #51, #55, #67, #165; JavaFX multi-select (#30); verbose CLI preview (#148) | ~1 week | several |
| **3.4 — PKCS#11 follow-up** | PKCS#11 profiles delivered (#187, #491 — PR #519). Remaining: batch-mode hang after unregister (#184); `docs/pkcs11.md` | ~3 days | #184 (+ absorbs support traffic) |
| **Java 25 baseline** | Minimum Java 25, OpenPDF 4.0.0, JavaFX/DSS/BouncyCastle on 25, CI + jpackage + Flatpak runtimes, docs and release note (#561); recheck #243 | ~3 days | #561, possibly #243 |
| **Ongoing / low** | #140 (validation mode), #243 (track OpenPDF), #63/#139 (retest & close), #349 (website i18n), #492 (preset import/export) | — | as PRs arrive |

---

## Notes on methodology and caveats

- Each expert report is based on the issue text, comment threads, and a fresh read of the code. Where an expert said "covered in current code," it was grep-verified. Where they said "duplicate," the referenced ticket was cross-checked.
- The Swing → JavaFX migration means several "GUI bug" tickets should be retested on the FX code path before implementation effort is spent.
- Priorities reflect project-maintainer perspective, not end-user urgency for a specific workflow.
- This plan omits estimates for administrative work (release notes, Flathub listing, website updates) — assume ~1 day per milestone for that.
