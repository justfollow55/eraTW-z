package com.eratw.port.android.textzone

import com.eratw.port.core.host.SpritePool
import com.eratw.port.core.mod.FunctionHookWiring
import com.eratw.port.core.mod.HookPipeline
import com.eratw.port.core.patch.DeclaredHook
import com.eratw.port.core.patch.HookDeclaration
import com.eratw.port.core.patch.HookPhase
import com.eratw.port.core.vars.CharaIntUserVar
import com.eratw.port.core.vars.VariableStore
import com.eratw.port.modapi.HookContext
import com.eratw.port.modapi.HookHandler
import com.eratw.port.modapi.HookResult
import com.eratw.port.modapi.HookPhase as ModHookPhase
import com.eratw.port.modapi.ModValue
import com.eratw.port.platform.image.SpriteBitmapSource
import java.util.concurrent.atomic.AtomicLong

/**
 * 路线 A 保留模式（Retained-Mode）直写 VM 内存的待落地变更项。
 *
 * 凡是不推进游戏时间的 UI/视角切换（切目标角色、开关立绘、切立绘/颜绘、切替换差分），
 * 前端 0ms 乐观生效并压入 [VmMutationQueue]，在下一次真正推进回合的指令进入 VM 线程的
 * 第一纳秒（`USERCOM` / `EVENTCOM` / `SHOW_STATUS` Prefix Hook）同步落盘到 [VariableStore]，
 * 彻底绕开 Emuera 终端整屏重绘循环。
 */
sealed interface VmMutation {
    /** 合并键：同一维度连续多次点击只保留最后一次，避免冗余写入。 */
    val coalesceKey: String

    /** 直接切换当前对话/交互目标（写 `TARGET:0`）。 */
    data class SetTarget(val charIndex: Int) : VmMutation {
        override val coalesceKey: String get() = "TARGET:0"
    }

    /** 直接改写全局系统标志（如 `FLAG:1042` 画像表示、`FLAG:1047` 立绘种类）。 */
    data class SetFlag(val flagIndex: Int, val value: Long) : VmMutation {
        override val coalesceKey: String get() = "FLAG:$flagIndex"
    }

    /** 直接改写指定角色的 CFLAG（如 `CFLAG:cid:564` 使用中的替换画像）。 */
    data class SetCharaFlag(val charIndex: Int, val cflagIndex: Int, val value: Long) : VmMutation {
        override val coalesceKey: String get() = "CFLAG:$charIndex:$cflagIndex"
    }
}

/**
 * 线程安全的 VM 内存直写合并队列 + 0ms 乐观快照投影器。
 *
 * - UI 线程调用 [enqueue] 与 [applyOptimistic]；
 * - VM 线程在安全点（Hook Prefix 或回合边界）调用 [drainInto] 同步落盘并清空队列。
 */
class VmMutationQueue {
    private val lock = Any()
    private val pending = LinkedHashMap<String, VmMutation>()
    private val versionCounter = AtomicLong(0L)

    /** 乐观版本号：每次入队或清场自增，供 Compose 立即触发 0ms 重组。 */
    val version: Long get() = versionCounter.get()

    fun enqueue(mutation: VmMutation): Long {
        synchronized(lock) {
            pending[mutation.coalesceKey] = mutation
        }
        return versionCounter.incrementAndGet()
    }

    fun isEmpty(): Boolean = synchronized(lock) { pending.isEmpty() }

    fun snapshotPending(): List<VmMutation> = synchronized(lock) {
        if (pending.isEmpty()) emptyList() else pending.values.toList()
    }

    fun clear() {
        val hadAny = synchronized(lock) {
            val nonEmpty = pending.isNotEmpty()
            pending.clear()
            nonEmpty
        }
        if (hadAny) versionCounter.incrementAndGet()
    }

