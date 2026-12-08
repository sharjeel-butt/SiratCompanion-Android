// app/src/main/java/com/siratcompanion/android/tasbih/TasbihManager.kt

package com.siratcompanion.android.tasbih

import java.time.LocalDate
import java.util.Locale

/** Maximum filled beads drawn in the top half of the bead view. */
const val MAX_TOP_BEADS = 5

/** Maximum outline beads drawn in the bottom half of the bead view. */
const val MAX_BOTTOM_BEADS = 5

/** Rolling history window. Covers a full quarter. */
const val HISTORY_MAX_DAYS = 90

/**
 * Pure state transitions for the Tasbih tracker.
 *
 * Ported 1:1 from `tasbih/TasbihManager.ets`. Every function takes the current
 * list and returns a new list; nothing here touches preferences, the clock
 * beyond [todayKey], or the UI. That is what makes the counter behaviour
 * (day rollover, history window, prayer bindings) testable in isolation.
 *
 * ## Semantics that must not drift
 *
 * - **Live counter vs daily total.** `Dhikr.count` is the live counter shown
 *   in the bead ring; it resets at midnight and on [reset]/[resetAll].
 *   `Dhikr.dailyTotal` is today's running total and is *not* reset by a manual
 *   reset, so "33/33 done today" survives starting a second round.
 * - **Day rollover.** Any mutation first rolls a stale `lastCountDate` into
 *   `history` and zeroes the live counter, so a count made just after midnight
 *   never lands on yesterday's log.
 * - **History window.** [HISTORY_MAX_DAYS] days, trimmed by date key
 *   descending, on every write that changes a dhikr.
 * - **Prayer bindings.** `liveCounts[prayerId]` is the per-prayer counter used
 *   when a tasbih is bound to that prayer; `prayerCompletions[prayerId]` holds
 *   the `YYYY-MM-DD` it was completed on and is cleared when the day changes.
 */
object TasbihManager {

    // ============================================================
    // DATE / IDS / DEFAULTS
    // ============================================================

    /** Today's date key, matching the `ProgressHelper.getDateKey` format. */
    fun todayKey(): String = dateKey(LocalDate.now())

    /** `YYYY-MM-DD` in ASCII digits regardless of the device locale. */
    fun dateKey(date: LocalDate): String = String.format(
        Locale.US,
        "%04d-%02d-%02d",
        date.year,
        date.monthValue,
        date.dayOfMonth
    )

    /** New tasbih/dhikr id in the ArkTS format `id_<epochMillis>_<0..99999>`. */
    fun generateId(): String =
        "id_${System.currentTimeMillis()}_${(Math.random() * 100000).toInt()}"

