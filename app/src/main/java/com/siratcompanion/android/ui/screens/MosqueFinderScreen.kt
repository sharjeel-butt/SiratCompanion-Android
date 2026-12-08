package com.siratcompanion.android.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.location.Geocoder
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siratcompanion.android.R
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.core.Breakpoints
import com.siratcompanion.android.core.currentBreakpoint
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.location.LocationCache
import com.siratcompanion.android.location.LocationException
import com.siratcompanion.android.location.LocationProvider
import com.siratcompanion.android.location.LocationRequestMode
import com.siratcompanion.android.location.OfflineCityLookup
import com.siratcompanion.android.mosques.ManifestCountryItem
import com.siratcompanion.android.mosques.MosqueDbHelper
import com.siratcompanion.android.mosques.MosqueModel
import com.siratcompanion.android.mosques.MosqueService
import com.siratcompanion.android.mosques.MosqueStorage
import com.siratcompanion.android.ui.theme.LocalThemeColors
import com.siratcompanion.android.ui.theme.ThemeColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Offline mosque finder, ported from `pages/MosqueFinderPage.ets`.
 *
 * ## Data flow
 *
 * 1. Coordinates come from [LocationCache]; when the cache is empty the screen
 *    asks [LocationProvider] for a fix (which prompts for the location
 *    permission itself) and stores the result. `GPS_OFF`, `PERMISSION_DENIED` and
 *    a plain timeout each map onto their own localized message, and the screen
 *    stays usable because the city field below the message is an alternative way
 *    to get coordinates.
 * 2. The country is resolved from the coordinates with
 *    [OfflineCityLookup]'s 200 km nearest-city table, exactly like the page.
 * 3. The per-country pack (`filesDir/rdb/mosques/<CC>.db`) is **not** bundled.
 *    When [MosqueDbHelper.isDownloaded] says it is missing, the manifest is
 *    fetched and the download card is shown instead of the list. The download is
 *    [MosqueService.downloadPack], streamed with its `onProgress` callback wired
 *    to the progress bar; the card keeps a retry action on failure (the service
 *    deletes a corrupt or partial file itself, so "retry" is always safe).
 * 4. Once the pack is present, [MosqueService.searchNearby] returns the OSM
 *    mosques within [MOSQUE_RADIUS_KM] plus the user's own entries, nearest
 *    first; those are rendered in a [LazyColumn].
 *
 * The user's own mosques are persisted through [MosqueStorage] (preferences, not
 * SQLite — the ported storage contract), so they survive with or without a
 * downloaded pack.
 *
 * ## String catalogue gaps (see the port report)
 *
 * `download`, `downloading`, `nearby`, `radius`, `distance`, `search`,
 * `custom_mosque` and `add_mosque` do not exist in `strings_hos.xml`, so the
 * download action reuses `add`, progress is a bar plus a percentage, and the
 * distance uses `km_away`.
 */
