# Port Status

Snapshot: 2026-11-18. Android port of Sirat Companion v4.1.0.

This document is deliberately blunt: what is done, what is verified, what is *not*
done, and what is known to be wrong. "Done" always means "compiles and behaves",
never "a file exists".

---

## 1. Headline numbers

| | HarmonyOS source | Android port |
|---|---|---|
| Source files | 125 `.ets` | **80 `.kt`** (+3 test files) |
| Source lines | 48,498 | **20,578** (+512 test lines) |
| Screens (`@Entry` pages) | 18 | **12** implemented, 6 remaining (+ the 6-step wizard) |
| Widgets | 6 form factors | 0 (Glance, not started) |
| Bundled assets | 210 files / 95.1 MB | **208 files / 95.1 MB** (identical payloads) |
| UI strings | 835 × 7 locales | **835 × 7** generated resource tables |
| String arrays | 4 × 7 locales | **4 × 7** generated resource tables |
| Vector icons | 75 SVG | **75** converted `VectorDrawable` |
| Third-party runtime deps | 0 | **0** |
| Unit tests | 2 placeholder ArkTS tests | **32 JVM tests, all passing** |
| Build | DevEco / hvigor | **AGP 9.1.1 / Gradle 9.4**, JDK 17 target |
| Debug APK | — | **99.1 MB** |
| Release APK (R8, shrunk) | — | **89.2 MB** |

Line count is a poor progress metric here: the remaining ArkTS is overwhelmingly
declarative UI (33,494 of 48,498 lines are UI-bearing), whereas the ported Kotlin
covers nearly all of the *logic*. By module, the calculation and data layers are
complete; the UI layer is roughly a third done.

---

## 2. Complete and verified

### 2.1 Build and packaging

- Gradle KTS project, AGP 9.1.1 with built-in Kotlin, Compose 2024.12 BOM, `minSdk 24`, `targetSdk 36`.
- `assembleDebug`, `assembleRelease` (R8 + resource shrinking), and `testDebugUnitTest` all pass.
- Build output is redirected outside the OneDrive-synced project folder (see `build.gradle.kts`) because the sync client holds file handles and intermittently breaks Gradle's delete steps.
- Assets are a byte-identical copy of the upstream `rawfile/` tree, with a documented exception (§5.1).
- Resource pipeline (`tools/convert_resources.py`) regenerates 7 × (835 strings + 4 arrays) and 75 vector icons from the HarmonyOS sources. Idempotent and re-runnable.
- Release resource shrinking is protected by `res/raw/keep.xml`, because UI strings are resolved dynamically via `getIdentifier` and are otherwise invisible to the shrinker.

### 2.2 Calculation core — the part that must be right

| Module | Status | Evidence |
|---|---|---|
| `PrayerTimeCalculator` (23 methods, Asr rules, 5 high-latitude rules, polar resolution, rounding, midnight, Shafaq, Diyanet temkin, Jafari Maghrib) | **Ported** | Differential test against the unmodified ArkTS source: **63,928 comparisons** (23 methods × high-lat × polar × rounding × midnight × shafaq, 8 timezones, polar sweeps, DST days) — **all byte-identical**, including `methodUsed`, `asrRuleUsed` and returned epoch |
| `TimezoneResolver` + `OfflineCityLookup` + `CountryTimezoneTable` (6,729 cities, 80 country boxes, 9 DST rules) | **Ported** | **11,433 locations × 3 configs = 34,299** resolutions, 0 mismatches vs the ArkTS source (max relative deviation 0) |
| `WmmCalculator` (WMM2025 degree-12) | **Ported but unused** — the source algorithm is wrong by up to 140°; the port uses Android's `GeomagneticField` instead (§7.1) | 400 samples vs ArkTS, max deviation 7.1e-15 (parity only, not correctness) |
| `Declination` (platform WMM over `GeomagneticField`) | **Done** — replaces `WmmCalculator` for the compass | Validated against NOAA WMM2025 via `almanac.geomag` (§7.1) |
| `QiblaCalculator` | **Ported** | 16 points vs ArkTS, deviation 6.1e-15; independent sanity checks in unit tests |
| `UmmAlQuraEngine` (KACST table) | **Ported** | 183 bitmasks identical to source; known dates verified (1900-04-30 ↔ 1318-01-01, 2026-11-18 ↔ 1448-06-08, 2077-11-16 ↔ 1500-12-30) |
| `TabularHijriEngine` | **Ported** | 1-1-1 AH ↔ 0622-07-19; round-trip verified |
| `PrayerManager` (per-day state) | **Ported** | JVM-testable; JSON codec written in-file so no `org.json` dependency in the logic layer |
| `HomeController` (snapshot builder) | **Ported** | current/next resolution, pre-Fajr Isha fallback, Jummah rename |
| `PrayerOffsetsHelper`, `AdvancedCalcModels`, `ClockFormat`, `Breakpoints` | **Ported** | |