    /**
     * The three shipped tasbihs: Classic 33, Tahlil 100 and Istighfar.
     *
     * Identical content, order and `createdAt` spacing (now, +1, +2 ms) to the
     * ArkTS defaults, because the seeded ids/keys are what the first-run
     * screens render before the user has created anything.
     */
    fun createDefaults(): List<Tasbih> {
        val today = todayKey()

        val classic = listOf(
            Dhikr(
                id = generateId(),
                arabic = "سُبْحَانَ ٱللَّٰهِ",
                transliteration = "SubhanAllah",
                translation = "Glory be to Allah",
                transliterationKey = "dhikr_subhanallah_translit",
                translationKey = "dhikr_subhanallah_trans",
                target = 33,
                count = 0,
                lastCountDate = today,
                dailyTotal = 0
            ),
            Dhikr(
                id = generateId(),
                arabic = "ٱلْحَمْدُ لِلَّٰهِ",
                transliteration = "Alhamdulillah",
                translation = "All praise is for Allah",
                transliterationKey = "dhikr_alhamdulillah_translit",
                translationKey = "dhikr_alhamdulillah_trans",
                target = 33,
                count = 0,
                lastCountDate = today,
                dailyTotal = 0
            ),
            Dhikr(
                id = generateId(),
                arabic = "ٱللَّٰهُ أَكْبَرُ",
                transliteration = "Allahu Akbar",
                translation = "Allah is the Greatest",
                transliterationKey = "dhikr_allahuakbar_translit",
                translationKey = "dhikr_allahuakbar_trans",
                target = 34,
                count = 0,
                lastCountDate = today,
                dailyTotal = 0
            )
        )
        val tahlil = listOf(
            Dhikr(
                id = generateId(),
                arabic = "لَا إِلَٰهَ إِلَّا ٱللَّٰهُ وَحْدَهُ لَا شَرِيكَ لَهُ، لَهُ ٱلْمُلْكُ وَلَهُ ٱلْحَمْدُ",
                transliteration = "La ilaha illallahu wahdahu la sharika lah",
                translation = "There is no god but Allah, alone, without partner",
                transliterationKey = "dhikr_tahlil_translit",
                translationKey = "dhikr_tahlil_trans",
                target = 100,
                count = 0,
                lastCountDate = today,
                dailyTotal = 0
            )
        )
        val istighfar = listOf(
            Dhikr(
                id = generateId(),
                arabic = "أَسْتَغْفِرُ ٱللَّٰهَ",
                transliteration = "Astaghfirullah",
                translation = "I seek forgiveness from Allah",
                transliterationKey = "dhikr_istighfar_translit",
                translationKey = "dhikr_istighfar_trans",
                target = 100,
                count = 0,
                lastCountDate = today,
                dailyTotal = 0
            )
        )

        val now = System.currentTimeMillis()
        return listOf(
            Tasbih(
                id = generateId(),
                name = "Classic 33",
                nameKey = "tasbih_default_classic_name",
                dhikrs = classic,
                createdAt = now,
                lifetimeCount = 0,
                themePresetId = "amber",
                history = emptyList(),
                boundPrayerIds = emptyList(),
                prayerCompletions = emptyMap()
            ),
            Tasbih(
                id = generateId(),
                name = "Tahlil 100",
                nameKey = "tasbih_default_tahlil_name",
                dhikrs = tahlil,
                createdAt = now + 1,
                lifetimeCount = 0,
                themePresetId = "emerald",
                history = emptyList(),
                boundPrayerIds = emptyList(),
                prayerCompletions = emptyMap()
            ),
            Tasbih(
                id = generateId(),
                name = "Istighfar",
                nameKey = "tasbih_default_istighfar_name",
                dhikrs = istighfar,
                createdAt = now + 2,
                lifetimeCount = 0,
                themePresetId = "pearl",
                history = emptyList(),
                boundPrayerIds = emptyList(),
                prayerCompletions = emptyMap()
            )
        )
    }

    // ============================================================
    // LOOKUPS / VIEW STATE
    // ============================================================

    /** The tasbih with [id], or null. */
    fun findTasbih(tasbihs: List<Tasbih>, id: String): Tasbih? =
        tasbihs.firstOrNull { it.id == id }

    /**
     * The dhikr at [index] inside the active tasbih.
     *
     * The ArkTS original clamped only the upper bound and returned `undefined`
     * for a negative index; here any out-of-range index yields null, which the
     * callers already handle as "no dhikr".
     */
    fun getActiveDhikr(
        tasbihs: List<Tasbih>,
        activeTasbihId: String,
        index: Int
    ): Dhikr? {
        val tasbih = findTasbih(tasbihs, activeTasbihId)
        if (tasbih == null || tasbih.dhikrs.isEmpty()) {
            return null
        }
        val safeIdx = minOf(index, tasbih.dhikrs.size - 1)
        if (safeIdx < 0) {
            return null
        }
        return tasbih.dhikrs[safeIdx]
    }

    /** Bead layout for [dhikr]; the empty view when there is no dhikr. */
    fun computeBeadView(dhikr: Dhikr?): BeadView {
        if (dhikr == null) {
            return BeadView(
                topIds = emptyList(),
                bottomIds = emptyList(),
                isComplete = false,
                topAtCap = false,
                bottomAtCap = false
            )
        }

        val isComplete = dhikr.count >= dhikr.target
        val topCount = minOf(maxOf(0, dhikr.count), MAX_TOP_BEADS)
        val bottomCount = minOf(maxOf(0, dhikr.target - dhikr.count), MAX_BOTTOM_BEADS)

        val topIds = ArrayList<Int>(topCount)
        for (i in 0 until topCount) {
            topIds.add(i)
        }

        val bottomIds = ArrayList<Int>(bottomCount)
        for (i in 0 until bottomCount) {
            bottomIds.add(i)
        }

        return BeadView(
            topIds = topIds,
            bottomIds = bottomIds,
            isComplete = isComplete,
            topAtCap = topCount == MAX_TOP_BEADS,
            bottomAtCap = bottomCount == MAX_BOTTOM_BEADS
        )
    }

    // ============================================================
    // COUNTING
    // ============================================================

