# `eraTW-z` 与原版 APK 及上游 GitHub 仓库完整差异清单

> 统计基准日期：2026-12-20  
> 上游主仓库：[Poboking/eratw-pocket](https://github.com/Poboking/eratw-pocket) @ `7433258`（GPL-3.0）  
> 上游引擎子模块：[Poboking/Kotera](https://github.com/Poboking/Kotera) @ `fb7523a`（MIT）  
> 原版参考 APK：`EraTW-0.2.490`

---

## 一、与原版 APK（`EraTW-0.2.490`）逐项对比

| 对比项 | 原版 APK (`EraTW-0.2.490`) | 改版 APK (`eraTW-z v3.0`) | 变化说明 |
|---|---|---|---|
| **桌面显示名** | `eraTW` | **`eraTW-z`** | 独立标识，方便与原版区分 |
| **包名 (`applicationId`)** | `com.eratw.port.android` | **`com.eratw.port.android.ink`** | 可与原版**并存安装**，存档/设置完全独立 |
| **版本号 (`versionCode` / `versionName`)** | `34` / `0.2.490` | **`37` / `0.2.490-z-v3.0`** | 可直接覆盖升级旧版 `eraTW-z` / 绘卷版并保留存档 |
| **签名证书** | 上游官方签名 | `CN=EraTW Ink Edition`（RSA 2048，v1+v2） | 独立签发密钥，不冒充官方签名 |
| **完整包体积** | `952,599,537` B（`908.47 MB`） | **`1,005,730,117` B（`959.14 MB`）**（同款 DEFLATE 压缩 `erbc.v1`：`402,882,873 B → 79,920,207 B`） | 比原版仅多 `50.67 MB`（含 34 张地图、新 UI/Compose 及优化代码） |
| **壳层包体积** | — | **`37,190,366` B（`35.47 MB`）**（`0.2.490-z-v3.0-shell`） | 不含原游戏本体数据，仅含壳层、引擎与 34 张自绘地图 |
| **ZIP 条目总数（完整包）** | `11,775` | **`11,810`**（`+35`） | 新增 34 张地图 + 1 项构建条目 |
| **随包水墨地图 (`assets/maps/`)** | `0` 张 | **`34` 张**（`1280×720 JPEG q88`，共 `8.36 MB`） | 覆盖幻想乡全景、外景区域与主要室内剖面 |
| **核心游戏数据** | `resources=4,482` / `CSV=236` / `sound=166` / `erbc.v1`（DEFLATE） | **同源完全一致** + 同款 DEFLATE 压缩 | 零删改原游戏剧情、立绘、音效 |
| **适配架构与系统** | `arm64-v8a` / `armeabi-v7a`，Android 5.0–16（`targetSdk 36`） | **一致** | 全量保留老机型与新系统兼容 |
| **UI 布局与交互** | 原生单画布控制台界面 | **黑曜水墨极简左右分区 UI** + 独立右侧快捷菜单 + 交互地图点选 | 剧情默认放大、打开地图自动让路、移动完自动回状态、系统通知高对比暖金提亮 |
| **引擎执行性能** | 基线（读档 `~26.4 s`，醒来「少女移动中」`~47.4 s`） | **合入 `T1–T26` + Android 兼容修复**（读档 `~1.6–2.2 s`，醒来 `~8.4–15.2 s`） | 读档提速 12–17×，显著降低 GC 分配压力 |
| **远程上报 / 自动更新** | 开启上游端点 | **关闭**（离线独立版，不向原版服务器上报） | 避免将改版报告误送到原作者后端 |

---

## 二、与原版 GitHub 仓库（文件级完整差异）

### A. 壳层部分（基线 `Poboking/eratw-pocket` @ `7433258`）

#### 1. 修改的现有文件（10 个源码文件 + `README.md`）
| 文件 | 改动概要 |
|---|---|
| `README.md` | 顶部新增 **`eraTW-z` 非官方改版声明**、移植来源与官方发布地址、AI 协作分工与单仓库构建说明（保留原 GPL-3.0 / MIT 致谢与版权声明） |
| `app/src/main/kotlin/com/eratw/port/android/CodeCacheReleasePolicy.kt` | 调整代码缓存释放策略，配合页缓存优化 |
| `app/src/main/kotlin/com/eratw/port/android/GameHost.kt` | 接入结构化 VM 状态桥接、回合耗时日志 `turn.next`、分区渲染信号 |
| `app/src/main/kotlin/com/eratw/port/android/MainActivity.kt` | 挂载分区文本 Compose 界面、全屏适配、状态联动 |
| `app/src/main/kotlin/com/eratw/port/android/SettingsActivity.kt` | 增加分区模式 / 界面相关设置项入口 |
| `app/src/main/kotlin/com/eratw/port/android/SettingsStrings.kt` | 补齐新增设置项文案 |
| `app/src/main/kotlin/com/eratw/port/android/ShellUi.kt` | 顶部精简、全屏布局与极简风格对齐 |
| `app/src/main/kotlin/com/eratw/port/android/UiPrefs.kt` | 持久化分区模式、快捷菜单与地图显示偏好 |
| `app/src/main/kotlin/com/eratw/port/android/portrait/PortraitHud.kt` | 优化头像/立绘与状态窗口衔接 |
| `app/src/main/kotlin/com/eratw/port/android/portrait/PortraitShell.kt` | 优化立绘壳层稳定性与刷新时机 |
| `render-canvas/src/main/kotlin/com/eratw/port/render/canvas/CanvasConsoleView.kt` | 配合 `ConsoleSpriteProbe` 暴露当前精灵/立绘探测接口，修复纸娃娃头像丢失问题 |

#### 2. 新增的核心代码（14 个文件）
- `app/src/main/kotlin/com/eratw/port/android/textzone/`（13 个文件）：
  - `CharacterStatusParser.kt`（角色属性与天气/温度/餐点状态解析）
  - `IllustratedGameMap.kt`（34 张水墨地图定义、内外景消歧、房间名反查与交互视口）
  - `IndependentRightMenu.kt`（独立右侧行动/快捷菜单）
  - `RouteARetainedEngine.kt`（保留态低闪烁增量刷新层）
  - `TextZoneClassifier.kt`（剧情 / 状态 / 地图 / 系统通知 / ASCII 框线精准分流）
  - `TextZoneCopy.kt`（分区界面多处文案定义）
  - `TextZoneModels.kt`（分区快照与行模型）
  - `TextZoneOptionRouter.kt`（选项分类与标签归一化）
  - `TextZonePanel.kt`（黑曜水墨极简分区主界面：悬浮「地图切换」、高对比暖金「系统通知」、自动缩放剧情框）
  - `TextZoneSpriteCanvas.kt`（立绘/头像合成绘制组件）
  - `TextZoneStatusWindow.kt`（独立状态窗：概览 / 能力素质 / 外观原表）
  - `TextZoneTheme.kt`（极简色彩 Token、`minLuma` 可读度自适应提亮、矢量图标）
  - `VmStructuredBridge.kt`（直读 VM 内存角色属性、房间列表、立绘 sprite ID）
- `render-canvas/src/main/kotlin/com/eratw/port/render/canvas/ConsoleSpriteProbe.kt`（画布精灵探测桥接）

#### 3. 新增的地图资源（34 张，`app/src/main/assets/maps/`）
`map_bamboo_forest.jpg`, `map_gensokyo_world.jpg`, `map_hakurei_shrine.jpg`, `map_hakurei_surroundings.jpg`, `map_human_village.jpg`, `map_lunar_capital.jpg`, `map_magic_forest.jpg`, `map_makai.jpg`, `map_myouren_temple.jpg`, `map_netherworld.jpg`, `map_scarlet_mansion.jpg`, `map_sub_animal_realm.jpg`, `map_sub_chireiden_interior.jpg`, `map_sub_doll_house.jpg`, `map_sub_dream_ruins.jpg`, `map_sub_eientei_interior.jpg`, `map_sub_grand_villa.jpg`, `map_sub_hakugyokurou_interior.jpg`, `map_sub_heaven_hinanawi.jpg`, `map_sub_junko_doremy.jpg`, `map_sub_kasen_manor.jpg`, `map_sub_marisa_shop.jpg`, `map_sub_mausoleum_interior.jpg`, `map_sub_ministry_higan.jpg`, `map_sub_mugenkan_interior.jpg`, `map_sub_rainbow_dragon_cave.jpg`, `map_sub_sanctuary_mt_foot.jpg`, `map_sub_scarlet_interior.jpg`, `map_sub_three_fairies.jpg`, `map_sub_watatsuki_interior.jpg`, `map_sub_yakumo_manor.jpg`, `map_underworld.jpg`, `map_youkai_mountain_foot.jpg`, `map_youkai_mountain_summit.jpg`（总计 `8.36 MB`）。

#### 4. 新增的单元测试与文档
- 单测（`app/src/test/kotlin/com/eratw/port/android/textzone/`，6 个）：
  `IllustratedGameMapTest.kt`, `IndependentRightMenuLogicTest.kt`, `RouteARetainedEngineTest.kt`, `TextZoneClassifierTest.kt`, `TextZoneOptionRouterTest.kt`, `VmStructuredBridgeTest.kt`
- 公开文档（`docs/`，2 个）：
  `AI_COLLAB_CREDITS.md`, `DIFF_VS_UPSTREAM.md`

### B. 引擎部分 `Kotera/`（已并入本仓库，基线 `Poboking/Kotera` @ `fb7523a`）

全量合入 Codex **`T1–T26`** 纯 JVM 优化及 **Android 兼容修复**（逐条分工与详情见 [AI_COLLAB_CREDITS.md](AI_COLLAB_CREDITS.md)）：

- **修改的现有文件（48 个）**：
  - `core-async`（10 个）：`EngineScope.kt`, `JobSystem.kt`, `MpscRing.kt`, `TimerQueue.kt`, `VmMailbox.kt`, `resource/AssetHandle.kt`, `resource/AssetKey.kt`, `resource/AssetTable.kt`, `TimerQueueTest.kt`, `AssetTableTest.kt`
  - `core-platform`（2 个）：`JvmTextCodecPort.kt`, `JvmTextCodecPortTest.kt`
  - `core-vm`（34 个）：`CodeSource.kt`（含 API 21–33 `ThreadLocal` 修复）, `ErbcReader.kt`, `Program.kt`, `Vm.kt`, `ErbProgramCompiler.kt`, `PatchCompiler.kt`, `SaveFormat.kt`, `Eval.kt`, `FormStringTerm.kt`, `Builtins.kt`, `GraphicsMethods.kt`, `HtmlMethods.kt`, `HtmlStrict.kt`, `MapDataTableMethods.kt`, `PureMethods.kt`, `CellWidth.kt`, `GraphicsBuffer.kt`, `LineBufferConsoleSink.kt`, `WebpDecoder.kt`, `BootMetadata.kt`, `ErbcStream.kt`, `HookPipeline.kt`, `FuncMeta.kt`, `NestedHookArgs.kt`, `ProcessRuntime.kt`, `FileSystemOps.kt`, `SaveCodec.kt`, `SaveTextFormat.kt`, `StatementExecutor.kt`, `ArgBuilders.kt`, `LineParser.kt`, `UserVariables.kt`, `VariableStore.kt`, `ProgramOverlayTest.kt`
  - `himera-api`（1 个）：`ModDeclarations.kt`
  - `render-api`（1 个）：`ScreenManifestCodec.kt`
- **新增文件（29 个）**：
  - 主源码（1 个）：`core-vm/src/main/kotlin/com/eratw/port/core/code/VmProfiler.kt`（含 Android ART 反射解析修复）
  - 测试与基准（28 个）：`AsyncBurstTest.kt`, `CodecWindowBench.kt`, `ApiWindowTest.kt`, `EngineMicroBenchTest.kt`, `PhaseBench.kt`, `DifferentialTest.kt`, `DispatchTest.kt`, `FusionTest.kt`, `PageTraceTest.kt`, `ProgramIndexParityTest.kt`, `ReadWindowTest.kt`, `StackIndexTest.kt`, `VmProfilerTest.kt`, `CompilerParityTest.kt`, `SaveBufferTest.kt`, `EncodedWidthsTest.kt`, `HtmlScanTest.kt`, `PureBoundaryTest.kt`, `SelectWriteTest.kt`, `TableQueryTest.kt`, `ConsoleSnapshotTest.kt`, `PixelEquivalenceTest.kt`, `WebpBitsTest.kt`, `BootDecodeTest.kt`, `NestedHookRefSafetyTest.kt`, `TextPlanTest.kt`, `DynamicScopeTest.kt`, `StoreFrameTest.kt`

---

## 三、为什么不能以原版 Mod 形式加载？

`eraTW-z` 的核心改动**无法**做成 `.erbm` / `himera-api` Mod 插件直接装进原版 `eraTW` APK，原因有三点：

1. **Mod 接口禁止接管自定义 UI 渲染与主界面**：  
   原版 Mod 系统面向脚本、事件、CSV、Hook 与受限文本模板，`ScreenManifestCodec` 会明确拒绝非模板的自定义渲染体；它无法注入全新的 Jetpack Compose 左右分区界面、交互式水墨地图视口或独立右侧快捷菜单，也不能修改 `MainActivity` / `CanvasConsoleView`。
2. **Mod 沙盒边界无法修改底层虚拟机（`:core-vm`）**：  
   按照 `Kotera` 的 Mod 架构边界（`himera-api` §18.2），Mod 只能依赖 `:himera-api`，不能依赖或替换 `:core-vm`、`core-async`、`core-platform`。因此 Codex 完成的 `T1–T26` 引擎性能重构与 Android 兼容性修复无法通过 Mod 生效。
3. **独立的安卓共存方案更安全**：  
   使用独立包名 `com.eratw.port.android.ink` 与桌面名称 **`eraTW-z`** 打包，既能完整生效全部 UI 与引擎优化，又**不会破坏原版安装与存档**，两者可以并存使用。
