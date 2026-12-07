package com.biosensor.migratedev.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import com.biosensor.migratedev.translation.auth.AuthUiState
import com.biosensor.migratedev.ui.design.outline.PolicyScreen

private const val AUTH_PREFS = "auth_onboarding"
private const val KEY_PRIVACY = "privacy_accepted_v1"
private const val KEY_INTRO = "intro_seen_v1"

/**
 * 入口顺序：首启协议 → 产品介绍 → 登录/注册。
 * 协议与介绍各记一个本地标记，已通过的账号重新登录时直接进入表单。
 */
@Composable
fun AuthScreen(
    state: AuthUiState,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String, String) -> Unit,
    onRetrySession: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences(AUTH_PREFS, Context.MODE_PRIVATE)
    }
    var privacyAccepted by rememberSaveable {
        mutableStateOf(prefs.getBoolean(KEY_PRIVACY, false))
    }
    var introSeen by rememberSaveable {
        mutableStateOf(prefs.getBoolean(KEY_INTRO, false))
    }
    var showPolicy by rememberSaveable { mutableStateOf(false) }
    var showIntro by rememberSaveable { mutableStateOf(!introSeen) }
    var showAuth by rememberSaveable { mutableStateOf(introSeen) }
    var registerMode by rememberSaveable { mutableStateOf(false) }
    val activity = context.findActivity()

    LaunchedEffect(state) {
        if (state is AuthUiState.Registered) {
            registerMode = false
        }
    }

    fun leaveIntro(register: Boolean) {
        prefs.edit().putBoolean(KEY_INTRO, true).apply()
        introSeen = true
        showIntro = false
        showAuth = true
        registerMode = register
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            privacyAccepted && (state is AuthUiState.RestoringSession ||
                state is AuthUiState.Authenticated) -> AutoLoginPage()

            !privacyAccepted -> PrivacyGate(
                onAccepted = {
                    prefs.edit().putBoolean(KEY_PRIVACY, true).apply()
                    privacyAccepted = true
                    if (introSeen) {
                        showAuth = true
                    } else {
                        showIntro = true
                        showAuth = false
                    }
                },
                onExit = { activity?.finishAffinity() },
                onOpenPolicy = { showPolicy = true },
            )

            showIntro && !showAuth -> AuthIntroPage(
                onLogin = { leaveIntro(register = false) },
                onCreateAccount = { leaveIntro(register = true) },
            )

            else -> AuthForm(
                state = state,
                registerMode = registerMode,
                onBack = {
                    showAuth = false
                    showIntro = true
                },
                onModeChange = { registerMode = it },
                onLogin = onLogin,
                onRegister = onRegister,
                onRetrySession = onRetrySession,
                onOpenPolicy = { showPolicy = true },
            )
        }

        if (showPolicy) {
            PolicyScreen(onBack = { showPolicy = false })
        }
    }

    BackHandler(enabled = showPolicy || (privacyAccepted && showAuth)) {
        if (showPolicy) {
            showPolicy = false
        } else {
            showAuth = false
            showIntro = true
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF, widthDp = 360, heightDp = 800)
@Composable
private fun AuthScreenPreview() {
    AuthScreen(
        state = AuthUiState.Idle,
        onLogin = { _, _ -> },
        onRegister = { _, _, _ -> },
        onRetrySession = {},
    )
}
