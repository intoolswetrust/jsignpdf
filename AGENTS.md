# AGENTS.md - JSignPdf

## Project Overview

JSignPdf is a Java application for adding digital signatures to PDF documents. It provides both a GUI (JavaFX default, Swing fallback via `-Djsignpdf.swing=true`) and a CLI interface.

- **Java**: 21+
- **Build**: Apache Maven multi-module
- **Repository**: https://github.com/intoolswetrust/jsignpdf

## Build Commands

```bash
mvn clean install                    # Build everything (with tests)
mvn clean install -DskipTests        # Build without tests
mvn test -Dtest=BasicSigningTest     # Run a single test class

mvn -pl jsignpdf -am -Pscreenshots test   # Regenerate the JavaFX screenshots, off-screen (manual)
./website/capture-screenshots-x11.sh      # Same images, with window decorations (manual)
```

Both paths walk the same states through `ScreenshotScenario` (test sources, excluded from every normal run)
and overwrite the JavaFX images under `website/docs/img/javafx/` plus the copies the site serves from
`website/static/img/screenshots/`. Fixtures come from `distribution/demo/`, staged into a neutral directory
so no developer home path is baked into an image.

| | `-Pscreenshots` (`FxScreenshotGenerator`) | `capture-screenshots-x11.sh` (`DecoratedScreenshotRunner`) |
|---|---|---|
| How | `Node.snapshot()` under headless Monocle | real window on X, grabbed with `xdotool` + ImageMagick |
| Needs | nothing beyond the build | xdotool, x11-utils, imagemagick, a WM, Xvfb (unless `--no-xvfb`) |
| Decorations | none | yes, whatever the window manager draws |
| Reproducible | yes | depends on the WM, theme and fonts present |
| Confirmation dialog | composited in | captured live, with its own chrome |

Default to the off-screen path; reach for the script when the images should show the app as a user sees it.
The two are not pixel-interchangeable, so regenerate a whole set with one of them rather than mixing.
Review the diff before committing: the signature preview prints the current date, so every run produces
slightly different pixels, and the decorated path additionally bakes the version into the title bar
(`--version` overrides it). The Swing images are still captured by hand.

Two options exist on both paths:

