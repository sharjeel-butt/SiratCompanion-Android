# HarmonyOS → Android Platform API Mapping

Every HarmonyOS kit imported by Sirat Companion, mapped to its Android equivalent, with the
semantic differences that actually bite. This is the reference a developer needs while
porting a given file; it is deliberately more opinionated than a table of synonyms.

Legend: **Direct** = same shape, rename only. **Adapt** = same capability, different API
surface. **Rework** = different platform model, redesign required. **Drop** = no reason to
carry it over.

---

## 1. Application lifecycle and process model

| HarmonyOS | Android | Kind | Notes |
|---|---|---|---|
| `UIAbility` + `EntryAbility` | `ComponentActivity` + `Application` | Adapt | `EntryAbility.onCreate` splits into `Application.onCreate` (process singleton: prefs store, logger, DB bootstrap) and `Activity.onCreate` (UI, insets, splash). |
| `UIAbility.onNewWant` | `Activity.onNewIntent` | Direct | Widget/notification deep links arrive here in a warm process. |
| `UIAbility.onForeground` / `onBackground` | `ProcessLifecycleOwner` or `Activity.onStart`/`onStop` | Adapt | `onBackground` forces `PreferencesHelper.flushNow()`. Keep that. |
| `UIAbility.onWindowStageDestroy` | `Activity.onDestroy` | Direct | |
| `AbilityConstant.LaunchReason` | `savedInstanceState` null check + `Intent` flags | Adapt | |
| `common.UIAbilityContext` | `Context` / `Activity` | Adapt | |
| `resources/rawfile/` | `assets/` + `AssetManager` | Adapt | Same relative paths. `getRawFileContent` (async) → `assets.open()` (sync). |
| `resourceManager.getRawFileContent` | `assets.open(path)` | Adapt | Must move off the main thread; ArkTS API was async, Android's is blocking. |
| `deviceInfo.sdkApiVersion` | `Build.VERSION.SDK_INT` | Direct | |
| `deviceInfo.deviceType` | `ActivityInfo` size classes / `PackageManager` features | Adapt | |
| `bundleManager.getBundleInfoForSelf` | `PackageManager.getPackageInfo` | Direct | |
| `BackupExtensionAbility` | `android:fullBackupContent` + `dataExtractionRules` XML | Rework | Declarative on Android, not code. Reproduce the allow/deny list. |

## 2. Persistence

| HarmonyOS | Android | Kind | Notes |
|---|---|---|---|
| `@ohos.data.preferences` | `SharedPreferences` | Adapt | Both are memory-first key-value with an explicit flush. `put()` + debounced `flush()` → `apply()` + debounced `commit()`. |
| `preferences.getPreferences(ctx, name)` | `context.getSharedPreferences(name, MODE_PRIVATE)` | Direct | |
| `store.get(key, default)` | `prefs.getString/getInt/getFloat/getBoolean(key, default)` | Adapt | Android has no polymorphic get; the façade must keep per-type methods. |
| `store.put` + `store.flush` | `editor.putX` + `apply()` / `commit()` | Adapt | `apply()` is already async and coalesces — the original's 250 ms debounce exists to work around `@ohos` semantics that Android does not share. |
| `relationalStore.RdbStore` | `SQLiteDatabase` (`SQLiteOpenHelper`) | Adapt | Skip Room entirely: the databases are **pre-built binaries**, not schema-owned by code. Room is for code-owned schemas. |
| `relationalStore.StoreConfig{ customDir, isReadOnly }` | `SQLiteDatabase.openDatabase(path, null, OPEN_READONLY)` | Adapt | |
| `RdbPredicates` | `SQLiteDatabase.rawQuery(sql, args)` | Adapt | The original builds predicates; plain SQL is clearer and matches the schema you must inspect anyway. |
| `ResultSet.getLong/getString` + cursor walking | `Cursor.moveToNext()` + typed getters | Direct | |
| `store.querySql` | `db.rawQuery` | Direct | |
| `zlib.createGZipSync()` streaming API | `java.util.zip.GZIPInputStream` | Adapt | Android's is far simpler: wrap the input stream. The HarmonyOS path exists only because that platform's decompressor refuses `.gz`. |
| `@ohos.file.fs` (`fileIo`) | `java.io.File` / `FileInputStream` / `FileOutputStream` | Direct | |
| `fs.renameSync` | `File.renameTo` | Direct | Keep the temp-file-then-rename pattern; it is the atomicity guarantee. |
| `picker.DocumentViewPicker` (save PDF) | `ActivityResultContracts.CreateDocument` | Adapt | Same user story, different plumbing. |

