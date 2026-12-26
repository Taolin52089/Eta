# Eta 图标体系（EtaIcons）

Eta 的通用 UI 图标统一由 `app/src/main/kotlin/io/github/qilaiwing/eta/ui/coui/EtaIcons.kt` 对外暴露，矢量定义位于同目录 `EtaIconVectors.kt`。全部条目都是纯 `ImageVector`（`by lazy` 缓存），不依赖 Composable 上下文，因此 `ToolIcons.iconForTool`、单元测试等非组合代码也可以直接使用。

## 设计规范（v2 光学统一重设计）

| 维度 | 规范 |
| --- | --- |
| 画布 | 24 × 24 viewport，默认 24dp × 24dp；描边路径外沿（含 1dp 半描边）留在 1.5–22.5 安全区内 |
| 造型语言 | 统一采用 Lucide 24×24 圆角线条图标语言，并按 COUI / ColorOS 17 的圆润、低细节密度风格调整；不再混用手工偏斜、过密或大小失衡的路径 |
| 描边 | 所有描边路径统一 `2dp`、`StrokeCap.Round`、`StrokeJoin.Round`；缩放只作用于几何坐标，不改变 2dp 线宽 |
| 光学尺寸 | 以几何包围盒（不含描边外扩）计，主体最大轴统一在 **16–19.5 单位**，包围盒中心落在 `(12, 12)` ± 0.75 单位（实际最大偏差约 0.13）；默认开放造型 19 单位，圆形/方盒等重轮廓 18.5，尖角/方向箭头 18，紧凑方盒 17.5，简单高墨量字形 16–17.5，实心媒体控制 17–17.5 |
| 填充规则 | 默认只用描边；仅 **10 项**允许实心填充：成对状态图标 `FavoritesFill`、`Bookmark`，媒体控制 `Play`、`Pause`、`NextForward`，以及少量点/窗/星芒强调 `More`、`ListView`、`Palette`、`SmallWindow`、`Ai`。`CheckBox`、`CheckCircle`、`Tasks`、`Show`/`Hide`、`VolumeUp`/`VolumeOff`、`BookmarkBorder`/`BookmarkAdded` 均为描边 |
| 成对图标 | `Favorites` / `FavoritesFill` 共用同一条心形路径（仅描边/填充不同）；`Bookmark` / `BookmarkBorder` 同轮廓，`BookmarkAdded` 以该轮廓为前缀追加对勾；`CheckBox` 以 `CheckBoxOutlineBlank` 方框为前缀追加对勾；`Hide` 以 `Show` 的完整眼部轮廓为前缀，仅追加斜杠；`VolumeUp` / `VolumeOff` 共用同一扬声器闭合子路径前缀；`CollapseList` / `ExpandLess` / `ArrowUp` 共用向上尖角；`DeleteOutline` 复用 `Delete` 实例；`FullScreen` / `FullscreenExit` 语义互补 |
| 方向与 RTL | 有方向语义的条目在 `ImageVector.Builder` 上设置 `autoMirror = true`：`Annotation`、`Back`、`BookCourseSchedule`、`File`、`FormatListBulleted`、`Forward`、`ListView`、`Login`、`Logout`、`MoveFile`、`NavigateBefore`、`NavigateNext`、`Notes`、`OpenInNew`、`Send`、`Sidebar`、`Sort1`、`Undo`、`VolumeOff`、`VolumeUp` |
| 颜色 | 路径统一使用黑色占位，由 `EtaIcon` / COUI `Icon` 的 `tint` 着色（默认继承 `CouiTheme.contentColor`） |
| 无障碍 | 有独立语义的图标传入本地化 `contentDescription`；装饰性图标传 `null` |

### 显示尺寸 token（`EtaIconSizes`）

图标本体已按光学尺寸归一，调用方按语义场景选择固定档位即可，不要再用 11–13dp 或 30–36dp 零散数值补偿：

| token | 尺寸 | 典型场景 |
| --- | --- | --- |
| `EtaIconSizes.Meta` | 16dp | 元数据、徽标、紧凑标签；不建议低于 14dp |
| `EtaIconSizes.Inline` | 18dp | 正文/卡片行内状态、折叠箭头、内联操作 |
| `EtaIconSizes.ListAction` | 20dp | 列表项尾部动作、输入框尾随图标、紧凑工具栏 |
| `EtaIconSizes.Standard` | 24dp | 顶栏、对话框、导航与默认图标 |
| `EtaIconSizes.Emphasis` | 28dp | 空状态、媒体播放主按钮、强调卡片 |

> 主源码全部 `EtaIcon(` 调用已统一为上述五档 token（由 `EtaIconSizeUsageTest` 守卫，禁止再出现未标注的 11–15dp、17/19/21–23dp、26–36dp 等零散尺寸）。仅保留明确例外：`EtaVideoCard.kt` 的 `Videocam` 36dp 低透明度装饰水印；`AgentModelPicker.kt` 中 `ModelBrandMark` 品牌头像占位字形按容器等比缩放（`size * 0.56f`）；输入栏专属尺寸体系（`AgentChatInputBar.kt` / `SpeechControls.kt` 的 24dp 常量与 14dp/11dp/15dp 局部图标，由输入栏任务自管）。

### 本轮造型调整摘要

