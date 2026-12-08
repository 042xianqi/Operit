package com.ai.assistance.operit.services.floating

import android.view.WindowManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FloatingWindowGeometryAndroidTest {
    @Test
    fun clampedDragSkipsSubmissionsAndFirstReverseMoveSubmitsImmediately() {
        val params = layoutParams()
        val submittedPositions = mutableListOf<Int>()
        var stateX = -1

        fun dragBy(dx: Int) {
            params.updateFloatingWindowGeometry(
                configure = {
                    it.x = (it.x + dx).coerceIn(0, 100)
                    stateX = it.x
                },
                submit = { submittedPositions += params.x },
            )
        }

        repeat(5) { dragBy(10) }
        assertEquals(emptyList<Int>(), submittedPositions)
        assertEquals(100, stateX)

        dragBy(-2)
        assertEquals(listOf(98), submittedPositions)
        assertEquals(98, stateX)
    }

    @Test
    fun equivalentPixelSizeIsSkippedButAHeightChangeIsSubmittedOnce() {
        val params = layoutParams()
        val submittedSizes = mutableListOf<Pair<Int, Int>>()

        fun scaleTo(scale: Float) {
            params.updateFloatingWindowGeometry(
                configure = {
                    it.width = (320f * scale).toInt()
                    it.height = (480f * scale).toInt()
                },
                submit = { submittedSizes += params.width to params.height },
            )
        }

        scaleTo(1.0004f)
        assertEquals(emptyList<Pair<Int, Int>>(), submittedSizes)

        scaleTo(1.0025f)
        scaleTo(1.0025f)
        assertEquals(listOf(320 to 481), submittedSizes)
    }

    @Test
    fun aSingleChangedGeometryFieldIsSufficientToSubmit() {
        val params = layoutParams()
        var submissions = 0
        val submit = { submissions += 1 }

        params.updateFloatingWindowGeometry({ it.x-- }, submit)
        params.updateFloatingWindowGeometry({ it.y++ }, submit)
        params.updateFloatingWindowGeometry({ it.width++ }, submit)
        params.updateFloatingWindowGeometry({ it.height++ }, submit)

        assertEquals(4, submissions)
    }

    private fun layoutParams() = WindowManager.LayoutParams().apply {
        x = 100
        y = 20
        width = 320
        height = 480
    }
}
