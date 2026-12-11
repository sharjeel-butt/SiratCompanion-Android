package com.siratcompanion.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import java.time.LocalDate
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.siratcompanion.android.R
import com.siratcompanion.android.core.AppState
import com.siratcompanion.android.core.Breakpoints
import com.siratcompanion.android.core.StorageKeys
import com.siratcompanion.android.core.currentBreakpoint
import com.siratcompanion.android.data.prefs.PreferencesHelper
import com.siratcompanion.android.i18n.LocalStrings
import com.siratcompanion.android.notifications.NotificationService
import com.siratcompanion.android.ui.screens.AdvancedCalculationScreen
import com.siratcompanion.android.ui.screens.CalendarScreen
import com.siratcompanion.android.ui.screens.CustomizeScreen
import com.siratcompanion.android.ui.screens.DuasScreen
import com.siratcompanion.android.ui.screens.HadithBrowseScreen
import com.siratcompanion.android.ui.screens.HadithDetailsScreen
import com.siratcompanion.android.ui.screens.HadithHomeScreen
import com.siratcompanion.android.ui.screens.HomeScreen
import com.siratcompanion.android.ui.screens.LicensesScreen
import com.siratcompanion.android.ui.screens.MosqueFinderScreen
import com.siratcompanion.android.ui.screens.NotificationCenterScreen
import com.siratcompanion.android.ui.screens.PrayersScreen
import com.siratcompanion.android.ui.screens.PrayerProgressScreen
import com.siratcompanion.android.ui.screens.PrivacyPolicyScreen
import com.siratcompanion.android.ui.screens.TasbihProgressDetailsScreen
import com.siratcompanion.android.ui.screens.QiblaScreen
import com.siratcompanion.android.ui.screens.QuranScreen
import com.siratcompanion.android.ui.screens.QuranExplorerScreen
import com.siratcompanion.android.ui.screens.QuranCollectionScreen
import com.siratcompanion.android.ui.screens.RamadanScreen
import com.siratcompanion.android.ui.screens.RecitationsScreen
import com.siratcompanion.android.ui.screens.SettingsScreen
import com.siratcompanion.android.ui.screens.SurahDetailsScreen
import com.siratcompanion.android.ui.screens.TasbihScreen
import com.siratcompanion.android.ui.theme.LocalThemeColors

/**
 * The five-tab root plus the routed secondary pages, ported from
 * `pages/MainTabs.ets`.
 *
 * The HarmonyOS build hosts the five primary screens in a native `Tabs`
 * container (for the HarmonyOS-7 immersive material) and routes everything else
 * with `router.pushUrl`. Android has no such host constraint, so both live in one
 * navigation graph: the bottom bar is shown only for the five tab destinations,
 * and every secondary page gets a back affordance. That keeps a single back stack
 * and lets a widget or notification deep-link land on a tab without inventing a
 * second navigation system.
 */
private data class Tab(
    val id: String,
    val labelKey: String,
    val iconRes: Int
)

private val TABS = listOf(
    Tab("home", "tab_home", R.drawable.tab_home),
    Tab("prayers", "tab_prayers", R.drawable.tab_prayers),
    Tab("calendar", "tab_calendar", R.drawable.tab_calendar),
    Tab("qibla", "tab_compass", R.drawable.tab_compass),
    Tab("tasbih", "tab_tasbih", R.drawable.tab_tasbih)
)

