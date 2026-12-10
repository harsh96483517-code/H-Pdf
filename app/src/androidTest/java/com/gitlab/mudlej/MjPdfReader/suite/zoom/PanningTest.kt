// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.zoom

import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import android.graphics.PointF
import android.view.ViewConfiguration
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.suite.actions.FullScreenOverlay
import com.gitlab.mudlej.MjPdfReader.suite.core.GestureLayouts
import com.gitlab.mudlej.MjPdfReader.suite.core.LayoutCount
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import com.gitlab.mudlej.MjPdfReader.suite.state.ReaderState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.ceil

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.SHORT)
class PanningTest : ZoomTestCase() {

    @Test
    @TestId("ZOOM-16")
    fun panningWhileZoomedMovesTheViewport() {
        openReader {
            ReaderCanvas.doubleTapCentre()
            val before = settledFullQuality()
            assertZoom("the double tap must magnify before the drag", MID_ZOOM, before.zoom!!)

            val centre = ReaderCanvas.centre()
            Swipe.drag(PointF(centre.x + DRAG_FROM_PX, centre.y), PointF(centre.x - DRAG_TO_PX, centre.y))
            val after = settledFullQuality()

            assertCrossAxisTravel(before, after, -(DRAG_FROM_PX + DRAG_TO_PX))
            assertNear("a horizontal drag must not move the scroll axis", before.offsetY!!, after.offsetY!!, CROSS_DRIFT_PX)
            assertZoom("a drag must not change the zoom", MID_ZOOM, after.zoom!!)
        }
    }

    @Test
    @TestId("ZOOM-17")
    @TestDuration(DurationCategory.NORMAL)
    fun panningStopsAtThePageEdges() {
        openReader {
            ReaderCanvas.withQueuedInput { ReaderCanvas.doubleTapCentre() }
            assertZoom("the double tap must magnify before the drag", MID_ZOOM, settledFullQuality().zoom!!)

            val near = ReaderCanvas.at(EDGE_NEAR_FRACTION, 0.5f)
            val far = ReaderCanvas.at(EDGE_FAR_FRACTION, 0.5f)

            Swipe.drag(near, far)
            settledFullQuality()
            Swipe.drag(near, far)
            val afterTwo = settledFullQuality()
            Swipe.drag(near, far)
            val atRightEdge = settledFullQuality()

            assertNear(
                "dragging past the right edge must clamp to the lower offset bound",
                ViewportBounds.crossAxisLowerBound(atRightEdge),
                atRightEdge.offsetX!!,
                EDGE_TOLERANCE_PX,
            )
            assertNear(
                "a further drag past the clamped edge must change nothing",
                afterTwo.offsetX!!,
                atRightEdge.offsetX!!,
                EDGE_TOLERANCE_PX,
            )

            Swipe.drag(far, near)
            settledFullQuality()
            Swipe.drag(far, near)
            val backTwo = settledFullQuality()
            Swipe.drag(far, near)
            val atLeftEdge = settledFullQuality()

            assertNear("dragging past the left edge must clamp to zero", 0f, atLeftEdge.offsetX!!, EDGE_TOLERANCE_PX)
            assertNear(
                "a further drag past the clamped edge must change nothing",
                backTwo.offsetX!!,
                atLeftEdge.offsetX!!,
                EDGE_TOLERANCE_PX,
            )
            assertEquals("horizontal panning must not turn a page", 0 as Int?, atLeftEdge.page)
        }
    }

    @Test
    @TestId("ZOOM-18")
    fun aVerticalDragAtTheRestingZoomScrollsToTheNextPage() {
        openReader {
            val before = state()
            assertEquals("the reader must open on the first page", 0 as Int?, before.page)

            val after = dragForwardUntilPage(1, PAGE_DRAG_ATTEMPTS)

            assertEquals("a vertical drag must reach the second page", 1 as Int?, after.page)
            assertTrue(
                "the scroll offset must have moved further into the document, from ${before.offsetY} to ${after.offsetY}",
                after.offsetY!! < before.offsetY!!,
            )
            assertZoom("a drag must not change the zoom", RESTING_ZOOM, after.zoom!!)
        }
    }

