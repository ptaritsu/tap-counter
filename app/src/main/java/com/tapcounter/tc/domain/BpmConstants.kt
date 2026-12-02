package com.tapcounter.tc.domain

/**
 * BPM 计算与序列判定的集中常量。
 *
 * 窗口与阈值说明：
 * - [INSTANT_WINDOW_TAPS]：即时 BPM 使用的最近点击数（得到最多 n-1 个间隔，取中位数）。
 * - [EMA_ALPHA]：即时 BPM 的 EMA 平滑系数，越大越跟随最新值。
 * - [LAST16_TAPS] / [LAST32_TAPS]：中长期 BPM 窗口，用窗口内平均间隔换算。
 * - [TIMEOUT_MS]：距上次点击超过该值则当前序列结束；下一次点击开启全新序列并清空 EMA。
 * - [MIN_INTERVAL_MS]：小于该间隔视为误触/连点，忽略本次点击。
 * - [MAX_INTERVAL_MS]：大于该间隔（且未超过 TIMEOUT）视为当前序列重新计数，
 *   清空当前序列 tap 历史，但不算“新序列”（不清 EMA）。
 * - [MIN_BPM] / [MAX_BPM]：展示与内部 rawBpm 的合法范围钳制。
 * - [LAST16_MIN_TAPS] / [LAST32_MIN_TAPS]：Last 窗口 BPM/均匀度的最少样本门槛。
 */
object BpmConstants {
    const val INSTANT_WINDOW_TAPS = 4
    const val EMA_ALPHA = 0.3
    const val LAST16_TAPS = 16
    const val LAST32_TAPS = 32
    const val TIMEOUT_MS = 5000L
    const val MIN_INTERVAL_MS = 200L
    const val MAX_INTERVAL_MS = 3000L
    const val MIN_BPM = 20
    const val MAX_BPM = 200

    /**
     * Last-16 显示门槛：窗口内样本数须 **超过** 该值（即 ≥ 13）才显示 BPM / 基于 / 均匀度。
     * Last-32 显示门槛：窗口内样本数须 **至少** 为 [LAST32_MIN_TAPS]（即 ≥ 24）。
     */
    const val LAST16_MIN_TAPS = 12
    const val LAST32_MIN_TAPS = 24
}
