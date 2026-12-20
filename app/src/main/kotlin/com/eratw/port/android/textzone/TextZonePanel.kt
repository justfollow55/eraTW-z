package com.eratw.port.android.textzone

import android.graphics.Typeface
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eratw.port.android.RailOptionRules
import com.eratw.port.android.UiPrefs
import com.eratw.port.core.host.ConsoleOption
import com.eratw.port.render.canvas.CanvasConsoleView
import com.eratw.port.render.canvas.VisibleSpriteCard
import com.eratw.port.render.canvas.hasPendingSpriteRebuild
import com.eratw.port.render.canvas.hasRenderableSpriteBitmap
import com.eratw.port.render.canvas.visibleSpriteCards
import com.eratw.port.render.font.BundledFontFamilies
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val POLL_INTERVAL_MS = 36L
private const val IDLE_HEARTBEAT_MS = 120L
private const val BUSY_POLL_INTERVAL_MS = 450L
private const val LANDSCAPE_PRIMARY_WEIGHT = 0.58f
private const val LANDSCAPE_SIDE_WEIGHT = 0.42f
private const val AUTO_SCROLL_TAIL_TOLERANCE = 3
private const val TYPEWRITER_TICK_MS = 12L
private const val TYPEWRITER_CHARS_PER_TICK = 8
private const val FALLBACK_CURRENT_TURN_LINES = 18
private const val PREVIOUS_TURN_PREVIEW_LINES = 4
private const val MAP_BUTTON_TAG = "map_btn"

/**
 * 现代日系视觉小说 / 东方 SLG 深度分区主视图（黑曜石-暖金视觉规范）。
 *
 * - **左舞台（剧情 / 地图 / 画面 + 侧滑剧情日志抽屉）**：
 *   - 剧情舞台采用回合聚焦排版 + 时段氛围天光洗色 + 内容稳定键去重，彻底消除 `CLEARLINE` 重绘闪烁；
 *   - 完整历史对话收纳于左侧滑出式剧情日志抽屉，支持「全部 / 仅对白」筛选；
 *   - 地图模式严格边沿触发并尊重用户手动页签锁定，绝不反跳抢焦点；
 *   - 原画模式等比呈现底层 [CanvasConsoleView] 并逆映射点击坐标，兼容 `CBG` 与复杂 `<div>`。
 * - **右上「目标 · 人物状态」独立窗口**：
 *   - 集中展示目标与主角数值条、好感信赖、能力素质、服装与高清多图层立绘。
 * - **右下「行动 · 选项」双列指令区**：
 *   - SGL 凹槽双列指令网格、底线金标页签、调色板色格、按压微沉反馈与金色顶边主推进按钮。
 */
