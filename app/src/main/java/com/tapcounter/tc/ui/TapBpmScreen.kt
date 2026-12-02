package com.tapcounter.tc.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.SettingsBrightness
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tapcounter.tc.R
import com.tapcounter.tc.TapViewModel
import com.tapcounter.tc.data.ThemeMode
import com.tapcounter.tc.domain.Metrics
import com.tapcounter.tc.domain.StabilityLevel
import com.tapcounter.tc.domain.UniformityStats

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TapBpmScreen(viewModel: TapViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val hapticEnabled by viewModel.hapticEnabled.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val tooFastText = stringResource(R.string.status_too_fast)

    LaunchedEffect(state.toast) {
        state.toast?.let { key ->
            if (key == "TOO_FAST") {
                snackbarHostState.showSnackbar(tooFastText)
            }
            viewModel.consumeToast()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.title_tap_bpm),
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                actions = {
                    ThemeIconButton(themeMode) { viewModel.cycleTheme() }
                    IconButton(onClick = { viewModel.toggleHaptic() }) {
                        Icon(
                            imageVector = if (hapticEnabled) Icons.Filled.Vibration
                            else Icons.Filled.TouchApp,
                            contentDescription = stringResource(R.string.action_haptic),
                            tint = if (hapticEnabled) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    // 暂时禁用保存按钮（保留 ViewModel.saveJson 供后续恢复）
                    /*
                    IconButton(onClick = { viewModel.saveJson() }) {
                        Icon(
                            imageVector = Icons.Filled.Save,
                            contentDescription = stringResource(R.string.action_save),
                        )
                    }
                    */
                    FilledTonalIconButton(onClick = { viewModel.reset() }) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.action_reset),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        // 一屏固定布局：不滚动；上部信息卡固定，底部点击区吃掉剩余高度
        // 适配 1260×2800 等高屏，也保证短屏有最小点击区
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 4.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MetricCard(
                    title = stringResource(R.string.last_16),
                    bpm = state.metrics.last16Bpm,
                    caption = if (state.metrics.last16Bpm != null) {
                        stringResource(
                            R.string.based_on_taps,
                            state.metrics.last16Taps,
                            16,
                        )
                    } else {
                        "--"
                    },
                    modifier = Modifier.weight(1f),
                )
                MetricCard(
                    title = stringResource(R.string.last_32),
                    bpm = state.metrics.last32Bpm,
                    caption = if (state.metrics.last32Bpm != null) {
                        stringResource(
                            R.string.based_on_taps,
                            state.metrics.last32Taps,
                            32,
                        )
                    } else {
                        "--"
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(12.dp))

            UniformityCard(
                u16 = state.metrics.uniformity16,
                u32 = state.metrics.uniformity32,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(12.dp))

            // 底部主点击区：占满剩余高度，一屏内完整可见
            TapArea(
                metrics = state.metrics,
                status = state.status,
                onTap = { viewModel.onTapAreaTapped() },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
        }
    }
}

@Composable
private fun ThemeIconButton(mode: ThemeMode, onClick: () -> Unit) {
    val icon = when (mode) {
        ThemeMode.System -> Icons.Outlined.SettingsBrightness
        ThemeMode.Light -> Icons.Outlined.LightMode
        ThemeMode.Dark -> Icons.Outlined.DarkMode
    }
    val desc = when (mode) {
        ThemeMode.System -> R.string.theme_system
        ThemeMode.Light -> R.string.theme_light
        ThemeMode.Dark -> R.string.theme_dark
    }
    IconButton(onClick = onClick) {
        Icon(imageVector = icon, contentDescription = stringResource(desc))
    }
}

/**
 * 底部可点击测速区。高度由父级 weight 分配（填满剩余空间），内容居中。
 * 顶部控件与本区域分离，按钮不会触发 tap 记录。
 */
@Composable
private fun TapArea(
    metrics: Metrics,
    status: UiStateStatus,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    val border = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)

    Box(
        modifier = modifier
            .heightIn(min = 220.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(bg)
            .border(width = 1.5.dp, color = border, shape = RoundedCornerShape(28.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(
                    bounded = true,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                ),
                onClick = onTap,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedContent(
                targetState = metrics.instantBpm?.toString() ?: "--",
                transitionSpec = {
                    fadeIn(tween(160)) togetherWith fadeOut(tween(160))
                },
                label = "bpm",
            ) { bpmText ->
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = bpmText,
                        fontSize = 96.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        letterSpacing = (-2).sp,
                    )
                    Text(
                        text = " " + stringResource(R.string.bpm_unit),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.tap_count, metrics.tapCount),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Spacer(Modifier.height(4.dp))

            val statusText = when (status) {
                UiStateStatus.Idle -> stringResource(R.string.status_idle)
                UiStateStatus.Continue -> stringResource(R.string.status_continue)
                UiStateStatus.Ended -> stringResource(R.string.status_ended)
                UiStateStatus.TooFast -> stringResource(R.string.status_too_fast)
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
                color = when (status) {
                    UiStateStatus.Ended -> MaterialTheme.colorScheme.tertiary
                    UiStateStatus.TooFast -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

/** 与 ViewModel.UiState.Status 对齐的本地别名。 */
private typealias UiStateStatus = com.tapcounter.tc.UiState.Status

@Composable
private fun MetricCard(
    title: String,
    bpm: Int?,
    caption: String,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = bpm?.toString() ?: "--",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun UniformityCard(
    u16: UniformityStats,
    u32: UniformityStats,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.uniformity),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(12.dp))
            UniformityRow(label = stringResource(R.string.cv16), stats = u16)
            Spacer(Modifier.height(12.dp))
            UniformityRow(label = stringResource(R.string.cv32), stats = u32)
        }
    }
}

@Composable
private fun UniformityRow(label: String, stats: UniformityStats) {
    val cv = stats.cv
    val levelText = when (stats.level) {
        StabilityLevel.VerySteady -> stringResource(R.string.stability_very_steady)
        StabilityLevel.Steady -> stringResource(R.string.stability_steady)
        StabilityLevel.Average -> stringResource(R.string.stability_average)
        StabilityLevel.Unsteady -> stringResource(R.string.stability_unsteady)
    }
    val levelColor = when (stats.level) {
        StabilityLevel.VerySteady -> Color(0xFF2E7D32)
        StabilityLevel.Steady -> Color(0xFF558B2F)
        StabilityLevel.Average -> Color(0xFFF9A825)
        StabilityLevel.Unsteady -> Color(0xFFC62828)
    }

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                // 去掉百分数左侧的 “CV” 前缀
                text = if (cv != null) String.format("%.1f%%", cv * 100) else "--",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (cv != null) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = if (cv != null) levelText else "--",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = if (cv != null) levelColor
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { ((stats.score ?: 0) / 100f).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(CircleShape),
            color = if (stats.score != null) levelColor
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
            trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f),
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = buildString {
                    append(stringResource(R.string.std_dev))
                    append(": ")
                    append(stats.stdMs?.let { String.format("%.0f ms", it) } ?: "--")
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = buildString {
                    append(stringResource(R.string.score))
                    append(": ")
                    append(stats.score?.toString() ?: "--")
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
