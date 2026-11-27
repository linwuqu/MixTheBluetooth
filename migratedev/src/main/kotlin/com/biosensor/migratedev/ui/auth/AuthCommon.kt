package com.biosensor.migratedev.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.component.item.button.IconActionButton
import com.biosensor.migratedev.ui.design.icon.AppIcons
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

@Composable
fun AuthTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(88.dp)
            .padding(top = 20.dp),
    ) {
        IconActionButton(
            icon = AppIcons.ChevronLeft,
            contentDescription = "返回",
            onClick = onBack,
            modifier = Modifier.padding(start = AppDimens.space8),
        )
        Text(
            text = title,
            modifier = Modifier.align(Alignment.Center),
            style = AppTypography.headingCard,
            color = AppColors.textPrimary,
        )
    }
}

@Composable
fun AuthPrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val active = enabled && !loading
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(AppDimens.radius24))
            .background(if (active || loading) AppColors.brand else AppColors.disabledSurface)
            .clickable(enabled = active, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    strokeWidth = 2.dp,
                    color = AppColors.white,
                )
                Spacer(Modifier.width(AppDimens.space8))
            }
            Text(
                text = label,
                style = AppTypography.action,
                color = AppColors.white,
            )
        }
    }
}

@Composable
fun CircleCheck(
    checked: Boolean,
    modifier: Modifier = Modifier,
    onCheckedChange: ((Boolean) -> Unit)? = null,
) {
    val shape = CircleShape
    val base = modifier
        .size(22.dp)
        .clip(shape)
        .background(if (checked) AppColors.brand else AppColors.white)
        .border(
            width = 1.5.dp,
            color = if (checked) AppColors.brand else AppColors.checkBorder,
            shape = shape,
        )
        .then(
            if (onCheckedChange != null) {
                Modifier.toggleable(
                    value = checked,
                    onValueChange = onCheckedChange,
                    role = Role.Checkbox,
                )
            } else {
                Modifier
            }
        )
    Box(modifier = base, contentAlignment = Alignment.Center) {
        if (checked) {
            Icon(
                imageVector = AppIcons.Check,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = AppColors.white,
            )
        }
    }
}

@Composable
fun AuthTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isPassword: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    maxLength: Int = Int.MAX_VALUE,
    error: String? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val borderColor = when {
        error != null -> AppColors.notificationAlert
        focused -> AppColors.brand
        else -> AppColors.fieldBorder
    }
    Column(modifier) {
        Text(
            text = label,
            modifier = Modifier.padding(bottom = AppDimens.space8),
            style = AppTypography.body,
            color = AppColors.textPrimary,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(AppDimens.radius10))
                .background(AppColors.white)
                .border(1.dp, borderColor, RoundedCornerShape(AppDimens.radius10))
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = value,
                onValueChange = { next ->
                    if (next.length <= maxLength) onValueChange(next)
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                textStyle = AppTypography.authField.copy(color = AppColors.textPrimary),
                singleLine = true,
                cursorBrush = SolidColor(AppColors.brand),
                visualTransformation = if (isPassword) {
                    PasswordVisualTransformation()
                } else {
                    VisualTransformation.None
                },
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                interactionSource = interactionSource,
                decorationBox = { innerTextField ->
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = AppTypography.authField,
                                color = AppColors.fieldPlaceholder,
                            )
                        }
                        innerTextField()
                    }
                },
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

enum class AuthBannerTone {
    Error,
    Success,
    Info,
}

@Composable
fun AuthStatusBanner(
    text: String,
    tone: AuthBannerTone,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val background = when (tone) {
        AuthBannerTone.Error -> AppColors.errorSoft
        AuthBannerTone.Success -> AppColors.actionSoft
        AuthBannerTone.Info -> AppColors.control
    }
    val foreground = when (tone) {
        AuthBannerTone.Error -> AppColors.notificationAlert
        AuthBannerTone.Success -> AppColors.textAction
        AuthBannerTone.Info -> AppColors.textPrimary
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppDimens.radius10))
            .background(background)
            .padding(horizontal = AppDimens.space12, vertical = AppDimens.space10),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 1.6.dp,
                color = foreground,
            )
            Spacer(Modifier.width(AppDimens.space8))
        }
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            style = AppTypography.authHint,
            color = foreground,
        )
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                modifier = Modifier
                    .padding(start = AppDimens.space8)
                    .clickable(onClick = onAction),
                style = AppTypography.captionStrong,
                color = foreground,
                textAlign = TextAlign.End,
            )
        }
    }
}
