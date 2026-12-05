package com.risediary.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.risediary.app.R
import com.risediary.app.data.BackgroundLockMode
import com.risediary.app.ui.components.RiseSegmentedControl
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.risediary.app.ui.icons.AppIcons

@Composable
internal fun SettingsThemeDropdown(
    value: String,
    onSelect: (String) -> Unit
) {
    val systemLabel = stringResource(R.string.settings_theme_system)
    val lightLabel = stringResource(R.string.settings_theme_light)
    val darkLabel = stringResource(R.string.settings_theme_dark)
    val optionKeys = remember { listOf("system", "light", "dark") }
    val labels = remember(systemLabel, lightLabel, darkLabel) {
        listOf(systemLabel, lightLabel, darkLabel)
    }
    GlassDropdownPreference(
        backdrop = null,
        items = labels,
        selectedIndex = optionKeys.indexOf(value).coerceAtLeast(0),
        title = stringResource(R.string.settings_theme),
        startAction = { SettingsIcon(AppIcons.Palette) },
        onSelectedIndexChange = { index -> optionKeys.getOrNull(index)?.let(onSelect) }
    )
}

@Composable
internal fun SettingsThemeItem(
    icon: ImageVector,
    title: String,
    value: String,
    onSelect: (String) -> Unit
) {
    val systemLabel = stringResource(R.string.settings_theme_system)
    val lightLabel = stringResource(R.string.settings_theme_light)
    val darkLabel = stringResource(R.string.settings_theme_dark)
    val optionKeys = remember { listOf("system", "light", "dark") }
    val options = remember(systemLabel, lightLabel, darkLabel) {
        listOf(
            systemLabel,
            lightLabel,
            darkLabel
        )
    }
    SettingsChoiceLayout(icon, title) {
        RiseSegmentedControl(
            options = options,
            selectedIndex = optionKeys.indexOf(value).coerceAtLeast(0),
            onSelected = { optionKeys.getOrNull(it)?.let(onSelect) },
            modifier = it
        )
    }
}

@Composable
internal fun SettingsBackgroundLockModeItem(
    value: BackgroundLockMode,
    onSelect: (BackgroundLockMode) -> Unit
) {
    val alwaysLabel = stringResource(R.string.settings_background_lock_always)
    val exceptTimerLabel = stringResource(R.string.settings_background_lock_except_timer)
    val modes = remember {
        listOf(BackgroundLockMode.ALWAYS, BackgroundLockMode.EXCEPT_WHILE_TIMER_ACTIVE)
    }
    val options = remember(alwaysLabel, exceptTimerLabel) {
        listOf(
            alwaysLabel,
            exceptTimerLabel
        )
    }
    SettingsChoiceLayout(
        icon = AppIcons.Timer,
        title = stringResource(R.string.settings_background_lock_mode),
        summary = stringResource(R.string.settings_background_lock_mode_summary)
    ) {
        RiseSegmentedControl(
            options = options,
            selectedIndex = modes.indexOf(value).coerceAtLeast(0),
            onSelected = { modes.getOrNull(it)?.let(onSelect) },
            modifier = it
        )
    }
}

@Composable
internal fun SettingsChoiceLayout(
    icon: ImageVector,
    title: String,
    summary: String? = null,
    control: @Composable (Modifier) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingsIcon(icon)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = MiuixTheme.textStyles.headline1.fontSize,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface
                )
                if (summary != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = summary,
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        }
        control(Modifier.fillMaxWidth())
    }
}
