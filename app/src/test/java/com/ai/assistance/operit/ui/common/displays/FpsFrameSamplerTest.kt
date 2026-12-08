package com.ai.assistance.operit.ui.common.displays

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FpsFrameSamplerTest {
    @Test fun publishesOncePerSecondAt60And120Hz() {
        for (rate in listOf(60, 120)) {
            val sampler = FpsFrameSampler()
            for (frame in 0..2 * rate) {
                val sample = sampler.recordFrame(frame * 1_000_000_000L / rate)
                val expected = if (frame > 0 && frame % rate == 0) rate else null
                assertEquals("$rate Hz, 第 $frame 帧", expected, sample)
            }
        }
    }

    @Test fun calculatesRateUsingActualElapsedTimeForSlowFrames() {
        val sampler = FpsFrameSampler()
        assertNull(sampler.recordFrame(10_000_000_000L))
        assertNull(sampler.recordFrame(10_800_000_000L))
        assertEquals(1, sampler.recordFrame(12_000_000_000L))
        assertEquals(1, sampler.recordFrame(13_000_000_000L))
    }
}