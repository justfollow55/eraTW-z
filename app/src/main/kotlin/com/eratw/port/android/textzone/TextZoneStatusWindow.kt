package com.eratw.port.android.textzone

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eratw.port.android.portrait.BarValue
import com.eratw.port.render.canvas.CanvasConsoleView
import com.eratw.port.render.canvas.SpriteCardKind
import com.eratw.port.render.canvas.VisibleSpriteCard
import com.eratw.port.render.canvas.hasRenderableSpriteBitmap
import java.util.Locale
import kotlinx.coroutines.delay

private const val STATUS_TAB_OVERVIEW = 0
private const val STATUS_TAB_ABILITIES = 1
private const val STATUS_TAB_OUTFIT = 2

private val LABEL_MUTED_COLOR = SglPalette.InkSecondary
private val GAUGE_TRACK_COLOR = SglPalette.BtnBg
private val GAUGE_MAX_COLOR = SglPalette.InkMuted
private val ALCOHOL_BAR_COLOR = Color(0xFFB88770)

/**
 * 右上角独立「目标 · 人物状态」检视窗口（SGL Obsidian-Gold 风格，适配 EraTW）。
 *
 * 1. 顶部以亮金展示当前目标/主角名与场景摘要，收纳静默「变动」抽屉与放大/折叠控制；
 * 2. 「周围」行以 28dp 圆形首字令牌展示在场角色与游戏内目标切换，选中项饰以 1.5dp 鎏金环；
 * 3. 主体左右分栏：左侧为平铺分段子页签（概览 / 能力·素质 / 外观·原表）、表格式关系行与
 *    两段式扁平数值条；右侧仅在存在真实角色立绘时显示紧凑立绘框（无立绘时零占位，属性占满 100% 宽度）；
 * 4. 底部承接 `Status` / `Palam` / `Look` / `能力显示` / `显示立绘` 等全部状态与立绘控制按钮。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CharacterStatusWindow(
    characterStatus: CharacterStatusSnapshot,
    rawStatusLines: List<ZoneLine>,
    deltaLines: List<ZoneLine>,
    statusOptions: List<StatusControlOption>,
    portraits: List<VisibleSpriteCard>,
    consoleView: CanvasConsoleView?,
    frameRevision: Long,
    copy: TextZoneCopy,
    expanded: Boolean,
    maximized: Boolean,
    onToggleExpanded: () -> Unit,
    onToggleMaximized: () -> Unit,
    onOption: (String) -> Unit,
    modifier: Modifier = Modifier,
    onVmMutation: (VmMutation) -> Unit = {},
    onSelectTargetCharacter: ((Int) -> Unit)? = null,
    vmMutationVersion: Long = 0L,
    spriteDecodeTick: Long = 0L,
    isPrimaryStage: Boolean = false,
    stageTabsHeader: (@Composable RowScope.() -> Unit)? = null,
    trailingUtilityActions: (@Composable RowScope.() -> Unit)? = null,
    onExitTextZone: (() -> Unit)? = null,
) {
    val currentVmTargetId = characterStatus.characters.firstOrNull { it.isCurrentTarget }?.charIndex
    var inspectedCharIndex by remember { mutableStateOf<Int?>(null) }
    var pinnedProtagonist by remember { mutableStateOf(false) }
    var lastVmTargetId by remember { mutableStateOf<Int?>(null) }
    if (currentVmTargetId != null && currentVmTargetId != lastVmTargetId) {
        lastVmTargetId = currentVmTargetId
        inspectedCharIndex = currentVmTargetId
        pinnedProtagonist = false
    }
    var activeTab by remember { mutableIntStateOf(STATUS_TAB_OVERVIEW) }
    var showDeltas by remember { mutableStateOf(false) }
    var seenDeltaSerial by remember { mutableLongStateOf(-1L) }
    var mutatedFrameRev by remember { mutableLongStateOf(Long.MIN_VALUE) }
    var lastSeenVmMutationVer by remember { mutableLongStateOf(vmMutationVersion) }
    if (vmMutationVersion != lastSeenVmMutationVer) {
        lastSeenVmMutationVer = vmMutationVersion
        mutatedFrameRev = frameRevision
    }

    val latestDeltaSerial = deltaLines.lastOrNull()?.serial ?: -1L
    val hasUnreadDeltas = deltaLines.isNotEmpty() && !showDeltas && latestDeltaSerial != seenDeltaSerial
    LaunchedEffect(showDeltas, latestDeltaSerial) {
        if (showDeltas && latestDeltaSerial >= 0L) {
            seenDeltaSerial = latestDeltaSerial
        }
    }

    val hasRichAbilities = characterStatus.abilities.isNotEmpty() || characterStatus.traitGroups.isNotEmpty()
    val hasAnyGauge = characterStatus.globalGauges.isNotEmpty() ||
        characterStatus.characters.any { it.gauges.isNotEmpty() }
    LaunchedEffect(hasRichAbilities, hasAnyGauge, characterStatus.abilities.size) {
        if (characterStatus.abilities.size >= 4 && !hasAnyGauge) {
            activeTab = STATUS_TAB_ABILITIES
        } else if (!hasRichAbilities && activeTab == STATUS_TAB_ABILITIES) {
            activeTab = STATUS_TAB_OVERVIEW
        }
    }

    val activeChar = remember(characterStatus.characters, inspectedCharIndex, pinnedProtagonist) {
        when {
            characterStatus.characters.isEmpty() -> null
            pinnedProtagonist -> characterStatus.characters.firstOrNull { it.isProtagonist }
                ?: characterStatus.characters.firstOrNull()
            inspectedCharIndex != null -> characterStatus.characters.firstOrNull { it.charIndex == inspectedCharIndex }
                ?: characterStatus.characters.firstOrNull { it.isCurrentTarget }
                ?: characterStatus.characters.firstOrNull()
            else -> characterStatus.characters.firstOrNull { it.isCurrentTarget }
                ?: characterStatus.characters.firstOrNull()
        }
    }
    val targetSwitchOptions = remember(statusOptions) {
        val unique = ArrayList<StatusControlOption>()
        for (opt in statusOptions) {
            if (opt.kind != StatusOptionKind.TARGET) continue
            if (unique.none { CharacterStatusParser.isSameCharacterName(it.displayLabel, opt.displayLabel) }) {
                unique += opt
            }
        }
        unique
    }
    val inspectAndPortraitOptions = remember(statusOptions) {
        statusOptions
            .filter { it.kind != StatusOptionKind.TARGET }
            .distinctBy { it.displayLabel }
    }

    Column(
        modifier = modifier
            .background(SglPalette.Surface)
            .clip(CARD_SHAPE),
    ) {
        // ── 窗口顶栏：极简 28dp 无边框顶栏（下划线页签 + 目标名 + 变动 + 实用工具） ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .background(SglPalette.HeaderBg)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (stageTabsHeader != null) {
                stageTabsHeader()
                Box(
                    modifier = Modifier
                        .padding(horizontal = 2.dp)
                        .width(0.5.dp)
                        .height(12.dp)
                        .background(SglPalette.BorderMuted),
                )
            } else {
                SglIcon(
                    kind = SglIconKind.STATUS,
                    tint = SglPalette.Gold,
                    size = 11.dp,
                )
            }
            Text(
                text = activeChar?.name ?: copy.statusTitle,
                color = SglPalette.GoldBright,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val headerSummary = remember(characterStatus, activeChar) {
                buildString {
                    characterStatus.locationText?.let { append(it) }
                    characterStatus.dateText?.let { d ->
                        if (isNotEmpty()) append(" · ")
                        append(d)
                    }
                }
            }
            if (headerSummary.isNotEmpty()) {
                Text(
                    text = headerSummary,
                    color = SglPalette.InkSecondary,
                    fontSize = 8.5.sp,
                    lineHeight = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            Spacer(modifier = Modifier.weight(1f))

            if (deltaLines.isNotEmpty()) {
                HeaderPill(
                    text = "${copy.deltaBadgeLabel} ${deltaLines.size}",
                    accent = if (showDeltas) SglPalette.Gold else SglPalette.InkSecondary,
                    active = showDeltas,
                    showDot = hasUnreadDeltas,
                    onClick = { showDeltas = !showDeltas },
                )
            }
            if (isPrimaryStage && trailingUtilityActions != null) {
                trailingUtilityActions()
            }
            if (isPrimaryStage && onExitTextZone != null) {
                HeaderPill(
                    text = copy.switchToCanvas,
                    accent = SglPalette.InkMuted,
                    onClick = onExitTextZone,
                )
            } else {
                if (expanded) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .background(if (maximized) SglPalette.GoldBg else Color.Transparent, PILL_SHAPE)
                            .clip(PILL_SHAPE)
                            .clickable(role = Role.Button, onClick = onToggleMaximized)
                            .padding(horizontal = 5.dp, vertical = 3.dp),
                    ) {
                        SglIcon(
                            kind = if (maximized) SglIconKind.ZOOM_OUT else SglIconKind.ZOOM_IN,
                            tint = if (maximized) SglPalette.Gold else SglPalette.InkSecondary,
                            size = 11.5.dp,
                        )
                    }
                }
                CollapseButton(
                    expanded = expanded,
                    expandA11y = copy.expandZoneA11y,
                    collapseA11y = copy.collapseZoneA11y,
                    onClick = onToggleExpanded,
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)

        if (!isPrimaryStage && !expanded) {
            if (statusOptions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    statusOptions.forEach { ctrl ->
                        StatusControlChip(ctrl = ctrl, onOption = onOption)
                    }
                }
            }
            return@Column
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 8.dp, vertical = 4.5.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // ── 1. 极简环境信息单行排版（无胶囊框堆叠） ──
            val metaBadges = remember(characterStatus) {
                buildList<Pair<String, Boolean>> {
                    characterStatus.dateText?.let { d ->
                        val t = characterStatus.timeText?.let { " $it" }.orEmpty()
                        add("$d$t" to false)
                    } ?: characterStatus.timeText?.let { add(it to false) }
                    characterStatus.locationText?.let { loc ->
                        val clean = characterStatus.cleanlinessText?.let { " ($it)" }.orEmpty()
                        add("$loc$clean" to false)
                    }
                    characterStatus.weatherText?.let { add(it.take(22) to false) }
                    characterStatus.money?.let { add("¥${"%,d".format(Locale.ROOT, it)}" to true) }
                    characterStatus.chips?.let { add("${it}CM" to true) }
                    characterStatus.fortune?.let { add("${it}运" to false) }
                }
            }
            if (metaBadges.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    metaBadges.forEachIndexed { idx, (badge, isCurrency) ->
                        if (idx > 0) {
                            Text(
                                text = "·",
                                color = SglPalette.InkDisabled,
                                fontSize = 8.5.sp,
                                lineHeight = 11.sp,
                            )
                        }
                        Text(
                            text = badge,
                            color = if (isCurrency) SglPalette.GoldMuted else SglPalette.InkSecondary,
                            fontSize = 8.5.sp,
                            lineHeight = 11.sp,
                            fontFamily = if (isCurrency) FontFamily.Monospace else FontFamily.Default,
                            maxLines = 1,
                        )
                    }
                }
            }

            // ── 2. 周围角色与目标切换行（极简下划线页签 + 目标圆点指示） ──
            if (characterStatus.characters.size > 1 || targetSwitchOptions.isNotEmpty()) {
                SurroundingCharactersStrip(
                    label = copy.surroundingLabel,
                    characters = characterStatus.characters,
                    activeChar = activeChar,
                    targetSwitchOptions = targetSwitchOptions,
                    isVmAuthoritative = characterStatus.isVmAuthoritative,
                    onSelectCharacter = { clicked, matchingCtrl ->
                        if (clicked.isProtagonist) {
                            pinnedProtagonist = true
                            inspectedCharIndex = clicked.charIndex
                        } else {
                            pinnedProtagonist = false
                            inspectedCharIndex = clicked.charIndex
                            if (!clicked.isCurrentTarget) {
                                val cid = clicked.charIndex
                                if (characterStatus.isVmAuthoritative && cid != null && cid > 0) {
                                    if (onSelectTargetCharacter != null) {
                                        onSelectTargetCharacter(cid)
                                    } else {
                                        onVmMutation(VmMutation.SetTarget(cid))
                                    }
                                } else if (matchingCtrl != null) {
                                    onOption(matchingCtrl.option.submitValue)
                                }
                            }
                        }
                    },
                    onOption = onOption,
                )
            }

            // ── 3. 按需展开的属性增减明细抽屉（静默深色内嵌卡） ──
            if (showDeltas && deltaLines.isNotEmpty()) {
                DeltaLogDrawer(deltaLines = deltaLines)
            }

            // ── 4. 主体内容：左侧属性页签与数值 + 右侧严格 1 对 1 匹配当前目标的紧凑立绘（无立绘时自动零占位） ──
            val activeTargetBtnValue = remember(activeChar, targetSwitchOptions) {
                if (activeChar == null || activeChar.isProtagonist) null
                else {
                    val vmBtn = activeChar.charIndex?.takeIf { it > 0 }?.let { (1000 + it).toString() }
                    targetSwitchOptions.firstOrNull { ctrl ->
                        (vmBtn != null && ctrl.option.submitValue == vmBtn) ||
                            CharacterStatusParser.isSameCharacterName(ctrl.displayLabel, activeChar.name) ||
                            (!activeChar.callName.isNullOrBlank() &&
                                CharacterStatusParser.isSameCharacterName(ctrl.displayLabel, activeChar.callName))
                    }?.option?.submitValue ?: vmBtn
                }
            }
            val vmFallbackPortrait = remember(
                activeChar,
                consoleView,
                spriteDecodeTick,
                characterStatus.portraitDisplayOn,
                characterStatus.portraitUseFace,
                vmMutationVersion,
            ) {
                if (!characterStatus.portraitDisplayOn || consoleView == null) null
                else buildVmFallbackPortraitCard(activeChar)?.takeIf { card ->
                    runCatching { consoleView.hasRenderableSpriteBitmap(card) }.getOrDefault(false)
                }
            }
            val preferGpuPaperDoll = characterStatus.isVmAuthoritative && vmFallbackPortrait != null && (
                mutatedFrameRev == frameRevision ||
                    (activeChar?.altPortraitSlot ?: 0) > 0 ||
                    (portraits.isNotEmpty() && portraits.none { card ->
                        (card.kind == SpriteCardKind.FACE_PORTRAIT) == characterStatus.portraitUseFace
                    })
                )
            val matchedPortraits = remember(
                portraits,
                activeChar,
                activeTargetBtnValue,
                vmFallbackPortrait,
                characterStatus.portraitDisplayOn,
                preferGpuPaperDoll,
            ) {
                selectPortraitsForCharacter(
                    portraits = portraits,
                    activeCharName = activeChar?.name,
                    activeCharIsProtagonist = activeChar?.isProtagonist == true,
                    activeCharButtonValue = activeTargetBtnValue,
                    activeCharCallName = activeChar?.callName,
                    activeCharIndex = activeChar?.charIndex,
                    activeCharaNo = activeChar?.charaNo,
                    fallbackCard = vmFallbackPortrait,
                    portraitDisplayOn = characterStatus.portraitDisplayOn,
                    preferFallbackCard = preferGpuPaperDoll,
                )
            }
            val hasPortrait = consoleView != null && matchedPortraits.isNotEmpty()
            val activeAbilities = if (activeChar != null && activeChar.abilities.isNotEmpty()) {
                activeChar.abilities
            } else {
                characterStatus.abilities
            }
            val activeTraitGroups = if (activeChar != null && activeChar.traitGroups.isNotEmpty()) {
                activeChar.traitGroups
            } else {
                characterStatus.traitGroups
            }
            val activeClothing = activeChar?.clothing?.takeIf { it.isNotEmpty() } ?: characterStatus.clothing
            val abilityCount = activeAbilities.size + activeTraitGroups.sumOf { it.traits.size }
            val outfitCount = activeClothing.size
            val showSubTabs = abilityCount > 0 || outfitCount > 0 || rawStatusLines.isNotEmpty()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (showSubTabs) {
                        StatusFlatTabBar(
                            copy = copy,
                            activeTab = activeTab,
                            abilityCount = abilityCount,
                            outfitCount = outfitCount,
                            onSelectTab = { activeTab = it },
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        when (activeTab) {
                            STATUS_TAB_OVERVIEW -> StatusOverviewPane(
                                characterStatus = characterStatus,
                                activeChar = activeChar,
                                activeAbilities = activeAbilities,
                                rawFallbackLines = rawStatusLines,
                                isPrimaryStage = isPrimaryStage,
                            )
                            STATUS_TAB_ABILITIES -> StatusAbilitiesAndTraitsPane(
                                abilities = activeAbilities,
                                traitGroups = activeTraitGroups,
                                rawFallbackLines = rawStatusLines,
                                isPrimaryStage = isPrimaryStage,
                            )
                            else -> StatusOutfitAndRawPane(
                                clothing = activeClothing,
                                rawStatusLines = rawStatusLines,
                            )
                        }
                    }
                }

                if (hasPortrait) {
                    PortraitStageBox(
                        consoleView = consoleView,
                        portraits = matchedPortraits,
                        frameRevision = frameRevision,
                        copy = copy,
                        onOption = onOption,
                        spriteDecodeTick = spriteDecodeTick,
                        maximized = maximized,
                        isPrimaryStage = isPrimaryStage,
                        activeCharKey = activeChar?.name.orEmpty(),
                    )
                }
            }

            // ── 5. 独立状态与立绘控制底栏（0ms VM 直写立绘/颜绘/差分开关 + 原生状态指令，不挤占行动选项空间） ──
            val nonPortraitControls = remember(inspectAndPortraitOptions, characterStatus.isVmAuthoritative) {
                if (!characterStatus.isVmAuthoritative) {
                    inspectAndPortraitOptions
                } else {
                    inspectAndPortraitOptions.filterNot { ctrl -> isVmDirectPortraitControl(ctrl) }
                }
            }
            val canCycleAltPortrait = characterStatus.isVmAuthoritative &&
                activeChar != null &&
                !activeChar.isProtagonist &&
                activeChar.charIndex != null &&
                activeChar.charIndex > 0 &&
                activeChar.maxAltPortraitSlot > 0
            if (nonPortraitControls.isNotEmpty() || characterStatus.isVmAuthoritative) {
                HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (characterStatus.isVmAuthoritative) {
                        VmDirectPortraitChip(
                            label = if (characterStatus.portraitDisplayOn) "立绘:开" else "立绘:关",
                            active = characterStatus.portraitDisplayOn,
                            onClick = {
                                onVmMutation(
                                    VmMutation.SetFlag(
                                        VmMutationQueue.FLAG_IMAGE_DISPLAY,
                                        if (characterStatus.portraitDisplayOn) 0L else 6L,
                                    ),
                                )
                            },
                        )
                        if (characterStatus.portraitDisplayOn) {
                            VmDirectPortraitChip(
                                label = if (characterStatus.portraitUseFace) "颜绘" else "全身",
                                active = characterStatus.portraitUseFace,
                                onClick = {
                                    onVmMutation(
                                        VmMutation.SetFlag(
                                            VmMutationQueue.FLAG_PORTRAIT_KIND,
                                            if (characterStatus.portraitUseFace) 0L else 1L,
                                        ),
                                    )
                                },
                            )
                        }
                        if (canCycleAltPortrait && activeChar != null && activeChar.charIndex != null) {
                            val totalSlots = activeChar.maxAltPortraitSlot + 1
                            val curSlot = activeChar.altPortraitSlot.coerceIn(0, activeChar.maxAltPortraitSlot)
                            VmDirectPortraitChip(
                                label = "差分 ${curSlot + 1}/$totalSlots",
                                active = curSlot > 0,
                                onClick = {
                                    val nextSlot = (curSlot + 1) % totalSlots
                                    onVmMutation(
                                        VmMutation.SetCharaFlag(
                                            activeChar.charIndex,
                                            VmMutationQueue.CFLAG_ALT_PORTRAIT,
                                            nextSlot.toLong(),
                                        ),
                                    )
                                },
                            )
                        }
                    }
                    nonPortraitControls.forEach { ctrl ->
                        StatusControlChip(ctrl = ctrl, onOption = onOption)
                    }
                }
            }
        }
    }
}

@Composable
private fun SurroundingCharactersStrip(
    label: String,
    characters: List<InspectedCharacter>,
    activeChar: InspectedCharacter?,
    targetSwitchOptions: List<StatusControlOption>,
    isVmAuthoritative: Boolean,
    onSelectCharacter: (InspectedCharacter, StatusControlOption?) -> Unit,
    onOption: (String) -> Unit,
) {
    val extraTargetOptions = remember(targetSwitchOptions, characters, isVmAuthoritative) {
        if (isVmAuthoritative) {
            targetSwitchOptions.filter { ctrl -> isGenericTargetCommand(ctrl.displayLabel) }
        } else {
            targetSwitchOptions.filter { ctrl ->
                characters.none { ch ->
                    CharacterStatusParser.isSameCharacterName(ctrl.displayLabel, ch.name) ||
                        (!ch.callName.isNullOrBlank() &&
                            CharacterStatusParser.isSameCharacterName(ctrl.displayLabel, ch.callName))
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = SglPalette.InkMuted,
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )

            characters.forEach { ch ->
                val selected = activeChar != null && (
                    (ch.charIndex != null && ch.charIndex == activeChar.charIndex) ||
                        (ch.charIndex == null && ch.name == activeChar.name)
                    )
                val vmBtnValue = ch.charIndex?.takeIf { it > 0 }?.let { (1000 + it).toString() }
                val matchingCtrl = targetSwitchOptions.firstOrNull { ctrl ->
                    (vmBtnValue != null && ctrl.option.submitValue == vmBtnValue) ||
                        CharacterStatusParser.isSameCharacterName(ctrl.displayLabel, ch.name) ||
                        (!ch.callName.isNullOrBlank() &&
                            CharacterStatusParser.isSameCharacterName(ctrl.displayLabel, ch.callName))
                }
                val tokenName = when {
                    ch.isProtagonist -> "${ch.callName?.takeIf { it.isNotBlank() } ?: ch.name}(自机)"
                    !ch.callName.isNullOrBlank() -> ch.callName
                    else -> matchingCtrl?.displayLabel ?: ch.name
                }
                CharacterUnderlineTab(
                    name = tokenName,
                    selected = selected,
                    isCurrentTarget = ch.isCurrentTarget,
                    onClick = { onSelectCharacter(ch, matchingCtrl) },
                )
            }

            extraTargetOptions.forEach { ctrl ->
                if (isGenericTargetCommand(ctrl.displayLabel)) {
                    StatusControlChip(ctrl = ctrl, onOption = onOption)
                } else {
                    CharacterUnderlineTab(
                        name = ctrl.displayLabel,
                        selected = false,
                        isCurrentTarget = false,
                        onClick = { onOption(ctrl.option.submitValue) },
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)
    }
}

private fun isGenericTargetCommand(label: String): Boolean {
    val clean = label.trim()
    return clean.contains("变更") ||
        clean.contains("对象") ||
        clean.contains("切換") ||
        clean.contains("切换") ||
        clean.contains("前一位") ||
        clean.contains("后一位") ||
        clean.contains("上一") ||
        clean.contains("下一") ||
        clean.contains("Target", ignoreCase = true) ||
        clean.contains("Change", ignoreCase = true) ||
        clean.length > 6
}

@Composable
private fun CharacterUnderlineTab(
    name: String,
    selected: Boolean,
    isCurrentTarget: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(top = 1.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.5.dp),
            modifier = Modifier.padding(bottom = 3.dp),
        ) {
            if (isCurrentTarget) {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .background(SglPalette.Gold, CircleShape),
                )
            }
            Text(
                text = name,
                color = if (selected) SglPalette.GoldBright else SglPalette.InkSecondary,
                fontSize = 9.5.sp,
                lineHeight = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 76.dp),
            )
        }
        Box(
            modifier = Modifier
                .width(if (selected) 24.dp else 0.dp)
                .height(1.5.dp)
                .background(if (selected) SglPalette.Gold else Color.Transparent),
        )
    }
}

@Composable
private fun DeltaLogDrawer(deltaLines: List<ZoneLine>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SglPalette.Recessed)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(1.5.dp),
    ) {
        deltaLines.takeLast(8).forEach { dLine ->
            val fallbackColor = deltaLineToneColor(dLine.plainText)
            val styled = remember(dLine.serial, dLine.spans, dLine.plainText, fallbackColor) {
                buildStyledAnnotatedString(
                    dLine.spans,
                    dLine.plainText,
                    fallback = fallbackColor,
                )
            }
            Text(
                text = styled,
                fontSize = 9.5.sp,
                lineHeight = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        HorizontalDivider(
            thickness = 0.5.dp,
            color = SglPalette.BorderSubtle,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

private fun deltaLineToneColor(text: String): Color = when {
    text.contains("+") || text.contains("上升") || text.contains("获得") || text.contains("恢复") ->
        SglPalette.DeltaPos
    text.contains("-") || text.contains("下降") || text.contains("消耗") || text.contains("减少") ->
        SglPalette.DeltaNeg
    else -> SglPalette.InkMuted
}

@Composable
private fun StatusFlatTabBar(
    copy: TextZoneCopy,
    activeTab: Int,
    abilityCount: Int,
    outfitCount: Int,
    onSelectTab: (Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusFlatTabItem(
                title = copy.statusTabOverview,
                badge = null,
                selected = activeTab == STATUS_TAB_OVERVIEW,
                onClick = { onSelectTab(STATUS_TAB_OVERVIEW) },
            )
            StatusFlatTabItem(
                title = copy.statusTabAbilities,
                badge = abilityCount.takeIf { it > 0 }?.toString(),
                selected = activeTab == STATUS_TAB_ABILITIES,
                onClick = { onSelectTab(STATUS_TAB_ABILITIES) },
            )
            StatusFlatTabItem(
                title = copy.statusTabOutfit,
                badge = outfitCount.takeIf { it > 0 }?.toString(),
                selected = activeTab == STATUS_TAB_OUTFIT,
                onClick = { onSelectTab(STATUS_TAB_OUTFIT) },
            )
        }
        HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)
    }
}

@Composable
private fun StatusFlatTabItem(
    title: String,
    badge: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(top = 1.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(bottom = 2.5.dp),
        ) {
            Text(
                text = title,
                color = if (selected) SglPalette.Gold else SglPalette.InkMuted,
                fontSize = 9.sp,
                lineHeight = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
            )
            if (badge != null) {
                Text(
                    text = badge,
                    color = if (selected) SglPalette.GoldMuted else SglPalette.InkDisabled,
                    fontSize = 8.sp,
                    lineHeight = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                )
            }
        }
        Box(
            modifier = Modifier
                .width(if (selected) 28.dp else 0.dp)
                .height(1.5.dp)
                .background(if (selected) SglPalette.Gold else Color.Transparent),
        )
    }
}

private data class RelationCell(
    val label: String,
    val value: String,
    val numericValue: Int? = null,
    val rank: String? = null,
    val valueColor: Color = SglPalette.Ink,
)

private data class StatFloatBadge(
    val label: String,
    val delta: Int,
) {
    val formatted: String get() = if (delta > 0) "$label +$delta" else "$label $delta"
    val isPositive: Boolean get() = delta > 0
}

private data class TrackedCharVitals(
    val charKey: String,
    val favor: Int?,
    val trust: Int?,
    val stamina: Int?,
    val energy: Int?,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusOverviewPane(
    characterStatus: CharacterStatusSnapshot,
    activeChar: InspectedCharacter?,
    activeAbilities: List<AbilityMetric>,
    rawFallbackLines: List<ZoneLine>,
    isPrimaryStage: Boolean = false,
) {
    val activeCharKey = remember(activeChar?.charIndex, activeChar?.name) {
        "${activeChar?.charIndex ?: -1}:${activeChar?.name.orEmpty()}"
    }
    val gauges = remember(characterStatus, activeChar) {
        val map = activeChar?.gauges?.takeIf { it.isNotEmpty() } ?: characterStatus.globalGauges
        map.entries.take(6).map { it.key to it.value }
    }
    val curStamina = activeChar?.gauges?.get("体力")?.current
    val curEnergy = activeChar?.gauges?.get("气力")?.current

    // Phase 3 数值浮动微徽章：仅对同一角色的回合内数值变动触发（切人瞬间 0ms 切换不误报假增量）
    var lastTracked by remember { mutableStateOf<TrackedCharVitals?>(null) }
    var activeBadges by remember { mutableStateOf<List<StatFloatBadge>>(emptyList()) }
    var badgePulse by remember { mutableIntStateOf(0) }
    LaunchedEffect(activeCharKey, activeChar?.favor, activeChar?.trust, curStamina, curEnergy) {
        val current = TrackedCharVitals(
            charKey = activeCharKey,
            favor = activeChar?.favor,
            trust = activeChar?.trust,
            stamina = curStamina,
            energy = curEnergy,
        )
        val prev = lastTracked
        if (prev != null && prev.charKey == current.charKey) {
            val diffs = buildList {
                if (prev.favor != null && current.favor != null && current.favor != prev.favor) {
                    add(StatFloatBadge("好感", current.favor - prev.favor))
                }
                if (prev.trust != null && current.trust != null && current.trust != prev.trust) {
                    add(StatFloatBadge("信赖", current.trust - prev.trust))
                }
                if (prev.stamina != null && current.stamina != null && current.stamina != prev.stamina) {
                    add(StatFloatBadge("体力", current.stamina - prev.stamina))
                }
                if (prev.energy != null && current.energy != null && current.energy != prev.energy) {
                    add(StatFloatBadge("气力", current.energy - prev.energy))
                }
            }
            if (diffs.isNotEmpty()) {
                activeBadges = diffs
                badgePulse++
            }
        } else {
            activeBadges = emptyList()
        }
        lastTracked = current
    }
    LaunchedEffect(badgePulse) {
        if (badgePulse > 0 && activeBadges.isNotEmpty()) {
            delay(2_400L)
            activeBadges = emptyList()
        }
    }

    val relationCells = remember(activeChar) {
        buildList {
            activeChar?.favor?.let { f ->
                add(RelationCell("好感度", f.toString(), numericValue = f, rank = activeChar.favorRank))
            }
            activeChar?.trust?.let { tr ->
                add(RelationCell("信赖度", tr.toString(), numericValue = tr, rank = activeChar.trustRank))
            }
            activeChar?.frustration?.let { fr ->
                add(RelationCell("欲求", "$fr%", valueColor = if (fr >= 75) SglPalette.StaminaLow else SglPalette.Ink))
            }
            activeChar?.moodText?.let { add(RelationCell("情绪", it)) }
            activeChar?.reasonText?.let { add(RelationCell("理性", it)) }
            activeChar?.angerText?.let { add(RelationCell("愤怒", it, valueColor = SglPalette.ErrorAccent)) }
            if (activeChar?.battleRank != null || activeChar?.battlePower != null) {
                add(
                    RelationCell(
                        label = "战斗",
                        value = activeChar.battlePower?.toString().orEmpty(),
                        rank = activeChar.battleRank,
                    ),
                )
            }
        }
    }
    val statusTags = remember(characterStatus, activeChar) {
        buildList {
            activeChar?.statusTags?.forEach { tag ->
                val danger = tag.contains("危险") || tag.contains("发情")
                add(tag to if (danger) SglPalette.ErrorAccent else SglPalette.GoldMuted)
            }
            characterStatus.buffChips.take(5).forEach { buff ->
                add(buff to SglPalette.Energy)
            }
        }
    }

    val protagonistChar = remember(characterStatus.characters) {
        characterStatus.characters.firstOrNull { it.isProtagonist }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // 0. Phase 3 浮动变动微徽章条（零闪烁原地微动画提示好感/信赖/体气增减）
        AnimatedVisibility(
            visible = activeBadges.isNotEmpty(),
            enter = fadeIn(tween(150)) + slideInVertically(tween(180)) { -it / 2 },
            exit = fadeOut(tween(260)) + slideOutVertically(tween(220)) { -it / 2 },
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                activeBadges.forEach { badge ->
                    val tone = if (badge.isPositive) SglPalette.DeltaPos else SglPalette.DeltaNeg
                    Text(
                        text = badge.formatted,
                        color = tone,
                        fontSize = 8.sp,
                        lineHeight = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        modifier = Modifier
                            .background(tone.copy(alpha = 0.12f), PILL_SHAPE)
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
        }

        // 1. 极简表格式关系行（无外框，以 0.5dp 细线分割）
        if (relationCells.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SglPalette.Recessed)
                    .padding(horizontal = 6.dp, vertical = 3.5.dp),
                verticalArrangement = Arrangement.spacedBy(2.5.dp),
            ) {
                relationCells.chunked(2).forEach { rowCells ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        rowCells.forEach { cell ->
                            RelationMetricCell(
                                cell = cell,
                                charKey = activeCharKey,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (rowCells.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)
        }

        // 2. SGL 两段式扁平数值条（当前检视对象的体力 / 气力 / 法力 / TSP / 精力 / 酒气）
        if (gauges.isNotEmpty()) {
            gauges.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    pair.forEach { (label, bar) ->
                        AnimatedStatGauge(
                            label = label,
                            value = bar,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        // 2.5 检视目标少女时，下方附一行极简自机数值速览（不与目标血条混杂）
        if (activeChar != null && !activeChar.isProtagonist && protagonistChar != null && protagonistChar.gauges.isNotEmpty()) {
            val selfSummary = remember(protagonistChar) {
                protagonistChar.gauges.entries.take(5).joinToString(" · ") { (k, v) ->
                    val valStr = if (v.max != null) "${v.current}/${v.max}" else v.current.toString()
                    "$k $valStr"
                }
            }
            Text(
                text = "自机(${protagonistChar.name})  $selfSummary",
                color = SglPalette.InkMuted,
                fontSize = 8.sp,
                lineHeight = 11.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SglPalette.HeaderBg)
                    .padding(horizontal = 6.dp, vertical = 2.5.dp),
            )
        }

        // 3. 状态标记与 Buff 胶囊（已滤除人物名，绝不把在场人名刷成蓝胶囊）
        if (statusTags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(2.5.dp),
            ) {
                statusTags.forEach { (tag, accent) ->
                    Text(
                        text = tag,
                        color = accent,
                        fontSize = 7.5.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier
                            .background(accent.copy(alpha = 0.10f), PILL_SHAPE)
                            .padding(horizontal = 5.dp, vertical = 1.5.dp),
                    )
                }
            }
        }

        // 3.5 主舞台空间充裕时，在概览下方直接展示当前检视对象的核心能力/参数速览（4列，8sp 紧凑高密度）
        if (isPrimaryStage && activeAbilities.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "核心参数 · 能力速览",
                    color = SglPalette.GoldMuted,
                    fontSize = 7.5.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Medium,
                )
                activeAbilities.take(16).chunked(4).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(3.5.dp),
                    ) {
                        row.forEach { metric ->
                            AbilityMetricCard(metric = metric, modifier = Modifier.weight(1f))
                        }
                        repeat(4 - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                    }
                }
            }
        }

        // 4. 无数值条与关系行时的资料 / 服装 / 原始行兜底
        if (gauges.isEmpty() && relationCells.isEmpty()) {
            if (characterStatus.profileFields.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    characterStatus.profileFields.forEach { (k, v) ->
                        Text(
                            text = "$k: $v",
                            color = SglPalette.Ink,
                            fontSize = 10.sp,
                            modifier = Modifier
                                .background(SglPalette.Recessed, PILL_SHAPE)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (characterStatus.clothing.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    characterStatus.clothing.take(6).forEach { slot ->
                        Text(
                            text = "${slot.part} · ${slot.item}",
                            color = SglPalette.InkSecondary,
                            fontSize = 10.sp,
                            modifier = Modifier
                                .background(SglPalette.Recessed, PILL_SHAPE)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            } else if (rawFallbackLines.isNotEmpty()) {
                RawStatusLinesList(rawLines = rawFallbackLines.takeLast(12))
            }
        }
    }
}

@Composable
private fun RelationMetricCell(
    cell: RelationCell,
    charKey: String = "",
    modifier: Modifier = Modifier,
) {
    val displayedValue = if (cell.numericValue != null) {
        androidx.compose.runtime.key(charKey) {
            val anim by animateIntAsState(
                targetValue = cell.numericValue,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                label = "rel-${cell.label}",
            )
            anim.toString()
        }
    } else {
        cell.value
    }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = cell.label,
            color = LABEL_MUTED_COLOR,
            fontSize = 8.sp,
            lineHeight = 11.sp,
            maxLines = 1,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (displayedValue.isNotEmpty()) {
                Text(
                    text = displayedValue,
                    color = cell.valueColor,
                    fontSize = 8.5.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            cell.rank?.let { rk ->
                Text(
                    text = rk,
                    color = rankAccentColor(rk),
                    fontSize = 8.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusAbilitiesAndTraitsPane(
    abilities: List<AbilityMetric>,
    traitGroups: List<TraitGroup>,
    rawFallbackLines: List<ZoneLine>,
    isPrimaryStage: Boolean = false,
) {
    val columns = if (isPrimaryStage) 4 else 2
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        // 1. 能力 / 感觉 / 技能卡（主舞台 4 列，紧凑窗 2 列）
        if (abilities.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                abilities.chunked(columns).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        row.forEach { metric ->
                            AbilityMetricCard(metric = metric, modifier = Modifier.weight(1f))
                        }
                        repeat(columns - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                    }
                }
            }
        }

        // 2. 素质与特征标签组
        traitGroups.forEach { group ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = group.title,
                    color = SglPalette.GoldMuted,
                    fontSize = 8.5.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(3.5.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    group.traits.forEach { trait ->
                        Text(
                            text = trait,
                            color = SglPalette.InkSecondary,
                            fontSize = 8.5.sp,
                            lineHeight = 11.sp,
                            modifier = Modifier
                                .background(SglPalette.Recessed, PILL_SHAPE)
                                .padding(horizontal = 5.dp, vertical = 1.5.dp),
                        )
                    }
                }
            }
        }

        if (traitGroups.isEmpty() && abilities.isEmpty()) {
            RawStatusLinesList(rawLines = rawFallbackLines.takeLast(18))
        }
    }
}

@Composable
private fun StatusOutfitAndRawPane(
    clothing: List<ClothingSlot>,
    rawStatusLines: List<ZoneLine>,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (clothing.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SglPalette.Recessed)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                clothing.forEachIndexed { idx, slot ->
                    if (idx > 0) {
                        HorizontalDivider(thickness = 0.5.dp, color = SglPalette.BorderSubtle)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = slot.part,
                            color = SglPalette.GoldMuted,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = slot.item,
                            color = SglPalette.Ink,
                            fontSize = 9.5.sp,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        if (rawStatusLines.isNotEmpty()) {
            RawStatusLinesList(rawLines = rawStatusLines.takeLast(32))
        }
    }
}

@Composable
private fun RawStatusLinesList(rawLines: List<ZoneLine>) {
    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp, max = 180.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(
            items = rawLines,
            key = { idx, line -> "raw-st-$idx-${line.serial}" },
        ) { _, line ->
            val styled = remember(line.serial, line.spans, line.plainText) {
                buildStyledAnnotatedString(
                    line.spans,
                    line.plainText,
                    fallback = SglPalette.InkSecondary,
                )
            }
            Text(
                text = styled,
                fontSize = 9.5.sp,
                lineHeight = 13.5.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun AbilityMetricCard(
    metric: AbilityMetric,
    modifier: Modifier = Modifier,
) {
    val rankColor = rankAccentColor(metric.rank)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .background(SglPalette.Recessed, PILL_SHAPE)
            .padding(horizontal = 5.dp, vertical = 2.dp),
    ) {
        Text(
            text = metric.name,
            color = LABEL_MUTED_COLOR,
            fontSize = 8.sp,
            lineHeight = 10.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(modifier = Modifier.width(2.5.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        ) {
            metric.rank?.let { rk ->
                Text(
                    text = rk,
                    color = rankColor,
                    fontSize = 8.sp,
                    lineHeight = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                )
            }
            if (metric.value != metric.rank) {
                Text(
                    text = metric.value,
                    color = SglPalette.Ink,
                    fontSize = 8.sp,
                    lineHeight = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun rankAccentColor(rank: String?): Color = when (rank?.uppercase(Locale.ROOT)) {
    "EX", "SS", "PH" -> SglPalette.GoldBright
    "S", "A" -> SglPalette.Gold
    "B", "C" -> SglPalette.Energy
    else -> SglPalette.InkMuted
}

private fun isVmDirectPortraitControl(ctrl: StatusControlOption): Boolean {
    if (ctrl.kind != StatusOptionKind.PORTRAIT) return false
    val clean = ctrl.displayLabel.trim()
    if (clean.contains("相册") || clean.contains("资源") || clean.contains("设置")) return false
    return clean.contains("立绘") ||
        clean.contains("立繪") ||
        clean.contains("颜绘") ||
        clean.contains("顔絵") ||
        clean.contains("画像") ||
        clean.contains("差分") ||
        clean.contains("不显示") ||
        clean.contains("显示") ||
        clean == "＜＜" ||
        clean == "＞＞" ||
        clean == "＋" ||
        clean == "－"
}

@Composable
private fun VmDirectPortraitChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val textColor = if (active) SglPalette.GoldBright else SglPalette.InkSecondary
    val bgColor = if (active) SglPalette.GoldBg else SglPalette.BtnBg
    Text(
        text = label,
        color = textColor,
        fontSize = 8.5.sp,
        lineHeight = 11.5.sp,
        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = 1,
        modifier = Modifier
            .background(bgColor, PILL_SHAPE)
            .clip(PILL_SHAPE)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 2.5.dp),
    )
}

@Composable
private fun StatusControlChip(
    ctrl: StatusControlOption,
    onOption: (String) -> Unit,
) {
    val textColor = when (ctrl.kind) {
        StatusOptionKind.INSPECT -> SglPalette.Gold
        StatusOptionKind.PORTRAIT -> SglPalette.InkSecondary
        StatusOptionKind.TARGET -> SglPalette.Ink
    }
    Text(
        text = ctrl.displayLabel,
        color = textColor,
        fontSize = 8.5.sp,
        lineHeight = 11.5.sp,
        fontWeight = FontWeight.Normal,
        maxLines = 1,
        modifier = Modifier
            .background(SglPalette.BtnBg, PILL_SHAPE)
            .clip(PILL_SHAPE)
            .clickable { onOption(ctrl.option.submitValue) }
            .padding(horizontal = 6.dp, vertical = 2.5.dp),
    )
}

/**
 * SGL 风格两段式扁平数值条（6dp 轨高 + 2dp 中心刻槽 + 表格式等宽当前/上限读数）。
 */
