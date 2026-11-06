package com.biosensor.migratedev.ui.cgm

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.biosensor.migratedev.decisioncore.patch.PatchUse

@Composable
fun PatchBadge(use: PatchUse?, modifier: Modifier = Modifier) {
    val text = patchBadgeText(use) ?: return
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
    )
}

internal fun patchBadgeText(use: PatchUse?): String? =
    use?.let { "贴片 ${it.shortId}" }