    /**
     * Increment the active dhikr.
     *
     * `dailyTotal` is derived from the *pre-increment* value
     * (`dailyTotal ?? count` before rolling into today) plus one, which is what
     * makes the counter correct on the first tap after a day rollover.
     */
    fun increment(
        tasbihs: List<Tasbih>,
        activeId: String,
        dhikrId: String
    ): List<Tasbih> = mutateDhikr(tasbihs, activeId, dhikrId, lifetimeDelta = 1) { d ->
        d.copy(
            count = d.count + 1,
            dailyTotal = (d.dailyTotal ?: d.count) + 1
        )
    }

    /**
     * Decrement the active dhikr.
     *
     * Neither counter goes below zero, and `lifetimeCount` is deliberately not
     * decremented (undoing a tap must not corrupt the lifetime total).
     */
    fun decrement(
        tasbihs: List<Tasbih>,
        activeId: String,
        dhikrId: String
    ): List<Tasbih> = mutateDhikr(tasbihs, activeId, dhikrId, lifetimeDelta = 0) { d ->
        val currentTotal = d.dailyTotal ?: d.count
        d.copy(
            count = if (d.count > 0) d.count - 1 else 0,
            dailyTotal = maxOf(0, currentTotal - 1)
        )
    }

    /**
     * Clear the live counter for one dhikr.
     *
     * Only `count` is reset. `dailyTotal`, `lifetimeCount` and the rolling
     * history are preserved, so a completion logged earlier today is not undone
     * by starting a new round — this is the reset-semantics edge case the
     * original comments call out.
     */
    fun reset(
        tasbihs: List<Tasbih>,
        activeId: String,
        dhikrId: String
    ): List<Tasbih> {
        val today = todayKey()
        return tasbihs.map { t ->
            if (t.id != activeId) {
                t
            } else {
                t.copy(
                    dhikrs = t.dhikrs.map { d ->
                        if (d.id != dhikrId) {
                            d
                        } else {
                            d.copy(
                                count = 0,
                                lastCountDate = today,
                                dailyTotal = d.dailyTotal ?: d.count
                            )
                        }
                    }
                )
            }
        }
    }

    /**
     * Clear every dhikr's live counter within the active tasbih.
     *
     * Same semantics as [reset]: `dailyTotal`, `lifetimeCount` and history are
     * preserved.
     */
    fun resetAll(tasbihs: List<Tasbih>, activeId: String): List<Tasbih> {
        val today = todayKey()
        return tasbihs.map { t ->
            if (t.id != activeId) {
                t
            } else {
                t.copy(
                    dhikrs = t.dhikrs.map { d ->
                        d.copy(
                            count = 0,
                            lastCountDate = today,
                            dailyTotal = d.dailyTotal ?: d.count
                        )
                    }
                )
            }
        }
    }

    // ============================================================
    // TASBIH CRUD
    // ============================================================

    /**
     * Append a new, empty tasbih.
     *
     * An empty [themePresetId] falls back to [TasbihThemes.DEFAULT_PRESET_ID];
     * the explicit [Tasbih.theme] is written as well as the preset id, exactly
     * as the original does for user-created tasbihs.
     */
    fun addTasbih(
        tasbihs: List<Tasbih>,
        name: String,
        themePresetId: String
    ): AddTasbihResult {
        val presetId = if (themePresetId.isNotEmpty()) {
            themePresetId
        } else {
            TasbihThemes.DEFAULT_PRESET_ID
        }
        val newTasbih = Tasbih(
            id = generateId(),
            name = name,
            dhikrs = emptyList(),
            createdAt = System.currentTimeMillis(),
            lifetimeCount = 0,
            theme = TasbihThemes.themeForPreset(presetId),
            themePresetId = presetId,
            history = emptyList(),
            boundPrayerIds = emptyList(),
            prayerCompletions = emptyMap()
        )
        return AddTasbihResult(
            tasbihs = tasbihs + newTasbih,
            newId = newTasbih.id
        )
    }

    /**
     * Rename a tasbih and optionally change its preset.
     *
     * `nameKey` is cleared because a user-entered name has no localization key.
     * An empty [themePresetId] keeps the current preset (defaulting to the
     * app default when the tasbih never had one).
     */
    fun renameTasbih(
        tasbihs: List<Tasbih>,
        id: String,
        name: String,
        themePresetId: String
    ): List<Tasbih> = tasbihs.map { t ->
        if (t.id != id) {
            t
        } else {
            val presetId = if (themePresetId.isNotEmpty()) {
                themePresetId
            } else {
                t.themePresetId ?: TasbihThemes.DEFAULT_PRESET_ID
            }
            t.copy(
                name = name,
                nameKey = null,
                theme = TasbihThemes.themeForPreset(presetId),
                themePresetId = presetId
            )
        }
    }

