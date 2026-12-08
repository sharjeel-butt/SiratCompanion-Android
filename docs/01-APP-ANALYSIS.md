# Sirat Companion — HarmonyOS Application Analysis

Source repository: [`sharjeel-butt/SiratCompanion-HOS`](https://github.com/sharjeel-butt/SiratCompanion-HOS)
Analysed revision: `main` @ v4.1.0 (versionCode 4000010, buildVersion 410)
Analysis date: 2026-11-18

This document is a complete anatomy of the HarmonyOS application. It exists so that the
Android port can be validated feature by feature rather than by vibes. Everything here is
measured from the source tree, not inferred from the README.

---

## 1. Headline findings

| Dimension | Measurement |
|---|---|
| Language | ArkTS / ArkUI (declarative, strict mode), HarmonyOS Stage model |
| Source files | **125 `.ets` files** |
| Source lines | **48,498** |
| UI-bearing files | 47 files, **33,494 lines** (69%) |
| Logic-only files | 78 files, **19,851 lines** (41%) |
| Screens (`@Entry` pages) | **18** routed pages + 7 embedded widgets |
| Reusable components | 9 shared components, 206 `@Builder` fragments |
| Reactive state fields | 345 `@State`, 182 `@StorageLink`, 164 `@Watch`, 97 `@Local`, 73 `@Prop`, 17 `@Param` |
| Bundled assets | **210 files, 95.1 MB** (`rawfile/`) |
| External `ohpm` dependencies | **none** (only `hypium` + `hamock` test harnesses) |
| Third-party runtime libraries | **none** — the app is dependency-free ArkTS |
| Localized strings | 835 base keys × 7 languages (568 KB of `string.json`), plus 7 runtime `i18n/*.json` bundles |
| Vector icons | 75 SVG |
| Prayer calculation methods | 24 |
| Theme presets | 5 (Sirat, Sirat Classic, Noor, Sahar, Bahar) |
| Abilities | `EntryAbility` (UI), `EntryBackupAbility` (backup), `EntryFormAbility` (widgets), `PrayerIntentExecutor` (AI intents) |
| Distribution data | 35 per-country mosque databases, 44.8 MB, **downloaded on demand**, not bundled |

Three findings materially shape the Android migration:

1. **There is no third-party code to re-platform.** Every dependency is a HarmonyOS system
   kit. The port is therefore a rewrite of *logic + UI*, not a dependency swap. Nothing in
   the data layer needs a new format.
2. **The content platform is portable verbatim.** 95 MB of gzipped SQLite and JSON ships
   as-is; Android can read the identical bytes. This is the single biggest risk reduction —
   no content re-authoring, no licensing renegotiation, no database regeneration.
3. **The UI is declarative and state-driven.** 182 `@StorageLink` bindings and 164 `@Watch`
   callbacks implement a global, observable key-value state bus. Mapping that to Compose is
   mechanical, but it must be done deliberately: Compose's recomposition model is not
   ArkUI's, and naive one-to-one translation produces recomposition storms.

---

## 2. Repository and build anatomy

```
SiratCompanion-HOS/
├── AppScope/                    app-level identity + icon layers
│   ├── app.json5                bundleName com.siratcompanion.hos.app, v4.1.0
│   └── resources/base/media/    layer icon: 1024² foreground + background PNG
├── entry/                       the single HAP module (stage mode)
│   ├── build-profile.json5      arkOptions; obfuscation off
│   ├── oh-package.json5         no runtime deps
│   └── src/main/
│       ├── module.json5         abilities, permissions, deviceTypes
│       ├── ets/                 125 ArkTS files (the whole application)
│       └── resources/
│           ├── base/element/    835 strings, colors, floats, strarray
│           ├── {ar,bn,id,tr,ur,zh}/element/   localized string tables
│           ├── base/media/      75 SVG icons + layered icon + splash art
│           ├── base/profile/    main_pages, form_config, backup_config,
│           │                    intent_config, easy_go
│           ├── phone-{l..xxx}dpi/media/  splash + icon bitmaps per density
│           └── rawfile/         95.1 MB canonical content bundle
├── hvigor/hvigor-config.json5   build tool version pin
├── mosques-data/                35 per-country SQLite DBs published for CDN download
├── docs/                        GitHub Pages privacy policy microsite (7 languages)
└── screenshot/                  store listing art
```

### Build configuration

| Setting | Value |
|---|---|
| `compileSdkVersion` / `targetSdkVersion` | `26.0.0` (HarmonyOS 6.0 / API 26) |
| `compatibleSdkVersion` | `6.0.0(20)` — **API 20 floor** |
| `runtimeOS` | HarmonyOS |
| `modelVersion` | `26.0.0` |
| Build tool | hvigor + DevEco Studio |
| Products | `default` (debug-signed), `release-app` (release-signed) |
| Signing | signing material referenced from `build-profile.json5`, which is **gitignored**; `build-profile.json5.example` + `SIGNING.md` document the expected shape |
| `deviceTypes` | `phone`, `tablet`, `2in1` |
| `supportWindowMode` | `fullscreen`, `split`, `floating` |
| `minWindowWidth/Height` | 320 × 480 vp |

The **API 26 / API 20 floor split** is important: the app ships to devices four API levels
back and gates newer capabilities at runtime. `MainTabs` does exactly this for the
HarmonyOS-7 immersive material (`HDS_MIN_API = 23`). Any Android port must reproduce this
"new capability, graceful fallback" pattern rather than assuming the newest OS.

### Abilities and extension points

| Ability | Type | Responsibility |
|---|---|---|
| `EntryAbility` | UI | 27 KB. Creates preferences, runs `BundleBootstrap`, resolves language/theme/locale, handles `Want` deep links from widgets, seeds widget data, schedules reminders, survives configuration changes. |
| `EntryBackupAbility` | backup | 21 KB. `onBackup` / `onRestore` over preferences + tasbih + progress, with the diagnostic log excluded. |
| `EntryFormAbility` | form | 11 KB. Hosts 6 widget types, refreshes them on `updateDuration` and on demand. |
| `PrayerIntentExecutor` | insightIntentUI | 9 KB. Two AI intents: `GetPrayerTimes`, `GetRamadanStatus`. |

`EntryAbility` is the de-facto composition root: 27 KB of lifecycle orchestration. On
Android this becomes `Application` + a single-Activity composition root, and the split
matters because process-death restoration behaves differently.

---

## 3. Runtime architecture

### 3.1 Three layers

The codebase is explicitly layered, and the convention is documented in the README:

```
pages / widgets        @Entry + @Component. Hold @State, @Builder, event handlers.
                       Render and delegate. No business logic.
        │
helpers / services     Stateless façades: SettingsHelper, NotificationHelper,
                       PrayerManager, TasbihManager, DuaService, QuranService.
        │
core / engines         PrayerTimeCalculator, TimezoneResolver, UmmAlQuraEngine,
                       PreferencesHelper, WMM, Qibla geometry.
```

The rule of thumb is enforced by convention, not by the compiler: **pages never touch
`@ohos.data.preferences` directly.** This layering is the reason the port is feasible — the
bottom two layers are plain algorithmic code with almost no platform surface.

### 3.2 The global state bus

ArkUI's `AppStorage` acts as a process-wide observable key-value store. The app leans on it
heavily:

- **182 `@StorageLink` fields** bind a component field to a global key bidirectionally.
- **164 `@Watch` callbacks** react to those bindings.
- **"Version" counters** are the change-propagation trick: rather than watching a value,
  the app bumps an integer so every watcher fires reliably. There are eleven of them:

  `calc_settings_version`, `location_version`, `hijri_calendar_version`,
  `event_settings_version`, `tasbih_state_version`, `ramadan_state_version`,
  `prayer_state_version`, `custom_events_version`, `dua_bindings_version`,
  `tab_refresh_tick`, `app_foreground_tick`.

  The README explains why: *"an incrementing integer reliably triggers @Watch on every SDK
  build, whereas a direct @StorageLink on a string setting can miss notifications."*

**Porting implication.** This is not incidental — it is the app's reactivity backbone, and
it interacts with settings that must take effect live across five simultaneously-mounted
tab pages. On Android, the correct mapping is a single `StateFlow`-based store (or a Compose
`mutableStateMapOf`) with the version counters preserved as first-class fields, so that the
same "bump to invalidate" contract survives. Replacing the counters with per-key flows is
possible but changes timing semantics across tabs; do it as a deliberate refactor, not as a
side effect of translation.

### 3.3 Navigation model

There are two navigation systems in play, and the split is deliberate:

- **`MainTabs`** is the single `@Entry` root hosting the five primary screens inside a
  native `Tabs(barPosition: End)` container: Home → Prayers → Calendar → Compass → Tasbih.
  It is not routed to; it is the app.
- **All other 17 pages** are routed with `router.pushUrl()` / `router.back()` and registered
  in `main_pages.json`.

The README states the reason plainly: *"HarmonyOS 7 grants the immersive system material
only to specific host components. The bottom TabBar of a horizontal Tabs qualifies."* A
platform-specific host constraint, not an architectural preference.

`pages/NavHelper.ets` carries route direction hints (push vs. replace) for back-stack
correctness, and `STORAGE_KEY_NAV_TARGET_TAB` lets a widget or notification land on a
specific tab on cold start — with an explicit whitelist in `EntryAbility.WIDGET_TARGET_PAGES`
so a misconfigured widget cannot open a page against an empty router stack and trap the user
without a back button. **That guard is a real bug fix and must survive the port.**

Android mapping: one `ComponentActivity` + Navigation-Compose, with the five primary tabs as
a nested `NavHost` sharing a `Scaffold` bottom bar, and the secondary pages as destinations in
the same graph. Widget/notification deep links become `Intent` extras validated against the
same whitelist.

### 3.4 Responsive layout

`LayoutHelper` + `Breakpoints` classify width into `xs / sm / md / lg` via
`mediaquery.MediaQueryListener` and publish the class to `AppStorage`. Pages read it to pick
column counts, padding and whether to show side rails. `deviceInfo.deviceType` additionally
gates 2-in-1 (desktop) behaviour, including a shorter splash (400 ms vs 1500 ms) and a
preferred initial window size of 800 × 1100 vp.

Android mapping: `WindowSizeClass` or a simple `BoxWithConstraints` classifier in a
`CompositionLocal`, plus `ActivityInfo`/`isLargeScreen` checks for the desktop path.

---

## 4. Feature inventory

Line counts are measured; they indicate where porting effort concentrates.

### 4.1 Prayer times — 11 files, 5,734 lines

| File | Lines | Role |
|---|---|---|
| `prayer/Prayer.ets` | 62,200 B | The Prayers tab: header, timeline, sun path, day navigator |
| `prayer/NotificationHelper.ets` | 33,647 B | Reminder scheduler, backend dispatcher |
| `prayer/PrayerTimeCalculator.ets` | 30,609 B | **Astronomy engine — 24 methods** |
| `prayer/PrayerSunPath.ets` | 22,126 B | 24-hour arc, ticker, midnight slide |
| `prayer/PrayerManager.ets` | 22,129 B | Prayer state, per-day persistence |
| `prayer/HomeController.ets` | 20,377 B | Snapshot builder for the dashboard |
| `prayer/PageHeader.ets` | 12,382 B | Shared Hijri/location/prayer header |
| `prayer/ExtraTimingToggleRow.ets` | 1,981 B | Per-timing visibility row |
| `prayer/PrayerOffsetsHelper.ets` | 1,689 B | ±60 min offsets, clamp, format |
| `prayer/PrayerModel.ets` | 416 B | `PrayerModel`, `ExtraTiming` |
| `prayer/AdvancedCalcModels.ets` | 1,230 B | Rounding/midnight/high-latitude/polar enums |

Behaviour that must be preserved bit-for-bit:

- 24 methods (Karachi, ISNA, MWL, Jafari, Umm al-Qura, Egyptian, Sunni Iraq, Qatar,
  Singapore, France 12/15/18, Turkey, Turkey Europe, Russia, UAE, Dubai, Kuwait,
  Moonsighting Committee, Tehran, Indonesia, Algeria, Brunei, Custom) with their exact
  Fajr/Isha angles, and the 90-minute Isha intervals for Umm al-Qura and Qatar.
- Diyanet **temkin** offsets; the Jafari Maghrib rule.
- Standard vs. Hanafi Asr (shadow factor).
- Five high-latitude rules, polar resolution, Shafaq variants for Isha.
- Rounding methods and midnight-method variants.
- Per-prayer minute offsets, clamped to ±60.
- **Timezone is the location's, not the device's.** `TimezoneResolver` resolves it from
  nearest city within 300 km → country bounding box → longitude estimate, then applies
  US/EU/AU/NZ/Egypt DST rules by date. A device-local-time shortcut here is the single
  easiest way to ship wrong prayer times to travellers and will not be caught by ordinary
  testing.

### 4.2 Tasbih — 9 files, 4,059 lines

Vertical bead string with two render styles (Premium canvas-rendered 3-D beads, Classic),
nine bead themes, swipe-up to count / swipe-down to undo, fly-and-pop animation, five click
sounds plus haptics, tasbih→prayer binding with **independent per-prayer live counts**,
lifetime counter, 90-day rolling history, daily targets, statistics and streaks.

`TasbihCanvasRenderer.ets` (15,699 B) draws beads on an ArkUI `Canvas` with
`CanvasRenderingContext2D`. On Android this becomes a custom `Canvas` `Composable` or a
`View` with `onDraw` — the same drawing primitives exist, but the code does not translate
line-for-line.

### 4.3 Hijri calendar — 16 files, 3,565 lines

Dual engines (Umm al-Qura KACST table, arithmetical Tabular) behind a common interface,
±3-day user offset, localized month names, Islamic-event lookup, custom events with
notifications, and event-tradition filtering (universal / Sunni / Shia / all).

`HijriCalendarPage.ets` is 60,824 B — the largest single page after Home.

### 4.4 Home dashboard — `pages/HomePage.ets`, 156,838 B

The single largest file in the project (≈3,500 lines). Sections in fixed order — Next Event,
Daily Prayers, Daily Tasbih — plus a Ramadan card, live Imsak/Maghrib countdown, pull to
refresh, progress ring, prayer dots, current-prayer pill with an inline prayer-bound tasbih
pill and popup. **This one file is the biggest single porting item in the project.**

### 4.5 Quran — 2 files, 330 lines + database

`QuranService` (9,835 B) over `quran.db`, with a reader page, surah details, recitations,
independent translation language selection, and typography for Arabic scripts.

### 4.6 Hadith — 6 files, 1,285 lines + 6 databases

Canonical/sealed architecture: `core.db` holds hadiths, narrators, narrator links and
gradings; per-language `hadith.db` holds translations joined on original IDs; metadata
documents drive section navigation (`master_sections`, per-language `*_sections`,
`section_aliases_v2`); `HadithSearchService` provides search; `SanadTimeline` renders the
chain of narration; `GradeBadge` renders authenticity grades.

Per-language DBs are **lazy-extracted** (`HadithDbHelper.openDatabase`) — deliberately, so a
language the user never opens costs no disk.

### 4.7 Duas — 5 files, 577 lines + JSON

7-language dua corpora plus a keyword map, categories, and custom-event keyword bindings.

### 4.8 Qibla — 4 files, 966 lines

`QiblaCalculator` (bearing + distance), `QiblaSensorHelper` (orientation sensor with
fallback, low-pass filter, angle unwrapping), `QiblaPage` (22,558 B),
`QiblaCalibrationOverlay` (figure-8 calibration).

### 4.9 Mosque finder — 4 files, 376 lines + CDN data

Offline per-country SQLite databases, downloaded on demand from the repo's `mosques-data/`
folder over jsDelivr and cached. Nearest-mosque queries are local once a country is cached;
custom mosques are stored in preferences.

### 4.10 Ramadan — 3 files, 898 lines

Fasting / Qada / Taraweeh tracking, Ashras, Laylat al-Qadr, Jummah tul Widah, per-day log
with versioned persistence (`RamadanStorage`, 18,644 B).

### 4.11 Progress and statistics

`ProgressHelper` (25,900 B): weekly/monthly/yearly aggregation, streaks (current and best),
heatmaps, per-prayer breakdown; surfaced by two dedicated pages
(`PrayerProgressPage`, `TasbihProgressPage`, 31 KB + 15 KB).

### 4.12 Settings and customization

`SettingsPage.ets` 80,349 B, `CustomizePage.ets` 62,053 B, `AdvancedCalcPage.ets` 24,804 B —
together 167 KB of settings UI, the second-largest UI cluster after Home. `SettingsHelper`
(41,634 B) is the typed façade over every preference.

### 4.13 Wizard, legal, licenses, logging

`WizardPage.ets` 57,757 B — first-launch onboarding (location, method, language, theme).
`PrivacyPolicyPage` + 7-language JSON documents. `LicensesPage` + per-source licence JSON.
`AppLogger` — sandboxed file logger with an in-app viewer.

### 4.14 Widgets — 7 files, 2,958 lines

Six form factors (`prayer`, `ramadan`, `hijri_date`, `adhkar`, `event`, `tracker`), each with
supported dimensions 2×2 / 2×4 / 4×4, `colorMode: auto`, hourly-to-48-hourly refresh, and
tap-to-open deep links. `WidgetDataBuilder` (29,277 B) computes the payloads; `WidgetHelper`
(4,618 B) pushes them; data is shared with the host app through preferences.

Android mapping: **Glance** `AppWidgetProvider`s. This is a genuine re-architecture, not a
translation — HarmonyOS form cards are ArkUI trees serialised to the launcher, whereas
Glance widgets are remote-view compositions with strict size/lifecycle constraints and no
custom canvas drawing.

---

## 5. Data platform

### 5.1 Bundle layout (`rawfile/`, 210 files, 95.1 MB)

| Group | Content | Size |
|---|---|---|
| `core/core.db.gz` | Canonical hadith platform: hadiths, narrators, links, gradings | 20.1 MB gz |
| `database/<lang>/hadith.db.gz` | 6 translation databases (ar, bn, en, id, tr, ur) | 41.4 MB gz |
| `quran/quran.db.gz` | Quran text + translation tables | 4.4 MB gz |
| `fonts/` | 13 script fonts (Amiri, Hafs, QPC, Noor Nastaleeq, Noto Nastaliq/Bengali/SC, Outfit) | 25.6 MB |
| `topics/` | 90 topical hadith compilations | ~4 MB |
| `contexts/` | 45 situational compilations | ~1.9 MB |
| `duas/*.json` | 7-language dua corpora + keyword map + categories | 340 KB |
| `i18n/*.json` | 7 runtime UI string bundles | 160 KB |
| `metadata/` | Section trees, aliases | 150 KB |
| `locations/` | Offline city table + city translations | 2.5 MB |
| `privacy/`, `licenses/` | Legal documents, attribution | 80 KB |
| `sounds/tasbih/` | 5 OGG click samples | 32 KB |
| `events/`, `lookup/`, `routing/`, `featured.json` | Event table, intent catalog, query router, featured content | 1 MB |

Two 10 MB+ font files (`NotoSansSC-Regular.ttf`, `JameelNooriNastaleeq.ttf`) dominate the
size after the databases. Neither is needed by a Latin-only user; **lazy asset delivery is a
real APK-size lever** for the Android port.

### 5.2 Database bootstrap

`BundleBootstrap.ets` implements a careful, idempotent extraction:

1. Read the bundled `VERSION` file; compare with the version persisted at last extraction.
   Extract when either the version differs **or** the existing file is < 10 KB (corruption
   heuristic).
2. Copy the `.gz` to cache, decompress with the **GZip stream** API (not the zip
   decompressor, which rejects `.gz` with `BusinessError 900002` — a documented footgun).
3. Write to `*.extracttmp`, validate the size **and** the `SQLite format 3` header.
4. Atomically rename over the live database.
5. Persist the new version only after the rename succeeds.

A failure at any step leaves the previously working database untouched and is non-fatal.
**This is mature, hard-won logic and the Android port must keep all five properties** —
atomicity in particular is what prevents a killed first-launch from bricking the app.

Per-language hadith databases stay lazy; `core.db` and `quran.db` are eager.

### 5.3 Mosque data is *not* bundled

`MosqueService` downloads `https://cdn.jsdelivr.net/gh/sharjeel-butt/SiratCompanion-HOS@master/mosques-data/<CC>.db`
per country on demand, caches it at `databases/rdb/mosques/<CC>.db`, and validates by size.
This explains two things that look contradictory in the repo:

- `mosques-data/` exists as a **published artefact folder** (44.8 MB, 35 countries), not as
  app content.
- `module.json5` declares `ohos.permission.INTERNET` even though the README says *"The app
  declares no INTERNET permission — it is fully offline."*

**The README is stale on this point**, and `backup_config.json` independently confirms the
mosque databases exist at runtime by explicitly excluding them from backup. The Android
manifest must therefore request `INTERNET`, and the app is *offline-first*, not
network-free.

---

## 6. Platform integration surface

Eighteen HarmonyOS kits are imported. Counts are import statements.

| Kit | # | Used for |
|---|---|---|
| `AbilityKit` | 54 | UIAbility lifecycle, contexts, **permissions** (`abilityAccessCtrl`), bundle info, insight intents |
| `ArkUI` | 33 | `router`, `promptAction` (toasts/dialogs), `mediaquery`, `display`, `window`, `font`, `componentSnapshot` |
| `ArkTS` | 18 | `util` (text encode/decode, `TextDecoder`), `buffer` |
| `BasicServicesKit` | 17 | `deviceInfo`, `settings` (ringer/haptics state), `zlib` (GZip), `pasteboard`, `BusinessError` |
| `ArkData` | 10 | `preferences` (key-value), `relationalStore` (SQLite) |
| `CoreFileKit` | 8 | `fileIo`, `picker` (document export), `BackupExtensionAbility` |
| `LocalizationKit` | 4 | `i18n` (system language), `resourceManager` |
| `FormKit` | 3 | `formBindingData`, `formProvider`, `FormExtensionAbility` |
| `SensorServiceKit` | 2 | `sensor` (orientation), `vibrator` |
| `AudioKit` | 2 | `audio` (SoundPool for tasbih clicks) |
| `PerformanceAnalysisKit` | 2 | `hilog` |
| `CalendarKit` | 1 | `calendarManager` — the active reminder backend |
| `NotificationKit` | 1 | `notificationManager` |
| `LocationKit` | 1 | `geoLocationManager` |
| `MediaKit` | 1 | `media` (audio playback) |
| `PDFKit` | 1 | `pdfService` — progress/statistics PDF export |
| `ImageKit` | 1 | `image` (export/pixel work) |
| `NetworkKit` | 1 | `http` — mosque DB download |
| `BackgroundTasksKit` | 1 | `reminderAgentManager` (the inactive backend) |
| `UIDesignKit` | 1 | `HdsTabs`, `hdsMaterial`, `SystemMaterialParams` — HarmonyOS 7 immersive material |

**No `@ohos.*` module imports** except a single `@ohos.app.ability.Configuration` import,
kept deliberately with the comment *"Direct import fixes fontScale error"* — a nice example
of a workaround that should not be re-created on Android.

---

## 7. Permissions and capabilities

| HarmonyOS permission | Purpose | Requested at | Android equivalent |
|---|---|---|---|
| `APPROXIMATELY_LOCATION` | Prayer times for coarse location | First GPS request | `ACCESS_COARSE_LOCATION` |
| `LOCATION` | Precise prayer times | First GPS request | `ACCESS_FINE_LOCATION` |
| `ACCELEROMETER` | Qibla compass | Compass open | *(no permission — `SensorManager`)* |
| `GYROSCOPE` | Sensor fusion | Compass open | *(no permission)* |
| `VIBRATE` | Tasbih haptics | Declared only | `VIBRATE` |
| `READ_CALENDAR` | Clean up own calendar events | First reminder enable | *(not needed — see below)* |
| `WRITE_CALENDAR` | Write prayer reminders | First reminder enable | *(not needed)* |
| `INTERNET` | Mosque DB download | Always | `INTERNET` |
| `PUBLISH_AGENT_REMINDER` | Agent reminders | **commented out**, pending AppGallery approval | `POST_NOTIFICATIONS` + `SCHEDULE_EXACT_ALARM` |

**The reminder backend is a workaround, and Android should not inherit it.** The app wanted
notifications but `PUBLISH_AGENT_REMINDER` requires AppGallery Connect capability approval
that was never granted, so the shipped backend writes prayer events into a dedicated
`Sirat Companion` system calendar and lets the Calendar app alert the user. The README is
explicit that this is a compromise, and documents three independent layers of scoping in
`CalendarReminderHelper.cancelAll()` (account scope, title prefix filter `Sirat · `,
per-event re-check) purely to keep cleanup from deleting the user's real events.

On Android the permission to post notifications is ordinary, so the port should use
`NotificationManager` + `AlarmManager.setExactAndAllowWhileIdle` and **drop the calendar
backend entirely** — removing two permissions, a class of data-loss risk, and the incentive
for that defensive triple-check.

---

## 8. UI system

### 8.1 Themes

Five presets × (light, dark). Palettes live in `core/Theme.ets` (16,354 B) as explicit colour
sets; `Theme.dColors`/`Theme.lColors` expose radius (`8/16/24`) and padding (`8/16/24`)
scales. `PageTheme.compute(mode)` and `PageTheme.isDarkFor(mode)` are the only sanctioned
resolution path — the README states the rule directly: *"Resolve dark-mode state via
`PageTheme.isDarkFor(themeMode)`, not `PageTheme.isSystemDark()`."*

Live propagation: every page observes `STORAGE_KEY_THEME_MODE` and `STORAGE_KEY_APP_THEME`
via `@StorageLink` and recomputes colours on change. No activity restart.

### 8.2 Typography

`core/TypographyHelper.ets` (12,887 B) maps script/context → font family, size, line height
and letter spacing, covering Arabic (Amiri, Hafs, QPC), Urdu (Noto Nastaliq, Jameel Noori),
Bengali (Noto Sans Bengali), Chinese (Noto Sans SC) and Latin (Outfit). Fonts ship in
`rawfile/fonts/`. Text scale is honoured from system font scale.

### 8.3 Localization

Two distinct tables coexist, and confusing them is the easiest way to build a
silently half-translated app. Verified by inspecting both sources and the code that
reads each:

| Source | Shape | Keys | Who reads it |
|---|---|---|---|
| `resources/{base,ar,bn,id,tr,ur,zh}/element/string.json` | `{"string":[{name,value}]}` | **835** per language, key-identical across all 7 | **The UI.** `L.get()` resolves through `resourceManager` (`getOverrideResourceManager`), i.e. the platform resource tables |
| `resources/base/element/strarray.json` (+ per-locale) | `{"strarray":[{name,value:[…]}]}` | 4 arrays: `hijri_months`, `days_of_week`, `days_of_week_short`, `weekend_days` | `L.getArray()` |
| `rawfile/i18n/<lang>.json` | bare `[{name,value}]` | **307** per language | **Content labels only** — the sole reader is `HadithSearchService.translate()` |

The 307 JSON keys are `topic_*` (136), `context_*` (134), `category_*` (27) and
`collection_*` (10). Only **7 keys overlap** with `string.json` (the `collection_*`
labels), and 828 of the 835 UI keys exist *only* in the resource tables. Treating the
JSON bundle as the UI string table — an easy mistake, and one the first draft of this
analysis made — yields an app that renders raw keys like `tab_home` everywhere.

Consequences for the port, all now implemented:

- UI strings are generated into Android resource tables (`res/values*/strings_hos.xml`,
  `arrays_hos.xml`) and resolved through a per-language `Resources` obtained with
  `createConfigurationContext` — the exact analogue of `getOverrideResourceManager`, and
  the reason the language can change without recreating the Activity.
- The locale qualifier mapping is not mechanical: `id` → `values-in` (Android's legacy
  Indonesian code) and `zh` → `values-zh-rCN`.
- Because those lookups are invisible to the resource shrinker, the release build needs an
  explicit keep list (`res/raw/keep.xml`); without it every dynamically resolved string is
  removed and the UI degrades to keys.

Seven languages: `ar`, `bn`, `en`, `id`, `tr`, `ur`, `zh`. RTL for `ar` and `ur`.
The README's claim of "three languages" is stale.

**Independent content languages** are a headline feature and an architectural constraint:
Quran translation, Hadith translation and Dua translation each have their own preference,
entirely orthogonal to the UI language. Four language axes must be threaded through the data
layer, not just the UI.

### 8.4 Components

Only nine shared components, and 206 `@Builder` fragments instead. The app's UI composition
style is *local builders over shared widgets* — which is good news for Compose (private
`@Composable` functions map directly) and bad news for anyone hoping to port a small
component library.

Primitive usage across 47 UI files: `Text` 884, `Row` 506, `Column` 502, `Image` 284,
`ForEach` 79, `Stack` 54, `Button` 54, `Divider` 48, `Scroll` 42, `Blank` 31,
`LoadingProgress` 21, `TextInput` 19, `Circle` 18, `Toggle` 10, `ListItem` 10,
`Flex` 9, `List` 7, `Search` 6, `TabContent` 5, `Refresh` 5, `Grid` 3, `Canvas` 2,
`Tabs` 2, `Navigation` 2, `Path`/`Line` 2, `Badge` 2, `Select`/`Menu`/`Sheet` 1 each.

Notably **light on lists**: the app is mostly `Scroll` + `Column` + `ForEach`, which suggests
screens were built assuming document-style scrolling. On Android this should be revisited
with `LazyColumn` where the item count is unbounded (Hadith browse, Quran, search results),
because a `Column` inside `verticalScroll` over thousands of rows will jank.

---

## 9. Engineering conventions worth carrying over

These are load-bearing, not stylistic:

1. **ArkTS strict mode: no `any`, no untyped object literals.** The Kotlin port should keep
   explicit types; `Any` in a Kotlin port of this codebase is a smell.
2. **Pages hold no business logic** — they delegate to helpers, which delegate to core.
3. **Dark mode only via `PageTheme.isDarkFor(themeMode)`.**
4. **Parameterless `@Builder`s** for anything that reads state, to guarantee reactivity.
5. **"Bump a version counter"** to propagate settings changes across simultaneously-mounted
   tabs (see §3.2).
6. **Widget deep links are whitelisted** (`EntryAbility.WIDGET_TARGET_PAGES`).
7. **Database extraction is atomic, versioned and non-fatal** (see §5.2).
8. **The diagnostic log is excluded from backup.**

---

## 10. What makes this application hard to port

Ranked by risk × effort.

### R1 — Three UI files are 40% of all UI code

`HomePage.ets` (156,838 B), `SettingsPage.ets` (80,349 B), `RamadanDetailsPage.ets` (67,458 B),
`CustomizePage.ets` (62,053 B), `Prayer.ets` (62,200 B), `HijriCalendarPage.ets` (60,824 B),
`WizardPage.ets` (57,757 B). Together ≈ 547 KB of ArkUI. There is no shortcut: these are
hand-built declarative trees and every one must be re-composed by hand.

### R2 — The Premium tasbih renderer is imperative canvas code

`TasbihCanvasRenderer.ets` drives `CanvasRenderingContext2D` with frame-by-frame animation.
Compose has no drop-in analogue for that context; this is a rewrite around `DrawScope`,
`Animatable` and `withFrameNanos`.

### R3 — Widgets are a different platform model

HarmonyOS form cards serialise an ArkUI tree to the launcher and can be refreshed by a
background `FormExtensionAbility`. Glance widgets are `RemoteViews` compositions with a
restricted component set, no custom canvas, and different lifecycle. Six widget types must be
re-designed, not translated.

### R4 — The immersive-material tab bar has no Android equivalent

`HdsTabs` + `hdsMaterial` + `barFloatingStyle` + `SystemMaterialParams` is a HarmonyOS-7-only
material system, gated at API 23 with a blurred fallback below it. Android's closest honest
analogue is a `NavigationBar` over a blurred scrim (`Modifier.blur` / `RenderEffect`, API 31+),
with a solid fallback. Accept a visual difference here; do not fake it badly.

### R5 — Timezone correctness is easy to break silently

See §4.1. The location's timezone (resolved through city table → country box → longitude,
then DST rules) must not degrade to the device timezone. This needs explicit tests, not
manual checking.

