package com.tapcounter.tc

import android.app.Application
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tapcounter.tc.data.SettingsRepository
import com.tapcounter.tc.data.ThemeMode
import com.tapcounter.tc.domain.BpmCalculator
import com.tapcounter.tc.domain.Metrics
import com.tapcounter.tc.domain.TapKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 页面 UI 状态。 */
data class UiState(
    val metrics: Metrics = BpmCalculator().metrics(),
    /** 状态文案类型：idle / continue / ended / tooFast */
    val status: Status = Status.Idle,
    val toast: String? = null,
    val savedPath: String? = null,
) {
    enum class Status { Idle, Continue, Ended, TooFast }
}

/**
 * 持有 [BpmCalculator]、tap 历史与 UI 状态；配置变更后由 AndroidViewModel 保留。
 * 触觉反馈通过系统 [Vibrator] 直接驱动，不依赖 View.hapticFeedback。
 */
class TapViewModel(app: Application) : AndroidViewModel(app) {

    private val calculator = BpmCalculator()
    private val settings = SettingsRepository(app)

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    val themeMode: StateFlow<ThemeMode> = settings.themeMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.System)

    val hapticEnabled: StateFlow<Boolean> = settings.hapticEnabled
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private var timeoutJob: Job? = null
    private var toastJob: Job? = null

    private val vibrator: Vibrator
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = getApplication<Application>()
                .getSystemService(VibratorManager::class.java)
            manager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getApplication<Application>()
                .getSystemService(Application.VIBRATOR_SERVICE) as Vibrator
        }

    /** 短振动；受开关控制。 */
    fun vibrateTick(durationMs: Long = 28L) {
        if (!hapticEnabled.value) return
        val v = vibrator
        if (!v.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(
                VibrationEffect.createOneShot(
                    durationMs,
                    VibrationEffect.DEFAULT_AMPLITUDE,
                ),
            )
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(durationMs)
        }
    }

    /**
     * 处理主区域点击：计入 BPM，并在有效点击时振动。
     * @return true 表示本次为有效序列点击（已触发振动请求）。
     */
    fun onTapAreaTapped(): Boolean {
        val kind = calculator.onTap(System.nanoTime())
        publish(kind)
        scheduleTimeoutWatcher()
        val accepted = kind == TapKind.Valid || kind == TapKind.First ||
            kind == TapKind.RestartCounting || kind == TapKind.NewSequence
        if (accepted) {
            vibrateTick()
        } else if (kind == TapKind.TooFast) {
            // 误触：更短促的提示振动
            vibrateTick(15L)
        }
        return accepted
    }

    private fun publish(kind: TapKind) {
        val metrics = calculator.metrics()
        val status = when {
            kind == TapKind.TooFast -> UiState.Status.TooFast
            metrics.isEnded -> UiState.Status.Ended
            metrics.tapCount == 0 -> UiState.Status.Idle
            metrics.tapCount < 3 -> UiState.Status.Continue
            else -> UiState.Status.Continue
        }
        _uiState.update {
            it.copy(
                metrics = metrics,
                status = status,
                toast = if (kind == TapKind.TooFast) "TOO_FAST" else null,
            )
        }
        if (kind == TapKind.TooFast) {
            toastJob?.cancel()
            toastJob = viewModelScope.launch {
                delay(800)
                _uiState.update { s -> if (s.toast == "TOO_FAST") s.copy(toast = null) else s }
            }
        }
    }

    /** 周期性检查超时，切换到“已结束”并保留最后结果。 */
    private fun scheduleTimeoutWatcher() {
        timeoutJob?.cancel()
        timeoutJob = viewModelScope.launch {
            while (isActive) {
                delay(250)
                calculator.checkTimeout(System.nanoTime())
                val metrics = calculator.metrics()
                if (metrics.isEnded && _uiState.value.status != UiState.Status.Ended) {
                    _uiState.update {
                        it.copy(metrics = metrics, status = UiState.Status.Ended)
                    }
                } else {
                    _uiState.update { it.copy(metrics = metrics) }
                }
                if (calculator.isEnded) {
                    break
                }
            }
        }
    }

    fun reset() {
        timeoutJob?.cancel()
        calculator.reset()
        _uiState.value = UiState()
        vibrateTick(40L)
    }

    fun cycleTheme() {
        val next = when (themeMode.value) {
            ThemeMode.System -> ThemeMode.Light
            ThemeMode.Light -> ThemeMode.Dark
            ThemeMode.Dark -> ThemeMode.System
        }
        viewModelScope.launch { settings.setThemeMode(next) }
    }

    fun toggleHaptic() {
        viewModelScope.launch {
            val next = !hapticEnabled.value
            settings.setHapticEnabled(next)
            // 开启时立即振动一次，便于确认开关生效
            if (next) {
                hapticEnabled.value.let { }
                // DataStore 异步更新，直接用 next 振动
                if (next) {
                    val v = vibrator
                    if (v.hasVibrator()) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            v.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
                        } else {
                            @Suppress("DEPRECATION")
                            v.vibrate(40)
                        }
                    }
                }
            }
        }
    }

    fun saveJson() {
        viewModelScope.launch {
            val path = withContext(Dispatchers.IO) {
                settings.saveMetricsJson(calculator.metrics()).absolutePath
            }
            _uiState.update { it.copy(savedPath = path) }
            toastJob?.cancel()
            toastJob = viewModelScope.launch {
                delay(2000)
                _uiState.update { s -> s.copy(savedPath = null) }
            }
        }
    }

    fun consumeToast() {
        _uiState.update { it.copy(toast = null) }
    }
}
