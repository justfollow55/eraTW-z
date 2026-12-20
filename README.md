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

## 主要修改内容

- **黑曜水墨左右分区界面**：左栏呈现「状态 / 地图 / 立绘画面」，右栏呈现「剧情 · 对话 / 行动 · 选项」，配备独立右侧快捷菜单；界面采用纯文本与矢量图标风格；左下角「系统通知」调整为高对比暖金与米白配色；剧情框默认放大，切到地图页时自动缩小让路、移动完成后自动切回「状态」并恢复大屏。
- **34 张东方水墨交互地图**：新增幻想乡全景、主要外部区域与室内剖面图（`app/src/main/assets/maps/`，`1280×720 JPEG`），支持双指缩放拖拽、点击房间移动、人员分布叠加及切换回原版字符地图；「地图切换」悬浮于左上角暗角，顶栏精简防截断，并补全多组内外景切页消歧。
- **Kotera 引擎性能优化与 Android 兼容修复**：合入 `T1–T26` 纯 JVM 优化，显著降低读档与跨日结算耗时及年轻代 GC 分配压力；保留 `DEFAULT_PAGE_WORDS = 2048`，并将 `CodeSource.kt` 的 JDK 13 `IntBuffer` 调用改为 `ThreadLocal` `duplicate()`（兼容 Android 5.0–13）、`VmProfiler.kt` 的桌面 `ThreadMXBean` 改为反射按需解析（适配 ART）；优化多人在场切换时的立绘/头像同步。
- **独立共存安装与隐私调整**：采用独立包名 `com.eratw.port.android.ink` 与桌面名 **`eraTW-z`**，可与原版 `eraTW` 并存安装、存档互不干扰；已关闭上游远程崩溃上报与自动更新通道。

详细文档：
- 与原版 APK 及上游仓库完整差异：[docs/DIFF_VS_UPSTREAM.md](docs/DIFF_VS_UPSTREAM.md)
- AI 协作分工与引擎优化明细：[docs/AI_COLLAB_CREDITS.md](docs/AI_COLLAB_CREDITS.md)

---

## 界面切换方法

首次启动默认处于原版单画布界面（「分区显示文字」默认关闭）。改版分区界面与原版界面之间可随时互切，不影响当前进度与存档：

- **切入改版分区页面**
  - **横屏**：点击画面**右上角工具栏**从左往右第 **2** 个按钮——**三分区线框图标**（位于方向锁图标与跳过图标之间，名称为「分区文字」），即可进入左右分栏改版界面。
  - **竖屏**：点击顶部操作栏右侧的 **`区`** 按钮（位于 `键`、`盘`、`设` 左侧），即可进入上下分区改版界面。
  - **设置入口**：点击齿轮图标进入设置 → **「操作与显示」** → 开启 **「分区显示文字」**（横竖屏通用，开关状态会自动保存）。
- **切回原版页面**
  - 在改版界面主面板顶栏右侧，直接点击 **`退出分区`** 按钮（英文界面为 `Classic`、日文界面为 `元画面`），立即切回原版单画布界面。
  - 也可在竖屏顶部操作栏再次点击 **`区`**，或在设置 → **「操作与显示」** 中关闭 **「分区显示文字」**。
- **改版页面内常用切换**
  - 主面板顶栏页签可在 **`状态`**（人物状态与立绘）、**`地图`**（水墨交互地图）、**`画面`**（临时内嵌原版实时画布，便于操作原版特殊界面或弹窗）之间切换。
  - 地图视图中可通过左上角悬浮的 **`地图切换`** 切换同区域子图，通过顶栏 **`绘卷` / `原版字符`** 切换水墨图与原版字符地图，或点击 **`切换原画地图`** 转到原版画布。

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
