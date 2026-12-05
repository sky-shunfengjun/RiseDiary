package com.risediary.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.risediary.app.ui.catalog.RiseUiPattern
import com.risediary.app.ui.catalog.UiPatternKind
import com.risediary.app.ui.icons.AppIcons
import com.risediary.app.ui.theme.RiseDiaryTheme
import com.risediary.app.ui.settings.SettingsSliderItem
import androidx.compose.ui.semantics.SemanticsActions
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** These checks must actually run on a connected phone; compilation is not visual acceptance. */
class RiseUiPatternTest {
    @get:Rule val compose = createComposeRule()

    @Test fun scrollingAPatternActivatesItsExistingProgressiveBlur() {
        compose.setContent {
            RiseDiaryTheme {
                RisePatternPage("滚动样板", {}, Modifier.width(320.dp).height(360.dp),
                    windowInsets = WindowInsets(0, 0, 0, 0)) {
                    repeat(40) { top.yukonga.miuix.kmp.basic.Text("测试条目 $it") }
                }
            }
        }
        compose.onNodeWithTag("rise-page-top-blur").assertDoesNotExist()
        compose.onNodeWithText("测试条目 35").performScrollTo()
        compose.waitForIdle()
        compose.onNodeWithTag("rise-page-top-blur").assertExists()
        compose.onNode(hasScrollAction()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) {
            it(0f, -100000f)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("rise-page-top-blur").assertDoesNotExist()
    }

    @Test fun preferenceSectionTitleIsAnAccessibilityHeading() {
        compose.setContent {
            RiseDiaryTheme {
                RisePreferenceGroup("权限设置") {
                    RisePreferenceLink("通知权限", {})
                }
            }
        }
        compose.onNodeWithText("权限设置").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        compose.onNodeWithText("通知权限").assertHasClickAction()
    }

    @Test fun mixedIconRowsShareTheSameNameAndTrailingEdges() {
        compose.setContent {
            RiseDiaryTheme {
                Column(Modifier.width(300.dp)) {
                    RiseListItem("有图标", {}, icon = AppIcons.Notes, reserveIconSpace = true)
                    RiseListItem("无图标", {}, reserveIconSpace = true)
                }
            }
        }
        val first = compose.onNodeWithText("有图标", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val second = compose.onNodeWithText("无图标", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(first.left, second.left, 1f)
    }

    @Test fun overflowKeepsActionsReachableAndDisabledActionsDisabled() {
        var adds = 0
        var searches = 0
        compose.setContent {
            RiseDiaryTheme {
                RiseTopActions(listOf(
                    RiseTopAction("新增", AppIcons.Add, { adds++ }),
                    RiseTopAction("搜索", AppIcons.Filter, { searches++ }),
                    RiseTopAction("停用项", AppIcons.Delete, {}, enabled = false)
                ), availableSlots = 2)
            }
        }
        compose.onNodeWithContentDescription("新增")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        compose.onNodeWithContentDescription("更多操作").performTouchInput { click() }
        compose.onNodeWithText("停用项").assertIsNotEnabled()
        compose.onNodeWithText("搜索").performClick()
        compose.runOnIdle { assertEquals(1, adds); assertEquals(1, searches) }
        compose.onNodeWithText("搜索").assertDoesNotExist()
        compose.onNodeWithContentDescription("新增").performTouchInput { click() }
        compose.runOnIdle { assertEquals(2, adds) }
    }

    @Test fun narrowSegmentedControlCanScrollToAnOptionAtLargeFontSize() {
        var selected by mutableIntStateOf(0)
        val labels = listOf("在任何情况下启用应用锁", "计时期间保持解锁", "仅在长时间离开时锁定")
        compose.setContent {
            RiseDiaryTheme {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1.6f)) {
                    RiseSegmentedControl(labels, selected, { selected = it }, Modifier.width(220.dp))
                }
            }
        }
        compose.onNodeWithText(labels.last()).performScrollTo().assertIsDisplayed().performTouchInput { click() }
        compose.runOnIdle { assertEquals(2, selected) }
        compose.onNodeWithText(labels.last()).assertIsSelected()
    }

    @Test fun segmentedControlAccountsForTheOutsideTrackPadding() {
        compose.setContent {
            RiseDiaryTheme {
                val label = "长选项"
                val style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                val labelWidth = rememberTextMeasurer().measure(label, style).size.width
                val width = with(LocalDensity.current) {
                    val tabPadding = 16.dp.roundToPx()
                    // Both labels fit only if the track itself takes up no space.
                    ((labelWidth + tabPadding) * 2).toDp()
                }
                RiseSegmentedControl(listOf(label, "短选项"), 0, {}, Modifier.width(width))
            }
        }
        compose.onNode(hasScrollAction()).assertExists()
    }

    @Test fun settingsSliderSnapsToItsStepAndFinishesOnce() {
        var value by mutableFloatStateOf(0f)
        var changesFinished = 0
        compose.setContent {
            RiseDiaryTheme {
                SettingsSliderItem(
                    AppIcons.WaterDrop, "预测上限", "测试数值", value, 0f..10f, steps = 9,
                    onValueChange = { value = it },
                    onValueChangeFinished = { changesFinished++ }
                )
            }
        }
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
                assertTrue(setProgress(3.7f))
            }
        compose.runOnIdle {
            assertEquals(4f, value, 0.001f)
            assertEquals(1, changesFinished)
        }
    }