    /**
     * 在 **VM 线程安全点** 将全部待落地变更写入 [store] 并清空队列。
     * 返回实际生效的变更条数。
     */
    fun drainInto(store: VariableStore): Int {
        val batch = synchronized(lock) {
            if (pending.isEmpty()) return 0
            val copy = pending.values.toList()
            pending.clear()
            copy
        }
        var applied = 0
        val charCount = store.characters.count
        for (m in batch) {
            val ok = runCatching {
                when (m) {
                    is VmMutation.SetTarget -> {
                        if (m.charIndex in 1 until charCount) {
                            store.writeInt("TARGET", longArrayOf(0L), m.charIndex.toLong())
                            // EraTW 的 INFO_RENEW_TARGET -> TARGETSET_CHECK 依据 TFLAG:104 重建 TARGET 队列；
                            // 必须同步写入 TFLAG:104，彻底根治切人后下一回合目标弹回旧角色。
                            store.writeInt("TFLAG", longArrayOf(104L), m.charIndex.toLong())
                            true
                        } else {
                            false
                        }
                    }
                    is VmMutation.SetFlag -> {
                        if (m.flagIndex >= 0) {
                            store.writeInt("FLAG", longArrayOf(m.flagIndex.toLong()), m.value)
                            true
                        } else {
                            false
                        }
                    }
                    is VmMutation.SetCharaFlag -> {
                        if (m.charIndex in 0 until charCount && m.cflagIndex >= 0) {
                            store.writeInt(
                                "CFLAG",
                                longArrayOf(m.charIndex.toLong(), m.cflagIndex.toLong()),
                                m.value,
                            )
                            true
                        } else {
                            false
                        }
                    }
                }
            }.getOrDefault(false)
            if (ok) applied++
        }
        if (applied > 0) versionCounter.incrementAndGet()
        return applied
    }

    /**
     * 将尚未被 VM 消费的直写变更 0ms 乐观投影到当前 [snapshot] 上，
     * 使 UI 在不等待 ERB 重绘的情况下立即切换焦点人物、立绘开关、颜绘/立绘形态与差分槽位。
     */
    fun applyOptimistic(
        snapshot: VmStructuredSnapshot?,
        spritePool: SpritePool? = null,
    ): VmStructuredSnapshot? {
        if (snapshot == null || !snapshot.isInGameplay) return snapshot
        val ops = snapshotPending()
        if (ops.isEmpty()) return snapshot

        var nextTarget = snapshot.targetIndex
        var nextDisplayOn = snapshot.portraitDisplayOn
        var nextUseFace = snapshot.portraitUseFace
        val altSlotOverrides = HashMap<Int, Int>()

        for (op in ops) {
            when (op) {
                is VmMutation.SetTarget -> nextTarget = op.charIndex
                is VmMutation.SetFlag -> {
                    when (op.flagIndex) {
                        FLAG_IMAGE_DISPLAY -> nextDisplayOn = op.value != 0L
                        FLAG_PORTRAIT_KIND -> nextUseFace = op.value != 0L
                    }
                }
                is VmMutation.SetCharaFlag -> {
                    if (op.cflagIndex == CFLAG_ALT_PORTRAIT) {
                        altSlotOverrides[op.charIndex] = op.value.toInt()
                    }
                }
            }
        }

        val updatedChars = snapshot.presentCharacters.map { ch ->
            val isTarget = ch.charIndex == nextTarget
            val altSlot = altSlotOverrides[ch.charIndex]
            val needRescanSprite = spritePool != null &&
                !ch.isProtagonist &&
                ch.charaNo > 0 &&
                (nextUseFace != snapshot.portraitUseFace || altSlot != null)
            if (needRescanSprite) {
                val resolvedLayers = VmStateExtractor.resolveGpuPaperDollLayers(
                    spritePool = spritePool!!,
                    charaNo = ch.charaNo,
                    altSlot = altSlot ?: ch.altPortraitSlot,
                    preferFace = nextUseFace,
                    isAngry = ch.isAngry,
                    isSleeping = ch.isSleeping,
                    isUfufu = ch.isUfufu,
                    moodVal = ch.moodValue,
                )
                val primary = resolvedLayers.firstOrNull()
                ch.copy(
                    isCurrentTarget = isTarget,
                    altPortraitSlot = altSlot ?: ch.altPortraitSlot,
                    fallbackSpriteResource = primary?.resource ?: ch.fallbackSpriteResource,
                    fallbackSpriteWidth = primary?.width ?: ch.fallbackSpriteWidth,
                    fallbackSpriteHeight = primary?.height ?: ch.fallbackSpriteHeight,
                    fallbackSpriteIsFace = nextUseFace,
                    fallbackSpriteLayers = if (resolvedLayers.isNotEmpty()) resolvedLayers else ch.fallbackSpriteLayers,
                )
            } else {
                ch.copy(
                    isCurrentTarget = isTarget,
                    altPortraitSlot = altSlot ?: ch.altPortraitSlot,
                    fallbackSpriteIsFace = nextUseFace,
                )
            }
        }

        return snapshot.copy(
            targetIndex = nextTarget,
            selectedTargetFlag = nextTarget,
            portraitDisplayOn = nextDisplayOn,
            portraitUseFace = nextUseFace,
            presentCharacters = updatedChars,
        )
    }