    @Test
    @TestId("ZOOM-20")
    fun freeScrollModeLocksAMostlyVerticalDragToTheVerticalAxis() {
        SettingsSeeder.seed(Preferences.browserScrollModeKey, true)

        openReader {
            ReaderCanvas.doubleTapCentre()
            val before = settledFullQuality()
            assertZoom("the double tap must magnify so sideways movement is possible", MID_ZOOM, before.zoom!!)
            assertEquals("free scroll mode must be resolved on", true as Boolean?, before.freeScroll)

            val centre = ReaderCanvas.centre()
            Swipe.drag(
                PointF(centre.x + AXIS_LOCK_DRIFT_PX, centre.y + AXIS_LOCK_TRAVEL_PX),
                PointF(centre.x, centre.y - AXIS_LOCK_TRAVEL_PX),
                AXIS_LOCK_STEPS,
            )
            val after = settledFullQuality()

            assertNear("the axis lock must hold the horizontal offset", before.offsetX!!, after.offsetX!!, EDGE_TOLERANCE_PX)
            assertScrollAxisTravel(before, after, -2f * AXIS_LOCK_TRAVEL_PX, AXIS_LOCK_TOLERANCE_PX)
        }
    }

    @Test
    @TestId("ZOOM-21")
    fun freeScrollModeLocksAMostlySidewaysDragToTheHorizontalAxis() {
        SettingsSeeder.seed(Preferences.browserScrollModeKey, true)

        openReader {
            ReaderCanvas.doubleTapCentre()
            val before = settledFullQuality()
            assertZoom("the double tap must magnify so sideways movement is possible", MID_ZOOM, before.zoom!!)

            val centre = ReaderCanvas.centre()
            Swipe.drag(
                PointF(centre.x + AXIS_LOCK_TRAVEL_PX, centre.y + AXIS_LOCK_DRIFT_PX),
                PointF(centre.x - AXIS_LOCK_TRAVEL_PX, centre.y),
                AXIS_LOCK_STEPS,
            )
            val after = settledFullQuality()

            assertCrossAxisTravel(before, after, -2f * AXIS_LOCK_TRAVEL_PX, AXIS_LOCK_TOLERANCE_PX)
            assertNear("the axis lock must hold the vertical offset", before.offsetY!!, after.offsetY!!, EDGE_TOLERANCE_PX)
        }
    }

    @Test
    @TestId("ZOOM-44")
    fun zoomingOutBelowTheRestingLevelCentresAShortDocument() {
        openReader(ZoomFixtures.LANDSCAPE) {
            Pinch.byRatio(Pinch.maxCloseRatio())
            assertZoom("the pinch must reach the minimum zoom", MIN_ZOOM, settledFullQuality().zoom!!)

            val centre = ReaderCanvas.centre()
            Swipe.drag(PointF(centre.x, centre.y + PUSH_PX), PointF(centre.x, centre.y - PUSH_PX))
            val after = settledFullQuality()

            assertTrue(
                "the whole document must be shorter than the viewport for this test to mean anything, " +
                    "reading a document length of ${after.documentLength} against a viewport of ${after.viewHeight}",
                ViewportBounds.scrollAxisCentred(after),
            )
            assertNear(
                "a document shorter than the viewport must be centred on the scroll axis",
                ViewportBounds.scrollAxisLowerBound(after) / 2f,
                after.offsetY!!,
                EDGE_TOLERANCE_PX,
            )
            assertNear(
                "a page narrower than the viewport must be centred on the cross axis",
                ViewportBounds.crossAxisLowerBound(after) / 2f,
                after.offsetX!!,
                EDGE_TOLERANCE_PX,
            )
            assertZoom("the zoom must stay at the minimum", MIN_ZOOM, after.zoom!!)
        }
    }

    @Test
    @TestId("ZOOM-45")
    fun freeScrollModeKeepsAPageThatFitsTheWidthStillOnASidewaysDrag() {
        SettingsSeeder.seed(Preferences.browserScrollModeKey, true)

        openReader {
            val before = settledFullQuality()
            assertZoom("the page must fit the width so sideways movement is impossible", RESTING_ZOOM, before.zoom!!)

            val centre = ReaderCanvas.centre()
            Swipe.drag(
                PointF(centre.x + AXIS_LOCK_TRAVEL_PX, centre.y + AXIS_LOCK_DRIFT_PX),
                PointF(centre.x - AXIS_LOCK_TRAVEL_PX, centre.y),
                AXIS_LOCK_STEPS,
            )
            val after = settledFullQuality()

            assertNear("a sideways drag must not move the vertical offset", before.offsetY!!, after.offsetY!!, EDGE_TOLERANCE_PX)
            assertNear("a page that fits the width must not move sideways", before.offsetX!!, after.offsetX!!, EDGE_TOLERANCE_PX)
            assertEquals("a sideways drag must not change the page", before.page, after.page)
        }
    }

