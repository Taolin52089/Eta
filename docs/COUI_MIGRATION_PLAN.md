# Eta 全面迁移至 COUI-Kit 方案分析

> 状态：方案分析（尚未开始迁移代码）  
> 分支：`feat/coui-migration`（基于 `main` @ `f5f383b2` 创建，当前工作区原有改动保持在分支上）  
> 分析日期：2026-12-25  
> 目标库：<https://github.com/ItosEO/COUI-Kit>（分析快照：`main` @ `a57f766`，2026-12-22 推送）

---

## 1. 结论摘要

1. **技术上可行，构建门槛满足**：Eta 的 `minSdk = 34`、`compileSdk = 37.2`、AGP `9.5.3`、Kotlin `2.5.0`，高于或等于 COUI-Kit 要求的 `minSdk 31`、`compileSdk 37.1+`、AGP `9.1.0+`。Eta 最低就是 Android 14，COUI 的 API 34+ 浮动组件、顶栏按钮、消息输入栏、玻璃面板等都可直接使用，不需要为 API 31–33 写降级分支。
2. **这不是“换依赖 + 替换 import”级别的迁移**：Eta 有 **196 个主源码文件（约 7.7 万行）直接依赖 Miuix**，覆盖主题、导航、页面骨架、弹窗/底部面板/菜单、输入控件、玻璃材质、图标和测试。COUI 只提供组件与效果库，**不提供**动态取色引擎、完整排版梯度、Miuix 风格的 50+ 颜色角色和完整图标包，这些必须由 Eta 自己补齐或重新设计。
3. **最大改动不在普通控件，而在 4 个“地基”**：
   - 主题与配色：Miuix `ThemeController`（Monet、10 种调色板风格、强调色、纯黑）→ 自建 HCT 配色生成器，输出 `CouiColorScheme` + Eta 自有语义色。
   - 排版与颜色角色：Eta 直接使用了 Miuix 的 12 种文字样式、26 个颜色字段（如 `onSurfaceVariantSummary` 出现 184 次）→ 需要 Eta 语义 token 适配层。
   - 导航：Eta 的路由栈、转场、预测性返回、双栏适配建立在 `top.yukonga.miuix.kmp.nav` 上，`AgentAppRoot.kt` 约 1900 行 → 改用 AndroidX Navigation 3 + COUI `PredictiveBackNavDisplay`。
   - 玻璃/浮层架构：Eta 自建 `DemandSceneBackdrop`、`TopLayerHost`、`GlassSpinnerPreference`、`GlassSegmentedTabRow` 等封装 → 改用 COUI 的正文源/窗口源、`Scaffold`、`ProvideCouiMenuBackdrop`、`Menu`、`Dialog`、`BottomSheet`。
4. **建议采用“分阶段共存、最后彻底移除 Miuix”的迁移方式**：COUI 官方明确支持与 Miuix 等设计体系混搭。先在分支上补齐 COUI 基础层并接入依赖，再按“基础层 → 导航与壳层 → 浮层/控件 → 设置类页面 → 聊天/富卡片 → 悬浮窗/服务 → 移除 Miuix”推进，每一批都独立可编译、可测试、可回滚。
5. **版本建议**：Maven Central 最新稳定版为 **`io.github.itoseo:coui:17.0.2`**（`coui-icons`、`coui-material3` 同版本）。`17.0.3-alpha2` 目前只在 JitPack 发布且包含破坏性 API 调整，不建议作为迁移基线。Eta 主源码没有 Material 3 UI 引用（只有 `material3-window-size-class`），**不需要引入 `coui-material3`**，采用纯 `CouiTheme` 路线即可。
6. **实施前必须先处理工作区**：当前分支上已有 244 条未提交变更（staged / unstaged / untracked），属于此前未完成的工作。正式迁移开始前应先提交或暂存这些改动，避免迁移 diff 与既有 WIP 混在一起。

---

## 2. 目标与范围（Definition of Done）

### 2.1 范围

- **设计体系**：以 COUI-Kit 作为 Eta 唯一的 UI 组件与视觉效果库，视觉语言由 HyperOS/Miuix 玻璃风迁移为 ColorOS 17 COUI 风。
- **覆盖范围**：
  - `app/src/main/kotlin/io/github/qilaiwing/eta/ui/**` 全部页面与组件；
  - `agent/voice/ui/**`、`agent/overlay/ui/**`、`agent/runtime/AgentRuntimeOverlayHost.kt` 中使用 Compose + Miuix 的悬浮窗/服务界面；
  - 所有使用 `AgentAppTheme` 或独立 `setContent` 的 Activity（`MainActivity`、`AgentBrowserActivity`、`MangaSettingsActivity`、`MangaReaderActivity`、`ExtensionHubActivity`、`PixivViewerActivity`、`PixivSettingsActivity` 等）；
  - 相关单元测试、UI 测试、ProGuard 规则、第三方声明与开发文档。
- **保留项**：Eta 自有业务逻辑、状态管理、Repository/Store、路由语义、聊天/富文本/Markdown/图表/图片卡片/漫画/Pixiv/终端等功能与信息架构。这些不是 Miuix 组件，迁移中保留实现，只替换其主题取色、排版与 Miuix 控件依赖。
- **验收硬指标**：
  1. `gradle/libs.versions.toml` 移除 `miuix-*` 全部条目，`app/build.gradle.kts` 无 Miuix 依赖；
  2. 主源码与测试中 `top.yukonga.miuix` 引用为 0；
  3. `app/proguard-rules.pro` 移除 `-dontwarn top.yukonga.miuix.**`；
  4. `:app:lintDebug :app:testDebugUnitTest :app:assembleDebug` 通过，`assembleRelease`（开启 R8/资源裁剪）通过；
  5. 依赖图不再包含 `top.yukonga.miuix`，新增 `io.github.itoseo:coui`（以及按需 `coui-icons`）；
  6. 文档与合规更新：`docs/UI_COMPONENTS.md`、`docs/THIRD_PARTY_NOTICES.md`（移除 Miuix、加入 COUI 及其 NOTICE/TRADEMARKS）、`README*.md` 中的 UI 技术栈描述。

### 2.2 非目标

- 不重写 Agent 运行时、工具、网络、数据库等非 UI 逻辑；
- 不改变用户数据格式与路由数据结构语义；
- 不引入 Material 3 作为新设计体系（若未来需要，再单独评估 `coui-material3`）。

---

## 3. COUI-Kit 调研结论

### 3.1 模块、版本与构建要求