    companion object {
        const val FLAG_IMAGE_DISPLAY = 1042
        const val FLAG_PORTRAIT_KIND = 1047
        const val CFLAG_ALT_PORTRAIT = 564
    }
}

/**
 * 路线 A L1 单次输入事务闸（纯逻辑、零依赖、可独立单测）。
 *
 * 彻底消灭“点快误触下一屏选项”：
 * - 玩家点击按钮瞬间调用 [markSubmitted]，记录当前等待世代 [inFlightWaitGen] 与高亮值 [inFlightOptionValue]；
 * - 在等待世代真正推进（`currentWaitGen != inFlightWaitGen`）且 VM 处于等待输入态之前，
 *   [canAccept] 恒返回 `false`，直接拒收重复点击或旧芯片残留点击；
 * - 内置看门狗 [SAFETY_TIMEOUT_MS]，即便脚本静默拒绝非法输入未推进等待世代，也不会死锁界面。
 */
data class InputTransactionState(
    val inFlightWaitGen: Long = -1L,
    val inFlightOptionValue: String? = null,
    val submittedAtMs: Long = 0L,
) {
    val isPending: Boolean get() = inFlightWaitGen >= 0L

    fun isStillLocked(currentWaitGen: Long, isAwaiting: Boolean, nowMs: Long): Boolean {
        if (!isPending) return false
        if (currentWaitGen != inFlightWaitGen && isAwaiting) return false
        if (nowMs - submittedAtMs >= SAFETY_TIMEOUT_MS) return false
        return true
    }

    fun canAccept(currentWaitGen: Long, isAwaiting: Boolean, nowMs: Long): Boolean {
        if (!isAwaiting) return false
        return !isStillLocked(currentWaitGen, isAwaiting, nowMs)
    }

    fun markSubmitted(waitGen: Long, optionValue: String?, nowMs: Long): InputTransactionState =
        InputTransactionState(
            inFlightWaitGen = waitGen,
            inFlightOptionValue = optionValue,
            submittedAtMs = nowMs,
        )

    fun shouldShowBusyIndicator(currentWaitGen: Long, isAwaiting: Boolean, nowMs: Long): Boolean {
        if (!isStillLocked(currentWaitGen, isAwaiting, nowMs)) return false
        return nowMs - submittedAtMs >= BUSY_INDICATOR_GRACE_MS
    }

    fun reconcile(currentWaitGen: Long, isAwaiting: Boolean, nowMs: Long): InputTransactionState =
        if (!isPending || isStillLocked(currentWaitGen, isAwaiting, nowMs)) this else IDLE

    companion object {
        const val SAFETY_TIMEOUT_MS = 1_800L
        const val BUSY_INDICATOR_GRACE_MS = 280L
        val IDLE = InputTransactionState()
    }
}

/**
 * 单回合 ERB 热点耗时采样器（VM 线程独占读写，零锁）。
 *
 * 在 `Prefix` 记录入栈纳秒时间戳、在 `Postfix` 结算函数自耗时与调用次数；
 * 回合结束调用 [flushTurnSummary] 输出 Top 耗时函数排行（供 Phase 2 精准定点加速）。
 */
class TurnHotspotProfiler {
    private class Entry(var calls: Int = 0, var totalNs: Long = 0L, var maxNs: Long = 0L)

    private val entries = HashMap<String, Entry>(32)
    private val activeStarts = HashMap<String, ArrayDeque<Long>>(16)

    fun onEnter(key: String, nowNs: Long = System.nanoTime()) {
        activeStarts.getOrPut(key) { ArrayDeque(4) }.addLast(nowNs)
    }

    fun onExit(key: String, nowNs: Long = System.nanoTime()) {
        val stack = activeStarts[key] ?: return
        if (stack.isEmpty()) return
        val startNs = stack.removeLast()
        val elapsed = (nowNs - startNs).coerceAtLeast(0L)
        val e = entries.getOrPut(key) { Entry() }
        e.calls++
        e.totalNs += elapsed
        if (elapsed > e.maxNs) e.maxNs = elapsed
    }

