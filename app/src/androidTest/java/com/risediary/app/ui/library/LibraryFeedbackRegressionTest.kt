package com.risediary.app.ui.library

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.risediary.app.data.library.*
import com.risediary.app.ui.theme.RiseDiaryTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class LibraryFeedbackRegressionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun longFolderTitleKeepsToolbarInHeaderWithoutEllipsis() {
        val name = "一个非常非常长的文件夹名称，用于检查标题不会挤走右侧工具栏"
        compose.setContent {
            RiseDiaryTheme {
                val state = LibraryBrowserState(folderId = "folder", loading = false,
                    snapshot = LibrarySnapshot(folders = listOf(LibraryFolder("folder", null, name, 1))))
                Box(Modifier.width(320.dp).height(600.dp)) {
                    LibraryToolbarHost(state, {}, {}, {}, {}, {}) { toolbar ->
                        LibraryPageLayout(state, true, {}, toolbar = toolbar) { _, _, _ -> }
                    }
                }
            }
        }
        val header = compose.onNodeWithTag("rise-page-header").fetchSemanticsNode().boundsInRoot
        val search = compose.onNodeWithContentDescription("搜索整个素材库").fetchSemanticsNode().boundsInRoot
        assertTrue(search.top >= header.top && search.bottom <= header.bottom + 1f)
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(name).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(1, layouts.single().lineCount)
        assertFalse(layouts.single().isLineEllipsized(0))
    }

    @Test fun emptyFolderShowsPlaceholderWithoutImportAction() {
        compose.setContent {
            RiseDiaryTheme {
                LibraryBrowserContent(LibraryBrowserState(folderId = "folder", loading = false), LibraryTransferState(),
                    rememberLazyGridState(), 0.dp, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, bottomSpacing = 0.dp)
            }
        }
        compose.onNodeWithText("此文件夹暂无素材").assertIsDisplayed()
        compose.onNodeWithText("导入视频").assertDoesNotExist()
    }

    @Test fun changingViewAndSortKeepsTheGridStateAndTheCurrentItemActions() {
        val entries = listOf("甲文件夹", "乙文件夹", "丙文件夹").mapIndexed { index, name ->
            val folder = LibraryFolder(index.toString(), null, name, 1L)
            LibraryEntry("folder:$index", name, null, "素材库", folder = folder)
        }
        var state by mutableStateOf(LibraryBrowserState(loading = false, entries = entries))
        var visibleGrid: LazyGridState? = null
        var opened: String? = null
        compose.setContent {
            RiseDiaryTheme {
                Box(Modifier.width(350.dp).height(600.dp)) {
                    LibraryPageLayout(state, false, {}, toolbar = {}) { grid, header, _ ->
                        SideEffect { visibleGrid = grid }
                        LibraryBrowserContent(
                            state, LibraryTransferState(), grid, header, {}, {}, {}, {}, {}, {}, {},
                            onClick = { opened = it.key }, onSelect = {}, onRename = {}, onMove = {}, onDelete = {},
                            bottomSpacing = 0.dp
                        )
                    }
                }
            }
        }
        val first = compose.onNodeWithContentDescription(entries.first().name)
        val last = compose.onNodeWithContentDescription(entries.last().name)
        val originalGrid = compose.runOnIdle { requireNotNull(visibleGrid) }
        compose.runOnIdle { state = state.copy(view = LibraryViewMode.LIST) }
        assertTrue(first.fetchSemanticsNode().boundsInRoot.top < last.fetchSemanticsNode().boundsInRoot.top)
        compose.runOnIdle { state = state.copy(entries = entries.reversed(), sort = LibrarySort.DURATION) }
        assertTrue(last.fetchSemanticsNode().boundsInRoot.top < first.fetchSemanticsNode().boundsInRoot.top)
        last.performTouchInput { click() }
        compose.runOnIdle {
            assertSame(originalGrid, visibleGrid)
            assertEquals(entries.last().key, opened)
        }
    }

    @Test fun delayedQueryResultsDoNotReplaceTypingOrMoveCursorToStart() {
        var outgoing = ""
        compose.setContent {
            RiseDiaryTheme {
                // The results deliberately keep the previous query while their background work runs.
                LibrarySearchInput("", { outgoing = it }, {})
            }
        }
        val input = compose.onNode(hasSetTextAction())
        input.performTextInput("海")
        input.assertTextContains("海")
        input.performTextInput("边")
        input.assertTextContains("海边")
        input.performTextInputSelection(TextRange(1))
        input.performTextInput("中")
        input.assertTextContains("海中边")
        compose.runOnIdle { assertEquals("海中边", outgoing) }
    }
}