    @Test
    @TestId("ZOOM-46")
    fun freeScrollModeKeepsASidewaysFlingOffTheVerticalAxis() {
        SettingsSeeder.seed(Preferences.browserScrollModeKey, true)

        openReader {
            ReaderCanvas.doubleTapCentre()
            val before = settledFullQuality()
            assertZoom("the double tap must magnify so sideways movement is possible", MID_ZOOM, before.zoom!!)

            Swipe.fling(ReaderCanvas.at(FLING_START_FRACTION, 0.5f), -FLING_STEP_PX, -FLING_DRIFT_STEP_PX, FLING_STEPS)
            val after = settledFullQuality()

            assertTrue(
                "the fling must move the view sideways, reading ${before.offsetX} then ${after.offsetX}",
                after.offsetX!! < before.offsetX!! - FLING_STEP_PX,
            )
            assertNear("the axis lock must hold the vertical offset through the fling", before.offsetY!!, after.offsetY!!, EDGE_TOLERANCE_PX)
        }
    }

    @Test
    @TestId("ZOOM-47")
    fun freeScrollModeReleasesTheHorizontalLockForASustainedVerticalDrag() {
        SettingsSeeder.seed(Preferences.browserScrollModeKey, true)

        openReader {
            ReaderCanvas.doubleTapCentre()
            val before = settledFullQuality()
            assertZoom("the double tap must magnify so sideways movement is possible", MID_ZOOM, before.zoom!!)

            val centre = ReaderCanvas.centre()
            val gesture = PointerGesture(PointF(centre.x + BREAKOUT_SIDEWAYS_PX, centre.y + AXIS_LOCK_TRAVEL_PX)).downFirst()
            steps(gesture, BREAKOUT_SIDEWAYS_STEPS, -BREAKOUT_SIDEWAYS_PX, 0f)
            steps(gesture, AXIS_LOCK_STEPS, 0f, -2f * AXIS_LOCK_TRAVEL_PX)
            gesture.frame(Swipe.DRAG_SETTLE_MS).up()
            val after = settledFullQuality()

            val heldBack = BREAKOUT_SLOPS * touchSlop()
            assertNear(
                "the horizontal lock must hold back $heldBack px of the vertical drag, then release it",
                2f * AXIS_LOCK_TRAVEL_PX - heldBack,
                before.offsetY!! - after.offsetY!!,
                BREAKOUT_TOLERANCE_PX,
            )
            assertCrossAxisTravel(before, after, -BREAKOUT_SIDEWAYS_PX, BREAKOUT_TOLERANCE_PX)
        }
    }

    @Test
    @TestId("ZOOM-48")
    fun freeScrollModeLocksASteepSidewaysSwipeToTheHorizontalAxis() {
        SettingsSeeder.seed(Preferences.browserScrollModeKey, true)

        openReader {
            ReaderCanvas.doubleTapCentre()
            val before = settledFullQuality()
            assertZoom("the double tap must magnify so sideways movement is possible", MID_ZOOM, before.zoom!!)

            val centre = ReaderCanvas.centre()
            Swipe.drag(
                PointF(centre.x + AXIS_LOCK_TRAVEL_PX, centre.y + STEEP_RISE_PX),
                PointF(centre.x - AXIS_LOCK_TRAVEL_PX, centre.y - STEEP_RISE_PX),
                AXIS_LOCK_STEPS,
            )
            val after = settledFullQuality()

            assertCrossAxisTravel(before, after, -2f * AXIS_LOCK_TRAVEL_PX, AXIS_LOCK_TOLERANCE_PX)
            assertNear("the axis lock must hold the vertical offset", before.offsetY!!, after.offsetY!!, EDGE_TOLERANCE_PX)
        }
    }

