# eraTW-z

> **基于 EraTW Pocket 的非官方开源改版**  
> 修改者：**`justfollow55 (ziffun)`** · 修改日期：2026-12-20 · 桌面应用名：**`eraTW-z`** · 包名：`com.eratw.port.android.ink`

---

## 来源与修改声明

- **原作者**：[**Poboking**](https://github.com/Poboking)
- **上游壳层仓库**：[Poboking/eratw-pocket](https://github.com/Poboking/eratw-pocket)（官方发布页：<https://github.com/Poboking/eratw-pocket/releases> ，基线版本 `v0.2.490` / commit `7433258`，协议 **GPL-3.0**）
- **上游引擎仓库**：[Poboking/Kotera](https://github.com/Poboking/Kotera)（基线 commit `fb7523a`，协议 **MIT**；Emuera 归因见 [Kotera/NOTICE.md](Kotera/NOTICE.md)）
- **修改声明**：本仓库为 **`justfollow55 (ziffun)`** 自行修改的非官方改版，**不冒充原版 `Poboking/eratw-pocket` 官方项目版本**。如需获取原版最新版本，请前往上方官方发布页。
- **反馈与问题**：改版相关问题请提交至本仓库 [Issues](https://github.com/justfollow55/eraTW-z/issues)，请勿误扰上游原作者。
- **免费与数据声明**：本项目完全免费，禁止任何收费售卖或商用行为。本仓库仅包含开源代码、文档与自绘水墨地图资源，**不包含任何 EraTW 游戏本体数据（脚本 / 图片 / 音频 / 存档 / `*.erbc`）**。

---

## 界面切换方法

> **使用建议**：先在原版界面完成初始设定后再切入改版分区页面，且游戏内地图显示请选择 **「经典」**。

首次启动默认处于原版单画布界面（「分区显示文字」默认关闭），两种界面可随时互切，不影响进度与存档：

- **切入改版分区页面**
  - **快捷按钮**：点击画面**右上角工具栏**从左往右第 **2** 个按钮——**三分区线框图标**（位于方向锁图标与跳过图标之间，名称为「分区文字」），即可进入左右分栏改版界面。
  - **设置入口**：点击右上角齿轮图标进入设置 → **「操作与显示」** → 开启 **「分区显示文字」**（开关状态会自动保存）。
- **切回原版页面**
  - 在改版界面主面板顶栏右侧，直接点击 **`退出分区`** 按钮（英文界面为 `Classic`、日文界面为 `元画面`），立即切回原版单画布界面。
  - 也可在设置 → **「操作与显示」** 中关闭 **「分区显示文字」**。
- **改版页面内常用切换**
  - 主面板顶栏页签可在 **`状态`**（人物状态与立绘）、**`地图`**（水墨交互地图）、**`画面`**（临时内嵌原版实时画布，便于操作原版特殊界面或弹窗）之间切换。
  - 地图视图中可通过左上角悬浮的 **`地图切换`** 切换同区域子图，通过顶栏 **`绘卷` / `原版字符`** 切换水墨图与原版字符地图，或点击 **`切换原画地图`** 转到原版画布。

---

## 主要修改内容

以下汇总从最初版本到目前的全部核心修改：

1. **左右分区布局与信息分流**
   - 左栏集中呈现「状态 / 地图 / 画面」与独立角色状态子页签（`概览` / `能力·素质` / `外观·原表`），右栏呈现「剧情 · 对话」与「行动 · 选项」；采用黑曜水墨配色与纯文本、矢量图标风格。
   - 左下角停靠「系统通知」，调整为高对比暖金与米白配色，并对偏暗游戏文本按 `minLuma` 自适应提亮。
   - 将属性增减提示、天气/气温/餐点提示与 ASCII 框线从剧情流中分流，分别归入状态栏「变动」角标与环境信息区。
   - 隐藏顶部单独占行的工具栏以释放全屏显示高度，统一各分区紧凑字号与行间距。
2. **剧情阅读与现代选项交互**
   - 支持「打字 / 淡入 / 即时」刷新模式、独立「剧情日志」（支持「仅对白」筛选）、自动定位最新回合与轻触继续/立即显示全文。
   - 剧情框默认放大；切到地图页时自动缩小让路，移动完成后自动切回「状态」并恢复大屏。
   - 新增独立右侧快捷菜单与选项分类（`全部 / 常用 / 互动 / 行动 / 系统`），支持置顶到常用、隐藏选项与快捷宏；状态与能力检视拆至独立状态窗口。
3. **直读 VM 结构化桥接与保留态增量刷新**
   - 新增 `VmStructuredBridge`，直接从虚拟机内存读取角色属性、在场人物、房间占用与立绘 sprite ID，减少对控制台文本解析的依赖，修复多人同场时姓名重复、离场残留、概况错乱及切换对象属性更新延迟问题。
   - 接入保留态增量刷新层（`RouteARetainedEngine`）提升点击响应连贯性，并修复界面运行线程 `ArrayIndexOutOfBoundsException` 等异常。
4. **立绘与纸娃娃头像探针修复**
   - 在 `render-canvas` 新增 `ConsoleSpriteProbe` 精灵探测桥接并配合 `TextZoneSpriteCanvas`，支持纸娃娃复合立绘捕获与点击放大，修复长时间游玩后头像丢失及多人切换时立绘不刷新或串图的问题。
5. **34 张东方水墨交互地图系统**
   - 新增 34 张统一东方水墨淡彩风格地图（`app/src/main/assets/maps/`，`1280×720 JPEG`），覆盖幻想乡全景、主要外部区域与核心室内剖面。
   - 支持双指缩放拖拽、点击据点移动与房间锚点人物分布叠加；「地图切换」悬浮于左上角暗角用于切换同区域子图，顶栏精简防截断。
   - 补全博丽神社、红魔馆、永远亭、人偶之馆、白玉楼、地灵殿、绵月亭等多组内外景切页消歧，并保留「绘卷 / 原版字符」与「切换原画地图」入口。
6. **Kotera 引擎性能优化与 Android 兼容修复**
   - 合入 `T1–T26` 共 26 项纯 JVM 优化与 `VmProfiler`（覆盖指令调度、页缓存、变量存储、表查询、存档编解码、HTML/文本宽度、WebP 解码、编译器与异步层）。实测读档耗时由 `~26.4 s` 降至 `~1.6–2.2 s`，醒来「少女移动中」由 `~47.4 s` 降至 `~8.4–15.2 s`。
   - 同步修复 Android 兼容项：`CodeSource.kt` 的 JDK 13 `IntBuffer` 调用改为 `ThreadLocal` `duplicate()`（兼容 Android 5.0–13），`VmProfiler.kt` 的桌面 `ThreadMXBean` 改为反射按需解析（适配 ART），并保持 `DEFAULT_PAGE_WORDS = 2048`。
7. **独立共存安装与隐私隔离**
   - 采用独立包名 `com.eratw.port.android.ink`、桌面应用名 **`eraTW-z`** 与独立签名，可与原版 `eraTW` 并存安装、存档互不干扰。
   - 完整包沿用同款 DEFLATE 压缩 `erbc.v1` 控制体积，并关闭上游远程崩溃上报与自动更新通道。

详细文档：
- 与原版 APK 及上游仓库完整差异：[docs/DIFF_VS_UPSTREAM.md](docs/DIFF_VS_UPSTREAM.md)
- AI 协作分工与引擎优化明细：[docs/AI_COLLAB_CREDITS.md](docs/AI_COLLAB_CREDITS.md)

---

## 为什么不是原版 Mod

原版 Mod 沙盒（`himera-api`）面向脚本、事件、CSV、Hook 与受限文本模板，`ScreenManifestCodec` 会拒绝非模板自定义渲染体，且 Mod 边界不允许依赖或替换 `:core-vm` 底层虚拟机。因此上述 Compose 左右分区界面、交互式水墨地图与 `Kotera` `T1–T26` 引擎改动无法以 Mod 形式注入原版，只能作为独立共存包 **`eraTW-z`** 发布。详见 [docs/DIFF_VS_UPSTREAM.md](docs/DIFF_VS_UPSTREAM.md)。

---

## AI 协作分工

本项目由 **`justfollow55 (ziffun)`** 发起与统筹：
- **Codex**：负责 `Kotera` 纯 JVM 引擎层 **`T1–T26`** 性能优化、剖析器与差分测试门禁；
- **Antigravity**：负责 Android 黑曜水墨分区 UI、34 张交互地图、跨平台兼容修复、实机验收与共存包构建。

完整明细见 [docs/AI_COLLAB_CREDITS.md](docs/AI_COLLAB_CREDITS.md)。

---

## 系统要求与本地构建

- **系统要求**：Android 5.0（API 21）及以上，支持 `arm64-v8a` / `armeabi-v7a`；首次解包完整版数据建议预留约 **3.5–4 GB** 可用空间。
- **本地构建（贡献者）**：本仓库已将 `Kotera/` 引擎源码直接并入仓内（无需子模块），需要 JDK 17 与 Android SDK：

```bash
git clone https://github.com/justfollow55/eraTW-z.git
cd eraTW-z
./gradlew :app:assembleDebug -PeratwSkipAssets=1
```

- **网盘分流（百度网盘）**：`aHR0cHM6Ly9wYW4uYmFpZHUuY29tL3MvMXFrLWIxQU0wQUFzdGRMcnhSRldIOFE/cHdkPXJjcjI=`（Base64 解码，下载后改后缀为 `.apk`）

---

## 致谢

- **Poboking**（<https://github.com/Poboking>）及 **eratw-pocket / Kotera** 全体贡献者——本项目建立在其开源 Android 壳层与 Kotera 引擎基础之上。
- **MinorShift** 与 **妊）|дﾟ)の中の人**——Emuera 的作者，游戏行为兼容性以其表现为参考。
- **まだ名前は無い人**，以及所有为 eraTW 撰写口上、事件、数据与文档的创作者。
- era 社区的各位脚本作者、内容作者和工具维护者。

上述致谢不改变任何第三方材料的著作权与许可条件。

---

## 开源许可与版权声明

- 壳层部分遵循 **[GPL-3.0](LICENSE)**。
- 引擎 `Kotera/` 部分遵循 **[MIT](Kotera/LICENSE)**（两者兼容，组合合法）；Emuera 与内置字体归因见 **[Kotera/NOTICE.md](Kotera/NOTICE.md)**。
- EraTW 游戏本体的版权归其原作者及社区创作者所有，本仓库不包含、不代替游戏本体数据。