@Composable
internal fun TextZoneOverlay(
    isPortrait: Boolean,
    linesProvider: () -> List<ConsoleStyledLine>,
    chips: List<ConsoleOption>,
    awaitingAnyKey: Boolean,
    skipping: Boolean = false,
    pinnedValues: List<String> = emptyList(),
    quickMacros: List<RailOptionRules.QuickMacro> = emptyList(),
    consoleView: CanvasConsoleView? = null,
    screenContextProvider: () -> TextZoneScreenContext = { TextZoneScreenContext() },
    pulseFlow: StateFlow<Long>? = null,
    onVmMutation: (VmMutation) -> Unit = {},
    onCanvasModeChanged: (Boolean) -> Unit = {},
    onForwardCanvasTap: (Float, Float) -> Unit = { _, _ -> },
    onOption: (String) -> Unit,
    onContinue: () -> Unit,
    onExitTextZone: () -> Unit,
    onPinOption: (ConsoleOption) -> Unit = {},
    onUnpinOption: (ConsoleOption) -> Unit = {},
    onHideOption: (ConsoleOption) -> Unit = {},
    onQuickMacro: (RailOptionRules.QuickMacro) -> Unit = {},
    onSelectTargetCharacter: ((Int) -> Unit)? = null,
    onSubmitRawInput: ((String) -> Unit)? = null,
    onQuickMacrosChanged: ((List<RailOptionRules.QuickMacro>) -> Unit)? = null,
    onFilterStateChanged: (() -> Unit)? = null,
    orientationLocked: Boolean = false,
    onOrientationLock: (() -> Unit)? = null,
    onToggleSkip: (() -> Unit)? = null,
    onOpenInput: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
    topPadding: Dp = 0.dp,
    endPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val copy = TextZoneCopy.of(UiPrefs.settingsLanguage(context))
    val currentProvider by rememberUpdatedState(linesProvider)
    val currentContextProvider by rememberUpdatedState(screenContextProvider)
    val haptic = LocalHapticFeedback.current

    var rawLines by remember { mutableStateOf<List<ConsoleStyledLine>>(emptyList()) }
    var screenContext by remember { mutableStateOf(TextZoneScreenContext()) }
    var visibleSprites by remember { mutableStateOf<List<VisibleSpriteCard>>(emptyList()) }
    var pollKick by remember { mutableIntStateOf(0) }
    val wakeChannel = remember { Channel<Unit>(Channel.CONFLATED) }

    // L1 事件驱动推送：VM 回合结束 / 进入等待点 / 0ms 直写 VM 变更时立即唤醒刷新，消除 36ms 轮询尾延迟
    LaunchedEffect(pulseFlow, wakeChannel) {
        pulseFlow?.collect {
            pollKick++
            wakeChannel.trySend(Unit)
        }
    }

    // Revision-gated, REDRAW-0-suppressed, event-pushed refresh loop (0ms wake + adaptive heartbeat)
    LaunchedEffect(consoleView) {
        var lastCommittedRevision = Long.MIN_VALUE
        var lastCommittedIslandsVersion = Long.MIN_VALUE
        var lastSpriteDecodeTick = Long.MIN_VALUE
        var lastVmGeneration = Long.MIN_VALUE
        var lastVmMutationVersion = Long.MIN_VALUE
        var lastHandledKick = -1
        var lastBusyLineFetchAtMs = 0L

        while (true) {
            val kicked = pollKick != lastHandledKick
            if (kicked) lastHandledKick = pollKick
            val ctx = runCatching { currentContextProvider() }.getOrNull()
            var nextSleepMs = IDLE_HEARTBEAT_MS
            if (ctx != null) {
                val hasRevisionTracking = ctx.frameRevision >= 0L
                val vmGen = ctx.vmState?.generation ?: -1L
                val onlyVmMutationChanged = hasRevisionTracking &&
                    ctx.frameRevision == lastCommittedRevision &&
                    ctx.islandsVersion == lastCommittedIslandsVersion &&
                    ctx.vmMutationVersion != lastVmMutationVersion &&
                    rawLines.isNotEmpty()
                val sameFrame = !kicked && hasRevisionTracking &&
                    ctx.frameRevision == lastCommittedRevision &&
                    ctx.islandsVersion == lastCommittedIslandsVersion &&
                    vmGen == lastVmGeneration &&
                    ctx.vmMutationVersion == lastVmMutationVersion &&
                    ctx.isAwaiting == screenContext.isAwaiting &&
                    rawLines.isNotEmpty()
                val busyNow = !ctx.isAwaiting && rawLines.isNotEmpty()

                when {
                    onlyVmMutationChanged -> {
                        // L3 0ms 乐观直写快速路径：仅刷新 VM 状态快照，零控制台行扫描与重绘开销
                        screenContext = ctx
                        lastVmMutationVersion = ctx.vmMutationVersion
                        lastVmGeneration = vmGen
                    }
                    busyNow -> {
                        // VM 正在推进（如少女移动中 / 每天结束结算）：禁止 36ms 克隆 220 行与扫描立绘锁竞争
                        if (ctx.isPrimitiveMouseWait != screenContext.isPrimitiveMouseWait ||
                            ctx.spriteDecodeTick != screenContext.spriteDecodeTick ||
                            ctx.inputWaitGeneration != screenContext.inputWaitGeneration ||
                            ctx.isAwaiting != screenContext.isAwaiting ||
                            ctx.redraw != screenContext.redraw ||
                            vmGen != screenContext.vmState?.generation
                        ) {
                            screenContext = ctx
                        }
                        val nowMs = android.os.SystemClock.uptimeMillis()
                        if (ctx.redraw != 0 && nowMs - lastBusyLineFetchAtMs >= BUSY_POLL_INTERVAL_MS) {
                            lastBusyLineFetchAtMs = nowMs
                            val fetchedLines = runCatching { currentProvider() }.getOrNull()
                            if (fetchedLines != null) {
                                rawLines = fetchedLines
                                lastCommittedRevision = ctx.frameRevision
                                lastCommittedIslandsVersion = ctx.islandsVersion
                                lastVmGeneration = vmGen
                                lastVmMutationVersion = ctx.vmMutationVersion
                            }
                        }
                        nextSleepMs = BUSY_POLL_INTERVAL_MS
                    }
                    sameFrame -> {
                        if (ctx != screenContext) {
                            screenContext = ctx
                        }
                        val pendingRebuild = consoleView?.hasPendingSpriteRebuild() == true
                        if (ctx.spriteDecodeTick != lastSpriteDecodeTick || pendingRebuild) {
                            if (pendingRebuild) {
                                // 主动拉取一次当前屏立绘切片，推动过写稳期的纸娃娃合成缓冲完成位图重建
                                visibleSprites.forEach { card ->
                                    if (card.isCharacterPortrait) {
                                        runCatching { consoleView?.hasRenderableSpriteBitmap(card) }
                                    }
                                }
                            }
                            lastSpriteDecodeTick = ctx.spriteDecodeTick
                            val sprites = runCatching { consoleView?.visibleSpriteCards().orEmpty() }
                                .getOrNull()
                            if (sprites != null) {
                                visibleSprites = sprites
                            }
                            // 若重建推进了 cacheRebuilds，立刻回读上下文以触发 Compose 重绘立绘
                            val refreshedCtx = runCatching { currentContextProvider() }.getOrNull()
                            if (refreshedCtx != null && refreshedCtx != screenContext) {
                                screenContext = refreshedCtx
                                lastSpriteDecodeTick = refreshedCtx.spriteDecodeTick
                            }
                        }
                        nextSleepMs = if (pendingRebuild) POLL_INTERVAL_MS else IDLE_HEARTBEAT_MS
                    }
                    else -> {
                        val fetchedLines = runCatching { currentProvider() }.getOrNull()
                        val fetchedSprites = runCatching { consoleView?.visibleSpriteCards().orEmpty() }
                            .getOrNull()
                        screenContext = ctx
                        lastBusyLineFetchAtMs = android.os.SystemClock.uptimeMillis()
                        if (fetchedLines != null) {
                            rawLines = fetchedLines
                            lastCommittedRevision = ctx.frameRevision
                            lastCommittedIslandsVersion = ctx.islandsVersion
                            lastVmGeneration = vmGen
                            lastVmMutationVersion = ctx.vmMutationVersion
                        }
                        if (fetchedSprites != null) {
                            visibleSprites = fetchedSprites
                            lastSpriteDecodeTick = ctx.spriteDecodeTick
                        }
                        nextSleepMs = if (consoleView?.hasPendingSpriteRebuild() == true) {
                            POLL_INTERVAL_MS
                        } else {
                            IDLE_HEARTBEAT_MS
                        }
                    }
                }
            }
            withTimeoutOrNull(nextSleepMs) { wakeChannel.receive() }
        }
    }

    val rawSnapshot = remember(rawLines) { TextZoneClassifier.partition(rawLines) }
    val preMergedSnapshot = remember(rawSnapshot, screenContext.vmState) {
        val mergedStatus = VmStatusMerger.mergeWithScreenStatus(
            vm = screenContext.vmState,
            parsed = rawSnapshot.characterStatus,
            inDedicatedStatusScreen = false,
        )
        if (mergedStatus === rawSnapshot.characterStatus) rawSnapshot
        else rawSnapshot.copy(characterStatus = mergedStatus)
    }
    val routed = remember(chips, rawLines, preMergedSnapshot, screenContext, copy) {
        TextZoneOptionRouter.route(chips, rawLines, preMergedSnapshot, screenContext, copy)
    }
    val snapshot = remember(rawSnapshot, preMergedSnapshot, screenContext.vmState, routed.inDedicatedStatusScreen) {
        if (!routed.inDedicatedStatusScreen) {
            preMergedSnapshot
        } else {
            val dedicatedStatus = VmStatusMerger.mergeWithScreenStatus(
                vm = screenContext.vmState,
                parsed = rawSnapshot.characterStatus,
                inDedicatedStatusScreen = true,
            )
            rawSnapshot.copy(characterStatus = dedicatedStatus)
        }
    }

    val bannerSprites = remember(visibleSprites, screenContext.spriteDecodeTick, consoleView) {
        visibleSprites.filter { card ->
            card.isBanner && (consoleView == null || consoleView.hasRenderableSpriteBitmap(card))
        }
    }
    val characterPortraits = remember(visibleSprites, screenContext.spriteDecodeTick, consoleView) {
        visibleSprites.filter { card ->
            card.isCharacterPortrait && (consoleView == null || consoleView.hasRenderableSpriteBitmap(card))
        }
    }

    var refreshMode by remember { mutableStateOf(UiPrefs.textRefreshMode(context)) }
    var autoAdvance by remember { mutableStateOf(false) }
    val cycleRefreshMode = {
        val next = refreshMode.next()
        refreshMode = next
        UiPrefs.setTextRefreshMode(context, next)
    }

    var turnStartSerial by remember { mutableLongStateOf(0L) }
    val latestSerial = snapshot.storyLines.lastOrNull()?.serial ?: 0L
    LaunchedEffect(latestSerial) {
        if (latestSerial < turnStartSerial) {
            turnStartSerial = 0L
        }
    }

    // Edge-triggered stage mode with user tab lock (zero auto-jump back to MAP)
    val hasActiveMap = snapshot.hasActiveMap
    var stageMode by remember { mutableStateOf(StageDisplayMode.STORY) }
    var wasOnActiveMap by remember { mutableStateOf(false) }
    var userPinnedStageMode by remember { mutableStateOf<StageDisplayMode?>(null) }

    val handleSelectStageMode: (StageDisplayMode) -> Unit = { chosen ->
        stageMode = chosen
        userPinnedStageMode = chosen
    }

    // L2 底层画布抑制同步：仅当用户切到「画面」页签时恢复底层 CanvasConsoleView 逐行像素光栅化
    val currentCanvasModeChanged by rememberUpdatedState(onCanvasModeChanged)
    LaunchedEffect(stageMode) {
        currentCanvasModeChanged(stageMode == StageDisplayMode.CANVAS)
    }
    DisposableEffect(Unit) {
        onDispose { currentCanvasModeChanged(false) }
    }

    LaunchedEffect(hasActiveMap, screenContext.isPrimitiveMouseWait, consoleView != null) {
        when {
            screenContext.isPrimitiveMouseWait && consoleView != null -> {
                stageMode = StageDisplayMode.CANVAS
            }
            !wasOnActiveMap && hasActiveMap -> {
                if (userPinnedStageMode == null) {
                    stageMode = StageDisplayMode.MAP
                }
            }
            wasOnActiveMap && !hasActiveMap -> {
                if (stageMode == StageDisplayMode.MAP) {
                    stageMode = StageDisplayMode.STORY
                }
                if (userPinnedStageMode == StageDisplayMode.MAP) {
                    userPinnedStageMode = null
                }
            }
            !hasActiveMap && stageMode == StageDisplayMode.MAP -> {
                stageMode = StageDisplayMode.STORY
            }
            consoleView == null && stageMode == StageDisplayMode.CANVAS -> {
                stageMode = StageDisplayMode.STORY
            }
        }
        wasOnActiveMap = hasActiveMap
    }

    // 移动完成后位置 ID 变化时自动退出地图页签切回「状态」（并清除对地图页签的手动锁定）
    val currentVmLocationId = screenContext.vmState?.locationId
    var lastObservedLocationId by remember { mutableStateOf(currentVmLocationId) }
    LaunchedEffect(currentVmLocationId) {
        val prev = lastObservedLocationId
        if (prev != null && currentVmLocationId != null && currentVmLocationId != prev) {
            if (stageMode == StageDisplayMode.MAP) {
                stageMode = StageDisplayMode.STORY
            }
            if (userPinnedStageMode == StageDisplayMode.MAP) {
                userPinnedStageMode = null
            }
        }
        lastObservedLocationId = currentVmLocationId
    }

    // L1 输入事务闸：绑定 waitGeneration，杜绝连点 / 切屏残留按钮误触下一屏选项
    var txState by remember { mutableStateOf(InputTransactionState.IDLE) }
    val hasWaitGenTracking = screenContext.inputWaitGeneration > 0L
    val currentAwaiting = screenContext.isAwaiting || awaitingAnyKey
    LaunchedEffect(screenContext.inputWaitGeneration, currentAwaiting, txState) {
        if (txState.isPending) {
            val nowMs = SystemClock.uptimeMillis()
            val reconciled = txState.reconcile(
                currentWaitGen = screenContext.inputWaitGeneration,
                isAwaiting = currentAwaiting,
                nowMs = nowMs,
            )
            if (reconciled != txState) {
                txState = reconciled
            } else {
                val remaining = (InputTransactionState.SAFETY_TIMEOUT_MS - (nowMs - txState.submittedAtMs))
                    .coerceAtLeast(32L)
                delay(remaining)
                txState = InputTransactionState.IDLE
            }
        }
    }
    val isTransactionBusy = hasWaitGenTracking && txState.isStillLocked(
        currentWaitGen = screenContext.inputWaitGeneration,
        isAwaiting = currentAwaiting,
        nowMs = SystemClock.uptimeMillis(),
    )
    val inFlightOptionValue = if (isTransactionBusy) txState.inFlightOptionValue else null
    // 280ms 静默宽限：常规快速回合绝不闪烁“执行中”或灰显按钮，仅真实长回合才显现轻量提示
    var showBusyIndicator by remember { mutableStateOf(false) }
    LaunchedEffect(isTransactionBusy, currentAwaiting) {
        if (isTransactionBusy || !currentAwaiting) {
            delay(InputTransactionState.BUSY_INDICATOR_GRACE_MS)
            showBusyIndicator = true
        } else {
            showBusyIndicator = false
        }
    }

    val handleVmMutation: (VmMutation) -> Unit = { mutation ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onVmMutation(mutation)
        pollKick++
        wakeChannel.trySend(Unit)
    }
    val handleSelectTargetCharacter: (Int) -> Unit = { charIndex ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (onSelectTargetCharacter != null) {
            onSelectTargetCharacter(charIndex)
        } else {
            onVmMutation(VmMutation.SetTarget(charIndex))
        }
        pollKick++
        wakeChannel.trySend(Unit)
    }
    val submitRawInputWithTurnMark: (String) -> Unit = { raw ->
        val nowMs = SystemClock.uptimeMillis()
        if (!hasWaitGenTracking || txState.canAccept(screenContext.inputWaitGeneration, currentAwaiting, nowMs)) {
            if (hasWaitGenTracking && currentAwaiting) {
                txState = txState.markSubmitted(screenContext.inputWaitGeneration, raw, nowMs)
            }
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            userPinnedStageMode = null
            turnStartSerial = maxOf(turnStartSerial, rawLines.lastOrNull()?.serial ?: 0L)
            pollKick++
            wakeChannel.trySend(Unit)
            if (onSubmitRawInput != null) {
                onSubmitRawInput(raw)
            } else {
                onOption(raw)
            }
        }
    }

    val submitOptionWithTurnMark: (String) -> Unit = { value ->
        val nowMs = SystemClock.uptimeMillis()
        if (!hasWaitGenTracking || txState.canAccept(screenContext.inputWaitGeneration, currentAwaiting, nowMs)) {
            if (hasWaitGenTracking && currentAwaiting) {
                txState = txState.markSubmitted(screenContext.inputWaitGeneration, value, nowMs)
            }
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            userPinnedStageMode = null
            turnStartSerial = maxOf(turnStartSerial, rawLines.lastOrNull()?.serial ?: 0L)
            pollKick++
            wakeChannel.trySend(Unit)
            onOption(value)
        }
    }
    // 状态窗内目标切换 / 面板开关不重置剧情回合锚点，避免切人后「剧情 · 对话」变空
    val submitStatusOption: (String) -> Unit = { value ->
        val nowMs = SystemClock.uptimeMillis()
        if (!hasWaitGenTracking || txState.canAccept(screenContext.inputWaitGeneration, currentAwaiting, nowMs)) {
            if (hasWaitGenTracking && currentAwaiting) {
                txState = txState.markSubmitted(screenContext.inputWaitGeneration, value, nowMs)
            }
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            pollKick++
            wakeChannel.trySend(Unit)
            onOption(value)
        }
    }
    val continueWithTurnMark: () -> Unit = {
        val nowMs = SystemClock.uptimeMillis()
        if (!hasWaitGenTracking || txState.canAccept(screenContext.inputWaitGeneration, currentAwaiting, nowMs)) {
            if (hasWaitGenTracking && currentAwaiting) {
                txState = txState.markSubmitted(screenContext.inputWaitGeneration, null, nowMs)
            }
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            userPinnedStageMode = null
            turnStartSerial = maxOf(turnStartSerial, rawLines.lastOrNull()?.serial ?: 0L)
            pollKick++
            wakeChannel.trySend(Unit)
            onContinue()
        }
    }
    val quickMacroWithTurnMark: (RailOptionRules.QuickMacro) -> Unit = { macro ->
        val nowMs = SystemClock.uptimeMillis()
        if (!hasWaitGenTracking || txState.canAccept(screenContext.inputWaitGeneration, currentAwaiting, nowMs)) {
            if (hasWaitGenTracking && currentAwaiting) {
                txState = txState.markSubmitted(screenContext.inputWaitGeneration, null, nowMs)
            }
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            userPinnedStageMode = null
            turnStartSerial = maxOf(turnStartSerial, rawLines.lastOrNull()?.serial ?: 0L)
            pollKick++
            wakeChannel.trySend(Unit)
            onQuickMacro(macro)
        }
    }

    val renderUtilityActions: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? =
        if (!isPortrait) {
            {
                UtilityHeaderIconButton(
                    icon = SglIconKind.AUTO,
                    active = autoAdvance,
                    contentDescription = if (autoAdvance) copy.autoToggleOn else copy.autoToggleOff,
                    onClick = { autoAdvance = !autoAdvance },
                )
                if (onOrientationLock != null) {
                    UtilityHeaderIconButton(
                        icon = SglIconKind.LOCK,
                        active = orientationLocked,
                        contentDescription = "方向锁",
                        onClick = onOrientationLock,
                    )
                }
                if (onToggleSkip != null) {
                    UtilityHeaderIconButton(
                        icon = SglIconKind.SKIP,
                        active = skipping,
                        contentDescription = "快进",
                        onClick = onToggleSkip,
                    )
                }
                if (onOpenInput != null) {
                    UtilityHeaderIconButton(
                        icon = SglIconKind.KEYBOARD,
                        active = false,
                        contentDescription = "键盘输入",
                        onClick = onOpenInput,
                    )
                }
                if (onSettings != null) {
                    UtilityHeaderIconButton(
                        icon = SglIconKind.SETTINGS,
                        active = false,
                        contentDescription = "设置",
                        onClick = onSettings,
                    )
                }
            }
        } else {
            null
        }

    val showStatusWindow = remember(snapshot, routed.statusOptions, characterPortraits) {
        snapshot.characterStatus.hasAnyData ||
            routed.statusOptions.isNotEmpty() ||
            characterPortraits.isNotEmpty()
    }
    val systemNotices = remember(snapshot) { snapshot.systemNoticeLines }

    var dialogueExpanded by remember { mutableStateOf(true) }
    var dialogueMaximized by remember { mutableStateOf(true) }
    var dialogueMaximizedBeforeMap by remember { mutableStateOf<Boolean?>(null) }
    val isSelectingMap = hasActiveMap && stageMode == StageDisplayMode.MAP
    LaunchedEffect(isSelectingMap) {
        if (isSelectingMap) {
            if (dialogueMaximizedBeforeMap == null) {
                dialogueMaximizedBeforeMap = dialogueMaximized
            }
            dialogueMaximized = false
        } else {
            val saved = dialogueMaximizedBeforeMap
            if (saved != null) {
                dialogueMaximized = saved
                dialogueMaximizedBeforeMap = null
            }
        }
    }
    var historyOpen by remember { mutableStateOf(false) }
    var systemExpanded by remember { mutableStateOf(false) }
    var choicesExpanded by remember { mutableStateOf(true) }

    val autoStoryChars = remember(snapshot.storyLines, turnStartSerial) {
        computeTurnWindow(snapshot.storyLines, turnStartSerial).currentTurnLines.sumOf {
            (it.dialogueBody ?: it.plainText).length
        }
    }
    // 智能自动推进：仅在纯 WAIT/PRINTW（无选项、非 FORCEWAIT、非快进、非日志/画布）按阅读字数自动继续
    LaunchedEffect(
        autoAdvance,
        skipping,
        currentAwaiting,
        awaitingAnyKey,
        screenContext.stopsSkip,
        routed.actionOptions.size,
        screenContext.inputWaitGeneration,
        isTransactionBusy,
        historyOpen,
        stageMode,
        snapshot.storyLines.lastOrNull()?.serial,
    ) {
        if (historyOpen || stageMode == StageDisplayMode.CANVAS || isTransactionBusy) {
            return@LaunchedEffect
        }
        val delayMs = AutoAdvancePolicy.computeDelayMs(
            enabled = autoAdvance,
            skipping = skipping,
            isAwaiting = currentAwaiting,
            awaitingAnyKey = awaitingAnyKey,
            stopsSkip = screenContext.stopsSkip,
            optionCount = routed.actionOptions.size,
            storyCharCount = autoStoryChars,
        ) ?: return@LaunchedEffect
        delay(delayMs)
        continueWithTurnMark()
    }

    val handleSelectOption: (ConsoleOption) -> Unit = { opt ->
        submitOptionWithTurnMark(opt.submitValue)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SglPalette.Backdrop)
            .padding(
                start = 0.dp,
                top = topPadding,
                end = endPadding,
                bottom = 0.dp,
            ),
    ) {
        if (isPortrait) {
            PortraitModernLayout(
                snapshot = snapshot,
                routed = routed,
                hasActiveMap = hasActiveMap,
                showStatusWindow = showStatusWindow,
                bannerSprites = bannerSprites,
                characterPortraits = characterPortraits,
                consoleView = consoleView,
                frameRevision = screenContext.frameRevision,
                spriteDecodeTick = screenContext.spriteDecodeTick,
                stageMode = stageMode,
                onSelectStageMode = handleSelectStageMode,
                systemNotices = systemNotices,
                pinnedValues = pinnedValues,
                quickMacros = quickMacros,
                copy = copy,
                turnStartSerial = turnStartSerial,
                refreshMode = refreshMode,
                skipping = skipping,
                autoAdvance = autoAdvance,
                onToggleAutoAdvance = { autoAdvance = !autoAdvance },
                awaitingAnyKey = awaitingAnyKey,
                isAwaiting = currentAwaiting,
                txState = txState,
                isTransactionBusy = isTransactionBusy,
                inFlightOptionValue = inFlightOptionValue,
                showBusyIndicator = showBusyIndicator,
                currentLocationId = screenContext.vmState?.locationId,
                dialogueExpanded = dialogueExpanded,
                dialogueMaximized = dialogueMaximized,
                historyOpen = historyOpen,
                onToggleDialogue = { dialogueExpanded = !dialogueExpanded },
                onToggleDialogueMax = { dialogueMaximized = !dialogueMaximized },
                onToggleHistory = { historyOpen = !historyOpen },
                systemExpanded = systemExpanded,
                onToggleSystem = { systemExpanded = !systemExpanded },
                choicesExpanded = choicesExpanded,
                onToggleChoices = { choicesExpanded = !choicesExpanded },
                onCycleRefreshMode = cycleRefreshMode,
                onForwardCanvasTap = { nx, ny ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    turnStartSerial = maxOf(turnStartSerial, rawLines.lastOrNull()?.serial ?: 0L)
                    onForwardCanvasTap(nx, ny)
                },
                onOption = submitOptionWithTurnMark,
                onSelectOption = handleSelectOption,
                onSubmitRawInput = submitRawInputWithTurnMark,
                onStatusOption = submitStatusOption,
                onVmMutation = handleVmMutation,
                onSelectTargetCharacter = handleSelectTargetCharacter,
                vmMutationVersion = screenContext.vmMutationVersion,
                onContinue = continueWithTurnMark,
                onExitTextZone = onExitTextZone,
                onPinOption = onPinOption,
                onUnpinOption = onUnpinOption,
                onHideOption = onHideOption,
                onQuickMacrosChanged = { next -> onQuickMacrosChanged?.invoke(next) },
                onFilterStateChanged = { onFilterStateChanged?.invoke() },
                trailingUtilityActions = renderUtilityActions,
            )
        } else {
            LandscapeModernLayout(
                snapshot = snapshot,
                routed = routed,
                hasActiveMap = hasActiveMap,
                showStatusWindow = showStatusWindow,
                bannerSprites = bannerSprites,
                characterPortraits = characterPortraits,
                consoleView = consoleView,
                frameRevision = screenContext.frameRevision,
                spriteDecodeTick = screenContext.spriteDecodeTick,
                stageMode = stageMode,
                onSelectStageMode = handleSelectStageMode,
                systemNotices = systemNotices,
                pinnedValues = pinnedValues,
                quickMacros = quickMacros,
                copy = copy,
                turnStartSerial = turnStartSerial,
                refreshMode = refreshMode,
                skipping = skipping,
                autoAdvance = autoAdvance,
                onToggleAutoAdvance = { autoAdvance = !autoAdvance },
                awaitingAnyKey = awaitingAnyKey,
                isAwaiting = currentAwaiting,
                txState = txState,
                isTransactionBusy = isTransactionBusy,
                inFlightOptionValue = inFlightOptionValue,
                showBusyIndicator = showBusyIndicator,
                currentLocationId = screenContext.vmState?.locationId,
                dialogueExpanded = dialogueExpanded,
                dialogueMaximized = dialogueMaximized,
                historyOpen = historyOpen,
                onToggleDialogue = { dialogueExpanded = !dialogueExpanded },
                onToggleDialogueMax = { dialogueMaximized = !dialogueMaximized },
                onToggleHistory = { historyOpen = !historyOpen },
                systemExpanded = systemExpanded,
                onToggleSystem = { systemExpanded = !systemExpanded },
                onCycleRefreshMode = cycleRefreshMode,
                onForwardCanvasTap = { nx, ny ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    turnStartSerial = maxOf(turnStartSerial, rawLines.lastOrNull()?.serial ?: 0L)
                    onForwardCanvasTap(nx, ny)
                },
                onOption = submitOptionWithTurnMark,
                onSelectOption = handleSelectOption,
                onSubmitRawInput = submitRawInputWithTurnMark,
                onStatusOption = submitStatusOption,
                onVmMutation = handleVmMutation,
                onSelectTargetCharacter = handleSelectTargetCharacter,
                vmMutationVersion = screenContext.vmMutationVersion,
                onContinue = continueWithTurnMark,
                onExitTextZone = onExitTextZone,
                onPinOption = onPinOption,
                onUnpinOption = onUnpinOption,
                onHideOption = onHideOption,
                onQuickMacrosChanged = { next -> onQuickMacrosChanged?.invoke(next) },
                onFilterStateChanged = { onFilterStateChanged?.invoke() },
                trailingUtilityActions = renderUtilityActions,
            )
        }

        // 全高侧滑式剧情日志抽屉（覆盖于主舞台之上，阅读长篇口上/历史记录不拥挤）
        HistoryLogDrawerOverlay(
            visible = historyOpen,
            storyLines = snapshot.storyLines,
            copy = copy,
            widthFraction = if (isPortrait) 0.92f else 0.58f,
            onDismiss = { historyOpen = false },
        )
    }
}

