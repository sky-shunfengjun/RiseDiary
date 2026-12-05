package com.risediary.app.ui.library

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.risediary.app.R
import com.risediary.app.data.library.LibraryViewMode
import com.risediary.app.ui.components.LiquidGlassBottomBar
import com.risediary.app.ui.theme.RiseDiaryTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class LibraryCreateActionRenderingTest {
    @get:Rule val compose = createComposeRule()
    @Test fun rootCreateActionIsAboveAndCenteredOnFlightAction() {
        compose.setContent {
            RiseDiaryTheme {
                val backdrop = rememberLayerBackdrop()
                val state = LibraryBrowserState(loading = false)
                Box(Modifier.width(360.dp).height(640.dp)) {
                    Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                        LibraryCreateMenuHost(true, {}, {}) { addButton ->
                            LibraryPageLayout(state, false, {}, toolbar = {}, floatingAction = addButton) { _, _, _ ->
                                Box(Modifier.fillMaxSize())
                            }
                        }
                    }
                    LiquidGlassBottomBar(1, {}, {}, backdrop, Modifier.align(Alignment.BottomCenter)
                        .navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 8.dp))
                }
            }
        }
        val flightLabel = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.bottom_tab_start_flight)
        val flight = compose.onNodeWithContentDescription(flightLabel).fetchSemanticsNode().boundsInRoot
        val create = compose.onNodeWithTag("library-create-action").fetchSemanticsNode().boundsInRoot
        assertEquals(flight.center.x, create.center.x, 1f)
        assertTrue(create.bottom < flight.top)
    }

    @Test fun folderCreateActionIsBottomRightAndToolbarContainsOnlyTwoActions() {
        var inset = 0f
        var toolbarLimit = 0f
        compose.setContent {
            RiseDiaryTheme {
                inset = with(LocalDensity.current) { 20.dp.toPx() }
                toolbarLimit = with(LocalDensity.current) { 132.dp.toPx() }
                val state = LibraryBrowserState(folderId = "folder", loading = false)
                Box(Modifier.width(360.dp).height(640.dp).testTag("folder-root")) {
                    LibraryToolbarHost(state, {}, {}, {}, {}, {}) { toolbar ->
                        LibraryCreateMenuHost(true, {}, {}) { addButton ->
                            LibraryPageLayout(state, true, {}, toolbar = toolbar, floatingAction = addButton) { _, _, _ -> }
                        }
                    }
                }
            }
        }
        val root = compose.onNodeWithTag("folder-root").fetchSemanticsNode().boundsInRoot
        val create = compose.onNodeWithTag("library-create-action").fetchSemanticsNode().boundsInRoot
        val tools = compose.onNodeWithTag("library-tools").fetchSemanticsNode().boundsInRoot
        assertEquals(root.right - inset, create.right, 1f)
        assertTrue(create.top > root.center.y)
        assertTrue(tools.width <= toolbarLimit)
        compose.onNodeWithContentDescription("搜索整个素材库").assertExists()
        compose.onNodeWithContentDescription("视图与排序").assertExists()
    }

    @Test fun addMenuStaysAboveItsButtonAndCanSelectAtLargeFontSize() {
        var imports = 0
        var defaultWidthLimit = 0f
        var fontScale by mutableFloatStateOf(1f)
        compose.setContent {
            val density = LocalDensity.current
            defaultWidthLimit = with(density) { 180.dp.toPx() }
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                RiseDiaryTheme {
                    val backdrop = rememberLayerBackdrop()
                    LibraryCreateMenuHost(true, { imports++ }, {}) { addButton ->
                        Box(Modifier.fillMaxSize()) {
                            Box(Modifier.matchParentSize().layerBackdrop(backdrop))
                            Box(Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 152.dp)) {
                                addButton(backdrop)
                            }
                        }
                    }
                }
            }
        }
        val button = compose.onNodeWithContentDescription("添加素材")
        val buttonTop = button.fetchSemanticsNode().boundsInRoot.top
        button.performTouchInput { click() }
        val row = compose.onNodeWithText("新建文件夹").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(row.width <= defaultWidthLimit)
        assertTrue(row.bottom < buttonTop)
        compose.runOnIdle { fontScale = 1.6f }
        compose.onNodeWithText("新建文件夹").assertIsDisplayed()
        compose.onNodeWithText("导入视频").assertIsDisplayed().performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, imports) }
        compose.onNodeWithText("导入视频").assertDoesNotExist()
    }

    @Test fun viewButtonOpensItsMenuAndSearchStillWorksAfterSelection() {
        var searches = 0
        var view by mutableStateOf(LibraryViewMode.GRID)
        compose.setContent {
            RiseDiaryTheme {
                LibraryToolbarHost(LibraryBrowserState(loading = false, view = view),
                    { searches++ }, { view = it }, {}, {}, {}) { toolbar ->
                    Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.TopEnd) {
                        toolbar()
                    }
                }
            }
        }
        compose.onNodeWithText("列表").assertDoesNotExist()
        compose.onNodeWithContentDescription("视图与排序").performTouchInput { click() }
        compose.onNodeWithText("列表").assertIsDisplayed().performTouchInput { click() }
        compose.onNodeWithText("列表").assertDoesNotExist()
        compose.onNodeWithContentDescription("搜索整个素材库").performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(LibraryViewMode.LIST, view)
            assertEquals(1, searches)
        }
    }
}
