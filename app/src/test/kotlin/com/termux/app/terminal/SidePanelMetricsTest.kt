package com.termux.app.terminal

import com.termux.app.ai.PanelMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the two side panels being one design.
 *
 * They can be open at the same time and are the same kind of object, so any rule that applies to one
 * must apply to the other. Two independently tuned widths made the screen lopsided, and nothing in the
 * build would have caught it: both values were individually reasonable.
 */
class SidePanelMetricsTest {

    private val screens = listOf(720, 1080, 1440, 1920, 2560)
    private val densities = listOf(1f, 1.5f, 2f, 2.75f, 3f, 4f)

    @Test
    fun `both panels resolve to the same width on every screen`() {
        screens.forEach { screen ->
            densities.forEach { density ->
                assertEquals(
                    "screen=$screen density=$density",
                    SidePanelMetrics.widthPx(screen, density),
                    PanelMetrics.widthPx(screen, density),
                )
                assertEquals(
                    "screen=$screen density=$density",
                    SidePanelMetrics.widthPx(screen, density),
                    SessionPanelMetrics.widthPx(screen, density),
                )
            }
        }
    }

    @Test
    fun `a single panel leaves the terminal the majority of the screen`() {
        screens.forEach { screen ->
            densities.forEach { density ->
                val panel = SidePanelMetrics.widthPx(screen, density)
                assertTrue(
                    "screen=$screen density=$density panel=$panel must stay under half",
                    panel < screen * 0.5,
                )
            }
        }
    }

    @Test
    fun `both panels open still leave the terminal usable`() {
        // The reason the shared fraction is not larger: two of them have to fit side by side with a
        // readable terminal between, which is exactly the state the user compared in the first place.
        screens.forEach { screen ->
            densities.forEach { density ->
                val both = SidePanelMetrics.widthPx(screen, density) * 2
                assertTrue(
                    "screen=$screen density=$density both=$both leaves too little terminal",
                    both < screen * 0.8,
                )
            }
        }
    }

    @Test
    fun `the panel is never a sliver on a narrow screen`() {
        val panel = SidePanelMetrics.widthPx(720, 1f)
        assertTrue("panel=$panel", panel >= 200)
    }

    @Test
    fun `a tablet panel is capped`() {
        val panel = SidePanelMetrics.widthPx(2560, 2f)
        assertTrue("panel=$panel must not grow with the screen", panel <= SidePanelMetrics.CEILING_DP * 2)
    }

    @Test
    fun `a degenerate width resolves to zero`() {
        assertEquals(0, SidePanelMetrics.widthPx(0, 3f))
    }
}
