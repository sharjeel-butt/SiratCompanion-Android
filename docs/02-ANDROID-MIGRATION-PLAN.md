# Android Migration Plan — Sirat Companion

Companion documents:
- [`01-APP-ANALYSIS.md`](01-APP-ANALYSIS.md) — what the HarmonyOS app is
- [`03-PLATFORM-API-MAPPING.md`](03-PLATFORM-API-MAPPING.md) — every platform API, mapped

---

## 1. Strategy

**Rewrite in Kotlin + Jetpack Compose, module by module, against a frozen feature reference.**

The HarmonyOS app has no third-party runtime dependencies, so there is nothing to
"re-platform" — the work is a faithful reimplementation of ~48,500 lines of ArkTS logic and
ArkUI tree. Two properties make a rewrite tractable rather than reckless:

1. **The content platform is byte-identical.** 95 MB of gzipped SQLite and JSON moves over
   unchanged. No content work, no licensing work, no schema work.
2. **The layering is already clean.** 78 logic-only files (19,851 lines) sit under a UI layer
   that only calls into them. The logic ports close to translation; the UI is a redesign.

### Why not an alternative route

| Option | Verdict |
|---|---|
| Flutter / React Native rewrite | Rejected. Throws away the existing ArkTS logic *and* the platform fit, for a third UI paradigm. The content platform would survive, nothing else would. |
| Kotlin Multiplatform (shared logic + Compose UI) | Viable but premature: there is no second client to share with. Adds build complexity for one target. |
| WebView / hybrid shell around the content | Rejected. The app's value is native offline performance, sensors (compass), widgets and exact alarms. A WebView cannot do the compass, and the widget story collapses. |
| Automated ArkTS → Kotlin transpiler | Rejected as a primary route. ArkUI's declarative tree, state decorators and `@Builder` semantics have no mechanical mapping to Compose; a transpiler produces code that compiles but recomposes wrongly. Useful only as a first-draft skeleton for large static screens. |
| Port ArkTS to a JS engine on Android | Rejected. Ships a JS runtime and a custom renderer to avoid writing Kotlin — worst of every world. |

### Why Compose specifically

| ArkUI concept | Compose concept | Fit |
|---|---|---|
| `@Component` struct | `@Composable fun` | Direct |
| `@Builder` (206 uses) | private `@Composable fun` | Direct |
| `@State` (345) | `mutableStateOf` | Direct |
| `@Prop` (73) | parameter | Direct |
| `ForEach` (79) | `items` / loop | Direct |
| declarative tree, no XML | declarative tree, no XML | Direct |
| `@StorageLink` (182) | shared observable state | **Needs design** |

The one real mismatch is the global state bus; everything else is a rename plus idiom
translation. That is the best fit any Android UI toolkit offers for this codebase.

---

## 2. Target stack

| Concern | Choice | Rationale |
|---|---|---|
| Language | Kotlin 2.2.x, JVM 17 | |
| UI | Jetpack Compose + Material 3 | Closest match to ArkUI; see above |
| Build | Gradle KTS + AGP 9.x (built-in Kotlin) | Matches the local toolchain; no separate Kotlin plugin needed on AGP 9 |
| minSdk | 24 | Covers ~98% of active devices; Compose works from 21 but desugaring cost rises |
| target/compileSdk | 36 | Current platform |
| Persistence (settings) | `SharedPreferences` behind a façade | Faithful to `@ohos.data.preferences` semantics; no codegen |
| Persistence (content) | Pre-built SQLite via `SQLiteDatabase` | **Not Room.** The schemas are owned by the content pipeline, not by Kotlin |
| DI | none (Kotlin `object` singletons + constructor params) | The ArkTS code is already structured this way; a DI framework would add build cost for no gain |
| Async | Kotlin coroutines + `Dispatchers.IO` | |
| Navigation | Navigation-Compose (single Activity) | Mirrors the `router` + `MainTabs` model |
| Widgets | Glance | Only credible modern AppWidget stack |
| Reminders | `AlarmManager` exact + `NotificationManager` | Replaces the Calendar-Kit workaround entirely |
| Location | `LocationManager` (framework) | No Play Services dependency; keeps the APK FOSS-friendly |
| Fonts | `assets/fonts/*.ttf` + memoised `Typeface` | Same files as the HarmonyOS build |
| Strings | Runtime JSON from `assets/i18n/` | Preserves in-app language switching without Activity restart |
| Images | `VectorDrawable` (converted from the 75 SVGs) | |