| 项目 | 结论 |
| --- | --- |
| 模块 | `coui`（核心组件/效果/主题，含 Nav3 转场）、`coui-icons`（可选预置图标）、`coui-material3`（可选 M3 适配） |
| 最新稳定版 | `io.github.itoseo:coui:17.0.2`、`coui-icons:17.0.2`、`coui-material3:17.0.2`（Maven Central） |
| 最新预览 | `17.0.3-alpha2`（JitPack：`com.github.itoseo.coui-kit:coui:17.0.3-alpha2`） |
| 版本规则 | 前两位跟随 ColorOS 基线（17.0），第三位为正式版序号；alpha 仅 JitPack，变化较快且可能出现 API 破坏性调整（17.0.3-alpha1 给 `CouiTextKind` 新增 `Chip`、alpha2 调整 `BottomSheet` 参数） |
| 库最低要求 | `minSdk 31`、`compileSdk 37.1+`、AGP `9.1.0+`；库自身以 AGP 9.4.1 / Kotlin 2.4.20 / Compose 1.13.0 构建，Java 17 字节码 |
| Eta 当前 | `minSdk 34`、`compileSdk 37.2`、AGP 9.5.3、Kotlin 2.5.0、Compose 插件 2.5.0 → **兼容**（Kotlin 2.5 可消费 2.4 元数据；上线前仍需实际编译验证） |
| 核心传递依赖 | `androidx.compose.ui/animation/foundation/runtime`、`androidx.navigation3:navigation3-ui:1.2.1`、`androidx.dynamicanimation:1.1.0`、`androidx.core:core-ktx`、lifecycle-runtime-compose |
| 许可 | 自有源码 MPL-2.0；Eta 整体 GPL-3.0。MPL-2.0 与 GPL-3.0 兼容；以二进制依赖方式使用只需随附许可/NOTICE/TRADEMARKS 等声明，若修改 COUI 源文件则修改文件需按 MPL 公开。不得暗示 OPPO/ColorOS 背书或冒用 COUI 名称与 Logo |

### 3.2 COUI 能直接覆盖的能力

- **主题**：`CouiTheme(darkTheme, colorScheme, typography, materialTint)`；`CouiColorScheme` 提供 `accent / onAccent / surface / container / onSurface / onSurfaceVariant / outlineVariant / accentOnSurface / menuSurface / checkboxAccent / menuCheckboxAccent / background / card / controlAccent / barMaterialBase`。
- **页面容器**：`Scaffold`（自动录制正文视口作为背景源，顶栏/底栏/FAB 槽位自动消费）；`TopAppBar`、`LargeTopAppBar`（大标题折叠）、`CollapsingTopAppBar`、`TopAppBarSurface`（自定义多行/底部内容顶栏）、`TopAppBarButton`、`SearchBar`、`TopAppBarSearch`。
- **列表/设置**：`Group`、`Item`、`Divider`、`Footer`、`Button` 三档样式、`Chip`、`ChipTabRow`、`SegmentedControl`、`TextField` / `UnderlinedTextField` / `TextFieldSelector`、`Switch`（支持 loading/拖动）、`Checkbox`、`RadioButton`、`Slider`、`ProgressBar`、`WheelPicker`、`CalendarPicker`。
- **浮层**：`Dialog`（标题/正文/操作区、多行按钮）、`SingleChoiceDialog`、`InputDialog`、`LoadingDialog`、`BottomSheet`（`MutableState<Boolean>` 常驻、居中/底部）、`Menu`（行锚点/按钮锚点、选中、复选、一级子菜单）。窗口浮层依赖根部 `ProvideCouiMenuBackdrop`，材质在 API 33+ 且存在窗口源时自动启用。
- **栏位与按钮**：`NavigationBar`（胶囊、可折叠附件、与 Pager 联动）、`FloatingToolbar`、`Fab`。
- **特效与交互**：`rememberCouiBackdrop()` / `couiBackdrop`、`ProvideCouiBackdrop`、`couiGlassPanel`、`couiShadow`、`couiFloatingSurface(s)`、`Spotlight`、`couiVerticalScroll` / `rememberCouiOverscrollEffect`、按压缩放/反馈、融球、收缩回弹、`rememberCouiImeInsets`。
- **导航**：核心库传递引入 Navigation 3，提供 `PredictiveBackNavDisplay` + `CouiBackPreset.AOSP/CHATGPT`，支持多标签 `backHandlerEnabled`、`sceneStrategies` 分栏、预测性返回手势和 `deviceCornerShape`。
- **图标**：核心 `com.itos.coui.icon.Icon` 支持 `ImageVector`/`Painter`/`ImageBitmap`；`coui-icons` 提供有限系统语义图标（Back/Next/Popup/Close/Add/More/Scan/... 及底栏状态图标），大部分业务图标需继续使用 Material Icons Rounded、Lucide 或自绘向量。

### 3.3 COUI 不提供 / 需要 Eta 自建的能力

| 缺口 | 说明 | 建议方案 |
| --- | --- | --- |
| 动态取色 / 主题控制器 | COUI 原生只有固定 `CouiPresets.Light/Dark` 或自定义 `CouiColorScheme`，不做壁纸取色，也没有 10 种调色板风格与强调色枚举 | 用 `com.materialkolor:material-color-utilities:5.0.1`（HCT，Apache-2.0）复刻 Eta 现有多套 `AppearancePaletteStyle` 生成逻辑，产出 `CouiColorScheme` 与 Eta 语义色 token |
| 完整排版梯度 | COUI 仅 11 个 `CouiTextKind`（ItemTitle/ItemSummary/TopBar/HomeTitle/Search/ItemValue/GroupTitle/GroupFooter/SheetTitle/Button/Chip），无小字号脚注/标题 1-4 等 | Eta 自建 `EtaTypography`（保留现有字号/字重/行高值），在自定义组件中继续使用 `TextStyle`/`BasicText`；COUI 组件优先使用其 `Text`/`CouiTextKind` |
| 丰富颜色角色 | Eta 直接使用 Miuix 的 26 个颜色字段（如 `onSurfaceVariantSummary`、`onSurfaceVariantActions`、`surfaceContainerHigh/Highest`、`error`、`outline`、`disabledOnSecondaryVariant`、`secondaryContainer`、`tertiaryContainer` 等），COUI 只有核心 10 余个角色 | 建 Eta 主题门面（`EtaColors`），内部由同一份配色种子派生这些语义色；COUI 组件接收 `CouiColorScheme`，Eta 自有组件读 `EtaColors` |
| 完整图标包 | Miuix Symbol 图标被使用约 97 个不同名称（`MiuixIcons.Symbol.*` 引用 97 个唯一值，`rememberSymbolPainter` 69 处）；`coui-icons` 只有系统类图标 | 建 `EtaIcons` 向量注册表：优先映射到已有的 `material-icons-extended` Rounded 图标（Eta 已有 40 个文件在用），缺失项用 Lucide/自绘向量补齐，禁止再引入 Miuix 图标模块 |
| 密码/安全输入框 | COUI 没有 `BasicSecureTextField` 等价物；Eta 为避开 ColorOS 安全键盘与焦点切换问题，刻意使用 `BasicSecureTextField` + `KeyboardType.Ascii` | 保留 Eta `SecureTextField` 的 foundation 实现，仅改用 COUI 的颜色/文字/容器 token |
| Tooltip / 气泡类组件 | Eta 少量使用 Miuix `TooltipBox` / `RichTooltip` / `PopupPositionProvider`；COUI 无通用 Tooltip | 保留 Eta 自绘 Compose `Popup` Tooltip，或后续在 Eta 组件层实现 |
| 多行/带摘要的下拉菜单项 | COUI `CouiMenuItem` 只有 `text/icon/selected/checked/children` 等字段，没有 Eta `GlassSpinnerPreference` 的双行 `summary` | 设置页下拉改用 COUI `Item` + 行锚点 `Menu`（单行/必要时用自定义菜单内容区），或保留 Eta 包装组件但使用 COUI 颜色与浮层源 |
| 宽屏双栏/自适应布局 | COUI 只提供页面内栏位，不提供 WindowSizeClass 双栏策略 | 保留 Eta `ui/layout/AdaptivePageLayout`、`rememberIsWideScreen`、`WidePageContent` 等，只重做配色/形状 |
| 聊天/富卡片/终端等复杂界面 | COUI 是通用组件库，不覆盖 Eta 的聊天气泡、Markdown 富块、图表、图片 Deck、漫画/Pixiv 卡片、ANSI 终端 | 保持 Eta 自有组件，逐项去除 Miuix 基础组件/主题依赖，按视觉需要接入 COUI 原语（`Button`、`Chip`、`Menu`、`BottomSheet`、`couiGlassPanel` 等） |

