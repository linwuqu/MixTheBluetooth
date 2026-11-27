package com.biosensor.migratedev.ui.design.token

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object AppBrushes {
    val homeInRange = Brush.verticalGradient(
        0.00f to Color(0xFF27C4CA),
        0.16f to Color(0xFF30C6CC),
        0.36f to Color(0xFF70D8DC),
        0.56f to Color(0xFFCBF1F2),
        0.82f to Color(0xFFF2FBFC),
        1.00f to Color(0xFFF9FDFD),
    )

    val homeHigh = Brush.verticalGradient(
        0.00f to Color(0xFFFF7801),
        0.16f to Color(0xFFFF7D0B),
        0.36f to Color(0xFFFFA657),
        0.56f to Color(0xFFFFDEC2),
        0.82f to Color(0xFFFFF7F0),
        1.00f to Color(0xFFFFFBF7),
    )

    val homeLow = Brush.verticalGradient(
        0.00f to Color(0xFF009DFF),
        0.16f to Color(0xFF0AA1FF),
        0.36f to Color(0xFF57BEFF),
        0.56f to Color(0xFFC2E8FF),
        0.82f to Color(0xFFF0F9FF),
        1.00f to Color(0xFFF7FCFF),
    )

    val primaryAction = Brush.linearGradient(
        colors = listOf(Color(0xFF5ADBD0), Color(0xFF22BDD1)),
    )

    val patchProgress = Brush.horizontalGradient(
        colors = listOf(AppColors.patchStart, AppColors.patchEnd),
    )

    val chartArea = Brush.verticalGradient(
        0.00f to Color(0x99DCF4F2),
        1.00f to Color(0x00FFFFFF),
    )

    fun chartAreaGradient(top: Float, bottom: Float): Brush = Brush.verticalGradient(
        0.00f to Color(0x99DCF4F2),
        1.00f to Color(0x00FFFFFF),
        startY = top,
        endY = bottom,
    )

    val cardShape = RoundedCornerShape(AppDimens.radius20)
}

data class AppShadow(
    val color: Color,
    val offsetY: Dp,
    val blurRadius: Dp,
)

object AppShadows {
    val card = AppShadow(Color(0x07153D3F), 3.dp, 12.dp)
    val dialog = AppShadow(Color(0x1A244E5D), 12.dp, 30.dp)
}

fun Modifier.appShadow(value: AppShadow, shape: Shape): Modifier =
    shadow(
        elevation = value.blurRadius,
        shape = shape,
        clip = false,
        ambientColor = value.color,
        spotColor = value.color,
    )
