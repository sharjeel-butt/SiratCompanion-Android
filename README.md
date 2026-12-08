# Sirat Companion for Android

**Sirat Companion** is an offline-first Islamic companion application built natively for Android with Kotlin and Jetpack Compose.

The app combines prayer times, Quran, Hadith, Duas, Qibla, Tasbih, Hijri calendar, Islamic events, progress tracking, reminders, widgets, backup and restore, and multilingual Islamic content in one integrated experience for Android phones, tablets, and foldable devices.

Core calculations, Islamic content, translations, prayer schedules, and supporting metadata are designed to work offline. Internet access is only required for features that explicitly retrieve external content, such as downloading supported mosque data.

## Current Version

- **Version:** 4.1.4
- **Platform:** Android
- **UI:** Kotlin and Jetpack Compose
- **Architecture:** Offline-first, modular Android application
- **Content delivery:** Local databases, JSON configuration, Android resources, and packaged offline assets

## Highlights

### Prayer Times Engine

- Five daily prayers: Fajr, Dhuhr, Asr, Maghrib, and Isha
- 24 calculation methods
- Standard and Hanafi Asr rules
- Advanced high-latitude handling
- Polar-region support
- Per-prayer offsets
- Advanced controls for rounding, midnight method, polar resolution, Shafaq, and custom angles
- Timezone-aware calculations
- System, 12-hour, and 24-hour time formats
- Offline operation
- Extra timings including Imsak, Sunrise, Sunset, First Third, Midnight, and Last Third
- Configurable visibility for prayer-list and sun-path timings

### Prayer Reminders

Prayer reminders use Android system notifications backed by `AlarmManager`.

- Per-prayer notification toggles
- Configurable **Notify Before** interval
- When **Notify Before** is greater than zero, the app schedules:
  1. An advance reminder indicating that the prayer time is approaching
  2. A notification at the exact prayer time containing the prayer name and its associated Hadith
- When **Notify Before** is zero, only the exact-time notification is scheduled
- Exact and advance reminders use separate alarm and notification identities
- Prayers already marked as prayed are skipped
- Marking a prayer as prayed cancels its pending reminders
- Reminder schedules are restored after reboot, package replacement, timezone changes, and manual clock changes
- Notification-permission checks on supported Android versions
- Battery-optimization guidance for more reliable reminders

### Quran Platform

- Integrated Quran reader with Quran.com-sourced content
- Quran Explorer, collections, and Surah detail views
- Quranic Duas
- Multiple translation languages with independent selection
- Configurable Arabic and translation typography
- Regional Quran script support
- Offline content delivery

### Hadith Platform

- Fully offline multilingual Hadith databases
- Canonical database architecture and metadata-driven content delivery
- Independent Hadith translation selection
- Browse by collections, books, topics, and contexts
- Local search and filtering
- Hadith grading presentation
- Sanad timeline where available
- Authenticity and source information where available

### Dua Platform

- Built-in multilingual Dua library
- Quranic and Prophetic Duas
- Independent translation-language selection
- Prayer binding
- Custom-event keyword support
- Offline access

### Tasbih System

- Multiple Tasbih collections
- Custom Tasbihs and Dhikrs
- Prayer-linked Tasbih tracking
- Independent per-prayer counts
- Daily targets
- Statistics, streaks, and lifetime tracking
- Premium and classic bead presentation
- Multiple sound styles and haptic feedback
- Swipe up to count and swipe down to undo

### Qibla System

- Real-time Qibla compass
- Magnetic-declination support
- Distance-to-Makkah calculation
- Calibration guidance
- Sensor filtering for stable readings

### Hijri Calendar and Events

- Umm al-Qura and Tabular Hijri engines
- Adjustable Hijri offset
- Gregorian and Hijri date presentation
- Islamic events with universal, Sunni, Shia, or combined filtering
- Custom events with optional reminders
- Localized month names

### Home Dashboard

The Home tab brings together:

- Current and next prayer information
- Prayer progress
- Prayer-linked Tasbih status
- Daily Tasbih progress
- Upcoming Islamic and custom events
- Ramadan information and fasting countdowns
- Quran reading activity and insights
- Duas of the day

### Progress and Insights

- Prayer Progress page with Week, Month, and Year periods
- Tasbih Progress page with Week, Month, and Year periods
- Prayer completion summaries
- Per-prayer breakdown
- Streaks and best streaks
- Heatmaps and period summaries
- Per-Tasbih and per-Dhikr progress

### Offline Mosque Finder

- Offline mosque discovery and lookup
- Downloaded country-specific mosque databases
- Custom mosque support
- Directions, website, and contact actions where data is available

### Backup and Restore

- File-based backup and restore
- Preserves application settings, prayer progress, Tasbih data, prayer bindings, custom content, and related user data
- Version-aware restore handling
- Diagnostic logs are excluded from backups
- Restart prompt after restore so refreshed settings and progress are applied consistently

