package com.tapcounter.tc.domain

import kotlin.math.sqrt

/** 一次点击的处理结果分类。 */
enum class TapKind {
    /** 首次点击或重置后第 1 次点击。 */
    First,

    /** 有效点击，已计入当前序列。 */
    Valid,

    /** 间隔 < MIN_INTERVAL_MS，误触忽略。 */
    TooFast,

    /** MAX < 间隔 <= TIMEOUT：当前序列重新计数（清 tap 历史，保留 EMA）。 */
    RestartCounting,

    /** 间隔 > TIMEOUT：新序列（清 tap 历史与 EMA）。 */
    NewSequence,
}

/** 均匀度统计（基于间隔序列）。 */
data class UniformityStats(
    /** 变异系数 CV = std / mean；不足间隔时为 null。 */
    val cv: Double?,
    /** 总体标准差（毫秒）。 */
    val stdMs: Double?,
    /** 均匀度评分 0–100。 */
    val score: Int?,
    /** 稳定等级。 */
    val level: StabilityLevel,
    /** 参与计算的间隔数。 */
    val intervalCount: Int,
)

enum class StabilityLevel { VerySteady, Steady, Average, Unsteady }

/** 单次 tap 后的完整度量快照。 */
data class Metrics(
    /** 即时 BPM（EMA 平滑后），样本不足为 null。 */
    val instantBpm: Int?,
    /** 参与即时计算的窗口点击数。 */
    val instantTaps: Int?,
    /** Last-16 平均间隔 BPM。 */
    val last16Bpm: Int?,
    val last16Taps: Int,
    /** Last-32 平均间隔 BPM。 */
    val last32Bpm: Int?,
    val last32Taps: Int,
    /** 基于最近 16 窗口间隔的均匀度。 */
    val uniformity16: UniformityStats,
    /** 基于最近 32 窗口间隔的均匀度。 */
    val uniformity32: UniformityStats,
    /** 当前序列有效 tap 总数。 */
    val tapCount: Int,
    /** 序列是否因超时结束（UI 显示“已结束”）。 */
    val isEnded: Boolean,
)

/**
 * 纯 Kotlin BPM 领域计算器：不依赖 Android / Compose。
 *
 * 输入为 [System.nanoTime] 风格的时间戳（纳秒）。
 * ViewModel 持有本类实例并在配置变更后保留。
 *
 * 序列规则：
 * - 间隔 < [BpmConstants.MIN_INTERVAL_MS]：忽略（TooFast），不计入历史。
 * - 间隔 ∈ [MIN, MAX]：有效点击。
 * - 间隔 ∈ (MAX, TIMEOUT]：当前序列重新计数（RestartCounting），清 tap 历史、保留 EMA。
 * - 间隔 > TIMEOUT：新序列（NewSequence），清 tap 历史与 EMA。
 * - 距上次点击 > TIMEOUT 无操作：由 [checkTimeout] 标记 [Metrics.isEnded]，保留结果。
 */
class BpmCalculator {

    /** 当前序列有效 tap 的纳秒时间戳（升序）。 */
    private val taps = ArrayDeque<Long>()

    /** 即时 BPM 的 EMA 平滑值；新序列时清空。 */
    private var emaBpm: Double? = null

    /** 最近一次用于 EMA 更新的 tap 时间戳，避免 metrics() 重复平滑。 */
    private var emaAnchorNano: Long? = null

    /** 序列是否已因超时结束（等待下一次点击开启新序列）。 */
    var isEnded: Boolean = false
        private set

    /** 最近一次被拒绝/分类的原因（供 UI 轻提示）。 */
    var lastKind: TapKind = TapKind.First
        private set

    /** 上一次计入序列基准的 nanoTime。 */
    private var lastNano: Long? = null

    /**
     * 处理一次点击。
     * @param nanoTime 单调时钟纳秒（如 System.nanoTime()）
     */
    fun onTap(nanoTime: Long): TapKind {
        val prev = lastNano

        if (prev == null) {
            taps.clear()
            emaBpm = null
            emaAnchorNano = null
            isEnded = false
            taps.addLast(nanoTime)
            lastNano = nanoTime
            lastKind = TapKind.First
            return TapKind.First
        }

        val intervalMs = (nanoTime - prev) / 1_000_000.0

        // 超时 → 新序列
        if (intervalMs > BpmConstants.TIMEOUT_MS) {
            taps.clear()
            emaBpm = null
            emaAnchorNano = null
            isEnded = false
            taps.addLast(nanoTime)
            lastNano = nanoTime
            lastKind = TapKind.NewSequence
            return TapKind.NewSequence
        }

        // 误触：忽略，不推进基准
        if (intervalMs < BpmConstants.MIN_INTERVAL_MS) {
            lastKind = TapKind.TooFast
            return TapKind.TooFast
        }

        // 当前序列重新计数：清 tap 历史，保留 EMA（非新序列）
        if (intervalMs > BpmConstants.MAX_INTERVAL_MS) {
            taps.clear()
            taps.addLast(nanoTime)
            isEnded = false
            lastNano = nanoTime
            lastKind = TapKind.RestartCounting
            return TapKind.RestartCounting
        }

        // 有效点击
        taps.addLast(nanoTime)
        isEnded = false
        lastNano = nanoTime
        lastKind = TapKind.Valid
        return TapKind.Valid
    }

