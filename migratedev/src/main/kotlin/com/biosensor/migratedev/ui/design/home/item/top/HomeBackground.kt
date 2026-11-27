package com.biosensor.migratedev.ui.design.home.item.top

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.biosensor.migratedev.ui.design.home.model.HomeGlucoseRange
import com.biosensor.migratedev.ui.design.token.AppBrushes

@Composable
fun HomeBackground(
    range: HomeGlucoseRange,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
) {
    Box(
        modifier = modifier.background(range.backgroundBrush()),
        content = content,
    )
}

fun HomeGlucoseRange.backgroundBrush() = when (this) {
    HomeGlucoseRange.InRange -> AppBrushes.homeInRange
    HomeGlucoseRange.High -> AppBrushes.homeHigh
    HomeGlucoseRange.Low -> AppBrushes.homeLow
}

@Preview(showBackground = true, widthDp = 360, heightDp = 240)
@Composable
private fun HomeBackgroundPreview() {
    HomeBackground(HomeGlucoseRange.InRange, Modifier.fillMaxSize())
}

@Preview(showBackground = true, widthDp = 360, heightDp = 240)
@Composable
private fun HomeBackgroundHighPreview() {
    HomeBackground(HomeGlucoseRange.High, Modifier.fillMaxSize())
}

@Preview(showBackground = true, widthDp = 360, heightDp = 240)
@Composable
private fun HomeBackgroundLowPreview() {
    HomeBackground(HomeGlucoseRange.Low, Modifier.fillMaxSize())
}