@Composable
fun MainTabs(onExit: () -> Unit = {}) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    val navController = rememberNavController()
      var targetCalendarDate by remember { mutableStateOf<LocalDate?>(null) }
      var targetTasbihPrayer by remember { mutableStateOf<String?>(null) }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val isTabRoute = TABS.any { it.id == currentRoute }
    val breakpoint = currentBreakpoint()
    val useNavigationRail = Breakpoints.isTablet(breakpoint)
    val prayerStateVersion = AppState.version(StorageKeys.PRAYER_STATE_VERSION)
    val preferencesRevision = PreferencesHelper.revision
    val notificationCount = remember(currentRoute, prayerStateVersion, preferencesRevision) {
        runCatching { NotificationService.getUnreadCount() }.getOrDefault(0)
    }

    LaunchedEffect(breakpoint) {
        AppState.setBreakpoint(breakpoint)
    }
    fun navigateToPrimaryTab(route: String) {
        // Every primary-tab click first returns to the fixed Home root. This avoids
        // restoring a saved stack whose top can still be Tasbih after a Home-card
        // deep link. Home itself needs no new destination after the pop.
        navController.popBackStack(route = "home", inclusive = false)
        if (route != "home") {
            navController.navigate(route) {
                launchSingleTop = true
            }
        }
        AppState.tickTabRefresh()
    }

    // A widget or notification may ask for a specific tab. Consume the request
    // once so a recomposition cannot yank the user back.
    val targetTab = AppState.navTargetTab
    LaunchedEffect(targetTab) {
        val route = canonicalTabId(targetTab)
        if (route != null) {
            if (route != currentRoute) {
                if (TABS.any { it.id == route }) {
                    navigateToPrimaryTab(route)
                } else {
                    navController.popBackStack(route = "home", inclusive = false)
                    navController.navigate(route) { launchSingleTop = true }
                    AppState.tickTabRefresh()
                }
            }
            AppState.setNavTargetTab("")
        }
    }

    Scaffold(
        containerColor = colors.primaryGreen,
        floatingActionButton = {
            if (isTabRoute && !useNavigationRail) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 2.dp)
                        .shadow(18.dp, RoundedCornerShape(40.dp), clip = false)
                        .clip(RoundedCornerShape(40.dp))
                        .background(colors.cardDark.copy(alpha = 0.80f))
                        .border(1.dp, colors.borderSoft, RoundedCornerShape(40.dp))
                        .testTag("floating_primary_navigation_bar")
                ) {
                    NavigationBar(
                        modifier = Modifier.height(92.dp),
                        containerColor = Color.Transparent,
                        tonalElevation = 0.dp,
                        windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)
                    ) {
                        TABS.forEach { tab ->
                            val selected = backStackEntry?.destination?.hierarchy
                                ?.any { it.route == tab.id } == true
                            NavigationBarItem(
                                modifier = Modifier.height(82.dp),
                                selected = selected,
                                onClick = {
                                    if (!selected) {
                                        navigateToPrimaryTab(tab.id)
                                    }
                                },
                                icon = {
                                    Icon(
                                        painter = painterResource(tab.iconRes),
                                        contentDescription = strings.t(tab.labelKey),
                                        tint = if (selected) Color(0xFF18B85A) else Color(0xFF7C7F83),
                                        modifier = Modifier.size(27.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = strings.t(tab.labelKey),
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) Color(0xFF18B85A) else Color(0xFF7C7F83),
                                        maxLines = 2,
                                        lineHeight = 13.sp,
                                        textAlign = TextAlign.Center,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                alwaysShowLabel = true,
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = Color.Transparent
                                )
                            )
                        }
                    }
                }
            }
        },
        floatingActionButtonPosition = FabPosition.Center
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.primaryGreen)
                .padding(innerPadding)
        ) {
            if (isTabRoute && useNavigationRail) {
                NavigationRail(
                    modifier = Modifier.widthIn(min = 80.dp).testTag("primary_navigation_rail"),
                    containerColor = colors.cardDark
                ) {
                    TABS.forEach { tab ->
                        val selected = backStackEntry?.destination?.hierarchy
                            ?.any { it.route == tab.id } == true
                        NavigationRailItem(
                            selected = selected,
                            onClick = {
                                if (!selected) {
                                    navigateToPrimaryTab(tab.id)
                                    AppState.tickTabRefresh()
                                }
                            },
                            modifier = Modifier.testTag("rail_nav_${tab.id}"),
                            icon = {
                                Icon(
                                    painter = painterResource(tab.iconRes),
                                    contentDescription = strings.t(tab.labelKey),
                                    tint = if (selected) colors.accentGold else colors.textMuted,
                                    modifier = Modifier.size(24.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = strings.t(tab.labelKey),
                                    fontSize = 10.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) colors.accentGold else colors.textMuted,
                                    maxLines = 2,
                                    lineHeight = 11.sp,
                                    textAlign = TextAlign.Center,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            alwaysShowLabel = true
                        )
                    }
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .background(colors.primaryGreen)
            ) {
                if (isTabRoute) {
                    MainTabsTitleBar(
                        title = strings.t(TABS.first { it.id == currentRoute }.labelKey),
                        isRtl = strings.isRtl,
                        notificationCount = notificationCount,
                        onNotifications = { navController.navigate("notifications") },
                        onCustomize = { navController.navigate("customize") },
                        onSettings = { navController.navigate("settings") },
                        onExit = onExit
                    )
                }
                NavHost(
                    navController = navController,
                    startDestination = "home",
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .background(colors.primaryGreen)
                        .testTag("main_navigation_host")
                ) {
                    // ---------------- primary tabs ----------------
                    composable("home") {
                        HomeScreen(onNavigate = { route ->
                              when {
                                  route.startsWith("calendar-date/") -> {
                                      targetCalendarDate = runCatching {
                                          LocalDate.parse(route.removePrefix("calendar-date/"))
                                      }.getOrNull()
                                      if (targetCalendarDate != null) navigateToPrimaryTab("calendar")
                                  }
                                  route == "tasbih" -> {
                                      targetTasbihPrayer = null
                                      navigateToPrimaryTab("tasbih")
                                  }
                                  else -> navController.navigate(route)
                              }
                          })
                    }
                    composable("prayers") {
                          PrayersScreen(onNavigate = { route ->
                                when {
                                    route.startsWith("tasbih/") -> {
                                        targetTasbihPrayer = route.removePrefix("tasbih/").takeIf { it.isNotBlank() }
                                        navigateToPrimaryTab("tasbih")
                                    }
                                    route == "settings" -> navController.navigate("settings/prayer-times")
                                    else -> navController.navigate(route)
                                }
                            })
                      }
                    composable("calendar") {
                          CalendarScreen(
                              targetGregorianDate = targetCalendarDate,
                              onTargetConsumed = { targetCalendarDate = null }
                          )
                      }
                    composable("qibla") { QiblaScreen() }
                    composable("tasbih") { TasbihScreen(initialPrayer = targetTasbihPrayer) }
                    composable(
                        route = "tasbih/{prayer}",
                        arguments = listOf(navArgument("prayer") { type = NavType.StringType })
                    ) { entry -> TasbihScreen(initialPrayer = entry.arguments?.getString("prayer")) }

                    // ---------------- routed pages ----------------
                    composable("quran") {
                        SecondaryPage("quran_full_title", onBack = { navController.popBackStack() }) {
                            QuranScreen(onOpenSurah = { id -> navController.navigate("surah/$id") }, onOpenExplorer = { navController.navigate("quran-explorer") })
                        }
                    }
                    composable("quran-explorer") {
                        SecondaryPage("quran_explorer", onBack = { navController.popBackStack() }) {
                            QuranExplorerScreen(
                                  onOpenCollection = { id -> navController.navigate("quran_collection/collection/$id") },
                                  onOpenProphet = { id -> navController.navigate("quran_collection/prophet/$id") }
                              )
                        }
                    }
                      composable(
                          route = "quran_collection/{collectionId}",
                          arguments = listOf(navArgument("collectionId") { type = NavType.StringType })
                      ) { entry ->
                          val collectionId = entry.arguments?.getString("collectionId").orEmpty()
                          SecondaryPage("quran_explorer", onBack = { navController.popBackStack() }) {
                              QuranCollectionScreen(collectionId = collectionId, onOpenQuranReference = { surahId, ayah -> navController.navigate("surah/$surahId?ayah=$ayah") })
                          }
                      }
                      composable(
                          route = "quran_collection/{kind}/{collectionId}",
                          arguments = listOf(
                              navArgument("kind") { type = NavType.StringType },
                              navArgument("collectionId") { type = NavType.StringType }
                          )
                      ) { entry ->
                          val kind = entry.arguments?.getString("kind").orEmpty()
                          val collectionId = entry.arguments?.getString("collectionId").orEmpty()
                            val collectionTitleKey = when {
                                kind == "prophet" -> "prophetic_duas"
                                collectionId == "rabbana" -> "rabbana_title"
                                else -> "quran_explorer"
                            }
                          SecondaryPage(collectionTitleKey, onBack = { navController.popBackStack() }) {
                              QuranCollectionScreen(
                                  collectionId = collectionId,
                                  isProphet = kind == "prophet",
                                  onOpenQuranReference = { surahId, ayah -> navController.navigate("surah/$surahId?ayah=$ayah") }
                              )
                          }
                      }
composable(
                        route = "surah/{surahId}?ayah={ayah}",
                        arguments = listOf(
                            navArgument("surahId") { type = NavType.IntType },
                            navArgument("ayah") { type = NavType.IntType; defaultValue = 1 }
                        )
                    ) { entry ->
                        val surahId = entry.arguments?.getInt("surahId") ?: 1
                        val initialAyah = entry.arguments?.getInt("ayah") ?: 1
                        var surahTitle by remember(surahId) { mutableStateOf("") }
                        SecondaryPage(
                            titleKey = "quran_full_title",
                            title = surahTitle,
                            showTitle = false,
                            onBack = { navController.popBackStack() }
                        ) {
                            SurahDetailsScreen(
                                surahId = surahId,
                                initialAyah = initialAyah,
                                onTitleChange = { surahTitle = it }
                            )
                        }
                    }
                    composable("recitations") {
                        SecondaryPage("surah_recommendations", onBack = { navController.popBackStack() }) {
                            RecitationsScreen(
                                onOpenRecitation = { surahId, startAyah ->
                                    navController.navigate("surah/$surahId?ayah=$startAyah")
                                }
                            )
                        }
                    }
                    composable("duas") {
                        SecondaryPage("duas", onBack = { navController.popBackStack() }) {
                            DuasScreen(
                                onOpenQuranReference = { surahId, ayah -> navController.navigate("surah/$surahId?ayah=$ayah") },
                                onOpenHadithReference = { hadithId -> navController.navigate("hadith_details/$hadithId") }
                            )
                        }
                    }
                    composable(
                        route = "duas/{prayer}",
                        arguments = listOf(navArgument("prayer") { type = NavType.StringType })
                    ) { entry ->
                        SecondaryPage("duas", onBack = { navController.popBackStack() }) {
                            DuasScreen(
                                initialPrayer = entry.arguments?.getString("prayer"),
                                onOpenQuranReference = { surahId, ayah -> navController.navigate("surah/$surahId?ayah=$ayah") },
                                onOpenHadithReference = { hadithId -> navController.navigate("hadith_details/$hadithId") }
                            )
                        }
                    }
                    composable("hadith") {
                        SecondaryPage("hadith_title", onBack = { navController.popBackStack() }) {
                            HadithHomeScreen(
                                onOpenCollection = { id -> navController.navigate("hadith_collection/$id") },
                                onOpenHadith = { id -> navController.navigate("hadith_details/$id") }
                            )
                        }
                    }
                    composable(
                        route = "hadith_collection/{collectionId}",
                        arguments = listOf(navArgument("collectionId") { type = NavType.StringType })
                    ) { entry ->
                        val collectionId = entry.arguments?.getString("collectionId").orEmpty()
                        SecondaryPage("hadith_title", onBack = { navController.popBackStack() }) {
                            HadithBrowseScreen(
                                collectionId = collectionId,
                                onOpenHadith = { id -> navController.navigate("hadith_details/$id") }
                            )
                        }
                    }
                    composable(
                        route = "hadith_details/{hadithId}",
                        arguments = listOf(navArgument("hadithId") { type = NavType.StringType })
                    ) { entry ->
                        val hadithId = entry.arguments?.getString("hadithId").orEmpty()
                        SecondaryPage("hadith_title", onBack = { navController.popBackStack() }) {
                            HadithDetailsScreen(hadithId = hadithId)
                        }
                    }
                    composable("mosques") {
                        SecondaryPage("mosque_finder_title", onBack = { navController.popBackStack() }) {
                            MosqueFinderScreen()
                        }
                    }
                    composable(
                        route = "ramadan/{section}",
                        arguments = listOf(navArgument("section") { type = NavType.StringType })
                    ) { entry ->
                        val section = entry.arguments?.getString("section")
                        SecondaryPage("title_ramadan_details", onBack = { navController.popBackStack() }) {
                            RamadanScreen(initialSection = section)
                        }
                    }
                    composable("ramadan") {
                        SecondaryPage("title_ramadan_details", onBack = { navController.popBackStack() }) {
                            RamadanScreen()
                        }
                    }
                    composable("notifications") {
                        SecondaryPage("title_notifications", onBack = { navController.popBackStack() }) {
                            NotificationCenterScreen(
                                onOpenPrayer = {
                                    navController.navigate("prayers") {
                                        popUpTo(navController.graph.startDestinationId) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            )
                        }
                    }
            composable("settings") {
                        SecondaryPage("title_settings", onBack = { navController.popBackStack() }) {
                            SettingsScreen(onNavigate = { route -> navController.navigate(route) })
                        }
                    }
                                          composable("settings/prayer-times") {
                          SecondaryPage("title_settings", onBack = { navController.popBackStack() }) {
                              SettingsScreen(onNavigate = { route -> navController.navigate(route) }, initialCategory = "Prayer Times")
                          }
                      }
composable("progress") {
                        SecondaryPage("title_prayer_details", onBack = { navController.popBackStack() }) { PrayerProgressScreen() }
                    }
                    composable("prayer-progress") {
                        SecondaryPage("title_prayer_details", onBack = { navController.popBackStack() }) { PrayerProgressScreen() }
                    }
                    composable("tasbih-progress") {
                        SecondaryPage("title_tasbih_details", onBack = { navController.popBackStack() }) { TasbihProgressDetailsScreen() }
                    }
                    composable("advanced-calculation") {
                        SecondaryPage("category_prayer_times", onBack = { navController.popBackStack() }) { AdvancedCalculationScreen() }
                    }
                    composable("customize") {
                        SecondaryPage("category_ui_customization", onBack = { navController.popBackStack() }) { CustomizeScreen() }
                    }
                    composable("licenses") {
                        SecondaryPage(
                            titleKey = "licenses_title",
                            title = "Licenses",
                            onBack = { navController.popBackStack() }
                        ) {
                            LicensesScreen()
                        }
                    }
                    composable("privacy") {
                        SecondaryPage(
                            titleKey = "privacy_title",
                            title = "Privacy Policy",
                            onBack = { navController.popBackStack() }
                        ) {
                            PrivacyPolicyScreen()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MainTabsTitleBar(
    title: String,
    isRtl: Boolean,
    notificationCount: Int,
    onNotifications: () -> Unit,
    onCustomize: () -> Unit,
    onSettings: () -> Unit,
    onExit: () -> Unit
) {
    val colors = LocalThemeColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.primaryGreen)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(
                    start = if (isRtl) 12.dp else 16.dp,
                    end = if (isRtl) 16.dp else 12.dp
                )
                .testTag("main_tabs_title_bar"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = colors.textWhite,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NotificationButton(
                    count = notificationCount,
                    isRtl = isRtl,
                    onClick = onNotifications
                )
                HamburgerButton(
                    isRtl = isRtl,
                    onCustomize = onCustomize,
                    onSettings = onSettings,
                    onExit = onExit
                )
            }
        }
    }
}

@Composable
private fun NotificationButton(
    count: Int,
    isRtl: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    Box(
        modifier = Modifier
            .size(44.dp)
            .testTag("notification_button")
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.fillMaxSize().background(colors.tintSoft, CircleShape)
                .border(1.dp, colors.borderSoft, CircleShape)
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_bell),
                contentDescription = strings.t("title_notifications"),
                tint = colors.textWhite,
                modifier = Modifier.size(22.dp)
            )
        }
        if (count > 0) {
            Text(
                text = if (count > 99) "99+" else count.toString(),
                color = Color.White,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.align(Alignment.TopEnd)
                    .background(Color(0xFFE53935), androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                    .padding(horizontal = 4.dp)
                    .testTag("notification_badge")
            )
        }
    }
}

@Composable
private fun HamburgerButton(
    isRtl: Boolean,
    onCustomize: () -> Unit,
    onSettings: () -> Unit,
    onExit: () -> Unit
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    var expanded by remember { mutableStateOf(false) }
    var confirmExit by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = !expanded },
            modifier = Modifier
                .size(44.dp)
                .background(colors.tintSoft, CircleShape)
                .border(1.dp, colors.borderSoft, CircleShape)
                .testTag("hamburger_menu_button")
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_menu),
                contentDescription = strings.t("menu"),
                tint = colors.textWhite,
                modifier = Modifier.size(22.dp)
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(colors.cardDark)
        ) {
            HamburgerMenuItem(
                iconRes = R.drawable.ic_menu_customize,
                label = strings.t("title_customize"),
                isRtl = isRtl
            ) { expanded = false; onCustomize() }
            HamburgerMenuItem(
                iconRes = R.drawable.ic_menu_settings,
                label = strings.t("title_settings"),
                isRtl = isRtl
            ) { expanded = false; onSettings() }
            HamburgerMenuItem(
                iconRes = R.drawable.ic_menu_exit,
                label = strings.t("exit"),
                isRtl = isRtl,
                flipIconInRtl = true
            ) { expanded = false; confirmExit = true }
        }
        if (confirmExit) AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text(strings.t("exit")) },
            text = { Text("Are you sure you want to exit Sirat Companion?") },
            dismissButton = { TextButton(onClick={confirmExit=false}) { Text("No") } },
            confirmButton = { Button(onClick={confirmExit=false;onExit()}) { Text("Yes") } }
        )
    }
}

