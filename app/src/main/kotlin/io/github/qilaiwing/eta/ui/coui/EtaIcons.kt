package io.github.qilaiwing.eta.ui.coui

import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Eta 图标目录（纯 [ImageVector]，可在非组合上下文使用）。
 *
 * - 前 97 项保持与旧 `MiuixIcons.Symbol.*` 名称兼容，现有调用方无需改名；
 * - 其余为从主源码直接 Material Icons 引用迁移而来的语义化条目（如 [AccountCircle]、[Code]、
 *   [Warning]、[Refresh]、[Shield] 等）；
 * - 全部图形由 [EtaIconVectors] 按 Lucide / COUI（ColorOS 17）圆润线条语言统一重绘：
 *   24×24 viewport、主体光学尺寸约 16–19.5 单位、视觉重心居中、描边统一 2dp Round；
 *   实心填充仅用于成对状态图标（[FavoritesFill]/[Bookmark]）、媒体控制（[Play]/[Pause]/[NextForward]）
 *   与少量点/小窗/星芒强调；成对图标（[Favorites]/[FavoritesFill]、[Show]/[Hide]、
 *   [VolumeUp]/[VolumeOff]、[BookmarkBorder]/[Bookmark]/[BookmarkAdded] 等）共享轮廓；
 *   有方向语义的条目启用 `autoMirror`，由 Compose 自动处理 RTL 镜像；
 * - COUI 专属系统图标（返回、下一步、搜索、更多等）在组合上下文中仍可直接使用 `CouiIcons` 配合
 *   [EtaIcon] 渲染，但本目录不依赖 Composable 资源读取，也不依赖 Material Icons。
 */
object EtaIcons {