### Widgets

Android widgets cover supported daily information such as:

- Prayer schedule and next prayer
- Hijri date
- Ramadan tracking
- Upcoming Islamic events
- Daily Adhkar
- Faith tracking
- Contextual daily information

## Independent Translation System

The app UI language and Islamic content languages are independent. Users can choose separate translation languages for:

- Quran
- Hadith
- Duas

For example, the interface can remain in Urdu while Quran translations are displayed in English and Hadith translations in Arabic.

## Supported Languages

Current application and content support includes:

- Arabic
- Bengali
- Chinese
- English
- Indonesian
- Turkish
- Urdu

Arabic and Urdu layouts include right-to-left support where appropriate.

## Calculation Methods

Supported prayer calculation conventions include:

- University of Islamic Sciences, Karachi
- Islamic Society of North America
- Muslim World League
- Shia Ithna Ashari / Jafari
- Umm al-Qura University, Makkah
- Egyptian Survey
- Sunni Endowment, Iraq
- Qatar Awqaf
- Singapore MUIS
- France UOIF
- Türkiye Diyanet
- Russia SAMR
- UAE GIAE
- Moonsighting Committee Worldwide
- Dubai
- Kuwait
- France 15°
- France 18°
- Türkiye Europe
- Tehran
- Indonesia KEMENAG
- Algeria
- Brunei
- Custom angles

## Getting Started

### Prerequisites

- Android Studio
- Android SDK configured through Android Studio
- JDK supported by the project Gradle configuration
- Android device or emulator

A real device is recommended for testing the Qibla compass, notification delivery, exact alarms, battery optimization, and device-specific background behavior.

### Clone and Open

```bash
git clone https://github.com/sharjeel-butt/SiratCompanion-Android.git
```

1. Open Android Studio.
2. Select **Open**.
3. Choose the `SiratCompanion-Android` folder.
4. Allow Gradle synchronization to complete.
5. Select an Android device or emulator.
6. Run the `app` configuration.

### Command-Line Build

Windows:

```powershell
.\gradlew.bat assembleDebug
```

macOS or Linux:

```bash
./gradlew assembleDebug
```

Generated build artifacts are placed under the app module's build output directories. Signing credentials, keystores, local properties, and generated release binaries must not be committed.

## Versioning

Android version information is configured in:

```text
app/build.gradle.kts
```

The current user-visible version is:

```kotlin
versionName = "4.1.4"
```

`versionCode` must be increased for every published Android release.

## Permissions

Permissions are declared in:

```text
app/src/main/AndroidManifest.xml
```

Depending on Android version and enabled features, the app can use:

| Permission or system access | Purpose |
|---|---|
| Approximate and precise location | Prayer times, timezone resolution, nearby mosques, and Qibla calculations |
| Notifications | Prayer-time and custom-event system notifications |
| Exact alarms | Timely prayer reminders where Android permits exact scheduling |
| Ignore battery optimizations | Optional exemption request for more reliable prayer reminders |
| Vibration | Notification and Tasbih feedback |
| Internet | Explicit online operations such as downloading supported offline mosque data |
| Boot and time-change broadcasts | Restore prayer schedules after reboot or time-related changes |

Permissions are requested in context when the relevant feature is enabled. Core Islamic content remains available offline.

## Testing Prayer Reminders

1. Open **Settings → Notifications**.
2. Enable notifications.
3. Grant Android notification permission when requested.
4. If prompted, review the battery-optimization exemption request.
5. Enable the required prayers.
6. Set **Notify Before**.
7. Verify the following behavior:
   - `0` minutes schedules the exact-time prayer notification only.
   - A value greater than `0` schedules both the advance and exact-time notifications.
   - The advance notification states that the prayer time is approaching.
   - The exact-time notification shows the prayer name and associated Hadith.
   - Marking the prayer as prayed cancels pending notifications for that prayer.

Android vendors can apply additional background restrictions. Test notification timing on the intended physical devices.

## Project Structure

```text
SiratCompanion-Android/
├── app/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── assets/                 # Offline databases, JSON, fonts, and packaged content
│       │   ├── java/com/siratcompanion/android/
│       │   │   ├── backup/             # Backup and restore
│       │   │   ├── core/               # Shared state, logging, preferences, and utilities
│       │   │   ├── data/               # Local data and persistence
│       │   │   ├── hadith/             # Hadith database and search
│       │   │   ├── hijricalendar/      # Hijri engines, events, and reminders
│       │   │   ├── location/           # Location, timezone, and magnetic calculations
│       │   │   ├── prayer/             # Prayer calculations, progress, and reminders
│       │   │   ├── quran/              # Quran content and exploration
│       │   │   ├── settings/           # Settings models and helpers
│       │   │   ├── tasbih/             # Tasbih models, storage, sound, and binding
│       │   │   ├── ui/                 # Compose screens, components, navigation, and themes
│       │   │   └── widgets/            # Android widgets
│       │   └── res/                     # Strings, drawables, icons, and localized resources
│       ├── test/
│       └── androidTest/
├── gradle/
├── build.gradle.kts
├── settings.gradle.kts
└── README.md
```