@Composable
fun MosqueFinderScreen(modifier: Modifier = Modifier) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val context = LocalContext.current
    val uiLanguage = strings.languageTag
    val scope = rememberCoroutineScope()
    val breakpoint = currentBreakpoint()
    val showSupportingPane = Breakpoints.isTablet(breakpoint)

    var stage by remember { mutableStateOf<MosqueStage>(MosqueStage.Resolving) }
    var point by remember { mutableStateOf<UserPoint?>(null) }
    var activeFilter by rememberSaveable { mutableStateOf(FILTER_ALL) }
    var selected by remember { mutableStateOf<MosqueModel?>(null) }
    var formTarget by remember { mutableStateOf<MosqueModel?>(null) }
    var showForm by remember { mutableStateOf(false) }
    var cityQuery by rememberSaveable { mutableStateOf("") }
    var cityBusy by remember { mutableStateOf(false) }
    var cityFailed by remember { mutableStateOf(false) }

    /** Resolve the country for a coordinate and move to the next stage. */
    suspend fun loadFor(latitude: Double, longitude: Double, countryHint: String? = null) {
        point = UserPoint(latitude, longitude)
        stage = MosqueStage.Resolving
        OfflineCityLookup.init(context)

        val country = countryHint?.takeIf { it.isNotBlank() }
            ?: OfflineCityLookup.nearestCityForTimezone(latitude, longitude)
                ?.countryCode
                ?.uppercase(Locale.ROOT)
        if (country.isNullOrBlank()) {
            stage = MosqueStage.Unavailable("location_unavailable")
            return
        }

        if (!MosqueDbHelper.isDownloaded(context, country)) {
            val custom = safeCall("nearby (custom only)", emptyList<MosqueModel>()) {
                MosqueService.searchNearby(context, country, latitude, longitude, MOSQUE_RADIUS_KM)
            }.filter { it.isCustom }
            val manifest = safeCall("manifest", null) { MosqueService.fetchManifest(context) }
            val item: ManifestCountryItem? = manifest?.countries?.get(country)
            stage = MosqueStage.NeedsPack(
                countryCode = country,
                countryName = item?.country?.takeIf { it.isNotBlank() } ?: country,
                sizeBytes = item?.size_bytes ?: 0L,
                sizeMb = item?.size_mb ?: 0.0,
                progress = null,
                failed = item == null,
                customMosques = custom
            )
            return
        }

        val mosques = safeCall("nearby", emptyList<MosqueModel>()) {
            MosqueService.searchNearby(context, country, latitude, longitude, MOSQUE_RADIUS_KM)
        }
        stage = MosqueStage.Ready(countryCode = country, mosques = mosques)
    }

    /** Cached coordinates first, then a fresh fix. */
    suspend fun resolveLocation() {
        stage = MosqueStage.Resolving
        val cached = safeCall("location cache", null) { LocationCache.load() }
        if (cached != null) {
            loadFor(cached.latitude, cached.longitude)
            return
        }
        try {
            val data = LocationProvider.requestCurrentLocation(
                context = context,
                mode = LocationRequestMode.INTERACTIVE,
                activity = context.findActivity()
            )
            safeCall("location save", Unit) {
                LocationCache.save(data.latitude, data.longitude, data.cityName)
            }
            loadFor(data.latitude, data.longitude)
        } catch (error: LocationException) {
            stage = MosqueStage.Unavailable(
                when (error.code) {
                    LocationException.GPS_OFF -> "error_gps_off"
                    LocationException.PERMISSION_DENIED -> "error_location_permission_denied"
                    else -> "error_gps_fetch_failed"
                }
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            AppLogger.warn(TAG, "location resolve failed: ${error.message}")
            stage = MosqueStage.Unavailable("error_gps_fetch_failed")
        }
    }

    /** Forward-geocode a typed city when GPS is unavailable or unwanted. */
    fun searchCity() {
        val name = cityQuery.trim()
        if (name.isEmpty() || cityBusy) return
        cityBusy = true
        cityFailed = false
        scope.launch {
            val address = safeCall("city lookup", null) {
                withContext(Dispatchers.IO) {
                    @Suppress("DEPRECATION")
                    Geocoder(context, Locale.forLanguageTag(uiLanguage))
                        .getFromLocationName(name, 1)
                        ?.firstOrNull()
                }
            }
            cityBusy = false
            if (address == null) {
                cityFailed = true
                return@launch
            }
            loadFor(address.latitude, address.longitude, address.countryCode)
        }
    }

    fun downloadPack(countryCode: String, sizeBytes: Long) {
        val current = stage
        if (current !is MosqueStage.NeedsPack) return
        scope.launch {
            stage = current.copy(progress = 0f, failed = false)
            val success = safeCall("pack download", false) {
                MosqueService.downloadPack(context, countryCode, sizeBytes) { read, total ->
                    if (total > 0L) {
                        val fraction = (read.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        val updating = stage
                        if (updating is MosqueStage.NeedsPack) {
                            stage = updating.copy(progress = fraction)
                        }
                    }
                }
            }
            val target = point
            if (success && target != null) {
                loadFor(target.latitude, target.longitude, countryCode)
            } else {
                val failed = stage
                if (failed is MosqueStage.NeedsPack) {
                    stage = failed.copy(progress = null, failed = true)
                }
            }
        }
    }

    fun persistMosque(target: MosqueModel?, name: String, address: String, latitude: Double, longitude: Double) {
        scope.launch {
            val now = System.currentTimeMillis()
            val model = MosqueModel(
                id = target?.id ?: now,
                osmId = target?.osmId ?: "custom_$now",
                name = name,
                nameAr = target?.nameAr ?: "",
                nameUr = target?.nameUr ?: "",
                nameTr = target?.nameTr ?: "",
                nameId = target?.nameId ?: "",
                nameBn = target?.nameBn ?: "",
                nameZh = target?.nameZh ?: "",
                lat = latitude,
                lng = longitude,
                cityName = target?.cityName ?: name,
                address = address.trim(),
                phone = target?.phone ?: "",
                website = target?.website ?: "",
                distanceKm = 0.0,
                isCustom = true
            )
            safeCall("mosque save", Unit) { MosqueStorage.addOrUpdate(model) }
            showForm = false
            formTarget = null
            activeFilter = FILTER_CUSTOM
            val position = point
            if (position != null) {
                loadFor(position.latitude, position.longitude)
            }
        }
    }

    fun deleteMosque(mosque: MosqueModel) {
        scope.launch {
            safeCall("mosque delete", Unit) { MosqueStorage.delete(mosque.id) }
            selected = null
            val position = point
            if (position != null) {
                loadFor(position.latitude, position.longitude)
            }
        }
    }

    LaunchedEffect(Unit) { resolveLocation() }

    Box(
        modifier
            .fillMaxSize()
            .background(colors.primaryGreen)
            .testTag("mosque_finder_root")
    ) {
        Row(Modifier.fillMaxSize()) {
            Column(
                modifier = if (showSupportingPane) {
                    Modifier.width(420.dp).fillMaxSize().testTag("mosque_list_pane")
                } else {
                    Modifier.fillMaxSize().testTag("mosque_list_pane")
                }
            ) {
when (val current = stage) {
                is MosqueStage.Resolving -> HadithLoadingState(strings.t("loading_location"))

                is MosqueStage.Unavailable -> UnavailablePanel(
                    messageKey = current.messageKey,
                    cityQuery = cityQuery,
                    cityBusy = cityBusy,
                    cityFailed = cityFailed,
                    onCityQueryChange = { cityQuery = it; cityFailed = false },
                    onSearchCity = { searchCity() },
                    onRetryLocation = {
                        scope.launch {
                            safeCall("location clear", Unit) { LocationCache.clear() }
                            resolveLocation()
                        }
                    }
                )

                is MosqueStage.Ready -> MosqueListPanel(
                    stage = current,
                    mosques = current.mosques,
                    uiLanguage = uiLanguage,
                    activeFilter = activeFilter,
                    onFilterChange = { activeFilter = it },
                    onSelect = { selected = it },
                    onDownload = { code, size -> downloadPack(code, size) },
                    onAddCustom = { formTarget = null; showForm = true }
                )

                is MosqueStage.NeedsPack -> MosqueListPanel(
                    stage = current,
                    mosques = current.customMosques,
                    uiLanguage = uiLanguage,
                    activeFilter = activeFilter,
                    onFilterChange = { activeFilter = it },
                    onSelect = { selected = it },
                    onDownload = { code, size -> downloadPack(code, size) },
                    onAddCustom = { formTarget = null; showForm = true }
                )
            }
            }
            if (showSupportingPane) {
                MosqueSupportingPane(
                    mosque = selected,
                    uiLanguage = uiLanguage,
                    onEdit = { mosque ->
                        formTarget = mosque
                        selected = null
                        showForm = true
                    },
                    onDelete = { mosque -> deleteMosque(mosque) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .testTag("mosque_supporting_pane")
                )
            }
        }
        FloatingActionButton(
            onClick = { formTarget = null; showForm = true },
            containerColor = colors.accentGold,
            contentColor = colors.textOnAccent,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(24.dp)
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = strings.t("add"),
                tint = colors.textOnAccent
            )
        }
    }

    val mosque = selected
    if (mosque != null && !showSupportingPane) {
        MosqueDetailsSheet(
            mosque = mosque,
            uiLanguage = uiLanguage,
            onDismiss = { selected = null },
            onEdit = {
                formTarget = mosque
                selected = null
                showForm = true
            },
            onDelete = { deleteMosque(mosque) }
        )
    }

    if (showForm) {
        AddEditMosqueSheet(
            existing = formTarget,
            uiLanguage = uiLanguage,
            onDismiss = {
                showForm = false
                formTarget = null
            },
            onSave = { name, address, latitude, longitude ->
                  persistMosque(formTarget, name, address, latitude, longitude)
              }
        )
    }
}

// ============================================================
// STATE
// ============================================================

private const val TAG = "MosqueFinderScreen"

private const val FILTER_ALL = "all"
private const val FILTER_DEFAULT = "default"
private const val FILTER_CUSTOM = "custom"

/** The source's fixed search radius; no `radius` string exists for a control. */
private const val MOSQUE_RADIUS_KM = 15.0

private data class UserPoint(val latitude: Double, val longitude: Double)

private sealed interface MosqueStage {
    data object Resolving : MosqueStage

    /** No usable coordinates: the message key plus the city-search fallback. */
    data class Unavailable(val messageKey: String) : MosqueStage

    /**
     * The country resolved but its pack is not on disk. [failed] covers both
     * "the CDN has no pack for this country" and "the download failed" — both
     * leave the user in the same state, and the retry re-reads the manifest.
     */
    data class NeedsPack(
        val countryCode: String,
        val countryName: String,
        val sizeBytes: Long,
        val sizeMb: Double,
        val progress: Float?,
        val failed: Boolean,
        val customMosques: List<MosqueModel>
    ) : MosqueStage

    data class Ready(val countryCode: String, val mosques: List<MosqueModel>) : MosqueStage
}

// ============================================================
// PANELS
// ============================================================

/** "No location" panel: the reason, a retry button and the city search. */
@Composable
private fun UnavailablePanel(
    messageKey: String,
    cityQuery: String,
    cityBusy: Boolean,
    cityFailed: Boolean,
    onCityQueryChange: (String) -> Unit,
    onSearchCity: () -> Unit,
    onRetryLocation: () -> Unit
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current

    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_warning),
            contentDescription = null,
            tint = colors.statusExpress,
            modifier = Modifier.size(40.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = strings.t(messageKey),
            color = colors.textWhite,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onRetryLocation, modifier = Modifier.testTag("mosque_refresh")) {
            Text(
                text = strings.t("current_position"),
                color = colors.accentGold,
                fontSize = 14.sp
            )
        }
        Spacer(Modifier.height(24.dp))

        // City fallback: forward-geocoded, so the country pack can be chosen
        // without a GPS fix.
        OutlinedTextField(
            value = cityQuery,
            onValueChange = onCityQueryChange,
            modifier = Modifier.fillMaxWidth().testTag("mosque_search"),
            singleLine = true,
            isError = cityFailed,
            label = { Text(strings.t("city"), color = colors.textMuted, fontSize = 13.sp) },
            textStyle = androidx.compose.material3.LocalTextStyle.current.copy(
                fontSize = 15.sp,
                color = colors.textWhite
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearchCity() }),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                cursorColor = colors.accentGold,
                focusedBorderColor = colors.accentGold,
                unfocusedBorderColor = colors.borderSoft,
                focusedContainerColor = colors.cardDark,
                unfocusedContainerColor = colors.cardDark
            )
        )
        if (cityBusy) {
            Spacer(Modifier.height(12.dp))
            CircularProgressIndicator(color = colors.accentGold, modifier = Modifier.size(22.dp))
        }
    }
}

