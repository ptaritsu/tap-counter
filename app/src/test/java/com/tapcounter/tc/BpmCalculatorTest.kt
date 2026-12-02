package com.tapcounter.tc

import com.tapcounter.tc.domain.BpmCalculator
import com.tapcounter.tc.domain.BpmConstants
import com.tapcounter.tc.domain.StabilityLevel
import com.tapcounter.tc.domain.TapKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * BpmCalculator 单元测试。
 * 时间戳单位为纳秒，与 System.nanoTime 一致。
 */
class BpmCalculatorTest {

    private lateinit var calc: BpmCalculator

    private val ms = 1_000_000L // 1ms in nanos
    private val s = 1_000_000_000L // 1s in nanos

    @Before
    fun setUp() {
        calc = BpmCalculator()
    }

    /** 以固定间隔注入 n 次点击，返回最后一次后的度量。 */
    private fun tapInterval(intervalMs: Long, times: Int, startNano: Long = 0L): Long {
        var t = startNano
        repeat(times) {
            calc.onTap(t)
            t += intervalMs * ms
        }
        // 最后一次再点一下使 times 次点击完成（times 次点击 = times 次 onTap）
        // 上面循环已点 times 次，但最后一次后 t 已前进；返回末次 nano
        return t - intervalMs * ms
    }

    /** 连续 times 次点击，间隔 intervalMs，从 start 开始。 */
    private fun runTaps(intervalMs: Long, times: Int, startNano: Long = 0L) {
        var t = startNano
        repeat(times) {
            calc.onTap(t)
            t += intervalMs * ms
        }
    }

    @Test
    fun oneSecondInterval_about60Bpm() {
        runTaps(intervalMs = 1000, times = 8)
        val m = calc.metrics()
        assertNotNull(m.instantBpm)
        assertEquals(60.0, m.instantBpm!!.toDouble(), 1.0)
        // 8 ≤ 12：Last-16/32 样本不足，显示 --
        assertNull(m.last16Bpm)
        assertNull(m.last32Bpm)
        assertEquals(8, m.tapCount)
    }

    @Test
    fun last16_showsOnlyWhenSamplesOver12() {
        // 12 次：不显示
        runTaps(intervalMs = 1000, times = 12)
        assertNull(calc.metrics().last16Bpm)
        assertNull(calc.metrics().uniformity16.cv)
        // 第 13 次：超过 12，显示（runTaps(12) 末次在 11_000ms，下次 12_000ms）
        calc.onTap(12_000L * ms)
        val m = calc.metrics()
        assertNotNull(m.last16Bpm)
        assertEquals(60.0, m.last16Bpm!!.toDouble(), 1.0)
        assertNotNull(m.uniformity16.cv)
        // Last-32 仍不足 24
        assertNull(m.last32Bpm)
        assertNull(m.uniformity32.cv)
    }

    @Test
    fun last32_showsOnlyWhenSamplesAtLeast24() {
        runTaps(intervalMs = 1000, times = 23)
        var m = calc.metrics()
        assertNotNull(m.last16Bpm)
        assertNull(m.last32Bpm)
        assertNull(m.uniformity32.cv)

        // runTaps(23) 末次在 22_000ms，下次 23_000ms
        calc.onTap(23_000L * ms)
        m = calc.metrics()
        assertNotNull(m.last32Bpm)
        assertEquals(60.0, m.last32Bpm!!.toDouble(), 1.0)
        assertNotNull(m.uniformity32.cv)
        assertEquals(24, m.last32Taps)
    }

    @Test
    fun halfSecondInterval_about120Bpm() {
        runTaps(intervalMs = 500, times = 8)
        val m = calc.metrics()
        assertNotNull(m.instantBpm)
        assertEquals(120.0, m.instantBpm!!.toDouble(), 1.0)
        // 8 次不足 Last-16/32 门槛
        assertNull(m.last16Bpm)
        assertNull(m.last32Bpm)
    }