---

## 4. Eta 现状盘点（实测）

### 4.1 依赖与代码规模

- 主源码 Kotlin 文件 **949 个**，共 **228,423 行**；其中 **196 个文件（77,137 行，约 34%）** 引用 `top.yukonga.miuix`。
- Miuix 依赖共 7 个模块：`miuix-ui`、`miuix-blur`、`miuix-glass`、`miuix-icons-symbol`、`miuix-material`、`miuix-nav`、`miuix-preference`（版本 `0.9.5-rc06`）。
- 按区域分布（引用 Miuix 的主源码文件）：
  - `ui/screens`：87
  - `ui/components`：74
  - `ui/markdown`：16
  - `ui/app`：5
  - `ui/navigation`：2
  - `agent/voice`：6（悬浮助手 UI 与服务）
  - `agent/overlay`：5（悬浮胶囊/虚拟屏舞台等）
  - `agent/runtime`：1（悬浮窗宿主）
- 另有 **11 个测试文件**引用 Miuix（如 `GlassComponentsTest`、`ChatDarkModeThemeTest`、`TabletAdaptiveLayoutTest`、`AgentNavigationRestorationTest`、`ChatDisplayD0UiTest` 等）。
- 按 Miuix 包统计 import 条数（1,685 条）：`basic` 588、`icon` 395、`glass` 194、`theme` 168、`squircle` 96、`symbol` 88、`preference` 50、`blur` 36、`material` 34、`utils` 17、`nav` 15、`window` 3、`anim` 1。

### 4.2 高频 Miuix API

| API | 引用文件数 | 说明 / 迁移影响 |
| --- | ---: | --- |
| `MiuixTheme` | 158 | 主题色/排版入口，必须全部换成 `CouiTheme`/`EtaTheme` |
| `basic.Text` / `basic.Icon` | 143 / 107 | 文字与图标基础组件；COUI 有 `com.itos.coui.text.Text`、`com.itos.coui.icon.Icon`，但尺寸/着色/排版语义不同 |
| `MiuixIcons` / `rememberSymbolPainter` | 81 / 69 | 约 97 个图标名，需要 `EtaIcons` 替换 |
| `squircleSurface` / `squircleBorder` | 45 / 36 | 自定义卡片/控件大量使用 Miuix 超椭圆；COUI 使用 `CouiShape`/`CouiCapsuleShape`，自定义组件需改圆角绘制或保留 Compose Shape |
| `Card` / `SmallTitle` / `BasicComponent` / `ArrowPreference` / `SwitchPreference` | 40 / 34 / 36 / 27 / 21 | 设置页主体，映射到 COUI `Group` + `Item` + `Divider` + `Footer` + `Switch` |
| `TextButton` / `IconButton` / `ButtonDefaults` | 37 / 37 / 28 | 映射到 COUI `Button` / `TopAppBarButton` / 自定义图标按钮 |
| `GlassDialog` / `GlassDialogButton` | 31 / 7 | 映射到 COUI `Dialog` / `SingleChoiceDialog` / `InputDialog` / `LoadingDialog` + `CouiDialogAction` |
| `GlassBottomSheet` | 15 | 映射到 COUI `BottomSheet`（`MutableState<Boolean>` 常驻） |
| `GlassDropdownPreference` / `GlassPopupItem` / `GlassTransformPopup` / `GlassSpinnerPreference` | 18 / 10 / 10 / 14 处文件 | 映射到 COUI `Menu`（行锚点/按钮锚点）或 `BottomSheet`，自建 `GlassSpinnerPreference` 包装 |
| `GlassTextField` / `basic.TextField` / `InputField` / `SearchBar` | 11 / 13 / 7 / 2 | 映射到 COUI `TextField` / `UnderlinedTextField` / `TextFieldSelector` / `SearchBar` |
| 玻璃/材质家族（`GlassOverlayBackdrop`、`GlassBackdrop`、`GlassTopAppBarDefaults`、`GlassPopupDefaults`、`GlassDefaults`、`GlassShape`、`GlassShadows` 等） | 标识符出现次数：156 / 36 / 35 / 35 / 24 / 16 / 19 | Eta 现有 OS4 玻璃架构整体换为 COUI 正文源/窗口源 + `couiGlassPanel`/`Backdrop` 管道 |
| 进度/选择控件（`InfiniteProgressIndicator`、`CircularProgressIndicator`、`Switch`、`Checkbox`、`Slider`、`NumberPicker`、`Tooltip*`） | 18 / 15 / 7 / 5 / 1 / 1 / 5 处 | 分别映射 COUI `ProgressBar`、`Switch`、`Checkbox`/`RadioButton`、`Slider`、`WheelPicker`；Tooltip 需自建 |

### 4.3 主题、排版、导航现状

- **主题入口**：`ui/app/AgentAppTheme.kt` 包裹 `MiuixTheme`，读取 `AppearanceSettings`（系统/浅色/深色、Monet、`AppearancePaletteStyle` 10 种、`AppearanceAccentColor` 9 种、纯黑背景、密度缩放、渐进模糊开关、滑动关闭、预测性返回等）。`HomeChatTheme` 还基于 Miuix `Colors` 做了首页聊天舞台的局部配色投影。
- **颜色字段**：主源码直接访问的 `MiuixTheme.colorScheme.*` 字段共 26 种，最高频：`onSurfaceVariantSummary`（184）、`primary`（138）、`onSurface`（116）、`onSurfaceVariantActions`（52）、`surfaceContainerHigh`（35）、`error`（33）、`outline`（28）、`surface`（28）、`surfaceContainer`（26）、`surfaceContainerHighest`（14）、`disabledOnSecondaryVariant`（14）。
- **文字样式**：`MiuixTheme.textStyles.*` 共 12 种：`footnote2`（174）、`footnote1`（142）、`body2`（98）、`body1`（29）、`headline1`（11）、`button`（10）、`subtitle`（9）、`title2`（5）、`title3`（2）、`main`（2）、`title4`（1）、`title1`（1）。COUI 的 11 个 `CouiTextKind` 无法一一对应。
- **根宿主/玻璃**：`AgentAppTheme(provideGlassHost=true)` 在根部套 Miuix `Scaffold`、`MiuixPopupHost`、`TopLayerHost`，并维护 `DemandSceneBackdrop`（按需录制根场景，空闲 350ms 后停止，以避免列表滚动与转场每帧全屏离屏渲染）；`ScaffoldPage` / `PageScaffold` 提供二级页统一骨架（42 个文件使用），`AdaptiveTopAppBar` 封装 `GlassTopAppBar` 折叠/宽屏固定标题。
- **导航**：`ui/navigation/AgentNavigator.kt` + `AppRoute.kt` 基于 Miuix `NavBackStack`/`NavKey`；`AgentAppRoot.kt`（约 1900 行）使用两个 `NavDisplay`（根路由 + 设置详情栈）、自定义 `navGraphicsTransition`、`NavDisplayEffects`、`rememberNavSystemCornerRadius`、`NavTransitions` 和双栏适配逻辑。
- **多入口**：除 `MainActivity` 外还有 6 个 Activity 通过 `AgentAppTheme` 包裹；`EtaAssistantOverlayService` 与 `AgentRuntimeOverlayHost` 通过 `ComposeView` setContent 使用 `AgentAppTheme`；`MangaReaderActivity` 有独立 `setContent`（其内部是否完全使用 Miuix 主题需在实施阶段单独核对）。
- **测试**：无 `androidTest` 目录；`src/test` 有 444 个 Kotlin 测试文件（Robolectric/JUnit），其中 101 个位于 `ui` 路径下，11 个直接引用 Miuix。
- **工作区**：`feat/coui-migration` 分支创建时工作区已有 244 条未提交条目（此前 staged/unstaged/untracked 的 WIP），迁移代码开始前需先提交/暂存基线。