    /**
     * 由外部时钟驱动超时结束判定。
     * 距最后一次 tap 超过 [BpmConstants.TIMEOUT_MS] 时标记结束，保留度量结果。
     */
    fun checkTimeout(nowNano: Long) {
        val last = lastNano ?: return
        if (!isEnded && taps.isNotEmpty() &&
            (nowNano - last) / 1_000_000.0 > BpmConstants.TIMEOUT_MS
        ) {
            isEnded = true
        }
    }

    /** 手动重置：清空一切。 */
    fun reset() {
        taps.clear()
        emaBpm = null
        emaAnchorNano = null
        isEnded = false
        lastNano = null
        lastKind = TapKind.First
    }

    /** 当前快照度量。 */
    fun metrics(): Metrics {
        val tapCount = taps.size
        val list = taps.toList()

        // --- 即时 BPM：最近 INSTANT_WINDOW_TAPS 次点击的间隔中位数 → EMA ---
        val instantWindow = list.takeLast(BpmConstants.INSTANT_WINDOW_TAPS)
        val instantIntervals = intervalsMs(instantWindow)
        var instantBpm: Int? = null
        var instantTaps: Int? = null
        if (tapCount >= 3 && instantIntervals.isNotEmpty()) {
            val medianMs = BpmCalculator.median(instantIntervals)
            if (medianMs > 0) {
                val raw = clampBpm(60_000.0 / medianMs)
                val lastTap = instantWindow.last()
                // 仅在出现新 tap 时推进 EMA，避免重复 metrics() 重复平滑
                if (emaAnchorNano != lastTap) {
                    val prevEma = emaBpm
                    emaBpm = if (prevEma == null) {
                        raw
                    } else {
                        BpmConstants.EMA_ALPHA * raw + (1 - BpmConstants.EMA_ALPHA) * prevEma
                    }
                    emaAnchorNano = lastTap
                }
                instantBpm = emaBpm?.toInt()
                instantTaps = instantWindow.size
            }
        }

        val w16 = list.takeLast(BpmConstants.LAST16_TAPS)
        val w32 = list.takeLast(BpmConstants.LAST32_TAPS)
        // Last-16：样本 > 12 才显示；Last-32：样本 ≥ 24 才显示
        val (bpm16, taps16) = windowBpm(
            window = w16,
            minTaps = BpmConstants.LAST16_MIN_TAPS + 1,
        )
        val (bpm32, taps32) = windowBpm(
            window = w32,
            minTaps = BpmConstants.LAST32_MIN_TAPS,
        )
        val u16 = if (taps16 > BpmConstants.LAST16_MIN_TAPS) {
            uniformity(w16)
        } else {
            insufficientUniformity(w16.size)
        }
        val u32 = if (taps32 >= BpmConstants.LAST32_MIN_TAPS) {
            uniformity(w32)
        } else {
            insufficientUniformity(w32.size)
        }

        return Metrics(
            instantBpm = instantBpm,
            instantTaps = instantTaps,
            last16Bpm = bpm16,
            last16Taps = taps16,
            last32Bpm = bpm32,
            last32Taps = taps32,
            uniformity16 = u16,
            uniformity32 = u32,
            tapCount = tapCount,
            isEnded = isEnded,
        )
    }

    /**
     * @param minTaps 窗口内最少样本数（含）才计算 BPM，否则返回 null。
     */
    private fun windowBpm(window: List<Long>, minTaps: Int): Pair<Int?, Int> {
        if (window.size < minTaps) return null to window.size
        val iv = intervalsMs(window)
        if (iv.isEmpty()) return null to window.size
        val avg = iv.average()
        if (avg <= 0) return null to window.size
        return clampBpm(60_000.0 / avg).toInt() to window.size
    }

    private fun insufficientUniformity(windowSize: Int): UniformityStats {
        val intervals = (windowSize - 1).coerceAtLeast(0)
        return UniformityStats(null, null, null, StabilityLevel.Average, intervals)
    }

    private fun uniformity(window: List<Long>): UniformityStats {
        val iv = intervalsMs(window)
        // 至少 3 个间隔（调用方已保证样本门槛，这里仍做兜底）
        if (iv.size < 3) {
            return insufficientUniformity(window.size)
        }
        val mean = iv.average()
        if (mean <= 0) {
            return insufficientUniformity(window.size)
        }
        val variance = iv.sumOf { (it - mean) * (it - mean) } / iv.size
        val std = sqrt(variance)
        val cv = std / mean
        val score = (100 - cv * 100).toInt().coerceIn(0, 100)
        return UniformityStats(cv, std, score, BpmCalculator.stabilityLevelForCv(cv), iv.size)
    }

    private fun intervalsMs(tapsList: List<Long>): List<Double> {
        if (tapsList.size < 2) return emptyList()
        return tapsList.zipWithNext { a, b -> (b - a) / 1_000_000.0 }
    }

    private fun clampBpm(v: Double): Double =
        v.coerceIn(BpmConstants.MIN_BPM.toDouble(), BpmConstants.MAX_BPM.toDouble())

    companion object {
        /** 中位数（偶数个取中间两数平均）。 */
        fun median(values: List<Double>): Double {
            require(values.isNotEmpty()) { "median of empty" }
            val s = values.sorted()
            val n = s.size
            return if (n % 2 == 1) s[n / 2] else (s[n / 2 - 1] + s[n / 2]) / 2.0
        }

        fun stabilityLevelForCv(cv: Double): StabilityLevel = when {
            cv <= 0.03 -> StabilityLevel.VerySteady
            cv <= 0.08 -> StabilityLevel.Steady
            cv <= 0.15 -> StabilityLevel.Average
            else -> StabilityLevel.Unsteady
        }
    }
}
