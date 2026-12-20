# AI 协作分工与技术改造明细（Codex & Antigravity）

> 本项目由 **`justfollow55 (ziffun)`** 发起与统筹，采用 **Codex** 与 **Antigravity** 双协作分工完成：  
> **Codex** 在完全隔离的纯 JVM 引擎环境中负责底层虚拟机性能优化（`T1–T26`）；**Antigravity** 负责 Android 壳层界面重构、34 张水墨交互地图、跨平台兼容性修复与实机验收。

---

## 一、分工总览

| 协作者 | 负责范围 | 代表性成果 |
|---|---|---|
| **Codex** | `Kotera` 纯 JVM 引擎层（`core-vm`、`core-async`、`core-platform`、`himera-api`、`render-api`） | 完成 **`T1–T26` 共 26 项原子优化**：VM 指令调度、页缓存、变量存储、表查询、HTML/XML 扫描、存档编解码、WebP 解码、编译器、异步邮箱、跨模块钩子复用、`VmProfiler` 与差分测试门禁 |
| **Antigravity** | Android 壳层 UI、`render-canvas`、34 张水墨地图、跨平台集成验收与共存包打包 | 黑曜水墨极简左右分区 Compose 界面（`textzone/` 13 文件）、直读 VM 内存结构化桥接、34 张交互式水墨地图与全区内外景消歧、独立右侧快捷菜单、纸娃娃立绘修复、拦截并修复 2 处 Android 兼容隐患、ART AOT 基准验证与共存包构建 |

---

## 二、Codex 贡献明细（`Kotera` 纯 JVM 引擎层 `T1–T26`）

### 1. 虚拟机调度、分支融合与性能归因
- **`T1`**：`UserVariables.kt` 动态作用域数组复用增加逃逸守卫，防止引用逃逸串数据。
- **`T3`**：`Eval.kt` / `StatementExecutor.kt` 复用算术回调，消除赋值中间 `List`。
- **`T7`**：`Builtins.kt` / `PureMethods.kt` 避免装箱整数回调与临时参数集合。
- **`T19`**：`Vm.kt` 在不改写字节码前提下实现同页比较与条件跳转融合。
- **`T20`**：新增 `VmProfiler.kt` 并接入 `Vm.kt` / `Builtins.kt` / `CodeSource.kt` / `HookPipeline.kt`——关闭时零开销，开启时可按函数、指令、内建函数、页未命中与钩子嵌套精准归因。
- **`T26`**：实测递归派发场景后，基于实测数据将 `T19` 分支融合调整为默认关闭、按需 `fusionEnabled` 开启，避免递归场景回退。

### 2. 字节码页缓存与加载器
- **`T2`**：`CodeSource.kt` 实现 4 路组相联 Clock 页缓存与小端批量解码。
- **`T8`**：`ErbcStream.kt` / `BootMetadata.kt` 按需 sizing 缓存并直读映射字。
- **`T16`**：`Program.kt` / `ErbcReader.kt` 将行表与调用表直接解码为原始数组下标。
- **`T21`**：`CodeSource.kt` / `LineBufferConsoleSink.kt` / `TimerQueue.kt` 实现版本化无锁尾部读取、原子定时计数与共享缓冲游标解耦。

### 3. 变量存储与 DataTable / MAP 查询
- **`T4`**：`VariableStore.kt` 缓存帧声明、批量复用下标并隔离调试探针。
- **`T11`**：`VariableStore.kt` / `FuncMeta.kt` 栈上索引数组复用、按维度拆分关键词查找。
- **`T12`**：`MapDataTableMethods.kt` 缓存查询计划、流式匹配与 XML 转义。
- **`T24`**：`MapDataTableMethods.kt` 为选择缓冲增加有界自适应容量（`16..2048`），防反复扩容或常驻大数组。
- **`T25`**：`VariableStore.kt` 新增 `writeIntWindow`——一次性校验全局一维列元数据后连续直写，若宿主中途挂入 `writeProbe` 则原地无缝回退标量路径。

### 4. 存档、文本解析、图像、编译器
- **`T5`**：`CellWidth.kt` / `FormStringTerm.kt` 精确编码单元宽度缓存与直接切片。
- **`T6`**：`LineBufferConsoleSink.kt` 版本感知快照，锁外格式化控制台尾部文本。
- **`T9`**：`PngPayloadStore` / `GraphicsBuffer.kt` Gzip 流式写入与驻留行直合。
- **`T13`**：`HtmlMethods.kt` / `HtmlStrict.kt` 零正则按索引扫描标签、实体与严格属性。
- **`T14`**：`SaveFormat.kt` / `SaveTextFormat.kt` / `FileSystemOps.kt` 角色槽位预规划与惰性消费存档行。
- **`T15`**：`WebpDecoder.kt` / `GraphicsMethods.kt` 复用 VP8L 码表与像素缓冲并打包绘图参数。
- **`T17`**：`ErbProgramCompiler.kt` / `PatchCompiler.kt` / `LineParser.kt` 共享物理行、表达式列表按需复制。