---

## 5. 组件与架构映射表

### 5.1 主题与基础层

| Eta 现状（Miuix） | 迁移目标（COUI / Eta） |
| --- | --- |
| `AgentAppTheme`（`MiuixTheme`、`ThemeController`、`LocalContentColor`） | `EtaAppTheme`：`CouiTheme(darkTheme, colorScheme = palettes.couiColors, typography = ..., materialTint)` + `CompositionLocalProvider(LocalEtaColors, LocalCouiDarkTheme, LocalDensity, ...)`；外层保留 `AppearanceSettings` 解析 |
| `MiuixTheme.colorScheme.*` 26 个字段 | `EtaColors` 语义色门面：核心字段直接映射自 `CouiColorScheme`，衍生字段（surfaceContainer/High/Highest、error/onError、outline、disabled*、secondary/tertiaryContainer 等）由同一 HCT 种子生成；COUI 组件直接使用 `CouiTheme.colorScheme` |
| `MiuixTheme.textStyles.*` 12 种 | `EtaTypography`：保留既有字号/行高/字重；简单行文本逐步映射到 `CouiTextKind`（ItemTitle/ItemSummary/GroupTitle/GroupFooter/SheetTitle/Button 等），自定义排版用 `TextStyle` + `BasicText` 或 Eta `Text` 包装 |
| `squircleSurface` / `squircleBorder` | COUI 组件内部自动用 `CouiShape`；Eta 自有卡片/面板改用 `CouiShape`/`RoundedCornerShape`、`couiGlassPanel`、`couiShadow` 或普通 `background`+`border` |
| `MiuixTheme(colorScheme)` + `ThemeController`（Monet/10 种 palette/强调色/纯黑） | `EtaPaletteEngine`：用 Material Color Utilities（HCT）按现有 `AppearanceSettings` 输入生成 `EtaColors` 与 `CouiColorScheme`（含 `accent`、`controlAccent`、`background`、`card`、`container`、`barMaterialBase` 等）；纯黑模式覆盖 `background/surface/container` |
| `GlassDefaults` / `GlassMaterials` / `GlassShadows` / `GlassEdgeStrokes` / `GlassShape` / `glassPanel` | COUI `couiGlassPanel`、`CouiGlassPanelDefaults.material(...)`、`couiShadow`、`CouiFloatingSurface(s)`、`CouiTheme.materialTint`；按 API 34+ 全量可用；渲染器创建失败时保留纯色/普通阴影降级 |

### 5.2 页面骨架、顶栏与栏位

| Eta 现状 | 迁移目标 | 备注 |
| --- | --- | --- |
| 根 `Scaffold` + `MiuixPopupHost` + `TopLayerHost` + `LocalGlassSceneBackdrop` | 根部 `CouiTheme` → `ProvideCouiMenuBackdrop { windowSource -> Box(Modifier.fillMaxSize().then(windowSource)) { ... } }`；页面用 COUI `Scaffold`（自动正文源）或 Eta 自定义容器显式挂 `rememberCouiBackdrop()` + `.couiBackdrop(backdrop)` | COUI 窗口源不覆盖 `Scaffold`，必须在每个 Compose 根（Activity/悬浮窗）安装；`Menu`/材质 `Dialog`/`BottomSheet` 从窗口源读取 |
| `ScaffoldPage` / `PageScaffold`（42 个文件） | 保留 Eta 统一页面包装层，内部改用 COUI `Scaffold` + `TopAppBar`/`LargeTopAppBar`（手机折叠、宽屏 `TopAppBar`）+ `TopBarBackButton`；宽屏内容限宽/横向 cutout 逻辑保留 | 注意 COUI `Scaffold` 的 `PaddingValues` 与 `consumeWindowInsets` 规则；`TopAppBarSurface` 用于多行/底部内容顶栏 |
| `AdaptiveTopAppBar` + `GlassTopAppBar` + `TopBarBackdrop` | 手机：COUI `LargeTopAppBar` + `CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior`；宽屏：`TopAppBar`；聊天自定义多行顶栏：`TopAppBarSurface`（自定义 `bottomExtension`/内容）；保留渐进模糊偏好开关的映射（关闭时改用纯色/无模糊路径或 `ProvideCouiTopAppBarBlur` 配置） | Eta 现有 `BottomBarBackdrop` 也由 `TopAppBarSurface` 或 COUI 浮动栏/材质替代 |
| `TopBarBackButton` / `TopBarActionButton`（`GlassIconButton`） | COUI `TopAppBarButton`（API 34+，位于顶栏槽内自动获得内容色/材质；独立使用需为兄弟背景源）或 `Button` 纯图标样式 + `CouiIcons`/`EtaIcons` | 28.dp 图标尺寸与禁用态语义需在 Eta 包装层保持 |
| `MiuixScrollBehavior` / `overScrollVertical` / `scrollEndHaptic` | COUI `couiVerticalScroll` / `rememberCouiOverscrollEffect()` + `scrollBehavior`（`exitUntilCollapsedScrollBehavior`）；边界触感在 Eta 包装层保留 | 禁止跨列表共享 overscroll effect、双层纵向滚动 |
| `MiuixIcons.Symbol.Sidebar/NewMessage/More/...` 自定义聊天顶栏 | 保留 `AgentAppShell` 结构，顶栏按钮与弹层改用 COUI 组件和 `EtaIcons` | 聊天头部/侧栏是 Eta 自有框架，不属于 Miuix 页面骨架 |

### 5.3 设置项、列表与输入