    /**
     * Apply [fields] to one dhikr.
     *
     * Two deliberate side effects are preserved from the original: the
     * localization keys are dropped (the text is now user-authored) and
     * `liveCounts` is dropped as well, which resets the per-prayer counters for
     * this dhikr. `count`, `lastCountDate` and `dailyTotal` are untouched.
     */
    fun updateDhikr(
        tasbihs: List<Tasbih>,
        activeId: String,
        dhikrId: String,
        fields: DhikrFields
    ): List<Tasbih> = tasbihs.map { t ->
        if (t.id != activeId) {
            t
        } else {
            t.copy(
                dhikrs = t.dhikrs.map { d ->
                    if (d.id != dhikrId) {
                        d
                    } else {
                        d.copy(
                            arabic = fields.arabic,
                            transliteration = fields.transliteration,
                            translation = fields.translation,
                            transliterationKey = null,
                            translationKey = null,
                            target = fields.target,
                            liveCounts = null
                        )
                    }
                }
            )
        }
    }

    /**
     * Point a tasbih at a preset. Also clears [Tasbih.nameKey], matching the
     * original's object literal (it omitted `nameKey`, so the field became
     * `undefined` after a theme change).
     */
    fun setTheme(
        tasbihs: List<Tasbih>,
        id: String,
        themePresetId: String
    ): List<Tasbih> = tasbihs.map { t ->
        if (t.id != id) {
            t
        } else {
            t.copy(
                nameKey = null,
                theme = TasbihThemes.themeForPreset(themePresetId),
                themePresetId = themePresetId
            )
        }
    }

    /** Remove a tasbih; the last remaining tasbih cannot be deleted. */
    fun removeTasbih(tasbihs: List<Tasbih>, id: String): List<Tasbih> {
        if (tasbihs.size <= 1) {
            return tasbihs
        }
        return tasbihs.filter { it.id != id }
    }

    // ============================================================
    // DHIKR CRUD
    // ============================================================

    /** Append a new dhikr (count 0, `dailyTotal` 0, dated today). */
    fun addDhikr(
        tasbihs: List<Tasbih>,
        activeId: String,
        fields: DhikrFields
    ): List<Tasbih> {
        val today = todayKey()
        val newDhikr = Dhikr(
            id = generateId(),
            arabic = fields.arabic,
            transliteration = fields.transliteration,
            translation = fields.translation,
            target = fields.target,
            count = 0,
            lastCountDate = today,
            dailyTotal = 0
        )
        return tasbihs.map { t ->
            if (t.id != activeId) {
                t
            } else {
                // `nameKey` is dropped: the ArkTS literal omitted it here too.
                t.copy(nameKey = null, dhikrs = t.dhikrs + newDhikr)
            }
        }
    }

    /** Remove one dhikr from the active tasbih. */
    fun removeDhikr(
        tasbihs: List<Tasbih>,
        activeId: String,
        dhikrId: String
    ): List<Tasbih> = tasbihs.map { t ->
        if (t.id != activeId) {
            t
        } else {
            // `nameKey` is dropped: the ArkTS literal omitted it here too.
            t.copy(nameKey = null, dhikrs = t.dhikrs.filter { it.id != dhikrId })
        }
    }

    // ============================================================
    // NORMALIZATION — call once at load time
    // ============================================================

