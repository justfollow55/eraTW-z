package com.eratw.port.android.textzone

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.eratw.port.android.MacroDraft
import com.eratw.port.android.MacroDraftIssue
import com.eratw.port.android.MacroDraftResult
import com.eratw.port.android.RailOptionRules
import com.eratw.port.android.UiPrefs
import com.eratw.port.core.host.ConsoleOption
import com.eratw.port.core.host.paletteSwatchMask

/**
 * 右侧独立菜单的纯 JVM 规则与投影层（零 Android / Compose 依赖，便于独立单测）。
 *
 * 复用仓库既有规则：
 * - [RailOptionRules.filterOptions]：黑名单 + 隐藏无编号（豁免真调色板）；
 * - [RailOptionRules.visiblePinnedOf]：仅显示当前屏真实存在的置顶项；
 * - [RailOptionRules.pinMenuMaskOf]：长按菜单允许置顶任意非色块按钮；
 * - [paletteSwatchMask]：连续 >= 8 枚纯色块自动归并为单 Canvas 调色板行。
 */
internal object IndependentRightMenuLogic {

    const val TAB_ALL_ID = "__all__"

    sealed interface MenuRow {
        val keyId: String

        data class PaletteRow(
            override val keyId: String,
            val options: List<ConsoleOption>,
            val columns: Int,
        ) : MenuRow

        data class ChipsRow(
            override val keyId: String,
            val options: List<ConsoleOption>,
        ) : MenuRow
    }

    data class MenuProjection(
        val tabs: List<ActionCategoryTab>,
        val activeTabId: String,
        val visiblePinned: List<ConsoleOption>,
        val hiddenCount: Int,
        val filteredOptions: List<ConsoleOption>,
        val displayRows: List<MenuRow>,
        val pinMenuMask: BooleanArray,
    )

    fun buildProjection(
        allOptions: List<ConsoleOption>,
        actionTabs: List<ActionCategoryTab>,
        activeTabId: String,
        hiddenLabels: Set<String>,
        hideUnnumbered: Boolean,
        pinnedValues: List<String>,
        searchQuery: String,
        columnsPerRow: Int,
        allTabTitle: String = "全部",
    ): MenuProjection {
        val safeCols = columnsPerRow.coerceIn(1, 4)
        val filtered = RailOptionRules.filterOptions(
            options = allOptions,
            hiddenLabels = hiddenLabels,
            hideUnnumbered = hideUnnumbered,
        )
        val kept = filtered.options
        val keptSet = kept.toSet()

        // 仅当存在 >= 2 个非空分组时展示分类页签（含前置“全部”页签）
        val validTabs = if (actionTabs.size >= 2) {
            actionTabs.mapNotNull { tab ->
                val tabOpts = tab.options.filter { it in keptSet }
                if (tabOpts.isEmpty()) null else tab.copy(options = tabOpts)
            }
        } else {
            emptyList()
        }
        val tabsWithAll = if (validTabs.size >= 2) {
            listOf(ActionCategoryTab(TAB_ALL_ID, allTabTitle, kept)) + validTabs
        } else {
            emptyList()
        }
        val resolvedTabId = if (tabsWithAll.any { it.id == activeTabId }) {
            activeTabId
        } else {
            TAB_ALL_ID
        }

        val tabOptions = if (resolvedTabId == TAB_ALL_ID || tabsWithAll.isEmpty()) {
            kept
        } else {
            tabsWithAll.firstOrNull { it.id == resolvedTabId }?.options ?: kept
        }

        val q = searchQuery.trim()
        val searched = if (q.isEmpty()) {
            tabOptions
        } else {
            val palette = paletteSwatchMask(tabOptions)
            tabOptions.filterIndexed { idx, opt ->
                if (palette[idx]) {
                    false
                } else {
                    opt.label.contains(q, ignoreCase = true) ||
                        opt.submitValue.contains(q, ignoreCase = true)
                }
            }
        }

        val visiblePinned = RailOptionRules.visiblePinnedOf(pinnedValues, allOptions)
        val rows = groupIntoRows(searched, safeCols)
        val pinMask = RailOptionRules.pinMenuMaskOf(allOptions)

        return MenuProjection(
            tabs = tabsWithAll,
            activeTabId = resolvedTabId,
            visiblePinned = visiblePinned,
            hiddenCount = filtered.hiddenCount,
            filteredOptions = searched,
            displayRows = rows,
            pinMenuMask = pinMask,
        )
    }