/** The scrollable part: optional download card, filter chips, mosque rows. */
@Composable
private fun MosqueListPanel(
    stage: MosqueStage,
    mosques: List<MosqueModel>,
    uiLanguage: String,
    activeFilter: String,
    onFilterChange: (String) -> Unit,
    onSelect: (MosqueModel) -> Unit,
    onDownload: (String, Long) -> Unit,
    onAddCustom: () -> Unit
) {
    val strings = LocalStrings.current
    val visible = filteredMosques(mosques, activeFilter)
    val pack = stage as? MosqueStage.NeedsPack

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (filter in listOf(FILTER_ALL, FILTER_DEFAULT, FILTER_CUSTOM)) {
                FilterChip(
                    label = "${strings.t(filterKey(filter))} (${mosques.count { matchesFilter(it, filter) }})",
                    selected = activeFilter == filter,
                    onClick = { onFilterChange(filter) }
                )
            }
        }

        LazyColumn(
            state = rememberLazyListState(),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (pack != null) {
                item(key = "pack") {
                    PackCard(pack = pack, onDownload = onDownload)
                }
            }

            items(
                items = visible,
                key = { mosque -> "mosque-${mosque.id}-${mosque.isCustom}-$uiLanguage" }
            ) { mosque ->
                MosqueRow(
                    mosque = mosque,
                    uiLanguage = uiLanguage,
                    onClick = { onSelect(mosque) }
                )
            }

            if (visible.isEmpty()) {
                item(key = "empty") {
                    EmptyFilterState(
                        filter = activeFilter,
                        onAddCustom = onAddCustom
                    )
                }
            }

            item(key = "tail") { Spacer(Modifier.height(80.dp)) }
        }
    }
}

