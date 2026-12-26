package io.github.qilaiwing.eta.ui.coui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Eta 图标目录：覆盖主源码中全部 97 个 `MiuixIcons.Symbol.*` 名称。
 *
 * 本阶段不批量替换 81 个文件中的旧图标引用，但新代码与试点页必须使用 [EtaIcons] / COUI Icon。
 * 全部条目为 Material Rounded 的 `ImageVector`（material-icons-extended 已是显式依赖），
 * 不依赖 Miuix 图标模块；COUI 专属系统图标（如返回、下一步、搜索、更多）在组件内直接使用
 * `CouiIcons` 配合 [EtaIcon] 渲染，避免把 Composable 资源向量放入非组合目录。
 */
object EtaIcons {
    val Add: ImageVector get() = Icons.Rounded.Add
    val AddFolder: ImageVector get() = Icons.Rounded.CreateNewFolder
    val Ai: ImageVector get() = Icons.Rounded.AutoAwesome
    val AiWriting: ImageVector get() = Icons.Rounded.EditNote
    val Alarm: ImageVector get() = Icons.Rounded.Alarm
    val Annotation: ImageVector get() = Icons.AutoMirrored.Rounded.Comment
    val ArrowDown: ImageVector get() = Icons.Rounded.KeyboardArrowDown
    val Back: ImageVector get() = Icons.AutoMirrored.Rounded.ArrowBack
    val BookCourseSchedule: ImageVector get() = Icons.AutoMirrored.Rounded.MenuBook
    val Bookmark: ImageVector get() = Icons.Rounded.Bookmark
    val ChevronBackward: ImageVector get() = Icons.Rounded.ChevronLeft
    val ChevronForward: ImageVector get() = Icons.Rounded.ChevronRight
    val Clear: ImageVector get() = Icons.Rounded.Clear
    val Close1: ImageVector get() = Icons.Rounded.Close
    val CollapseList: ImageVector get() = Icons.Rounded.UnfoldLess
    val Compress: ImageVector get() = Icons.Rounded.Compress
    val Computer: ImageVector get() = Icons.Rounded.Computer
    val Contacts: ImageVector get() = Icons.Rounded.Contacts
    val Copy: ImageVector get() = Icons.Rounded.ContentCopy
    val Date: ImageVector get() = Icons.Rounded.CalendarMonth
    val Delete: ImageVector get() = Icons.Rounded.Delete
    val DigitalStatistics: ImageVector get() = Icons.Rounded.BarChart
    val Document: ImageVector get() = Icons.Rounded.Description
    val Download: ImageVector get() = Icons.Rounded.Download
    val Edit: ImageVector get() = Icons.Rounded.Edit
    val Error2: ImageVector get() = Icons.Rounded.ErrorOutline
    val ErrorCorrection: ImageVector get() = Icons.Rounded.Spellcheck
    val ExpandLess: ImageVector get() = Icons.Rounded.ExpandLess
    val ExpandList: ImageVector get() = Icons.Rounded.ExpandMore
    val Favorites: ImageVector get() = Icons.Rounded.FavoriteBorder
    val FavoritesFill: ImageVector get() = Icons.Rounded.Favorite
    val File: ImageVector get() = Icons.AutoMirrored.Rounded.InsertDriveFile
    val Folder: ImageVector get() = Icons.Rounded.Folder
    val Forward: ImageVector get() = Icons.AutoMirrored.Rounded.Redo
    val FullScreen: ImageVector get() = Icons.Rounded.Fullscreen
    val GlobalVpn: ImageVector get() = Icons.Rounded.VpnKey
    val GridView: ImageVector get() = Icons.Rounded.GridView
    val HapticIntensity: ImageVector get() = Icons.Rounded.Vibration
    val Hide: ImageVector get() = Icons.Rounded.VisibilityOff
    val Image: ImageVector get() = Icons.Rounded.Image
    val Import: ImageVector get() = Icons.Rounded.FileDownload
    val Info: ImageVector get() = Icons.Rounded.Info
    val Key: ImageVector get() = Icons.Rounded.Key
    val Keyboard: ImageVector get() = Icons.Rounded.Keyboard
    val Layers: ImageVector get() = Icons.Rounded.Layers
    val ListView: ImageVector get() = Icons.AutoMirrored.Rounded.ViewList
    val Location: ImageVector get() = Icons.Rounded.LocationOn
    val Lock: ImageVector get() = Icons.Rounded.Lock
    val Maintenance: ImageVector get() = Icons.Rounded.Build
    val MemoryFunction: ImageVector get() = Icons.Rounded.Memory
    val Mic: ImageVector get() = Icons.Rounded.Mic
    val More: ImageVector get() = Icons.Rounded.MoreHoriz
    val MoreConnections: ImageVector get() = Icons.Rounded.Hub
    val MoveFile: ImageVector get() = Icons.AutoMirrored.Rounded.DriveFileMove
    val MultiSelect: ImageVector get() = Icons.Rounded.Checklist
    val Music1: ImageVector get() = Icons.Rounded.MusicNote
    val MyDevice: ImageVector get() = Icons.Rounded.Smartphone
    val NewMessage: ImageVector get() = Icons.Rounded.AddComment
    val NextForward: ImageVector get() = Icons.Rounded.FastForward
    val NoNetwork1: ImageVector get() = Icons.Rounded.WifiOff
    val Notes: ImageVector get() = Icons.AutoMirrored.Rounded.StickyNote2
    val Notifications: ImageVector get() = Icons.Rounded.Notifications
    val Ok: ImageVector get() = Icons.Rounded.Check
    val Paste: ImageVector get() = Icons.Rounded.ContentPaste
    val Pause: ImageVector get() = Icons.Rounded.Pause
    val Phone: ImageVector get() = Icons.Rounded.Phone
    val Play: ImageVector get() = Icons.Rounded.PlayArrow
    val Processor: ImageVector get() = Icons.Rounded.DeveloperBoard
    val Prohibit: ImageVector get() = Icons.Rounded.Block
    val Refresh: ImageVector get() = Icons.Rounded.Refresh
    val Remove2: ImageVector get() = Icons.Rounded.Remove
    val Replace: ImageVector get() = Icons.Rounded.FindReplace
    val Reset: ImageVector get() = Icons.Rounded.RestartAlt
    val Rocket: ImageVector get() = Icons.Rounded.RocketLaunch
    val Router: ImageVector get() = Icons.Rounded.Router
    val Scan: ImageVector get() = Icons.Rounded.QrCodeScanner
    val ScreenCapture: ImageVector get() = Icons.Rounded.Screenshot
    val Search: ImageVector get() = Icons.Rounded.Search
    val SearchBoxClear: ImageVector get() = Icons.Rounded.Cancel
    val Security2: ImageVector get() = Icons.Rounded.Security
    val Send: ImageVector get() = Icons.AutoMirrored.Rounded.Send
    val Settings: ImageVector get() = Icons.Rounded.Settings
    val Share: ImageVector get() = Icons.Rounded.Share
    val SharedMembers: ImageVector get() = Icons.Rounded.Group
    val Show: ImageVector get() = Icons.Rounded.Visibility
    val Sidebar: ImageVector get() = Icons.AutoMirrored.Rounded.ViewSidebar
    val SmallWindow: ImageVector get() = Icons.Rounded.PictureInPictureAlt
    val Sort1: ImageVector get() = Icons.AutoMirrored.Rounded.Sort
    val Store: ImageVector get() = Icons.Rounded.Storefront
    val TakePhoto: ImageVector get() = Icons.Rounded.PhotoCamera
    val Tasks: ImageVector get() = Icons.Rounded.TaskAlt
    val Tune: ImageVector get() = Icons.Rounded.Tune
    val VolumeOff: ImageVector get() = Icons.AutoMirrored.Rounded.VolumeOff
    val VolumeUp: ImageVector get() = Icons.AutoMirrored.Rounded.VolumeUp
    val Waiting: ImageVector get() = Icons.Rounded.HourglassEmpty
    val Widget: ImageVector get() = Icons.Rounded.Widgets
    val Wlan: ImageVector get() = Icons.Rounded.Wifi

