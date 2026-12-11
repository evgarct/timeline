package com.evgarct.form

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.evgarct.form.core.theme.FormTheme
import com.evgarct.form.core.theme.Ink
import com.evgarct.form.ui.auth.AuthScreen
import com.evgarct.form.ui.components.LoadingSpinner
import com.evgarct.form.ui.shell.LaunchCaptureRequest
import com.evgarct.form.ui.shell.RootScreen
import com.evgarct.form.work.NutritionSyncWorker
import java.util.UUID

sealed class AppSessionState {
    object Restoring : AppSessionState()
    object SignedIn : AppSessionState()
    object SignedOut : AppSessionState()
}

class MainActivity : ComponentActivity() {

    companion object {
        const val ACTION_FOOD_CAPTURE = "com.evgarct.form.ACTION_FOOD_CAPTURE"
    }

    private var pendingCaptureRequest by mutableStateOf<LaunchCaptureRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingCaptureRequest = parseCaptureIntent(intent)

        setContent {
            FormTheme {
                MainContent(
                    launchCaptureRequest = pendingCaptureRequest,
                    onConsumeCaptureRequest = { pendingCaptureRequest = null },
                    onFinishActivity = { finish() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseCaptureIntent(intent)?.let { pendingCaptureRequest = it }
    }

    override fun onStart() {
        super.onStart()
        WorkManager.getInstance(this).enqueueUniqueWork(
            "nutrition-foreground-sync",
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<NutritionSyncWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
        )
    }

    private fun parseCaptureIntent(intent: Intent?): LaunchCaptureRequest? {
        if (intent == null) return null
        return when (intent.action) {
            ACTION_FOOD_CAPTURE -> LaunchCaptureRequest(
                id = UUID.randomUUID().toString(),
                sharedUris = emptyList(),
                finishAfterSubmit = true
            )
            Intent.ACTION_SEND -> {
                if (intent.type?.startsWith("image/") != true) return null
                val uri = getParcelableExtraCompat(intent, Intent.EXTRA_STREAM)
                if (uri != null) {
                    LaunchCaptureRequest(
                        id = UUID.randomUUID().toString(),
                        sharedUris = listOf(uri),
                        finishAfterSubmit = true
                    )
                } else null
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                if (intent.type?.startsWith("image/") != true) return null
                val uris = getParcelableArrayListExtraCompat(intent, Intent.EXTRA_STREAM)
                if (uris.isNotEmpty()) {
                    LaunchCaptureRequest(
                        id = UUID.randomUUID().toString(),
                        sharedUris = uris,
                        finishAfterSubmit = true
                    )
                } else null
            }
            else -> null
        }
    }

    @Suppress("DEPRECATION")
    private fun getParcelableExtraCompat(intent: Intent, key: String): Uri? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, Uri::class.java)
        } else {
            intent.getParcelableExtra(key)
        }

    @Suppress("DEPRECATION")
    private fun getParcelableArrayListExtraCompat(intent: Intent, key: String): List<Uri> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(key, Uri::class.java) ?: emptyList()
        } else {
            intent.getParcelableArrayListExtra<Uri>(key) ?: emptyList()
        }
}

@Composable
fun MainContent(
    launchCaptureRequest: LaunchCaptureRequest?,
    onConsumeCaptureRequest: () -> Unit,
    onFinishActivity: () -> Unit
) {
    val authRepo = FormApp.instance.authRepository
    var sessionState by remember { mutableStateOf<AppSessionState>(AppSessionState.Restoring) }

    LaunchedEffect(Unit) {
        val hasSession = authRepo.hasSession()
        sessionState = if (hasSession) AppSessionState.SignedIn else AppSessionState.SignedOut
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Ink)
    ) {
        when (sessionState) {
            is AppSessionState.Restoring -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LoadingSpinner()
                }
            }
            is AppSessionState.SignedOut -> {
                AuthScreen(
                    onSignedIn = {
                        sessionState = AppSessionState.SignedIn
                    }
                )
            }
            is AppSessionState.SignedIn -> {
                RootScreen(
                    launchCaptureRequest = launchCaptureRequest,
                    onConsumeCaptureRequest = onConsumeCaptureRequest,
                    onFinishActivity = onFinishActivity,
                    onSignOut = {
                        sessionState = AppSessionState.SignedOut
                    }
                )
            }
        }
    }
}
