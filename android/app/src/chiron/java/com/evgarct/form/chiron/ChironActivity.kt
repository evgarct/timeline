package com.evgarct.form.chiron

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.lifecycle.viewmodel.compose.viewModel
import com.evgarct.form.FormApp
import com.evgarct.form.R
import com.evgarct.form.core.network.SessionExpiredException
import com.evgarct.form.data.models.*
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

internal fun Context.localized(): Context {
    val code = settings.getString("locale", null) ?: return this
    return createConfigurationContext(
        android.content.res.Configuration(resources.configuration).apply {
            setLocale(Locale.forLanguageTag(code))
        }
    )
}

internal data class Launch(
    val destination: String?,
    val meal: MealType? = null,
    val photos: List<Uri> = emptyList(),
    val date: LocalDate? = null,
)

internal val Context.settings
    get() = getSharedPreferences("chiron", Context.MODE_PRIVATE)

class ChironActivity : ComponentActivity() {
    private var request by mutableStateOf<Launch?>(null)

    override fun attachBaseContext(base: Context) {
        val locale =
            Locale.forLanguageTag(
                base.settings.getString("locale", null)
                    ?: base.resources.configuration.locales[0].toLanguageTag()
            )
        Locale.setDefault(locale)
        super.attachBaseContext(
            base.createConfigurationContext(
                android.content.res.Configuration(base.resources.configuration).apply {
                    setLocale(locale)
                }
            )
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) request = parse(intent)
        setContent {
            ChironTheme {
                var user by remember { mutableStateOf(settings.getString("profile", null)) }
                var restoring by remember { mutableStateOf(user == null) }
                suspend fun restore(): Boolean {
                    val api = FormApp.instance.apiClient
                    var accountId: String? = null
                    val profile =
                        try {
                            val result =
                                api.json.parseToJsonElement(api.get("api/auth/get-session"))
                            val data = (result as? JsonObject)?.get("user") as? JsonObject
                            accountId = data?.get("id")?.jsonPrimitive?.contentOrNull
                            data?.get("name")?.jsonPrimitive?.contentOrNull?.takeIf {
                                it.isNotBlank()
                            }
                                ?: data
                                    ?.get("email")
                                    ?.jsonPrimitive
                                    ?.contentOrNull
                                    ?.substringBefore('@')
                        } catch (_: SessionExpiredException) {
                            null
                        } catch (_: java.io.IOException) {
                            settings.getString("profile", null)
                        } catch (_: kotlinx.coroutines.CancellationException) {
                            return false
                        } catch (_: Exception) {
                            settings.getString("profile", null)
                        }
                    val previous = settings.getString("account", null)
                    if (profile == null) {
                        // Preserve the private outbox across an expired session. Resume only as its
                        // owner.
                        FormApp.instance.cookieJar.clear()
                        if (settings.contains("profile")) viewModelStore.clear()
                        settings.edit().remove("profile").apply()
                    } else {
                        if (previous != null && accountId != null && previous != accountId) {
                            FormApp.instance.authRepository.signOut()
                            settings.edit().remove("profile").apply()
                            user = null
                            restoring = false
                            return false
                        }
                        settings
                            .edit()
                            .putString("profile", profile)
                            .putString("account", accountId ?: previous)
                            .apply()
                    }
                    user = profile
                    restoring = false
                    return profile != null
                }
                LaunchedEffect(Unit) { restore() }
                Box(Modifier.fillMaxSize().background(base)) {
                    val account = user
                    when {
                        restoring -> Aura(AuraState.MORNING)
                        account == null -> Login { restore() }
                        else -> {
                            val hub: Hub = viewModel()
                            ChironRoot(hub, account, request, { request = null }) {
                                clearLocalSession()
                                viewModelStore.clear()
                                user = null
                                request = null
                            }
                        }
                    }
                }
            }
        }
    }