/** Download prompt, progress and failure state for one country pack. */
@Composable
private fun PackCard(pack: MosqueStage.NeedsPack, onDownload: (String, Long) -> Unit) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val shape = RoundedCornerShape(16.dp)
    val progress = pack.progress

    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.cardDark)
            .border(1.dp, if (pack.failed) colors.statusExpress else colors.borderSoft, shape)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            painter = painterResource(if (pack.failed) R.drawable.ic_warning else R.drawable.ic_nav_mosque),
            contentDescription = null,
            tint = if (pack.failed) colors.statusExpress else colors.accentGold,
            modifier = Modifier.size(28.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = pack.countryName,
            color = colors.textWhite,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        if (pack.sizeMb > 0.0) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = formatSize(pack.sizeMb),
                color = colors.textMuted,
                fontSize = 12.sp
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = strings.t("mosque_finder_desc"),
            color = colors.textMuted,
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))

        when {
            progress != null -> {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp),
                    color = colors.accentGold,
                    trackColor = colors.tintMedium
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "${(progress * 100f).roundToInt()}%",
                    color = colors.accentGold,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            pack.failed -> Button(
                onClick = { onDownload(pack.countryCode, pack.sizeBytes) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.tintSoft,
                    contentColor = colors.accentGold
                )
            ) {
                Text(strings.t("wizard_retry"), fontSize = 14.sp)
            }

            else -> Button(
                onClick = { onDownload(pack.countryCode, pack.sizeBytes) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accentGold,
                    contentColor = colors.textOnAccent
                )
            ) {
                Text(strings.t("add"), fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

/** One mosque: localized name, distance, address and the custom badge. */
@Composable
private fun MosqueRow(mosque: MosqueModel, uiLanguage: String, onClick: () -> Unit) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val shape = RoundedCornerShape(12.dp)

    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.cardDark)
            .border(1.dp, colors.borderSoft, shape)
            .clickable(onClick = onClick)
            .padding(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = MosqueService.getLocalizedName(mosque, uiLanguage),
                color = colors.textWhite,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (mosque.isCustom) {
                Text(
                    text = strings.t("filter_custom"),
                    color = colors.textOnAccent,
                    fontSize = 9.sp,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(colors.accentGold)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = formatDistance(mosque.distanceKm, strings.t("km_away"), uiLanguage),
            color = colors.accentGold,
            fontSize = 12.sp
        )
        if (mosque.address.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = mosque.address,
                color = colors.textMuted,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Shown when the active filter yields nothing. */
@Composable
private fun EmptyFilterState(filter: String, onAddCustom: () -> Unit) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_nav_mosque),
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(48.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = strings.t(
                when (filter) {
                    FILTER_CUSTOM -> "mosque_filter_empty_custom"
                    FILTER_DEFAULT -> "mosque_filter_empty_default"
                    else -> "mosque_filter_empty_all"
                }
            ),
            color = colors.textMuted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
        if (filter == FILTER_CUSTOM) {
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onAddCustom,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accentGold,
                    contentColor = colors.textOnAccent
                )
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_add),
                    contentDescription = null,
                    tint = colors.textOnAccent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.size(6.dp))
                Text(strings.t("mosque_add_custom_cta"), fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalThemeColors.current
    Text(
        text = label,
        color = if (selected) colors.textOnAccent else colors.textMuted,
        fontSize = 13.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.accentGold else colors.cardDark)
            .border(
                1.dp,
                if (selected) colors.accentGold else colors.borderSoft,
                RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

@Composable
private fun MosqueSupportingPane(
    mosque: MosqueModel?,
    uiLanguage: String,
    onEdit: (MosqueModel) -> Unit,
    onDelete: (MosqueModel) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val context = LocalContext.current
    Box(modifier.background(colors.cardMuted).padding(24.dp)) {
        if (mosque == null) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_nav_mosque),
                    contentDescription = null,
                    tint = colors.textMuted,
                    modifier = Modifier.size(56.dp)
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = strings.t("mosque_finder_desc"),
                    color = colors.textMuted,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text(
                    text = MosqueService.getLocalizedName(mosque, uiLanguage),
                    color = colors.textWhite,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(formatDistance(mosque.distanceKm, strings.t("km_away"), uiLanguage), color = colors.accentGold)
                if (mosque.address.isNotBlank()) {
                    Spacer(Modifier.height(16.dp))
                    Text(mosque.address, color = colors.textMuted, fontSize = 14.sp, lineHeight = 20.sp)
                }
                Spacer(Modifier.height(24.dp))
                PrimarySheetButton(R.drawable.ic_compass, strings.t("mosque_directions"), colors.accentGold, colors.textOnAccent) {
                    openDirections(context, mosque)
                }
                if (mosque.phone.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    PrimarySheetButton(R.drawable.ic_phone, mosque.phone, colors.tintSoft, colors.textWhite) {
                        openDialer(context, mosque.phone)
                    }
                }
                if (mosque.website.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    PrimarySheetButton(R.drawable.ic_globe, strings.t("mosque_visit_website"), colors.tintSoft, colors.textWhite) {
                        openWebsite(context, mosque.website)
                    }
                }
                if (mosque.isCustom) {
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(onClick = { onEdit(mosque) }, modifier = Modifier.weight(1f)) {
                            Text(strings.t("edit"), color = colors.accentGold)
                        }
                        TextButton(onClick = { onDelete(mosque) }, modifier = Modifier.weight(1f)) {
                            Text(strings.t("delete"), color = colors.statusExpress)
                        }
                    }
                }
            }
        }
    }
}

// ============================================================
// SHEETS
// ============================================================

/** Mosque details with directions / call / website, plus edit & delete. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MosqueDetailsSheet(
    mosque: MosqueModel,
    uiLanguage: String,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val context = LocalContext.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        containerColor = colors.cardDark,
        contentColor = colors.textWhite
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                text = MosqueService.getLocalizedName(mosque, uiLanguage),
                color = colors.textWhite,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = formatDistance(mosque.distanceKm, strings.t("km_away"), uiLanguage),
                color = colors.accentGold,
                fontSize = 13.sp
            )

            if (mosque.address.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_pin),
                        contentDescription = null,
                        tint = colors.accentGold,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = mosque.address,
                        color = colors.textMuted,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            PrimarySheetButton(
                iconRes = R.drawable.ic_compass,
                label = strings.t("mosque_directions"),
                container = colors.accentGold,
                content = colors.textOnAccent,
                onClick = { openDirections(context, mosque) }
            )

            if (mosque.phone.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                PrimarySheetButton(
                    iconRes = R.drawable.ic_phone,
                    label = mosque.phone,
                    container = colors.tintSoft,
                    content = colors.textWhite,
                    onClick = { openDialer(context, mosque.phone) }
                )
            }

            if (mosque.website.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                PrimarySheetButton(
                    iconRes = R.drawable.ic_globe,
                    label = strings.t("mosque_visit_website"),
                    container = colors.tintSoft,
                    content = colors.textWhite,
                    onClick = { openWebsite(context, mosque.website) }
                )
            }

            if (mosque.phone.isBlank() && mosque.website.isBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = strings.t("no_contact_info"),
                    color = colors.textMuted,
                    fontSize = 12.sp,
                    fontStyle = FontStyle.Italic,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (mosque.isCustom) {
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(onClick = onEdit, modifier = Modifier.weight(1f)) {
                        Text(strings.t("edit"), color = colors.accentGold, fontSize = 14.sp)
                    }
                    TextButton(onClick = onDelete, modifier = Modifier.weight(1f)) {
                        Text(strings.t("delete"), color = colors.statusExpress, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun PrimarySheetButton(
    iconRes: Int,
    label: String,
    container: androidx.compose.ui.graphics.Color,
    content: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content)
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Add / edit a user mosque.
 *
 * The source's form has Name, Address, Latitude and Longitude inputs. The string
 * catalogue has no `mosque_name` or `address` keys, so the port keeps the three
 * fields it can label — the city (which doubles as the display name, `getLocalizedName`
 * falls back to it), latitude and longitude — and fills all three from a single
 * "use my position" action, which reverse-geocodes the city name. Validation is
 * shown with the field error state, so no invented message string is needed.
 */
  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  private fun AddEditMosqueSheet(
      existing: MosqueModel?,
      uiLanguage: String,
      onDismiss: () -> Unit,
      onSave: (name: String, address: String, latitude: Double, longitude: Double) -> Unit
  ) {
      val colors = LocalThemeColors.current
      val context = LocalContext.current
      val scope = rememberCoroutineScope()
      var name by remember { mutableStateOf(existing?.name.orEmpty()) }
      var address by remember { mutableStateOf(existing?.address.orEmpty()) }
      var latitudeText by remember { mutableStateOf(existing?.lat?.let { String.format(Locale.US, "%.6f", it) }.orEmpty()) }
      var longitudeText by remember { mutableStateOf(existing?.lng?.let { String.format(Locale.US, "%.6f", it) }.orEmpty()) }
      var invalidLatitude by remember { mutableStateOf(false) }
      var invalidLongitude by remember { mutableStateOf(false) }
      var fetching by remember { mutableStateOf(false) }

      LaunchedEffect(existing) {
          if (existing == null && latitudeText.isBlank() && longitudeText.isBlank()) {
              val cached = safeCall("location cache", null) { LocationCache.load() }
              if (cached != null) {
                  latitudeText = String.format(Locale.US, "%.6f", cached.latitude)
                  longitudeText = String.format(Locale.US, "%.6f", cached.longitude)
              }
          }
      }

      fun submit() {
          val latitude = latitudeText.trim().toDoubleOrNull()
          val longitude = longitudeText.trim().toDoubleOrNull()
          invalidLatitude = latitude == null || latitude < -90.0 || latitude > 90.0
          invalidLongitude = longitude == null || longitude < -180.0 || longitude > 180.0
          if (name.isBlank() || invalidLatitude || invalidLongitude || latitude == null || longitude == null) return
          onSave(name.trim(), address.trim(), latitude, longitude)
      }

      ModalBottomSheet(
          onDismissRequest = onDismiss,
          sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
          containerColor = colors.cardDark,
          contentColor = colors.textWhite,
          dragHandle = null
      ) {
          Column(
              Modifier
                  .fillMaxWidth()
                  .verticalScroll(rememberScrollState())
                  .padding(horizontal = 20.dp)
                  .padding(top = 12.dp, bottom = 40.dp),
              verticalArrangement = Arrangement.spacedBy(16.dp)
          ) {
              Box(Modifier.fillMaxWidth()) {
                  Text(
                      text = if (existing == null) "Add Custom Mosque" else "Edit Custom Mosque",
                      color = colors.textWhite,
                      fontSize = 20.sp,
                      fontWeight = FontWeight.Bold,
                      modifier = Modifier.align(Alignment.Center)
                  )
                  Box(
                      modifier = Modifier
                          .align(Alignment.CenterEnd)
                          .size(40.dp)
                          .clip(RoundedCornerShape(20.dp))
                          .background(colors.tintSoft)
                          .clickable(onClick = onDismiss),
                      contentAlignment = Alignment.Center
                  ) {
                      Icon(
                          painter = painterResource(R.drawable.ic_close),
                          contentDescription = "Close",
                          tint = colors.textWhite,
                          modifier = Modifier.size(20.dp)
                      )
                  }
              }

              OutlinedTextField(
                  value = name,
                  onValueChange = { name = it },
                  modifier = Modifier.fillMaxWidth().height(56.dp),
                  singleLine = true,
                  placeholder = { Text("Mosque Name *", color = colors.textMuted) },
                  textStyle = androidx.compose.material3.LocalTextStyle.current.copy(fontSize = 15.sp, color = colors.textWhite),
                  shape = RoundedCornerShape(28.dp),
                  colors = sheetFieldColors(colors)
              )
              OutlinedTextField(
                  value = address,
                  onValueChange = { address = it },
                  modifier = Modifier.fillMaxWidth().height(56.dp),
                  singleLine = true,
                  placeholder = { Text("Address (Optional)", color = colors.textMuted) },
                  textStyle = androidx.compose.material3.LocalTextStyle.current.copy(fontSize = 15.sp, color = colors.textWhite),
                  shape = RoundedCornerShape(28.dp),
                  colors = sheetFieldColors(colors)
              )
              Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                  OutlinedTextField(
                      value = latitudeText,
                      onValueChange = { latitudeText = it; invalidLatitude = false },
                      modifier = Modifier.weight(1f).height(56.dp),
                      singleLine = true,
                      isError = invalidLatitude,
                      placeholder = { Text("Latitude", color = colors.textMuted) },
                      textStyle = androidx.compose.material3.LocalTextStyle.current.copy(fontSize = 15.sp, color = colors.textWhite),
                      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                      shape = RoundedCornerShape(28.dp),
                      colors = sheetFieldColors(colors)
                  )
                  OutlinedTextField(
                      value = longitudeText,
                      onValueChange = { longitudeText = it; invalidLongitude = false },
                      modifier = Modifier.weight(1f).height(56.dp),
                      singleLine = true,
                      isError = invalidLongitude,
                      placeholder = { Text("Longitude", color = colors.textMuted) },
                      textStyle = androidx.compose.material3.LocalTextStyle.current.copy(fontSize = 15.sp, color = colors.textWhite),
                      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                      shape = RoundedCornerShape(28.dp),
                      colors = sheetFieldColors(colors)
                  )
              }
              Button(
                  onClick = {
                      if (!fetching) {
                          fetching = true
                          scope.launch {
                              val data = safeCall("position lookup", null) {
                                  LocationProvider.requestCurrentLocation(
                                      context = context,
                                      mode = LocationRequestMode.INTERACTIVE,
                                      activity = context.findActivity()
                                  )
                              }
                              fetching = false
                              if (data != null) {
                                  latitudeText = String.format(Locale.US, "%.6f", data.latitude)
                                  longitudeText = String.format(Locale.US, "%.6f", data.longitude)
                                  invalidLatitude = false
                                  invalidLongitude = false
                              }
                          }
                      }
                  },
                  modifier = Modifier.fillMaxWidth().height(48.dp),
                  shape = RoundedCornerShape(12.dp),
                  colors = ButtonDefaults.buttonColors(containerColor = colors.tintSubtle, contentColor = colors.accentGold)
              ) {
                  if (fetching) {
                      CircularProgressIndicator(color = colors.accentGold, modifier = Modifier.size(16.dp))
                  } else {
                      Text("Set your location", fontSize = 14.sp)
                  }
              }
              Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                  Button(
                      onClick = onDismiss,
                      modifier = Modifier.weight(1f).height(48.dp),
                      shape = RoundedCornerShape(24.dp),
                      colors = ButtonDefaults.buttonColors(containerColor = colors.tintSoft, contentColor = colors.textWhite)
                  ) { Text("Cancel", fontSize = 14.sp, fontWeight = FontWeight.Medium) }
                  Button(
                      onClick = { submit() },
                      modifier = Modifier.weight(1f).height(48.dp),
                      shape = RoundedCornerShape(24.dp),
                      colors = ButtonDefaults.buttonColors(containerColor = colors.accentGold, contentColor = colors.textOnAccent)
                  ) { Text("Save", fontSize = 14.sp, fontWeight = FontWeight.Medium) }
              }
          }
      }
  }

