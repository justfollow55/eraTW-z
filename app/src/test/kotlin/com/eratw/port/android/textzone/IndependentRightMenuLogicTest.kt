package com.eratw.port.android.textzone

import com.eratw.port.core.host.ConsoleOption
import com.eratw.port.core.host.OptionOrigin
import com.eratw.port.core.host.OptionVisual
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IndependentRightMenuLogicTest {

    private fun opt(
        value: Any,
        label: String,
        lineSerial: Long = 10L,
        startCol: Int = 0,
        ordinal: Int? = null,
        printsOwnNumber: Boolean = false,
        colorRgb: Int? = null,
        visual: OptionVisual = OptionVisual.TEXT,
    ): ConsoleOption = ConsoleOption(
        value = value,
        label = label,
        origin = OptionOrigin.EXPLICIT,
        lineSerial = lineSerial,
        startCol = startCol,
        endCol = startCol + label.length.coerceAtLeast(1),
        ordinal = ordinal,
        printsOwnNumber = printsOwnNumber,
        colorRgb = colorRgb,
        visual = visual,
    )

    @Test
    fun buildProjection_filtersHiddenAndUnnumberedAndExemptsPalette() {
        val normal = opt(300L, "会话", lineSerial = 1L, ordinal = 300, printsOwnNumber = true)
        val hidden = opt(301L, "泡茶", lineSerial = 1L, ordinal = 301, printsOwnNumber = true)
        val unnumbered = opt("cfg", "CONFIG", lineSerial = 2L)
        val palette = (0 until 10).map { i ->
            opt(
                value = 80000L + i,
                label = "■",
                lineSerial = 3L,
                startCol = i,
                colorRgb = 0x112233 + i * 0x050505,
                visual = OptionVisual.COLOR_SWATCH,
            )
        }
        val all = listOf(normal, hidden, unnumbered) + palette

        val proj = IndependentRightMenuLogic.buildProjection(
            allOptions = all,
            actionTabs = emptyList(),
            activeTabId = IndependentRightMenuLogic.TAB_ALL_ID,
            hiddenLabels = setOf("泡茶"),
            hideUnnumbered = true,
            pinnedValues = listOf("300", "999"),
            searchQuery = "",
            columnsPerRow = 2,
        )

        assertEquals(2, proj.hiddenCount)
        // 调色板全部保留 + 会话保留
        assertEquals(11, proj.filteredOptions.size)
        assertTrue(proj.displayRows.any { it is IndependentRightMenuLogic.MenuRow.PaletteRow })
        // 置顶区仅返回当前屏存在的 300
        assertEquals(listOf("300"), proj.visiblePinned.map { it.submitValue })
    }

    @Test
    fun buildProjection_filtersByCategoryAndSearchQuery() {
        val talk = opt(300L, "会话", lineSerial = 1L, ordinal = 300, printsOwnNumber = true)
        val move = opt(400L, "移动", lineSerial = 2L, ordinal = 400, printsOwnNumber = true)
        val tabs = listOf(
            ActionCategoryTab("social", "互动", listOf(talk)),
            ActionCategoryTab("move", "行动", listOf(move)),
        )

        val byTab = IndependentRightMenuLogic.buildProjection(
            allOptions = listOf(talk, move),
            actionTabs = tabs,
            activeTabId = "move",
            hiddenLabels = emptySet(),
            hideUnnumbered = false,
            pinnedValues = emptyList(),
            searchQuery = "",
            columnsPerRow = 2,
        )
        assertEquals(3, byTab.tabs.size)
        assertEquals(listOf("400"), byTab.filteredOptions.map { it.submitValue })

        val bySearch = IndependentRightMenuLogic.buildProjection(
            allOptions = listOf(talk, move),
            actionTabs = tabs,
            activeTabId = IndependentRightMenuLogic.TAB_ALL_ID,
            hiddenLabels = emptySet(),
            hideUnnumbered = false,
            pinnedValues = emptyList(),
            searchQuery = "300",
            columnsPerRow = 2,
        )
        assertEquals(listOf("300"), bySearch.filteredOptions.map { it.submitValue })
    }

    @Test
    fun groupIntoRows_packsNormalChipsAndSplitsPalette() {
        val c1 = opt(1L, "A", lineSerial = 1L, startCol = 0)
        val c2 = opt(2L, "B", lineSerial = 1L, startCol = 2)
        val c3 = opt(3L, "C", lineSerial = 1L, startCol = 4)
        val rows = IndependentRightMenuLogic.groupIntoRows(listOf(c1, c2, c3), columnsPerRow = 2)
        assertEquals(2, rows.size)
        assertEquals(2, (rows[0] as IndependentRightMenuLogic.MenuRow.ChipsRow).options.size)
        assertEquals(1, (rows[1] as IndependentRightMenuLogic.MenuRow.ChipsRow).options.size)
    }

    @Test
    fun toggleSignedNumeric_flipsNumericStringsAndLeavesText() {
        assertEquals("-10", IndependentRightMenuLogic.toggleSignedNumeric("10"))
        assertEquals("10", IndependentRightMenuLogic.toggleSignedNumeric("-10"))
        assertEquals("-", IndependentRightMenuLogic.toggleSignedNumeric(""))
        assertEquals("abc", IndependentRightMenuLogic.toggleSignedNumeric("abc"))
    }

    @Test
    fun pinMenuMask_excludesSwatchesAndIncludesUnnumbered() {
        val unnumbered = opt("cfg", "CONFIG")
        val swatch = opt(80000L, "■", colorRgb = 0xFFFFFF, visual = OptionVisual.COLOR_SWATCH)
        val proj = IndependentRightMenuLogic.buildProjection(
            allOptions = listOf(unnumbered, swatch),
            actionTabs = emptyList(),
            activeTabId = IndependentRightMenuLogic.TAB_ALL_ID,
            hiddenLabels = emptySet(),
            hideUnnumbered = false,
            pinnedValues = emptyList(),
            searchQuery = "",
            columnsPerRow = 2,
        )
        assertTrue(proj.pinMenuMask[0])
        assertFalse(proj.pinMenuMask[1])
    }
}