    fun groupIntoRows(
        options: List<ConsoleOption>,
        columnsPerRow: Int,
        paletteMaxColumns: Int = 16,
    ): List<MenuRow> {
        if (options.isEmpty()) return emptyList()
        val safeCols = columnsPerRow.coerceIn(1, 4)
        val palette = paletteSwatchMask(options)
        val rows = ArrayList<MenuRow>()
        var i = 0
        while (i < options.size) {
            if (palette[i]) {
                val start = i
                while (i < options.size && palette[i] && options[i].lineSerial == options[start].lineSerial) {
                    i++
                }
                val run = options.subList(start, i)
                val cols = if (run.size <= paletteMaxColumns) {
                    run.size.coerceAtLeast(8)
                } else {
                    paletteMaxColumns
                }
                var p = 0
                while (p < run.size) {
                    val end = (p + cols).coerceAtMost(run.size)
                    val slice = run.subList(p, end)
                    rows += MenuRow.PaletteRow(
                        keyId = "pal-${slice.first().lineSerial}-${slice.first().startCol}",
                        options = slice,
                        columns = cols,
                    )
                    p = end
                }
            } else {
                val chunk = ArrayList<ConsoleOption>(safeCols)
                while (i < options.size && !palette[i] && chunk.size < safeCols) {
                    chunk += options[i]
                    i++
                }
                val first = chunk.first()
                rows += MenuRow.ChipsRow(
                    keyId = "ch-${first.lineSerial}-${first.startCol}-${first.submitValue}",
                    options = chunk,
                )
            }
        }
        return rows
    }

    fun formatOrdinalBadge(option: ConsoleOption): String? {
        val ord = option.ordinal ?: return null
        return ord.toString()
    }

    fun cleanChipLabel(option: ConsoleOption): String {
        val raw = option.label.trim()
        return if (raw.isEmpty()) option.submitValue else raw
    }

    fun toggleSignedNumeric(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "-"
        val num = trimmed.toLongOrNull() ?: return raw
        return if (num == 0L) "-0" else (-num).toString()
    }
}

/**
 * 极简风「右侧独立菜单」Composable。
 *
 * 融合原版右侧菜单的全部高价值能力（分类、检索、直输±翻转、置顶、隐藏与恢复、
 * 跨屏快捷宏 + 编辑器、1..4 列切换、单 Canvas 调色板行），同时严格保持
 * 哑光黑纸墨极简风（无多余外框、无彩色药丸堆叠、零 emoji）。
 */