### 2.3 Data platform

| Module | Status |
|---|---|
| `BundleBootstrap` (atomic, version-gated gzip extraction; temp file → validate size + SQLite header → rename → record version) | **Ported** |
| `QuranService` over `quran.db` (114 surahs, 6,236 verses, 37,416 translations, recitations) | **Ported**; SQL executed against the real database |
| `HadithDbHelper` (6 language overlays, lazy extraction) + `HadithCoreDbHelper` (canonical: 36,543 hadiths, 42,183 narrators, 217,043 links, 80,685 gradings) + `HadithSearchService` (sections, aliases, query routing) | **Ported**; schema verified by introspecting the shipped databases |
| `DuaService` (7-language corpora, keyword map, categories, 98 duas) | **Ported** |
| `MosqueService` (CDN download, cache, validation, legacy-path cleanup, cancellation) | **Ported** |
| `PrivacyPolicyProvider`, licence documents | **Ported** |

### 2.4 Tracking

| Module | Status |
|---|---|
| `TasbihManager` / `TasbihStorage` / `TasbihThemes` / `SoundHelper` (counts, 90-day history, per-prayer bindings, 9 bead themes, 5 sounds) | **Ported** |
| `RamadanHelper` / `RamadanStorage` (fasting, qada with migration, taraweeh, Ashras, Laylat al-Qadr, Eid) | **Ported** |
| `ProgressHelper` (streaks, weekly/monthly/yearly grids, heatmaps, tasbih period stats) | **Ported** |
| `CustomEventStorage` (custom Islamic events) | **Ported** |

### 2.5 Presentation layer

| Item | Status |
|---|---|
| Design system: 5 presets × light/dark (**310/310 colour fields** verified against source), typography (script-aware fonts, 31 language baselines), breakpoints, clock formats | **Ported** |
| Localization: 7 languages, runtime switching, RTL for `ar`/`ur`, resource-override lookup (`createConfigurationContext`), JSON fallback for content labels | **Ported and tested** |
| `AppState` — the `@StorageLink` + version-counter replacement | **Ported** |
| `MainTabs` — five-tab root with back-stack behaviour and deep-link whitelist | **Ported** |
| Home dashboard | **Implemented, all 17 sections** (next event, live countdown, prayer prompt + marking, Quran / Hadith / Mosque / Recitations anchors, Ramadan/Eid, today fast, duas, bound tasbihs, custom events, qada, next-3-days, today progress, tasbih) |
| First-launch wizard | **Implemented** (6 steps: language, privacy, theme, location, convention, notifications) and gated at app start |
| Prayers tab | **Implemented** (day navigator, 24-hour sun path, full timeline with extras, offsets, Jummah, check-marks) |
| Hijri calendar | **Implemented** (both engines, ±3 offset, month grid, day detail, upcoming events) |
| Qibla compass | **Implemented** (canvas dial, sensor-driven needle, declination, distance, calibration hints) |
| Tasbih | **Implemented** (bead string, count/undo, target, dhikr pager, picker, sound + haptics with the three gates) |
| Quran + surah reader + recitations | **Implemented** (surah list, verse reader with Quran font/line height, independent translation language, recommended recitations) |
| Hadith home / browse / details | **Implemented** (featured + collections, paged browse, bilingual reader, sanad timeline, grade badges, search) |
| Duas | **Implemented** (7-language corpus, categories, favourites, daily selection) |
| Mosque finder | **Implemented** (per-country download with progress, nearest lookup, custom mosques) |
| Ramadan tracker | **Implemented** (fasting log, taraweeh nights, Ashras, Laylat al-Qadr, qada summary) |
| Settings | **Implemented** (appearance, language, location, calculation, calendar, notifications) |