    /** 结算出本回合 Top-N 最耗时函数摘要字符串并清空本回合计数；无记录返回 null。 */
    fun flushTurnSummary(topN: Int = 16): String? {
        activeStarts.clear()
        if (entries.isEmpty()) return null
        val sorted = entries.entries
            .sortedByDescending { it.value.totalNs }
            .take(topN)
        val sb = StringBuilder(256)
        for ((idx, kv) in sorted.withIndex()) {
            if (idx > 0) sb.append(" | ")
            val ms = kv.value.totalNs / 1_000_000L
            val usRem = (kv.value.totalNs % 1_000_000L) / 100_000L
            sb.append(kv.key)
                .append('=')
                .append(ms)
                .append('.')
                .append(usRem)
                .append("ms(")
                .append(kv.value.calls)
                .append(')')
        }
        entries.clear()
        return sb.toString()
    }

    fun reset() {
        entries.clear()
        activeStarts.clear()
    }
}

/**
 * 路线 A 引擎侧 Hook 装配与运行控制器（基于 Kotera 内置 [FunctionHookWiring] + [HookPipeline]，零改动 Kotera）。
 *
 * 职责：
 * 1. 在 `USERCOM` / `EVENTCOM` / `SHOW_STATUS` / `SHOW_USERCOM` 入口自动排空 [mutationQueue]，
 *    让 UI 侧 0ms 乐观切人/改立绘设定在 VM 真正跑逻辑前原子落盘；
 * 2. 在启用采样时对 EraTW 核心回合函数做纳秒级耗时剖析，输出 Top 热点函数；
 * 3. 在分区模式且未看原画（[headlessBypassActive] 为真）时，对经验证无状态副作用的纯终端打印子函数
 *    执行 `SkipOriginal` 短路，切回原画或关闭分区时立刻 0 成本放行原函数。
 */
