package com.siratcompanion.android.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.siratcompanion.android.core.AppLogger
import com.siratcompanion.android.prayer.PrayerReminderService
import com.siratcompanion.android.settings.LocationMode
import com.siratcompanion.android.settings.SettingsHelper
import java.util.concurrent.TimeUnit

/**
 * Refreshes the device location used by prayer calculations.
 *
 * WorkManager's 15-minute interval is a minimum interval. Android may defer an
 * execution for battery optimisation, Doze, or other system scheduling reasons.
 */
class LocationRefreshWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        if (SettingsHelper.getLocationMode() != LocationMode.GPS) {
            AppLogger.debug(TAG, "Skipped: manual location mode is active")
            return Result.success()
        }
        if (!LocationProvider.checkLocationPermission(applicationContext)) {
            AppLogger.debug(TAG, "Skipped: foreground location permission is unavailable")
            return Result.success()
        }
        if (!hasBackgroundLocationAccess(applicationContext)) {
            AppLogger.debug(TAG, "Skipped: background location permission is unavailable")
            return Result.success()
        }
        if (!LocationProvider.isLocationEnabled(applicationContext)) {
            AppLogger.debug(TAG, "Skipped: device location is disabled")
            return Result.success()
        }

        return runCatching {
            val fresh = LocationProvider.fetchLocationData(
                context = applicationContext,
                mode = LocationRequestMode.SILENT
            )
            LocationCache.save(fresh.latitude, fresh.longitude, fresh.cityName)
            // LocationCache bumps LOCATION_VERSION, so mounted prayer UI recomputes.
            // Re-arm alarms as well because stored reminder times are absolute.
            PrayerReminderService.rescheduleAll(applicationContext)
            AppLogger.info(
                TAG,
                "Location refreshed for prayer calculations: ${fresh.cityName}"
            )
            Result.success()
        }.getOrElse { error ->
            AppLogger.warn(TAG, "Location refresh failed: ${error.message}")
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.success()
        }
    }

    private fun hasBackgroundLocationAccess(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    private companion object {
        const val TAG = "LocationRefreshWorker"
        const val MAX_RETRIES = 2
    }
}

object LocationRefreshScheduler {
    private const val UNIQUE_WORK_NAME = "sirat_location_refresh_15_minutes"

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<LocationRefreshWorker>(
            15,
            TimeUnit.MINUTES
        )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}
