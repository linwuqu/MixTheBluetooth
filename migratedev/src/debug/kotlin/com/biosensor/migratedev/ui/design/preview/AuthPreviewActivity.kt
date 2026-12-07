package com.biosensor.migratedev.ui.design.preview

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.biosensor.migratedev.translation.auth.AuthUiState
import com.biosensor.migratedev.ui.auth.AuthForm
import com.biosensor.migratedev.ui.auth.AuthIntroPage
import com.biosensor.migratedev.ui.auth.AutoLoginPage
import com.biosensor.migratedev.ui.auth.PrivacyGate
import com.biosensor.migratedev.ui.design.token.MigrateDevTheme

/** 仅 debug：直接拉起入口页，便于截图对照，不参与 release。 */
class AuthPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val screen = intent.getStringExtra(EXTRA_SCREEN).orEmpty()
        setContent {
            MigrateDevTheme {
                Box(Modifier.fillMaxSize()) {
                    when (screen) {
                        "autologin" -> AutoLoginPage()
                        "intro" -> AuthIntroPage(onLogin = {}, onCreateAccount = {})
                        "login" -> AuthForm(
                            state = AuthUiState.Idle,
                            registerMode = false,
                            onBack = {},
                            onModeChange = {},
                            onLogin = { _, _ -> },
                            onRegister = { _, _, _ -> },
                            onRetrySession = {},
                            onOpenPolicy = {},
                        )

                        "register" -> AuthForm(
                            state = AuthUiState.Idle,
                            registerMode = true,
                            onBack = {},
                            onModeChange = {},
                            onLogin = { _, _ -> },
                            onRegister = { _, _, _ -> },
                            onRetrySession = {},
                            onOpenPolicy = {},
                        )

                        else -> PrivacyGate(
                            onAccepted = {},
                            onExit = {},
                            onOpenPolicy = {},
                        )
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_SCREEN = "screen"
    }
}