### R6 — 182 `@StorageLink` bindings must keep their semantics

Cross-tab live propagation is a user-visible feature (change the theme on Customize, watch
Home update). Under Compose, over-broad state reads cause whole-tree recomposition; under-broad
reads cause stale UI. The version-counter pattern must be mapped deliberately (§3.2).

### R7 — 95 MB of assets and a first-run extraction

APK size, install-time experience, and the atomic extraction path all need attention. On
Android, `assets/` is the closest analogue of `rawfile/` but read via `AssetManager`. A
killed first launch must not brick the app (see §5.2).

### R8 — Backup/restore semantics

`EntryBackupAbility` implements an explicit allow/deny list. Android's
`android:fullBackupContent` / `dataExtractionRules` must reproduce it, including excluding
the diagnostic log and the re-creatable databases.

---

## 11. Parity checklist

A port is complete when every row below is verified on a device.

**Core faith features**
- [ ] Five prayers for today, with correct times for the selected method
- [ ] All 24 methods, both Asr rules, all high-latitude rules
- [ ] Extra timings: Imsak, Sunrise, Sunset, First Third, Midnight, Last Third
- [ ] Per-prayer offsets, clamped ±60
- [ ] Current/Next header, including pre-Fajr "previous Isha" fallback
- [ ] Jummah rename on Fridays, in header *and* timeline
- [ ] Sun path with continuous ticker and midnight slide
- [ ] Location-aware timezone (not device timezone)
- [ ] Prayer progress: mark prayed, streaks, weekly/monthly/yearly views, heatmaps

