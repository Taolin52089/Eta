# Eta 图标体系（EtaIcons）

Eta 的通用 UI 图标统一由 `app/src/main/kotlin/io/github/qilaiwing/eta/ui/coui/EtaIcons.kt` 对外暴露，矢量定义位于同目录 `EtaIconVectors.kt`。全部条目都是纯 `ImageVector`（`by lazy` 缓存），不依赖 Composable 上下文，因此 `ToolIcons.iconForTool`、单元测试等非组合代码也可以直接使用。

## 设计规范

| 维度 | 规范 |
| --- | --- |
| 画布 | 24 × 24 viewport，默认 24dp × 24dp，内容安全区约 2–22 |
| 描边 | 统一 2dp，`StrokeCap.Round` + `StrokeJoin.Round`，不出现尖角与直角端帽 |
| 造型 | 圆润、简洁、线面结合：主体用 2dp 圆角描边，状态点/高光/实心细节用填充路径点缀（如 `Ai` 星芒、`ListView` 圆点、`SmallWindow` 小窗、`Palette` 色点、`More` 三点） |
| 成对图标 | 描边态与填充态共用轮廓：`Favorites` / `FavoritesFill` 共用同一心形路径；`Show` / `Hide`、`VolumeUp` / `VolumeOff` 共用扬声器/眼部轮廓；`BookmarkBorder` / `Bookmark` / `BookmarkAdded`、`CheckBoxOutlineBlank` / `CheckBox`、`FullScreen` / `FullscreenExit` 语义互补 |
| 光学尺寸 | 同类图标主体占比一致（约 18–19 单位），圆形与方形图标视觉重量对齐；避免一侧过重 |
| RTL | 有方向语义的条目在 `ImageVector.Builder` 上设置 `autoMirror = true`：`Annotation`、`Back`、`BookCourseSchedule`、`File`、`FormatListBulleted`、`Forward`、`ListView`、`Login`、`Logout`、`MoveFile`、`NavigateBefore`、`NavigateNext`、`Notes`、`OpenInNew`、`Send`、`Sidebar`、`Sort1`、`Undo`、`VolumeOff`、`VolumeUp` |
| 颜色 | 路径统一使用黑色占位，由 `EtaIcon` / COUI `Icon` 的 `tint` 着色（默认继承 `CouiTheme.contentColor`） |
| 无障碍 | 有独立语义的图标传入本地化 `contentDescription`；装饰性图标传 `null` |

## 使用方式

```kotlin
EtaIcon(
    imageVector = EtaIcons.Search,
    contentDescription = stringResource(R.string.search),
    modifier = Modifier.size(20.dp),
)
```

- 组合代码优先 `EtaIcon(EtaIcons.X, ...)`；不要直接 `import androidx.compose.material.icons.*`。
- COUI 专属系统图形（返回 `Back`、下一步 `Next`、设置行双箭头 `Popup`、`Close`、`Add`、`More`、`Scan`、底栏 `Outlined/Filled` 成对图标等）在组合上下文中可继续使用 `CouiIcons` 配合 `EtaIcon`；非组合代码必须使用 `EtaIcons`，因为 `CouiIcons` getter 是 `@Composable`。
- 品牌/服务商 logo、模型 logo、角色头像/封面、插画、mascot、launcher icon 不属于 `EtaIcons` 范围。
- `EtaIcons.resolve(name)` 与 `EtaIcons.all` 提供名称到矢量的查询；`EtaIcons.legacySymbolNames` 保留旧 97 个兼容名称集合。

## 条目构成

- **97 个兼容名称**：保持与旧 `MiuixIcons.Symbol.*` 名称一致，现有 80+ 调用文件无需改名。
- **42 个新增语义化条目**：由主源码中直接使用的 Material Icons 迁移而来：`AccountCircle`、`AccountTree`、`ArrowUp`、`Autorenew`、`BookmarkAdded`、`BookmarkBorder`、`BrokenImage`、`CheckBox`、`CheckBoxOutlineBlank`、`CheckCircle`、`CleaningServices`、`Cloud`、`Code`、`DeleteOutline`、`EventAvailable`、`Feedback`、`FormatListBulleted`、`FullscreenExit`、`HighQuality`、`Leaderboard`、`Lightbulb`、`Login`、`Logout`、`NavigateBefore`、`NavigateNext`、`NetworkCheck`、`OpenInFull`、`OpenInNew`、`Palette`、`Person`、`PersonAdd`、`PersonRemove`、`Report`、`Schedule`、`Schema`、`Shield`、`Storage`、`SwapHoriz`、`SwapVert`、`Undo`、`Videocam`、`Warning`。
- 总计 139 个名称（`EtaIcons.all`），其中 `DeleteOutline` 复用 `Delete` 的垃圾桶造型，`CollapseList` / `ArrowUp` 与 `ExpandLess` 共用向上折叠箭头。

