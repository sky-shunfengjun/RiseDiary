package com.risediary.app.ui.achievement

import com.risediary.app.ui.components.rememberTopBlurProgress
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.risediary.app.R
import com.risediary.app.ui.navigation3.LocalNavigator
import com.risediary.app.ui.navigation3.Route
import com.risediary.app.ui.components.SecondaryPageScaffold
import com.risediary.app.ui.theme.CardBlue
import com.risediary.app.ui.theme.CardGreen
import com.risediary.app.ui.theme.CardOrange
import com.risediary.app.ui.theme.CardPurple
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import java.text.SimpleDateFormat
import java.util.Date
import java.util.TimeZone
import com.risediary.app.ui.components.LocalCalendarEnvironment
import java.util.Locale
import com.risediary.app.ui.icons.AppIcons

@Composable
fun AchievementWallScreen(
    vm: AchievementWallViewModel = hiltViewModel()
) {
    val navigator = LocalNavigator.current
    val unlocked by vm.unlockedAchievements.collectAsStateWithLifecycle()
    val progress by vm.progressMap.collectAsStateWithLifecycle()
    val readFailed by vm.readFailed.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { vm.refresh() }

    val unlockedKeys = unlocked.map { it.achievementKey }.toSet()
    val unlockedMap = unlocked.associateBy { it.achievementKey }

    val listState = rememberLazyGridState()

    SecondaryPageScaffold(
        topBlurProgress = rememberTopBlurProgress(listState),
        title = stringResource(R.string.achievement_wall_title),
        onBack = { navigator.pop() }
    ) { innerPadding ->
        LazyVerticalGrid(
            state = listState,
            columns = achievementWallGridCells(LocalDensity.current.fontScale),
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical(),
            contentPadding = innerPadding,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            overscrollEffect = null
        ) {
            if (readFailed) item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                com.risediary.app.ui.components.DataReadError(vm::retryRead, "成就读取失败，已显示的状态已保留")
            }
            items(vm.allDefinitions, key = AchievementDef::key) { def ->
                val isUnlocked = def.key in unlockedKeys
                val achievement = unlockedMap[def.key]
                val prog = progress[def.key]
                val accentColor = when (def.category) {
                    "milestone" -> CardOrange
                    "record" -> CardPurple
                    "streak" -> CardGreen
                    else -> CardBlue
                }

                AchievementCard(
                    def = def,
                    isUnlocked = isUnlocked,
                    unlockedDate = achievement?.unlockedAt,
                    progress = prog,
                    accentColor = accentColor
                )
            }
        }
    }
}

@Composable
private fun AchievementCard(
    def: AchievementDef,
    isUnlocked: Boolean,
    unlockedDate: Long?,
    progress: Float?,
    accentColor: Color
) {
    val locale = LocalConfiguration.current.locales[0]
    val calendar = LocalCalendarEnvironment.current
    val dateFormat = remember(locale, calendar.zoneId) {
        SimpleDateFormat("yyyy/MM/dd", locale).apply { timeZone = TimeZone.getTimeZone(calendar.zoneId) }
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(
            color = if (isUnlocked) accentColor.copy(alpha = 0.12f)
            else MiuixTheme.colorScheme.surfaceContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Achievement badge; locked entries use a vector state icon.
            if (isUnlocked) {
                Text(
                    text = def.icon,
                    fontSize = 32.sp
                )
            } else {
                Icon(
                    imageVector = AppIcons.Lock,
                    contentDescription = stringResource(R.string.achievement_locked_content_description),
                    tint = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                    modifier = Modifier.size(32.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Name
            Text(
                text = stringResource(def.nameRes),
                fontSize = MiuixTheme.textStyles.body1.fontSize,
                fontWeight = FontWeight.SemiBold,
                color = if (isUnlocked) MiuixTheme.colorScheme.onSurface
                else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(4.dp))

            // Description
            Text(
                text = stringResource(def.descriptionRes),
                fontSize = MiuixTheme.textStyles.footnote1.fontSize,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            if (isUnlocked && unlockedDate != null) {
                // Unlocked date
                val dateStr = dateFormat.format(Date(unlockedDate))
                Text(
                    text = stringResource(R.string.achievement_unlocked_on, dateStr),
                    style = MiuixTheme.textStyles.footnote1,
                    textAlign = TextAlign.Center,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontWeight = FontWeight.Medium
                )
            } else if (progress != null) {
                // Progress bar (only for achievements that track progress; pure
                // record achievements show nothing instead of a misleading 0%).
                LinearProgressIndicator(
                    progress = progress,
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    colors = ProgressIndicatorDefaults.progressIndicatorColors(
                        foregroundColor = accentColor,
                        backgroundColor = accentColor.copy(alpha = 0.1f)
                    )
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${(progress * 100).toInt()}%",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }
    }
}

internal fun achievementWallGridCells(fontScale: Float): GridCells =
    GridCells.Adaptive(144.dp * fontScale.coerceAtLeast(1f))