@Composable
internal fun IndependentRightMenu(
    options: List<ConsoleOption>,
    actionTabs: List<ActionCategoryTab>,
    pinnedValues: List<String>,
    quickMacros: List<RailOptionRules.QuickMacro>,
    awaitingAnyKey: Boolean,
    isAwaiting: Boolean,
    txState: InputTransactionState,
    copy: TextZoneCopy,
    onSelectOption: (ConsoleOption) -> Unit,
    onContinueAnyKey: () -> Unit,
    onSubmitRawInput: (String) -> Unit,
    onPinOption: (ConsoleOption) -> Unit,
    onUnpinOption: (ConsoleOption) -> Unit,
    onHideOption: (ConsoleOption) -> Unit,
    onQuickMacrosChanged: (List<RailOptionRules.QuickMacro>) -> Unit,
    onFilterStateChanged: () -> Unit,
    modifier: Modifier = Modifier,
    isTransactionBusy: Boolean = txState.isPending,
    inFlightOptionValue: String? = if (isTransactionBusy) txState.inFlightOptionValue else null,
    showBusyIndicator: Boolean = false,
) {
    val context = LocalContext.current
    var activeTabId by remember { mutableStateOf(IndependentRightMenuLogic.TAB_ALL_ID) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }
    var filterDrawerOpen by remember { mutableStateOf(false) }
    var showMacroBar by remember { mutableStateOf(false) }
    var macroDialogOpen by remember { mutableStateOf(false) }
    var macroDraftSeed by remember { mutableStateOf<RailOptionRules.MacroStep?>(null) }

    // 与 UiPrefs 同步的过滤 / 列数偏好（局部状态镜像，改动后立即重组 + 持久化）
    var filterRevision by remember { mutableIntStateOf(0) }
    var columnsPerRow by remember {
        mutableIntStateOf(UiPrefs.railChipsPerRow(context).coerceIn(1, 4))
    }
    val hiddenLabels = remember(filterRevision) { UiPrefs.railHiddenLabels(context) }
    val hideUnnumbered = remember(filterRevision) { UiPrefs.railHideUnnumbered(context) }

    // 若上一次分类在当前帧已不存在，自动退回“全部”
    val projection = remember(
        options,
        actionTabs,
        activeTabId,
        hiddenLabels,
        hideUnnumbered,
        pinnedValues,
        searchText,
        columnsPerRow,
        copy.tabAll,
    ) {
        IndependentRightMenuLogic.buildProjection(
            allOptions = options,
            actionTabs = actionTabs,
            activeTabId = activeTabId,
            hiddenLabels = hiddenLabels,
            hideUnnumbered = hideUnnumbered,
            pinnedValues = pinnedValues,
            searchQuery = searchText,
            columnsPerRow = columnsPerRow,
            allTabTitle = copy.tabAll,
        )
    }

    LaunchedEffect(projection.activeTabId) {
        if (activeTabId != projection.activeTabId) {
            activeTabId = projection.activeTabId
        }
    }

    val isLocked = isTransactionBusy
    val isBusy = showBusyIndicator && (isLocked || !isAwaiting)
    val pinnedSet = remember(pinnedValues) { pinnedValues.toSet() }
    val pinAllowedValues = remember(options) {
        buildSet {
            val mask = RailOptionRules.pinMenuMaskOf(options)
            for (i in options.indices) {
                if (mask[i]) add(options[i].submitValue)
            }
        }
    }

    val pulseAlpha = if (isBusy) {
        val transition = rememberInfiniteTransition(label = "irmPendingPulse")
        val value by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 560),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "irmPulseAlpha",
        )
        value
    } else {
        1f
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(SglPalette.Surface),
    ) {
        // 1. 极简 26dp 顶栏：左侧下划线分类页签 + 右侧单色功能开关
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .background(SglPalette.HeaderBg)
                .padding(horizontal = 6.dp),
        ) {
            if (projection.tabs.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                ) {
                    projection.tabs.forEach { tab ->
                        val selected = tab.id == projection.activeTabId
                        MenuUnderlineTab(
                            title = tab.title,
                            selected = selected,
                            onClick = { activeTabId = tab.id },
                        )
                    }
                }
            } else {
                Text(
                    text = copy.choicesTitle,
                    color = SglPalette.InkSecondary,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (isBusy) {
                    Text(
                        text = "执行中",
                        color = SglPalette.Gold,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .alpha(pulseAlpha)
                            .padding(end = 3.dp),
                    )
                }

                HeaderPill(
                    text = "",
                    accent = if (searchOpen || searchText.isNotEmpty()) SglPalette.Gold else SglPalette.InkSecondary,
                    icon = SglIconKind.SEARCH,
                    active = searchOpen || searchText.isNotEmpty(),
                    onClick = { searchOpen = !searchOpen },
                )
                HeaderPill(
                    text = if (quickMacros.isNotEmpty()) "${quickMacros.size}" else "",
                    accent = if (showMacroBar || quickMacros.isNotEmpty()) SglPalette.Gold else SglPalette.InkSecondary,
                    icon = SglIconKind.MACRO,
                    active = showMacroBar,
                    onClick = { showMacroBar = !showMacroBar },
                )
                HeaderPill(
                    text = if (projection.hiddenCount > 0) "${projection.hiddenCount}" else "",
                    accent = if (filterDrawerOpen || hideUnnumbered || hiddenLabels.isNotEmpty()) {
                        SglPalette.Gold
                    } else {
                        SglPalette.InkSecondary
                    },
                    icon = SglIconKind.FILTER,
                    active = filterDrawerOpen,
                    onClick = { filterDrawerOpen = !filterDrawerOpen },
                )
                HeaderPill(
                    text = "${columnsPerRow}列",
                    accent = SglPalette.InkSecondary,
                    icon = SglIconKind.GRID,
                    onClick = {
                        val next = if (columnsPerRow >= 4) 1 else columnsPerRow + 1
                        columnsPerRow = next
                        UiPrefs.setRailChipsPerRow(context, next)
                    },
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)

        // 2. 内联检索 & 直输（含 ± 正负翻转）
        AnimatedVisibility(visible = searchOpen) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SglPalette.Recessed)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .weight(1f)
                            .height(26.dp)
                            .clip(CHOICE_SHAPE)
                            .background(SglPalette.Backdrop)
                            .border(0.5.dp, SglPalette.BorderMuted, CHOICE_SHAPE)
                            .padding(horizontal = 6.dp),
                    ) {
                        if (searchText.isEmpty()) {
                            Text(
                                text = "筛选名称 / 输入指令值",
                                color = SglPalette.InkMuted,
                                fontSize = 9.5.sp,
                                maxLines = 1,
                            )
                        }
                        BasicTextField(
                            value = searchText,
                            onValueChange = { searchText = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = SglPalette.Ink,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                            ),
                            cursorBrush = SolidColor(SglPalette.Gold),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (searchText.isNotEmpty()) {
                        MinimalStripAction(
                            label = "±",
                            onClick = {
                                searchText = IndependentRightMenuLogic.toggleSignedNumeric(searchText)
                            },
                        )
                        MinimalStripAction(
                            label = "清空",
                            onClick = { searchText = "" },
                        )
                        MinimalStripAction(
                            label = "提交",
                            accent = SglPalette.Gold,
                            enabled = isAwaiting && !isLocked,
                            onClick = {
                                val raw = searchText.trim()
                                if (raw.isNotEmpty()) {
                                    onSubmitRawInput(raw)
                                    searchText = ""
                                }
                            },
                        )
                    }
                }
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = SglPalette.BorderSubtle,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }

        // 3. 内联过滤 & 已隐藏标签恢复抽屉
        AnimatedVisibility(visible = filterDrawerOpen) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SglPalette.Recessed)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (hideUnnumbered) "隐藏无编号按钮：开" else "隐藏无编号按钮：关",
                        color = if (hideUnnumbered) SglPalette.Gold else SglPalette.InkSecondary,
                        fontSize = 9.5.sp,
                        modifier = Modifier
                            .clip(PILL_SHAPE)
                            .clickable {
                                UiPrefs.setRailHideUnnumbered(context, !hideUnnumbered)
                                filterRevision++
                                onFilterStateChanged()
                            }
                            .padding(vertical = 2.dp, horizontal = 2.dp),
                    )
                    if (hiddenLabels.isNotEmpty()) {
                        Text(
                            text = "全部恢复 (${hiddenLabels.size})",
                            color = SglPalette.Gold,
                            fontSize = 9.5.sp,
                            modifier = Modifier
                                .clip(PILL_SHAPE)
                                .clickable {
                                    UiPrefs.clearRailHiddenLabels(context)
                                    filterRevision++
                                    onFilterStateChanged()
                                }
                                .padding(vertical = 2.dp, horizontal = 4.dp),
                        )
                    }
                }
                if (hiddenLabels.isEmpty()) {
                    Text(
                        text = "长按菜单项可将其隐藏，点击此处可随时恢复。",
                        color = SglPalette.InkMuted,
                        fontSize = 8.5.sp,
                    )
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        hiddenLabels.sorted().forEach { label ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier
                                    .clip(PILL_SHAPE)
                                    .background(SglPalette.BtnBg)
                                    .clickable {
                                        UiPrefs.removeRailHiddenLabel(context, label)
                                        filterRevision++
                                        onFilterStateChanged()
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.5.dp),
                            ) {
                                Text(
                                    text = label,
                                    color = SglPalette.InkSecondary,
                                    fontSize = 8.5.sp,
                                    maxLines = 1,
                                )
                                SglIcon(
                                    kind = SglIconKind.CLOSE,
                                    tint = SglPalette.InkMuted,
                                    size = 8.dp,
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)
            }
        }

        // 4. 跨屏快捷宏栏（展开或有宏时按需显示）
        AnimatedVisibility(visible = showMacroBar) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SglPalette.HeaderBg),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                ) {
                    quickMacros.forEachIndexed { idx, macro ->
                        val label = RailOptionRules.macroLabel(macro)
                        if (label.isEmpty()) return@forEachIndexed
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .clip(CHOICE_SHAPE)
                                .background(SglPalette.GoldBg)
                                .clickable(enabled = isAwaiting && !isLocked) {
                                    val compiled = runCatching { RailOptionRules.macroContent(macro) }.getOrNull()
                                    if (!compiled.isNullOrEmpty()) {
                                        onSubmitRawInput(compiled)
                                    }
                                }
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                        ) {
                            SglIcon(
                                kind = SglIconKind.MACRO,
                                tint = SglPalette.Gold,
                                size = 9.dp,
                            )
                            Text(
                                text = label,
                                color = SglPalette.GoldBright,
                                fontSize = 9.sp,
                                maxLines = 1,
                            )
                            Box(
                                modifier = Modifier
                                    .clickable {
                                        val next = RailOptionRules.removeQuickMacro(quickMacros, idx)
                                        UiPrefs.setQuickMacros(context, next)
                                        onQuickMacrosChanged(next)
                                    }
                                    .padding(start = 2.dp),
                            ) {
                                SglIcon(
                                    kind = SglIconKind.CLOSE,
                                    tint = SglPalette.InkMuted,
                                    size = 8.dp,
                                )
                            }
                        }
                    }
                    MinimalStripAction(
                        label = "+ 新建宏",
                        accent = if (quickMacros.size < RailOptionRules.QUICK_MACRO_CAP) {
                            SglPalette.Gold
                        } else {
                            SglPalette.InkMuted
                        },
                        enabled = quickMacros.size < RailOptionRules.QUICK_MACRO_CAP,
                        onClick = {
                            macroDraftSeed = null
                            macroDialogOpen = true
                        },
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)
            }
        }

        // 5. 常用置顶实时匹配带（仅展示当前屏真实存在的置顶项）
        if (projection.visiblePinned.isNotEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SglPalette.HeaderBg.copy(alpha = 0.7f))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 3.dp),
            ) {
                projection.visiblePinned.forEach { chip ->
                    PinnedMenuChip(
                        option = chip,
                        enabled = isAwaiting && !isLocked,
                        isInFlight = isLocked && inFlightOptionValue == chip.submitValue,
                        pulseAlpha = pulseAlpha,
                        onClick = { onSelectOption(chip) },
                        onLongClickUnpin = { onUnpinOption(chip) },
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)
        }

        // 6. 主命令区（保证全部 LazyColumn key 带索引前缀，杜绝重复 key 崩溃）
        if (projection.displayRows.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
            ) {
                Text(
                    text = if (searchText.isNotBlank()) {
                        "无匹配项，可直接点击「提交」发送输入值"
                    } else {
                        copy.choicesEmpty
                    },
                    color = SglPalette.InkMuted,
                    fontSize = 9.5.sp,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                itemsIndexed(
                    items = projection.displayRows,
                    key = { rowIdx, row -> "irm-row-$rowIdx-${row.keyId}" },
                ) { _, row ->
                    when (row) {
                        is IndependentRightMenuLogic.MenuRow.PaletteRow -> {
                            MinimalPaletteCanvasRow(
                                options = row.options,
                                columns = row.columns,
                                enabled = isAwaiting && !isLocked,
                                onOption = onSelectOption,
                            )
                        }

                        is IndependentRightMenuLogic.MenuRow.ChipsRow -> {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                row.options.forEach { option ->
                                    val isPinned = option.submitValue in pinnedSet
                                    val canPin = option.submitValue in pinAllowedValues
                                    val isInFlight = isLocked && inFlightOptionValue == option.submitValue
                                    MinimalCommandTile(
                                        option = option,
                                        enabled = isAwaiting && !isLocked,
                                        isPinned = isPinned,
                                        canPin = canPin,
                                        isInFlight = isInFlight,
                                        showBusyDim = isBusy,
                                        pulseAlpha = pulseAlpha,
                                        copy = copy,
                                        onClick = { onSelectOption(option) },
                                        onPin = { onPinOption(option) },
                                        onUnpin = { onUnpinOption(option) },
                                        onHide = {
                                            onHideOption(option)
                                            filterRevision++
                                        },
                                        onAddToMacro = {
                                            macroDraftSeed = RailOptionRules.MacroStep(
                                                value = option.submitValue,
                                                label = IndependentRightMenuLogic.cleanChipLabel(option),
                                                times = 1,
                                            )
                                            macroDialogOpen = true
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(columnsPerRow - row.options.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }

        // 7. 底部固定“继续”栏（仅等待任意键时出现）
        if (awaitingAnyKey) {
            HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .background(SglPalette.GoldBg)
                    .clickable(enabled = !isLocked, onClick = onContinueAnyKey)
                    .padding(horizontal = 10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = copy.continueCtaLabel,
                        color = SglPalette.GoldBright,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    SglIcon(
                        kind = SglIconKind.CHEVRON_RIGHT,
                        tint = SglPalette.Gold,
                        size = 11.dp,
                    )
                }
            }
        }
    }

    if (macroDialogOpen) {
        QuickMacroComposerDialog(
            initialStep = macroDraftSeed,
            currentScreenOptions = options.filterNot { it.isColorSwatch },
            onDismiss = {
                macroDialogOpen = false
                macroDraftSeed = null
            },
            onSave = { newMacro ->
                val updated = RailOptionRules.addQuickMacro(quickMacros, newMacro)
                if (updated != null) {
                    UiPrefs.setQuickMacros(context, updated)
                    onQuickMacrosChanged(updated)
                    showMacroBar = true
                }
                macroDialogOpen = false
                macroDraftSeed = null
            },
        )
    }
}

@Composable
private fun MenuUnderlineTab(
    title: String,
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
        Text(
            text = title,
            color = if (selected) SglPalette.GoldBright else SglPalette.InkSecondary,
            fontSize = 9.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
        )
        Spacer(modifier = Modifier.weight(1f))
        Box(
            modifier = Modifier
                .width(if (selected) 18.dp else 0.dp)
                .height(1.5.dp)
                .background(if (selected) SglPalette.Gold else Color.Transparent),
        )
    }
}

@Composable
private fun MinimalStripAction(
    label: String,
    accent: Color = SglPalette.InkSecondary,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(24.dp)
            .clip(PILL_SHAPE)
            .background(if (enabled) SglPalette.BtnBg else SglPalette.BtnBgDisabled)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 7.dp),
    ) {
        Text(
            text = label,
            color = if (enabled) accent else SglPalette.InkDisabled,
            fontSize = 9.sp,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PinnedMenuChip(
    option: ConsoleOption,
    enabled: Boolean,
    isInFlight: Boolean,
    pulseAlpha: Float,
    onClick: () -> Unit,
    onLongClickUnpin: () -> Unit,
) {
    val label = IndependentRightMenuLogic.cleanChipLabel(option)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier
            .clip(CHOICE_SHAPE)
            .background(if (isInFlight) SglPalette.GoldBg else SglPalette.BtnBgAlt)
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = onLongClickUnpin,
            )
            .alpha(if (isInFlight) pulseAlpha else 1f)
            .padding(horizontal = 6.dp, vertical = 2.5.dp),
    ) {
        Box(
            modifier = Modifier
                .width(1.5.dp)
                .height(9.dp)
                .background(SglPalette.Gold),
        )
        Text(
            text = label,
            color = SglPalette.GoldBright,
            fontSize = 9.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 92.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MinimalCommandTile(
    option: ConsoleOption,
    enabled: Boolean,
    isPinned: Boolean,
    canPin: Boolean,
    isInFlight: Boolean,
    showBusyDim: Boolean,
    pulseAlpha: Float,
    copy: TextZoneCopy,
    onClick: () -> Unit,
    onPin: () -> Unit,
    onUnpin: () -> Unit,
    onHide: () -> Unit,
    onAddToMacro: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val ordinalBadge = IndependentRightMenuLogic.formatOrdinalBadge(option)
    val label = IndependentRightMenuLogic.cleanChipLabel(option)
    val hintColor = option.colorRgb?.let { rgb ->
        readableColorOnDark(rgb, SglPalette.Ink, isError = false)
    } ?: SglPalette.Ink

    val bgColor = when {
        isInFlight -> SglPalette.GoldBg
        enabled || !showBusyDim -> SglPalette.BtnBg
        else -> SglPalette.BtnBgDisabled
    }

    Box(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(27.dp)
                .clip(CHOICE_SHAPE)
                .background(bgColor)
                .then(
                    if (isInFlight) Modifier.border(0.75.dp, SglPalette.Gold, CHOICE_SHAPE)
                    else Modifier
                )
                .combinedClickable(
                    enabled = enabled || isInFlight,
                    onClick = { if (enabled) onClick() },
                    onLongClick = { if (!option.isColorSwatch) menuExpanded = true },
                )
                .alpha(
                    when {
                        isInFlight -> if (showBusyDim) pulseAlpha else 1f
                        showBusyDim && !enabled -> 0.78f
                        else -> 1f
                    },
                ),
        ) {
            // 左侧 1.5dp 指示条：提交中 / 已置顶 / 隐式分隔
            Box(
                modifier = Modifier
                    .width(1.5.dp)
                    .fillMaxHeight()
                    .background(
                        when {
                            isInFlight -> SglPalette.Gold
                            isPinned -> SglPalette.GoldMuted
                            else -> Color.Transparent
                        },
                    ),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp),
            ) {
                if (ordinalBadge != null) {
                    Text(
                        text = ordinalBadge,
                        color = if (isInFlight) SglPalette.Gold else SglPalette.InkMuted,
                        fontSize = 8.5.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                    )
                }
                Text(
                    text = label,
                    color = if (enabled || isInFlight || !showBusyDim) hintColor else SglPalette.InkSecondary,
                    fontSize = 9.5.sp,
                    lineHeight = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (isInFlight && showBusyDim) {
                    Text(
                        text = "…",
                        color = SglPalette.Gold,
                        fontSize = 9.sp,
                    )
                }
            }
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            containerColor = SglPalette.SurfaceElevated,
        ) {
            if (canPin) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = if (isPinned) copy.unpinOption else copy.pinOption,
                            color = SglPalette.Ink,
                            fontSize = 11.sp,
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        if (isPinned) onUnpin() else onPin()
                    },
                )
            }
            if (option.label.isNotBlank()) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = copy.hideOption,
                            color = SglPalette.Ink,
                            fontSize = 11.sp,
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onHide()
                    },
                )
            }
            if (RailOptionRules.isMacroValueSubmittable(option.submitValue)) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "加入快捷宏",
                            color = SglPalette.GoldBright,
                            fontSize = 11.sp,
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onAddToMacro()
                    },
                )
            }
        }
    }
}