**Dependency budget: deliberately near-zero.** The HarmonyOS app shipped with no third-party
libraries at all. The Android port should stay close to that — every added dependency is an
APK-size, licence and supply-chain decision that the original author already declined to make.

---

## 3. Package layout

The Android tree mirrors the ArkTS tree one-to-one, which makes diffing the two codebases
possible and makes "where does this go?" a non-question.

```
com.siratcompanion.android
├── SiratApplication.kt              ← EntryAbility (process half)
├── MainActivity.kt                  ← EntryAbility (UI half)
├── bootstrap/        BundleBootstrap            ← bootstrap/BundleBootstrap.ets
├── core/             AppLogger, AssetReader, Breakpoints, ClockFormat,
│                     RawPaths, StorageKeys, AppState ← core/**
├── data/prefs/       PreferencesHelper          ← core/PreferencesHelper.ets
├── i18n/             L, AppLanguage, LocalStrings ← i18n/LocalizationHelper.ets
├── prayer/           PrayerTimeCalculator, PrayerManager, PrayerOffsetsHelper,
│                     HomeController, PrayerReminderService ← prayer/**
│   └── reminder/     ReminderScheduler, receivers
├── hijricalendar/    engines, helper, events, custom events ← hijricalendar/**
├── tasbih/           TasbihManager, TasbihStorage, SoundHelper, renderer ← tasbih/**
├── quran/            QuranService, models        ← quran/**
├── hadith/           DbHelper, CoreDbHelper, SearchService ← hadith/**
├── duas/             DuaService                  ← duas/**
├── mosques/          MosqueService, MosqueDbHelper ← mosques/**
├── ramadan/          RamadanHelper, RamadanStorage ← ramadan/**
├── progress/         ProgressHelper              ← progress/**
├── location/         TimezoneResolver, OfflineCityLookup, WMM, CountryTimezoneTable ← location/**
├── qibla/            QiblaCalculator, QiblaSensorHelper ← qibla/**
├── settings/         SettingsHelper              ← settings/**
├── legal/            PrivacyPolicyProvider       ← legal/**
├── backup/           BackupService               ← backup/UserBackupService.ets
├── widget/           Glance providers            ← widgets/**
└── ui/
    ├── theme/        Theme, PageTheme, TypographyHelper ← core/Theme.ets, PageTheme.ets
    ├── components/   shared composables          ← components/**
    └── screens/      one package per page        ← pages/**
```

---

## 4. Phased plan

Effort is in developer-days for one experienced Android dev who knows Compose, at the
fidelity this app demands. Ranges are honest, not optimistic.

### Phase 0 — Foundations (5–8 days)

- Gradle project, version catalog, signing, CI.
- `SiratApplication` / `MainActivity` / single-Activity edge-to-edge shell.
- `PreferencesHelper`, `AppLogger`, `AssetReader`, `RawPaths`, `StorageKeys`.
- `BundleBootstrap` port with atomicity preserved, plus a unit test that kills extraction
  mid-write and asserts the previous database still opens.
- Asset migration script (`rawfile/` → `assets/`), string-resource generation, SVG → vector
  conversion.
- Theme system (5 presets × light/dark), typography, `L` localization, RTL.
- `AppState` — the `@StorageLink` replacement, including the eleven version counters.

**Exit criteria:** app launches, reads its assets, switches theme and language live, and has
no feature code yet.

### Phase 1 — Calculation core (10–15 days)

The highest-risk, highest-value phase. No UI.

- `PrayerTimeCalculator` — all 24 methods, both Asr rules, high-latitude rules, polar
  resolution, rounding, midnight methods, Shafaq, custom angles, Diyanet temkin, Jafari.
- `TimezoneResolver` + `OfflineCityLookup` + `CountryTimezoneTable` — location timezone, DST.
- `WmmCalculator` — magnetic declination.
- `QiblaCalculator` — bearing and distance.
- `UmmAlQuraEngine`, `TabularHijriEngine`, `HijriCalendarHelper`, `IslamicEventService`.
- `PrayerOffsetsHelper`, `PrayerManager` (state + per-day persistence).

**Testing gate:** golden-value tests. Build a test table from the HarmonyOS app's own output
(capture a year of times for ~12 cities across ~6 methods and all high-latitude rules on a
HarmonyOS device or emulator), then assert the Kotlin engine matches to the minute. Do this
*before* any prayer UI exists — a UI bug is visible, a one-minute prayer drift is not.