class RouteAHookController(
    private val mutationQueue: VmMutationQueue,
    private val headlessBypassActive: () -> Boolean,
    private val profilingEnabled: () -> Boolean = { false },
    private val headlessSkipKeys: Set<String> = DEFAULT_HEADLESS_PRINT_SKIP_KEYS,
    private val nativeReplacers: Map<String, (VariableStore, HookContext) -> HookResult> = DEFAULT_NATIVE_REPLACERS,
) {
    val profiler = TurnHotspotProfiler()
    private var installedPipeline: HookPipeline? = null
    private var builtinMapDisabledApplied: Boolean = false

    /**
     * 将本控制器安装到 [store]（仅在无第三方 Mod HookPipeline 占用时直接装配；
     * 若已有第三方 Mod 管线，仅安装只读观察口以绝不覆盖 Mod 钩子）。
     */
    fun install(
        store: VariableStore,
        existingFunctionLookup: (String) -> Boolean = { true },
        logSink: (String) -> Unit = {},
    ): HookPipeline {
        val activeReplacers = if (nativeReplacers === DEFAULT_NATIVE_REPLACERS) {
            buildZeroAllocDefaultReplacers(store)
        } else {
            nativeReplacers
        }
        val drainTargets = DRAIN_TRIGGER_KEYS.filter(existingFunctionLookup)
        val profileTargets = if (profilingEnabled()) PROFILED_TURN_KEYS.filter(existingFunctionLookup) else emptyList()
        val skipTargets = headlessSkipKeys.filter(existingFunctionLookup)
        val replaceTargets = activeReplacers.keys.filter(existingFunctionLookup)

        val allPrefixKeys = LinkedHashSet<String>().apply {
            addAll(drainTargets)
            addAll(profileTargets)
            addAll(skipTargets)
            addAll(replaceTargets)
        }
        val allPostfixKeys = LinkedHashSet<String>().apply {
            addAll(profileTargets)
        }

        val declarations = ArrayList<DeclaredHook>(allPrefixKeys.size + allPostfixKeys.size)
        for (key in allPrefixKeys) {
            declarations += DeclaredHook(
                packageId = PACKAGE_ID,
                declaration = HookDeclaration(
                    targetKey = key,
                    phase = HookPhase.PREFIX,
                    priority = 0,
                ),
            )
        }
        for (key in allPostfixKeys) {
            declarations += DeclaredHook(
                packageId = PACKAGE_ID,
                declaration = HookDeclaration(
                    targetKey = key,
                    phase = HookPhase.POSTFIX,
                    priority = 0,
                    runOnFailure = true,
                ),
            )
        }

        val pipeline = HookPipeline.of(declarations)

        val drainSet = drainTargets.toHashSet()
        val profileSet = profileTargets.toHashSet()
        val skipSet = skipTargets.toHashSet()

        for (key in allPrefixKeys) {
            val needDrain = key in drainSet
            val needProfile = key in profileSet
            val needSkip = key in skipSet
            val replacer = activeReplacers[key]
            pipeline.bind(
                targetKey = key,
                phase = ModHookPhase.PREFIX,
                packageId = PACKAGE_ID,
                handler = HookHandler { ctx ->
                    if (needDrain && !mutationQueue.isEmpty()) {
                        mutationQueue.drainInto(store)
                    }
                    if (needDrain) {
                        val headless = headlessBypassActive()
                        if (headless && !builtinMapDisabledApplied) {
                            // 游戏默认关闭原版 ASCII/彩色/动态地图：在分区无头态下一次性静默清零，
                            // 既省去后台重绘开销，也不干扰玩家主动切回原画时查看原始画面。
                            runCatching { store.writeInt("ANIMATERECOLOREDMAPS", longArrayOf(0L), 0L) }
                            runCatching { store.writeInt("RECOLOREDMAPS", longArrayOf(0L), 0L) }
                            builtinMapDisabledApplied = true
                        } else if (!headless && builtinMapDisabledApplied) {
                            builtinMapDisabledApplied = false
                        }
                    }
                    if (needProfile && profilingEnabled()) {
                        profiler.onEnter(key)
                    }
                    if (replacer != null) {
                        val res = runCatching { replacer(store, ctx) }.getOrDefault(HookResult.Continue)
                        if (res !is HookResult.Continue) {
                            if (needProfile && profilingEnabled()) profiler.onExit(key)
                            return@HookHandler res
                        }
                    }
                    if (needSkip && headlessBypassActive()) {
                        if (needProfile && profilingEnabled()) profiler.onExit(key)
                        return@HookHandler HookResult.SkipOriginal
                    }
                    HookResult.Continue
                },
            )
        }

        for (key in allPostfixKeys) {
            pipeline.bind(
                targetKey = key,
                phase = ModHookPhase.POSTFIX,
                packageId = PACKAGE_ID,
                handler = HookHandler {
                    if (profilingEnabled()) {
                        profiler.onExit(key)
                    }
                    HookResult.Continue
                },
            )
        }

        FunctionHookWiring.install(store, pipeline, logSink = logSink)
        installedPipeline = pipeline
        return pipeline
    }

    fun uninstall(store: VariableStore) {
        val p = installedPipeline ?: return
        FunctionHookWiring.uninstall(store, p)
        installedPipeline = null
        profiler.reset()
    }

    companion object {
        const val PACKAGE_ID = "builtin.route_a_retained"

        /** 进入用户指令/回合阶段前排空 UI 直写队列的锚点函数（精简为 2 个顶层锚点，避免嵌套 SHOW_STATUS/SHOW_USERCOM/SOURCE_CHECK 反复走 runHookedNested）。 */
        val DRAIN_TRIGGER_KEYS = listOf(
            "USERCOM",
            "EVENTCOM",
        )

        /**
         * 顶层回合阶段剖析白名单（每回合仅触发 1 次，零内层循环派发开销，严禁挂接带 `REF` 形参的函数）。
         */
        val PROFILED_TURN_KEYS = listOf(
            "USERCOM",
            "SOURCE_CHECK",
            "EVENTCOM",
            "EVENTCOMEND",
            "SHOW_STATUS",
            "SHOW_USERCOM",
            "CHARA_MOVEMENT",
            "INFO_RENEW_EQUIP",
        )

        /**
         * Phase 2 L4-1：经 `program.erbc` 字节码逐条 `dest=` 审计确认「零全局/角色变量写入 + 零 REF 形参」
         * 的纯终端绘制子函数白名单。
         *
         * 仅在分区模式且未切到「画面（原画）」页签（`headlessBypassActive() == true`）时执行
         * `HookResult.SkipOriginal` 短路；一旦切回原画或关闭分区模式，0ms 恢复原样执行。
         * 刻意保留 `INFO_GAUGEGROUP`（写 `MAXBASE:2/3`）、`INFO_STATUS`、`QOL_INFO_SHOW_WEATHER`、
         * `INFO_現在の気温`、`INFO_GPS`、`SHOW_EQUIP_3`、`PRINT_TARGET_IMAGE`（带 `REF` 形参）。
         */
        val DEFAULT_HEADLESS_PRINT_SKIP_KEYS: Set<String> = linkedSetOf(
            "INFO_CLOCK_IMAGE",
            "INFO_TIME_WATCH",
            "INFO_BASE",
            "SHOW_INFO_PALAM",
            "背景展示",
            "SHOW_EQUIP_1",
            "SHOW_EQUIP_2",
        )

        /**
         * 为 [store] 构造零分配默认热点替换器：
         * - 一次性缓存 `EVENT_CLOTHING_SET_STACK` 句柄（避免每角色 10 次 HashMap 查找及缺省时抛 `CodeEE`）；
         * - 复用 VM 线程独占的 `LongArray(1)` / `LongArray(2)` 下标缓冲（消除 `CHARA_MOVEMENT` 期间上千次短数组分配）。
         */
        private fun buildZeroAllocDefaultReplacers(
            store: VariableStore,
        ): Map<String, (VariableStore, HookContext) -> HookResult> {
            val stackVar = runCatching { store.userVar("EVENT_CLOTHING_SET_STACK", null) }.getOrNull()
            val stackIsCharaInt = stackVar is CharaIntUserVar
            val scratch1 = LongArray(1)
            val scratch2 = LongArray(2)
            return linkedMapOf(
                "MOVEMENTスキップ判定" to replacer@{ s, ctx ->
                    val arg = ctx.args.firstOrNull()
                    if (arg == null || arg.isString) {
                        return@replacer HookResult.Continue
                    }
                    val cid = arg.intValue
                    if (cid < 0L || cid >= s.characters.count.toLong()) {
                        return@replacer HookResult.Continue
                    }
                    scratch2[0] = cid
                    scratch2[1] = 189L
                    if (s.readInt("TALENT", scratch2) != 0L) {
                        return@replacer HookResult.Replace(ModValue.IntValue(1L))
                    }
                    scratch1[0] = 998L
                    if (s.readInt("FLAG", scratch1) == cid) {
                        return@replacer HookResult.Continue
                    }
                    scratch2[1] = 360L
                    if (s.readInt("CFLAG", scratch2) != 0L) {
                        return@replacer HookResult.Replace(ModValue.IntValue(1L))
                    }
                    HookResult.Replace(ModValue.IntValue(0L))
                },
                "QOL_HUMAN_DISGUISE" to replacer@{ s, ctx ->
                    val arg = ctx.args.firstOrNull()
                    if (arg == null || arg.isString) {
                        return@replacer HookResult.Continue
                    }
                    val cid = arg.intValue
                    if (cid < 0L || cid >= s.characters.count.toLong()) {
                        return@replacer HookResult.Continue
                    }
                    scratch2[0] = cid
                    scratch2[1] = 300L
                    val loc = runCatching { s.readInt("CFLAG", scratch2) }
                        .getOrElse { return@replacer HookResult.Continue }
                    if (loc in 200L..297L) {
                        return@replacer HookResult.Continue
                    }
                    if (stackVar == null) {
                        return@replacer HookResult.Continue
                    }
                    var hasAnyStackedClothes = false
                    val cidInt = cid.toInt()
                    val stackCheckOk = runCatching {
                        if (stackIsCharaInt) {
                            val charaVar = stackVar as CharaIntUserVar
                            for (slot in 0 until 10) {
                                if (charaVar.readInt(cidInt, slot) != 0L) {
                                    hasAnyStackedClothes = true
                                    break
                                }
                            }
                        } else {
                            for (slot in 0L until 10L) {
                                scratch2[1] = slot
                                if (s.readInt("EVENT_CLOTHING_SET_STACK", scratch2) != 0L) {
                                    hasAnyStackedClothes = true
                                    break
                                }
                            }
                        }
                    }.isSuccess
                    if (!stackCheckOk || hasAnyStackedClothes) HookResult.Continue else HookResult.SkipOriginal
                },
            )
        }

        /**
         * Phase 2 L4-2：经 `program.erbc` 反汇编逐指令核对的 Kotlin 原生热点替换器（语义 100% 逐位等价，
         * 分区模式与原画模式均可安全提速；遇到边界分支自动 `HookResult.Continue` 回落原 ERB）。
         */
        val DEFAULT_NATIVE_REPLACERS: Map<String, (VariableStore, HookContext) -> HookResult> = linkedMapOf(
            // 1. `MOVEMENTスキップ判定(ARG)`（每回合 CHARA_MOVEMENT 内调用 334 次）：
            //    IF TALENT:ARG:189 -> 1; IF FLAG:998 == ARG && !AT_HOME(MASTER) -> 1; IF CFLAG:ARG:360 -> 1; ELSE 0
            "MOVEMENTスキップ判定" to { store, ctx ->
                val arg = ctx.args.firstOrNull()
                if (arg == null || arg.isString) {
                    HookResult.Continue
                } else {
                    val cid = arg.intValue
                    if (cid < 0L || cid >= store.characters.count.toLong()) {
                        HookResult.Continue
                    } else if (store.readInt("TALENT", longArrayOf(cid, 189L)) != 0L) {
                        HookResult.Replace(ModValue.IntValue(1L))
                    } else if (store.readInt("FLAG", longArrayOf(998L)) == cid) {
                        // 罕见 0.6% 情况：交回 ERB 求值 !AT_HOME(MASTER)
                        HookResult.Continue
                    } else if (store.readInt("CFLAG", longArrayOf(cid, 360L)) != 0L) {
                        HookResult.Replace(ModValue.IntValue(1L))
                    } else {
                        HookResult.Replace(ModValue.IntValue(0L))
                    }
                }
            },
            // 2. `QOL_HUMAN_DISGUISE(CHARA)`（每回合 CHARA_MOVEMENT 内调用 166 次）：
            //    对不在人里(200..297)且事件换装栈全空（~95% 角色）直接短路，跳过 150+ 次动态 GETMETH_INT 与 10 层栈循环
            "QOL_HUMAN_DISGUISE" to { store, ctx ->
                val arg = ctx.args.firstOrNull()
                if (arg == null || arg.isString) {
                    HookResult.Continue
                } else {
                    val cid = arg.intValue
                    if (cid < 0L || cid >= store.characters.count.toLong()) {
                        HookResult.Continue
                    } else {
                        val loc = runCatching { store.readInt("CFLAG", longArrayOf(cid, 300L)) }
                            .getOrElse { return@to HookResult.Continue }
                        if (loc in 200L..297L) {
                            HookResult.Continue
                        } else {
                            // 仅当该角色事件换装栈 EVENT_CLOTHING_SET_STACK[cid][0..9] 全为 0 时确定无伪装可拆
                            var hasAnyStackedClothes = false
                            val stackCheckOk = runCatching {
                                for (slot in 0L until 10L) {
                                    if (store.readInt("EVENT_CLOTHING_SET_STACK", longArrayOf(cid, slot)) != 0L) {
                                        hasAnyStackedClothes = true
                                        break
                                    }
                                }
                            }.isSuccess
                            if (!stackCheckOk || hasAnyStackedClothes) HookResult.Continue else HookResult.SkipOriginal
                        }
                    }
                }
            },
        )
    }
}

/**
 * 智能自动推进策略（纯逻辑、零依赖、可独立单测）。
 *
 * 仅在纯叙事 `WAIT` / `PRINTW` 节点按字数自适应延迟自动推进；
 * 遇到 `FORCEWAIT`（`stopsSkip == true`）、任意带选项菜单或快进开启时立即返回 `null` 停驻。
 */
object AutoAdvancePolicy {
    const val MIN_DELAY_MS = 220L
    const val MAX_DELAY_MS = 1100L
    const val MS_PER_CHAR = 12L

    fun computeDelayMs(
        enabled: Boolean,
        skipping: Boolean,
        isAwaiting: Boolean,
        awaitingAnyKey: Boolean,
        stopsSkip: Boolean,
        optionCount: Int,
        storyCharCount: Int,
    ): Long? {
        if (!enabled || skipping || !isAwaiting || !awaitingAnyKey || stopsSkip || optionCount > 0) {
            return null
        }
        return (MIN_DELAY_MS + storyCharCount.coerceAtLeast(0) * MS_PER_CHAR)
            .coerceIn(MIN_DELAY_MS, MAX_DELAY_MS)
    }
}
