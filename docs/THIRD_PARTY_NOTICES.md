# 第三方声明

## 终端原生组件

Eta 的免 Root Linux 后端以独立进程运行 [PRoot](https://github.com/termux/proot)，并静态链接 [talloc](https://talloc.samba.org/) 与 [libandroid-shmem](https://github.com/termux/libandroid-shmem)。PRoot 源码采用 GPL-2.0-or-later；talloc 采用 LGPL-3.0-or-later；libandroid-shmem 采用 BSD-3-Clause。附带的组合 PRoot 可执行程序按 GPL-3.0-or-later 分发，各组件版权与许可证保留。

APK 的 `assets/native-sources` 附带校验过的原始源码，以及从实际构建入口自动生成的脚本、PTY 源码和补丁包；`assets/licenses` 附带许可证全文。构建脚本与说明位于 [终端原生组件](TERMINAL_NATIVE.md)。这些独立第三方程序继续适用各自许可证。

## models.dev 模型目录

Eta 的离线模型目录快照来自 [models.dev](https://models.dev/api.json)，由 `scripts/update-models-dev-catalog.py` 获取原始 JSON 并压缩后随 APK 分发。models.dev 的目录数据和源码采用 [MIT License](https://github.com/anomalyco/models.dev/blob/dev/LICENSE)，版权归 © 2025 models.dev。版权与许可全文随 APK 保存在 [`assets/licenses/models-dev-MIT.txt`](../app/src/main/assets/licenses/models-dev-MIT.txt)。

## 网页正文解析

Eta 使用 [jsoup](https://jsoup.org/) 在本机解析已经下载的 HTML。jsoup 采用 MIT License，版权归 Jonathan Hedley；许可全文随 APK 保存在 [`assets/licenses/jsoup-MIT.txt`](../app/src/main/assets/licenses/jsoup-MIT.txt)。依赖版本以 `gradle/libs.versions.toml` 为准。

Android 标准库兼容使用 [desugar_jdk_libs](https://github.com/google/desugar_jdk_libs) 的 NIO 规格，按 GNU GPL v2 with Classpath Exception 分发，许可全文保存在 [`assets/licenses/desugar-jdk-libs-LICENSE.txt`](../app/src/main/assets/licenses/desugar-jdk-libs-LICENSE.txt)。这些组件保留各自许可证权利。

## Mermaid 图表

富格式消息中的 Mermaid 图表使用 [Mermaid](https://github.com/mermaid-js/mermaid) 离线渲染，`assets/mermaid/` 随 APK 分发压缩脚本与本地 HTML 容器。Mermaid 采用 MIT License，版权归 © 2014–2024 Knut Sveidqvist；许可全文随 APK 保存在 [`assets/licenses/mermaid-MIT.txt`](../app/src/main/assets/licenses/mermaid-MIT.txt)。

## 账号身份验证

Eta 使用 [Nimbus JOSE + JWT](https://connect2id.com/products/nimbus-jose-jwt) 校验 OAuth 登录的签名和身份声明。该库由 Connect2id Ltd. 维护，采用 Apache License 2.0；许可全文随 APK 保存在 [`assets/licenses/nimbus-jose-jwt-Apache-2.0.txt`](../app/src/main/assets/licenses/nimbus-jose-jwt-Apache-2.0.txt)。依赖版本以 `gradle/libs.versions.toml` 为准。

## COUI-Kit

Eta 的应用界面使用 [COUI-Kit](https://github.com/ItosEO/COUI-Kit) 的 `io.github.itoseo:coui` 与 `io.github.itoseo:coui-icons`（版本 17.0.2），以二进制依赖方式通过 Maven Central 引入，未修改 COUI-Kit 源码。COUI-Kit 自有源码采用 [Mozilla Public License 2.0](https://github.com/ItosEO/COUI-Kit/blob/main/LICENSE)（MPL-2.0），与 Eta 整体采用的 GPL-3.0 兼容；许可全文随 APK 保存在 [`assets/licenses/coui-LICENSE-MPL-2.0.txt`](../app/src/main/assets/licenses/coui-LICENSE-MPL-2.0.txt)，上游 `NOTICE` 与名称标识使用政策分别保存在 [`assets/licenses/coui-NOTICE.txt`](../app/src/main/assets/licenses/coui-NOTICE.txt) 与 [`assets/licenses/coui-TRADEMARKS.md`](../app/src/main/assets/licenses/coui-TRADEMARKS.md)。

COUI-Kit 包含的第三方来源声明：

- 阴影几何与曲面细分文件 `CouiShadowFastGeometry.kt`、`CouiShadowTessellator.kt` 源自 Google Skia 的 BSD 许可代码，许可全文保存在 [`assets/licenses/coui-skia-BSD.txt`](../app/src/main/assets/licenses/coui-skia-BSD.txt)。
- `coui_search.xml` 矢量图标源自 AndroidX Material Icons `Outlined.Search`（Copyright 2025 The Android Open Source Project），采用 Apache License 2.0，许可全文保存在 [`assets/licenses/coui-androidx-Apache-2.0.txt`](../app/src/main/assets/licenses/coui-androidx-Apache-2.0.txt)。
- 部分系统矢量图标、开关加载图片与交互资源参考 ColorOS 17 系统资源，来源与许可说明见上游 `coui/ICON_SOURCES.md`、`coui/RESOURCE_SOURCES.md` 与 `NOTICE`，随 COUI-Kit 按 MPL-2.0 及原权利人许可使用。

COUI-Kit 的名称、Logo 与标识归其作者所有，受上游 `TRADEMARKS.md` 约束；Eta 仅在“基于 COUI-Kit 构建”的事实范围内提及该名称，不使用其 Logo 或官方发布标识，也不暗示 COUI-Kit 作者或 OPPO/ColorOS 对 Eta 的赞助、认可或合作关系。

## Material Color Utilities

Eta 使用 [Material Color Utilities](https://github.com/material-foundation/material-color-utilities)（通过 `com.materialkolor:material-color-utilities` 6.1.0 发布）在设备端生成 HCT 动态配色与调色板风格。该库采用 Apache License 2.0，版权归 Google LLC 及贡献者；许可全文随 APK 保存在 [`assets/licenses/material-color-utilities-Apache-2.0.txt`](../app/src/main/assets/licenses/material-color-utilities-Apache-2.0.txt)。依赖版本以 `gradle/libs.versions.toml` 为准。

## AndroidX Navigation 3 与 DynamicAnimation

Eta 的页面导航使用 AndroidX Navigation 3（`androidx.navigation3:navigation3-runtime/ui`），界面动效使用 `androidx.dynamicanimation`。这些 AndroidX 库采用 [Apache License 2.0](https://github.com/androidx/androidx/blob/androidx-main/LICENSE.txt)，版权归 The Android Open Source Project。

## DexKit

Eta 使用 [DexKit](https://github.com/LuckyPray/DexKit) 解析系统应用的 DEX 特征，定位经过混淆的 Hook 目标。依赖版本以 `gradle/libs.versions.toml` 为准，官方发布记录见 [Releases](https://github.com/LuckyPray/DexKit/releases)。

DexKit 的 JVM 接口等非 `Core/` 代码采用 [Apache License 2.0](https://github.com/LuckyPray/DexKit/blob/2.2.0/LICENSE)，`Core/` 原生解析代码采用 [GNU LGPL v3](https://github.com/LuckyPray/DexKit/blob/2.2.0/Core/LICENSE)。Eta 通过官方 AAR 使用其独立原生动态库；上游源码、构建配置与版权声明可在 [官方源码](https://github.com/LuckyPray/DexKit/tree/2.2.0) 获取。这些第三方组件继续适用各自许可证。

## JetBrains Mono

终端界面使用 [JetBrains Mono](https://github.com/JetBrains/JetBrainsMono) 2.304 的无连字版本（Regular、Bold），以字体资源随 APK 分发。该字体采用 SIL Open Font License 1.1，版权归 The JetBrains Mono Project Authors；许可全文随 APK 保存在 [`assets/licenses/jetbrains-mono-OFL.txt`](../app/src/main/assets/licenses/jetbrains-mono-OFL.txt)。

## Eta UI 图标（EtaIcons）

Eta 的通用界面图标（139 项 `EtaIcons`）由 `ui/coui/EtaIcons.kt` 与 `ui/coui/EtaIconVectors.kt` 以纯 `ImageVector` 定义，不再依赖 AndroidX Compose Material Icons（已从 `app/build.gradle.kts` 与 `gradle/libs.versions.toml` 移除 `material-icons-extended`）。主体路径几何大量采用或改写自 [Lucide Icons](https://github.com/lucide-icons/lucide) 的标准 24×24 线条图标（ISC License），并在 2026 年 12 月的 v2 光学统一重设计中按 16–19.5 单位光学主体、`(12, 12)` 视觉重心、2dp Round 描边与成对共享轮廓规则重新缩放、居中或局部重绘（例如 `Hide` 改为复用 `Show` 眼部轮廓并追加斜杠，`VolumeUp`/`VolumeOff` 与 `Bookmark*` 共享轮廓子路径）。造型语言同时参考 COUI-Kit demo app 与 `coui-icons` 的 ColorOS 17 圆润线条风格（COUI-Kit 采用 MPL-2.0，声明见上文）。Lucide 的 ISC 许可全文随 APK 保存在 [`assets/licenses/lucide-ISC.txt`](../app/src/main/assets/licenses/lucide-ISC.txt)，并同时列于下方 “Lucide Atom” 章节；不包含 Material Icons 路径。品牌/服务商 logo、角色头像与封面、插画及 launcher icon 不在该体系内，仍沿用各自来源声明。

## 应用图标

Eta 的应用图标取材自 Google [AI Edge Gallery](https://github.com/google-ai-edge/gallery) 的应用图标，转换为 VectorDrawable 并保留安全留白，通知图标为其单色变体。AI Edge Gallery 采用 [Apache License 2.0](https://github.com/google-ai-edge/gallery/blob/main/LICENSE)。

## Lucide Atom

思考图标使用 [Lucide Atom](https://github.com/lucide-icons/lucide/blob/main/icons/atom.svg)，以本地 VectorDrawable 资源保存，不依赖 Lucide 图标库。该图标采用 ISC License：

```text
ISC License

Copyright (c) 2026 Lucide Icons and Contributors

Permission to use, copy, modify, and/or distribute this software for any
purpose with or without fee is hereby granted, provided that the above
copyright notice and this permission notice appear in all copies.

THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES
WITH REGARD TO THIS SOFTWARE INCLUDING ALL IMPLIED WARRANTIES OF
MERCHANTABILITY AND FITNESS. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR
ANY SPECIAL, DIRECT, INDIRECT, OR CONSEQUENTIAL DAMAGES OR ANY DAMAGES
WHATSOEVER RESULTING FROM LOSS OF USE, DATA OR PROFITS, WHETHER IN AN
ACTION OF CONTRACT, NEGLIGENCE OR OTHER TORTIOUS ACTION, ARISING OUT OF
OR IN CONNECTION WITH THE USE OR PERFORMANCE OF THIS SOFTWARE.
```

## Android Hidden API Bypass

Eta 使用 [Android Hidden API Bypass](https://github.com/LSPosed/AndroidHiddenApiBypass) 应用用户选择的预测性返回设置。该库采用 [Apache License 2.0](https://github.com/LSPosed/AndroidHiddenApiBypass/blob/main/LICENSE)。

## Lobe Icons

模型与提供商品牌图标来自
[Lobe Icons](https://github.com/lobehub/lobe-icons) 的
`@lobehub/icons-static-avatar` 1.13.0。原始 1280×1280 WebP 素材在不改变颜色和比例的前提下，无损缩放为 128×128 后随 Eta 本地打包。

| Eta 资源 | Lobe Icons Avatar |
| --- | --- |
| `provider_logo_openai.webp` | `openai.webp` |
| `provider_logo_anthropic.webp` | `anthropic.webp` |
| `provider_logo_bailian.webp` | `bailian.webp` |
| `provider_logo_deepseek.webp` | `deepseek.webp` |
| `provider_logo_kimi.webp` | `kimi.webp` |
| `provider_logo_mimo.webp` | `xiaomimimo.webp` |
| `provider_logo_minimax.webp` | `minimax.webp` |
| `provider_logo_stepfun.webp` | `stepfun.webp` |
| `provider_logo_siliconflow.webp` | `siliconcloud.webp` |
| `provider_logo_openrouter.webp` | `openrouter.webp` |
| `model_logo_claude.webp` | `claude.webp` |
| `model_logo_qwen.webp` | `qwen.webp` |
| `model_logo_zai.webp` | `zai.webp` |
| `model_logo_chatglm.webp` | `chatglm.webp` |
| `model_logo_gemini.webp` | `gemini.webp` |
| `model_logo_gemma.webp` | `gemma.webp` |
| `model_logo_grok.webp` | `grok.webp` |
| `model_logo_meta.webp` | `meta.webp` |
| `model_logo_mistral.webp` | `mistral.webp` |
| `model_logo_doubao.webp` | `doubao.webp` |
| `model_logo_hunyuan.webp` | `hunyuan.webp` |
| `model_logo_yi.webp` | `yi.webp` |

Lobe Icons 使用 MIT License：

```text
MIT License

Copyright (c) 2023 LobeHub

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

OpenAI、Anthropic、Claude、阿里云百炼、Qwen、DeepSeek、Kimi、Xiaomi MiMo、MiniMax、StepFun、Z.ai、ChatGLM、Gemini、Gemma、Grok、Meta、Mistral、豆包、混元、Yi、硅基流动和 OpenRouter 的名称、图标及其他品牌标识归各自权利人所有。Eta 展示这些图标仅用于准确标识用户正在配置的模型服务，不表示这些厂商对 Eta 的赞助、认可或合作关系。OpenAI 图标的使用还应遵循其[品牌规范](https://openai.com/brand/)。

## 可选语言运行时

Eta 不把 uv 或 Node.js 打包进 APK。用户主动安装对应 profile 时，Eta 下载当前固定的最新正式版制品；Debian 使用 Node.js 官方 Linux glibc 发行包，Alpine 使用其稳定仓库中的 `nodejs-current`，uv 按所选发行版下载官方 glibc 或 musl 制品。

| 工具 | 来源 | 许可证 |
| --- | --- | --- |
| uv / uvx | [astral-sh/uv](https://github.com/astral-sh/uv) | Apache License 2.0 / MIT |
| Node.js / npm / npx | [nodejs/node](https://github.com/nodejs/node) | MIT 及发行包内第三方许可证 |

## 可选 APK 分析工具

Eta 不把下列工具打包进 APK。用户在 Linux 工具环境页面主动安装“APK 分析”时，Eta 从固定官方 Release 下载并校验制品；工具保存在用户当前选择的 Alpine 或 Debian 环境中，适用各自许可证：

| 工具 | 来源 | 许可证 |
| --- | --- | --- |
| JADX | [skylot/jadx](https://github.com/skylot/jadx) | Apache License 2.0 |
| Apktool | [iBotPeaches/Apktool](https://github.com/iBotPeaches/Apktool) | Apache License 2.0 |
| smali / baksmali | [google/smali](https://github.com/google/smali) | BSD 3-Clause License |

JADX 的发行包许可证会随所需 CLI 文件一并保留；Apktool、smali 与 baksmali 的许可证和第三方声明保留在各自 JAR 制品中。Eta 仅提供经过校验的安装、命令入口和能力边界，不对这些工具重新授权。

GitHub 的实际制品域名不可达或较慢时，安装器可能通过 `gh-proxy.com` 请求同一个公开 Release URL；Node.js 制品可能先通过 `cdn.npmmirror.com` 请求。下载入口会获知用户的网络地址及所请求的公开制品；Eta 不向其发送账号、Cookie、API Key 或其他 Eta 数据，并在落盘前继续校验内置的官方制品大小与 SHA-256。不希望使用下载入口的用户可以不安装对应可选档案。

## 应用透视原生引擎

应用透视工具 `app_inspect` 使用的只读原生引擎 `app/src/main/jniLibs/arm64-v8a/libeta_inspect.so` 移植自第三方 GPL-3.0 项目 [ZhengNan-dev/eta-flat](https://github.com/ZhengNan-dev/eta-flat)（`scripts/native/inspect/` 与 `scripts/build-inspect-native.ps1`，上游基准提交 `88a992cfa92ce53e3e0f9d948fd65bd774a5d592`）。Eta 对其进行了修改：重命名 Kotlin 包名、为高级动作统一 FLAG_SECURE 校验、增加输出预算截断并保持合法 JSON、恢复并适配高级模式功能。修改后的完整 C 源码保存在本仓库 `scripts/native/inspect/`，可通过 `scripts/build-inspect-native.ps1` 使用 Android NDK 30.0.16248370（`aarch64-linux-android34-clang`，`-O2 -fPIE -pie -std=gnu11 -D_GNU_SOURCE -Wall -Wextra -Wno-unused-parameter`，`llvm-strip --strip-all`）重新构建。该组件按 GNU GPL v3.0 分发，版权归原作者及修改者所有；Eta 整体亦采用 GPL-3.0，许可全文见仓库根目录 `LICENSE`。

- 构建产物：`libeta_inspect.so`（ELF64 AArch64 PIE，96,704 字节）
- SHA-256：`4920D7ADF42310D851A5DD9D4739B94EEC6386E02DFBC0CC68113B2637F7ECBA`
- 安全边界：透视模式、放行名单（默认禁止所有应用，仅放行名单内的应用可透视）与是否允许 `app_inspect` 的裁决全部在 Kotlin 执行器/运行时策略中完成，原生引擎不接收也不校验模式或放行名单；`allow_secure` 与 `redact_sensitive` 是用户显式确认后的高级配置，原生引擎在所有动作入口统一按 `allow_secure` 执行 FLAG_SECURE 校验（无法判定时 fail-closed），并始终对密码输入框做脱敏。拥有设备 Root 权限的用户可以直接执行该二进制并传入任意参数，因此本功能依赖设备的 Root 信任边界；不要在 MCP 或外部未受信入口暴露该工具。