## 3. UI

| HarmonyOS | Android | Kind | Notes |
|---|---|---|---|
| ArkUI declarative tree | Jetpack Compose | Adapt | The best-matching choice: both are declarative, state-driven, single-pass. |
| `@State` | `mutableStateOf` / `remember` | Direct | |
| `@Prop` | value parameter | Direct | One-way down. |
| `@Link` | `remember { mutableStateOf }` hoisted, or a state-holder lambda | Adapt | Not used in this codebase (0 occurrences). |
| `@StorageLink` | shared state object read inside composition | Rework | **The one mapping that needs design, not translation.** See §3.2 of the analysis. |
| `@Watch('cb')` | `LaunchedEffect(key)` / `snapshotFlow` | Adapt | |
| `@Builder` | private `@Composable` fun | Direct | 206 of them — this is the workhorse. |
| `@Local` (V2) | `remember { mutableStateOf }` | Direct | |
| `@Param` (V2) | function parameter | Direct | |
| `ForEach` | `forEach` in a `Column`, or `LazyColumn(items)` | Adapt | Choose deliberately: 79 call sites, several unbounded. |
| `LazyForEach` | `LazyColumn` / `LazyVerticalGrid` | Direct | |
| `Column` / `Row` / `Stack` / `Flex` | `Column` / `Row` / `Box` / `FlowRow` | Direct | |
| `Scroll` | `verticalScroll(rememberScrollState())` | Direct | |
| `List` + `ListItem` | `LazyColumn` + `items` | Adapt | |
| `Tabs` + `TabContent` | `Scaffold` + `NavigationBar` + `NavHost` | Adapt | The root `MainTabs` lives here. |
| `Swiper` | `HorizontalPager` | Direct | |
| `Refresh` (pull-to-refresh) | `PullToRefreshBox` (material3 1.3+) | Adapt | |
| `Canvas` + `CanvasRenderingContext2D` | `Canvas` composable + `DrawScope`, or a `View` with `onDraw` | Rework | Used by the Premium tasbih renderer and the sun path. Frame-driven animation needs `Animatable` / `withFrameNanos`. |
| `Path` / `Circle` / `Line` (shape components) | `Canvas` + `DrawScope`, or vector drawables | Adapt | |
| `TextInput` / `TextArea` | `BasicTextField` / `OutlinedTextField` | Adapt | Check IME action and RTL behaviour; Arabic input is a first-class requirement here. |
| `Search` | `SearchBar` (material3) or `OutlinedTextField` | Adapt | |
| `Toggle` | `Switch` | Direct | |
| `Select` | `ExposedDropdownMenuBox` | Adapt | |
| `Sheet` (bottom sheet) | `ModalBottomSheet` | Direct | |
| `Menu` | `DropdownMenu` | Direct | |
| `AlertDialog` | `AlertDialog` | Direct | |
| `promptAction.showToast` | `SnackbarHost` / `Toast` | Adapt | Prefer Snackbar for insets correctness. |
| `LoadingProgress` | `CircularProgressIndicator` | Direct | |
| `Badge` | `BadgedBox` | Direct | |
| `Badge` / `Divider` / `Blank` | `Divider` / `Spacer` | Direct | |
| `Image($r('app.media.x'))` | `painterResource(R.drawable.x)` | Adapt | SVG → `VectorDrawable` conversion required (§5). |
| `SymbolGlyph` | `Icon(Icons.*)` | Adapt | |
| `Navigation` / `NavDestination` | `NavHost` / `composable` | Adapt | The app uses `router`, not `Navigation`, so this is a straight lift to Navigation-Compose. |
| `router.pushUrl` / `router.back` | `navController.navigate` / `popBackStack` | Direct | |
| `router.replaceUrl` | `navigate { popUpTo(...) { inclusive = true } }` | Adapt | `NavHelper` encodes the push-vs-replace intent per route — keep that table. |
| `window.setWindowLayoutFullScreen` + safe-area APIs | `enableEdgeToEdge()` + `WindowInsets.safeDrawing` | Adapt | |
| `mediaquery.MediaQueryListener` | `BoxWithConstraints` / `WindowSizeClass` / `LocalConfiguration` | Adapt | |
| `display.getDefaultDisplaySync` | `WindowMetrics` / `LocalConfiguration.screenWidthDp` | Direct | |
| `componentSnapshot` | `graphicsLayer` + `drawToBitmap` (Compose) or `PixelCopy` | Adapt | Used for widget/preview capture. |
| `@kit.UIDesignKit` `HdsTabs`, `hdsMaterial`, `SystemMaterialParams` | **none** — `NavigationBar` over a blurred scrim | Rework | HarmonyOS-7-only immersive material. Accept a visual difference; gate blur at API 31+. |
| `font.registerFont` | `Typeface.createFromAsset` | Adapt | Memoise; two bundled fonts are >10 MB. |