### 5. 异步层、跨模块优化与回归门禁
- **`T10`**：`core-async` 全线加固（`MpscRing`、`VmMailbox`、`JobSystem`、`EngineScope`、`TimerQueue`、`AssetTable`）与 `NestedHookArgs` / `ProcessRuntime`。
- **`T18`**：`EngineMicroBenchTest.kt` 建立 VM、存档、图像、编译器的分配字节预算门禁。
- **`T22`**：跨模块优化——`JvmTextCodecPort` 零拷贝窗口、`HookPipeline` 复用不可变绑定对、`ModManifest.uniqueNames`、`ScreenManifestCodec` 预估容量与手写换行切分。
- **`T23`**：`DifferentialTest.kt` / `AssetTableTest.kt` 覆盖递归、别名逃逸、格式一致性与取消风暴差分测试。

---

## 三、Antigravity 贡献明细（Android 壳层、34 图与跨平台验收）

### 1. 黑曜水墨极简左右分区界面（`app/.../textzone/`，13 个文件）
- **左右分区布局**：左栏集中呈现「状态 / 地图 / 立绘画面」，右栏集中呈现「剧情 · 对话 / 行动 · 选项」；左下角停靠「系统通知」并提亮为高对比暖金与米白（`minLuma` 自适应提亮暗色游戏文本）。
- **独立右侧快捷菜单**（`IndependentRightMenu.kt`）：支持选项分类、过滤、置顶与快捷宏。
- **结构化状态桥接**（`VmStructuredBridge.kt`）：直接从 VM 内存读取角色属性、房间占用列表与立绘 sprite ID，减少对控制台文本解析的依赖。
- **保留态低闪烁渲染**（`RouteARetainedEngine.kt`）：优化指令点击反馈与页面刷新连贯性。
- **交互细节调整**：剧情框默认放大，切到地图页时自动缩小让路、移动完毕自动切回「状态」并恢复大屏；地图顶栏精简防截断；界面采用纯文本与矢量图标风格；独立天气/温度/餐点提示归入状态栏。

### 2. 34 张东方水墨交互地图（`app/src/main/assets/maps/` + `IllustratedGameMap.kt`）
- 接入 **34 张** 统一风格水墨淡彩剖面图（`1280×720 JPEG q88`，共 `8.36 MB`），涵盖幻想乡全景、全部主要外部区域与核心室内场景。
- 「地图切换」改为左上角悬浮暗角胶囊按钮，隐藏底部「人物分布」条，精简为单行「区域直达」，最大化地图展示面积；支持双指缩放拖拽与随时切换回原版字符地图。
- 修复 `博丽神社`、`红魔馆`、`永远亭`、`人偶之馆`、`白玉楼`、`地灵殿`、`绵月亭` 等多组内外景切页消歧问题。

### 3. 画布立绘探针与纸娃娃稳定性
- 在 `render-canvas` 中新增 `ConsoleSpriteProbe.kt` 并接入 `CanvasConsoleView.kt`、`PortraitHud.kt`、`PortraitShell.kt`，解决多人切换时头像/立绘丢失与串图问题。

### 4. Android 跨平台验收与关键缺陷修复
Codex 工作在纯桌面 JVM 环境，我们在 Android 集成验收时拦截并修复了 **3 项跨平台关键问题**（并完成全部单元测试与实机验证）：
1. **`CodeSource.kt`（`T21`）**：将 JDK 13 才有的 `IntBuffer.get(int, int[], int, int)` 替换为 `cacheLock` + `ThreadLocal<IntBuffer>` 独立 `duplicate()` 缓冲，保留无锁并发 `fillPage` 且兼容 Android 5.0–13（避免 `NoSuchMethodError`）。
2. **`VmProfiler.kt`（`T20`）**：移除 Android ART 不存在的 `com.sun.management.ThreadMXBean` 与 `java.lang.management.ManagementFactory` 编译期导入，改为反射按需解析（桌面 JVM 正常统计字节分配，Android 端安全降级零崩溃）。
3. **保留 `CodeSource.DEFAULT_PAGE_WORDS = 2048`**：确保单页字节数（`8 KiB`）低于 ART `12 KiB` 大对象空间阈值，避免触发重型回收。
4. **测试对齐**：保留原 `ProgramOverlayTest.kt` 并将 `T16` 新单测独立保存为 `ProgramIndexParityTest.kt`；修正 `AssetTableTest.kt` 过期签名。

---

## 四、Android ART AOT 实测性能对照

测试环境：Android ART AOT `speed` 编译，读取存档 0，全程零 `FATAL EXCEPTION` / `NoSuchMethodError` / `NoClassDefFoundError` / `CodeEE` / `ANR`：

| 指标 | 优化前基线 | `eraTW-z v3.0` | 说明 |
|---|---|---|---|
| **读档 0（`turn.next`）** | `26,429 ms` | **`1,561–2,164 ms`** | 提速约 **12–17×** |
| **醒来「少女移动中」阶段一** | `47,396 ms` | **`8,435 ms`**（低负载） / **`11,961–15,184 ms`**（高负载） | 分配速率由 `~29 MB/s` 压低至 **`~17.2–19 MB/s`**，多数周期 `0 LOS` |
| **常规指令 / 切页** | 常规指令响应 | **`~81–173 ms`** | 响应更连贯 |