    // ---- 旧 Miuix Symbol 兼容名称（97 项） ----
    val Add: ImageVector get() = EtaIconVectors.Add
    val AddFolder: ImageVector get() = EtaIconVectors.AddFolder
    val Ai: ImageVector get() = EtaIconVectors.Ai
    val AiWriting: ImageVector get() = EtaIconVectors.AiWriting
    val Alarm: ImageVector get() = EtaIconVectors.Alarm
    val Annotation: ImageVector get() = EtaIconVectors.Annotation
    val ArrowDown: ImageVector get() = EtaIconVectors.ArrowDown
    val Back: ImageVector get() = EtaIconVectors.Back
    val BookCourseSchedule: ImageVector get() = EtaIconVectors.BookCourseSchedule
    val Bookmark: ImageVector get() = EtaIconVectors.Bookmark
    val ChevronBackward: ImageVector get() = EtaIconVectors.ChevronBackward
    val ChevronForward: ImageVector get() = EtaIconVectors.ChevronForward
    val Clear: ImageVector get() = EtaIconVectors.Clear
    val Close1: ImageVector get() = EtaIconVectors.Close1
    val CollapseList: ImageVector get() = EtaIconVectors.CollapseList
    val Compress: ImageVector get() = EtaIconVectors.Compress
    val Computer: ImageVector get() = EtaIconVectors.Computer
    val Contacts: ImageVector get() = EtaIconVectors.Contacts
    val Copy: ImageVector get() = EtaIconVectors.Copy
    val Date: ImageVector get() = EtaIconVectors.Date
    val Delete: ImageVector get() = EtaIconVectors.Delete
    val DigitalStatistics: ImageVector get() = EtaIconVectors.DigitalStatistics
    val Document: ImageVector get() = EtaIconVectors.Document
    val Download: ImageVector get() = EtaIconVectors.Download
    val Edit: ImageVector get() = EtaIconVectors.Edit
    val Error2: ImageVector get() = EtaIconVectors.Error2
    val ErrorCorrection: ImageVector get() = EtaIconVectors.ErrorCorrection
    val ExpandLess: ImageVector get() = EtaIconVectors.ExpandLess
    val ExpandList: ImageVector get() = EtaIconVectors.ExpandList
    val Favorites: ImageVector get() = EtaIconVectors.Favorites
    val FavoritesFill: ImageVector get() = EtaIconVectors.FavoritesFill
    val File: ImageVector get() = EtaIconVectors.File
    val Folder: ImageVector get() = EtaIconVectors.Folder
    val Forward: ImageVector get() = EtaIconVectors.Forward
    val FullScreen: ImageVector get() = EtaIconVectors.FullScreen
    val GlobalVpn: ImageVector get() = EtaIconVectors.GlobalVpn
    val GridView: ImageVector get() = EtaIconVectors.GridView
    val HapticIntensity: ImageVector get() = EtaIconVectors.HapticIntensity
    val Hide: ImageVector get() = EtaIconVectors.Hide
    val Image: ImageVector get() = EtaIconVectors.Image
    val Import: ImageVector get() = EtaIconVectors.Import
    val Info: ImageVector get() = EtaIconVectors.Info
    val Key: ImageVector get() = EtaIconVectors.Key
    val Keyboard: ImageVector get() = EtaIconVectors.Keyboard
    val Layers: ImageVector get() = EtaIconVectors.Layers
    val ListView: ImageVector get() = EtaIconVectors.ListView
    val Location: ImageVector get() = EtaIconVectors.Location
    val Lock: ImageVector get() = EtaIconVectors.Lock
    val Maintenance: ImageVector get() = EtaIconVectors.Maintenance
    val MemoryFunction: ImageVector get() = EtaIconVectors.MemoryFunction
    val Mic: ImageVector get() = EtaIconVectors.Mic
    val More: ImageVector get() = EtaIconVectors.More
    val MoreConnections: ImageVector get() = EtaIconVectors.MoreConnections
    val MoveFile: ImageVector get() = EtaIconVectors.MoveFile
    val MultiSelect: ImageVector get() = EtaIconVectors.MultiSelect
    val Music1: ImageVector get() = EtaIconVectors.Music1
    val MyDevice: ImageVector get() = EtaIconVectors.MyDevice
    val NewMessage: ImageVector get() = EtaIconVectors.NewMessage
    val NextForward: ImageVector get() = EtaIconVectors.NextForward
    val NoNetwork1: ImageVector get() = EtaIconVectors.NoNetwork1
    val Notes: ImageVector get() = EtaIconVectors.Notes
    val Notifications: ImageVector get() = EtaIconVectors.Notifications
    val Ok: ImageVector get() = EtaIconVectors.Ok
    val Paste: ImageVector get() = EtaIconVectors.Paste
    val Pause: ImageVector get() = EtaIconVectors.Pause
    val Phone: ImageVector get() = EtaIconVectors.Phone
    val Play: ImageVector get() = EtaIconVectors.Play
    val Processor: ImageVector get() = EtaIconVectors.Processor
    val Prohibit: ImageVector get() = EtaIconVectors.Prohibit
    val Refresh: ImageVector get() = EtaIconVectors.Refresh
    val Remove2: ImageVector get() = EtaIconVectors.Remove2
    val Replace: ImageVector get() = EtaIconVectors.Replace
    val Reset: ImageVector get() = EtaIconVectors.Reset
    val Rocket: ImageVector get() = EtaIconVectors.Rocket
    val Router: ImageVector get() = EtaIconVectors.Router
    val Scan: ImageVector get() = EtaIconVectors.Scan
    val ScreenCapture: ImageVector get() = EtaIconVectors.ScreenCapture
    val Search: ImageVector get() = EtaIconVectors.Search
    val SearchBoxClear: ImageVector get() = EtaIconVectors.SearchBoxClear
    val Security2: ImageVector get() = EtaIconVectors.Security2
    val Send: ImageVector get() = EtaIconVectors.Send
    val Settings: ImageVector get() = EtaIconVectors.Settings
    val Share: ImageVector get() = EtaIconVectors.Share
    val SharedMembers: ImageVector get() = EtaIconVectors.SharedMembers
    val Show: ImageVector get() = EtaIconVectors.Show
    val Sidebar: ImageVector get() = EtaIconVectors.Sidebar
    val SmallWindow: ImageVector get() = EtaIconVectors.SmallWindow
    val Sort1: ImageVector get() = EtaIconVectors.Sort1
    val Store: ImageVector get() = EtaIconVectors.Store
    val TakePhoto: ImageVector get() = EtaIconVectors.TakePhoto
    val Tasks: ImageVector get() = EtaIconVectors.Tasks
    val Tune: ImageVector get() = EtaIconVectors.Tune
    val VolumeOff: ImageVector get() = EtaIconVectors.VolumeOff
    val VolumeUp: ImageVector get() = EtaIconVectors.VolumeUp
    val Waiting: ImageVector get() = EtaIconVectors.Waiting
    val Widget: ImageVector get() = EtaIconVectors.Widget
    val Wlan: ImageVector get() = EtaIconVectors.Wlan