    /** 97 个 Miuix Symbol 名称到 Eta ImageVector 的完整映射。 */
    val all: Map<String, ImageVector> by lazy {
        linkedMapOf(
            "Add" to Add,
            "AddFolder" to AddFolder,
            "Ai" to Ai,
            "AiWriting" to AiWriting,
            "Alarm" to Alarm,
            "Annotation" to Annotation,
            "ArrowDown" to ArrowDown,
            "Back" to Back,
            "BookCourseSchedule" to BookCourseSchedule,
            "Bookmark" to Bookmark,
            "ChevronBackward" to ChevronBackward,
            "ChevronForward" to ChevronForward,
            "Clear" to Clear,
            "Close1" to Close1,
            "CollapseList" to CollapseList,
            "Compress" to Compress,
            "Computer" to Computer,
            "Contacts" to Contacts,
            "Copy" to Copy,
            "Date" to Date,
            "Delete" to Delete,
            "DigitalStatistics" to DigitalStatistics,
            "Document" to Document,
            "Download" to Download,
            "Edit" to Edit,
            "Error2" to Error2,
            "ErrorCorrection" to ErrorCorrection,
            "ExpandLess" to ExpandLess,
            "ExpandList" to ExpandList,
            "Favorites" to Favorites,
            "FavoritesFill" to FavoritesFill,
            "File" to File,
            "Folder" to Folder,
            "Forward" to Forward,
            "FullScreen" to FullScreen,
            "GlobalVpn" to GlobalVpn,
            "GridView" to GridView,
            "HapticIntensity" to HapticIntensity,
            "Hide" to Hide,
            "Image" to Image,
            "Import" to Import,
            "Info" to Info,
            "Key" to Key,
            "Keyboard" to Keyboard,
            "Layers" to Layers,
            "ListView" to ListView,
            "Location" to Location,
            "Lock" to Lock,
            "Maintenance" to Maintenance,
            "MemoryFunction" to MemoryFunction,
            "Mic" to Mic,
            "More" to More,
            "MoreConnections" to MoreConnections,
            "MoveFile" to MoveFile,
            "MultiSelect" to MultiSelect,
            "Music1" to Music1,
            "MyDevice" to MyDevice,
            "NewMessage" to NewMessage,
            "NextForward" to NextForward,
            "NoNetwork1" to NoNetwork1,
            "Notes" to Notes,
            "Notifications" to Notifications,
            "Ok" to Ok,
            "Paste" to Paste,
            "Pause" to Pause,
            "Phone" to Phone,
            "Play" to Play,
            "Processor" to Processor,
            "Prohibit" to Prohibit,
            "Refresh" to Refresh,
            "Remove2" to Remove2,
            "Replace" to Replace,
            "Reset" to Reset,
            "Rocket" to Rocket,
            "Router" to Router,
            "Scan" to Scan,
            "ScreenCapture" to ScreenCapture,
            "Search" to Search,
            "SearchBoxClear" to SearchBoxClear,
            "Security2" to Security2,
            "Send" to Send,
            "Settings" to Settings,
            "Share" to Share,
            "SharedMembers" to SharedMembers,
            "Show" to Show,
            "Sidebar" to Sidebar,
            "SmallWindow" to SmallWindow,
            "Sort1" to Sort1,
            "Store" to Store,
            "TakePhoto" to TakePhoto,
            "Tasks" to Tasks,
            "Tune" to Tune,
            "VolumeOff" to VolumeOff,
            "VolumeUp" to VolumeUp,
            "Waiting" to Waiting,
            "Widget" to Widget,
            "Wlan" to Wlan,
        )
    }

    fun resolve(name: String): ImageVector? = all[name]
}