| Eta 现状 | 迁移目标 |
| --- | --- |
| `SmallTitle` + `Card` + `FooterHint` | COUI `Group(title, footer, headerActions)`；`Footer`；`Card` 用于非设置场景时用 `CouiShape` 卡片容器 + `EtaColors.card` |
| `PreferenceGroupItem`（首尾圆角懒加载分组） | 评估：纯设置页改 COUI `Group`/`Item`；长动态列表保留 Eta 分组容器（使用 `EtaColors.card`/`CouiShape`）以维持懒加载性能 |
| `ArrowPreference` / `BasicComponent` | COUI `Item(onClick, icon, title, summary, trailing)`；`BasicComponent` 的 `bottomAction`/复杂布局用 `Item` + 自定义内容或 Eta 包装行 |
| `SwitchPreference` / `CheckboxPreference` / `Checkbox` | COUI `Switch` + `Item` 的 `toggleable` 组合（共享 `MutableInteractionSource`，加载态用 `Switch(loading=...)`）；`Checkbox` / `RadioButton` |
| `GlassDropdownPreference` / `GlassSpinnerPreference` / `GlassTransformPopup` / `GlassPopup` | COUI `Item`（`.couiMenuAnchor`）+ `Menu(anchor=...)`；下拉带摘要/多选/复杂内容时用 `Menu` 低层内容槽或 Eta 包装；`GlassPopupItem` → `CouiMenuItem`（暂无双行 summary 字段，按需自建内容行） |
| `TextField` / `GlassTextField` / `InputField` / `SettingsTextField` / `SecureTextField` | `SettingsTextField` 改 COUI `TextField`（`TextFieldState` 重载支持 `InputTransformation`）；`SecureTextField` 保留 `BasicSecureTextField` 实现但使用 `CouiTheme` 色彩/`EtaTypography`；`InputDialog` 使用 COUI 预设 |
| `SearchBar` + `InputField` | COUI `SearchBar`（API 34+ 自动浮动材质；需要兄弟背景源与 `CouiSearchBarState`）或 `TopAppBarSearch` |
| `GlassSegmentedTabRow` / `ChoiceChip` / `Chip` | COUI `SegmentedControl`（卡片内填色模式）；可滚动分类用 `ChipTabRow`（API 34+，需正文源之外兄弟 backdrop）；筛选标签用 `Chip` |
| `Slider` / `NumberPicker` | COUI `Slider`；`NumberPicker` → `WheelPicker`（或保留小数/文本输入的 Eta 输入 + 弹窗） |
| `InfiniteProgressIndicator` / `CircularProgressIndicator` | COUI `ProgressBar`（API 33+，需要时用 `showConicLight=false`）；独立加载动效用 COUI progress 或 Eta 自绘 |

### 5.4 浮层

| Eta 现状 | 迁移目标 |
| --- | --- |
| `GlassDialog` + `DialogActions` + `GlassDialogButton`/`GlassDialogButtonRole` | COUI `Dialog(visible=..., title, message/content, confirmAction=CouiDialogAction, dismissAction, placement = Center/Bottom, material = CouiDialogDefaults.material(...), backdrop = rememberCouiWindowBackdrop())`；确认框可直接用 `Dialog`，单选/输入/加载分别用 `SingleChoiceDialog` / `InputDialog` / `LoadingDialog`；保留 Eta `DialogActions` 作为 `actionRows` 适配层或删除 |
| `GlassBottomSheet`（模型选择、远程导入、子代理详情等） | COUI `BottomSheet(visible: MutableState<Boolean>, placement, leadingButton/trailingButton = CouiSheetButton, scrollableContent=false)`；保持调用常驻，不用 `if (visible)` 包裹 |
| `TopLayer` + `GlassPopup` / `GlassTransformPopup` + `GlassPopupItem` | COUI `Menu`（自动独立窗口绘制，由根部 `ProvideCouiMenuBackdrop` 提供窗口源）；删除 `TopLayer`/`TopLayerHost`、`MiuixPopupHost`、`LocalWindowComponentFrame`；IME 避让交给 `rememberCouiImeInsets()`（含弹窗夺焦场景） |
| `GlassOverlayBackdrop` / `LocalGlassPageBackdrop` / `LocalGlassSceneBackdrop` / `DemandSceneBackdrop` | 改用 `rememberCouiBackdrop()` + `ProvideCouiBackdrop` + `CouiBackdrop` 的 `activeConsumers`/`isolateWhenIdle` 机制（COUI 内部有消费者计数与空闲隔离，需在实施阶段实测其是否满足 Eta 的性能要求）；移除自建 Miuix `LayerBackdrop` 逻辑 |

### 5.5 导航

| Eta 现状 | 迁移目标 |
| --- | --- |
| `AppRoute : top.yukonga.miuix.kmp.nav.core.NavKey` | `AppRoute : androidx.navigation3.runtime.NavKey` |
| `AgentNavigator` 包装 Miuix `NavBackStack`（push/replace/pop/popToHome/current） | 保留 `AgentNavigator` 公共 API，内部改为 Navigation 3 `NavBackStack`/`SnapshotStateList`；保持去重、replace 截断栈、popToHome 语义 |
| `AgentAppRoot.kt` 的两个 `NavDisplay` + `NavEntryBuilder` + `navGraphicsTransition` + `NavDisplayEffects` + `NavTransitions.MiuixDefault` + `rememberNavSystemCornerRadius` | 使用 `PredictiveBackNavDisplay(entries, preset = CouiBackPreset.AOSP/CHATGPT, backHandlerEnabled, sceneStrategies, usePredictiveTransition, onBack, backgroundColor, contentColor, deviceCornerShape)`；保留 `suppressNavTransition` 对应逻辑（可切换即时/普通转场）；`predictiveBackEnabled` 偏好决定是否启用 COUI 预测性返回预设 |
| 双栏/平板导航与 `ConversationSidePaneScaffold`、`LocalShowTopBarBackButton` 等 | 保留 Eta 侧栏/双栏状态与布局；`sceneStrategies` 按需接入 Nav3 分栏策略，或继续由 Eta 自适应布局托管；需回归 `AgentNavigationRestorationTest`、`TabletAdaptiveLayoutTest` |
| `AppRouteSerializationTest`、导航恢复测试 | 改用 AndroidX Navigation 3 的 `NavKey` 序列化/保存方式后重写断言 |

### 5.6 图标

- 目标：Eta 自有 `EtaIcons` 对象，对外暴露 `ImageVector`（或 `@Composable` 取色），内部来源：
  1. 已存在的 `androidx.compose.material:material-icons-extended`（Rounded 系列，40 个文件已用）覆盖大部分通用语义（Add、Delete、Edit、Refresh、Copy、Search、Lock、Show/Hide、Play/Pause、Chevron…）；
  2. COUI 可选 `coui-icons` 覆盖 COUI 组件相关系统图标（Back、Next、Popup、Close、Add、More、Scan 等，保持与组件默认视觉一致）；
  3. 缺失的 HyperOS 专属语义（如 `Ai`、`AiWriting`、`MemoryFunction`、`HapticIntensity`、`Bokeh/BookCourseSchedule` 等）用 Lucide/Material/自绘 vector 补全。
- 97 个唯一符号需要一张映射表；实施时先产出 `Miuix symbol → EtaIcons` 对照表并由用户/审阅确认视觉替代。
- 81 个文件直接用 `MiuixIcons`，69 个文件用 `rememberSymbolPainter`；迁移后不保留 `miuix-icons-symbol` 依赖。

### 5.7 非 `ui/` 目录的悬浮界面

