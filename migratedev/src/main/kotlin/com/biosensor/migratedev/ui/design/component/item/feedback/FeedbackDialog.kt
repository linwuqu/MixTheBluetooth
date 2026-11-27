package com.biosensor.migratedev.ui.design.component.item.feedback

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.component.item.button.SoftActionButton
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppShadows
import com.biosensor.migratedev.ui.design.token.AppTypography
import com.biosensor.migratedev.ui.design.token.appShadow

data class FeedbackAction(
    val label: String,
    val onClick: () -> Unit,
)

@Composable
fun FeedbackScrim(
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AppColors.scrim)
            .then(
                if (onDismiss == null) {
                    Modifier
                } else {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onDismiss,
                    )
                },
            ),
    )
}

@Composable
fun FeedbackDialog(
    title: String,
    body: String,
    primaryAction: FeedbackAction,
    modifier: Modifier = Modifier,
    secondaryAction: FeedbackAction? = null,
) {
    val shape = RoundedCornerShape(AppDimens.radius20)
    Column(
        modifier = modifier
            .width(AppDimens.dialogWidth)
            .appShadow(AppShadows.dialog, shape)
            .clip(shape)
            .background(AppColors.white)
            .pointerInput(Unit) { detectTapGestures {} }
            .padding(
                start = 24.dp,
                top = 24.dp,
                end = 24.dp,
                bottom = if (secondaryAction == null) 32.dp else 20.dp,
            ),
    ) {
        Text(
            text = title,
            style = AppTypography.headingLarge,
            color = AppColors.textPrimary,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = body,
            style = AppTypography.body,
            color = AppColors.textPrimary.copy(alpha = AppDimens.secondaryTextAlpha),
        )
        Spacer(Modifier.height(28.dp))
        SoftActionButton(
            label = primaryAction.label,
            onClick = primaryAction.onClick,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        if (secondaryAction != null) {
            Spacer(Modifier.height(10.dp))
            DialogSecondaryAction(secondaryAction)
        }
    }
}

@Composable
private fun DialogSecondaryAction(action: FeedbackAction) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(AppDimens.touchHeight)
            .clip(RoundedCornerShape(AppDimens.radius20))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = action.onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = action.label,
            style = AppTypography.action,
            color = AppColors.textAction,
        )
    }
}

@Preview(widthDp = 360, heightDp = 520, showBackground = true)
@Composable
private fun FeedbackDialogPreview() {
    Box {
        FeedbackScrim()
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FeedbackDialog(
                title = "测量已完成",
                body = "本次测量数据已保存，可前往记录查看。",
                primaryAction = FeedbackAction("好的", {}),
                secondaryAction = FeedbackAction("查看记录", {}),
            )
        }
    }
}

@Preview(widthDp = 360, heightDp = 420, showBackground = true)
@Composable
private fun FeedbackDialogSingleActionPreview() {
    Box {
        FeedbackScrim()
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FeedbackDialog(
                title = "连接失败",
                body = "请确认贴片已贴合并且手机蓝牙已开启。",
                primaryAction = FeedbackAction("重试", {}),
            )
        }
    }
}