@Composable
private fun HamburgerMenuItem(
    iconRes: Int,
    label: String,
    isRtl: Boolean,
    flipIconInRtl: Boolean = false,
    onClick: () -> Unit
) {
    val colors = LocalThemeColors.current
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                color = colors.textWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        },
        leadingIcon = {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = colors.accentGold,
                modifier = Modifier
                    .size(20.dp)
                    .then(if (flipIconInRtl && isRtl) Modifier.rotate(180f) else Modifier)
            )
        },
        onClick = onClick,
        modifier = Modifier
            .widthIn(min = 160.dp)
            .padding(horizontal = 4.dp)
            .testTag("hamburger_menu_item")
    )
}

private fun canonicalTabId(target: String): String? = when (target) {
    "home", "prayers", "calendar", "qibla", "tasbih",
    "quran", "hadith", "recitations", "duas" -> target
    "compass" -> "qibla"
    else -> null
}

/**
 * Chrome for a routed page: a back arrow and a title, above the page content.
 *
 * The HarmonyOS pages each carried their own header (`PageHeader` /
 * `CategoryHeader`); centralising the back affordance here keeps every routed
 * page reachable with one consistent gesture.
 */
@Composable
private fun SecondaryPage(
    titleKey: String,
    onBack: () -> Unit,
    title: String = "",
    showTitle: Boolean = true,
    content: @Composable () -> Unit
) {
    val colors = LocalThemeColors.current
    val strings = LocalStrings.current
    if (!showTitle) {
        Box(Modifier.fillMaxSize().background(colors.primaryGreen)) {
            Box(Modifier.fillMaxSize().testTag("secondary_page_content")) { content() }
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .padding(start = 4.dp, top = 10.dp)
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                    .align(Alignment.TopStart)
                    .testTag("secondary_page_back")
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_left),
                    contentDescription = strings.t("back"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    } else {
        Column(Modifier.fillMaxSize().background(colors.primaryGreen)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(40.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                        .testTag("secondary_page_back")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_left),
                        contentDescription = strings.t("back"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    text = title.ifBlank { strings.t(titleKey) },
                    color = colors.textWhite,
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Box(Modifier.fillMaxSize().testTag("secondary_page_content")) { content() }
        }
    }
}