- 涉及 `agent/voice` 6 个文件、`agent/overlay` 5 个文件、`agent/runtime/AgentRuntimeOverlayHost.kt` 1 个文件。它们由 Service 或 WindowManager 的 `ComposeView` 承载，不一定有 Activity 级 `Scaffold`。
- 迁移要求：每个 `ComposeView` 根包裹 `CouiTheme` + `ProvideCouiMenuBackdrop`（如需要菜单/材质弹层）；没有不透明全屏正文源时，不要强行依赖模糊材质，使用 COUI 纯色表面/阴影/细边框降级；确认 `LocalDensity` 缩放、叠加窗口触摸与返回键逻辑不受影响。
- `MangaReaderActivity` 等独立 `setContent` 入口需单独核对是否使用了 Miuix 主题或控件。

---

## 6. 迁移方案与阶段划分

### 阶段 0：准备与基线（建议先做，半天～1 天）

1. 处理当前工作区 WIP：确认 244 条未提交变更的去留，提交到 `feat/coui-migration` 或另行保存（**不要与迁移改动混在同一次提交**）。
2. 记录基线：运行并保存 `:app:lintDebug :app:testDebugUnitTest :app:assembleDebug` 结果、APK 大小、关键页面截图/录屏、聊天列表滚动性能基线。
3. 依赖变更：在 `gradle/libs.versions.toml` 增加 `coui = "17.0.2"`（及 `coui-icons` 同版本）、`material-color-utilities`（若需保留动态取色）；先以并行依赖方式加入 `coui` / `coui-icons`，保留 Miuix 直到最后阶段。
4. 建立迁移台账：196 个文件清单 + 状态（未迁移/迁移中/完成），CI 或脚本统计 `top.yukonga.miuix` 剩余引用数；新增代码禁止引用 Miuix。
5. 建立 Eta 主题适配层空壳：`EtaAppTheme`、`EtaColors`、`EtaTypography`、`EtaIcons`、`EtaPaletteEngine` 及测试。

**验收**：分支可编译；COUI 与 Miuix 共存可构建；基线测试/性能数据归档。

### 阶段 1：基础层（主题、配色、排版、图标、根宿主）

1. 实现 `EtaPaletteEngine`：按 `AppearanceSettings` 的 `themeMode/monetEnabled/paletteStyle/accentColor/pureBlackEnabled` 生成 `CouiColorScheme` 与 `EtaColors`；对齐浅色/深色、Monet 开/关、纯黑、10 种 palette style（如保留）；补充单元测试（关键角色对比度、纯黑、强调色映射、默认值）。
2. 实现 `EtaAppTheme`：`CouiTheme` + `LocalCouiDarkTheme` + `LocalEtaColors` + `LocalEtaTypography` + 现有密度缩放；保留现有 `AppearanceSettings` / `LocalResolvedDarkMode` 对外语义。
3. `EtaTypography` 与文本包装：把 12 种 Miuix 文字样式迁移为 Eta token；通用 `Text` 包装支持旧调用参数与新 COUI `Text`/`CouiTextKind`。
4. `EtaIcons`：完成约 97 个 Miuix Symbol 到 Material Rounded/Lucide/COUI 图标的映射与原尺寸适配；清理对 `MiuixIcons`/`rememberSymbolPainter` 的使用。
5. 根宿主改造：`AgentAppTheme(provideGlassHost=true)` 改为 `CouiTheme` + `ProvideCouiMenuBackdrop` + COUI `Scaffold` 或 Eta 根容器；保留 `TopLayerHost` 过渡期兼容（旧 Miuix 页面仍需要），待阶段 3 移除；检查 `LocalDensity`、`LocalLayoutDirection`、内边距。
6. 接入 COUI 首个试点页面（建议 `AppearanceSettingsScreen` 或一个低风险设置页）：`ScaffoldPage` → COUI `Scaffold` + `TopAppBar`/`LargeTopAppBar`，验证主题、顶栏模糊、返回按钮、设置行、分组卡片、下拉菜单、对话框、开关和输入框。

**验收**：试点页面完全无 Miuix 引用且视觉与交互通过；主题单测通过；根宿主中 COUI 对话框/菜单/底部面板可正常显示材质或纯色降级。

### 阶段 2：导航与壳层

1. `AppRoute` 实现 AndroidX `NavKey`；重写 `AgentNavigator`（保持外部 API）；接入 Navigation 3 依赖与 `PredictiveBackNavDisplay` 转场预设（AOSP/CHATGPT 按产品选择；`predictiveBackEnabled` 开关可切换）。
2. 改造 `AgentAppRoot.kt` 两处 `NavDisplay` 与转场/效果/圆角系统，保留：
   - 根路由与设置详情栈的返回栈语义；
   - 双栏/平板 `ConversationSidePaneScaffold` 与 `TabletAdaptiveLayout`；
   - `suppressNavTransition` 即时跳转；
   - 预测性返回手势与返回回调；
   - 路由恢复（`AgentNavigationRestorationTest`、`AppRouteSerializationTest`）。
3. 改造 `AgentAppShell`、`ScaffoldPage`/`PageScaffold`、`AdaptiveTopAppBar`、`TopBarBackdrop`、`TopBarButtons`：统一为 COUI `Scaffold`/`TopAppBar`/`TopAppBarButton`/`TopAppBarSurface`，建立正文源/窗口源关系，移除 `MiuixPopupHost`、`TopLayerHost`、Miuix `LayerBackdrop`。
4. 聊天首页壳层（`AgentAppShell` 的侧栏、顶栏、输入栏、`ConversationPane`）接入 COUI 背景源与顶栏/多行顶栏；保留 Eta 自己的三栏/抽屉布局，不强行套用 COUI `NavigationBar`（除非页面确有底部标签栏）。

**验收**：所有路由可进入/返回/恢复；预测性返回手势与 `predictiveBackEnabled` 开关行为一致；平板双栏与横屏安全区回归通过；根壳层无 Miuix。

### 阶段 3：浮层与通用控件

1. 统一替换 `GlassDialog` → COUI `Dialog` 系列：封装 Eta `EtaDialog`/`EtaConfirmDialog` 适配层，统一 `CouiDialogAction`、`placement`（手机底部/大屏居中）、`material` + 窗口源、破坏性操作颜色（`CouiButtonDefaults.primaryColors(errorColor)` 或对应 Dialog 颜色）。
2. 替换 `GlassBottomSheet` → COUI `BottomSheet`：保留模型选择、远程导入、子代理详情、消息来源等面板；处理 `scrollableContent=false`、提交按钮固定、`swipeDismissEnabled` → `draggable`/`dismissOnClickOutside`、大屏居中。
3. 替换 `GlassDropdownPreference` / `GlassSpinnerPreference` / 各类 `GlassPopup`/`GlassTransformPopup` → COUI `Menu`（行锚点/按钮锚点）+ `Item`；删除 `TopLayer` 相关代码与 `GlassPopupDefaults` 等。
4. 替换输入/开关/复选/滑条/进度/分段控件：`TextField`/`GlassTextField`、`Switch`、`Checkbox`、`Slider`、`SegmentedControl`/`ChipTabRow`、`ProgressBar`、`WheelPicker`。
5. 处理缺口：`SecureTextField`、`TooltipBox/RichTooltip`、`GlassSpinnerPreference` 双行摘要、`GlassSegmentedTabRow` 滚动/样式、`NumberPicker` 等，全部以 Eta 包装层实现且不再引用 Miuix。

