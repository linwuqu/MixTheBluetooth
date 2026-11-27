package com.biosensor.migratedev.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.translation.auth.AuthUiState
import com.biosensor.migratedev.ui.design.outline.SystemBarsEffect
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

private val phonePattern = Regex("^1\\d{10}$")

private data class AuthErrors(
    val phone: String? = null,
    val password: String? = null,
    val nickname: String? = null,
    val confirm: String? = null,
    val agreement: String? = null,
) {
    val hasError: Boolean
        get() = phone != null || password != null || nickname != null ||
            confirm != null || agreement != null
}

@Composable
fun AuthForm(
    state: AuthUiState,
    registerMode: Boolean,
    onBack: () -> Unit,
    onModeChange: (Boolean) -> Unit,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String, String) -> Unit,
    onRetrySession: () -> Unit,
    onOpenPolicy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var phone by rememberSaveable { mutableStateOf("") }
    var nickname by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var agreed by rememberSaveable { mutableStateOf(false) }
    var errors by remember { mutableStateOf(AuthErrors()) }
    SystemBarsEffect(
        statusBarColor = AppColors.white,
        lightStatusBarIcons = true,
        navigationBarColor = AppColors.white,
    )
    val busy = state is AuthUiState.Loading ||
        state is AuthUiState.SavingSession ||
        state is AuthUiState.RestoringSession

    fun submit() {
        if (busy) return
        val next = AuthErrors(
            phone = if (!phonePattern.matches(phone.trim())) "请输入 11 位手机号" else null,
            password = if (password.length < 6) "密码至少 6 位" else null,
            nickname = if (registerMode && nickname.isBlank()) "请输入账户名" else null,
            confirm = if (registerMode && confirmPassword != password) {
                "两次输入的密码不一致"
            } else {
                null
            },
            agreement = if (!agreed) "请先阅读并同意协议" else null,
        )
        errors = next
        if (next.hasError) return
        if (registerMode) {
            onRegister(phone.trim(), password, nickname.trim())
        } else {
            onLogin(phone.trim(), password)
        }
    }

    Column(modifier.fillMaxSize().background(AppColors.white)) {
        AuthTopBar(
            title = if (registerMode) "创建账户" else "登录",
            onBack = onBack,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AppDimens.space18),
        ) {
            AuthStatus(
                state = state,
                onRetrySession = onRetrySession,
            )
            AuthTextField(
                label = "手机号码",
                value = phone,
                onValueChange = {
                    phone = it
                    errors = errors.copy(phone = null)
                },
                placeholder = "请输入手机号",
                enabled = !busy,
                keyboardType = KeyboardType.Phone,
                maxLength = 11,
                error = errors.phone,
            )
            Spacer(Modifier.height(AppDimens.space10))
            if (registerMode) {
                AuthTextField(
                    label = "账户名",
                    value = nickname,
                    onValueChange = {
                        nickname = it
                        errors = errors.copy(nickname = null)
                    },
                    placeholder = "请输入账户名",
                    enabled = !busy,
                    error = errors.nickname,
                )
                Spacer(Modifier.height(AppDimens.space10))
            }
            AuthTextField(
                label = if (registerMode) "设置密码" else "密码",
                value = password,
                onValueChange = {
                    password = it
                    errors = errors.copy(password = null)
                },
                placeholder = "请输入密码",
                enabled = !busy,
                isPassword = true,
                keyboardType = KeyboardType.Password,
                error = errors.password,
            )
            Spacer(Modifier.height(AppDimens.space10))
            if (registerMode) {
                AuthTextField(
                    label = "确认密码",
                    value = confirmPassword,
                    onValueChange = {
                        confirmPassword = it
                        errors = errors.copy(confirm = null)
                    },
                    placeholder = "请输入密码",
                    enabled = !busy,
                    isPassword = true,
                    keyboardType = KeyboardType.Password,
                    error = errors.confirm,
                )
                Spacer(Modifier.height(AppDimens.space10))
            }
            Spacer(Modifier.height(AppDimens.space4))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (registerMode) "已有账户？" else "还没有账户？",
                    style = AppTypography.authHint,
                    color = AppColors.textMuted,
                )
                Text(
                    text = if (registerMode) "去登录" else "创建账户",
                    modifier = Modifier
                        .clickable { onModeChange(!registerMode) }
                        .padding(vertical = AppDimens.space6),
                    style = AppTypography.authBody,
                    color = AppColors.textAction,
                )
            }
            Spacer(Modifier.height(AppDimens.space10))
            AgreementRow(
                agreed = agreed,
                onCheckedChange = {
                    agreed = it
                    errors = errors.copy(agreement = null)
                },
                error = errors.agreement,
                onOpenPolicy = onOpenPolicy,
            )
            if (registerMode) {
                Spacer(Modifier.height(AppDimens.space10))
                Text(
                    text = "注册成功后将返回登录",
                    modifier = Modifier.fillMaxWidth(),
                    style = AppTypography.authHint,
                    color = AppColors.textMuted,
                )
            }
            Spacer(Modifier.height(AppDimens.space18))
        }
        AuthPrimaryButton(
            label = buttonLabel(state, registerMode),
            onClick = { submit() },
            enabled = !busy,
            loading = busy,
            modifier = Modifier
                .padding(horizontal = AppDimens.space18)
                .padding(bottom = AppDimens.space18),
        )
    }
}