## 4. Sensors, location, media, system services

| HarmonyOS | Android | Kind | Notes |
|---|---|---|---|
| `sensor.on(SENSOR_TYPE_ORIENTATION)` | `SensorManager.getRotationMatrixFromVector` + `getOrientation` | Rework | Prefer `TYPE_ROTATION_VECTOR`; the HarmonyOS orientation sensor has no direct Android peer. Keep the low-pass filter and angle unwrapping. |
| `sensor.on(SENSOR_TYPE_ACCELEROMETER)` | `TYPE_ACCELEROMETER` | Direct | |
| `ACCELEROMETER` / `GYROSCOPE` permissions | *(none)* | Drop | `SensorManager` needs no permission. |
| `vibrator.startVibration` | `VibratorManager` / `Vibrator` + `VibrationEffect` | Adapt | Gate on `Settings.System.HAPTIC_FEEDBACK_ENABLED`. |
| `settings.displayRingerMode` / `soundEffectsEnabled` | `AudioManager.ringerMode`, `Settings.System` | Adapt | The app respects silent mode and the haptics setting — keep that, it is a privacy/etiquette feature. |
| `geoLocationManager.getCurrentLocation` | `LocationManager.getCurrentLocation` (API 30+) or `requestSingleUpdate` | Adapt | No Play Services in this stack, so no Fused provider. |
| `geoLocationManager.isGeocoderAvailable` / reverse geocode | `Geocoder.isPresent()` / `getFromLocation` | Direct | |
| `audio.createSoundPool` | `SoundPool` | Direct | Load the five OGG samples from assets via `assets.openFd`. |
| `media.createAVPlayer` | `MediaPlayer` / `ExoPlayer` | Direct | Only if adhan playback is added. |
| `notificationManager` | `NotificationManagerCompat` + channel | Adapt | Channel creation is mandatory (API 26+) and has no HarmonyOS analogue. |
| `reminderAgentManager.publishReminder` | `AlarmManager.setExactAndAllowWhileIdle` + notification | Rework | Never activated on HarmonyOS (capability approval never landed). |
| `calendarManager` (Calendar Kit) | **replace with local notifications** | Drop | This was a workaround for the denied reminder capability. Android does not need it. |
| `pasteboard` | `ClipboardManager` | Direct | |
| `hilog` | `android.util.Log` | Direct | |
| `http.createHttp` | `HttpURLConnection` / `OkHttp` | Adapt | Used only for the mosque DB download. |
| `pdfService` (PDFKit) | `PdfDocument` (framework) or `iText`/`PdfBox` | Rework | `PdfDocument` has no text-layout engine — this is the most painful single API in the port. Options: draw with `StaticLayout` into a `PdfDocument` page, or adopt a small library. Arabic/Urdu shaping must be verified. |
| `image` (ImageKit) | `BitmapFactory` / `Bitmap` | Direct | |

## 5. Resources and assets

