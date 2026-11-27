package com.biosensor.migratedev.ui.design.token

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object AppTypography {
    private val family = FontFamily.SansSerif
    private val medium = FontWeight.Medium
    private val regular = FontWeight.Normal

    val headingLarge = TextStyle(
        fontFamily = family,
        fontWeight = medium,
        fontSize = 20.sp,
        lineHeight = 28.sp,
    )
    val headingCard = TextStyle(
        fontFamily = family,
        fontWeight = medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    )
    val body = TextStyle(
        fontFamily = family,
        fontWeight = regular,
        fontSize = 14.sp,
        lineHeight = 22.sp,
    )
    val bodyStrong = TextStyle(
        fontFamily = family,
        fontWeight = medium,
        fontSize = 14.sp,
        lineHeight = 22.sp,
    )
    val caption = TextStyle(
        fontFamily = family,
        fontWeight = regular,
        fontSize = 12.sp,
        lineHeight = 18.sp,
    )
    val captionStrong = TextStyle(
        fontFamily = family,
        fontWeight = medium,
        fontSize = 12.sp,
        lineHeight = 18.sp,
    )
    val action = TextStyle(
        fontFamily = family,
        fontWeight = medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
    val numericGlucose = TextStyle(
        fontFamily = family,
        fontWeight = medium,
        fontSize = 80.sp,
        lineHeight = 108.sp,
    )
    val numericStatistic = TextStyle(
        fontFamily = family,
        fontWeight = medium,
        fontSize = 24.sp,
        lineHeight = 32.sp,
    )
    val homeBrand = TextStyle(
        fontFamily = family,
        fontWeight = medium,
        fontSize = 18.sp,
        lineHeight = 28.sp,
    )

    val authTitle = TextStyle(
        fontFamily = family,
        fontWeight = medium,
        fontSize = 17.sp,
        lineHeight = 26.sp,
    )
    val authBody = TextStyle(
        fontFamily = family,
        fontWeight = regular,
        fontSize = 13.sp,
        lineHeight = 21.sp,
    )
    val authHint = TextStyle(
        fontFamily = family,
        fontWeight = regular,
        fontSize = 12.sp,
        lineHeight = 18.sp,
    )
    val authField = TextStyle(
        fontFamily = family,
        fontWeight = regular,
        fontSize = 13.5.sp,
        lineHeight = 20.sp,
    )
}
