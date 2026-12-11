package dev.foxlauncher.feature.gestures.navigation

import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test

class NavDotLayoutTest {

    @Test
    fun aPositionSurvivesEncoding() {
        val position = NavDotPosition(right = false, yFraction = 0.25f)
        assertEquals(position, NavDotPosition.decode(position.encode()))
        assertEquals(NavDotPosition.DEFAULT, NavDotPosition.decode(NavDotPosition.DEFAULT.encode()))
    }

    @Test
    fun aMalformedPositionDecodesToNull() {
        for (bad in listOf(null, "", "R", "X:0.5", "L:abc", "R:1.5", "L:-0.1")) assertNull(NavDotPosition.decode(bad), bad)
    }

    @Test
    fun theTopStaysBetweenTheLimits() {
        // 2000 high, 100 dot, 50 from the top, 150 from the bottom: tops from 50 to 1750.
        assertEquals(50, NavDotPosition(true, 0f).top(2000, 100, 50, 150))
        assertEquals(1750, NavDotPosition(true, 1f).top(2000, 100, 50, 150))
        assertEquals(900, NavDotPosition(true, 0.5f).top(2000, 100, 50, 150))
    }

    @Test
    fun letGoTheDotSnapsToTheNearerSideAtTheSameHeight() {
        assertEquals(NavDotPosition(right = false, yFraction = 0.5f), NavDotPosition.snap(100, 900, 1000, 2000, 100, 50, 150))
        assertEquals(NavDotPosition(right = true, yFraction = 0.5f), NavDotPosition.snap(800, 900, 1000, 2000, 100, 50, 150))
        // Dragged past the top or the bottom: held at the limit.
        assertEquals(0f, NavDotPosition.snap(100, -300, 1000, 2000, 100, 50, 150).yFraction)
        assertEquals(1f, NavDotPosition.snap(100, 2500, 1000, 2000, 100, 50, 150).yFraction)
        // A snapped height puts the dot back where it was let go.
        val snapped = NavDotPosition.snap(100, 700, 1000, 2000, 100, 50, 150)
        assertEquals(700, snapped.top(2000, 100, 50, 150))
    }

    @Test
    fun theRowGrowsAwayFromTheEdge() {
        // Left: [dot][Back][Home][Recents].
        assertEquals(0, NavDotCells.dotCell(DotMenu.NAVIGATION, right = false))
        assertEquals(listOf(null, DotItem.BACK, DotItem.HOME, DotItem.RECENTS), (0..3).map { NavDotCells.itemAt(DotMenu.NAVIGATION, false, it) })
        // Right: [Back][Home][Recents][dot].
        assertEquals(3, NavDotCells.dotCell(DotMenu.NAVIGATION, right = true))
        assertEquals(listOf(DotItem.BACK, DotItem.HOME, DotItem.RECENTS, null), (0..3).map { NavDotCells.itemAt(DotMenu.NAVIGATION, true, it) })
        // Volume, right: [down][up][dot].
        assertEquals(listOf(DotItem.VOLUME_DOWN, DotItem.VOLUME_UP, null), (0..2).map { NavDotCells.itemAt(DotMenu.VOLUME, true, it) })
    }

    @Test
    fun cellsOutsideTheRowHoldNothing() {
        assertNull(NavDotCells.itemAt(DotMenu.VOLUME, right = false, cell = -1))
        assertNull(NavDotCells.itemAt(DotMenu.VOLUME, right = false, cell = 3))
    }
}
