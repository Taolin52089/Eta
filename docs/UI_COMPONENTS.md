# Eta 设置与管理组件

Eta 的应用界面统一基于 **COUI-Kit 17.0.2** 的 ColorOS 17 原生视觉体系构建，所有页面共享同一套状态、Store、Repository、路由栈与页面骨架。Eta 在 `ui/coui/` 提供轻量适配层，把 COUI 组件与 Eta 语义 token（配色、排版、图标、浮层与控件）统一起来。

## 根主题与缩放不变式

- `AgentAppTheme` 以 `CouiTheme(darkTheme, colorScheme, typography)` 为根主题，并同步提供 `LocalEtaColors`、`LocalEtaTypography`、`LocalEtaDarkMode` 等 Eta 语义本地值；`EtaPaletteEngine` 由 `AppearanceSettings` 生成完整配色（含 Monet 10 种调色板风格、强调色与纯黑背景），同时产出 `EtaColors` 与 `CouiColorScheme`。
- 需要玻璃/材质浮层的 Compose 根（`MainActivity`、`AgentBrowserActivity`、`MangaSettingsActivity`、`ExtensionHubActivity`、`PixivViewerActivity`、`PixivSettingsActivity` 等）通过 `AgentAppTheme(provideGlassHost = true)` 安装 `ProvideCouiMenuBackdrop` 窗口源，供 COUI Menu、材质 Dialog 与 BottomSheet 采样；透明悬浮窗（`EtaAssistantOverlayService`、`AgentRuntimeOverlayHost`）使用 `provideGlassHost = false` 的纯色降级并保持系统密度，`MangaReaderActivity` 通过 `AgentAppTheme` 应用外观与密度缩放。
- 所有页面和弹层遵循 Android 提供的显示密度与字体缩放，`AgentAppTheme` 在应用内密度缩放偏好下调整 `LocalDensity`，同时保留平台原始密度供宽屏断点判定使用。
- 聊天和会话侧栏的自定义顶栏只按前景内容占位，背景可延伸到下方形成渐变过渡，由 `TopBarBackdrop`（COUI `TopAppBarSurface`）与侧栏栏位背景统一承载。
- 页面导航使用 AndroidX Navigation 3（`NavBackStack<AppRoute>`）与 COUI `PredictiveBackNavDisplay`（`CouiBackPreset.AOSP`），`predictiveBackEnabled` 控制预测性返回转场预览。

## 组件选择与页面组织

| 场景 | 统一组件 |
| --- | --- |
| 二级列表页（LazyColumn + COUI 滚动行为） | `ScaffoldPage`（内置 `AdaptiveTopAppBar`：COUI `TopAppBar` / `LargeTopAppBar` + `TopAppBarSurface`） |
| 自定义容器二级页（分页、整页编辑器） | `PageScaffold`（同上，`topBarBottomContent` 接收 `CouiTopAppBarScrollBehavior`） |
| 顶栏返回与操作按钮 | `TopBarBackButton`、`TopBarActionButton`、`EtaTopBarIconButton`（`TopAppBarButton`，渲染器不可用时降级为同尺寸 COUI `Button`） |
| 分组卡片、标题与页脚提示 | `EtaSettingsGroup`（COUI `Group`/`Item`/`Divider`/`Footer`）+ `EtaSectionTitle` / `EtaDivider` / `EtaFooter` |
| 懒加载连续分组条目 | `PreferenceGroupItem`（Eta 主题圆角与描边） |
| 跳转行 / 信息行 | `EtaNavItem` / `EtaInfoItem`（COUI `Item` + `EtaText`/`EtaIcon`） |
| 开关行 | `EtaSwitchItem`（COUI `Item` + `EtaSwitch`） |
| 下拉 / 弹窗选择器 | `EtaDropdownPreference` / `EtaSpinnerPreference`（单行走 COUI `Menu`，双行摘要或测试环境走 `EtaSummaryMenuPopup`） |
| 复选 / 单选行 | `EtaCheckbox` / `EtaRadioButton`（COUI 绘制控件 + Eta 触控热区与禁用语义） |
| 搜索栏 | COUI `TextField` + `EtaIconButton`（侧栏搜索条与页面搜索框） |
| 分页 / 筛选标签 | `EtaSegmentedControl` / `ChoiceChip` |
| 行内与密码输入框 | COUI `TextField`、`SettingsTextField`、`SecureTextField` |
| 页面胶囊按钮 / 悬浮工具条 | COUI `Button`（Primary/Secondary/Transparent）、`EtaTextButton`、`EtaIconButton` |
| 确认 / 提示 / 底部弹框 | `EtaDialog` / `EtaConfirmDialog` / `EtaBottomSheet`（常驻组合，`visible` 控制显隐；材质不可用时回退纯色） |
| 单行输入弹窗 | `EtaDialog` + COUI `TextField` |
| 上下文 / 溢出菜单 | `EtaAnchoredMenu` / `EtaMenu`（COUI `Menu` 或 `EtaSummaryMenuPopup`） |
| Tooltip / 气泡 | `EtaTooltip` / `EtaRichTooltip`（Compose `Popup` + COUI 表面） |
| 文本与图标 | `EtaText`（String / AnnotatedString，基于 `BasicText` + `EtaTheme`）、`EtaIcon`（COUI `Icon`）、`EtaIcons`（自研纯 `ImageVector` 图标目录）与 `CouiIcons`（组合上下文中的 COUI 专属系统图形） |
| 聊天浮层表面 | `chatGlassSurface` / `userFormGlassSurface`（COUI 圆角、半透明主题容器与层级阴影） |

## 图标体系

- 通用 UI 图标统一由 `ui/coui/EtaIcons.kt` + `ui/coui/EtaIconVectors.kt` 提供，全部为纯 `ImageVector`（24×24 viewport、2dp Round 描边/连接、线面结合、成对图标共享轮廓），可在非组合上下文使用；有方向语义的条目启用 `autoMirror` 自动处理 RTL。
- 主源码禁止直接引用 `androidx.compose.material.icons.*`；`material-icons-extended` 依赖已移除。COUI 专属系统图形（返回、下一步、Popup、搜索、更多等）在组合上下文中可用 `CouiIcons` 配合 `EtaIcon`。
- 品牌/服务商 logo、角色头像/封面、插画、mascot 与 launcher icon 不属于该图标体系。
- 设计规范、条目构成与 Material → EtaIcons 完整映射表见 [`docs/ICONS.md`](ICONS.md)；第三方许可声明见 [`docs/THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)。

## 分组、滚动与面板边界

- 长列表使用稳定 key 的独立 Lazy 条目与 `PreferenceGroupItem`，仅在分组首尾绘制连续圆角，每条动态数据独立参与懒加载。
- 开关、复选、单选、输入框草稿与弹窗状态均由页面或 Store 持有，不把业务状态与持久化逻辑塞进底层通用组件。
- 模型选择、远程模型导入和子代理详情统一使用 `EtaBottomSheet`（COUI `BottomSheet`）。可滚动内容在面板内持有状态，退出可通过下拉、点击遮罩或系统返回完成；远程模型导入的提交按钮固定在列表下方。
- 渐进模糊/材质遵循 `LocalAppearanceSettings.current.progressiveBlurEnabled`；关闭时统一回退纯色表面与细描边。