    @Test fun leavingThePageClosesAnOpenMenuWithoutReopeningItOnReturn() {
        var active by mutableStateOf(true)
        var expanded by mutableStateOf(true)
        compose.setContent {
            RiseDiaryTheme {
                CompositionLocalProvider(LocalPageEffectsActive provides active) {
                    Box(Modifier.size(48.dp)) {
                        RiseMenuPopup(expanded, onDismiss = { expanded = false }) {
                            top.yukonga.miuix.kmp.glass.GlassPopupItem("页面操作", onClick = {})
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("页面操作").assertIsDisplayed()
        compose.runOnIdle { active = false }
        compose.onNodeWithText("页面操作").assertDoesNotExist()
        compose.runOnIdle {
            assertFalse(expanded)
            active = true
        }
        compose.onNodeWithText("页面操作").assertDoesNotExist()
    }

    @Test fun liquidPreferenceSwitchReportsItsCurrentState() {
        var checked by mutableStateOf(false)
        compose.setContent {
            RiseDiaryTheme {
                RiseTogglePreference("应用锁", "离开后需要验证", checked, { checked = it })
            }
        }
        val toggle = compose.onNodeWithContentDescription("应用锁")
        toggle.assertIsOff().performTouchInput { click() }
        toggle.assertIsOn()
    }

    @Test fun formShowsItsLocalErrorAndCanScrollLastFieldAboveSaveAction() {
        compose.setContent {
            RiseDiaryTheme { RiseUiPattern(UiPatternKind.Form, Modifier.width(320.dp).height(560.dp)) }
        }
        compose.onNodeWithText("保存").performClick()
        compose.onNodeWithText("请填写名称").performScrollTo().assertIsDisplayed()
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("示例")
        compose.onNodeWithText("保存").performClick()
        compose.onNodeWithTag("pattern-saved").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("pattern-last-field").performScrollTo().assertIsDisplayed()
        val last = compose.onNodeWithTag("pattern-last-field").fetchSemanticsNode().boundsInRoot
        val save = compose.onNodeWithTag("pattern-save").fetchSemanticsNode().boundsInRoot
        assertTrue("last field must be reachable above floating save", last.bottom <= save.top + 1f)
    }

    @Test fun allPatternsMountInBothThemesAndLargeTextWithoutMissingHosts() {
        var kind by mutableStateOf(UiPatternKind.Settings)
        var mode by mutableStateOf("light")
        var scale by mutableFloatStateOf(1f)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                RiseDiaryTheme(mode) { key(kind) { RiseUiPattern(kind, Modifier.width(320.dp).height(560.dp)) } }
            }
        }
        val titles = listOf("设置样板", "填写样板", "内容样板", "统计样板")
        for (theme in listOf("light", "dark")) for (font in listOf(1f, 1.6f, 2f))
            for ((index, next) in UiPatternKind.entries.withIndex()) {
                compose.runOnIdle { mode = theme; scale = font; kind = next }
                compose.waitForIdle()
                compose.onNodeWithText(titles[index]).assertIsDisplayed()
            }
    }
}