    /**
     * Roll any dhikr whose `lastCountDate` is stale into `history` and reset the
     * live counters. Also seeds `dailyTotal` and `lastCountDate` for data
     * written by versions before they existed, clears `liveCounts` on rollover,
     * and clears `prayerCompletions` entries that are not dated today.
     *
     * Returns the *same list instance* when nothing changed, which the storage
     * cache uses to decide whether a save is needed.
     */
    fun rollOverStaleCounts(tasbihs: List<Tasbih>): List<Tasbih> {
        val today = todayKey()
        var anyChanged = false

        val out = tasbihs.map { t ->
            var history = t.history
            var changed = false

            val dhikrs = t.dhikrs.map { d ->
                val lastDate = d.lastCountDate

                // ---- Migration: seed missing fields ----
                if (lastDate == null) {
                    changed = true
                    return@map d.copy(
                        lastCountDate = today,
                        dailyTotal = d.dailyTotal ?: d.count
                    )
                }

                if (d.dailyTotal == null) {
                    changed = true
                    return@map d.copy(dailyTotal = d.count)
                }

                if (lastDate == today) {
                    return@map d
                }

                // ---- Stale: roll the day's total into history, reset ----
                changed = true
                val staleTotal = d.dailyTotal ?: 0
                if (staleTotal > 0) {
                    history = upsertHistory(history, lastDate, d.id, staleTotal)
                }
                d.copy(
                    count = 0,
                    lastCountDate = today,
                    dailyTotal = 0,
                    liveCounts = emptyMap() // <--- CLEARED
                )
            }

            // Check if prayer completions need resetting.
            var needsCompletionReset = false
            if (t.prayerCompletions.isNotEmpty()) {
                for (value in t.prayerCompletions.values) {
                    if (value != today) {
                        needsCompletionReset = true
                        break
                    }
                }
            }

            if (!changed && !needsCompletionReset) {
                t
            } else {
                anyChanged = true
                t.copy(
                    dhikrs = dhikrs,
                    history = trimHistory(history),
                    prayerCompletions = if (needsCompletionReset) {
                        emptyMap() // <--- CLEARED
                    } else {
                        t.prayerCompletions
                    }
                )
            }
        }

        return if (anyChanged) out else tasbihs
    }

    // ============================================================
    // PRAYER BINDING
    // ============================================================

    /** Replace a tasbih's bound prayer ids. */
    fun updateBinding(
        tasbihs: List<Tasbih>,
        id: String,
        prayerIds: List<String>
    ): List<Tasbih> = tasbihs.map { t ->
        if (t.id != id) {
            t
        } else {
            t.copy(boundPrayerIds = prayerIds)
        }
    }

    /**
     * True when every dhikr reached its target for [prayerId] and the tasbih is
     * recorded as completed for that prayer on [dateKey].
     */
    fun isTasbihCompleteForPrayer(
        tasbih: Tasbih,
        prayerId: String,
        dateKey: String
    ): Boolean {
        for (d in tasbih.dhikrs) {
            val count = d.liveCounts?.get(prayerId) ?: 0
            if (count < d.target) {
                return false
            }
        }
        return tasbih.prayerCompletions[prayerId] == dateKey
    }

    /**
     * Record [prayerId] as completed on [dateKey], preserving every other
     * prayer's completion entry.
     */
    fun markPrayerComplete(
        tasbihs: List<Tasbih>,
        id: String,
        prayerId: String,
        dateKey: String
    ): List<Tasbih> = tasbihs.map { t ->
        if (t.id != id) {
            t
        } else {
            val completions = LinkedHashMap<String, String>(t.prayerCompletions)
            completions[prayerId] = dateKey
            t.copy(prayerCompletions = completions)
        }
    }

    /**
     * Index of the first dhikr that has not yet reached its target for today.
     * Returns 0 when:
     *
     * - the tasbih is null or has no dhikrs, or
     * - every dhikr has already reached its target today.
     *
     * (In the "all complete" case index 0 is a reasonable resting point — the
     * user can start a new round from the top.)
     *
     * Completion is evaluated against two possible counters:
     *
     * - **Prayer-bound** (`prayerId` set AND the tasbih lists it in
     *   [Tasbih.boundPrayerIds]): `liveCounts[prayerId]`, so completion is
     *   per-prayer. This matches how the bound-tasbih card and the indicator
     *   decide what is "pending" for a prayer.
     * - **Free tasbih**: `dailyTotal ?? count`, matching the day-rollover logic
     *   in [rollOverStaleCounts].
     *
     * The distinction matters because a prayer-bound tasbih can be "complete for
     * Fajr" but "pending for Dhuhr"; using `dailyTotal` there would collapse the
     * two states and give the wrong answer for both prayers.
     */
    fun findFirstPendingDhikrIndex(
        tasbih: Tasbih?,
        prayerId: String
    ): Int {
        if (tasbih == null || tasbih.dhikrs.isEmpty()) {
            return 0
        }

        val isBound = prayerId.isNotEmpty() &&
            tasbih.boundPrayerIds.contains(prayerId)

        for (i in tasbih.dhikrs.indices) {
            val d = tasbih.dhikrs[i]
            val current = if (isBound) {
                d.liveCounts?.get(prayerId) ?: 0
            } else {
                d.dailyTotal ?: d.count
            }
            if (current < d.target) {
                return i
            }
        }
        return 0
    }