**Exit criteria:** engine parity against golden values; DST transitions verified for
US/EU/AU/NZ/Egypt; polar cities do not crash or return nulls.

### Phase 2 — Data platform (8–12 days)

- `QuranService` over `quran.db`; translation and recitation selection.
- `HadithCoreDbHelper` (core.db) + `HadithDbHelper` (lazy per-language) + `HadithSearchService`
  + section metadata + aliases.
- `DuaService` + keyword map + categories.
- `MosqueService` (CDN download, cache, validation, legacy-path cleanup) + `MosqueDbHelper`.
- `RamadanStorage`, `TasbihStorage`, `ProgressHelper`.
- `PrivacyPolicyProvider`, licence documents.
- Backup/restore (`dataExtractionRules`) equivalent to `EntryBackupAbility`.

**Testing gate:** each database opens read-only, query counts match the HarmonyOS build,
search returns the same result sets for a fixture query list, and a language switch swaps the
translation database without leaking file handles.

### Phase 3 — Primary UI (25–35 days)

In dependency order, smallest-first so the shell stabilises early:

1. `MainTabs` shell — bottom bar, five destinations, back-stack behaviour, deep-link entry.
2. **Prayers** tab (`Prayer.ets`, 62 KB) — timeline, header, day navigator.
3. **Sun path** (`PrayerSunPath.ets`, 22 KB) — 24-hour arc, ticker, midnight slide.
4. **Home** dashboard (`HomePage.ets`, 157 KB) — *the single largest item in the project.*
   Budget 8–12 days on its own.
5. **Hijri calendar** (`HijriCalendarPage.ets`, 61 KB) — month grid, engines, events.
6. **Qibla** (`QiblaPage.ets`, 23 KB) + calibration overlay + sensor plumbing.
7. **Tasbih** (`TasbihPage.ets`, 75 KB) + Premium canvas renderer (rework, not translation).

**Exit criteria:** the five primary tabs are live on real data, themeable, localised, RTL-safe.

### Phase 4 — Secondary UI (25–35 days)

- Settings (80 KB), Customize (62 KB), Advanced calculation (25 KB) — *167 KB of settings UI*,
  the second-largest cluster.
- Wizard (58 KB) — first-launch onboarding; blocks nothing else, ship it whenever.
- Ramadan details (67 KB).
- Prayer progress (31 KB) + Tasbih progress (15 KB).
- Quran (reader, surah details, recitations).
- Hadith (home, browse, details, sanad timeline, grade badges).
- Duas (14 KB), mosque finder (35 KB).
- Licences, privacy, log viewer, advanced calculator.

### Phase 5 — System integration (10–15 days)

- Reminders: exact alarms, notification channel, Doze behaviour, skip-if-prayed,
  re-arm on boot / timezone change / clock change. **Drop the Calendar backend entirely.**
- Home-screen widgets: six types on Glance. Budget 1.5–2 days each; this is a redesign.
- Deep links from notifications and widgets, with the whitelist guard.
- PDF export (`PdfDocument` + `StaticLayout`; verify Arabic/Urdu shaping).
- Haptics and sound respecting silent mode + the haptics setting.
- Backup/restore round-trip on a real device.

### Phase 6 — Hardening (10–15 days)

- Font-scale and display-size sweep; small-screen (320 dp) layout audit.
- RTL audit for `ar` / `ur` across every screen.
- Tablet / foldable / desktop layouts; `WindowSizeClass` breakpoints.
- Performance: cold start on 95 MB assets, list scrolling, first-run extraction time.
- APK size work: lazy asset delivery for the two 10 MB fonts and the four non-English hadith
  databases (Play Asset Delivery or install-time splits) — potentially −40 MB.
- Accessibility: content descriptions on all 75 icons, touch targets, TalkBack pass.
- Locale sweep across all 7 languages, including the four independent content languages.

**Total: roughly 95–140 developer-days** for full 1:1 parity — 5–7 months solo, 2.5–3.5 months
for two developers. The original represents a comparable effort; this is a rewrite of an app,
not a reskin.

### A smaller first milestone

If a shippable v1 in weeks rather than months matters more than full parity, cut in this
order and still ship something genuinely useful:

**MVP = Phase 0 + 1 + parts of 2 and 3**: prayer times, both Asr rules, all methods, location
timezone, Qibla, Hijri calendar, prayer tracking, plus the Home and Prayers tabs with theming,
7 languages and reminders. No Quran, no Hadith, no widgets, no tasbih. That is ~35–45 days and
delivers the daily-use core. Everything else is additive.