- **整体归一**：139 项全部重新计算几何包围盒，按光学档位等比缩放并平移到 `(12, 12)`；此前 `ChevronForward`/`ArrowDown`/`More`/`Search` 偏小（12–17.6 单位）、`Close1`/`SearchBoxClear`/`CheckBox` 视觉过重、`Play`/`FavoritesFill`/`Bookmark` 等实心体积偏大的问题一并消除。
- **比例统一**：方向尖角（`Chevron*`、`Navigate*`、`Expand*`、`ArrowUp/Down`）统一为 18 单位最大轴；简单高墨量字形 `Add` 16.5、`Close1` 16、`Remove2` 16、`Ok` 17.5；紧凑方盒 `CheckBox`/`CheckBoxOutlineBlank`/`SearchBoxClear` 17.5；圆形/重轮廓 18.5；开放造型默认 19；实心媒体 `Play` 17.5、`Pause` 17、`NextForward` 17.5。
- **Hide 重绘**：不再使用 Lucide `eye-off` 的断裂弧线，改为 `Show` 的完整眼形 + 瞳孔 + 斜杠，既保证成对轮廓严格共享，也在小尺寸下保持更好识别度。
- **Ai / 线面点缀**：`Ai` 保留大星芒描边 + 小星实心；`More` 三点、`ListView` 圆点、`SmallWindow` 小窗、`Palette` 色点维持实心点缀但随整体缩放，不再额外放大。
- **路径精度**：几何坐标保留最多 3 位小数，由 `EtaIconVectors` 的纯 `ImageVector` 构建器统一生成 2dp Round 描边。

## 使用方式

```kotlin
EtaIcon(
    imageVector = EtaIcons.Search,
    contentDescription = stringResource(R.string.search),
    modifier = Modifier.size(EtaIconSizes.ListAction),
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
| `CheckBox` | `CheckBox` | 圆角方框 + 对勾（与 `CheckBoxOutlineBlank` 共用方框前缀） |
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
| `VolumeOff`（AM） | `VolumeOff` | 自动镜像；与 `VolumeUp` 共用扬声器轮廓 + 静音 X |
| `VolumeUp`（AM） | `VolumeUp` | 自动镜像；与 `VolumeOff` 共用扬声器轮廓 + 两道声波 |
| `Warning` / `WarningAmber` | `Warning` | 圆角三角警示 + 感叹号 |
| `WifiOff` | `NoNetwork1` | 三段无线弧 + 斜杠 |

> `Icons.Rounded.Apps` 仅在 `AppInspectSettingsScreen.kt` 作为未使用 import 存在，迁移时直接删除，未新增条目（网格语义已有 `GridView` / `Widget`）。

## 预览与校验

- **v2 全量预览**：`C:\Users\Administrator\AppData\Local\Temp\opencode\eta-icon-preview-v2\icons-light.png`（暗色对照：同目录 `icons-dark.png`）。脚本 `build-preview.ps1` 解析 `EtaIconVectors.kt` 生成 `icons-light.html` / `icons-dark.html` 后用本机 Chrome `--headless=new` 截图，10 列网格展示全部 139 项，`RTL` 徽标标记启用 `autoMirror` 的条目；均位于临时目录、不提交到仓库。需要复现时从仓库根目录运行：
  ```powershell
  & "$env:TEMP\opencode\eta-icon-preview-v2\build-preview.ps1"
  ```
- **目检结论**：139 项在 10 列网格中光学大小、2dp 粗细、视觉重心一致；`Chevron*`/`Navigate*`/`Arrow*`/`More`/`Search` 已不再偏小，`Close1`/`Add` 与实心 `Play`/`Pause` 不再压过相邻图标，`Hide` 与 `Show`、`VolumeOff` 与 `VolumeUp`、书签/复选框/心形成对关系直观统一。
- **单元测试**：`app/src/test/kotlin/io/github/qilaiwing/eta/ui/coui/EtaIconsTest.kt` 覆盖：
  - 97 个兼容名称 + 42 个新增语义名称完整（139 项），所有公开 getter / `resolve` / `legacySymbolNames` 映射保持；
  - 每个条目为 24×24 viewport、24dp 默认尺寸的非空纯 `ImageVector`；
  - 所有描边路径统一 2dp、`StrokeCap.Round`、`StrokeJoin.Round`，填充路径不与描边混用；
  - 光学一致性：解析每个图标的 `PathNode`（含相对命令、曲线与圆弧采样）计算几何包围盒，断言最大轴在 `16..19.5`、中心在 `(12, 12)` ± 0.75、含描边外沿不越出 0.5–23.5 安全区；
  - 填充白名单严格等于 10 项允许集合，新增任意实心图标会失败；
  - 成对图标共享轮廓：`Favorites`/`FavoritesFill` 路径节点完全相同；`Bookmark`/`BookmarkBorder` 相同、`BookmarkAdded` 以其为前缀；`CheckBox` 以 `CheckBoxOutlineBlank` 为前缀；`Hide` 以 `Show` 为前缀；`VolumeUp`/`VolumeOff` 首个闭合子路径相同；`CollapseList`/`ExpandLess`/`ArrowUp` 相同；`DeleteOutline` 复用 `Delete`；
  - 20 个方向图标启用 `autoMirror`，核心无方向图标不镜像；
  - `EtaIconSizes` token 固定为 16/18/20/24/28dp；
  - 主源码无 Material Icons 引用、所有 `EtaIcons.*` 引用可解析、构建配置已移除 `material-icons-extended`。
- **设计语言与来源**：主体路径几何采用/改写自 Lucide（ISC）标准 24×24 线条图标，并按 COUI-Kit demo app / `coui-icons`（MPL-2.0）的 ColorOS 17 圆润语言做光学归一；声明见 `docs/THIRD_PARTY_NOTICES.md` 与 `app/src/main/assets/licenses/lucide-ISC.txt`。未使用 Material Icons。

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