**验收**：全仓 `Glass*` 组件引用清零（除过渡期兼容层外）；输入法弹起/避让、键盘前方操作栏、弹窗返回/外点、底部面板拖动关闭等交互通过；`GlassComponentsTest` 等测试重写并通过。

### 阶段 4：设置类/二级页面（87 个页面文件，分批）

按包分批迁移，每批一个独立提交（可独立构建/测试/回滚）：

- **Batch A（低风险设置页）**：`settings`、`enhance`、`extensions`、`skills`、`subagent`、`backup`、`permissions`、`tools`、`memory`；
- **Batch B（表单/列表密集页）**：`providers`、`mcp`、`scheduled`、`projects`、`voice`、`imagegen`；
- **Batch C（复杂自定义页）**：`manga`、`pixiv`、`terminal`、`browser`、`characters`、以及剩余 `screens` 文件。

每批工作：`SmallTitle/Card/ArrowPreference/BasicComponent/SwitchPreference` → `Group/Item/Divider/Footer/Switch`；`GlassDialog/GlassBottomSheet/GlassDropdown` → COUI 浮层；`Text/Icon` → Eta/COUI 文本图标；`MiuixTheme` 取色 → `EtaColors`/`CouiTheme`。复杂页面（终端、漫画阅读器、Pixiv 浏览器、角色编辑）优先只做“主题/基础控件替换”，保留自定义布局与 Canvas 绘制。

**验收**：每批 `rg top.yukonga.miuix` 只减不增；相关 Robolectric/UI 测试通过；浅色/深色/Monet/纯黑/密度缩放截图核对。

### 阶段 5：聊天、Markdown 与富卡片（16 个 markdown 文件 + chat 组件）

1. 聊天壳层与输入区：`AgentChatInputBar` / 玻璃输入框改用 COUI `MessageInputBar`（API 34+）或 `couiGlassPanel` + COUI `TextField`/`Button`；附件、队列条、模型选择、语音控件改用 COUI `Chip`/`Menu`/`BottomSheet`。
2. 消息与工具卡片：`ChatMessageItem`、`AgentToolActivity`、`AgentWorkProcess`、`DimensionDeckCard`、Manga/Pixiv 卡片、图片 Deck/Grid 等保留 Eta 自有组件，移除 Miuix `Card`/`Text`/`Icon`/`squircle*`/`Glass*`，改用 `EtaColors` + `CouiShape`/`CouiGlassPanel`/`CouiButton`/`CouiIcon`。
3. Markdown/富文本：`MarkdownContent`、`MarkdownStyle`、`Eta*Card`、`Mermaid`/数学/图表等 16 个文件的文字样式与颜色对接 `EtaTypography`/`EtaColors`，去除 `MiuixTheme`。
4. `HomeChatTheme` 旧 Miuix 局部投影逻辑迁移为 `EtaColors` 的聊天配色角色（保留浅色/深色/纯黑分层效果）。

**验收**：聊天滚动帧率/内存不劣于基线；代码块、表格、图表、图片、动漫/Pixiv 结果卡片渲染正常；无 Miuix 引用。

### 阶段 6：悬浮窗、服务与独立 Activity

1. `EtaAssistantOverlayService`、`AgentRuntimeOverlayHost`、`agent/overlay/ui/*`、`agent/voice/ui/*` 的 `ComposeView` 根包 `CouiTheme` + 必要的 `ProvideCouiMenuBackdrop`；为透明/非全屏悬浮窗提供纯色/阴影降级，验证触摸穿透、窗口焦点、返回键、密度缩放、深色模式。
2. 独立 Activity：`AgentBrowserActivity`、`MangaSettingsActivity`、`MangaReaderActivity`、`ExtensionHubActivity`、`PixivViewerActivity`、`PixivSettingsActivity` 逐一迁移主题与控件。
3. `VirtualDisplayStageEntryActivity` 及运行时的虚拟屏舞台卡片检查（`AgentOverlay*`、`VirtualDisplayStageCard` 等）。

**验收**：所有悬浮窗/独立页面无 Miuix 引用；服务启动、权限弹窗、窗口层级与系统返回行为回归通过。

### 阶段 7：收尾与清理

1. 删除 Miuix 依赖、ProGuard 规则和历史兼容包装/过渡代码（`GlassBackdrop`、`DemandSceneBackdrop`、`TopLayer`、`MiuixPopupHost` 等）。
2. 清理 `LocalGlass*`、旧 `MiuixTheme` 引用与无用文件，确保无死代码。
3. 更新 `docs/UI_COMPONENTS.md`（改为 COUI 组件体系说明）、`docs/THIRD_PARTY_NOTICES.md`（移除 Miuix 声明，加入 COUI 的 MPL-2.0/NOTICE/TRADEMARKS 与新增传递依赖声明）、`README.md`/`README_EN.md`、代码注释中的 Miuix/HyperOS 描述。
4. 全量回归：CI 三件套 + `assembleRelease` + 真机/模拟器视觉走查 + 性能对比 + 依赖图检查 + 禁用词扫描。

**验收**：第 2 节 Definition of Done 全部满足，合并/交付。

---

## 7. 验证与质量保障

- **自动检查**（与 `.github/workflows/pr-check.yml` 对齐）：
  - `./gradlew --no-daemon --no-configuration-cache --continue :app:lintDebug :app:testDebugUnitTest :app:assembleDebug`
  - 发版相关：`assembleRelease`（验证 R8 收缩后 COUI/Compose/Navigation3 正常，无缺失类与资源）
  - 迁移进度脚本：`rg -l "top\\.yukonga\\.miuix" app/src` 计数按批次下降；`./gradlew :app:dependencies` 确认 `top.yukonga.miuix` 消失、`io.github.itoseo:coui` 存在
- **新增/重写测试**：
  - `EtaPaletteEngine`：浅/深色、Monet 开关、palette styles、强调色、纯黑、对比度/关键色断言；
  - `EtaIcons` 映射完整性（97 个旧符号均有替代，无空向量）；
  - `AgentNavigator` 行为（push/replace/pop/popToHome）、路由恢复与序列化；
  - 重写 11 个 Miuix 测试：`GlassComponentsTest`、`ChatDarkModeThemeTest`、`TabletAdaptiveLayoutTest`、`AgentNavigationRestorationTest`、`ChatDisplayD0UiTest`、`SpeechDictationGestureTest`、`InputPopupPositionProviderTest`、`DimensionDeck*Test`、`ToolCatalogUiTest`、`EtaVoicePanelTouchTest` 等；
  - 为对话框/底部面板/下拉菜单/输入框/开关/分段控件的交互补充 Robolectric Compose 测试（保持常驻显隐、返回键、`placement`、禁用态）。
- **真机/模拟器矩阵**（Eta 最低 API 34）：
  - Android 14（API 34）与最新可用 API（35/36/37）：顶栏模糊、玻璃面板、浮动按钮、消息输入栏、拦截手势；
  - 浅色/深色、Monet 开/关、各 palette style、纯黑、密度 80%–110%；
  - 手机竖屏/横屏、平板/折叠屏双栏、横屏挖孔安全区；
  - 输入法弹起/收起（含 `InputDialog`、`BottomSheet`、聊天输入栏）、预测性返回手势；
  - 悬浮助手服务/虚拟屏/悬浮胶囊/独立 Activity。