The exact package layout can evolve, but shared platform and feature logic should remain outside individual Compose screen implementations where practical.

## Navigation Architecture

The Android app uses a Compose-based navigation structure with five primary destinations:

- Home
- Prayers
- Hijri Calendar
- Qibla Compass
- Tasbih

Secondary screens include Settings, Customize, Quran, Hadith, Duas, Mosque Finder, notifications, progress pages, Ramadan tracking, backup and restore, licenses, and privacy information.

Deep links and navigation targets are used by notifications, widgets, and contextual Home actions.

## Theming

The Android port provides configurable application themes with matched light and dark palettes.

- Theme preset selection
- Light, Dark, and System appearance modes
- JSON-driven theme configuration where supported
- Responsive layouts for phones, tablets, and foldables
- Configurable Arabic and translation typography

## Security and Repository Hygiene

Never commit:

- Signing keystores
- Signing properties
- API keys or secrets
- Service-account credentials
- `local.properties`
- Environment files
- Generated APK or AAB files

Use the repository `.gitignore` and verify tracked files before pushing:

```powershell
git status
git ls-files | Select-String -Pattern "jks|keystore|p12|pfx|pem|signing.properties|key.properties|local.properties|secret|credential"
```

If a secret has already been committed, removing the file from the current revision is not sufficient. Revoke or rotate the exposed credential and remove it from repository history using an appropriate history-rewriting process.

## Design Principles

Sirat Companion for Android is guided by five principles:

- **Offline first:** essential Islamic functionality should work without internet access.
- **Privacy first:** personal activity and progress remain on the device unless the user explicitly exports a backup.
- **Localization first:** UI and Islamic content should support the user's preferred languages.
- **Accuracy first:** prayer calculations, Hijri conversion, timezone handling, and Qibla direction should prioritize correctness.
- **Android native:** the app uses Android platform capabilities and Jetpack Compose rather than imitating another platform's application model.

## Known Limitations

- Online API prayer times are marked as coming soon; Local Formula remains active.
- Compass functionality requires suitable device sensors and should be tested on a physical device.
- Android vendors can delay background work despite standard alarm and battery-optimization handling.
- Tasbih history is retained according to the application's configured rolling-history behavior.
- PDF exports are saved through Android's document workflow and can be opened in a compatible viewer for printing.

## Release Notes: 4.1.4

- Android-native port using Kotlin and Jetpack Compose
- Offline prayer calculations and Islamic content
- Redesigned Home experience
- Prayer and Tasbih progress pages
- Prayer-linked Tasbih and Dua navigation
- Android system prayer notifications
- Configurable advance prayer reminders
- Exact-time prayer notifications with associated Hadith
- Notification permission and battery-optimization guidance
- Hijri calendar and custom-event reminders
- Quran, Hadith, Dua, Ramadan, Mosque Finder, backup, restore, and widget support
- Theme, language, typography, and responsive-layout improvements

## Roadmap

### Completed

- Android-native Compose foundation
- Offline prayer-time calculations
- Quran, Hadith, and Dua content platforms
- Prayer and Tasbih progress tracking
- Prayer-linked Tasbih context
- Qibla compass
- Hijri calendar and Islamic events
- File-based backup and restore
- Android system prayer reminders
- Advance and exact-time prayer notifications
- Notification permission and battery-optimization flows
- Responsive phone, tablet, and foldable layouts

### Next Up

- Online API prayer-time provider
- Further widget refinement
- Adhan audio playback
- Additional Android-specific UI, accessibility, and background-delivery polishing

## Contributing

Contributions are welcome.

### Commit Convention

Use Conventional Commits where practical:

```text
feat: add feature
fix: correct behavior
docs: update documentation
refactor: reorganize implementation
test: add or update tests
```

### Code Style

- Follow Kotlin conventions.
- Keep Compose functions focused on presentation and interaction.
- Put shared calculation, persistence, notification, and content logic in dedicated helpers or services.
- Use immutable UI models where practical.
- Preserve accessibility labels and touch targets.
- Support RTL layouts and localized strings.
- Do not hardcode secrets, signing credentials, or machine-specific paths.

## License

This project is licensed under the **MIT License**.

## Acknowledgements

- **Jean Meeus**, *Astronomical Algorithms*, for solar-position mathematics
- **PrayTimes.org** for calculation-convention references
- **Adhan library** for the extended calculation-method reference set
- **Quran.com** for Quran content sources used by the project
- Android and Jetpack documentation for Android platform and Compose APIs

## Contact

- Issues: use the Android repository's issue tracker
- Telegram: `t.me/siratcompanionhos`

**May it be of benefit.** 🤲

_If Sirat Companion helps with daily worship, consider starring the repository._
