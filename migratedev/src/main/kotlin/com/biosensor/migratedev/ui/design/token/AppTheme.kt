package com.biosensor.migratedev.ui.design.token

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val AppColorScheme = lightColorScheme(
    primary = AppColors.brand,
    onPrimary = AppColors.white,
    secondary = AppColors.textAction,
    onSecondary = AppColors.white,
    background = AppColors.page,
    onBackground = AppColors.textPrimary,
    surface = AppColors.card,
    onSurface = AppColors.textPrimary,
    error = AppColors.notificationAlert,
)

private val AppMaterialTypography = Typography(
    displayLarge = AppTypography.numericGlucose,
    headlineLarge = AppTypography.headingLarge,
    titleMedium = AppTypography.headingCard,
    bodyLarge = AppTypography.body,
    bodyMedium = AppTypography.body,
    bodySmall = AppTypography.caption,
    labelLarge = AppTypography.action,
    labelMedium = AppTypography.captionStrong,
)

@Composable
fun MigrateDevTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AppColorScheme,
        typography = AppMaterialTypography,
        content = content,
    )
}