    // ---- 从直接 Material Icons 引用迁移而来的语义化条目 ----
    val AccountCircle: ImageVector get() = EtaIconVectors.AccountCircle
    val AccountTree: ImageVector get() = EtaIconVectors.AccountTree
    val ArrowUp: ImageVector get() = EtaIconVectors.ArrowUp
    val Autorenew: ImageVector get() = EtaIconVectors.Autorenew
    val BookmarkAdded: ImageVector get() = EtaIconVectors.BookmarkAdded
    val BookmarkBorder: ImageVector get() = EtaIconVectors.BookmarkBorder
    val BrokenImage: ImageVector get() = EtaIconVectors.BrokenImage
    val CheckBox: ImageVector get() = EtaIconVectors.CheckBox
    val CheckBoxOutlineBlank: ImageVector get() = EtaIconVectors.CheckBoxOutlineBlank
    val CheckCircle: ImageVector get() = EtaIconVectors.CheckCircle
    val CleaningServices: ImageVector get() = EtaIconVectors.CleaningServices
    val Cloud: ImageVector get() = EtaIconVectors.Cloud
    val Code: ImageVector get() = EtaIconVectors.Code
    val DeleteOutline: ImageVector get() = EtaIconVectors.DeleteOutline
    val EventAvailable: ImageVector get() = EtaIconVectors.EventAvailable
    val Feedback: ImageVector get() = EtaIconVectors.Feedback
    val FormatListBulleted: ImageVector get() = EtaIconVectors.FormatListBulleted
    val FullscreenExit: ImageVector get() = EtaIconVectors.FullscreenExit
    val HighQuality: ImageVector get() = EtaIconVectors.HighQuality
    val Leaderboard: ImageVector get() = EtaIconVectors.Leaderboard
    val Lightbulb: ImageVector get() = EtaIconVectors.Lightbulb
    val Login: ImageVector get() = EtaIconVectors.Login
    val Logout: ImageVector get() = EtaIconVectors.Logout
    val NavigateBefore: ImageVector get() = EtaIconVectors.NavigateBefore
    val NavigateNext: ImageVector get() = EtaIconVectors.NavigateNext
    val NetworkCheck: ImageVector get() = EtaIconVectors.NetworkCheck
    val OpenInFull: ImageVector get() = EtaIconVectors.OpenInFull
    val OpenInNew: ImageVector get() = EtaIconVectors.OpenInNew
    val Palette: ImageVector get() = EtaIconVectors.Palette
    val Person: ImageVector get() = EtaIconVectors.Person
    val PersonAdd: ImageVector get() = EtaIconVectors.PersonAdd
    val PersonRemove: ImageVector get() = EtaIconVectors.PersonRemove
    val Report: ImageVector get() = EtaIconVectors.Report
    val Schedule: ImageVector get() = EtaIconVectors.Schedule
    val Schema: ImageVector get() = EtaIconVectors.Schema
    val Shield: ImageVector get() = EtaIconVectors.Shield
    val Storage: ImageVector get() = EtaIconVectors.Storage
    val SwapHoriz: ImageVector get() = EtaIconVectors.SwapHoriz
    val SwapVert: ImageVector get() = EtaIconVectors.SwapVert
    val Undo: ImageVector get() = EtaIconVectors.Undo
    val Videocam: ImageVector get() = EtaIconVectors.Videocam
    val Warning: ImageVector get() = EtaIconVectors.Warning

    /** 旧 `MiuixIcons.Symbol.*` 兼容名称（97 项），供迁移校验与测试使用。 */
    val legacySymbolNames: Set<String> by lazy { legacyEntries.keys }

