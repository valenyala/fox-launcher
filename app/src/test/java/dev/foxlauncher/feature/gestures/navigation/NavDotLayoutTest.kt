package dev.foxlauncher.feature.gestures.navigation

import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
        val cells = NavDotCells.of(fullScreenGesturesSwitch = false)
        // Left: [dot][Back][Home][Recents][down][up].
        assertEquals(0, cells.dotCell(right = false))
        assertEquals(
            listOf(null, DotItem.BACK, DotItem.HOME, DotItem.RECENTS, DotItem.VOLUME_DOWN, DotItem.VOLUME_UP),
            (0..5).map { cells.itemAt(false, it) },
        )
        // Right: [Back][Home][Recents][down][up][dot].
        assertEquals(5, cells.dotCell(right = true))
        assertEquals(
            listOf(DotItem.BACK, DotItem.HOME, DotItem.RECENTS, DotItem.VOLUME_DOWN, DotItem.VOLUME_UP, null),
            (0..5).map { cells.itemAt(true, it) },
        )
    }

    @Test
    fun theFullScreenGesturesSwitchComesLast() {
        val cells = NavDotCells.of(fullScreenGesturesSwitch = true)
        assertEquals(7, cells.count)
        // Left: [dot][Back][Home][Recents][down][up][switch].
        assertEquals(0, cells.dotCell(right = false))
        assertEquals(
            listOf(null, DotItem.BACK, DotItem.HOME, DotItem.RECENTS, DotItem.VOLUME_DOWN, DotItem.VOLUME_UP, DotItem.FULL_SCREEN_GESTURES),
            (0..6).map { cells.itemAt(false, it) },
        )
        // Right: [Back][Home][Recents][down][up][switch][dot].
        assertEquals(6, cells.dotCell(right = true))
        assertEquals(DotItem.FULL_SCREEN_GESTURES, cells.itemAt(true, 5))
        assertNull(cells.itemAt(true, 6))
        assertNull(cells.itemAt(true, 7))
    }

    @Test
    fun withoutTheSwitchTheRowHasNoSwitch() {
        val cells = NavDotCells.of(fullScreenGesturesSwitch = false)
        assertEquals(6, cells.count)
        assertFalse((0 until cells.count).any { cells.itemAt(false, it) == DotItem.FULL_SCREEN_GESTURES })
    }

    @Test
    fun cellsOutsideTheRowHoldNothing() {
        val cells = NavDotCells.of(fullScreenGesturesSwitch = false)
        assertNull(cells.itemAt(right = false, cell = -1))
        assertNull(cells.itemAt(right = false, cell = 6))
    }

    @Test
    fun theOpenRowNarrowsItsCellsOnlyWhenItWouldNotFit() {
        val cells = NavDotCells.of(fullScreenGesturesSwitch = false)
        assertEquals(48, cells.width(size = 48, available = 1000))
        // Six 72s are 432, wider than 400: each cell gets 400 / 6.
        assertEquals(66, cells.width(size = 72, available = 400))
        // With the switch, seven: 400 / 7.
        assertEquals(57, NavDotCells.of(fullScreenGesturesSwitch = true).width(size = 72, available = 400))
    }
}