## Material Icons → EtaIcons 映射表

迁移前主源码 39 个 UI 文件直接引用了以下 Material Rounded / AutoMirrored Rounded 图标，现已全部移除并统一经 `EtaIcons` 渲染：

| Material 名称（Rounded / AutoMirrored.Rounded） | EtaIcons 名称 | 说明 |
| --- | --- | --- |
| `AccountCircle` | `AccountCircle` | 圆形头像：描边外圈 + 头肩弧线 |
| `AccountTree` | `AccountTree` | 根节点 + 双分支节点，圆角方框 |
| `ArrowBack`（AM） | `Back` | 自动镜像；COUI 风格圆角返回箭头 |
| `AutoAwesome` | `Ai` | 大星芒描边 + 右上小星实心（线面结合） |
| `Autorenew` | `Autorenew` | 双弧循环箭头 |
| `Bookmark` | `Bookmark` | 实心书签 |
| `BookmarkAdded` | `BookmarkAdded` | 描边书签 + 内嵌对勾 |
| `BookmarkBorder` | `BookmarkBorder` | 描边书签，与 `Bookmark` 同轮廓 |
| `BrokenImage` | `BrokenImage` | 圆角画框 + 纵向裂纹折线 + 圆点 |
| `Check` | `Ok` | 圆角对勾 |
| `CheckBox` | `CheckBox` | 圆角方框 + 粗对勾 |
| `CheckBoxOutlineBlank` | `CheckBoxOutlineBlank` | 空圆角方框，与 `CheckBox` 同轮廓 |
| `CheckCircle` | `CheckCircle` | 圆环 + 对勾 |
| `Checklist` | `MultiSelect` | 双对勾 + 三行文本线 |
| `ChevronLeft` / `ChevronRight` | `ChevronBackward` / `ChevronForward` | 圆角尖角箭头（不自动镜像，与原 Rounded 一致） |
| `CleaningServices` | `CleaningServices` | 圆角扫帚：斜柄 + 扇形刷头 + 刷毛线 |
| `Close` | `Close1` | 圆角 X |
| `Cloud` | `Cloud` | 圆润云朵轮廓 |
| `Code` | `Code` | 一对圆角尖括号 |
| `ContentCopy` | `Copy` | 前后错位圆角方框 |
| `DeleteOutline` | `DeleteOutline` | 复用 `Delete` 圆角垃圾桶（桶盖 + 两条竖线） |
| `Description` | `Document` | 折角文档 + 两行文本线 |
| `Download` | `Download` | 向下箭头 + 底部托盘 |
| `Edit` | `Edit` | 圆角铅笔 + 笔尖 |
| `Error` / `ErrorOutline` | `Error2` | 圆环 + 感叹号（线面统一为描边样式） |
| `EventAvailable` | `EventAvailable` | 日历 + 对勾 |
| `ExpandLess` | `ExpandLess` | 向上尖角箭头 |
| `ExpandMore` | `ExpandList` | 向下尖角箭头 |
| `Feedback` | `Feedback` | 圆角对话气泡 + 感叹号 |
| `Folder` | `Folder` | 圆角文件夹 |
| `FormatListBulleted`（AM） | `FormatListBulleted` | 自动镜像；圆点列表 |
| `Fullscreen` | `FullScreen` | 四角向外展开 |
| `FullscreenExit` | `FullscreenExit` | 四角向内收拢 |
| `HighQuality` | `HighQuality` | 圆角方框 + “HQ” 字形 |
| `Image` | `Image` | 圆角画框 + 圆点 + 山形折线 |
| `Info` | `Info` | 圆环 + i |
| `Key` | `Key` | 圆环钥匙头 + 斜柄 + 双齿 |
| `KeyboardArrowUp` | `ArrowUp` | 向上折叠箭头（与 `ExpandLess` 同造型） |
| `Leaderboard` | `Leaderboard` | 三柱领奖台 + 基线 |
| `Lightbulb` | `Lightbulb` | 灯泡 + 灯座线 |
| `Lock` | `Lock` | 圆角锁身 + 弧形锁梁 + 锁孔 |
| `Login`（AM） | `Login` | 自动镜像；箭头进入门框 |
| `Logout`（AM） | `Logout` | 自动镜像；箭头离开门框 |
| `MenuBook`（AM） | `BookCourseSchedule` | 自动镜像；摊开的书本 |
| `NavigateBefore`（AM） | `NavigateBefore` | 自动镜像；左向页面切换尖角 |
| `NavigateNext`（AM） | `NavigateNext` | 自动镜像；右向页面切换尖角 |
| `NetworkCheck` | `NetworkCheck` | 两段无线弧 + 对勾 |
| `OpenInFull` | `OpenInFull` | 对角向外展开 |
| `OpenInNew`（AM） | `OpenInNew` | 自动镜像；方框 + 外跳箭头 |
| `Palette` | `Palette` | 调色盘描边 + 四个实心色点（线面结合） |
| `Pause` | `Pause` | 两根实心圆角竖条 |
| `Person` | `Person` | 头部圆 + 肩部弧线 |
| `PersonAdd` | `PersonAdd` | 人物 + 加号 |
| `PersonRemove` | `PersonRemove` | 人物 + 减号 |
| `PlayArrow` | `Play` | 实心圆角三角 |
| `Redo`（AM） | `Forward` | 自动镜像；弧形重做箭头 |
| `Refresh` | `Refresh` | 圆环刷新箭头 |
| `Report` | `Report` | 圆角八边形 + 感叹号 |
| `RestartAlt` | `Reset` | 逆时针回转箭头 |
| `Schedule` | `Schedule` | 圆环时钟 + 指针 |
| `Schema` | `Schema` | 顶部节点 + 双底部节点 + 连线 |
| `Search` | `Search` | 放大镜（圆环 + 圆角手柄） |
| `Settings` | `Settings` | 圆角齿轮 + 中心圆 |
| `Shield` | `Shield` | 圆角盾牌轮廓（`Security2` 为盾牌 + 对勾） |
| `Storage` | `Storage` | 三层圆角存储条 + 指示点 |
| `SwapHoriz` | `SwapHoriz` | 上下错位双向水平箭头 |
| `SwapVert` | `SwapVert` | 左右错位双向垂直箭头 |
| `Undo`（AM） | `Undo` | 自动镜像；弧形撤销箭头 |
| `Videocam` | `Videocam` | 圆角机身 + 取景三角 |
| `VolumeOff`（AM） | `VolumeOff` | 自动镜像；扬声器 + 静音 X |
| `VolumeUp`（AM） | `VolumeUp` | 自动镜像；扬声器 + 两道声波 |
| `Warning` / `WarningAmber` | `Warning` | 圆角三角警示 + 感叹号 |
| `WifiOff` | `NoNetwork1` | 三段无线弧 + 斜杠 |