    @Test
    @TestId("ZOOM-49")
    fun freeScrollModeLocksASidewaysSwipeThatStartsWithAVerticalRollToTheHorizontalAxis() {
        SettingsSeeder.seed(Preferences.browserScrollModeKey, true)

        openReader {
            ReaderCanvas.doubleTapCentre()
            val before = settledFullQuality()
            assertZoom("the double tap must magnify so sideways movement is possible", MID_ZOOM, before.zoom!!)

            val slop = touchSlop()
            val centre = ReaderCanvas.centre()
            val gesture = PointerGesture(PointF(centre.x + AXIS_LOCK_TRAVEL_PX, centre.y)).downFirst()
            roll(gesture, -ROLL_MINOR_SLOPS * slop, -ROLL_MAJOR_SLOPS * slop)
            steps(gesture, AXIS_LOCK_STEPS, -2f * AXIS_LOCK_TRAVEL_PX, 0f)
            gesture.frame(Swipe.DRAG_SETTLE_MS).up()
            val after = settledFullQuality()

            assertNear("the page must return to the height it started at", before.offsetY!!, after.offsetY!!, EDGE_TOLERANCE_PX)
            assertCrossAxisTravel(before, after, -2f * AXIS_LOCK_TRAVEL_PX, AXIS_LOCK_TOLERANCE_PX)
        }
    }

    @Test
    @TestId("ZOOM-50")
    fun freeScrollModeKeepsAVerticalSwipeThatStartsWithASidewaysRollOnTheVerticalAxis() {
        SettingsSeeder.seed(Preferences.browserScrollModeKey, true)

        openReader {
            ReaderCanvas.doubleTapCentre()
            val before = settledFullQuality()
            assertZoom("the double tap must magnify so sideways movement is possible", MID_ZOOM, before.zoom!!)

            val slop = touchSlop()
            val centre = ReaderCanvas.centre()
            val gesture = PointerGesture(PointF(centre.x, centre.y + AXIS_LOCK_TRAVEL_PX)).downFirst()
            roll(gesture, ROLL_MAJOR_SLOPS * slop, -ROLL_MINOR_SLOPS * slop)
            steps(gesture, AXIS_LOCK_STEPS, 0f, -2f * AXIS_LOCK_TRAVEL_PX)
            gesture.frame(Swipe.DRAG_SETTLE_MS).up()
            val after = settledFullQuality()

            assertNear("a vertical swipe must not move the page sideways", before.offsetX!!, after.offsetX!!, EDGE_TOLERANCE_PX)
            assertNear(
                "a vertical swipe must scroll by the whole of its travel",
                2f * AXIS_LOCK_TRAVEL_PX + ROLL_MINOR_SLOPS * slop,
                before.offsetY!! - after.offsetY!!,
                BREAKOUT_TOLERANCE_PX,
            )
        }
    }

    @Test
    @TestId("ZOOM-51")
    fun freeScrollModeReleasesTheVerticalLockForASustainedSidewaysDrag() {
        SettingsSeeder.seed(Preferences.browserScrollModeKey, true)

        openReader {
            ReaderCanvas.doubleTapCentre()
            val before = settledFullQuality()
            assertZoom("the double tap must magnify so sideways movement is possible", MID_ZOOM, before.zoom!!)

            val centre = ReaderCanvas.centre()
            val gesture = PointerGesture(PointF(centre.x + TURN_SIDEWAYS_PX / 2f, centre.y + TURN_VERTICAL_PX)).downFirst()
            steps(gesture, TURN_VERTICAL_STEPS, 0f, -TURN_VERTICAL_PX)
            gesture.frame(Swipe.DRAG_SETTLE_MS)
            steps(gesture, TURN_SIDEWAYS_STEPS, -TURN_SIDEWAYS_PX, -TURN_DRIFT_PX)
            gesture.frame(Swipe.DRAG_SETTLE_MS).up()
            val after = settledFullQuality()

            val stepX = TURN_SIDEWAYS_PX / TURN_SIDEWAYS_STEPS
            val stepY = TURN_DRIFT_PX / TURN_SIDEWAYS_STEPS
            val heldSteps = ceil(BREAKOUT_SLOPS * touchSlop() / (stepX - BREAKOUT_DRAIN * stepY)).toInt() - 1
            assertNear(
                "the page must keep following the finger up and down through the turn, with no jump back",
                TURN_VERTICAL_PX + TURN_DRIFT_PX,
                before.offsetY!! - after.offsetY!!,
                BREAKOUT_TOLERANCE_PX,
            )
            assertCrossAxisTravel(before, after, -(TURN_SIDEWAYS_PX - heldSteps * stepX), BREAKOUT_TOLERANCE_PX)
        }
    }