    private fun clearLocalSession() {
        val app = FormApp.instance
        app.cookieJar.clear()
        app.nutritionCache.clear()
        app.activityCache.clear()
        getSharedPreferences("form_preferences", MODE_PRIVATE).edit().clear().apply()
        val lang = settings.getString("locale", null)
        settings.edit().clear().putString("locale", lang).apply()
        android.app.NotificationManager::class.java.let { getSystemService(it).cancelAll() }
        androidx.work.WorkManager.getInstance(this).cancelAllWorkByTag("chiron")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        request = parse(intent)
    }

    @Suppress("DEPRECATION")
    private fun parse(intent: Intent): Launch? {
        val uri = intent.data
        if (intent.action == Intent.ACTION_VIEW && uri?.scheme == "chiron" && uri.isHierarchical) {
            return Launch(
                uri.host,
                MealType.entries.find { it.name.equals(uri.getQueryParameter("meal"), true) },
                date =
                    runCatching { LocalDate.parse(uri.getQueryParameter("date")) }
                        .getOrNull()
                        ?.coerceAtMost(LocalDate.now()),
            )
        }
        if (intent.type?.startsWith("image/") == true) {
            val photos =
                when (intent.action) {
                        Intent.ACTION_SEND ->
                            listOfNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
                        Intent.ACTION_SEND_MULTIPLE ->
                            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                        else -> emptyList()
                    }
                    .filter {
                        it.scheme == "content" && it.authority != "$packageName.fileprovider"
                    }
                    .take(10)
            if (photos.isNotEmpty()) return Launch("camera", photos = photos)
        }
        return if (settings.getBoolean("cameraStart", false)) Launch("camera") else null
    }
}

@Composable
private fun Login(onSignedIn: suspend () -> Boolean) {
    var email by rememberSaveable { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var sent by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val repo = FormApp.instance.authRepository
    Aura(AuraState.MORNING)
    Column(
        Modifier.fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(26.dp),
        verticalArrangement = Arrangement.spacedBy(17.dp, Alignment.CenterVertically),
    ) {
        Icon(
            painterResource(R.drawable.ic_stat_chiron),
            null,
            Modifier.size(58.dp).background(glass, Squircle).padding(12.dp),
        )
        Text(
            str(R.string.app_name),
            fontFamily = serif,
            fontSize = 56.sp,
            lineHeight = 60.sp,
            letterSpacing = (-2).sp,
        )
        Text(str(if (sent) R.string.auth_code_intro else R.string.ch_otp), color = muted)
        OutlinedTextField(
            if (sent) code else email,
            {
                if (sent) code = it.filter(Char::isDigit).take(10) else email = it
                error = 0
            },
            Modifier.fillMaxWidth(),
            enabled = !busy,
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            label = { Text(str(if (sent) R.string.auth_code else R.string.auth_email)) },
            keyboardOptions =
                KeyboardOptions(
                    keyboardType = if (sent) KeyboardType.Number else KeyboardType.Email
                ),
        )
        if (error != 0) Text(str(error), color = MaterialTheme.colorScheme.error)
        GlassButton(
            str(
                if (busy) R.string.common_loading
                else if (sent) R.string.auth_verify else R.string.auth_send
            ),
            Modifier.fillMaxWidth(),
            true,
            !busy,
        ) {
            busy = true
            scope.launch {
                if (sent)
                    repo
                        .verifyOtp(email.trim(), code)
                        .onSuccess { if (!onSignedIn()) error = R.string.ch_reauth }
                        .onFailure { error = R.string.auth_error_rejected }
                else
                    repo
                        .requestOtp(email.trim())
                        .onSuccess { sent = true }
                        .onFailure { error = R.string.auth_error_unavailable }
                busy = false
            }
        }
        if (sent)
            TextButton(
                onClick = {
                    sent = false
                    code = ""
                    error = 0
                },
                enabled = !busy,
            ) {
                Text(str(R.string.auth_changeemail))
            }
    }
}