- **Translations.** `-Djsignpdf.screenshot.locales=all` (or a comma-separated list of BCP-47 tags from
  `SupportedLanguages`), `--locales all` for the script. Adds one empty main window per translation under
  `website/static/img/screenshots/locales/`. Off by default — twenty images that do not need refreshing with
  every UI change; the *Translations* section of `website/content/screenshots/_index.md` shows them. Each translation is captured in its own JVM
  started in that language, because JavaFX builds its fontconfig fallback chain once per JVM from the startup
  locale. **CJK needs JavaFX 23:** OpenJFX 21 (the build's `openjfx.version`) leaves CJK fonts out of that
  chain, so ja / zh-CN / zh-TW show empty boxes. Add `-Dopenjfx.version=23.0.2` (Maven path) or
  `--javafx-version 23.0.2` (script); `--app` against a DEB/RPM/Flatpak install already runs 23.
- **Preferences dialog.** Always captured, General tab, as `preferences-general.png`.

The script also takes `--app <path>` to point at an installed JSignPdf instead of the build. There is no
handshake with a released binary, so that mode captures only what a cold start reaches — the main window and
the Preferences dialog (via the `Ctrl+,` accelerator, so it works in any UI language), one launch per
`--locales` tag. It drives the JVM through `JAVA_TOOL_OPTIONS`, which any launcher forwards: `user.language`
for the locale (every release reads it, unlike the `-o ui.language=` override added in 3.2.0) and `user.home`
for isolation. `HOME` alone is not enough — the JVM takes `user.home` from the password entry, so the app
would still find the real `~/.JSignPdf`, migrate it, and put that user's keystore path and recent files into
the images.

Verified against 3.1.0-RC-2; older releases should work, since nothing in that mode depends on a flag this
tree happens to have.

## Module Structure

```
jsignpdf-root/
├── jsignpdf-bootstrap/  # Java-8 launcher (Bootstrap.java): JRE-version check + JFX
│                          classifier picker + reflective Signer.main. Used by the
│                          cross-platform ZIPs (bin/jsignpdf.sh|.cmd → Bootstrap → Signer).
├── engines/            # Signing-engine SPI + bundled engines (Maven parent module)
│   ├── api/            #   Engine SPI (SigningEngine, Capability) + the shared core model
│   │                       (BasicSignerOptions, Constants, types/) and the canonical
│   │                       messages*.properties resource bundle.
│   ├── openpdf/        #   Default OpenPDF engine (id `openpdf`) — unchanged signatures.
│   └── dss/            #   EU DSS PAdES engine (id `dss`) — PAdES B/T/LT/LTA.
├── jsignpdf/            # Main application (GUI + CLI + engine discovery/gating)
├── installcert/         # Certificate installer utility
├── distribution/        # Per-platform packaging — assembles full + minimal ZIPs and
│                          drives jpackage for MSI / DEB / RPM / DMG (windows/, linux/,
│                          macos/ subfolders) plus the Flatpak manifest.
└── website/             # Hugo documentation site (not a Maven module)
    └── docs/JSignPdf.adoc  # ★ authoritative user guide (see below)
```

## Key Documentation Artifacts

Keep these in sync with the code; user-facing features are not "done" until they land here too.

| File | Role | When to update |
|---|---|---|
| `website/docs/JSignPdf.adoc` | **Authoritative user guide.** Single source of truth consumed by both the Hugo site (`website/content/docs/guide/index.adoc` is regenerated from it by `website/prepare.sh`) and the Maven PDF build in `distribution/`. | Any new or changed user-visible feature: new CLI flags, new GUI panels, changed defaults, new keystore types, new exit codes, etc. Update the synopsis block, the relevant option table, and add a dedicated subsection if the feature has non-obvious usage. |
| `distribution/doc/release-notes/<version>.md` | Release notes for one version — the single source feeding three sinks: the GitHub Release body, the bundled `README.md`, and the generated AppStream `<release>` entry in the Linux metainfo. **Must follow the strict format documented in `distribution/doc/release-notes/README.md`** (H1 + intro paragraph + one flat bullet list; only `**bold**`/`` `code` `` inline; no links, headings, or nested bullets) or the release workflow's `appstreamcli validate` step fails. | Every release-worthy change. |
| `README.md` | Top-level project landing page. Concise feature overview + pointers to the guide. | Only for high-signal changes (new feature categories, platform support, install paths). |
| `engines/api/src/main/resources/net/sf/jsignpdf/translations/messages.properties` | Canonical English resource bundle (all others are Weblate-synced). CLI `--help` text comes from here. Lives in the `engines/api` module so both the engines and the app can read it. | Any new CLI option or GUI string. Non-English `messages_*.properties` files are synced with Weblate: fill in or fix them only through the `/translate` skill (or its `translations.py` helper), which validates placeholders and MessageFormat quoting, and keep such changes in a dedicated translations PR. |
| `design-doc/<version>-<topic>.md` | Design notes for larger changes. | Before implementing a non-trivial feature. |

When a PR touches a user-visible feature without updating `JSignPdf.adoc`, flag it as incomplete.

## Source Code Layout

Java code lives in two places under the `net.sf.jsignpdf` package root: the shared core +
engine SPI in `engines/api/` (and the bundled engines in `engines/openpdf/` and `engines/dss/`),
and the application (GUI + CLI) in `jsignpdf/`.

**`engines/api/src/main/java/net/sf/jsignpdf/`** — shared core model + engine SPI (no UI deps):

```
net.sf.jsignpdf
├── BasicSignerOptions.java      # Central model for all signing configuration
├── Constants.java               # CLI arg names, default values, config keys
├── JSignEncryptor.java          # PDF encryption helper
├── engine/                      # Engine SPI: SigningEngine, Capability, EngineConfig
├── extcsp/                      # External crypto providers (CloudFoxy)
├── ssl/                         # SSL/TLS initialization
├── types/                       # Enums and value types (HashAlgorithm, ...)
└── utils/                       # KeyStoreUtils, ResourceProvider, PropertyProvider, etc.
```

The bundled engines register via `META-INF/services/net.sf.jsignpdf.engine.SigningEngine`:
`engines/openpdf/` (id `openpdf`, default) and `engines/dss/` (id `dss`, PAdES).

**`jsignpdf/src/main/java/net/sf/jsignpdf/`** — application (GUI + CLI + engine wiring):

```
net.sf.jsignpdf
├── Signer.java                 # Entry point - launches CLI or GUI
├── SignerLogic.java             # Drives a SigningEngine (no UI dependencies)
├── SignerOptionsFromCmdLine.java # CLI parsing into BasicSignerOptions
├── SignPdfForm.java             # Swing GUI (legacy, .form files are IDE-generated)
├── engine/                      # EngineRegistry (discovery), EngineMismatchValidator (CLI gating)
├── fx/                          # JavaFX GUI (default)
│   ├── JSignPdfApp.java         #   Application entry point
│   ├── FxLauncher.java          #   Static launcher called from Signer.main()
│   ├── view/                    #   FXML files + controllers (MainWindow, settings panels)
│   ├── viewmodel/               #   DocumentViewModel, SigningOptionsViewModel, SignaturePlacementViewModel
│   ├── service/                 #   PdfRenderService, SigningService, KeyStoreService
│   ├── control/                 #   PdfPageView, SignatureOverlay
│   └── util/                    #   FxResourceProvider, SwingFxImageConverter, RecentFilesManager
├── preview/                     # PDF page rendering (Pdf2Image)
├── types/                       # App-only enums and value types
└── utils/                       # App-only helpers
```

## Architecture

```
CLI (SignerOptionsFromCmdLine)  ──┐
                                  ├──> BasicSignerOptions ──> SignerLogic.signFile() ──> SigningEngine
GUI (JavaFX / Swing)            ──┘         (model)              (orchestration)         (openpdf | dss)
```

- **`BasicSignerOptions`** is the central model. Both CLI and GUI populate it, then pass it to `SignerLogic`.
- **`SignerLogic`** has no UI dependencies. It resolves a `SigningEngine` (via `EngineRegistry`) and delegates the actual signing to it.
- **Signing engines** are discovered with `ServiceLoader`. Each declares a set of `Capability` values; the CLI fails fast on unsupported options via `EngineMismatchValidator`, and the GUI disables the matching controls.
- **JavaFX GUI** uses MVVM: ViewModels with JavaFX properties, FXML views with `%key` i18n, background services wrapping `SignerLogic` and `Pdf2Image`.

### i18n

- Resource bundles: `net/sf/jsignpdf/translations/messages*.properties`
- CLI keys: `console.*`, `hlp.*`
- Swing keys: `gui.*`
- JavaFX keys: `jfx.gui.*`

### Configuration

Per-user state lives under a platform-native `<config-dir>` resolved by `ConfigLocationResolver` (Linux: `$XDG_CONFIG_HOME/jsignpdf` or `~/.config/jsignpdf`; Windows: `%APPDATA%\JSignPdf`; macOS: `~/Library/Application Support/JSignPdf`). Override with `JSIGNPDF_CONFIG_DIR`. `PropertyStoreFactory` hands out `PropertyProvider` / `AdvancedConfig` instances backed by these files; tests construct them directly with a temp path instead of going through the singleton.

- **Main config** -- `<config-dir>/config.properties` -- last-used signing settings; passwords encrypted per-user. Backed by `BasicSignerOptions` / `PropertyProvider`.
- **Presets** -- `<config-dir>/presets/preset-<epoch-millis>.properties` -- saved signing-option bundles. Display name lives inside as `preset.displayName`. Loaded/managed by `PresetManager`.
- **Advanced config** -- `<config-dir>/advanced.properties` -- app-global tweaks (font, certificate checks, relax SSL, PDF preview backends, default TSA hash). Two-layer overlay: user file → bundled defaults from `/net/sf/jsignpdf/conf/advanced.default.properties`. Read via `AppConfig` static accessors; edited via the JavaFX _File > Preferences..._ dialog (`PreferencesController`).
- **PKCS#11 profiles** -- `<config-dir>/pkcs11.cfg` (profile `default`, read in place) plus `<config-dir>/pkcs11/<id>.cfg` -- SunPKCS11 provider configs with `#jsignpdf:` comment metadata (`label`, `provider`, `catalog`). `Pkcs11Profiles` (`engines/api`, `net.sf.jsignpdf.pkcs11`) parses them at startup without loading any driver and registers a profile's provider on first use; the selection is `BasicSignerOptions.ksProvider` (`--keystore-provider`). Edits from the Preferences dialog apply immediately. See `design-doc/3.3-pkcs11-profiles.md`.
- **Legacy migration** -- on first launch, `ConfigLocationResolver.resolveAndMigrate()` copies `~/.JSignPdf` to `config.properties`. The original is left in place for downgrade safety.

## Testing

- **JUnit 4** - test sources under `jsignpdf/src/test/java/`
- **Signing tests** (`signing/` package): use `SigningTestBase` which creates temp PDFs dynamically
- **JavaFX UI tests** (`fx/FxTranslationsTest`): headless via Monocle, loads FXML with different locales and verifies node text

## CI/CD (GitHub Actions)

| Workflow | Trigger | Purpose |
|---|---|---|
| `pr-builder.yaml` | PR/push to master | `mvn verify` with Java 21 |
| `push-snapshots.yaml` | Push to master | Deploy SNAPSHOTs to Maven Central |
| `do-release.yml` | Manual dispatch | **Irreversible half** of a release: `mvn release:prepare`/`perform` → version-bump commits, git tag, Maven Central deploy of the library jars **and** the `full`/`minimal` distribution ZIPs (classified artifacts on `com.github.kwart.jsign:jsignpdf-distribution`, signed via the `release` profile). On success it chains to `package-release.yml`. **Do not re-run on a packaging failure** — re-dispatch `package-release.yml` instead. |
| `package-release.yml` | Auto (called by `do-release.yml`) **or** manual dispatch | **Resumable half**: downloads the published `full`/`minimal` ZIPs from Maven Central (bounded retry for repo1 propagation), then per-platform jpackage matrix (windows-2022 / ubuntu-24.04 x2 / macos-14) → Flatpak matrix (x86_64 + aarch64) → publish (SHA-256 + SourceForge mirror + GitHub Release). The matrix packages the **exact Central bits** (scripts read the unpacked ZIP via `JSIGNPDF_LIB_DIR`), so re-dispatching it with the same `release-version` cleanly recovers a timed-out run without re-releasing. Native installers use Azul Zulu+FX 21 (`java-package: jdk+fx`) so JavaFX modules are available to `jlink`. No Intel-macOS build is shipped (Apple discontinued Intel; `macos-13` retiring). See `design-doc/3.1-separate-release-steps.md`. |