    private val legacyEntries: Map<String, ImageVector>
        get() = linkedMapOf(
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

    /** 全部 Eta 图标名称到 ImageVector 的映射（97 个兼容名称 + 迁移新增名称）。 */
    val all: Map<String, ImageVector> by lazy {
        linkedMapOf(
            "AccountCircle" to AccountCircle,
            "AccountTree" to AccountTree,
            "Add" to Add,
            "AddFolder" to AddFolder,
            "Ai" to Ai,
            "AiWriting" to AiWriting,
            "Alarm" to Alarm,
            "Annotation" to Annotation,
            "ArrowDown" to ArrowDown,
            "ArrowUp" to ArrowUp,
            "Autorenew" to Autorenew,
            "Back" to Back,
            "BookCourseSchedule" to BookCourseSchedule,
            "Bookmark" to Bookmark,
            "BookmarkAdded" to BookmarkAdded,
            "BookmarkBorder" to BookmarkBorder,
            "BrokenImage" to BrokenImage,
            "CheckBox" to CheckBox,
            "CheckBoxOutlineBlank" to CheckBoxOutlineBlank,
            "CheckCircle" to CheckCircle,
            "ChevronBackward" to ChevronBackward,
            "ChevronForward" to ChevronForward,
            "CleaningServices" to CleaningServices,
            "Clear" to Clear,
            "Close1" to Close1,
            "Cloud" to Cloud,
            "Code" to Code,
            "CollapseList" to CollapseList,
            "Compress" to Compress,
            "Computer" to Computer,
            "Contacts" to Contacts,
            "Copy" to Copy,
            "Date" to Date,
            "Delete" to Delete,
            "DeleteOutline" to DeleteOutline,
            "DigitalStatistics" to DigitalStatistics,
            "Document" to Document,
            "Download" to Download,
            "Edit" to Edit,
            "Error2" to Error2,
            "ErrorCorrection" to ErrorCorrection,
            "EventAvailable" to EventAvailable,
            "ExpandLess" to ExpandLess,
            "ExpandList" to ExpandList,
            "Favorites" to Favorites,
            "FavoritesFill" to FavoritesFill,
            "Feedback" to Feedback,
            "File" to File,
            "Folder" to Folder,
            "FormatListBulleted" to FormatListBulleted,
            "Forward" to Forward,
            "FullScreen" to FullScreen,
            "FullscreenExit" to FullscreenExit,
            "GlobalVpn" to GlobalVpn,
            "GridView" to GridView,
            "HapticIntensity" to HapticIntensity,
            "Hide" to Hide,
            "HighQuality" to HighQuality,
            "Image" to Image,
            "Import" to Import,
            "Info" to Info,
            "Key" to Key,
            "Keyboard" to Keyboard,
            "Layers" to Layers,
            "Leaderboard" to Leaderboard,
            "Lightbulb" to Lightbulb,
            "ListView" to ListView,
            "Location" to Location,
            "Lock" to Lock,
            "Login" to Login,
            "Logout" to Logout,
            "Maintenance" to Maintenance,
            "MemoryFunction" to MemoryFunction,
            "Mic" to Mic,
            "More" to More,
            "MoreConnections" to MoreConnections,
            "MoveFile" to MoveFile,
            "MultiSelect" to MultiSelect,
            "Music1" to Music1,
            "MyDevice" to MyDevice,
            "NavigateBefore" to NavigateBefore,
            "NavigateNext" to NavigateNext,
            "NetworkCheck" to NetworkCheck,
            "NewMessage" to NewMessage,
            "NextForward" to NextForward,
            "NoNetwork1" to NoNetwork1,
            "Notes" to Notes,
            "Notifications" to Notifications,
            "Ok" to Ok,
            "OpenInFull" to OpenInFull,
            "OpenInNew" to OpenInNew,
            "Palette" to Palette,
            "Paste" to Paste,
            "Pause" to Pause,
            "Person" to Person,
            "PersonAdd" to PersonAdd,
            "PersonRemove" to PersonRemove,
            "Phone" to Phone,
            "Play" to Play,
            "Processor" to Processor,
            "Prohibit" to Prohibit,
            "Refresh" to Refresh,
            "Remove2" to Remove2,
            "Replace" to Replace,
            "Report" to Report,
            "Reset" to Reset,
            "Rocket" to Rocket,
            "Router" to Router,
            "Scan" to Scan,
            "Schedule" to Schedule,
            "Schema" to Schema,
            "ScreenCapture" to ScreenCapture,
            "Search" to Search,
            "SearchBoxClear" to SearchBoxClear,
            "Security2" to Security2,
            "Send" to Send,
            "Settings" to Settings,
            "Share" to Share,
            "SharedMembers" to SharedMembers,
            "Shield" to Shield,
            "Show" to Show,
            "Sidebar" to Sidebar,
            "SmallWindow" to SmallWindow,
            "Sort1" to Sort1,
            "Storage" to Storage,
            "Store" to Store,
            "SwapHoriz" to SwapHoriz,
            "SwapVert" to SwapVert,
            "TakePhoto" to TakePhoto,
            "Tasks" to Tasks,
            "Tune" to Tune,
            "Undo" to Undo,
            "Videocam" to Videocam,
            "VolumeOff" to VolumeOff,
            "VolumeUp" to VolumeUp,
            "Waiting" to Waiting,
            "Warning" to Warning,
            "Widget" to Widget,
            "Wlan" to Wlan,
        )
    }

    fun resolve(name: String): ImageVector? = all[name]
}