| HarmonyOS | Android | Kind | Notes |
|---|---|---|---|
| `resources/base/element/string.json` | `res/values/strings.xml` | Adapt | Generation, not hand-translation. 835 keys × 7 languages. |
| `$r('app.string.x')` | `stringResource(R.string.x)` / `getString` | Direct | |
| `resources/{ar,bn,id,tr,ur,zh}/element/` | `res/values-{ar,bn,in,tr,ur,zh}/` | Adapt | **`id` → `in`** (Android's Indonesian qualifier is `in`). `zh` → `zh-rCN` for Simplified. |
| `rawfile/i18n/*.json` | `assets/i18n/*.json` (runtime lookup) | Keep | Do **not** convert to resource strings: in-app language switching without Activity recreation depends on runtime lookup. |
| `media/*.svg` (75 icons) | `res/drawable/*.xml` `VectorDrawable` | Adapt | Scripted conversion; verify gradients/`stroke`/`fill-rule` survive. |
| `media/*.png` @ `phone-*dpi` | `res/drawable-*dpi` / `mipmap-*dpi` | Adapt | HarmonyOS `*ldpi` buckets do not map 1:1 to Android buckets. |
| `layered_image.json` (foreground/background pair) | `mipmap-anydpi-v26/ic_launcher.xml` (`<adaptive-icon>`) | Direct | Conceptually identical. |
| `startWindowIcon` + `startWindowBackground` | Splash Screen API (`windowSplashScreenAnimatedIcon`) | Adapt | |
| `form_config.json` (6 widget specs) | `res/xml/*_widget_info.xml` per provider | Rework | |
| `main_pages.json` | Navigation graph | Adapt | |
| `hvigorfile.ts` / `build-profile.json5` | Gradle KTS + AGP | Rework | |

## 6. Permissions

| HarmonyOS | Android | Notes |
|---|---|---|
| `ohos.permission.LOCATION` | `ACCESS_FINE_LOCATION` | Runtime request; rationale UI required. |
| `ohos.permission.APPROXIMATELY_LOCATION` | `ACCESS_COARSE_LOCATION` | Request both; user may grant only coarse. |
| `ohos.permission.ACCELEROMETER` | *(none)* | Drop. |
| `ohos.permission.GYROSCOPE` | *(none)* | Drop. |
| `ohos.permission.VIBRATE` | `VIBRATE` | Install-time. |
| `ohos.permission.READ_CALENDAR` | *(none)* | Drop with the Calendar backend. |
| `ohos.permission.WRITE_CALENDAR` | *(none)* | Drop. |
| `ohos.permission.INTERNET` | `INTERNET` | Needed for the mosque DB CDN. |
| `PUBLISH_AGENT_REMINDER` (never granted) | `POST_NOTIFICATIONS` + `SCHEDULE_EXACT_ALARM` | Runtime on 33+/31+. |
| *(none)* | `RECEIVE_BOOT_COMPLETED` | New requirement: re-arm alarms after reboot. |

## 7. Widgets

| HarmonyOS | Android | Kind | Notes |
|---|---|---|---|
| `FormExtensionAbility` | `AppWidgetProvider` (or `GlanceAppWidgetReceiver`) | Rework | Different process model and no ArkUI tree. |
| `formBindingData.createFormBindingData` | `RemoteViews` / Glance state | Rework | |
| `formProvider.updateForm` | `AppWidgetManager.updateAppWidget` / Glance `update` | Rework | |
| `form_config.json` dimensions (`2*2`, `2*4`, `4*4`) | `minWidth/minHeight` + `targetCellWidth/Height` | Adapt | Cell sizes, not grid strings. |
| `updateDuration` (hours) | `updatePeriodMillis` (min 30 min) or WorkManager | Adapt | |
| `postCardAction` (widget → page) | `PendingIntent` with extras | Adapt | Validate the target against a whitelist, as `EntryAbility` already does. |

## 8. Things Android needs that HarmonyOS did not

| Need | Why | Where |
|---|---|---|
| `NotificationChannel` creation | Mandatory since API 26 | first launch / Application |
| Boot-completed alarm re-arming | Alarms do not survive reboot | `BootCompletedReceiver` |
| `TIMEZONE_CHANGED` / `TIME_SET` re-arming | Prayer times are timezone/date dependent | same receiver |
| Runtime permission flows with rationale | Android requires a UI path per dangerous permission | onboarding + on-demand |
| `android:supportsRtl` + `LayoutDirection` | ArkUI RTL is largely automatic | manifest, theme |
| Predictive back | API 33+ expectation | manifest `enableOnBackInvokedCallback` |
| Configuration-change handling | Compose survives rotation without Activity recreation | `android:configChanges` on the single Activity |
| Process-death state restoration | ArkUI page stack is OS-restored; Compose is not | `rememberSaveable`, `SavedStateHandle` |
| Baseline profile / startup profiling | Cold start on 95 MB of assets | optional, later |