- **性能与稳定性**：
  - 记录迁移前后：冷启动、设置页/聊天页滚动 jank 帧率、内存峰值、APK 体积（移除 7 个 Miuix 模块、加入 COUI/Navigation3/DynamicAnimation 的变化）；
  - 重点观察 COUI `Backdrop` 录制与 shader 玻璃在聊天长列表上的 GPU 开销；验证渲染器创建失败/低端设备降级路径；
  - `release` 构建开启 R8/资源裁剪后回归关键页面，确认 COUI 资源与反射/序列化规则正常。

---

## 8. 风险与应对

| 风险 | 影响 | 应对 |
| --- | --- | --- |
| 上游较新且 API 波动（2026-10 创建，17.0.3-alpha 已出现破坏性改动） | 升级/迁移返工 | 固定使用 `17.0.2` 稳定版与 Maven Central；所有 COUI 调用收敛到 Eta 包装层（`EtaDialog`、`EtaBottomSheet`、`EtaTheme`、`EtaIcons`），业务代码不直接散落 COUI 类型；升级另开任务并跑完整回归 |
| 动态取色/调色板能力缺失 | 现有“外观”设置体验下降 | 用 Material Color Utilities（HCT）自建 `EtaPaletteEngine` 复刻；如工作量大，先保 Monet + 强调色 + 纯黑，再逐项补 10 种 palette style；在方案确认时与用户确认保留范围 |
| 主题/排版/颜色映射偏差 | 大面积视觉变化、对比度/可读性回归 | 阶段 1 先产出 token 映射表与对比度测试；每批页面截图对比；保留 `EtaColors`/`EtaTypography` 明确语义，禁止业务代码直接硬编码颜色 |
| 导航重写回归 | 返回栈、恢复、双栏、预测性返回、手势动画异常 | 先保持 `AgentNavigator` API 不变，逐项对照现有导航测试；保留 Eta 双栏布局与 `suppressNavTransition` 语义；COUI 转场预设先选一种并在真机验证手势；必要时保留 Eta 自定义转场适配 Navigation3 |
| 玻璃/模糊性能回退 | 聊天滚动掉帧、耗电 | 复用 COUI `activeConsumers`/`isolateWhenIdle` 机制并做真机帧率对比；对长列表/悬浮窗提供纯色降级；保留渐进模糊开关并实际生效 |
| 97 个图标替换后语义/风格不一致 | 用户认知偏差 | 建集中 `EtaIcons` 映射表，统一尺寸/线宽/圆角；优先复用已有 Material Rounded，HyperOS 专属语义用合理近似图标并在交付前走查 |
| 共存期间双主题漂移 | 页面之间样式不一致、维护成本 | 单一 `AppearanceSettings` 数据源同时驱动旧 Miuix 与 COUI 主题；台账按批次收敛，禁止新增 Miuix 依赖；尽早完成基础层与壳层 |
| 悬浮窗/服务窗口没有不透明正文源 | COUI 材质不可用或采样异常 | 使用纯色/阴影/细边框降级；不在透明窗口上强行开启玻璃；每个 Compose 根单独接主题/窗口源 |
| 合规与商标 | 分发风险 | 保留 COUI LICENSE/NOTICE/TRADEMARKS 声明，更新 THIRD_PARTY_NOTICES；不修改 COUI 源码（若修改则按 MPL 公开改动文件）；不暗示 OPPO/ColorOS 关联；移除 Miuix 声明前先下线其依赖与资源 |
| 现有未提交 WIP 与迁移混淆 | 回滚困难、diff 污染 | 阶段 0 先提交/暂存当前 244 条变更；迁移每阶段独立提交 |

---

## 9. 工作量粗估

按单名熟悉 Eta 代码的开发者估算（仅作排期参考，实际取决于外观取舍与验收标准）：

| 阶段 | 估算 |
| --- | --- |
| 0 准备/基线/依赖 | 0.5–1 天 |
| 1 基础层（配色引擎、主题、排版、图标、根宿主、试点页） | 3–5 天 |
| 2 导航与壳层（Navigation3 + 根壳层 + ScaffoldPage/顶栏） | 5–8 天 |
| 3 浮层与通用控件 | 5–8 天 |
| 4 设置类/二级页面（87 文件，3 批） | 15–25 天 |
| 5 聊天、Markdown 与富卡片 | 8–12 天 |
| 6 悬浮窗/服务/独立 Activity | 5–8 天 |
| 7 移除 Miuix、文档合规、全量回归 | 5–8 天 |
| **合计** | **约 47–75 人日（约 7–11 周）** |

若放弃现有 Monet/10 种调色板风格、改为 COUI 原生预设 + 少量强调色，可减少约 2–4 天；若要求旧视觉逐像素对齐，则会显著增加聊天/富卡片/玻璃层的适配与走查时间。

---

## 10. 已确认的产品决策

1. **外观特性保留程度**：已确认**保留全部外观能力**——保留现有 `AppearanceSettings` 的 Monet、10 种 palette style、强调色、纯黑、密度缩放、渐进模糊、滑动关闭、预测性返回等能力；在 Eta 内自建 HCT 配色引擎映射到 COUI 主题与 Eta 语义 token。
2. **视觉目标**：已确认**采用 COUI/ColorOS 17 原生视觉**——保留 Eta 信息架构与功能，全面使用 COUI 组件与材质，不追求与旧 Miuix/HyperOS 玻璃风逐像素一致。
3. **迁移节奏（技术方案）**：在 `feat/coui-migration` 上按阶段分批提交，过渡期允许 Miuix 与 COUI 共存，最终一次性移除 Miuix 依赖、规则与声明。
4. **COUI 版本（技术方案）**：固定 `17.0.2` 稳定版（Maven Central），不跟随 `main` / `17.0.3-alpha*`。

> 下一步：先处理阶段 0 的工作区基线（提交/暂存当前 WIP），记录基线构建与测试，然后进入阶段 0/1 实施。

---

## 11. 关键参考

- COUI-Kit 仓库：<https://github.com/ItosEO/COUI-Kit>
- 快速开始：`docs/guide/getting-started.md`
- 兼容要求：`docs/guide/compatibility.md`
- 外观与预设：`docs/guide/appearance.md`
- 宿主页面接入：`docs/guide/secondary-pages.md`
- 组件目录：`docs/components/README.md`
- Agent Skill（接入避坑指南）：`skills/coui-kit/SKILL.md` 及其 `references/*.md`
- Nav3 转场：`docs/components/predictive-back.md`
- 版本记录：`CHANGELOG.md`
- Eta 现有 UI 文档：`docs/UI_COMPONENTS.md`
- Eta 主题入口：`app/src/main/kotlin/io/github/qilaiwing/eta/ui/app/AgentAppTheme.kt`
- Eta 页面骨架：`app/src/main/kotlin/io/github/qilaiwing/eta/ui/components/ScaffoldPage.kt`
- Eta 根壳与导航：`app/src/main/kotlin/io/github/qilaiwing/eta/ui/app/AgentAppRoot.kt`、`ui/app/AgentAppShell.kt`、`ui/navigation/AgentNavigator.kt`
- 构建与依赖：`gradle/libs.versions.toml`、`app/build.gradle.kts`、`app/proguard-rules.pro`