@Composable
private fun sheetFieldColors(colors: ThemeColors) = OutlinedTextFieldDefaults.colors(
    cursorColor = colors.accentGold,
    focusedBorderColor = colors.accentGold,
    unfocusedBorderColor = colors.borderSoft,
    focusedContainerColor = colors.cardDark,
    unfocusedContainerColor = colors.cardDark
)

// ============================================================
// HELPERS
// ============================================================

private fun filterKey(filter: String): String = when (filter) {
    FILTER_CUSTOM -> "filter_custom"
    FILTER_DEFAULT -> "filter_default"
    else -> "filter_all"
}

private fun matchesFilter(mosque: MosqueModel, filter: String): Boolean = when (filter) {
    FILTER_CUSTOM -> mosque.isCustom
    FILTER_DEFAULT -> !mosque.isCustom
    else -> true
}

private fun filteredMosques(mosques: List<MosqueModel>, filter: String): List<MosqueModel> =
    if (filter == FILTER_ALL) mosques else mosques.filter { matchesFilter(it, filter) }

/** `4.2 km away`, with the number formatted for the reader's language. */
private fun formatDistance(km: Double, unit: String, language: String): String {
    val number = String.format(Locale.forLanguageTag(language), "%.1f", km)
    return "$number $unit"
}

