package com.notmefy.music.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.notmefy.music.data.CookieVault
import com.notmefy.music.data.InnerTubeClient

class CatalogSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            val vault = CookieVault(applicationContext)
            val client = InnerTubeClient(vault)
            val shelves = client.fetchAutoHomeAndCharts()
            if (shelves.isNotEmpty()) Result.success() else Result.retry()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