@Composable
private fun LandscapeModernLayout(
    snapshot: TextZoneSnapshot,
    routed: RoutedOptions,
    hasActiveMap: Boolean,
    showStatusWindow: Boolean,
    bannerSprites: List<VisibleSpriteCard>,
    characterPortraits: List<VisibleSpriteCard>,
    consoleView: CanvasConsoleView?,
    frameRevision: Long,
    spriteDecodeTick: Long,
    stageMode: StageDisplayMode,
    onSelectStageMode: (StageDisplayMode) -> Unit,
    systemNotices: List<ZoneLine>,
    pinnedValues: List<String>,
    quickMacros: List<RailOptionRules.QuickMacro>,
    copy: TextZoneCopy,
    turnStartSerial: Long,
    refreshMode: TextRefreshMode,
    skipping: Boolean,
    autoAdvance: Boolean,
    onToggleAutoAdvance: () -> Unit,
    awaitingAnyKey: Boolean,
    isAwaiting: Boolean,
    txState: InputTransactionState,
    isTransactionBusy: Boolean,
    inFlightOptionValue: String?,
    showBusyIndicator: Boolean,
    currentLocationId: Int? = null,
    dialogueExpanded: Boolean,
    dialogueMaximized: Boolean,
    historyOpen: Boolean,
    onToggleDialogue: () -> Unit,
    onToggleDialogueMax: () -> Unit,
    onToggleHistory: () -> Unit,
    systemExpanded: Boolean,
    onToggleSystem: () -> Unit,
    onCycleRefreshMode: () -> Unit,
    onForwardCanvasTap: (Float, Float) -> Unit,
    onOption: (String) -> Unit,
    onSelectOption: (ConsoleOption) -> Unit,
    onSubmitRawInput: (String) -> Unit,
    onStatusOption: (String) -> Unit = onOption,
    onVmMutation: (VmMutation) -> Unit = {},
    onSelectTargetCharacter: ((Int) -> Unit)? = null,
    vmMutationVersion: Long = 0L,
    onContinue: () -> Unit,
    onExitTextZone: () -> Unit,
    onPinOption: (ConsoleOption) -> Unit,
    onUnpinOption: (ConsoleOption) -> Unit,
    onHideOption: (ConsoleOption) -> Unit,
    onQuickMacrosChanged: (List<RailOptionRules.QuickMacro>) -> Unit,
    onFilterStateChanged: () -> Unit,
    trailingUtilityActions: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? = null,
) {
    val hasErrorNotice = remember(systemNotices) { systemNotices.any { it.isError } }
    Row(modifier = Modifier.fillMaxSize()) {
        // 左列（58% 宽）：上方为「状态 | 地图 | 画面」主舞台，左下角停靠「系统通知」
        Column(
            modifier = Modifier
                .weight(LANDSCAPE_PRIMARY_WEIGHT)
                .fillMaxHeight(),
        ) {
            if (showStatusWindow) {
                PrimaryStatusStageCard(
                    snapshot = snapshot,
                    routed = routed,
                    hasActiveMap = hasActiveMap,
                    characterPortraits = characterPortraits,
                    consoleView = consoleView,
                    frameRevision = frameRevision,
                    spriteDecodeTick = spriteDecodeTick,
                    stageMode = stageMode,
                    onSelectStageMode = onSelectStageMode,
                    copy = copy,
                    currentLocationId = currentLocationId,
                    onForwardCanvasTap = onForwardCanvasTap,
                    onOption = onStatusOption,
                    onMapOption = onOption,
                    onVmMutation = onVmMutation,
                    onSelectTargetCharacter = onSelectTargetCharacter,
                    vmMutationVersion = vmMutationVersion,
                    onExitTextZone = onExitTextZone,
                    trailingUtilityActions = trailingUtilityActions,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            } else {
                StoryAndMapStageCard(
                    storyLines = snapshot.storyLines,
                    mapLines = snapshot.mapLines,
                    mapOptions = routed.mapOptions,
                    mapToolbarOptions = routed.mapToolbarOptions,
                    allActionOptions = routed.actionOptions,
                    currentLocationId = currentLocationId,
                    roomDirectory = snapshot.characterStatus.roomDirectory,
                    hasActiveMap = hasActiveMap,
                    timeText = snapshot.characterStatus.timeText,
                    temporaryStatusText = snapshot.temporaryStatusText,
                    bannerSprites = bannerSprites,
                    consoleView = consoleView,
                    frameRevision = frameRevision,
                    spriteDecodeTick = spriteDecodeTick,
                    stageMode = stageMode,
                    onSelectStageMode = onSelectStageMode,
                    turnStartSerial = turnStartSerial,
                    refreshMode = refreshMode,
                    skipping = skipping,
                    autoAdvance = autoAdvance,
                    onToggleAutoAdvance = onToggleAutoAdvance,
                    awaitingAnyKey = awaitingAnyKey,
                    copy = copy,
                    historyOpen = historyOpen,
                    onToggleHistory = onToggleHistory,
                    onCycleRefreshMode = onCycleRefreshMode,
                    onForwardCanvasTap = onForwardCanvasTap,
                    onOption = onOption,
                    onContinue = onContinue,
                    onExitTextZone = onExitTextZone,
                    trailingUtilityActions = trailingUtilityActions,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            }

            if (systemNotices.isNotEmpty()) {
                HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)
                SystemFeedCard(
                    lines = systemNotices,
                    copy = copy,
                    expanded = systemExpanded || hasErrorNotice,
                    onToggleExpanded = onToggleSystem,
                    maxBodyHeight = 76.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(0.5.dp)
                .background(SglPalette.BorderSubtle),
        )

        Column(
            modifier = Modifier
                .weight(LANDSCAPE_SIDE_WEIGHT)
                .fillMaxHeight(),
        ) {
            // 右上角：极简文学排版「剧情 · 对话」窗（占 34%，可放大至 56% 或折叠）
            if (showStatusWindow) {
                StoryAndMapStageCard(
                    storyLines = snapshot.storyLines,
                    mapLines = snapshot.mapLines,
                    mapOptions = routed.mapOptions,
                    mapToolbarOptions = routed.mapToolbarOptions,
                    hasActiveMap = false,
                    timeText = snapshot.characterStatus.timeText,
                    temporaryStatusText = snapshot.temporaryStatusText,
                    bannerSprites = emptyList(),
                    consoleView = consoleView,
                    frameRevision = frameRevision,
                    spriteDecodeTick = spriteDecodeTick,
                    stageMode = StageDisplayMode.STORY,
                    onSelectStageMode = {},
                    turnStartSerial = turnStartSerial,
                    refreshMode = refreshMode,
                    skipping = skipping,
                    autoAdvance = autoAdvance,
                    onToggleAutoAdvance = onToggleAutoAdvance,
                    awaitingAnyKey = awaitingAnyKey,
                    copy = copy,
                    historyOpen = historyOpen,
                    onToggleHistory = onToggleHistory,
                    onCycleRefreshMode = onCycleRefreshMode,
                    onForwardCanvasTap = onForwardCanvasTap,
                    onOption = onOption,
                    onContinue = onContinue,
                    onExitTextZone = onExitTextZone,
                    dockedDialogueOnly = true,
                    showAutoInDockedHeader = false,
                    expanded = dialogueExpanded,
                    maximized = dialogueMaximized,
                    onToggleExpanded = onToggleDialogue,
                    onToggleMaximized = onToggleDialogueMax,
                    modifier = when {
                        dialogueExpanded && dialogueMaximized -> Modifier.weight(0.56f).fillMaxWidth()
                        dialogueExpanded -> Modifier.weight(0.34f).fillMaxWidth()
                        else -> Modifier.fillMaxWidth()
                    },
                )
                HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)
            }

            // 右下角：完整独立右侧菜单（分类 / 检索 / 直输± / 置顶 / 隐藏恢复 / 快捷宏编辑器 / 1..4列 / 单 Canvas 调色板）
            IndependentRightMenu(
                options = routed.actionOptions,
                actionTabs = routed.actionTabs,
                pinnedValues = pinnedValues,
                quickMacros = quickMacros,
                awaitingAnyKey = awaitingAnyKey,
                isAwaiting = isAwaiting,
                txState = txState,
                isTransactionBusy = isTransactionBusy,
                inFlightOptionValue = inFlightOptionValue,
                showBusyIndicator = showBusyIndicator,
                copy = copy,
                onSelectOption = onSelectOption,
                onContinueAnyKey = onContinue,
                onSubmitRawInput = onSubmitRawInput,
                onPinOption = onPinOption,
                onUnpinOption = onUnpinOption,
                onHideOption = onHideOption,
                onQuickMacrosChanged = onQuickMacrosChanged,
                onFilterStateChanged = onFilterStateChanged,
                modifier = Modifier
                    .weight(
                        when {
                            showStatusWindow && dialogueExpanded && dialogueMaximized -> 0.44f
                            showStatusWindow && dialogueExpanded -> 0.66f
                            else -> 1f
                        },
                    )
                    .fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PortraitModernLayout(
    snapshot: TextZoneSnapshot,
    routed: RoutedOptions,
    hasActiveMap: Boolean,
    showStatusWindow: Boolean,
    bannerSprites: List<VisibleSpriteCard>,
    characterPortraits: List<VisibleSpriteCard>,
    consoleView: CanvasConsoleView?,
    frameRevision: Long,
    spriteDecodeTick: Long,
    stageMode: StageDisplayMode,
    onSelectStageMode: (StageDisplayMode) -> Unit,
    systemNotices: List<ZoneLine>,
    pinnedValues: List<String>,
    quickMacros: List<RailOptionRules.QuickMacro>,
    copy: TextZoneCopy,
    turnStartSerial: Long,
    refreshMode: TextRefreshMode,
    skipping: Boolean,
    autoAdvance: Boolean,
    onToggleAutoAdvance: () -> Unit,
    awaitingAnyKey: Boolean,
    isAwaiting: Boolean,
    txState: InputTransactionState,
    isTransactionBusy: Boolean,
    inFlightOptionValue: String?,
    showBusyIndicator: Boolean,
    currentLocationId: Int? = null,
    dialogueExpanded: Boolean,
    dialogueMaximized: Boolean,
    historyOpen: Boolean,
    onToggleDialogue: () -> Unit,
    onToggleDialogueMax: () -> Unit,
    onToggleHistory: () -> Unit,
    systemExpanded: Boolean,
    onToggleSystem: () -> Unit,
    choicesExpanded: Boolean,
    onToggleChoices: () -> Unit,
    onCycleRefreshMode: () -> Unit,
    onForwardCanvasTap: (Float, Float) -> Unit,
    onOption: (String) -> Unit,
    onSelectOption: (ConsoleOption) -> Unit,
    onSubmitRawInput: (String) -> Unit,
    onStatusOption: (String) -> Unit = onOption,
    onVmMutation: (VmMutation) -> Unit = {},
    onSelectTargetCharacter: ((Int) -> Unit)? = null,
    vmMutationVersion: Long = 0L,
    onContinue: () -> Unit,
    onExitTextZone: () -> Unit,
    onPinOption: (ConsoleOption) -> Unit,
    onUnpinOption: (ConsoleOption) -> Unit,
    onHideOption: (ConsoleOption) -> Unit,
    onQuickMacrosChanged: (List<RailOptionRules.QuickMacro>) -> Unit,
    onFilterStateChanged: () -> Unit,
    trailingUtilityActions: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? = null,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (showStatusWindow) {
            PrimaryStatusStageCard(
                snapshot = snapshot,
                routed = routed,
                hasActiveMap = hasActiveMap,
                characterPortraits = characterPortraits,
                consoleView = consoleView,
                frameRevision = frameRevision,
                spriteDecodeTick = spriteDecodeTick,
                stageMode = stageMode,
                onSelectStageMode = onSelectStageMode,
                copy = copy,
                currentLocationId = currentLocationId,
                onForwardCanvasTap = onForwardCanvasTap,
                onOption = onStatusOption,
                onMapOption = onOption,
                onVmMutation = onVmMutation,
                onSelectTargetCharacter = onSelectTargetCharacter,
                vmMutationVersion = vmMutationVersion,
                onExitTextZone = onExitTextZone,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
            HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)
            StoryAndMapStageCard(
                storyLines = snapshot.storyLines,
                mapLines = snapshot.mapLines,
                mapOptions = routed.mapOptions,
                mapToolbarOptions = routed.mapToolbarOptions,
                hasActiveMap = false,
                timeText = snapshot.characterStatus.timeText,
                temporaryStatusText = snapshot.temporaryStatusText,
                bannerSprites = emptyList(),
                consoleView = consoleView,
                frameRevision = frameRevision,
                spriteDecodeTick = spriteDecodeTick,
                stageMode = StageDisplayMode.STORY,
                onSelectStageMode = {},
                turnStartSerial = turnStartSerial,
                refreshMode = refreshMode,
                skipping = skipping,
                autoAdvance = autoAdvance,
                onToggleAutoAdvance = onToggleAutoAdvance,
                awaitingAnyKey = awaitingAnyKey,
                copy = copy,
                historyOpen = historyOpen,
                onToggleHistory = onToggleHistory,
                onCycleRefreshMode = onCycleRefreshMode,
                onForwardCanvasTap = onForwardCanvasTap,
                onOption = onOption,
                onContinue = onContinue,
                onExitTextZone = onExitTextZone,
                dockedDialogueOnly = true,
                expanded = dialogueExpanded,
                maximized = dialogueMaximized,
                onToggleExpanded = onToggleDialogue,
                onToggleMaximized = onToggleDialogueMax,
                modifier = when {
                    dialogueExpanded && dialogueMaximized -> Modifier.weight(0.55f).fillMaxWidth()
                    dialogueExpanded -> Modifier.height(144.dp).fillMaxWidth()
                    else -> Modifier.fillMaxWidth()
                },
            )
        } else {
            StoryAndMapStageCard(
                storyLines = snapshot.storyLines,
                mapLines = snapshot.mapLines,
                mapOptions = routed.mapOptions,
                mapToolbarOptions = routed.mapToolbarOptions,
                allActionOptions = routed.actionOptions,
                currentLocationId = currentLocationId,
                roomDirectory = snapshot.characterStatus.roomDirectory,
                hasActiveMap = hasActiveMap,
                timeText = snapshot.characterStatus.timeText,
                temporaryStatusText = snapshot.temporaryStatusText,
                bannerSprites = bannerSprites,
                consoleView = consoleView,
                frameRevision = frameRevision,
                spriteDecodeTick = spriteDecodeTick,
                stageMode = stageMode,
                onSelectStageMode = onSelectStageMode,
                turnStartSerial = turnStartSerial,
                refreshMode = refreshMode,
                skipping = skipping,
                autoAdvance = autoAdvance,
                onToggleAutoAdvance = onToggleAutoAdvance,
                awaitingAnyKey = awaitingAnyKey,
                copy = copy,
                historyOpen = historyOpen,
                onToggleHistory = onToggleHistory,
                onCycleRefreshMode = onCycleRefreshMode,
                onForwardCanvasTap = onForwardCanvasTap,
                onOption = onOption,
                onContinue = onContinue,
                onExitTextZone = onExitTextZone,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        }

        if (systemNotices.any { it.isError }) {
            HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)
            SystemFeedCard(
                lines = systemNotices,
                copy = copy,
                expanded = systemExpanded || true,
                onToggleExpanded = onToggleSystem,
                maxBodyHeight = 72.dp,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (routed.actionOptions.isNotEmpty() || quickMacros.isNotEmpty() || awaitingAnyKey) {
            HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)
            if (choicesExpanded) {
                IndependentRightMenu(
                    options = routed.actionOptions,
                    actionTabs = routed.actionTabs,
                    pinnedValues = pinnedValues,
                    quickMacros = quickMacros,
                    awaitingAnyKey = awaitingAnyKey,
                    isAwaiting = isAwaiting,
                    txState = txState,
                    isTransactionBusy = isTransactionBusy,
                    inFlightOptionValue = inFlightOptionValue,
                    showBusyIndicator = showBusyIndicator,
                    copy = copy,
                    onSelectOption = onSelectOption,
                    onContinueAnyKey = onContinue,
                    onSubmitRawInput = onSubmitRawInput,
                    onPinOption = onPinOption,
                    onUnpinOption = onUnpinOption,
                    onHideOption = onHideOption,
                    onQuickMacrosChanged = onQuickMacrosChanged,
                    onFilterStateChanged = onFilterStateChanged,
                    modifier = Modifier
                        .weight(if (showStatusWindow) 0.70f else 0.50f)
                        .fillMaxWidth(),
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .background(SglPalette.HeaderBg)
                        .clickable(onClick = onToggleChoices)
                        .padding(horizontal = 8.dp),
                ) {
                    Text(
                        text = copy.choicesTitle,
                        color = SglPalette.InkSecondary,
                        fontSize = 9.5.sp,
                    )
                    CollapseButton(
                        expanded = false,
                        expandA11y = copy.expandZoneA11y,
                        collapseA11y = copy.collapseZoneA11y,
                        onClick = onToggleChoices,
                    )
                }
            }
        }
    }
}

/**
 * 左侧主舞台（「状态 | 地图 | 画面」多模态主看点容器）：
 * - 默认呈现宽裕的 [CharacterStatusWindow]（主舞台 3 列能力速览 + 双段数值条 + 周围人物 + 立绘 + 状态控制）；
 * - 当进入真地图或用户手动切换时，原位切换为 2D 彩色地图或底层原画交互视窗。
 */
@Composable
private fun PrimaryStatusStageCard(
    snapshot: TextZoneSnapshot,
    routed: RoutedOptions,
    hasActiveMap: Boolean,
    characterPortraits: List<VisibleSpriteCard>,
    consoleView: CanvasConsoleView?,
    frameRevision: Long,
    spriteDecodeTick: Long,
    stageMode: StageDisplayMode,
    onSelectStageMode: (StageDisplayMode) -> Unit,
    copy: TextZoneCopy,
    currentLocationId: Int? = null,
    onForwardCanvasTap: (Float, Float) -> Unit,
    onOption: (String) -> Unit,
    onMapOption: (String) -> Unit = onOption,
    onVmMutation: (VmMutation) -> Unit = {},
    onSelectTargetCharacter: ((Int) -> Unit)? = null,
    vmMutationVersion: Long = 0L,
    onExitTextZone: () -> Unit,
    trailingUtilityActions: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val renderStageTabs: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        StageModeTab(
            text = copy.stageTabStatus,
            icon = null,
            selected = stageMode == StageDisplayMode.STORY,
            onClick = { onSelectStageMode(StageDisplayMode.STORY) },
        )
        if (hasActiveMap) {
            StageModeTab(
                text = copy.stageTabMap,
                icon = null,
                selected = stageMode == StageDisplayMode.MAP,
                onClick = { onSelectStageMode(StageDisplayMode.MAP) },
            )
        }
        if (consoleView != null) {
            StageModeTab(
                text = copy.stageTabCanvas,
                icon = null,
                selected = stageMode == StageDisplayMode.CANVAS,
                onClick = { onSelectStageMode(StageDisplayMode.CANVAS) },
            )
        }
    }

    when {
        stageMode == StageDisplayMode.MAP && hasActiveMap -> {
            Column(
                modifier = modifier
                    .background(SglPalette.Surface)
                    .clip(CARD_SHAPE),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .background(SglPalette.HeaderBg)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    renderStageTabs()
                    Spacer(modifier = Modifier.weight(1f))
                    trailingUtilityActions?.invoke(this)
                    HeaderPill(
                        text = copy.switchToCanvas,
                        accent = SglPalette.InkMuted,
                        onClick = onExitTextZone,
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)
                InteractiveColoredMapViewport(
                    mapLines = snapshot.mapLines,
                    mapOptions = routed.mapOptions,
                    mapToolbarOptions = routed.mapToolbarOptions,
                    allActionOptions = routed.actionOptions,
                    recentStoryLines = snapshot.storyLines,
                    currentLocationId = currentLocationId,
                    roomDirectory = snapshot.characterStatus.roomDirectory,
                    copy = copy,
                    canSwitchLiveCanvas = consoleView != null,
                    onBackToStory = { onSelectStageMode(StageDisplayMode.STORY) },
                    onSwitchLiveCanvas = { onSelectStageMode(StageDisplayMode.CANVAS) },
                    onOption = onMapOption,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            }
        }
        stageMode == StageDisplayMode.CANVAS && consoleView != null -> {
            Column(
                modifier = modifier
                    .background(SglPalette.Surface)
                    .clip(CARD_SHAPE),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .background(SglPalette.HeaderBg)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    renderStageTabs()
                    Spacer(modifier = Modifier.weight(1f))
                    trailingUtilityActions?.invoke(this)
                    HeaderPill(
                        text = copy.switchToCanvas,
                        accent = SglPalette.InkMuted,
                        onClick = onExitTextZone,
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)
                LiveEngineCanvasStage(
                    consoleView = consoleView,
                    frameRevision = frameRevision,
                    copy = copy,
                    onForwardCanvasTap = onForwardCanvasTap,
                    spriteDecodeTick = spriteDecodeTick,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            }
        }
        else -> {
            CharacterStatusWindow(
                characterStatus = snapshot.characterStatus,
                rawStatusLines = snapshot.statusLines,
                deltaLines = snapshot.deltaLines,
                statusOptions = routed.statusOptions,
                portraits = characterPortraits,
                consoleView = consoleView,
                frameRevision = frameRevision,
                spriteDecodeTick = spriteDecodeTick,
                copy = copy,
                expanded = true,
                maximized = false,
                onToggleExpanded = {},
                onToggleMaximized = {},
                onOption = onOption,
                onVmMutation = onVmMutation,
                onSelectTargetCharacter = onSelectTargetCharacter,
                vmMutationVersion = vmMutationVersion,
                isPrimaryStage = true,
                stageTabsHeader = renderStageTabs,
                trailingUtilityActions = trailingUtilityActions,
                onExitTextZone = onExitTextZone,
                modifier = modifier,
            )
        }
    }
}

private data class TurnWindow(
    val previousTurnPreview: List<ZoneLine>,
    val currentTurnLines: List<ZoneLine>,
    val hasOlderHistory: Boolean,
)

private fun computeTurnWindow(
    storyLines: List<ZoneLine>,
    turnStartSerial: Long,
): TurnWindow {
    if (storyLines.isEmpty()) {
        return TurnWindow(emptyList(), emptyList(), hasOlderHistory = false)
    }

    val splitIndex: Int = if (turnStartSerial > 0L) {
        val firstAfter = storyLines.indexOfFirst { it.serial > turnStartSerial }
        val hasNonEmptyAfter = firstAfter >= 0 &&
            (firstAfter until storyLines.size).any { storyLines[it].plainText.isNotEmpty() }
        if (hasNonEmptyAfter) {
            firstAfter
        } else {
            findFallbackCurrentTurnStart(storyLines, FALLBACK_CURRENT_TURN_LINES)
        }
    } else {
        findFallbackCurrentTurnStart(storyLines, FALLBACK_CURRENT_TURN_LINES)
    }

    val older = if (splitIndex > 0) storyLines.subList(0, splitIndex) else emptyList()
    val current = storyLines.subList(splitIndex, storyLines.size).dropWhile { it.plainText.isEmpty() }
    val prevPreview = older.filter { it.plainText.isNotEmpty() }.takeLast(PREVIOUS_TURN_PREVIEW_LINES)
    val hasOlder = older.any { it.plainText.isNotEmpty() }
    return TurnWindow(
        previousTurnPreview = prevPreview,
        currentTurnLines = current,
        hasOlderHistory = hasOlder,
    )
}

private fun findFallbackCurrentTurnStart(
    storyLines: List<ZoneLine>,
    maxNonEmptyLines: Int,
): Int {
    var nonEmptySeen = 0
    for (i in storyLines.lastIndex downTo 0) {
        if (storyLines[i].plainText.isNotEmpty()) {
            nonEmptySeen++
            if (nonEmptySeen >= maxNonEmptyLines) {
                return i
            }
        }
    }
    return 0
}

/**
 * 左栏多模态主舞台：
 * - [StageDisplayMode.STORY]：回合聚焦视觉小说舞台 + 时段天光洗色 + 侧滑剧情日志抽屉
 * - [StageDisplayMode.MAP]：2D 彩色交互式地图 + 区域切换与直达栏
 * - [StageDisplayMode.CANVAS]：引擎原画等比交互视窗
 */
@Composable
private fun StoryAndMapStageCard(
    storyLines: List<ZoneLine>,
    mapLines: List<ZoneLine>,
    mapOptions: List<ConsoleOption>,
    mapToolbarOptions: List<ConsoleOption>,
    hasActiveMap: Boolean,
    timeText: String?,
    temporaryStatusText: String?,
    bannerSprites: List<VisibleSpriteCard>,
    consoleView: CanvasConsoleView?,
    frameRevision: Long,
    spriteDecodeTick: Long,
    stageMode: StageDisplayMode,
    onSelectStageMode: (StageDisplayMode) -> Unit,
    turnStartSerial: Long,
    refreshMode: TextRefreshMode,
    skipping: Boolean,
    autoAdvance: Boolean = false,
    onToggleAutoAdvance: () -> Unit = {},
    awaitingAnyKey: Boolean,
    copy: TextZoneCopy,
    historyOpen: Boolean,
    onToggleHistory: () -> Unit,
    onCycleRefreshMode: () -> Unit,
    onForwardCanvasTap: (Float, Float) -> Unit,
    onOption: (String) -> Unit,
    onContinue: () -> Unit,
    onExitTextZone: () -> Unit,
    dockedDialogueOnly: Boolean = false,
    showAutoInDockedHeader: Boolean = true,
    expanded: Boolean = true,
    maximized: Boolean = false,
    onToggleExpanded: () -> Unit = {},
    onToggleMaximized: () -> Unit = {},
    allActionOptions: List<ConsoleOption> = emptyList(),
    currentLocationId: Int? = null,
    roomDirectory: List<VmRoomOccupancy> = emptyList(),
    trailingUtilityActions: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    val turnWindow = remember(storyLines, turnStartSerial) {
        computeTurnWindow(storyLines, turnStartSerial)
    }
    val currentTurnLines = turnWindow.currentTurnLines
    val previousTurnPreview = turnWindow.previousTurnPreview

    val currentFullText = remember(currentTurnLines) {
        buildString {
            for (line in currentTurnLines) {
                append(line.dialogueBody ?: line.plainText)
                append('\n')
            }
        }
    }
    val currentTurnChars = remember(currentTurnLines) {
        var total = 0
        for (line in currentTurnLines) {
            total += (line.dialogueBody ?: line.plainText).length
        }
        total
    }

    val effectiveMode = if (skipping) TextRefreshMode.INSTANT else refreshMode
    var revealedChars by remember { mutableIntStateOf(currentTurnChars) }
    var lastTurnContentSignature by remember { mutableStateOf("") }

    // Content-stable anti-reset typewriter driver
    LaunchedEffect(currentFullText, effectiveMode) {
        if (effectiveMode != TextRefreshMode.TYPEWRITER || currentTurnChars == 0) {
            revealedChars = currentTurnChars
            lastTurnContentSignature = currentFullText
            return@LaunchedEffect
        }
        val prev = lastTurnContentSignature
        val startFrom = when {
            prev.isEmpty() -> currentTurnChars
            currentFullText == prev -> currentTurnChars
            currentFullText.startsWith(prev) -> revealedChars.coerceAtMost(currentTurnChars)
            else -> 0
        }
        lastTurnContentSignature = currentFullText
        if (startFrom >= currentTurnChars) {
            revealedChars = currentTurnChars
            return@LaunchedEffect
        }
        var cursor = startFrom
        revealedChars = cursor
        while (cursor < currentTurnChars) {
            delay(TYPEWRITER_TICK_MS)
            cursor = (cursor + TYPEWRITER_CHARS_PER_TICK).coerceAtMost(currentTurnChars)
            revealedChars = cursor
        }
    }

    val isTyping = stageMode == StageDisplayMode.STORY &&
        effectiveMode == TextRefreshMode.TYPEWRITER &&
        revealedChars < currentTurnChars

    val hasPrevDivider = previousTurnPreview.isNotEmpty() && currentTurnLines.isNotEmpty()
    val bannerItemCount = if (consoleView != null) bannerSprites.size else 0
    val totalStageItems = bannerItemCount +
        previousTurnPreview.size +
        (if (hasPrevDivider) 1 else 0) +
        currentTurnLines.size

    val nearBottom by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            if (total <= 0) {
                true
            } else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= total - 1 - AUTO_SCROLL_TAIL_TOLERANCE
            }
        }
    }
    val latestStorySerial = storyLines.lastOrNull()?.serial ?: 0L
    val turnContentHash = currentFullText.hashCode()

    // 新剧情/新回合到达时始终自动贴底展示最新一句（修复短回合被旧行遮挡或增长超过3行时停止自动滚底的问题）
    LaunchedEffect(latestStorySerial, turnContentHash, totalStageItems) {
        if (totalStageItems <= 0) return@LaunchedEffect
        val targetIndex = totalStageItems - 1
        listState.scrollToItem(targetIndex, scrollOffset = Int.MAX_VALUE / 2)
    }

    val showJumpLatest = stageMode == StageDisplayMode.STORY && totalStageItems > 0 && !nearBottom

    val handleStageTap = {
        if (isTyping) {
            revealedChars = currentTurnChars
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        } else if (awaitingAnyKey) {
            onContinue()
        }
    }

    val washColor = remember(timeText) { timeOfDayWashColor(timeText) }

    Column(
        modifier = modifier
            .background(SglPalette.Surface)
            .clip(CARD_SHAPE),
    ) {
        // Minimalist Obsidian Stage Header Bar (28dp, no box clutter)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .background(SglPalette.HeaderBg)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (dockedDialogueOnly) {
                Text(
                    text = copy.storyTitle,
                    color = SglPalette.InkSecondary,
                    fontSize = 9.5.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.weight(1f))
                if (showJumpLatest) {
                    HeaderPill(
                        text = copy.jumpToLatest,
                        accent = SglPalette.Gold,
                        onClick = {
                            if (totalStageItems > 0) {
                                scope.launch { listState.scrollToItem(totalStageItems - 1, scrollOffset = Int.MAX_VALUE / 2) }
                            }
                        },
                    )
                }
                if (showAutoInDockedHeader) {
                    HeaderPill(
                        text = if (autoAdvance) copy.autoToggleOn else copy.autoToggleOff,
                        accent = if (autoAdvance) SglPalette.Gold else SglPalette.InkSecondary,
                        icon = SglIconKind.AUTO,
                        active = autoAdvance,
                        onClick = onToggleAutoAdvance,
                    )
                }
                HeaderPill(
                    text = copy.historyLogTab,
                    accent = if (historyOpen) SglPalette.Gold else SglPalette.InkSecondary,
                    icon = SglIconKind.HISTORY,
                    active = historyOpen,
                    showDot = turnWindow.hasOlderHistory && !historyOpen,
                    onClick = onToggleHistory,
                )
                HeaderPill(
                    text = copy.refreshLabel(refreshMode),
                    accent = SglPalette.InkSecondary,
                    icon = SglIconKind.REFRESH,
                    onClick = onCycleRefreshMode,
                )
                if (expanded) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .background(if (maximized) SglPalette.GoldBg else Color.Transparent, PILL_SHAPE)
                            .clip(PILL_SHAPE)
                            .clickable(role = Role.Button, onClick = onToggleMaximized)
                            .padding(horizontal = 4.5.dp, vertical = 2.5.dp),
                    ) {
                        SglIcon(
                            kind = if (maximized) SglIconKind.ZOOM_OUT else SglIconKind.ZOOM_IN,
                            tint = if (maximized) SglPalette.Gold else SglPalette.InkSecondary,
                            size = 10.5.dp,
                        )
                    }
                }
                CollapseButton(
                    expanded = expanded,
                    expandA11y = copy.expandZoneA11y,
                    collapseA11y = copy.collapseZoneA11y,
                    onClick = onToggleExpanded,
                )
            } else {
                StageModeTab(
                    text = copy.stageTabStory,
                    icon = null,
                    selected = stageMode == StageDisplayMode.STORY,
                    onClick = { onSelectStageMode(StageDisplayMode.STORY) },
                )
                if (hasActiveMap) {
                    StageModeTab(
                        text = copy.stageTabMap,
                        icon = null,
                        selected = stageMode == StageDisplayMode.MAP,
                        onClick = { onSelectStageMode(StageDisplayMode.MAP) },
                    )
                }
                if (consoleView != null) {
                    StageModeTab(
                        text = copy.stageTabCanvas,
                        icon = null,
                        selected = stageMode == StageDisplayMode.CANVAS,
                        onClick = { onSelectStageMode(StageDisplayMode.CANVAS) },
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                if (showJumpLatest) {
                    HeaderPill(
                        text = copy.jumpToLatest,
                        accent = SglPalette.Gold,
                        onClick = {
                            if (totalStageItems > 0) {
                                scope.launch { listState.animateScrollToItem(totalStageItems - 1) }
                            }
                        },
                    )
                }
                if (stageMode == StageDisplayMode.STORY) {
                    HeaderPill(
                        text = copy.historyLogTab,
                        accent = if (historyOpen) SglPalette.Gold else SglPalette.InkSecondary,
                        icon = SglIconKind.HISTORY,
                        active = historyOpen,
                        showDot = turnWindow.hasOlderHistory && !historyOpen,
                        onClick = onToggleHistory,
                    )
                    HeaderPill(
                        text = copy.refreshLabel(refreshMode),
                        accent = SglPalette.InkSecondary,
                        icon = SglIconKind.REFRESH,
                        onClick = onCycleRefreshMode,
                    )
                }
                trailingUtilityActions?.invoke(this)
                HeaderPill(
                    text = copy.switchToCanvas,
                    accent = SglPalette.InkMuted,
                    onClick = onExitTextZone,
                )
            }
        }

        if (dockedDialogueOnly && !expanded) {
            val latestSummary = currentTurnLines.lastOrNull { it.plainText.isNotBlank() }?.plainText
            if (!latestSummary.isNullOrBlank()) {
                HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)
                Text(
                    text = latestSummary,
                    color = SglPalette.InkSecondary,
                    fontSize = 9.sp,
                    lineHeight = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onToggleExpanded)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            return@Column
        }

        HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)

        // Main Stage Viewport + Slide-Out History Log Drawer Overlay
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when {
                stageMode == StageDisplayMode.CANVAS && consoleView != null -> {
                    LiveEngineCanvasStage(
                        consoleView = consoleView,
                        frameRevision = frameRevision,
                        copy = copy,
                        onForwardCanvasTap = onForwardCanvasTap,
                        spriteDecodeTick = spriteDecodeTick,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                stageMode == StageDisplayMode.MAP && hasActiveMap -> {
                    InteractiveColoredMapViewport(
                        mapLines = mapLines,
                        mapOptions = mapOptions,
                        mapToolbarOptions = mapToolbarOptions,
                        allActionOptions = allActionOptions,
                        recentStoryLines = storyLines,
                        currentLocationId = currentLocationId,
                        roomDirectory = roomDirectory,
                        copy = copy,
                        canSwitchLiveCanvas = consoleView != null,
                        onBackToStory = { onSelectStageMode(StageDisplayMode.STORY) },
                        onSwitchLiveCanvas = { onSelectStageMode(StageDisplayMode.CANVAS) },
                        onOption = onOption,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(SglPalette.Surface)
                            .then(
                                if (isTyping || awaitingAnyKey) {
                                    Modifier.clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = handleStageTap,
                                    )
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        // Atmospheric Time-of-Day Stage Wash
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp)
                                .align(Alignment.TopCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(washColor, Color.Transparent),
                                    ),
                                ),
                        )

                        if (currentTurnLines.isEmpty() && previousTurnPreview.isEmpty() && bannerSprites.isEmpty()) {
                            ZoneEmptyHint(copy.storyEmpty)
                        } else {
                            val charLimits = remember(currentTurnLines, revealedChars, effectiveMode) {
                                computeLineCharLimits(currentTurnLines, newTurnIndex = 0, revealedChars = revealedChars, mode = effectiveMode)
                            }
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    horizontal = if (dockedDialogueOnly) 6.dp else 8.dp,
                                    vertical = if (dockedDialogueOnly) 3.5.dp else 6.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(if (dockedDialogueOnly) 1.5.dp else 2.5.dp),
                            ) {
                                // Wide Title / Event CG Banners
                                if (consoleView != null && bannerSprites.isNotEmpty()) {
                                    itemsIndexed(
                                        items = bannerSprites,
                                        key = { idx, card -> "banner-$idx-${card.id}" },
                                    ) { _, card ->
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(
                                                    (card.widthPx / card.heightPx.coerceAtLeast(1f))
                                                        .coerceIn(1.6f, 4.2f),
                                                )
                                                .background(SglPalette.Recessed, RoundedCornerShape(2.dp))
                                                .clip(RoundedCornerShape(2.dp))
                                                .padding(2.dp),
                                        ) {
                                            EngineSpriteCardCanvas(
                                                consoleView = consoleView,
                                                card = card,
                                                frameRevision = frameRevision,
                                                spriteDecodeTick = spriteDecodeTick,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                }

                                // Subtle Previous Turn Context (up to 4 lines at 0.46f alpha)
                                if (previousTurnPreview.isNotEmpty()) {
                                    itemsIndexed(
                                        items = previousTurnPreview,
                                        key = { idx, line -> "prev-$idx-${line.plainText.hashCode()}" },
                                    ) { idx, line ->
                                        ModernStoryRow(
                                            contentKey = "prev-$idx-${line.plainText.hashCode()}",
                                            line = line,
                                            charLimit = -1,
                                            isHistory = true,
                                            animateFade = false,
                                            showCaret = false,
                                        )
                                    }
                                    if (hasPrevDivider) {
                                        item(key = "prev-turn-divider") {
                                            TurnDividerRow(copy.previousTurnLabel)
                                        }
                                    }
                                }

                                // Current Turn Focus (Content-stable keys prevent CLEARLINE replay flicker)
                                currentTurnLines.forEachIndexed { index, line ->
                                    val limit = charLimits[index]
                                    if (limit != 0 || line.plainText.isEmpty()) {
                                        val isActiveTypingLine = isTyping &&
                                            limit > 0 && limit < (line.dialogueBody ?: line.plainText).length
                                        val stableKey = "cur-$index-${line.plainText.hashCode()}"
                                        item(key = stableKey) {
                                            if (line.plainText.isEmpty()) {
                                                Spacer(modifier = Modifier.height(6.dp))
                                            } else {
                                                ModernStoryRow(
                                                    contentKey = stableKey,
                                                    line = line,
                                                    charLimit = limit,
                                                    isHistory = false,
                                                    animateFade = effectiveMode == TextRefreshMode.FADE,
                                                    showCaret = isActiveTypingLine,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Quiet Floating Temporary Status Pill (zero layout jump)
                        if (!temporaryStatusText.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(10.dp)
                                    .background(SglPalette.PillDarkBg, PILL_SHAPE)
                                    .border(1.dp, SglPalette.GoldBorderDim, PILL_SHAPE)
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = temporaryStatusText,
                                    color = SglPalette.Gold,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Signature SGL Gold-Topped Primary CTA（紧凑右上对话窗不重复画底栏，避免遮挡正文且与下方行动区继续按钮重复）
        if ((isTyping || awaitingAnyKey) && !dockedDialogueOnly) {
            SglContinueFooter(
                text = if (isTyping) copy.tapToRevealBanner else copy.continueCtaLabel,
                pulsing = awaitingAnyKey && !isTyping,
                onClick = handleStageTap,
            )
        }
    }
}

@Composable
private fun StageModeTab(
    text: String,
    icon: SglIconKind?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxHeight()
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp),
    ) {
        Spacer(modifier = Modifier.weight(1f))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (icon != null) {
                SglIcon(
                    kind = icon,
                    tint = if (selected) SglPalette.GoldBright else SglPalette.InkSecondary,
                    size = 9.5.dp,
                )
            }
            Text(
                text = text,
                color = if (selected) SglPalette.GoldBright else SglPalette.InkSecondary,
                fontSize = 9.5.sp,
                lineHeight = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        Box(
            modifier = Modifier
                .width(if (selected) 20.dp else 0.dp)
                .height(1.5.dp)
                .background(if (selected) SglPalette.Gold else Color.Transparent),
        )
    }
}

@Composable
private fun UtilityHeaderIconButton(
    icon: SglIconKind,
    active: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .semantics { this.contentDescription = contentDescription }
            .background(if (active) SglPalette.GoldBg else Color.Transparent, PILL_SHAPE)
            .clip(PILL_SHAPE)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.5.dp, vertical = 3.dp),
    ) {
        SglIcon(
            kind = icon,
            tint = if (active) SglPalette.Gold else SglPalette.InkSecondary,
            size = 11.dp,
        )
    }
}

@Composable
private fun HistoryLogDrawerOverlay(
    visible: Boolean,
    storyLines: List<ZoneLine>,
    copy: TextZoneCopy,
    widthFraction: Float = 0.88f,
    onDismiss: () -> Unit,
) {
    var dialogueOnly by remember { mutableStateOf(false) }
    val filteredLines = remember(storyLines, dialogueOnly) {
        storyLines.filter { line ->
            line.plainText.isNotEmpty() && (!dialogueOnly || line.isDialogue)
        }
    }
    val drawerListState = rememberLazyListState()

    LaunchedEffect(visible, dialogueOnly, filteredLines.size) {
        if (visible && filteredLines.isNotEmpty()) {
            drawerListState.scrollToItem(filteredLines.lastIndex)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(animationSpec = tween(180)),
            exit = fadeOut(animationSpec = tween(160)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x8C080A0F))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally(animationSpec = tween(220, easing = FastOutSlowInEasing)) { -it } +
                fadeIn(animationSpec = tween(180)),
            exit = slideOutHorizontally(animationSpec = tween(180, easing = FastOutSlowInEasing)) { -it } +
                fadeOut(animationSpec = tween(150)),
            modifier = Modifier.align(Alignment.CenterStart),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(widthFraction)
                    .background(SglPalette.SurfaceElevated)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                // Drawer Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SglPalette.HeaderBg)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SglIcon(
                        kind = SglIconKind.HISTORY,
                        tint = SglPalette.Gold,
                        size = 14.dp,
                    )
                    Text(
                        text = copy.historyLogTitle,
                        color = SglPalette.Ink,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    HistoryFilterChip(
                        text = copy.historyFilterAll,
                        selected = !dialogueOnly,
                        onClick = { dialogueOnly = false },
                    )
                    HistoryFilterChip(
                        text = copy.historyFilterDialogue,
                        selected = dialogueOnly,
                        onClick = { dialogueOnly = true },
                    )
                    HeaderPill(
                        text = copy.closeLabel,
                        accent = SglPalette.InkSecondary,
                        icon = SglIconKind.CLOSE,
                        onClick = onDismiss,
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = SglPalette.BorderSubtle)

                if (filteredLines.isEmpty()) {
                    ZoneEmptyHint(copy.storyEmpty)
                } else {
                    LazyColumn(
                        state = drawerListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(
                            items = filteredLines,
                            key = { idx, line -> "hist-$idx-${line.serial}" },
                        ) { _, line ->
                            HistoryLogRow(line = line)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryFilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Text(
        text = text,
        color = if (selected) SglPalette.GoldBright else SglPalette.InkSecondary,
        fontSize = 10.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = 1,
        modifier = Modifier
            .background(
                if (selected) SglPalette.GoldBg else Color.Transparent,
                PILL_SHAPE,
            )
            .clip(PILL_SHAPE)
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

@Composable
private fun HistoryLogRow(line: ZoneLine) {
    val accentColor = remember(line.speaker, line.spans) {
        if (line.speaker != null) {
            speakerAccentColor(line.speaker)
        } else {
            line.spans.firstOrNull { it.colorRgb != DEFAULT_CONSOLE_RGB && it.colorRgb != 0 }
                ?.let { readableColorOnDark(it.colorRgb, SglPalette.Gold, it.isError) }
                ?: SglPalette.Gold
        }
    }

    if (line.isDialogue) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawRect(
                        color = accentColor,
                        topLeft = Offset.Zero,
                        size = Size(1.5.dp.toPx(), size.height),
                    )
                }
                .padding(start = 10.dp, end = 6.dp, top = 3.dp, bottom = 3.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            line.speaker?.let { speaker ->
                Text(
                    text = speaker,
                    color = accentColor,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
            val body = line.dialogueBody ?: line.plainText
            val styled = remember(line.spans, body, line.speaker) {
                if (line.speaker != null) {
                    AnnotatedString(body, SpanStyle(color = SglPalette.Ink))
                } else {
                    buildStyledAnnotatedString(line.spans, body, fallback = SglPalette.Ink)
                }
            }
            Text(
                text = styled,
                fontSize = 13.5.sp,
                lineHeight = 21.sp,
            )
        }
    } else {
        val styled = remember(line.spans, line.plainText) {
            buildStyledAnnotatedString(
                line.spans,
                line.plainText,
                fallback = if (line.isHeading) SglPalette.Gold else SglPalette.InkSecondary,
            )
        }
        Text(
            text = styled,
            fontSize = if (line.isHeading) 13.5.sp else 13.sp,
            fontWeight = if (line.isHeading) FontWeight.SemiBold else FontWeight.Normal,
            lineHeight = 20.sp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
        )
    }
}

/**
 * 2D 彩色交互式地图视口（`StageDisplayMode.MAP`）：
 * - 使用 APK 随包 `Sarasa Mono SC` 严格 1:2 半角/全角等宽字族，保住 128 列地图框线与 `<shape>` 色块对齐；
 * - 支持字号缩放、区域据点切换条、直接点地图格跳转、底部区域直达与返回剧情/切换原画地图。
 */
@Composable
private fun InteractiveColoredMapViewport(
    mapLines: List<ZoneLine>,
    mapOptions: List<ConsoleOption>,
    mapToolbarOptions: List<ConsoleOption>,
    copy: TextZoneCopy,
    canSwitchLiveCanvas: Boolean,
    onBackToStory: () -> Unit,
    onSwitchLiveCanvas: () -> Unit,
    onOption: (String) -> Unit,
    modifier: Modifier = Modifier,
    roomDirectory: List<VmRoomOccupancy> = emptyList(),
    allActionOptions: List<ConsoleOption> = emptyList(),
    recentStoryLines: List<ZoneLine> = emptyList(),
    currentLocationId: Int? = null,
) {
    val context = LocalContext.current
    val mapFontFamily = remember(context) {
        runCatching {
            val assetPath = BundledFontFamilies.resolve(null).asset
            FontFamily(Typeface.createFromAsset(context.assets, assetPath))
        }.getOrDefault(FontFamily.Monospace)
    }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var showBuiltinAscii by remember { mutableStateOf(false) }
    val hScroll = rememberScrollState()
    val fontSizeSp = (11f * zoomScale).coerceIn(7.5f, 18f)
    val illustratedMap = remember(mapLines, mapOptions, allActionOptions, recentStoryLines, currentLocationId, roomDirectory) {
        IllustratedMapCatalog.resolve(
            mapLines = mapLines,
            mapOptions = mapOptions,
            actionOptions = allActionOptions,
            currentLocationId = currentLocationId,
            roomDirectory = roomDirectory,
            recentStoryLines = recentStoryLines,
        )
    }
    val showingIllustrated = illustratedMap != null && !showBuiltinAscii

    Column(modifier = modifier.background(SglPalette.Backdrop)) {
        // Obsidian Map Zoom & Navigation Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SglPalette.HeaderBg)
                .padding(horizontal = 8.dp, vertical = 2.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            MapIconControlButton(
                icon = SglIconKind.ZOOM_OUT,
                description = "Zoom out",
                onClick = { zoomScale = (zoomScale - 0.15f).coerceAtLeast(0.65f) },
            )
            Text(
                text = "${(zoomScale * 100).toInt()}%",
                color = SglPalette.Gold,
                fontSize = 9.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
            )
            MapIconControlButton(
                icon = SglIconKind.ZOOM_IN,
                description = "Zoom in",
                onClick = { zoomScale = (zoomScale + 0.15f).coerceAtMost(2.2f) },
            )
            if (zoomScale != 1f) {
                HeaderPill(
                    text = "1:1",
                    accent = SglPalette.InkMuted,
                    onClick = { zoomScale = 1f },
                )
            }
            if (illustratedMap != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(start = 4.dp, end = 2.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(SglPalette.Gold),
                    )
                    Text(
                        text = illustratedMap.def.title,
                        color = SglPalette.GoldBright,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
                HeaderPill(
                    text = if (!showBuiltinAscii) "绘卷" else "原版字符",
                    accent = if (!showBuiltinAscii) SglPalette.Gold else SglPalette.InkSecondary,
                    onClick = {
                        showBuiltinAscii = !showBuiltinAscii
                        zoomScale = 1f
                    },
                )
                if (illustratedMap.pins.none { it.isCurrentRoom } && currentLocationId != null && currentLocationId > 0) {
                    val currentRoomLabel = remember(currentLocationId, roomDirectory, allActionOptions) {
                        IllustratedMapCatalog.resolveRoomName(
                            roomId = currentLocationId,
                            roomDirectory = roomDirectory,
                            allOptions = allActionOptions,
                            preferredMap = null,
                        ) ?: "#$currentLocationId"
                    }
                    val shortRoomLabel = remember(currentRoomLabel) {
                        val trimmed = if (currentRoomLabel.length > 8) {
                            currentRoomLabel.substringAfterLast('·').ifBlank { currentRoomLabel }
                        } else {
                            currentRoomLabel
                        }
                        if (trimmed.length > 8) trimmed.take(8) + "…" else trimmed
                    }
                    HeaderPill(
                        text = "所在: $shortRoomLabel",
                        accent = SglPalette.InkMuted,
                        onClick = {},
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            HeaderPill(
                text = copy.backToStoryLabel,
                accent = SglPalette.Gold,
                onClick = onBackToStory,
            )
            if (canSwitchLiveCanvas) {
                HeaderPill(
                    text = copy.mapOpenLiveCanvas,
                    accent = SglPalette.CanvasAccent,
                    icon = SglIconKind.CANVAS,
                    onClick = onSwitchLiveCanvas,
                )
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)

        // Illustrated Interactive Map (preferred), clean placeholder when built-in map is OFF,
        // or opt-in 2D Colored ASCII Map fallback only when explicitly toggled.
        // Float map region/preview switcher pills inside the top-left corner vignette to maximize map height.
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (showingIllustrated) {
                IllustratedGameMapViewport(
                    resolved = illustratedMap!!,
                    zoomScale = zoomScale,
                    onZoomChange = { next -> zoomScale = next },
                    onOption = onOption,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (!showBuiltinAscii) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(SglPalette.Backdrop)
                        .padding(horizontal = 24.dp),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "当前区域绘卷补全中 · 请直接点击下方据点或右侧选项移动",
                            color = SglPalette.InkSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 17.sp,
                        )
                        HeaderPill(
                            text = "临时查看原版字符地图",
                            accent = SglPalette.Gold,
                            onClick = { showBuiltinAscii = true },
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(SglPalette.Backdrop)
                        .horizontalScroll(hScroll),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    itemsIndexed(
                        items = mapLines,
                        key = { idx, line -> "map-row-$idx-${line.plainText.hashCode()}" },
                    ) { _, line ->
                        val annotated = remember(line.spans, line.plainText) {
                            buildInteractiveMapAnnotatedString(line.spans, line.plainText)
                        }
                        @Suppress("DEPRECATION")
                        ClickableText(
                            text = annotated,
                            style = TextStyle(
                                fontFamily = mapFontFamily,
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * 1.18f).sp,
                                color = SglPalette.Ink,
                            ),
                            softWrap = false,
                            onClick = { offset ->
                                annotated.getStringAnnotations(MAP_BUTTON_TAG, offset, offset)
                                    .firstOrNull()
                                    ?.let { hit -> onOption(hit.item) }
                            },
                        )
                    }
                }
            }

            if (mapToolbarOptions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(horizontal = 6.dp, vertical = 5.dp)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    mapToolbarOptions.forEach { tabOpt ->
                        val rawLabel = tabOpt.label.ifBlank { tabOpt.submitValue }
                        val clean = TextZoneOptionRouter.normalizeOptionLabel(rawLabel).ifEmpty { rawLabel }
                        val tabColor = tabOpt.colorRgb
                            ?.let { readableColorOnDark(it, SglPalette.GoldBright, isError = false, minLuma = 0.58f) }
                            ?: SglPalette.GoldBright
                        Text(
                            text = clean,
                            color = tabColor,
                            fontSize = 9.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier
                                .background(Color(0xDE101014), PILL_SHAPE)
                                .border(0.65.dp, SglPalette.GoldMuted.copy(alpha = 0.7f), PILL_SHAPE)
                                .clip(PILL_SHAPE)
                                .clickable { onOption(tabOpt.submitValue) }
                                .padding(horizontal = 7.dp, vertical = 2.5.dp),
                        )
                    }
                }
            }
        }

        // 人物分布信息已直接叠绘于绘卷地图各房间锚点上，地图页隐藏底部独立条以留出最大画面空间

        // Compact Single-Row Quick Room Jump Bar
        if (mapOptions.isNotEmpty()) {
            HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SglPalette.HeaderBg)
                    .padding(horizontal = 6.dp, vertical = 2.5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                ) {
                    SglIcon(
                        kind = SglIconKind.MAP,
                        tint = SglPalette.GoldMuted,
                        size = 8.5.dp,
                    )
                    Text(
                        text = "${copy.mapQuickJumpLabel}(${mapOptions.size})",
                        color = SglPalette.GoldMuted,
                        fontSize = 8.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    mapOptions.forEach { roomOpt ->
                        val chipColor = roomOpt.colorRgb
                            ?.let { readableColorOnDark(it, SglPalette.Ink, isError = false) }
                            ?: SglPalette.Ink
                        val rawLabel = roomOpt.label.trim()
                        val roomId = roomOpt.submitValue.toIntOrNull() ?: roomOpt.ordinal
                        val label = if (roomId != null && (rawLabel.isEmpty() || rawLabel.all { it.isDigit() })) {
                            val resolvedName = IllustratedMapCatalog.resolveRoomName(
                                roomId = roomId,
                                roomDirectory = roomDirectory,
                                allOptions = allActionOptions,
                                preferredMap = illustratedMap?.def,
                            )
                            if (resolvedName != null) "$roomId $resolvedName" else roomOpt.label.ifBlank { roomOpt.submitValue }
                        } else {
                            roomOpt.label.ifBlank { roomOpt.submitValue }
                        }
                        Text(
                            text = label,
                            color = chipColor,
                            fontSize = 8.5.sp,
                            lineHeight = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            modifier = Modifier
                                .background(SglPalette.BtnBg, PILL_SHAPE)
                                .clip(PILL_SHAPE)
                                .clickable { onOption(roomOpt.submitValue) }
                                .padding(horizontal = 5.dp, vertical = 1.5.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MapIconControlButton(
    icon: SglIconKind,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .semantics { contentDescription = description }
            .background(SglPalette.BtnBg, PILL_SHAPE)
            .clip(PILL_SHAPE)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 3.dp),
    ) {
        SglIcon(
            kind = icon,
            tint = SglPalette.InkSecondary,
            size = 13.dp,
        )
    }
}

private fun buildInteractiveMapAnnotatedString(
    spans: List<ConsoleStyledSpan>,
    fallbackText: String,
): AnnotatedString {
    if (spans.isEmpty()) return AnnotatedString(fallbackText)
    return buildAnnotatedString {
        for (span in spans) {
            if (span.text.isEmpty()) continue
            val fg = if (span.isShapeBlock) {
                Color(0xFF000000.toInt() or (span.colorRgb and 0xFFFFFF))
            } else {
                readableColorOnDark(span.colorRgb, SglPalette.Ink, span.isError)
            }
            val bg = when {
                span.bgColorRgb != null -> Color(0xFF000000.toInt() or (span.bgColorRgb and 0xFFFFFF))
                span.isButton && !span.isShapeBlock -> SglPalette.GoldBg
                else -> Color.Unspecified
            }
            val start = length
            withStyle(
                SpanStyle(
                    color = fg,
                    background = bg,
                    fontWeight = if (span.isButton || (span.styleMask and STYLE_BOLD) != 0) {
                        FontWeight.Bold
                    } else {
                        FontWeight.Normal
                    },
                    textDecoration = if (span.isButton && !span.isShapeBlock) {
                        TextDecoration.Underline
                    } else {
                        null
                    },
                ),
            ) {
                append(span.text)
            }
            val btnVal = span.buttonValue
            if (span.isButton && !btnVal.isNullOrEmpty()) {
                addStringAnnotation(
                    tag = MAP_BUTTON_TAG,
                    annotation = btnVal,
                    start = start,
                    end = length,
                )
            }
        }
    }
}

/** 计算每一行应展示的字符上限：`-1` 表示完整展示，`0` 表示尚未打到该行，`>0` 表示截断字数。 */
internal fun computeLineCharLimits(
    lines: List<ZoneLine>,
    newTurnIndex: Int,
    revealedChars: Int,
    mode: TextRefreshMode,
): IntArray {
    val result = IntArray(lines.size) { -1 }
    if (mode != TextRefreshMode.TYPEWRITER) return result
    var remaining = revealedChars
    for (i in newTurnIndex until lines.size) {
        val len = (lines[i].dialogueBody ?: lines[i].plainText).length
        if (len == 0) {
            result[i] = -1
            continue
        }
        when {
            remaining <= 0 -> result[i] = 0
            remaining >= len -> {
                result[i] = -1
                remaining -= len
            }
            else -> {
                result[i] = remaining
                remaining = 0
            }
        }
    }
    return result
}

@Composable
private fun TurnDividerRow(label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = 1.dp,
            color = SglPalette.BorderSubtle,
        )
        Text(
            text = "—— $label ——",
            color = SglPalette.GoldMuted,
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = 1.dp,
            color = SglPalette.BorderSubtle,
        )
    }
}

@Composable
private fun ModernStoryRow(
    contentKey: String,
    line: ZoneLine,
    charLimit: Int,
    isHistory: Boolean,
    animateFade: Boolean,
    showCaret: Boolean,
) {
    var appeared by remember(contentKey) { mutableStateOf(!animateFade) }
    LaunchedEffect(contentKey, animateFade) {
        if (animateFade) appeared = true
    }
    val targetAlpha = when {
        !appeared -> 0f
        isHistory -> 0.46f
        else -> 1f
    }
    val animAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(durationMillis = 75, easing = FastOutSlowInEasing),
        label = "story-row-alpha",
    )
    val animOffsetY by animateFloatAsState(
        targetValue = if (appeared) 0f else 3f,
        animationSpec = tween(durationMillis = 75, easing = FastOutSlowInEasing),
        label = "story-row-slide",
    )

    val rowModifier = Modifier
        .fillMaxWidth()
        .graphicsLayer {
            alpha = animAlpha
            translationY = animOffsetY
        }

    when {
        line.isHeading -> {
            val baseAnnotated = remember(contentKey, line.spans, line.plainText) {
                buildStyledAnnotatedString(line.spans, line.plainText, fallback = SglPalette.Gold)
            }
            val shown = sliceAnnotatedString(baseAnnotated, charLimit, showCaret)
            Row(
                modifier = rowModifier.padding(vertical = 2.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(20.dp)
                        .height(1.dp)
                        .background(SglPalette.GoldBorderDim),
                )
                Text(
                    text = shown,
                    color = SglPalette.Gold,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    lineHeight = 12.5.sp,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
                Box(
                    modifier = Modifier
                        .width(20.dp)
                        .height(1.dp)
                        .background(SglPalette.GoldBorderDim),
                )
            }
        }
        line.isDialogue -> {
            val accentColor = remember(line.speaker, line.spans) {
                if (line.speaker != null) {
                    speakerAccentColor(line.speaker)
                } else {
                    line.spans.firstOrNull { it.colorRgb != DEFAULT_CONSOLE_RGB && it.colorRgb != 0 }
                        ?.let { readableColorOnDark(it.colorRgb, SglPalette.Gold, it.isError) }
                        ?: SglPalette.Gold
                }
            }
            val bodyText = line.dialogueBody ?: line.plainText
            val baseAnnotated = remember(contentKey, line.spans, bodyText, line.speaker) {
                if (line.speaker != null) {
                    AnnotatedString(bodyText, SpanStyle(color = SglPalette.Ink))
                } else {
                    buildStyledAnnotatedString(line.spans, bodyText, fallback = SglPalette.Ink)
                }
            }
            val shown = sliceAnnotatedString(baseAnnotated, charLimit, showCaret)

            Column(
                modifier = rowModifier
                    .padding(vertical = 1.5.dp)
                    .drawBehind {
                        drawRect(
                            color = accentColor,
                            topLeft = Offset.Zero,
                            size = Size(1.5.dp.toPx(), size.height),
                        )
                    }
                    .padding(start = 8.dp, end = 4.dp, top = 1.dp, bottom = 1.5.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                line.speaker?.let { speaker ->
                    Text(
                        text = speaker,
                        color = accentColor,
                        fontSize = 9.sp,
                        lineHeight = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = shown,
                    color = SglPalette.Ink,
                    fontSize = 9.5.sp,
                    lineHeight = 13.sp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        else -> {
            val baseAnnotated = remember(contentKey, line.spans, line.plainText) {
                buildStyledAnnotatedString(line.spans, line.plainText, fallback = SglPalette.Ink)
            }
            val shown = sliceAnnotatedString(baseAnnotated, charLimit, showCaret)
            Text(
                text = shown,
                fontSize = 9.5.sp,
                lineHeight = 13.sp,
                modifier = rowModifier.padding(horizontal = 2.dp, vertical = 0.5.dp),
            )
        }
    }
}

private fun sliceAnnotatedString(
    source: AnnotatedString,
    charLimit: Int,
    showCaret: Boolean,
): AnnotatedString {
    val sliced = if (charLimit < 0 || charLimit >= source.length) {
        source
    } else {
        source.subSequence(0, charLimit)
    }
    if (!showCaret) return sliced
    return buildAnnotatedString {
        append(sliced)
        withStyle(SpanStyle(color = SglPalette.Gold)) {
            append("▍")
        }
    }
}

/**
 * Signature SGL Gold-Topped Primary CTA footer (`#272C3E` + `1.5.dp` `#E2B85C` top hairline).
 */
@Composable
private fun SglContinueFooter(
    text: String,
    pulsing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val alpha = if (pulsing) {
        val transition = rememberInfiniteTransition(label = "sgl-continue-pulse")
        transition.animateFloat(
            initialValue = 0.62f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 780, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "sgl-continue-alpha",
        ).value
    } else {
        0.95f
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.5.dp)
                .background(SglPalette.Gold),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (pressed) SglPalette.BtnBgPressed else SglPalette.BtnBg)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                )
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                color = SglPalette.Gold,
                fontSize = 10.5.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.alpha(alpha),
            )
            Spacer(modifier = Modifier.width(5.dp))
            SglIcon(
                kind = SglIconKind.CHEVRON_RIGHT,
                tint = SglPalette.Gold,
                size = 11.5.dp,
                modifier = Modifier.alpha(alpha),
            )
        }
    }
}

@Composable
private fun SystemFeedCard(
    lines: List<ZoneLine>,
    copy: TextZoneCopy,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    maxBodyHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    rememberAutoScrollToLatest(
        listState = listState,
        lastSerial = lines.lastOrNull()?.serial,
        itemCount = lines.size,
        followSignal = lines.size,
    )
    val hasError = remember(lines) { lines.any { it.isError } }
    val latestPreview = lines.lastOrNull()?.plainText.orEmpty()

    Column(
        modifier = modifier
            .background(SglPalette.Surface)
            .clip(CARD_SHAPE),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .background(SglPalette.HeaderBg)
                .clickable(onClick = onToggleExpanded)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .background(
                        if (hasError) Color(0xFFFF7A85) else Color(0xFFF3D58A),
                        CircleShape,
                    ),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = copy.systemTitle,
                color = if (hasError) Color(0xFFFF8A93) else Color(0xFFF3D58A),
                fontSize = 8.5.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            if (!expanded && latestPreview.isNotEmpty()) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = latestPreview,
                    color = if (hasError) Color(0xFFFFB0B6) else Color(0xFFF7E7BD),
                    fontSize = 8.5.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
            CollapseButton(
                expanded = expanded,
                expandA11y = copy.expandZoneA11y,
                collapseA11y = copy.collapseZoneA11y,
                onClick = onToggleExpanded,
            )
        }

        if (expanded) {
            HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxBodyHeight),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.spacedBy(2.5.dp),
            ) {
                itemsIndexed(
                    items = lines.takeLast(32),
                    key = { idx, line -> "sys-$idx-${line.serial}" },
                ) { _, line ->
                    val styled = remember(line.serial, line.spans, line.plainText) {
                        buildStyledAnnotatedString(
                            line.spans,
                            line.plainText,
                            fallback = if (line.isError) Color(0xFFFF8A93) else Color(0xFFF6E7BE),
                            minLuma = 0.62f,
                        )
                    }
                    Text(
                        text = styled,
                        fontSize = 9.sp,
                        lineHeight = 12.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (line.isError) {
                                    Modifier
                                        .background(SglPalette.ErrorBg, RoundedCornerShape(5.dp))
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                } else {
                                    Modifier
                                },
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun ZoneEmptyHint(text: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = SglPalette.InkMuted,
            fontSize = 9.5.sp,
            lineHeight = 12.sp,
        )
    }
}

@Composable
private fun rememberAutoScrollToLatest(
    listState: LazyListState,
    lastSerial: Long?,
    itemCount: Int,
    followSignal: Int,
): Boolean {
    val nearBottom by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            if (total <= 0) {
                true
            } else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= total - 1 - AUTO_SCROLL_TAIL_TOLERANCE
            }
        }
    }
    var initialized by remember { mutableStateOf(false) }

    LaunchedEffect(lastSerial, itemCount, followSignal) {
        if (itemCount <= 0) return@LaunchedEffect
        if (!initialized || nearBottom) {
            listState.scrollToItem(itemCount - 1)
            initialized = true
        }
    }
    return itemCount > 0 && !nearBottom
}
