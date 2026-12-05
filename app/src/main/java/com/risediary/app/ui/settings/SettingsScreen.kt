package com.risediary.app.ui.settings

import com.risediary.app.ui.components.rememberTopBlurProgress
import com.risediary.app.ui.components.PageTopBlurLayout
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.risediary.app.service.TimerLiveUpdateSupport
import com.risediary.app.service.TimerNotificationPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.risediary.app.ui.navigation3.LocalNavigator
import com.risediary.app.ui.navigation3.Route
import com.risediary.app.BuildConfig
import com.risediary.app.R
import com.risediary.app.data.UsernamePolicy
import com.risediary.app.ui.components.mainPageBottomSpacing
import com.risediary.app.ui.components.AnimatedUiVisibility
import com.risediary.app.ui.components.InlineStatusContent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.risediary.app.ui.icons.AppIcons

@Composable
fun SettingsScreen(
    vm: SettingsViewModel = hiltViewModel()
) {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    var capabilities by remember { mutableStateOf(TimerLiveUpdateSupport.capabilities(context)) }
    LifecycleResumeEffect(context) {
        capabilities = TimerLiveUpdateSupport.capabilities(context)
        onPauseOrDispose { }
    }
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val listState = rememberLazyListState()
    PageTopBlurLayout(progress = rememberTopBlurProgress(listState)) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical(),
            contentPadding = PaddingValues(
                start = 20.dp,
                top = statusBarTop,
                end = 20.dp,
                bottom = mainPageBottomSpacing()
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            overscrollEffect = null
        ) {
            item {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MiuixTheme.textStyles.title1.copy(
                        fontSize = 30.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                )
            }

            item { SettingsGroupHeader(stringResource(R.string.settings_group_personal)) }
            item {
                Card(modifier = Modifier.fillMaxWidth(), colors = top.yukonga.miuix.kmp.basic.CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer)) {
                    Column {
                        val username by vm.username.collectAsStateWithLifecycle()
                        SettingsEditItem(
                            icon = AppIcons.Person,
                            title = stringResource(R.string.settings_username),
                            subtitle = stringResource(R.string.settings_username_summary),
                            value = username,
                            onValueChange = vm::setUsername,
                            placeholder = stringResource(R.string.settings_username_placeholder),
                            inputTransform = UsernamePolicy::limit
                        )
                        val predictionSettings by vm.predictionSettings.collectAsStateWithLifecycle()
                        PredictionMaximumItem(
                            value = predictionSettings.maxTicks,
                            onValueChange = vm::setPredictionMaxTicks,
                            error = predictionSettings.error,
                            onRetry = vm::retryPredictionSettings
                        )
                        ArrowPreference(
                            title = stringResource(R.string.settings_manage_tags),
                            summary = stringResource(R.string.settings_manage_tags_summary),
                            startAction = { SettingsIcon(AppIcons.LocalOffer) },
                            onClick = { navigator.push(Route.TagManager) }
                        )
                    }
                }
            }

            item { SettingsGroupHeader(stringResource(R.string.settings_group_reminders)) }
            item {
                Card(modifier = Modifier.fillMaxWidth(), colors = top.yukonga.miuix.kmp.basic.CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer)) {
                    Column {
                        ArrowPreference(
                            title = stringResource(R.string.settings_reminder_settings),
                            summary = stringResource(R.string.settings_reminder_settings_summary),
                            startAction = { SettingsIcon(AppIcons.NotificationsActive) },
                            onClick = { navigator.push(Route.ReminderSettings) }
                        )
                        val liveUpdates by vm.liveUpdatesSettings.collectAsStateWithLifecycle()
                        var previousLiveUpdatesError by remember { mutableStateOf<String?>(null) }
                        LaunchedEffect(liveUpdates.error) {
                            liveUpdates.error?.let { previousLiveUpdatesError = it }
                        }
                        val supported = TimerNotificationPolicy.supportsLiveUpdates(capabilities.sdkInt)
                        SettingsToggleItem(
                            icon = AppIcons.Schedule,
                            title = stringResource(R.string.settings_live_updates),
                            subtitle = stringResource(when {
                                !liveUpdates.enabled -> R.string.settings_live_updates_off
                                !capabilities.notificationsAllowed -> R.string.settings_live_updates_notifications_off
                                !supported -> R.string.settings_live_updates_unsupported
                                !capabilities.promotionAllowed || capabilities.channelImportance < 2 ->
                                    R.string.settings_live_updates_restricted
                                else -> R.string.settings_live_updates_summary
                            }),
                            checked = liveUpdates.enabled,
                            onCheckedChange = vm::setLiveUpdatesEnabled,
                            enabled = liveUpdates.ready
                        )
                        AnimatedUiVisibility(liveUpdates.error != null) { active ->
                            InlineStatusContent(
                                messages = listOfNotNull(liveUpdates.error ?: previousLiveUpdatesError),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                onRetry = vm::retryLiveUpdatesSettings,
                                enabled = active
                            )
                        }
                        AnimatedUiVisibility(liveUpdates.ready && liveUpdates.enabled &&
                            (!capabilities.notificationsAllowed || (supported && (!capabilities.promotionAllowed || capabilities.channelImportance < 2)))) { active ->
                            ArrowPreference(
                                title = stringResource(R.string.settings_live_updates_system),
                                summary = stringResource(R.string.settings_live_updates_system_summary),
                                startAction = { SettingsIcon(AppIcons.NotificationsActive) },
                                onClick = {
                                    if (active) TimerLiveUpdateSupport.openSettings(context,
                                        capabilities.notificationsAllowed && capabilities.channelImportance >= 2)
                                }
                            )
                        }
                    }
                }
            }

            item { SettingsGroupHeader(stringResource(R.string.settings_group_privacy)) }
            item {
                Card(modifier = Modifier.fillMaxWidth(), colors = top.yukonga.miuix.kmp.basic.CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer)) {
                    Column {
                        val lockEnabled by vm.appLockEnabled.collectAsStateWithLifecycle()
                        ArrowPreference(
                            title = stringResource(R.string.settings_app_lock),
                            summary = if (lockEnabled) stringResource(R.string.settings_app_lock_on)
                                else stringResource(R.string.settings_app_lock_off),
                            startAction = { SettingsIcon(AppIcons.Lock) },
                            onClick = { navigator.push(Route.AppLockSettings) }
                        )
                        val detailVideo by vm.detailVideoSettings.collectAsStateWithLifecycle()
                        var retainedDetailVideoError by remember { mutableStateOf<String?>(null) }
                        LaunchedEffect(detailVideo.error) { detailVideo.error?.let { retainedDetailVideoError = it } }
                        SettingsToggleItem(
                            icon = AppIcons.VisibilityOff,
                            title = stringResource(R.string.settings_detail_video_hidden),
                            subtitle = stringResource(R.string.settings_detail_video_hidden_summary),
                            checked = detailVideo.hiddenByDefault,
                            onCheckedChange = vm::setDetailVideoHiddenByDefault,
                            enabled = detailVideo.ready && !detailVideo.saving
                        )
                        AnimatedUiVisibility(detailVideo.error != null) { active ->
                            InlineStatusContent(listOfNotNull(detailVideo.error ?: retainedDetailVideoError),
                                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                onRetry = vm::retryDetailVideoSettings, enabled = active && !detailVideo.saving)
                        }
                    }
                }
            }

            item { SettingsGroupHeader(stringResource(R.string.settings_group_data)) }
            item {
                Card(modifier = Modifier.fillMaxWidth(), colors = top.yukonga.miuix.kmp.basic.CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer)) {
                    Column {
                        ArrowPreference(
                            title = stringResource(R.string.settings_backup),
                            summary = stringResource(R.string.settings_backup_summary),
                            startAction = { SettingsIcon(AppIcons.Backup) },
                            onClick = { navigator.push(Route.BackupRestore) }
                        )
                        ArrowPreference(
                            title = stringResource(R.string.library_storage_title),
                            summary = stringResource(R.string.library_storage_summary),
                            startAction = { SettingsIcon(AppIcons.Folder) },
                            onClick = { navigator.push(Route.LibraryStorage) }
                        )
                    }
                }
            }

            item { SettingsGroupHeader(stringResource(R.string.settings_group_display)) }
            item {
                Card(modifier = Modifier.fillMaxWidth(), colors = top.yukonga.miuix.kmp.basic.CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer)) {
                    Column {
                        val theme by vm.themeMode.collectAsStateWithLifecycle()
                        SettingsThemeDropdown(
                            value = theme,
                            onSelect = vm::setThemeMode
                        )
                        ArrowPreference(
                            title = stringResource(R.string.settings_card_order),
                            summary = stringResource(R.string.settings_card_order_summary),
                            startAction = { SettingsIcon(AppIcons.Reorder) },
                            onClick = { navigator.push(Route.CardOrder) }
                        )
                    }
                }
            }

            item { SettingsGroupHeader(stringResource(R.string.settings_group_about)) }
            item {
                Card(modifier = Modifier.fillMaxWidth(), colors = top.yukonga.miuix.kmp.basic.CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer)) {
                    Column {
                        ArrowPreference(
                            title = stringResource(R.string.settings_review_onboarding),
                            summary = stringResource(R.string.settings_review_onboarding_summary),
                            startAction = { SettingsIcon(AppIcons.School) },
                            onClick = { navigator.push(Route.OnboardingReview) }
                        )
                        ArrowPreference(
                            title = stringResource(R.string.settings_about),
                            summary = stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                            startAction = { SettingsIcon(AppIcons.Info) },
                            onClick = { navigator.push(Route.About) }
                        )
                    }
                }
            }
        }
    }
}