> `Icons.Rounded.Apps` 仅在 `AppInspectSettingsScreen.kt` 作为未使用 import 存在，迁移时直接删除，未新增条目（网格语义已有 `GridView` / `Widget`）。

## 预览与校验

- 预览：`.icon-preview/icons-light.png`（由 `.icon-preview/build-preview.ps1` 解析 `EtaIconVectors.kt` 生成 HTML 后用无头浏览器渲染，属于本地临时产物，不提交）。预览页按 10 列网格展示全部 139 项，`RTL` 徽标标记启用 `autoMirror` 的条目。
- 测试：`EtaIconsTest` 校验 97 个兼容名称与 42 个新增名称完整、每个条目为 24×24 viewport 的非空 `ImageVector`、描边路径统一 2dp Round 端帽/连接、成对图标共享轮廓、方向图标启用 `autoMirror`、主源码无 Material Icons 引用、所有 `EtaIcons.*` 引用可解析、构建配置已移除 `material-icons-extended`。
- 设计语言参考 COUI-Kit demo app / `coui-icons`（MPL-2.0）与 Lucide（ISC），声明见 `docs/THIRD_PARTY_NOTICES.md` 与 `app/src/main/assets/licenses/lucide-ISC.txt`。

## 附录：97 个兼容名称的旧 Material 映射

