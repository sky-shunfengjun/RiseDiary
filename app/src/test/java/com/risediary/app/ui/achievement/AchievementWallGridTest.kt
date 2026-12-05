package com.risediary.app.ui.achievement

import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Test

class AchievementWallGridTest {
    @Test
    fun phoneKeepsTwoColumnsAtDefaultTextSize() {
        assertEquals(2, columnCount(width = 320, fontScale = 1f))
    }

    @Test
    fun narrowPhoneAndLargeTextUseFullWidthCards() {
        assertEquals(1, columnCount(width = 280, fontScale = 1f))
        assertEquals(1, columnCount(width = 320, fontScale = 1.6f))
        assertEquals(1, columnCount(width = 320, fontScale = 2f))
    }

    @Test
    fun wideWindowsUseTheSpaceWithoutCrowdingLargeText() {
        assertEquals(4, columnCount(width = 660, fontScale = 1f))
        assertEquals(2, columnCount(width = 660, fontScale = 2f))
    }

    private fun columnCount(width: Int, fontScale: Float): Int {
        val grid = achievementWallGridCells(fontScale)
        return with(grid) { Density(1f, fontScale).calculateCrossAxisCellSizes(width, 12).size }
    }
}