    @Test
    @TestId("ZOOM-52")
    fun freeScrollModeReleasesBothAxesForASustainedDiagonalDrag() {
        SettingsSeeder.seed(Preferences.browserScrollModeKey, true)

        openReader {
            ReaderCanvas.doubleTapCentre()
            val before = settledFullQuality()
            assertZoom("the double tap must magnify so sideways movement is possible", MID_ZOOM, before.zoom!!)

            val centre = ReaderCanvas.centre()
            val gesture = PointerGesture(PointF(centre.x + DIAGONAL_PX / 2f, centre.y + AXIS_LOCK_TRAVEL_PX)).downFirst()
            steps(gesture, TURN_VERTICAL_STEPS, 0f, -TURN_VERTICAL_PX)
            gesture.frame(Swipe.DRAG_SETTLE_MS)
            steps(gesture, DIAGONAL_STEPS, -DIAGONAL_PX, -DIAGONAL_PX)
            gesture.frame(Swipe.DRAG_SETTLE_MS).up()
            val after = settledFullQuality()

            val step = DIAGONAL_PX / DIAGONAL_STEPS
            val heldSteps = ceil(BREAKOUT_SLOPS * touchSlop() / (step - BREAKOUT_DRAIN * step)).toInt() - 1
            assertNear(
                "the vertical axis must follow the whole drag",
                TURN_VERTICAL_PX + DIAGONAL_PX,
                before.offsetY!! - after.offsetY!!,
                BREAKOUT_TOLERANCE_PX,
            )
            assertCrossAxisTravel(before, after, -(DIAGONAL_PX - heldSteps * step), DIAGONAL_TOLERANCE_PX)
        }
    }

    @Test
    @TestId("ZOOM-53")
    fun freeScrollModeKeepsAPageThatFitsTheWidthStillOnASidewaysSwipeThatStartsWithAVerticalRoll() {
        SettingsSeeder.seed(Preferences.browserScrollModeKey, true)

        openReader {
            val before = settledFullQuality()
            assertZoom("the page must fit the width so sideways movement is impossible", RESTING_ZOOM, before.zoom!!)

            val slop = touchSlop()
            val centre = ReaderCanvas.centre()
            val gesture = PointerGesture(PointF(centre.x + AXIS_LOCK_TRAVEL_PX, centre.y)).downFirst()
            roll(gesture, -ROLL_MINOR_SLOPS * slop, -ROLL_MAJOR_SLOPS * slop)
            steps(gesture, AXIS_LOCK_STEPS, -2f * AXIS_LOCK_TRAVEL_PX, 0f)
            gesture.frame(Swipe.DRAG_SETTLE_MS).up()
            val after = settledFullQuality()

            assertNear("the page must return to the height it started at", before.offsetY!!, after.offsetY!!, EDGE_TOLERANCE_PX)
            assertNear("a page that fits the width must not move sideways", before.offsetX!!, after.offsetX!!, EDGE_TOLERANCE_PX)
            assertEquals("a sideways swipe must not change the page", before.page, after.page)
        }
    }

    @Test
    @TestId("ZOOM-54")
    fun scrollingByDraggingDoesNotLayOutTheReaderScreen() {
        SettingsSeeder.seed(Preferences.hideDelayKey, LONG_HIDE_DELAY_MS)

        openReader(ZoomFixtures.LARGE) {
            val before = settledFullQuality()

            val layouts = dragThroughAPageBoundary()
            val after = settled()

            assertTrue(
                "the drag must scroll past the first page, from ${before.page} to ${after.page}",
                after.page!! > before.page!!,
            )
            assertEquals(
                "scrolling by dragging laid the reader screen out again: ${layouts.describe()}",
                0,
                layouts.passes,
            )
        }
    }

    @Test
    @TestId("ZOOM-55")
    fun scrollingWithTheFullscreenOverlayShowingDoesNotLayOutTheReaderScreen() {
        SettingsSeeder.seed(Preferences.hideDelayKey, LONG_HIDE_DELAY_MS)

        openReader(ZoomFixtures.LARGE) {
            enterFullscreen()
            revealFullscreenOverlay()
            settledFullQuality()

            var overlayShownWhileCounting = false
            val layouts = dragThroughAPageBoundary { overlayShownWhileCounting = FullScreenOverlay.isColumnVisible() }

            assertTrue("the overlay buttons must still be showing when counting stops", overlayShownWhileCounting)
            assertEquals(
                "scrolling with the fullscreen overlay showing laid the reader screen out again: " +
                    layouts.describe(),
                0,
                layouts.passes,
            )
        }
    }