**Content**
- [ ] Quran reader, translations, recitations, independent translation language
- [ ] Hadith browse, details, search, sanad timeline, grade badges, independent language
- [ ] Duas library, 7 languages, keyword search, categories
- [ ] Topics and contexts corpora reachable
- [ ] Mosque finder: download, cache, nearest lookup, custom mosques

**Tracking**
- [ ] Tasbih: count, undo, bindings, per-prayer counts, 90-day history, lifetime totals
- [ ] Tasbih sounds and haptics, five styles
- [ ] Ramadan: fasting, qada, taraweeh, duas, Ashras, Laylat al-Qadr
- [ ] Hijri calendar: both engines, ±3 offset, events, custom events

**System integration**
- [ ] Prayer reminders fire (exact alarms, Doze-safe)
- [ ] Reminders survive reboot, timezone change, clock change
- [ ] Home-screen widgets: all six types
- [ ] Notification tap and widget tap deep-link to the right screen
- [ ] Backup excludes the diagnostic log and re-creatable databases
- [ ] RTL layout for Arabic and Urdu
- [ ] 7 UI languages switchable in-app without restart
- [ ] 5 themes × light/dark, live propagation
- [ ] Phone / tablet / foldable / desktop layouts
- [ ] First-launch wizard
- [ ] Privacy policy, licences, PDF export, diagnostic log viewer
