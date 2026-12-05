@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
package com.risediary.app.ui.video

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.risediary.app.media.*
import com.risediary.app.R
import com.risediary.app.service.TimerSession
import com.risediary.app.service.TimerStatus
import com.risediary.app.ui.library.LibraryTimerControls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import top.yukonga.miuix.kmp.theme.MiuixTheme

class VideoTransportLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun libraryRowHasFullSizePlayThenSpeedAndTimerWithoutSeekOrLoopButtons() {
        lateinit var controller: Media3VideoPlayerController
        var started by mutableStateOf(false)
        var rowWidth by mutableStateOf(320.dp)
        var fontScale by mutableStateOf(1f)
        compose.setContent {
            val context = LocalContext.current
            controller = remember { Media3VideoPlayerController(context) }
            DisposableEffect(controller) { onDispose { controller.release() } }
            val currentDensity = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(currentDensity, fontScale)) { MiuixTheme {
                VideoTransportControls(controller, null, 60_000L, false, false, rememberLayerBackdrop(), true, {},
                    Modifier.width(rowWidth), trailingAction = { size ->
                        LibraryTimerControls(if (started) TimerSession(status = TimerStatus.RUNNING) else null, false,
                            rememberLayerBackdrop(), { started = true }, {}, {}, true, buttonSize = size)
                    })
            } }
        }
        val play = compose.onNodeWithContentDescription("播放视频").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val speed = compose.onNodeWithText("1×").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val timer = compose.onNodeWithTag("library-timer-controls").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(play.left < speed.left && speed.right < timer.left)
        assertTrue(kotlin.math.abs(play.center.y - timer.center.y) < 2f)
        compose.onNodeWithContentDescription("单个视频循环").assertDoesNotExist()
        compose.onNodeWithContentDescription("快退 ${controller.player.seekBackIncrement / 1_000L} 秒").assertDoesNotExist()
        compose.onNodeWithContentDescription("快进 ${controller.player.seekForwardIncrement / 1_000L} 秒").assertDoesNotExist()
        assertTrue(play.width > speed.width)
        assertTrue(play.height > speed.height)
        assertTrue(play.width > timer.width)
        assertEquals(speed.height, timer.height, 0.5f)
        compose.onNodeWithContentDescription("开始计时").performClick()
        val finish = compose.onNodeWithContentDescription("我已起飞").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(timer.width, finish.width, 0.5f)
        compose.runOnIdle { rowWidth = 284.dp; fontScale = 1.8f }
        val compactPlay = compose.onNodeWithContentDescription("播放视频").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val compactTimer = compose.onNodeWithTag("library-timer-controls").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(compactPlay.width < play.width)
        assertTrue(compactTimer.width < timer.width)
        assertTrue(compactPlay.right < compactTimer.left)
    }

    @Test fun disablingControlsCancelsTemporaryScrubBeforeTheyAreShownAgain() {
        lateinit var controller: Media3VideoPlayerController
        lateinit var progressDescription: String
        val enabled = mutableStateOf(true)
        compose.setContent {
            val context = LocalContext.current
            progressDescription = stringResource(R.string.video_progress)
            controller = remember { Media3VideoPlayerController(context) }
            DisposableEffect(controller) { onDispose { controller.release() } }
            MiuixTheme {
                val backdrop = rememberLayerBackdrop { drawContent() }
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().layerBackdrop(backdrop))
                    VideoTransportControls(controller,
                        VideoPlaybackSnapshot(LocalVideoRef("content://test/video", "test.mp4", "video/mp4")),
                        60_000L, false, false, backdrop, false, {},
                        Modifier.width(320.dp), enabled = enabled.value)
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription(progressDescription).performTouchInput {
            down(center.copy(x = width * 0.1f))
            moveTo(center.copy(x = width * 0.8f))
        }
        compose.mainClock.advanceTimeByFrame()
        assertTrue("The held gesture must have a temporary seek preview",
            compose.onNodeWithContentDescription(progressDescription).fetchSemanticsNode()
                .config[SemanticsProperties.ProgressBarRangeInfo].current > 0.25f)

        compose.runOnIdle { enabled.value = false }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithContentDescription(progressDescription).performTouchInput { up() }
        compose.runOnIdle { enabled.value = true }
        compose.mainClock.advanceTimeByFrame()

        assertEquals("Cancelled scrubbing must show the real playback position on return", 0f,
            compose.onNodeWithContentDescription(progressDescription).fetchSemanticsNode()
                .config[SemanticsProperties.ProgressBarRangeInfo].current, 0.001f)
    }

    @Test fun controlsUseAvailableWidthAndKeepIconLoopOnPlaybackRow() {
        lateinit var controller: Media3VideoPlayerController
        val fullscreen = mutableStateOf(false)
        val rowWidth = mutableStateOf(284.dp)
        val loop = mutableStateOf(false)
        compose.setContent {
            val context = LocalContext.current
            controller = remember { Media3VideoPlayerController(context) }
            DisposableEffect(controller) { onDispose { controller.release() } }
            MiuixTheme {
                val backdrop = rememberLayerBackdrop { drawContent() }
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().layerBackdrop(backdrop))
                    VideoTransportControls(controller,
                        VideoPlaybackSnapshot(LocalVideoRef("content://test/video", "test.mp4", "video/mp4"), loop = loop.value),
                        60_000L, false, false, backdrop, fullscreen.value, {},
                        Modifier.width(rowWidth.value).testTag("video_transport_test"))
                }
            }
        }
        for (width in listOf(284.dp, 320.dp)) for (mode in listOf(false, true)) {
            compose.runOnIdle { fullscreen.value = mode; rowWidth.value = width }
            compose.waitForIdle()
            val back = "快退 ${controller.player.seekBackIncrement / 1_000L} 秒"
            val forward = "快进 ${controller.player.seekForwardIncrement / 1_000L} 秒"
            val speedBounds = compose.onNodeWithText("1×").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val loopNode = compose.onNodeWithContentDescription("单个视频循环").assertIsDisplayed().assertIsNotSelected()
            for (node in listOf(compose.onNodeWithContentDescription(back),
                compose.onNodeWithContentDescription("播放视频"), compose.onNodeWithContentDescription(forward), loopNode)) {
                assertEquals(speedBounds.center.y, node.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.center.y, 1f)
            }
            val rowBounds = compose.onNodeWithTag("video_transport_test").fetchSemanticsNode().boundsInRoot
            val span = loopNode.fetchSemanticsNode().boundsInRoot.right - speedBounds.left
            assertTrue("Buttons must spread across the available row", span > rowBounds.width * 0.9f)
            compose.onNodeWithText("循环关").assertDoesNotExist()
            compose.onNodeWithText("循环开").assertDoesNotExist()
        }
        compose.runOnIdle { loop.value = true }
        compose.onNodeWithContentDescription("单个视频循环").assertIsSelected()
    }
}