    @Test
    fun fewerThanTwoTaps_returnsNullBpm() {
        calc.onTap(0L)
        var m = calc.metrics()
        assertNull(m.instantBpm)
        assertNull(m.last16Bpm)
        assertNull(m.last32Bpm)
        assertEquals(1, m.tapCount)

        calc.onTap(s) // 2 taps still need >=3 for display
        m = calc.metrics()
        assertNull(m.instantBpm)
        assertNull(m.last16Bpm)
        assertEquals(2, m.tapCount)
    }

    @Test
    fun intervalBelow200ms_ignored() {
        // 三次有效 1s 点击
        runTaps(intervalMs = 1000, times = 3)
        val before = calc.metrics().tapCount
        // 过快点击（50ms）
        val kind = calc.onTap(2_000L * ms + 50 * ms) // 相对上次略增 50ms
        // 上面 runTaps 最后一次在 t=2000ms；再 +50ms
        assertEquals(TapKind.TooFast, kind)
        val after = calc.metrics()
        assertEquals(before, after.tapCount)
        // 再按合法 1s 间隔：基准仍是上次有效 tap
        val lastValid = 2_000L * ms
        val kind2 = calc.onTap(lastValid + 1000 * ms)
        assertEquals(TapKind.Valid, kind2)
        assertEquals(before + 1, calc.metrics().tapCount)
    }

    @Test
    fun intervalAbove3000ms_restartCounting_notNewSequence() {
        // 建立序列与 EMA
        runTaps(intervalMs = 1000, times = 5)
        val bpmBefore = calc.metrics().instantBpm
        assertNotNull(bpmBefore)

        val last = 4_000L * ms
        // 间隔 3500ms → RestartCounting（>3000 且 <=5000）
        val kind = calc.onTap(last + 3500 * ms)
        assertEquals(TapKind.RestartCounting, kind)

        val m = calc.metrics()
        // 当前序列历史被清空，仅剩本次 1 次 tap
        assertEquals(1, m.tapCount)
        assertNull(m.last16Bpm)
        // 非新序列：EMA 保留，后续满 3 tap 后 instant 可恢复
        // 连续再点 2 次（1s 间隔）
        val base = last + 3500 * ms
        calc.onTap(base + 1000 * ms)
        calc.onTap(base + 2000 * ms)
        val m2 = calc.metrics()
        assertEquals(3, m2.tapCount)
        assertNotNull(m2.instantBpm)
        // EMA 未因 Restart 清空 → 仍接近原 60
        assertEquals(60.0, m2.instantBpm!!.toDouble(), 2.0)
    }

    @Test
    fun intervalAbove5000ms_newSequence() {
        runTaps(intervalMs = 1000, times = 5)
        val last = 4_000L * ms
        val kind = calc.onTap(last + 5500 * ms)
        assertEquals(TapKind.NewSequence, kind)

        val m = calc.metrics()
        assertEquals(1, m.tapCount)
        assertNull(m.instantBpm)
        assertNull(m.last16Bpm)
        // 新序列清空 EMA：再点满 3 次后 instant 由新样本决定
        val base = last + 5500 * ms
        calc.onTap(base + 1000 * ms)
        calc.onTap(base + 2000 * ms)
        val m2 = calc.metrics()
        assertEquals(60.0, m2.instantBpm!!.toDouble(), 1.0)
    }

    @Test
    fun timeout_marksEnded_andNextTapStartsNewSequence() {
        runTaps(intervalMs = 1000, times = 4)
        val lastTap = 3_000L * ms
        // 超时检查
        calc.checkTimeout(lastTap + 5100 * ms)
        assertTrue(calc.isEnded)
        assertTrue(calc.metrics().isEnded)
        // 结果保留
        assertEquals(4, calc.metrics().tapCount)
        assertNotNull(calc.metrics().instantBpm)

        // 下一次点击 → 新序列
        val kind = calc.onTap(lastTap + 6000 * ms)
        assertEquals(TapKind.NewSequence, kind)
        assertFalse(calc.isEnded)
        assertEquals(1, calc.metrics().tapCount)
    }