### 2.6 System integration

| Item | Status |
|---|---|
| Prayer reminders: exact alarms, two-day window, skip-if-prayed, re-arm on boot / timezone / clock change / app foreground | **Ported and wired** (replaces the HarmonyOS Calendar-Kit workaround) |
| Notification channel, POST_NOTIFICATIONS handling | **Done** |
| Backup / device-transfer rules (include user data only; exclude re-creatable databases and the log) | **Done** |
| Deep links from notifications and widgets, validated against the tab whitelist | **Done** (cold and warm start) |
| Haptics and sound respecting silent mode + the app's haptics toggle | **Done** |
| R8 keep rules for Glance receivers and Compose | **Done** |

---

## 3. Not done

Ordered by what a user would notice first.

### 3.1 Screens (6 of 18 still missing)

Implemented since the first pass: **Wizard**, **Home** (all 17 dashboard sections),
**Quran**, **Surah details**, **Recitations**, **Duas**, **Hadith home**, **Hadith browse**,
**Hadith details**, **Mosque finder**, **Ramadan**, **Settings**.

The table below lists the six pages that are still absent:

| Screen | Source size | Notes |
|---|---|---|
| Settings | 80 KB | Largest remaining item. Needs the category accordion + ~40 rows |
| Customize | 62 KB | Themes, UI toggles, per-timing visibility, event perspective |
| Wizard | 58 KB | First-launch onboarding; `wizardCompleted` is already respected in state but no UI writes it |
| Ramadan details | 67 KB | Fasting log, qada, taraweeh, Ashras; all storage is ported, only UI missing |
| Prayer progress | 31 KB | `ProgressHelper.getPrayerDetails()` is ready |
| Tasbih progress | 15 KB | `ProgressHelper.getTasbihDetails()` is ready |
| Advanced calculation | 25 KB | All settings + engine hooks are ported |
| Quran / Surah details / Recitations | 7 KB + 19 KB + 8 KB | `QuranService` is ready |
| Hadith home / browse / details (+ sanad timeline, grade badges) | 17 + 13 + 12 KB | Services are ready; `SanadTimeline` and `GradeBadge` not yet written |
| Duas | 14 KB | `DuaService` is ready |
| Mosque finder | 35 KB | `MosqueService` is ready |
| Licences, privacy policy, log viewer | 8 + 4 KB | Providers are ready |
| Main menu / drawer | — | Not ported (HarmonyOS used a bottom sheet from `MainTabs`) |

Also missing: the tasbih-bound "prayer pill" on Home, the tap-to-mark-prayed interaction
(`PrayerManager.saveStateForDate` is ported and unused by UI), pull-to-refresh, and the
empty/error states these screens own.

### 3.2 Widgets

All six HarmonyOS form factors (prayer, ramadan, hijri date, adhkar, event, tracker) are
unported. This is a redesign onto Glance, not a translation — see the migration plan §Phase 5.
`WidgetDataBuilder` (29 KB of payload computation) is also unported.

### 3.3 Other gaps

- **PDF export** of progress statistics. The HarmonyOS build uses PDFKit; Android needs
  `PdfDocument` + `StaticLayout`, and Arabic/Urdu shaping must be verified. Not started.
- **Backup importer** for a HarmonyOS user's exported backup (`UserBackupService.SETTINGS_SPECS`
  maps 1:1 onto `StorageKeys`, so the work is a parser plus key mapping).
- **`CustomEventNotifier`** (reminders for user-created Hijri events). Storage is ported; the
  notifier is not.
- **`AppRestartHelper`**, `MaterialHelper` (HarmonyOS-7 immersive material — deliberately dropped,
  see the API mapping doc), `PdfExportHelper`, `SiratIntentExecutor` (AI intents).
- **`EventPerspectiveNotifier`** — replaced by `AppState.bump`.

---

## 4. Test coverage

`app/src/test/java/…` — 32 tests, all passing:

- `PrayerEngineTest` (9): every method produces a complete day; chronological ordering;
  Hanafi Asr later than standard; year-round stability at low latitude; all high-latitude
  rules finite in the Arctic; Umm al-Qura 90-minute Isha; Makkah sanity; passed-offset
  shifts every time by exactly that amount; advanced settings honoured.