/** Pack size in megabytes; `MB` is a unit symbol, not a translatable label. */
private fun formatSize(sizeMb: Double): String =
    String.format(Locale.US, "%.1f MB", sizeMb)

/**
 * Run a block, log and swallow non-cancellation failures.
 *
 * The suspend calls below are wrapped by this inline helper so an I/O failure
 * degrades to the caller's fallback instead of crashing the screen — and a
 * coroutine cancellation is still propagated.
 */
private inline fun <T> safeCall(label: String, fallback: T, block: () -> T): T = try {
    block()
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (throwable: Throwable) {
    AppLogger.warn(TAG, "$label failed: ${throwable.message}")
    fallback
}

/** Unwrap the hosting [Activity] for the runtime-permission request path. */
private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun openDirections(context: Context, mosque: MosqueModel) {
    val geo = Uri.parse(
        "geo:${mosque.lat},${mosque.lng}?q=${mosque.lat},${mosque.lng}(" +
            "${Uri.encode(mosque.name)})"
    )
    val opened = runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, geo).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.isSuccess
    if (!opened) {
        runCatching {
            context.startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://maps.google.com/?q=${mosque.lat},${mosque.lng}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

private fun openDialer(context: Context, phone: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

private fun openWebsite(context: Context, url: String) {
    val target = if (url.startsWith("http")) url else "https://$url"
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(target))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