迁移前 `EtaIcons` 内部将以下 97 个兼容名称映射到 Material Rounded；现全部替换为 `EtaIconVectors` 中的自研矢量（名称不变，调用方无感知）。

| EtaIcons 兼容名称 | 旧 Material 映射 | 新造型 |
| --- | --- | --- |
| `Add` | `Add` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `AddFolder` | `CreateNewFolder` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Ai` | `AutoAwesome` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `AiWriting` | `EditNote` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Alarm` | `Alarm` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Annotation` | `Comment` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `ArrowDown` | `KeyboardArrowDown` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Back` | `ArrowBack` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `BookCourseSchedule` | `MenuBook` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Bookmark` | `Bookmark` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `ChevronBackward` | `ChevronLeft` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `ChevronForward` | `ChevronRight` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Clear` | `Clear` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Close1` | `Close` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `CollapseList` | `UnfoldLess` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Compress` | `Compress` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Computer` | `Computer` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Contacts` | `Contacts` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Copy` | `ContentCopy` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Date` | `CalendarMonth` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Delete` | `Delete` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `DigitalStatistics` | `BarChart` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Document` | `Description` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Download` | `Download` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Edit` | `Edit` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Error2` | `ErrorOutline` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `ErrorCorrection` | `Spellcheck` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `ExpandLess` | `ExpandLess` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `ExpandList` | `ExpandMore` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Favorites` | `FavoriteBorder` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `FavoritesFill` | `Favorite` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `File` | `InsertDriveFile` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Folder` | `Folder` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Forward` | `Redo` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `FullScreen` | `Fullscreen` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `GlobalVpn` | `VpnKey` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `GridView` | `GridView` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `HapticIntensity` | `Vibration` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Hide` | `VisibilityOff` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Image` | `Image` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Import` | `FileDownload` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Info` | `Info` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Key` | `Key` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Keyboard` | `Keyboard` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Layers` | `Layers` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `ListView` | `ViewList` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Location` | `LocationOn` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Lock` | `Lock` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Maintenance` | `Build` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `MemoryFunction` | `Memory` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Mic` | `Mic` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `More` | `MoreHoriz` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `MoreConnections` | `Hub` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `MoveFile` | `DriveFileMove` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `MultiSelect` | `Checklist` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Music1` | `MusicNote` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `MyDevice` | `Smartphone` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `NewMessage` | `AddComment` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `NextForward` | `FastForward` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `NoNetwork1` | `WifiOff` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Notes` | `StickyNote2` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Notifications` | `Notifications` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Ok` | `Check` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Paste` | `ContentPaste` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Pause` | `Pause` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Phone` | `Phone` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Play` | `PlayArrow` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Processor` | `DeveloperBoard` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Prohibit` | `Block` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Refresh` | `Refresh` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Remove2` | `Remove` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Replace` | `FindReplace` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Reset` | `RestartAlt` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Rocket` | `RocketLaunch` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Router` | `Router` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Scan` | `QrCodeScanner` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `ScreenCapture` | `Screenshot` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Search` | `Search` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `SearchBoxClear` | `Cancel` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Security2` | `Security` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Send` | `Send` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Settings` | `Settings` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Share` | `Share` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `SharedMembers` | `Group` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Show` | `Visibility` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Sidebar` | `ViewSidebar` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `SmallWindow` | `PictureInPictureAlt` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Sort1` | `Sort` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Store` | `Storefront` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `TakePhoto` | `PhotoCamera` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Tasks` | `TaskAlt` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Tune` | `Tune` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `VolumeOff` | `VolumeOff` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `VolumeUp` | `VolumeUp` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Waiting` | `HourglassEmpty` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Widget` | `Widgets` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
| `Wlan` | `Wifi` | 自研 COUI 风格纯 ImageVector（24×24 / 2dp 圆角描边，成对图标共享轮廓） |