/**
 * 单 Canvas 调色板行（连续 >= 8 枚纯色块时启用），整屏 128 色只占用极少量渲染节点。
 */
@Composable
private fun MinimalPaletteCanvasRow(
    options: List<ConsoleOption>,
    columns: Int,
    enabled: Boolean,
    onOption: (ConsoleOption) -> Unit,
) {
    val density = LocalDensity.current
    val gapPx = with(density) { 2.dp.toPx() }
    val cornerPx = with(density) { 2.dp.toPx() }
    val strokePx = with(density) { 0.5.dp.toPx() }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .pointerInput(options, columns, enabled, gapPx) {
                if (enabled) {
                    detectTapGestures { at ->
                        val cols = columns.coerceAtLeast(1)
                        val cellW = ((size.width - gapPx * (cols - 1)) / cols).coerceAtLeast(1f)
                        val slot = cellW + gapPx
                        val idx = (at.x / slot).toInt()
                        if (at.x >= 0f && idx in options.indices && at.x <= idx * slot + cellW) {
                            onOption(options[idx])
                        }
                    }
                }
            }
            .semantics {
                contentDescription = "调色板 ${options.size} 色"
                customActions = if (enabled) {
                    options.mapIndexed { idx, opt ->
                        CustomAccessibilityAction(label = "颜色 ${idx + 1}") {
                            onOption(opt)
                            true
                        }
                    }
                } else {
                    emptyList()
                }
            },
    ) {
        val cols = columns.coerceAtLeast(1)
        val cellW = ((size.width - gapPx * (cols - 1)) / cols).coerceAtLeast(1f)
        val radius = CornerRadius(cornerPx, cornerPx)
        options.forEachIndexed { index, opt ->
            val rgb = opt.colorRgb ?: return@forEachIndexed
            val left = index * (cellW + gapPx)
            drawRoundRect(
                color = Color(0xFF000000.toInt() or (rgb and 0xFFFFFF)),
                topLeft = Offset(left, 0f),
                size = Size(cellW, size.height),
                cornerRadius = radius,
            )
            drawRoundRect(
                color = Color(0x44FFFFFF),
                topLeft = Offset(left, 0f),
                size = Size(cellW, size.height),
                cornerRadius = radius,
                style = Stroke(width = strokePx),
            )
        }
    }
}