    // ============================================================
    // INTERNAL
    // ============================================================

    /**
     * Shared increment/decrement body: roll the day over, apply [fn], restore the
     * localization keys and `liveCounts` the callback may have dropped, append
     * today's running total to the history log, and adjust `lifetimeCount` by
     * [lifetimeDelta].
     */
    private fun mutateDhikr(
        tasbihs: List<Tasbih>,
        activeId: String,
        dhikrId: String,
        lifetimeDelta: Int,
        fn: (Dhikr) -> Dhikr
    ): List<Tasbih> {
        val today = todayKey()

        return tasbihs.map { t ->
            if (t.id != activeId) {
                return@map t
            }

            var history = t.history
            var dhikrChanged = false

            val updated = t.dhikrs.map { d ->
                if (d.id != dhikrId) {
                    return@map d
                }
                dhikrChanged = true

                // ---- Day rollover before applying the change ----
                var baseDhikr = d
                val lastDate = d.lastCountDate
                if (lastDate != null && lastDate != today) {
                    val dayTotal = d.dailyTotal ?: d.count
                    if (dayTotal > 0) {
                        history = upsertHistory(history, lastDate, d.id, dayTotal)
                    }
                    baseDhikr = d.copy(
                        count = 0,
                        lastCountDate = today,
                        dailyTotal = 0
                    )
                } else if (lastDate == null) {
                    // First touch after upgrade — seed today.
                    baseDhikr = d.copy(
                        lastCountDate = today,
                        dailyTotal = d.dailyTotal ?: d.count
                    )
                }

                val afterFn = fn(baseDhikr)

                // Explicitly reconstruct the object to guarantee we don't lose
                // liveCounts or translation keys if fn() dropped them.
                val finalDhikr = afterFn.copy(
                    transliterationKey = afterFn.transliterationKey
                        ?: baseDhikr.transliterationKey,
                    translationKey = afterFn.translationKey
                        ?: baseDhikr.translationKey,
                    liveCounts = baseDhikr.liveCounts // <--- Forcefully restore
                )

                // ---- Record the day's running total ----
                val dayTotal = finalDhikr.dailyTotal ?: finalDhikr.count
                history = upsertHistory(history, today, finalDhikr.id, dayTotal)

                finalDhikr
            }

            if (!dhikrChanged) {
                return@map t
            }

            t.copy(
                // The ArkTS literal omitted `nameKey`, so counting drops the
                // localized name until the next cold load re-derives it.
                nameKey = null,
                dhikrs = updated,
                lifetimeCount = t.lifetimeCount + lifetimeDelta,
                history = trimHistory(history)
            )
        }
    }

    /** Replace-or-append one dhikr's count inside the log for [dateKey]. */
    private fun upsertHistory(
        history: List<TasbihDayLog>,
        dateKey: String,
        dhikrId: String,
        count: Int
    ): List<TasbihDayLog> {
        val out = ArrayList<TasbihDayLog>(history.size + 1)
        var found = false

        for (log in history) {
            if (log.dateKey != dateKey) {
                out.add(log)
                continue
            }
            var dhikrFound = false
            val updated = ArrayList<DhikrDayCount>(log.dhikrCounts.size + 1)
            for (dc in log.dhikrCounts) {
                if (dc.dhikrId == dhikrId) {
                    dhikrFound = true
                    updated.add(DhikrDayCount(dhikrId = dhikrId, count = count))
                } else {
                    updated.add(dc)
                }
            }
            if (!dhikrFound) {
                updated.add(DhikrDayCount(dhikrId = dhikrId, count = count))
            }
            out.add(TasbihDayLog(dateKey = dateKey, dhikrCounts = updated))
            found = true
        }

        if (!found) {
            out.add(
                TasbihDayLog(
                    dateKey = dateKey,
                    dhikrCounts = listOf(DhikrDayCount(dhikrId = dhikrId, count = count))
                )
            )
        }
        return out
    }

    /**
     * Keep the newest [HISTORY_MAX_DAYS] date keys: sort by date key descending
     * and drop the tail. A log that already fits is returned untouched.
     */
    private fun trimHistory(history: List<TasbihDayLog>): List<TasbihDayLog> {
        if (history.size <= HISTORY_MAX_DAYS) {
            return history
        }
        return history
            .sortedByDescending { it.dateKey }
            .take(HISTORY_MAX_DAYS)
    }
}
