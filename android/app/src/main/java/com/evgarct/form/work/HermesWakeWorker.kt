package com.evgarct.form.work

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.WorkerParameters
import com.evgarct.form.BuildConfig
import com.evgarct.form.FormApp
import com.evgarct.form.data.hermes.HermesClient
import java.util.concurrent.TimeUnit

/**
 * Tells Hermes that a meal photo batch waits for it. This replaces polling from the Hermes side,
 * which kept the Neon database awake around the clock. Hermes answers only inside the Tailscale
 * network, so an unreachable gateway is retried for about 40 minutes; after that the hourly
 * safety run on the Hermes side takes the batch.
 */
class HermesWakeWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val hermes = FormApp.instance.hermesClient
        val jobId = BuildConfig.HERMES_PHOTO_JOB_ID
        if (!hermes.configured || jobId.isBlank()) return Result.success()

        return when (hermes.runJob(jobId)) {
            HermesClient.JobRun.STARTED -> Result.success()
            HermesClient.JobRun.REJECTED -> {
                Log.e(TAG, "Hermes refused to run the meal photo job; check its key and job id")
                Result.failure()
            }
            HermesClient.JobRun.UNREACHABLE ->
                if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val TAG = "HermesWakeWorker"
        private const val UNIQUE_NAME = "hermes-wake-meal-photos"
        private const val MAX_RETRIES = 8

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<HermesWakeWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, WorkRequest.MIN_BACKOFF_MILLIS, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
