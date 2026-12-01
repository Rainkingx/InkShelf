package eu.kanade.tachiyomi.ui.source

import android.content.Context
import eu.kanade.tachiyomi.data.preference.InkShelfDataSaver
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Refreshes network-backed Discover shelves periodically even when InkShelf is not open. */
internal class InkShelfDiscoverRefreshWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        if (!InkShelfDataSaver.allowsAutomaticNetwork(applicationContext)) return Result.success()
        val now = System.currentTimeMillis()
        val fresh = listOf(InkShelfDiscoverCache.Section.TRENDING, InkShelfDiscoverCache.Section.NEW_THIS_WEEK)
            .all { section ->
                val updated = InkShelfDiscoverCache.lastUpdatedAt(applicationContext, section)
                updated > 0L && now - updated in 0L until FRESH_MS
            }
        if (fresh) return Result.success()
        // Avoid retry storms when an extension is unavailable or has no results.
        // Existing cached shelves remain intact; the next scheduled run can refresh.
        return try {
            if (BrowseController.refreshDiscoverFeedsInBackground(applicationContext)) Result.success()
            else if (runAttemptCount == 0) Result.retry() else Result.success()
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            if (runAttemptCount == 0) Result.retry() else Result.success()
        }
    }

    companion object {
        private const val UNIQUE_WORK = "inkshelf_discover_background_refresh_v1"
        private const val FRESH_MS = 6L * 60L * 60L * 1000L

        fun schedule(context: Context) {
            val constraints =
                Constraints
                    .Builder()
                    .setRequiredNetworkType(InkShelfDataSaver.networkType())
                    .setRequiresBatteryNotLow(true)
                    .build()

            val request =
                PeriodicWorkRequestBuilder<InkShelfDiscoverRefreshWorker>(6, TimeUnit.HOURS)
                    // Do not compete with the first few minutes after app launch/install.
                    .setInitialDelay(20, TimeUnit.MINUTES)
                    .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .build()

            WorkManager
                .getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(
                    UNIQUE_WORK,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request,
                )
        }
    }
}
