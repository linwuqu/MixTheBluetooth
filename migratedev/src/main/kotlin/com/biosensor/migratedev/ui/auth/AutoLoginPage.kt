package com.biosensor.migratedev.ui.auth

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import android.provider.Settings
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.icon.AppIcons
import com.biosensor.migratedev.ui.design.outline.SystemBarsEffect
import com.biosensor.migratedev.ui.design.token.AppBrushes
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography
import kotlinx.coroutines.delay
import timber.log.Timber

/** 启动开屏:自动登录期间停在这里,不再先渲染登录表单。 */
@Composable
fun AutoLoginPage(modifier: Modifier = Modifier) {
    SystemBarsEffect(
        statusBarColor = AppColors.brand,
        lightStatusBarIcons = false,
        navigationBarColor = AppColors.page,
        lightNavigationBarIcons = true,
    )
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current.density
    val context = LocalContext.current
    // 等系统启动窗口落位后再淡入内容,避免整页跟着窗口从右下角飞入
    var contentVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val animationScale = Settings.Global.getFloat(
            context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        ).coerceIn(1f, 4f)
        delay((300f * animationScale).toLong())
        contentVisible = true
    }
    val contentAlpha by animateFloatAsState(
        targetValue = if (contentVisible) 1f else 0f,
        animationSpec = tween(200),
        label = "splash-content",
    )
    LaunchedEffect(view) {
        view.post {
            Timber.tag("Auth.Splash").i(
                "view=%dx%d root=%dx%d screen=%dx%d dp density=%.2f",
                view.width, view.height, view.rootView.width, view.rootView.height,
                configuration.screenWidthDp, configuration.screenHeightDp, density,
            )
        }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AppBrushes.homeInRange),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .alpha(contentAlpha),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(AppDimens.radius30))
                    .background(AppColors.white),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = AppIcons.Chart,
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                    tint = AppColors.brand,
                )
            }
            Spacer(Modifier.height(AppDimens.space20))
            Text(
                text = "APP名称",
                style = AppTypography.headingLarge,
                color = AppColors.textGlucose,
            )
            Spacer(Modifier.height(AppDimens.space10))
            Text(
                text = "正在自动登录…",
                style = AppTypography.body,
                color = AppColors.textPrimary,
            )
            Spacer(Modifier.height(AppDimens.space20))
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = AppColors.brand,
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 32.dp)
                .alpha(contentAlpha),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "正在校验登录状态，请稍候",
                style = AppTypography.caption,
                color = AppColors.textMuted,
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun AutoLoginPagePreview() {
    AutoLoginPage()
}
