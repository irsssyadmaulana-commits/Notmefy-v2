package com.notmefy.music

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.notmefy.music.ui.NotmefyApp
import com.notmefy.music.ui.NotmefyViewModel
import com.notmefy.music.worker.CatalogSyncWorker
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        // Schedule automatic periodic background YT Music sync every 30 minutes
        val syncWork = PeriodicWorkRequestBuilder<CatalogSyncWorker>(30, TimeUnit.MINUTES).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "NotmefyAutoCatalogSync",
            ExistingPeriodicWorkPolicy.KEEP,
            syncWork
        )

        setContent {
            val vm: NotmefyViewModel = viewModel()
            NotmefyApp(viewModel = vm)
        }
    }
}
