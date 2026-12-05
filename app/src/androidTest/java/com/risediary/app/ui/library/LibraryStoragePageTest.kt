package com.risediary.app.ui.library

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import com.risediary.app.data.library.LibraryLocation
import com.risediary.app.data.library.LibraryBackupStatus
import com.risediary.app.data.library.LibraryRelocationStatus
import com.risediary.app.ui.theme.RiseDiaryTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LibraryStoragePageTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun backupActionsAreReachableAtLargeFontAndRunningTransferDisablesNewWork() {
        var transfer by mutableStateOf(LibraryBackupStatus())
        var selectedRestore = false
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.6f)) {
                RiseDiaryTheme(themeMode = "dark") {
                    LibraryStoragePage(LibraryRelocationStatus(), false, true, null, onBack = {},
                        backupContent = {
                            LibraryBackupGroup(transfer, true, onExport = {}, onRestore = { selectedRestore = true },
                                onCancel = {}, onRetry = {}, onDiscard = {}, onDismiss = {})
                        }, onAction = {})
                }
            }
        }
        compose.onNodeWithText("从备份恢复").performScrollTo().assertIsDisplayed().performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(true, selectedRestore)
            transfer = LibraryBackupStatus(pending = true, running = true, message = "正在恢复素材")
        }
        compose.onNodeWithText("备份素材库").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("从备份恢复").assertIsNotEnabled()
    }

    @Test
    fun externalStorageActionsAreReachableDirectlyAtLargeFontSize() {
        val calls = mutableListOf<LibraryStorageAction>()
        val external = LibraryLocation("content://storage/tree/test", "content://storage/document/test", "资料")
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.6f)) {
                RiseDiaryTheme(themeMode = "dark") {
                    LibraryStoragePage(
                        state = LibraryRelocationStatus(location = external),
                        busy = false,
                        controlsEnabled = true,
                        requestError = null,
                        onBack = {},
                        onAction = { calls.add(it) }
                    )
                }
            }
        }

        listOf("迁移到自选文件夹", "迁回应用内部", "接入已有素材库").forEach { label ->
            compose.onNodeWithText(label).performScrollTo().assertIsDisplayed().performTouchInput { click() }
        }
        compose.runOnIdle {
            assertEquals(listOf(LibraryStorageAction.Move, LibraryStorageAction.MoveInternal, LibraryStorageAction.Attach), calls)
        }
    }

    @Test
    fun internalStorageOffersSelectionAndReconnection() {
        compose.setContent {
            RiseDiaryTheme {
                LibraryStoragePage(LibraryRelocationStatus(), false, true, null, {}, onAction = {})
            }
        }

        compose.onNodeWithText("迁移到自选文件夹").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("接入已有素材库").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("迁回应用内部").assertDoesNotExist()
    }

    @Test
    fun interruptedMigrationAndLostPermissionKeepRecoveryActionsVisible() {
        var status by mutableStateOf(LibraryRelocationStatus(pending = true, available = false))
        compose.setContent {
            RiseDiaryTheme {
                LibraryStoragePage(status, busy = false, controlsEnabled = true, requestError = null,
                    onBack = {}, onAction = {})
            }
        }

        compose.onNodeWithText("继续迁移").assertIsDisplayed()
        compose.onNodeWithText("重新授权").assertIsDisplayed()
        compose.onNodeWithContentDescription("更多存储操作").assertDoesNotExist()
        compose.runOnIdle { status = status.copy(pending = false) }
        compose.onNodeWithText("重新授权").assertIsDisplayed()
        compose.onNodeWithText("迁移到自选文件夹").assertDoesNotExist()
    }
}
