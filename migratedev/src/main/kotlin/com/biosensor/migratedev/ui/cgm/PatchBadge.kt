package com.biosensor.migratedev.ui.cgm

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.biosensor.migratedev.decisioncore.patch.PatchUse

/**
 * 单元标题右侧的贴片说明：只显示当前使用周期的短号。
 *
 * 贴片是 1:n 时代的「共 N 枚」已经退役——一次使用周期只对应一枚贴片，
 * 结果页只需要回答「这批数据属于哪枚」。没有 activeUse 时什么都不显示。
 */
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