/**
 * 极简风「快捷宏编辑器」弹窗（复用纯 Kotlin 模型 [MacroDraft] 与 [RailOptionRules]）。
 */
@Composable
private fun QuickMacroComposerDialog(
    initialStep: RailOptionRules.MacroStep?,
    currentScreenOptions: List<ConsoleOption>,
    onDismiss: () -> Unit,
    onSave: (RailOptionRules.QuickMacro) -> Unit,
) {
    var draft by remember(initialStep) {
        mutableStateOf(
            if (initialStep != null) {
                MacroDraft(steps = listOf(initialStep))
            } else {
                MacroDraft()
            },
        )
    }
    var issueMessage by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(CHOICE_SHAPE)
                .background(SglPalette.SurfaceElevated)
                .border(0.5.dp, SglPalette.BorderMuted, CHOICE_SHAPE)
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "新建快捷宏",
                    color = SglPalette.GoldBright,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "预计 ${draft.previewSegmentCount()} 段 / 上限 ${RailOptionRules.MACRO_SEGMENT_CAP}",
                    color = SglPalette.InkMuted,
                    fontSize = 8.5.sp,
                )
            }

            // 已添加步骤
            if (draft.steps.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    draft.steps.forEachIndexed { idx, step ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(SglPalette.Recessed)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = "${idx + 1}. ${step.label.ifBlank { step.value }}",
                                color = SglPalette.Ink,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            MinimalStripAction(
                                label = "−",
                                enabled = step.times > 1,
                                onClick = { draft = draft.updateStepTimes(idx, step.times - 1) },
                            )
                            Text(
                                text = "×${step.times}",
                                color = SglPalette.Gold,
                                fontSize = 9.5.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                            MinimalStripAction(
                                label = "+",
                                enabled = step.times < RailOptionRules.MACRO_TIMES_MAX,
                                onClick = { draft = draft.updateStepTimes(idx, step.times + 1) },
                            )
                            MinimalStripAction(
                                label = "删",
                                onClick = { draft = draft.removeStep(idx) },
                            )
                        }
                    }
                }
            }

            // 当前屏候选快捷加入
            if (!draft.stepQuotaFull && currentScreenOptions.isNotEmpty()) {
                Text(
                    text = "点选当前屏指令加入步骤：",
                    color = SglPalette.InkSecondary,
                    fontSize = 9.sp,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    currentScreenOptions.take(24).forEach { opt ->
                        if (!RailOptionRules.isMacroValueSubmittable(opt.submitValue)) return@forEach
                        val label = IndependentRightMenuLogic.cleanChipLabel(opt)
                        Box(
                            modifier = Modifier
                                .clip(PILL_SHAPE)
                                .background(SglPalette.BtnBg)
                                .clickable {
                                    draft = draft.addStep(opt.submitValue, label, 1)
                                    issueMessage = null
                                }
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = label,
                                color = SglPalette.Ink,
                                fontSize = 9.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // 手填一步 + 整组重复
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .weight(1f)
                        .height(26.dp)
                        .background(SglPalette.Backdrop)
                        .border(0.5.dp, SglPalette.BorderMuted, CHOICE_SHAPE)
                        .padding(horizontal = 6.dp),
                ) {
                    if (draft.pendingValue.isEmpty()) {
                        Text(
                            text = "手填提交值",
                            color = SglPalette.InkMuted,
                            fontSize = 9.sp,
                        )
                    }
                    BasicTextField(
                        value = draft.pendingValue,
                        onValueChange = { draft = draft.copy(pendingValue = it) },
                        singleLine = true,
                        textStyle = TextStyle(color = SglPalette.Ink, fontSize = 10.sp),
                        cursorBrush = SolidColor(SglPalette.Gold),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(text = "×", color = SglPalette.InkMuted, fontSize = 10.sp)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(38.dp)
                        .height(26.dp)
                        .background(SglPalette.Backdrop)
                        .border(0.5.dp, SglPalette.BorderMuted, CHOICE_SHAPE),
                ) {
                    BasicTextField(
                        value = draft.pendingTimes,
                        onValueChange = { draft = draft.copy(pendingTimes = it) },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = SglPalette.Gold,
                            fontSize = 10.sp,
                            textAlign = TextAlign.Center,
                        ),
                        cursorBrush = SolidColor(SglPalette.Gold),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                MinimalStripAction(
                    label = "加入",
                    accent = SglPalette.Gold,
                    enabled = !draft.stepQuotaFull && draft.pendingValue.isNotBlank(),
                    onClick = { draft = draft.appendStep() },
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "整组重复轮数：",
                    color = SglPalette.InkSecondary,
                    fontSize = 9.5.sp,
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(44.dp)
                        .height(24.dp)
                        .background(SglPalette.Backdrop)
                        .border(0.5.dp, SglPalette.BorderMuted, CHOICE_SHAPE),
                ) {
                    BasicTextField(
                        value = draft.repeat,
                        onValueChange = { draft = draft.copy(repeat = it) },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = SglPalette.Gold,
                            fontSize = 10.sp,
                            textAlign = TextAlign.Center,
                        ),
                        cursorBrush = SolidColor(SglPalette.Gold),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (issueMessage != null) {
                Text(
                    text = issueMessage!!,
                    color = SglPalette.ErrorAccent,
                    fontSize = 9.sp,
                )
            }

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth(),
            ) {
                MinimalStripAction(label = "取消", onClick = onDismiss)
                Spacer(modifier = Modifier.width(6.dp))
                MinimalStripAction(
                    label = "保存宏",
                    accent = SglPalette.GoldBright,
                    onClick = {
                        when (val result = draft.build()) {
                            is MacroDraftResult.Valid -> onSave(result.macro)
                            is MacroDraftResult.Invalid -> {
                                issueMessage = when (result.issue) {
                                    MacroDraftIssue.NoSteps -> "请至少加入一个步骤"
                                    MacroDraftIssue.StepQuotaOverflow -> "步骤已满，请先清空或删除一步"
                                    MacroDraftIssue.ValueNotSubmittable -> "提交值含换行或反斜杠，无法作为宏保存"
                                    MacroDraftIssue.TimesOutOfRange -> "单步次数须为 1..${RailOptionRules.MACRO_TIMES_MAX}"
                                    MacroDraftIssue.RepeatOutOfRange -> "重复轮数须为 1..${RailOptionRules.MACRO_REPEAT_MAX}"
                                    MacroDraftIssue.SegmentsOverCap -> "总段数超出上限 ${RailOptionRules.MACRO_SEGMENT_CAP}"
                                }
                            }
                        }
                    },
                )
            }
        }
    }
}