    private fun dragThroughAPageBoundary(whileCounting: () -> Unit = {}): LayoutCount =
        GestureLayouts.drag(
            from = ReaderCanvas.at(0.5f, LAYOUT_DRAG_FROM_FRACTION),
            engage = ReaderCanvas.at(0.5f, LAYOUT_DRAG_ENGAGE_FRACTION),
            legs = listOf(
                ReaderCanvas.at(0.5f, LAYOUT_DRAG_FAR_FRACTION),
                ReaderCanvas.at(0.5f, LAYOUT_DRAG_BACK_FRACTION),
            ),
            whileCounting = whileCounting,
        )

    private fun touchSlop(): Int = ViewConfiguration.get(TestEnvironment.targetContext).scaledTouchSlop

    private fun roll(gesture: PointerGesture, dx: Float, dy: Float) = steps(gesture, ROLL_STEPS, dx, dy)

    private fun steps(gesture: PointerGesture, count: Int, dx: Float, dy: Float) {
        repeat(count) {
            gesture.offsetBy(0, dx / count, dy / count).frame(Swipe.DRAG_STEP_MS)
        }
    }

    private fun assertCrossAxisTravel(
        before: ReaderState,
        after: ReaderState,
        wanted: Float,
        tolerance: Float = DRAG_TOLERANCE_PX,
    ) {
        val expected = ViewportBounds.expectedCrossAxisOffset(after, ViewportBounds.crossAxisOffset(before) + wanted)
        assertTrue(
            "the drag must move the cross axis to about $expected, but it reads ${ViewportBounds.crossAxisOffset(after)}",
            abs(ViewportBounds.crossAxisOffset(after) - expected) <= tolerance,
        )
    }

    private companion object {
        const val DRAG_FROM_PX = 250f
        const val DRAG_TO_PX = 50f
        const val CROSS_DRIFT_PX = 20f
        const val EDGE_TOLERANCE_PX = 2f
        const val EDGE_NEAR_FRACTION = 0.9f
        const val EDGE_FAR_FRACTION = 0.1f
        const val PAGE_DRAG_ATTEMPTS = 8
        const val AXIS_LOCK_TRAVEL_PX = 300f
        const val AXIS_LOCK_DRIFT_PX = 40f
        const val AXIS_LOCK_STEPS = 100
        const val AXIS_LOCK_TOLERANCE_PX = 60f
        const val PUSH_PX = 400f
        const val FLING_START_FRACTION = 0.85f
        const val FLING_STEP_PX = 120f
        const val FLING_DRIFT_STEP_PX = 15f
        const val FLING_STEPS = 6
        const val BREAKOUT_SIDEWAYS_PX = 200f
        const val BREAKOUT_SIDEWAYS_STEPS = 20
        const val BREAKOUT_SLOPS = 3
        const val STEEP_RISE_PX = 200f
        const val BREAKOUT_TOLERANCE_PX = 12f
        const val BREAKOUT_DRAIN = 0.75f
        const val ROLL_STEPS = 5
        const val ROLL_MAJOR_SLOPS = 1.25f
        const val ROLL_MINOR_SLOPS = 0.75f
        const val TURN_VERTICAL_PX = 200f
        const val TURN_VERTICAL_STEPS = 20
        const val TURN_SIDEWAYS_PX = 300f
        const val TURN_SIDEWAYS_STEPS = 50
        const val TURN_DRIFT_PX = 50f
        const val DIAGONAL_PX = 360f
        const val DIAGONAL_STEPS = 60
        const val DIAGONAL_TOLERANCE_PX = 30f
        const val LONG_HIDE_DELAY_MS = 120_000
        const val LAYOUT_DRAG_FROM_FRACTION = 0.9f
        const val LAYOUT_DRAG_ENGAGE_FRACTION = 0.8f
        const val LAYOUT_DRAG_FAR_FRACTION = 0.1f
        const val LAYOUT_DRAG_BACK_FRACTION = 0.3f
    }
}