    @Test
    fun cv_calculation_correct() {
        // 间隔序列：200,300,200,300 …
        // mean = 250, deviations ±50, population std = 50, CV = 0.2
        // 需 13 次点击（12 个间隔）才能过 Last-16 门槛
        var t = 0L
        val intervals = List(12) { i -> if (i % 2 == 0) 200L else 300L }
        calc.onTap(t)
        for (iv in intervals) {
            t += iv * ms
            calc.onTap(t)
        }
        val m = calc.metrics()
        assertEquals(13, m.tapCount)
        val u = m.uniformity16
        assertNotNull(u.cv)
        // mean = 250, std = 50, cv = 0.2
        assertEquals(0.2, u.cv!!, 1e-9)
        assertEquals(50.0, u.stdMs!!, 1e-9)
        // score = clamp(100 - 20, 0, 100) = 80
        assertEquals(80, u.score)
        // 20% > 15% → Unsteady
        assertEquals(StabilityLevel.Unsteady, u.level)
        assertEquals(intervals.size, u.intervalCount)
    }

    @Test
    fun uniformity_insufficientSamples_null() {
        runTaps(intervalMs = 1000, times = 3) // 2 个间隔，远低于门槛
        val m = calc.metrics()
        assertNull(m.uniformity16.cv)
        assertNull(m.uniformity16.score)
        assertEquals(2, m.uniformity16.intervalCount)
        assertNull(m.uniformity32.cv)
    }

    @Test
    fun stabilityLevels_boundaries() {
        assertEquals(StabilityLevel.VerySteady, BpmCalculator.stabilityLevelForCv(0.03))
        assertEquals(StabilityLevel.Steady, BpmCalculator.stabilityLevelForCv(0.0301))
        assertEquals(StabilityLevel.Steady, BpmCalculator.stabilityLevelForCv(0.08))
        assertEquals(StabilityLevel.Average, BpmCalculator.stabilityLevelForCv(0.0801))
        assertEquals(StabilityLevel.Average, BpmCalculator.stabilityLevelForCv(0.15))
        assertEquals(StabilityLevel.Unsteady, BpmCalculator.stabilityLevelForCv(0.1501))
    }

    @Test
    fun reset_clearsEverything() {
        runTaps(intervalMs = 1000, times = 6)
        calc.reset()
        val m = calc.metrics()
        assertEquals(0, m.tapCount)
        assertNull(m.instantBpm)
        assertNull(m.last16Bpm)
        assertFalse(m.isEnded)
    }

    @Test
    fun constants_matchSpec() {
        assertEquals(4, BpmConstants.INSTANT_WINDOW_TAPS)
        assertEquals(0.3, BpmConstants.EMA_ALPHA, 1e-9)
        assertEquals(16, BpmConstants.LAST16_TAPS)
        assertEquals(32, BpmConstants.LAST32_TAPS)
        assertEquals(5000L, BpmConstants.TIMEOUT_MS)
        assertEquals(200L, BpmConstants.MIN_INTERVAL_MS)
        assertEquals(3000L, BpmConstants.MAX_INTERVAL_MS)
        assertEquals(20, BpmConstants.MIN_BPM)
        assertEquals(200, BpmConstants.MAX_BPM)
        assertEquals(12, BpmConstants.LAST16_MIN_TAPS)
        assertEquals(24, BpmConstants.LAST32_MIN_TAPS)
    }

    @Test
    fun median_evenAndOdd() {
        assertEquals(2.0, BpmCalculator.median(listOf(1.0, 2.0, 3.0)), 1e-9)
        assertEquals(2.5, BpmCalculator.median(listOf(1.0, 2.0, 3.0, 4.0)), 1e-9)
    }
}