@Composable
internal fun AnimatedStatGauge(
    label: String,
    value: BarValue,
    modifier: Modifier = Modifier,
) {
    val targetFraction = when {
        value.max != null && value.max > 0 -> (value.current.toFloat() / value.max.toFloat()).coerceIn(0f, 1f)
        value.current <= 0 -> 0f
        else -> {
            // 无分母短读数（如 `体 2400` / `气 1385` / `酒 0`）按参考量程比例绘制，0 值恒为空槽
            val refMax = when (label) {
                "体力", "气力" -> 2500f
                "法力", "精力" -> 1500f
                "酒气" -> 1000f
                "TSP" -> 200f
                else -> 1000f
            }
            (value.current.toFloat() / refMax).coerceIn(0.08f, 1f)
        }
    }
    val barColor = when (label) {
        "体力" -> when {
            targetFraction < 0.25f -> SglPalette.StaminaCrit
            targetFraction < 0.50f -> SglPalette.StaminaLow
            else -> SglPalette.Stamina
        }
        "气力" -> SglPalette.Energy
        "法力", "TSP" -> SglPalette.Tsp
        "精力" -> SglPalette.Gold
        "酒气" -> ALCOHOL_BAR_COLOR
        else -> SglPalette.Energy
    }
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "stat-bar-$label",
    )
    val valueText = remember(value.current, value.max) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = SglPalette.Ink, fontWeight = FontWeight.SemiBold)) {
                append(value.current.toString())
            }
            value.max?.let { maxVal ->
                withStyle(SpanStyle(color = GAUGE_MAX_COLOR, fontWeight = FontWeight.Normal)) {
                    append("/$maxVal")
                }
            }
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = LABEL_MUTED_COLOR,
                fontSize = 8.sp,
                lineHeight = 10.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
            Text(
                text = valueText,
                fontSize = 8.sp,
                lineHeight = 10.5.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(GAUGE_TRACK_COLOR),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedFraction)
                    .fillMaxHeight()
                    .background(barColor, RoundedCornerShape(1.dp)),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(0.5.dp)
                    .fillMaxHeight()
                    .background(SglPalette.Surface),
            )
        }
    }
}
