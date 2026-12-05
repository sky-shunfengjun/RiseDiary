package com.risediary.app.ui.icons

import androidx.compose.ui.graphics.vector.ImageVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Backup
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Show
import top.yukonga.miuix.kmp.icon.symbol.Sort1
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.Update
import top.yukonga.miuix.kmp.icon.symbol.UploadCloud
import top.yukonga.miuix.kmp.symbol.toImageVector

/**
 * 统一图标别名（Batch 6 引入，Dev16 校准）。
 *
 * 原则：
 * - miuix-icons-symbol 语义准确的直接用；
 * - miuix 缺失或语义偏离的用 LucideIcons（描边 2px，风格与 miuix 一致）；
 * - 默认描边（空心），仅强调态（底栏选中）用 Filled 实心变体。
 */
object AppIcons {
    val Folder: ImageVector get() = LucideIcons.Folder
    val Search: ImageVector get() = LucideIcons.Search
    // ── miuix 直用 ──
    val Add: ImageVector by lazy { MiuixIcons.Symbol.Add.toImageVector() }
    val ArrowBack: ImageVector by lazy { MiuixIcons.Symbol.Back.toImageVector() }
    val Backup: ImageVector by lazy { MiuixIcons.Symbol.Backup.toImageVector() }
    val Check: ImageVector by lazy { MiuixIcons.Symbol.Ok.toImageVector() }
    val CheckCircle: ImageVector get() = LucideIcons.CheckCircleOutline
    val Filter: ImageVector get() = LucideIcons.Filter
    val ChevronLeft: ImageVector by lazy { MiuixIcons.Symbol.ChevronBackward.toImageVector() }
    val ChevronRight: ImageVector by lazy { MiuixIcons.Symbol.ChevronForward.toImageVector() }
    val Close: ImageVector by lazy { MiuixIcons.Symbol.Close1.toImageVector() }
    val Delete: ImageVector by lazy { MiuixIcons.Symbol.Delete.toImageVector() }
    val DeleteForever: ImageVector get() = LucideIcons.Trash2
    val Download: ImageVector by lazy { MiuixIcons.Symbol.Download.toImageVector() }
    val DragHandle: ImageVector by lazy { MiuixIcons.Symbol.More.toImageVector() }
    val Edit: ImageVector by lazy { MiuixIcons.Symbol.Edit.toImageVector() }
    val EditNote: ImageVector by lazy { MiuixIcons.Symbol.Notes.toImageVector() }
    val Info: ImageVector by lazy { MiuixIcons.Symbol.Info.toImageVector() }
    val Lock: ImageVector by lazy { MiuixIcons.Symbol.Lock.toImageVector() }
    val LockReset: ImageVector get() = LucideIcons.LockKeyhole
    val Notes: ImageVector get() = EditNote
    val Palette: ImageVector by lazy { MiuixIcons.Symbol.Theme.toImageVector() }
    val Refresh: ImageVector by lazy { MiuixIcons.Symbol.Refresh.toImageVector() }
    val Reorder: ImageVector by lazy { MiuixIcons.Symbol.Sort1.toImageVector() }
    val SystemUpdate: ImageVector by lazy { MiuixIcons.Symbol.Update.toImageVector() }
    val Tune: ImageVector by lazy { MiuixIcons.Symbol.Tune.toImageVector() }
    val Upload: ImageVector by lazy { MiuixIcons.Symbol.UploadCloud.toImageVector() }
    val Visibility: ImageVector by lazy { MiuixIcons.Symbol.Show.toImageVector() }
    val VisibilityOff: ImageVector by lazy { MiuixIcons.Symbol.Hide.toImageVector() }

    // ── lucide 替代（语义更准 / 统一空心） ──
    val Alarm: ImageVector get() = LucideIcons.AlarmClock
    val Backspace: ImageVector get() = LucideIcons.DeleteKey
    val BatteryAlert: ImageVector get() = LucideIcons.BatteryWarning
    val CalendarMonth: ImageVector get() = LucideIcons.CalendarDays
    val CleaningServices: ImageVector get() = LucideIcons.Sparkles
    val CloudOff: ImageVector get() = LucideIcons.CloudOff
    val Dashboard: ImageVector get() = LucideIcons.LayoutDashboard
    val DateRange: ImageVector get() = LucideIcons.CalendarRange
    val EmojiEvents: ImageVector get() = LucideIcons.Trophy
    val EventRepeat: ImageVector get() = LucideIcons.Repeat2
    val Fingerprint: ImageVector get() = LucideIcons.Scan
    val Insights: ImageVector get() = LucideIcons.ChartLine
    val Lightbulb: ImageVector get() = LucideIcons.Lightbulb
    val LocalOffer: ImageVector get() = LucideIcons.Tag
    val NotificationsActive: ImageVector get() = LucideIcons.BellRing
    val Numbers: ImageVector get() = LucideIcons.Hash
    val Pause: ImageVector get() = LucideIcons.Pause
    val Person: ImageVector get() = LucideIcons.User
    val PlayArrow: ImageVector get() = LucideIcons.Play
    val Save: ImageVector get() = LucideIcons.Save
    val Schedule: ImageVector get() = LucideIcons.Clock
    val School: ImageVector get() = LucideIcons.GraduationCap
    val ShowChart: ImageVector get() = LucideIcons.ChartColumn
    val Stop: ImageVector get() = LucideIcons.Square
    val Storage: ImageVector get() = LucideIcons.HardDrive
    val Straighten: ImageVector get() = LucideIcons.Ruler
    val Timer: ImageVector get() = LucideIcons.Timer
    val TrackChanges: ImageVector get() = LucideIcons.Ruler
    val VolumeUp: ImageVector get() = LucideIcons.Volume2
    val Video: ImageVector get() = LucideIcons.Video
    val Fullscreen: ImageVector get() = LucideIcons.Maximize
    val ExitFullscreen: ImageVector get() = LucideIcons.Minimize
    val FastRewind: ImageVector get() = LucideIcons.Rewind
    val FastForward: ImageVector get() = LucideIcons.FastForward

    // ── 强调态实心（被液体玻璃覆盖时为实心） ──
    val FlightTakeoff: ImageVector get() = LucideIcons.PlaneTakeoff
    val FlightTakeoffLite: ImageVector get() = LucideIcons.PlaneTakeoffLite
    val WaterDrop: ImageVector get() = LucideIcons.DropletFilled

    // ── 底栏（描边/实心成对） ──
    val Home: ImageVector get() = LucideIcons.House
    val HomeFilled: ImageVector get() = LucideIcons.HouseFilled
    val List: ImageVector get() = LucideIcons.List
    val ListFilled: ImageVector get() = LucideIcons.ListFilled
    val Settings: ImageVector get() = LucideIcons.Settings
    val SettingsFilled: ImageVector get() = LucideIcons.SettingsFilled
}