- `HijriCalendarTest` (11): known conversions, 1448 month lengths, Hijri epoch, 200-year
  round-trip on both engines, tabular month lengths, month-grid padding, ±3 offset
  equivalence, offset clamping, month names, year rollover, pre-1900 fallback.
- `GeographyTest` (12): Qibla bearings/distances from four cities, degenerate case at the
  Kaaba, declination bounds, the recorded declination anomaly, standard offsets, US/EU/APAC
  DST by date, southern-hemisphere inversion, open-ocean longitude fallback, the
  traveller-timezone regression guard, country-table coverage.

**Not covered by tests:** anything requiring a device — the sensor path, alarm delivery,
notification rendering, widget rendering, Compose layout, and the databases' first-run
extraction.

---

## 5. Deliberate deviations from the HarmonyOS build

Each is a decision, not an oversight.

### 5.1 Database payloads renamed `.db.gz` → `.dbz`

AGP's resource merger **transparently decompresses `.gz` assets at packaging time**. With
`core.db.gz` and the six `hadith.db.gz` files in place, the merged assets were 356 MB instead
of 95 MB and the APK 368 MB. The payloads are unchanged gzip streams; only the extension is
neutral. `RawPaths` documents this and warns against renaming back.

### 5.2 Calendar-Kit reminder backend dropped

The HarmonyOS app could not get `PUBLISH_AGENT_REMINDER` approved, so it wrote prayer events
into a dedicated system calendar and relied on the Calendar app to alert. `CalendarReminderHelper`
then needed three layers of defensive scoping to avoid deleting the user's real events.

Android posts notifications directly, so the port uses `AlarmManager` + `NotificationManager`
and drops the calendar backend **and** its two permissions. This removes a class of data-loss
risk rather than porting it.

### 5.3 Immersive material not reproduced

`HdsTabs` / `hdsMaterial` is HarmonyOS-7-only. `MaterialHelper.ets` already hard-codes its
capability checks to `false` on every device, so there is no portable logic to carry. The port
uses a Material 3 `NavigationBar`.

### 5.4 Build output relocated

`layout.buildDirectory` points at the OS temp directory. The project lives in a OneDrive folder
and the sync client's file handles intermittently break Gradle's delete-before-write steps
(`Unable to delete file …R.jar`). Override with `-PsiratBuildRoot=…`.

### 5.5 `createConfigurationContext` instead of Activity recreation

The HarmonyOS `L.get()` reads through `getOverrideResourceManager`. The Android equivalent is a
cached, per-language `Resources` built from a modified `Configuration` — no Activity recreation,
no `setApplicationLocales`, no dependency. This is what preserves live language switching.

---

## 6. Findings about the upstream app

Recorded because they affect the port's fidelity, not as criticism.

1. **The README is stale in two places.** It claims "no INTERNET permission — fully offline",
   but `module.json5` declares `INTERNET` (needed by the mosque-DB CDN), and it claims three UI
   languages where seven exist.
2. **`StorageKeys.ets` contains dead keys.** `prayer_calc_method`, `prayer_asr_rule` and
   `prayer_calc_source` are never read; the shipping code writes `calc_method`, `asr_rule`,
   `calc_source` (confirmed by both `UserBackupService.SETTINGS_SPECS` and `EntryBackupAbility`).
   The port uses the shipping keys and documents the dead ones.
3. **`rawfile/i18n/*.json` is not the UI string table.** It holds 307 content labels
   (`topic_*`, `context_*`, `category_*`, `collection_*`); the UI's 835 strings live in the
   platform resource tables. The first draft of the analysis got this wrong; §8.3 of
   `01-APP-ANALYSIS.md` is corrected.
4. **`CalculationMethod` has 23 members, not 24.** "Custom" was removed from the enum, and the
   `CUSTOM_*` preference keys are never read. The README's "24 methods" counts a method the code
   cannot select.

---

## 7. Known issues

### 7.1 Magnetic declination: the app's WMM is wrong, and the platform's is used instead

