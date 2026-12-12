package com.evgarct.form.chiron

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.lifecycle.viewmodel.compose.viewModel
import com.evgarct.form.FormApp
import com.evgarct.form.R
import com.evgarct.form.core.network.ApiException
import com.evgarct.form.core.network.SessionExpiredException
import com.evgarct.form.data.models.*
import com.evgarct.form.data.repository.AuthRepository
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
                suspend fun restore(allowCachedFallback: Boolean = true): RestoreOutcome {
                    val api = FormApp.instance.apiClient
                    val fetched =
                        try {
                            parseSessionProfile(api.get("api/auth/get-session"), api.json)
                        } catch (_: SessionExpiredException) {
                            null
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w("ChironAuth", "Session restore error: ${e.javaClass.simpleName}")
                            if (!allowCachedFallback) {
                                restoring = false
                                return RestoreOutcome.Failed
                            }
                            val cached = settings.getString("profile", null)
                            user = cached
                            restoring = false
                            return if (cached != null) RestoreOutcome.SignedIn else RestoreOutcome.SignedOut
                        }
                    val accountId = fetched?.first
                    val profile = fetched?.second
                    val previous = settings.getString("account", null)
                    if (profile == null) {
                        // Preserve the private outbox across an expired session. Resume only as its
                        // owner.
                        FormApp.instance.cookieJar.clear()
                        if (settings.contains("profile")) viewModelStore.clear()
                        settings.edit().remove("profile").apply()
                        user = null
                        restoring = false
                        return RestoreOutcome.SignedOut
                    }
                    if (previous != null && accountId != null && previous != accountId) {
                        FormApp.instance.authRepository.signOut()
                        settings.edit().remove("profile").apply()
                        user = null
                        restoring = false
                        return RestoreOutcome.AccountMismatch
                    }
                    settings
                        .edit()
                        .putString("profile", profile)
                        .putString("account", accountId ?: previous)
                        .apply()
                    user = profile
                    restoring = false
                    return RestoreOutcome.SignedIn
                }
                LaunchedEffect(Unit) { restore(allowCachedFallback = true) }
                Box(Modifier.fillMaxSize().background(base)) {
                    val account = user
                    when {
                        restoring -> Aura(AuraState.MORNING)
                        account == null -> Login(onSignedIn = { restore(allowCachedFallback = false) })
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

internal enum class RestoreOutcome {
    SignedIn,
    SignedOut,
    AccountMismatch,
    Failed,
}

internal fun parseSessionProfile(raw: String, json: Json): Pair<String?, String>? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed == "null") return null
    val root = runCatching { json.parseToJsonElement(trimmed) as? JsonObject }.getOrNull() ?: return null
    val data =
        (root["user"] as? JsonObject)
            ?: ((root["data"] as? JsonObject)?.get("user") as? JsonObject)
            ?: return null
    val accountId = data["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
    val profile =
        data["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: data["email"]?.jsonPrimitive?.contentOrNull?.substringBefore('@')?.takeIf {
                it.isNotBlank()
            }
            ?: accountId
            ?: return null
    return accountId to profile
}

internal fun mapRequestOtpError(error: Throwable): Int =
    when (error) {
        is IllegalArgumentException -> R.string.auth_error_email
        is ApiException ->
            if (error.code == 400 && error.message.orEmpty().contains("INVALID_EMAIL", ignoreCase = true))
                R.string.auth_error_email
            else R.string.auth_error_unavailable
        else -> R.string.auth_error_unavailable
    }

internal fun mapVerifyOtpError(error: Throwable): Int =
    when (error) {
        is IllegalArgumentException -> R.string.auth_error_code
        is ApiException ->
            if (error.code in listOf(400, 401, 403)) R.string.auth_error_rejected
            else R.string.auth_error_unavailable
        is IllegalStateException -> R.string.auth_error_rejected
        else -> R.string.auth_error_unavailable
    }

@Composable
internal fun Login(
    requestOtp: suspend (String) -> Result<Unit> = { FormApp.instance.authRepository.requestOtp(it) },
    verifyOtp: suspend (String, String) -> Result<Unit> = { email, code ->
        FormApp.instance.authRepository.verifyOtp(email, code)
    },
    onSignedIn: suspend () -> RestoreOutcome,
) {
    var email by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var sent by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableIntStateOf(0) }
    var resent by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    fun submit() {
        if (busy) return
        error = 0
        resent = false
        focusManager.clearFocus()
        val cleanEmail = email.trim()
        if (!sent) {
            if (!AuthRepository.isValidEmail(cleanEmail)) {
                error = R.string.auth_error_email
                return
            }
            busy = true
            scope.launch {
                requestOtp(cleanEmail)
                    .onSuccess {
                        email = cleanEmail
                        code = ""
                        sent = true
                    }
                    .onFailure {
                        Log.w(
                            "ChironAuth",
                            "requestOtp failed: ${if (it is ApiException) "HTTP ${it.code}" else it.javaClass.simpleName}",
                        )
                        error = mapRequestOtpError(it)
                    }
                busy = false
            }
        } else {
            val cleanCode = code.trim()
            if (cleanCode.length < 4) {
                error = R.string.auth_error_code
                return
            }
            busy = true
            scope.launch {
                verifyOtp(cleanEmail, cleanCode)
                    .onSuccess {
                        when (onSignedIn()) {
                            RestoreOutcome.SignedIn -> Unit
                            RestoreOutcome.AccountMismatch -> error = R.string.ch_reauth
                            RestoreOutcome.SignedOut,
                            RestoreOutcome.Failed -> error = R.string.auth_error_unavailable
                        }
                    }
                    .onFailure {
                        Log.w(
                            "ChironAuth",
                            "verifyOtp failed: ${if (it is ApiException) "HTTP ${it.code}" else it.javaClass.simpleName}",
                        )
                        error = mapVerifyOtpError(it)
                    }
                busy = false
            }
        }
    }

    val fieldColors =
        OutlinedTextFieldDefaults.colors(
            focusedTextColor = ink,
            unfocusedTextColor = ink,
            disabledTextColor = muted,
            focusedContainerColor = glass,
            unfocusedContainerColor = glass,
            disabledContainerColor = glass.copy(alpha = glass.alpha * .6f),
            focusedBorderColor = ink,
            unfocusedBorderColor = edge,
            cursorColor = ink,
            focusedLabelColor = ink,
            unfocusedLabelColor = muted,
        )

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
        if (sent) {
            Text(email.trim(), fontWeight = FontWeight.Bold, color = ink)
        }
        key(sent) {
            if (!sent) {
                OutlinedTextField(
                    value = email,
                    onValueChange = {
                        email = it
                        error = 0
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = fieldColors,
                    label = { Text(str(R.string.auth_email)) },
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Go,
                        ),
                    keyboardActions = KeyboardActions(onGo = { submit() }),
                )
            } else {
                OutlinedTextField(
                    value = code,
                    onValueChange = {
                        code = it.filter(Char::isDigit).take(10)
                        error = 0
                        resent = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy,
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = fieldColors,
                    textStyle =
                        TextStyle(
                            fontFamily = mono,
                            fontSize = 22.sp,
                            textAlign = TextAlign.Center,
                        ),
                    label = { Text(str(R.string.auth_code)) },
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Go,
                        ),
                    keyboardActions = KeyboardActions(onGo = { submit() }),
                )
            }
        }
        if (error != 0) Text(str(error), color = MaterialTheme.colorScheme.error)
        else if (resent) Text(str(R.string.ch_resent), color = trace)
        GlassButton(
            str(
                if (busy) R.string.common_loading
                else if (sent) R.string.auth_verify else R.string.auth_send
            ),
            Modifier.fillMaxWidth(),
            true,
            !busy && (if (sent) code.isNotBlank() else email.isNotBlank()),
        ) {
            submit()
        }
        if (sent) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = {
                        if (busy) return@TextButton
                        error = 0
                        resent = false
                        busy = true
                        scope.launch {
                            requestOtp(email.trim())
                                .onSuccess { resent = true }
                                .onFailure { error = mapRequestOtpError(it) }
                            busy = false
                        }
                    },
                    enabled = !busy,
                ) {
                    Text(str(R.string.ch_resend))
                }
                TextButton(
                    onClick = {
                        sent = false
                        code = ""
                        error = 0
                        resent = false
                    },
                    enabled = !busy,
                ) {
                    Text(str(R.string.auth_changeemail))
                }
            }
        }
    }
}