@Composable
private fun AuthStatus(
    state: AuthUiState,
    onRetrySession: () -> Unit,
) {
    when (state) {
        AuthUiState.RestoringSession -> {
            AuthStatusBanner(
                text = "正在自动登录…",
                tone = AuthBannerTone.Info,
                loading = true,
            )
            Spacer(Modifier.height(AppDimens.space12))
        }

        AuthUiState.SavingSession -> {
            AuthStatusBanner(
                text = "正在安全保存会话…",
                tone = AuthBannerTone.Info,
                loading = true,
            )
            Spacer(Modifier.height(AppDimens.space12))
        }

        is AuthUiState.Registered -> {
            AuthStatusBanner(
                text = state.message,
                tone = AuthBannerTone.Success,
            )
            Spacer(Modifier.height(AppDimens.space12))
        }

        is AuthUiState.Error -> {
            AuthStatusBanner(
                text = state.message,
                tone = AuthBannerTone.Error,
                actionLabel = "重置",
                onAction = onRetrySession,
            )
            Spacer(Modifier.height(AppDimens.space12))
        }

        else -> Unit
    }
}

@Composable
private fun AgreementRow(
    agreed: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    error: String?,
    onOpenPolicy: () -> Unit,
) {
    Row(verticalAlignment = Alignment.Top) {
        CircleCheck(
            checked = agreed,
            onCheckedChange = onCheckedChange,
        )
        Spacer(Modifier.width(AppDimens.space10))
        Column {
            Row(
                modifier = Modifier
                    .clickable { onCheckedChange(!agreed) }
                    .padding(top = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "我已阅读并理解",
                    style = AppTypography.authHint,
                    color = AppColors.textPrimary,
                )
                Text(
                    text = "《隐私政策与使用政策》",
                    modifier = Modifier.clickable(onClick = onOpenPolicy),
                    style = AppTypography.authHint,
                    color = AppColors.textAction,
                )
            }
            if (error != null) {
                Text(
                    text = error,
                    modifier = Modifier.padding(top = AppDimens.space4),
                    style = AppTypography.authHint,
                    color = AppColors.notificationAlert,
                )
            }
        }
    }
}

private fun buttonLabel(state: AuthUiState, registerMode: Boolean): String = when (state) {
    AuthUiState.RestoringSession -> "正在自动登录…"
    AuthUiState.Loading -> if (registerMode) "注册中…" else "登录中…"
    AuthUiState.SavingSession -> "正在保存…"
    else -> if (registerMode) "注册并返回登录" else "立即登录"
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF, widthDp = 360, heightDp = 800)
@Composable
private fun AuthFormLoginPreview() {
    AuthForm(
        state = AuthUiState.Idle,
        registerMode = false,
        onBack = {},
        onModeChange = {},
        onLogin = { _, _ -> },
        onRegister = { _, _, _ -> },
        onRetrySession = {},
        onOpenPolicy = {},
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFFFF, widthDp = 360, heightDp = 800)
@Composable
private fun AuthFormRegisterPreview() {
    AuthForm(
        state = AuthUiState.Idle,
        registerMode = true,
        onBack = {},
        onModeChange = {},
        onLogin = { _, _ -> },
        onRegister = { _, _, _ -> },
        onRetrySession = {},
        onOpenPolicy = {},
    )
}