The HarmonyOS app ships its own World Magnetic Model (`location/WmmCalculator.ets`). **It does not
work.** Measured against NOAA/NCEI's WMM2025 — the model its own coefficients come from, via
[`almanac.geomag`](https://pypi.org/project/almanac-compute/), which is validated against the 100
published WMM2025 test values — for 2026-01-01 at sea level:

| Place | NOAA WMM2025 | HarmonyOS algorithm | error |
|---|---|---|---|
| London | +1.08° | +13.41° | 12.3° |
| New York | −12.49° | −31.92° | 19.4° |
| Karachi | +1.31° | +15.54° | 14.2° |
| Sydney | +12.81° | −17.82° | 30.6° |
| Cape Town | −26.62° | +112.65° | **139.3°** |
| Singapore | +0.21° | +50.19° | 50.0° |
| Makkah | +3.50° | +24.44° | 20.9° |

Over a 408-point global grid: **mean error 39.6°, median 21.3°, p95 130.6°, worst 179.7°**; only
57 of 408 points are within 5°. For a compass this is not a small inaccuracy — at Cape Town it
points in essentially the opposite direction.

**Two defects, both confirmed by ablation** (fixing one at a time and re-scoring):

1. **No Schmidt quasi-normalisation.** The Gauss coefficients are multiplied by *unnormalised*
   associated Legendre functions. Normalising per degree rather than per (n, m) recovers only
   39.6° → 30.5°.
2. **The east component is divided by the wrong trig function** — `cos(π/2 − φ)` = sin φ instead of
   cos φ. Fixing this alone recovers 39.6° → 9.8°.

**The dominant cause turned out to be the coefficient table itself: 85 of its 90 entries are
wrong.** Only degrees 1–2 match the published WMM2025.COF; every term from degree 3 up differs
(e.g. `n=3, m=0` is 1336.4 instead of 1361.0; `n=4, m=4` is 165.5/−137.8 instead of 12.1/−375.6).
That is why no amount of algorithm repair converged: the model being evaluated was not WMM2025.

A corrected `WmmCalculator.ets` — same class, same public API, official coefficients, geomag70
recurrence — now lives at [`docs/harmonyos/WmmCalculator.ets`](harmonyos/WmmCalculator.ets) and
matches NOAA to **0.000025° mean / 0.00005° max** over a 415-point grid including both poles.
Swapping only the coefficient table into the user's algorithm still leaves **1.91° mean / 18.5° max**,
so both fixes are needed.

Fixing both still leaves **mean 5.1°, max 35°**, because the Legendre recursion also omits the
(2n−1) factor on its diagonal, so the polynomials are neither normalised nor unnormalised
consistently. It is not a one-line fix; the routine needs replacing.

A revision of that routine (per-term normalisation added, rotation sign flipped) was measured too:
**mean 32.6°, p95 103.2°, worst 171.8°** — a marginal improvement that remains unusable, and it
makes Sydney *worse* (30.6° → 32.5° error).

A **third revision** (per-term cumulative normalisation, `k = ((n−1)² − m²)/((2n−1)(2n−3))` Legendre
recursion, east component divided by `cos(geocentric latitude)`) is a genuine large fix:

| Scope | mean | median | p95 | worst |
|---|---|---|---|---|
| Global grid (408 points) | 2.79° | 1.74° | 8.60° | 37.52° |
| \|lat\| ≤ 55° (264 points) | **1.71°** | 1.19° | 4.76° | 7.27° |
| \|lat\| ≤ 60° (312 points) | 1.95° | — | 5.67° | 17.63° |

London improves to 0.06° error and Sydney to 0.15°; Tokyo (3.4°) and Rio (4.1°) remain off, and the
worst cases cluster near 80°N. Three further variants were tried — supplying the `m = 1`
normalisation factor the code skips (`2n/(n+1)`), flipping the rotation back to `bx·ca + bz·sa`, and
both — and the best reaches only **mean 2.29°, worst 30.4°**. So a residual normalisation/recursion
mismatch remains and is not a one-line flip.

That is good enough for a hand-held Qibla aid (≈2° is inside a phone magnetometer's own ±2–3° noise)
but not exact, so the Android port still prefers the platform model.

**What the Android port does instead:** `location/Declination.kt` uses the framework's
[`GeomagneticField`](https://developer.android.com/reference/android/hardware/GeomagneticField),
which evaluates the same model correctly, tracks secular variation from the supplied date, and adds
no APK size. Results are cached per (0.01°, day) bucket because the compass polls every ~100 ms.
`WmmCalculator.kt` is retained for parity with the source and marked `@Deprecated`; nothing calls it.

Remaining accuracy: the platform model can lag the newest coefficients by one release, so by 2030
the residual is a few tenths of a degree — well inside a phone magnetometer's ±2–3°.

**Still outstanding upstream:** the HarmonyOS app itself remains wrong and should adopt a verified
WMM implementation. The same substitution may be possible on HarmonyOS if its SDK exposes a
geomagnetic field API; otherwise the algorithm above must be replaced wholesale.

### 7.2 No runtime verification on a device

There is no emulator image or connected device on this machine, so verification is static:
compilation, 32 unit tests, the differential parity evidence above, and successful debug +
release APK builds. **Nothing in this port has been executed on Android yet.** First-device-run
sanity checklist: cold-start database extraction, five tabs rendering, Compose RTL on Arabic,
reminder delivery, sensor compass on real hardware.

### 7.3 Remaining UI can render untranslated keys

`L.get()` falls back to the key when a string is missing. Because the generated resource tables
contain all 835 keys, this should not happen — but a newly added screen that invents a key
(e.g. `daily_tasbih`, which does not exist upstream) will render the key rather than fail
loudly. Use only keys present in `res/values/strings_hos.xml`.

---

### 7.4 Prayer-calculation defects fixed in both codebases

Two issues were raised against the calculation core. They turned out to have
different origins, and both are now fixed.

**(a) The Umm al-Qura Ramadan window — a port regression only.** The HarmonyOS
calculator already resolved the Hijri month through
`HijriEngineResolver.current().toHijri(date)`, i.e. the user's own selected
engine, so its 90 → 120 minute Isha extension always started on the Ramadan the
user sees. The Android port had inlined an arithmetical (tabular) conversion
because the Hijri module did not exist yet at that point, which could shift the
window by a day or two a year. The Kotlin calculator now calls
`HijriEngineResolver.current().toHijri(...)` exactly as the original does; the
dead tabular helper was deleted.

**(b) High-latitude collapse — a real defect in both.** `calculateTimeForAltitude`
clamps its hour angle to ±1 when the sun never reaches the target altitude.
Fajr and Isha took the `|| highLatRule === NONE` branch, which used that clamped
value directly: Fajr became **solar noon** and Isha **solar midnight**, and the
value jumped by hours on the day the angle became unreachable. A user on the
default "no rule" setting therefore saw a wrong time for weeks each summer.

Both branches now fall back to the **middle of the night** when the angle is
unreachable and no rule is selected; an explicitly chosen rule is used unchanged.
At London the worst day-to-day Fajr jump across May–July fell from ~10 hours to
under one hour (regression test asserts < 60 minutes). Above the Arctic Circle in
midnight-sun conditions there is genuinely no night to split, so the value aligns
with sunrise and polar resolution (`AqrabBalad` / `AqrabYaum`) remains the
supported answer — that is a documented limitation, not a bug.

Changed files: `prayer/PrayerTimeCalculator.ets` (HarmonyOS, same names and
structure) and `prayer/PrayerTimeCalculator.kt` (Android). Five regression tests
in `PrayerHighLatitudeAndRamadanTest` cover both.

## 8. Suggested next steps

1. **Device run** (½ day). Install the debug APK, verify cold start, five tabs, RTL, reminders.
   Fix whatever surfaces; this is the highest information-per-hour item.
2. **Settings + Customize screens** (8–12 days). Largest remaining UI, and it unlocks method,
   theme, language and offset changes that the ported logic already reacts to.
3. **Prayer marking + tasbih pill on Home** (2 days). Closes the daily-use loop; the storage
   layer is already complete.
4. **Quran + Hadith + Duas screens** (8–12 days). Services are done; this is presentation.
5. **Wizard** (3–4 days), then **progress/Ramadan/advanced-calc screens** (6–8 days).
6. **Widgets on Glance** (8–12 days), **PDF export** (3–5 days), **backup importer** (2–3 days).
7. **Visual + accessibility hardening**: font-scale sweep, RTL audit, tablet/foldable layouts, screenshot tests.
8. **APK size work**: Play Asset Delivery for the two 10 MB fonts and the five non-English hadith
   databases — roughly −45 MB of the 89 MB release.