---

## 5. Risk register

| # | Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|---|
| 1 | Prayer-time drift from a subtly different astronomy port | Medium | **Severe** — it is a religious obligation | Golden-value test table captured from the HarmonyOS app; minute-level assertions; include polar and high-latitude cities |
| 2 | Silent timezone regression to device-local time | Medium | **Severe** — wrong times when travelling | Explicit tests across DST boundaries and for users whose device TZ ≠ location TZ |
| 3 | `@StorageLink` → Compose state mapping produces stale or storming UI | High | High | Build `AppState` in Phase 0 with the version-counter contract; test cross-tab propagation deliberately |
| 4 | Home / Settings / Customize screens balloon | High | High | Timebox each; port structure first with real data, refine visuals after parity is proven |
| 5 | Tasbih Premium renderer looks wrong | Medium | Medium | Prototype the bead renderer in Phase 3 before committing to the animation model |
| 6 | Widgets take far longer than expected | Medium | Medium | Treat as a Phase 5 redesign; ship without widgets if necessary and add later |
| 7 | PDF export with Arabic/Urdu shaping is poor | High | Medium | Evaluate `PdfDocument` + `StaticLayout` in a spike; fall back to HTML→PDF or share-image |
| 8 | First-run extraction fails on low-storage devices | Low | High | Keep the temp-file + validate + rename pattern; surface a clear retry UI |
| 9 | APK size (~100 MB) discourages installs | High | Medium | Play Asset Delivery / install-time splits for large fonts and non-English databases |
| 10 | 7-language content drifts from the HarmonyOS source over time | Medium | Medium | Keep the asset tree as a verbatim copy from the upstream repo; regenerate, never hand-edit |
| 11 | Prayer reminder reliability under aggressive OEM battery managers | High | High | Exact alarms + `BOOT_COMPLETED` re-arm + an in-app "reminders may be delayed" disclosure with per-OEM guidance |
| 12 | Someone "improves" the prayer calculation while porting | Medium | **Severe** | Rule: port first, bit-for-bit, with tests. Optimise only against a green parity suite. |

---

## 6. Testing strategy

| Layer | Approach |
|---|---|
| Prayer engine | Golden-value table (city × method × date), minute-level tolerance; property tests for monotonicity (Fajr < Sunrise < Dhuhr < Asr < Maghrib < Isha) |
| Timezone | Table of (lat, lon, date) → expected offset, including DST edges for US/EU/AU/NZ/Egypt and the equator/polar cases |
| Hijri conversion | Round-trip Gregorian↔Hijri over 200 years for both engines; known-date fixtures (Ramadan/Eid) |
| WMM / Qibla | Known declination values at reference coordinates; bearing to Makkah from a fixture city list |
| Databases | Schema assertions, row-count parity against the HarmonyOS build, read-only invariants |
| Bootstrap | Kill-mid-extraction test: previous DB must still open, version must not advance |
| UI | Compose screenshot tests for the primary screens in light/dark × LTR/RTL × 2 locales |
| Reminders | Robolectric alarm-scheduling assertions + a real-device Doze test |
| Backup | Device-transfer round trip with a documented allow/deny list |

---

## 7. Data continuity

A HarmonyOS user cannot install an Android APK and keep their data automatically, but the
port should make the transfer possible:

- **Preference keys already match.** `StorageKeys.kt` mirrors the ArkTS key strings exactly,
  so an exported settings map drops straight in.
- **Backup import.** `UserBackupService.ets` already produces a full backup. Add an importer
  that accepts that file and rewrites it into `sirat_settings` plus the tasbih/ramadan stores.
- **Do not invent new keys.** Renaming a preference is a silent data-loss bug.

---

## 8. Definition of done

1. Every row of the parity checklist in `01-APP-ANALYSIS.md` §11 verified on a device.
2. Golden-value parity suite green for the prayer engine and both Hijri engines.
3. All 7 UI languages and all 4 independent content-language axes switch without restart.
4. RTL correct for Arabic and Urdu, including the sun path and the tasbih canvas.
5. Reminders fire reliably across reboot, timezone change and Doze.
6. All six widgets render and deep-link correctly.
7. `assembleRelease` passes R8 with no missing-class warnings; crash-free on a 24-hour soak.
8. APK/AAB size documented, with a plan for the 95 MB content payload.
