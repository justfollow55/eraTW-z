package com.eratw.port.android.textzone

import com.eratw.port.android.portrait.HudLineParser
import com.eratw.port.core.host.CellWidth
import com.eratw.port.core.host.LineBufferConsoleSink
import java.util.concurrent.ConcurrentHashMap

/**
 * 控制台行流 → 五分区（纯净剧情对白 / 角色目标状态 / 属性增减变动 / 2D 彩色地图 / 纯系统提示）的纯函数分类器。
 *
 * ## 设计纪律
 * - **纯 JVM、零正则、零 Android 依赖**：250ms 轮询热路径全部使用手写扫描；
 * - **左栏剧情极致纯净**：所有属性增减（`好感度 +10`、`欢乐 +120`、`(体力-50 气力-80)`、`会话经验 +1`、`好感度上升了…`）、
 *   能力/感觉/素质表、无空格进度条、引擎启动诊断（`字典加载完毕`、`窗口宽度小于推荐行宽`）以及 2D 地图行均严禁混入 [TextZone.STORY]；
 * - **对话优先保护**：带引号的口上台词（`「…` 或 `角色名「…`）优先归入 [TextZone.STORY]，绝不因台词提及「体力」「好感度」被误拆；
 * - **地图块与状态小节内聚**：自动合并夹在相邻地图行之间的走廊行，并在 `□ 素质 □` / `□ 服装 □` 等状态小节下保持块内聚。
 */
object TextZoneClassifier {

    private const val ISLAND_SERIAL_BASE = 9_000_000_000L
    private const val MIN_NON_ISLAND_MAP_LINES = 4
    private const val MAX_NON_MAP_LINES_AFTER_ACTIVE_MAP = 12
    private const val MAX_LINE_CLASSIFY_CACHE = 2048

    private class CachedLineZone(
        val plainText: String,
        val hasButtons: Boolean,
        val hasShapeRect: Boolean,
        val hasProgressBarRect: Boolean,
        val isErrorLine: Boolean,
        val zone: TextZone?,
    ) {
        fun matches(line: ConsoleStyledLine): Boolean =
            hasButtons == line.hasButtons &&
                hasShapeRect == line.hasShapeRect &&
                hasProgressBarRect == line.hasProgressBarRect &&
                isErrorLine == line.isErrorLine &&
                plainText == line.plainText
    }

    /** L2 增量行分类缓存：复用旧回合未变控制台行的单行分区结果，长卷屏 O(1) 命中。 */
    private val lineZoneCache = ConcurrentHashMap<Long, CachedLineZone>(512)

    private fun classifyLineCached(line: ConsoleStyledLine): TextZone? {
        if (line.fromIsland || line.serial <= 0L) return classifyLine(line)
        val cached = lineZoneCache[line.serial]
        if (cached != null && cached.matches(line)) return cached.zone
        val computed = classifyLine(line)
        if (lineZoneCache.size >= MAX_LINE_CLASSIFY_CACHE) {
            lineZoneCache.clear()
        }
        lineZoneCache[line.serial] = CachedLineZone(
            plainText = line.plainText,
            hasButtons = line.hasButtons,
            hasShapeRect = line.hasShapeRect,
            hasProgressBarRect = line.hasProgressBarRect,
            isErrorLine = line.isErrorLine,
            zone = computed,
        )
        return computed
    }

    /** 将引擎 `DisplayLine` 转为带颜色、`<shape>` 块与按钮值的不可变 [ConsoleStyledLine]。 */
    fun buildStyledLine(line: LineBufferConsoleSink.DisplayLine): ConsoleStyledLine {
        val spans = ArrayList<ConsoleStyledSpan>(line.segments.size + 2)
        var isErrorLine = false
        var hasShapeRect = false
        var hasProgressBarRect = false
        var hasShapeSpace = false
        var hasInlineImage = false

        // 按半角列游标对齐非 HTML PRINTBUTTON / 自动按钮的提交值
        var segStartCol = 0
        for (seg in line.segments) {
            val isError = seg.kind == LineBufferConsoleSink.Kind.ERROR
            if (isError) isErrorLine = true
            if (seg.kind == LineBufferConsoleSink.Kind.HTML) {
                val parsed = ConsoleHtmlStripper.parseHtml(
                    html = seg.text,
                    baseColorRgb = seg.foreColor,
                    baseStyleMask = seg.styleMask,
                    isError = isError,
                )
                spans += parsed.spans
                if (parsed.hasShapeRect) hasShapeRect = true
                if (parsed.hasProgressBarRect) hasProgressBarRect = true
                if (parsed.hasShapeSpace) hasShapeSpace = true
                if (parsed.hasInlineImage) hasInlineImage = true
                segStartCol += CellWidth.visibleHtmlCells(seg.text)
            } else if (seg.text.isNotEmpty()) {
                val segCols = CellWidth.displayCells(seg.text)
                val segEndCol = segStartCol + segCols
                val isBtn = seg.kind == LineBufferConsoleSink.Kind.BUTTON
                val matchedBtn = if (isBtn) {
                    line.buttons.firstOrNull { b -> b.startCol < segEndCol && segStartCol < b.endCol }
                } else {
                    null
                }
                spans += ConsoleStyledSpan(
                    text = seg.text,
                    colorRgb = seg.foreColor,
                    styleMask = seg.styleMask,
                    isButton = isBtn || matchedBtn != null,
                    buttonValue = matchedBtn?.value?.toString(),
                    isError = isError,
                )
                segStartCol = segEndCol
            }
        }
        val plain = buildString {
            for (span in spans) append(span.text)
        }
        val hasButtons = line.buttons.isNotEmpty() ||
            line.htmlOptions.isNotEmpty() ||
            spans.any { it.isButton }
        return ConsoleStyledLine(
            serial = line.serial,
            plainText = plain,
            spans = spans,
            hasButtons = hasButtons,
            isErrorLine = isErrorLine,
            hasShapeRect = hasShapeRect,
            hasShapeSpace = hasShapeSpace,
            hasInlineImage = hasInlineImage,
            fromIsland = false,
            isTemporary = line.isTemporary,
            hasProgressBarRect = hasProgressBarRect,
        )
    }

    /** 将 `HTML_PRINT_ISLAND` 浮岛列表（如 `qol_MAP.ERB` 地图面板）解析为带 `fromIsland=true` 的行列表。 */
    fun buildIslandLines(islands: List<String>): List<ConsoleStyledLine> {
        if (islands.isEmpty()) return emptyList()
        val out = ArrayList<ConsoleStyledLine>()
        var seq = 0L
        for (island in islands) {
            for (subHtml in ConsoleHtmlStripper.splitHtmlLinesSimple(island)) {
                val parsed = ConsoleHtmlStripper.parseHtml(
                    html = subHtml,
                    baseColorRgb = DEFAULT_CONSOLE_RGB,
                    baseStyleMask = 0,
                    isError = false,
                )
                val plain = buildString {
                    for (s in parsed.spans) append(s.text)
                }
                if (plain.isBlank() &&
                    !parsed.hasShapeRect &&
                    !parsed.hasProgressBarRect &&
                    !parsed.hasInlineImage
                ) {
                    continue
                }
                out += ConsoleStyledLine(
                    serial = ISLAND_SERIAL_BASE + (++seq),
                    plainText = plain,
                    spans = parsed.spans,
                    hasButtons = parsed.spans.any { it.isButton },
                    isErrorLine = false,
                    hasShapeRect = parsed.hasShapeRect,
                    hasShapeSpace = parsed.hasShapeSpace,
                    hasInlineImage = parsed.hasInlineImage,
                    fromIsland = true,
                    isTemporary = false,
                    hasProgressBarRect = parsed.hasProgressBarRect,
                )
            }
        }
        return out
    }

    /**
     * 将一批按显示顺序排列的控制台行精细拆分为五分区 [TextZoneSnapshot]。
     */
    fun partition(lines: List<ConsoleStyledLine>): TextZoneSnapshot {
        if (lines.isEmpty()) return TextZoneSnapshot()

        val initialZones = Array<TextZone?>(lines.size) { null }
        var activeStatusSection: String? = null
        var latestTemporaryStatusText: String? = null

        for (idx in lines.indices) {
            val line = lines[idx]
            val trimmed = line.plainText.trim()
            if (line.isTemporary) {
                if (trimmed.isNotEmpty()) {
                    latestTemporaryStatusText = trimmed
                }
                initialZones[idx] = null
                continue
            }
            if (trimmed.isEmpty()) {
                activeStatusSection = null
                initialZones[idx] = null
                continue
            }
            if (isDividerLine(trimmed)) {
                initialZones[idx] = null
                continue
            }

            // 跟踪 `□ 素质 □` / `□ 服装 □` / `▼--[Look]--` / 行尾内联 `▼[－][Look]---` 等状态小节上下文
            val headerSec = CharacterStatusParser.parseSectionHeader(trimmed)
            if (headerSec != null && !isMapLine(line, trimmed)) {
                activeStatusSection = headerSec
                initialZones[idx] = TextZone.STATUS
                continue
            }
            val inlineTailSec = CharacterStatusParser.parseInlineTailSectionHeader(trimmed)
            if (HudLineParser.parseGroupLabel(trimmed) != null || isDialogueLine(trimmed)) {
                activeStatusSection = null
            }

            val baseZone = classifyLineCached(line)
            initialZones[idx] = if (
                baseZone == TextZone.STORY &&
                activeStatusSection != null &&
                !isDialogueLine(trimmed) &&
                trimmed.length <= 96
            ) {
                TextZone.STATUS
            } else {
                baseZone
            }
            if (inlineTailSec != null) {
                activeStatusSection = inlineTailSec
            }
        }

        // 地图块连续性修补：
        // 1) 夹在上下 MAP 行之间（跨度 ≤ 6 行）的非对白、非分隔线、非显式菜单组行全部并入 MAP，保住 32 行彩色地图完整不断裂；
        // 2) 紧贴地图块上下边缘（1 行）的稀疏地形/岸线/房间角标行一并吸纳进 MAP。
        coalesceMapBlocks(lines, initialZones)

        // 地图块最小行数校验与「仅保留当前活跃屏地图」剪枝：
        // - 零星 1~3 行误判退回原分区，绝不误触地图页签；
        // - 历史卷屏中早先回合遗留的旧地图或已被新对话/新状态淹没的陈旧地图直接剥离。
        val hasActiveMap = retainActiveMapBlock(lines, initialZones)

        // EraTW SOURCE_CHECK 结算会在 `欢乐(40)征服(20)被动(40)` / `好意 0 + 9 = 9` 等变动行上方打印单独的角色名（如 `你`、`蕾蒂`），
        // 将紧邻 DELTA 的孤立纯人名标题行一并归入 DELTA，避免零碎名字污染「剧情 · 对话」。
        absorbAdjacentDeltaHeaders(lines, initialZones)

        // 定位「当前最新屏状态帧」起点：
        // - 剧情区（STORY）保留完整卷屏历史供日志查阅；
        // - 状态区（STATUS）、HUD 与变动明细（DELTA）严格仅取当前最新一帧，彻底根除：
        //   ① 角色离开房间后仍残留旧回合名字与立绘信息；
        //   ② 多人场景下连续切人把两回合的 A/B 混成 4 人且能力/服装串台。
        val activeStatusStartIdx = computeActiveStatusStartIndex(lines, initialZones)
        val activeStatusStartSerial = lines.getOrNull(activeStatusStartIdx)?.serial ?: 0L

        val story = ArrayList<ZoneLine>()
        val status = ArrayList<ZoneLine>()
        val delta = ArrayList<ZoneLine>()
        val map = ArrayList<ZoneLine>()
        val system = ArrayList<ZoneLine>()
        val statusTextsForParser = ArrayList<String>(lines.size - activeStatusStartIdx)

        var lastStoryBlank = true
        for (idx in lines.indices) {
            val line = lines[idx]
            if (line.isTemporary) continue
            val trimmed = line.plainText.trim()
            val zone = initialZones[idx]
            if (trimmed.isEmpty() && zone != TextZone.MAP) {
                if (idx >= activeStatusStartIdx) statusTextsForParser += ""
                if (!lastStoryBlank && story.isNotEmpty()) {
                    story += ZoneLine(
                        serial = line.serial,
                        zone = TextZone.STORY,
                        plainText = "",
                        spans = emptyList(),
                    )
                    lastStoryBlank = true
                }
                continue
            }
            if (zone == null) continue
            val dialogue = zone == TextZone.STORY && isDialogueLine(trimmed)
            val parsedDialogue = if (dialogue) parseDialogueSpeaker(trimmed) else null
            val strippedBanner = if (zone == TextZone.STORY && !dialogue) stripDecorativeRuleBanner(trimmed) else null
            val heading = zone == TextZone.STORY && !dialogue && (strippedBanner != null || isHeadingLine(trimmed))
            val optionEcho = zone == TextZone.SYSTEM && !line.isErrorLine && isOptionEchoLine(line, trimmed)
            // 地图行保留原始前导空格以维持二维列坐标；装饰性标题行剥离尾部 ===/━━━ 避免换行刷屏
            val keptPlain = when {
                zone == TextZone.MAP -> line.plainText.trimEnd()
                strippedBanner != null -> strippedBanner
                else -> trimmed
            }
            val keptSpans = if (strippedBanner != null) {
                listOf(ConsoleStyledSpan(strippedBanner, line.spans.firstOrNull()?.colorRgb ?: DEFAULT_CONSOLE_RGB))
            } else {
                line.spans
            }
            val entry = ZoneLine(
                serial = line.serial,
                zone = zone,
                plainText = keptPlain,
                spans = keptSpans,
                isDialogue = dialogue,
                isError = line.isErrorLine,
                speaker = parsedDialogue?.first,
                dialogueBody = parsedDialogue?.second,
                isHeading = heading,
                isOptionEcho = optionEcho,
            )
            when (zone) {
                TextZone.STORY -> {
                    story += entry
                    lastStoryBlank = false
                }
                TextZone.STATUS -> {
                    if (idx >= activeStatusStartIdx) {
                        status += entry
                        statusTextsForParser += trimmed
                    }
                }
                TextZone.DELTA -> {
                    if (idx >= activeStatusStartIdx) delta += entry
                }
                TextZone.MAP -> map += entry
                TextZone.SYSTEM -> system += entry
            }
        }
        while (story.isNotEmpty() && story.last().plainText.isEmpty()) {
            story.removeAt(story.lastIndex)
        }

        val hud = HudLineParser.parseHud(statusTextsForParser)
        val characterStatus = CharacterStatusParser.parse(statusTextsForParser, hud)
        // 仅在最新状态条（体力/气力等）之后的尾部行里判定移动/外出提示，
        // 确保移动结束回到主界面后立即退出地图页签并切回「状态」，不被卷屏历史里的旧移动行粘住。
        val lastStatusBarIndex = lines.indexOfLast {
            !it.isTemporary && HudLineParser.parseBarLine(it.plainText.trim()) != null
        }
        val postStatusTail = if (lastStatusBarIndex >= 0) {
            lines.subList(lastStatusBarIndex + 1, lines.size).takeLast(36)
        } else {
            lines.takeLast(36)
        }
        val hasMoveScreenCue = postStatusTail.any { ln ->
            if (ln.isTemporary) return@any false
            val t = ln.plainText.trim()
            if (t.isEmpty()) return@any false
            t.contains("要去哪里呢") ||
                t.contains("要去哪裡呢") ||
                t.contains("どこに行きますか") ||
                t.contains("当前位置→[") ||
                t.contains("現在位置→[") ||
                t.contains("地图切换") ||
                t.contains("切換目的地顯示") ||
                t.contains("切换目的地显示") ||
                isMapRegionTabRow(t)
        }
        return TextZoneSnapshot(
            storyLines = story,
            statusLines = status,
            deltaLines = delta,
            mapLines = map,
            systemLines = system,
            hud = hud,
            characterStatus = characterStatus,
            temporaryStatusText = latestTemporaryStatusText,
            hasActiveMap = (hasActiveMap && map.isNotEmpty()) || hasMoveScreenCue,
            activeStatusStartSerial = activeStatusStartSerial,
        )
    }

    /**
     * 计算当前最新一帧状态区的起始下标：
     * 1. 以最后一次出现的日期行（`春之月 1日...` / `第47日... 所持金...`）作为主锚点；
     * 2. 若在最后日期行之后又切入了专职能力详情/建卡页（命令菜单行后出现 ≥3 行含 `□ 能力 □` / `名字:` / `体力(` 的状态块），
     *    则以该专职状态页首行为锚点；
     * 3. 全缓冲无日期行时回落到 0（兼容无日期头的单测或初始建卡页）。
     */
    private fun computeActiveStatusStartIndex(
        lines: List<ConsoleStyledLine>,
        zones: Array<TextZone?>,
    ): Int {
        var lastDateIdx = -1
        for (i in lines.lastIndex downTo 0) {
            if (lines[i].isTemporary) continue
            val t = lines[i].plainText.trim()
            if (t.isNotEmpty() && HudLineParser.parseDateLine(t) != null) {
                lastDateIdx = i
                break
            }
        }
        if (lastDateIdx < 0) return 0

        // 检测在最近一次日期行之后、最新一轮指令回显/按钮区之后是否进入了独立的 PRINT_STATE 能力详情页
        var lastCmdIdx = -1
        for (i in lines.lastIndex downTo (lastDateIdx + 1)) {
            if (zones[i] == TextZone.SYSTEM) {
                val t = lines[i].plainText.trim()
                if (isLastCommandLine(t) || isBracketCommandLine(t)) {
                    lastCmdIdx = i
                    break
                }
            }
        }
        if (lastCmdIdx > lastDateIdx) {
            var dedicatedStatusCount = 0
            var hasDedicatedHeader = false
            var firstDedicatedIdx = -1
            for (i in (lastCmdIdx + 1) until lines.size) {
                if (zones[i] == TextZone.STATUS) {
                    if (firstDedicatedIdx < 0) firstDedicatedIdx = i
                    dedicatedStatusCount++
                    val t = lines[i].plainText.trim()
                    if (CharacterStatusParser.parseSectionHeader(t) != null ||
                        t.startsWith("名字:") || t.startsWith("名字：") ||
                        t.startsWith("体力(")
                    ) {
                        hasDedicatedHeader = true
                    }
                }
            }
            if (hasDedicatedHeader && dedicatedStatusCount >= 3 && firstDedicatedIdx > lastCmdIdx) {
                return firstDedicatedIdx
            }
        }
        return lastDateIdx
    }

    private data class MapRun(
        val start: Int,
        val end: Int,
        val nonBlankCount: Int,
        val hasIsland: Boolean,
    )

    private fun retainActiveMapBlock(
        lines: List<ConsoleStyledLine>,
        zones: Array<TextZone?>,
    ): Boolean {
        val runs = ArrayList<MapRun>()
        var i = 0
        while (i < lines.size) {
            if (zones[i] != TextZone.MAP) {
                i++
                continue
            }
            val start = i
            var nonBlank = 0
            var hasIsland = false
            while (i < lines.size && zones[i] == TextZone.MAP) {
                val ln = lines[i]
                if (ln.plainText.isNotBlank() || ln.hasShapeRect) nonBlank++
                if (ln.fromIsland) hasIsland = true
                i++
            }
            runs += MapRun(start = start, end = i - 1, nonBlankCount = nonBlank, hasIsland = hasIsland)
        }
        if (runs.isEmpty()) return false

        val hasAnyIslandRun = runs.any { it.hasIsland }
        if (hasAnyIslandRun) {
            for (run in runs) {
                if (!run.hasIsland) {
                    if (run.nonBlankCount < MIN_NON_ISLAND_MAP_LINES) {
                        for (k in run.start..run.end) {
                            zones[k] = classifyNonMapLine(lines[k])
                        }
                    } else {
                        for (k in run.start..run.end) {
                            zones[k] = null
                        }
                    }
                }
            }
            return true
        }

        val validRuns = ArrayList<MapRun>()
        for (run in runs) {
            if (run.nonBlankCount < MIN_NON_ISLAND_MAP_LINES) {
                for (k in run.start..run.end) {
                    zones[k] = classifyNonMapLine(lines[k])
                }
            } else {
                validRuns += run
            }
        }
        if (validRuns.isEmpty()) return false

        // 仅保留最底端那一块连续地图，早期卷屏中的历史地图直接丢弃，不污染剧情区
        for (rIdx in 0 until validRuns.lastIndex) {
            val stale = validRuns[rIdx]
            for (k in stale.start..stale.end) {
                zones[k] = null
            }
        }

        val latestRun = validRuns.last()
        var storyAfter = 0
        var statusAfter = 0
        var nonMapAfter = 0
        for (k in (latestRun.end + 1) until lines.size) {
            val ln = lines[k]
            if (ln.isTemporary) continue
            val t = ln.plainText.trim()
            if (t.isEmpty()) continue
            val z = zones[k] ?: continue
            if (z == TextZone.MAP) continue
            nonMapAfter++
            when (z) {
                TextZone.STORY -> storyAfter++
                TextZone.STATUS -> statusAfter++
                else -> Unit
            }
        }
        val isStaleScrollback = storyAfter >= 3 ||
            (storyAfter >= 1 && statusAfter >= 3) ||
            nonMapAfter > MAX_NON_MAP_LINES_AFTER_ACTIVE_MAP
        if (isStaleScrollback) {
            for (k in latestRun.start..latestRun.end) {
                zones[k] = null
            }
            return false
        }
        return true
    }

    private fun coalesceMapBlocks(
        lines: List<ConsoleStyledLine>,
        zones: Array<TextZone?>,
    ) {
        var i = 0
        while (i < lines.size) {
            if (zones[i] != TextZone.MAP) {
                i++
                continue
            }
            var nextMap = i + 1
            while (nextMap < lines.size && zones[nextMap] != TextZone.MAP) {
                nextMap++
            }
            val gapLen = nextMap - i - 1
            if (nextMap < lines.size && gapLen in 1..6) {
                var canBridge = true
                for (k in (i + 1) until nextMap) {
                    if (!canAbsorbIntoMapBlock(lines[k], zones[k])) {
                        canBridge = false
                        break
                    }
                }
                if (canBridge) {
                    for (k in (i + 1) until nextMap) {
                        zones[k] = TextZone.MAP
                    }
                    i = nextMap
                    continue
                }
            }
            i++
        }

        // 吸纳紧贴地图块首尾 1~2 行的稀疏地形边缘行（如底部的道路/水岸 + 裸房间号 `52` / `２`）
        for (pass in 0..1) {
            for (idx in lines.indices) {
                if (zones[idx] == TextZone.MAP) continue
                val adjMap = (idx > 0 && zones[idx - 1] == TextZone.MAP) ||
                    (idx + 1 < lines.size && zones[idx + 1] == TextZone.MAP)
                if (adjMap && isSparseMapEdgeLine(lines[idx], zones[idx])) {
                    zones[idx] = TextZone.MAP
                }
            }
        }
    }

    private fun canAbsorbIntoMapBlock(line: ConsoleStyledLine, currentZone: TextZone?): Boolean {
        if (line.isTemporary) return false
        val trimmed = line.plainText.trim()
        if (trimmed.isEmpty()) return true
        if (line.isErrorLine) return false
        if (currentZone == TextZone.STATUS || currentZone == TextZone.DELTA) return false
        if (isProgressBarLine(line, trimmed)) return false
        if (isDividerLine(trimmed)) return false
        if (isDialogueLine(trimmed)) return false
        if (isHeadingLine(trimmed)) return false
        if (isMapRegionTabRow(trimmed)) return false
        // 排除底部或顶部的标准带括号长文字指令行（如 `[1999] 决定`、`[400] 移动  [999] 返回`）
        if (hasVerboseBracketCommand(trimmed)) return false
        return true
    }

    private fun isSparseMapEdgeLine(line: ConsoleStyledLine, currentZone: TextZone?): Boolean {
        if (line.isTemporary) return false
        val trimmed = line.plainText.trim()
        if (trimmed.isEmpty() || line.isErrorLine) return false
        if (currentZone == TextZone.STATUS || currentZone == TextZone.DELTA) return false
        if (isProgressBarLine(line, trimmed)) return false
        if (!canAbsorbIntoMapBlock(line, currentZone)) return false
        if (isEngineDiagnosticLine(trimmed) || isSystemNoticeLine(trimmed)) return false
        val coloredSpans = line.spans.count { it.colorRgb != DEFAULT_CONSOLE_RGB }
        val hasMapGlyph = trimmed.any {
            it in MAP_BOX_CHARS || it in MAP_VERT_CHARS || it in MAP_TILE_CHARS ||
                it in MAP_WATER_FLORA_CHARS || it == '='
        }
        val indented = line.plainText.startsWith(" ") || line.plainText.startsWith("　") || line.hasShapeSpace
        return (hasMapGlyph && (coloredSpans >= 1 || indented || line.hasButtons)) ||
            (coloredSpans >= 2 && indented)
    }

    /** 区分标准带文案的指令按钮（如 `[1999] 决定`、`[预览图切换(2)]`）与地图网格内的裸房间号（如 `69`、`[15]`）。 */
    private fun hasVerboseBracketCommand(trimmed: String): Boolean {
        var i = 0
        while (i < trimmed.length) {
            if (trimmed[i] == '[') {
                val close = trimmed.indexOf(']', i + 1)
                if (close > i + 1) {
                    val inner = trimmed.substring(i + 1, close).trim()
                    if (isSignedAsciiInt(inner)) {
                        // 若 `[1999]` 后面紧跟非框线文字（如 `[1999] 决定`），且整行不含框线字符，则是菜单指令行
                        val after = trimmed.substring(close + 1).trimStart()
                        val hasAnyBox = trimmed.any { it in MAP_BOX_CHARS || it in MAP_VERT_CHARS || it in MAP_TILE_CHARS }
                        if (!hasAnyBox && after.isNotEmpty() && after[0] != '[') {
                            return true
                        }
                    } else if (inner.length >= 3 && inner.any { it.isLetter() }) {
                        val hasAnyBox = trimmed.any { it in MAP_BOX_CHARS || it in MAP_VERT_CHARS || it in MAP_TILE_CHARS }
                        if (!hasAnyBox) return true
                    }
                    i = close + 1
                    continue
                }
            }
            i++
        }
        return false
    }

    /**
     * 判定单行的目标分区；纯视觉分隔线、临时状态行或纯图片空文本行返回 `null`。
     */
    fun classifyLine(line: ConsoleStyledLine): TextZone? {
        if (line.isTemporary) return null
        val trimmed = line.plainText.trim()
        if (trimmed.isEmpty()) return null
        if (isDividerLine(trimmed)) return null

        // 1. 引擎错误行一律进系统区
        if (line.isErrorLine) return TextZone.SYSTEM

        // 2. 进度条/彩条状态行优先锁定 STATUS，严禁被地图或剧情误吸
        if (isProgressBarLine(line, trimmed)) return TextZone.STATUS

        // 3. 2D 彩色地图行（浮岛地图 / <shape> 地形网格 / 框线房间图）归入 MAP
        if (isMapLine(line, trimmed)) return TextZone.MAP

        return classifyNonMapLine(line)
    }

    private fun classifyNonMapLine(line: ConsoleStyledLine): TextZone? {
        if (line.isTemporary) return null
        val trimmed = line.plainText.trim()
        if (trimmed.isEmpty() || isDividerLine(trimmed)) return null
        if (line.isErrorLine) return TextZone.SYSTEM
        if (isProgressBarLine(line, trimmed)) return TextZone.STATUS

        // 明确的对白/口上行优先保护，强制进纯净剧情区
        if (!line.hasButtons && !line.hasShapeRect && isDialogueLine(trimmed)) return TextZone.STORY

        // 属性增减、参数获得、消耗结算与时间流逝（彻底从左栏剧情剥离，进 DELTA）
        if (!line.hasButtons && isDeltaLine(trimmed)) return TextZone.DELTA

        // 明确的组标签 / 执行中 / 上回指令（含全角 `＜上回指令:...＞`） / 引擎初始化诊断 / 数字指令菜单行进系统区
        if (HudLineParser.parseGroupLabel(trimmed) != null ||
            HudLineParser.parseExecuting(trimmed) != null ||
            HudLineParser.parseLastCommand(trimmed) != null ||
            isLastCommandLine(trimmed) ||
            isEngineDiagnosticLine(trimmed) ||
            isBracketCommandLine(trimmed)
        ) {
            return TextZone.SYSTEM
        }

        // 丰富的人物与目标状态行（HUD、无空格数值条、短标签条、能力感觉表、素质特征、服装外观）
        if (isStatusLine(trimmed)) return TextZone.STATUS

        // 带按钮的指令选项行或明确的系统提示通知
        if (line.hasButtons || isSystemNoticeLine(trimmed)) {
            return TextZone.SYSTEM
        }

        // 其余全部作为纯净剧情 / 旁白叙述正文
        return TextZone.STORY
    }

    /**
     * 识别 EraTW 各类彩色/字符进度条行（含 `HTML_COLORBAR` 4 参 `<shape type='rect'>`、
     * 带角色前缀的 `灵梦 体力 ████ (2000/2000)`、以及 `情绪`/`理性`/`TSP`/`快C~M`/`工作量` 等参数条）。
     */
    fun isProgressBarLine(line: ConsoleStyledLine, trimmed: String): Boolean {
        if (line.hasProgressBarRect) return true
        if (trimmed.isEmpty()) return false
        if (!line.hasShapeRect && isDialogueLine(trimmed)) return false
        if (HudLineParser.parseBarLine(trimmed) != null) return true
        if (CharacterStatusParser.scanGaugeTokens(trimmed, requireLeadingGauge = false).isNotEmpty()) return true
        val hasBarGlyph = hasGaugeGlyph(trimmed)
        val hasFraction = hasFractionParen(trimmed)
        if (hasBarGlyph && hasFraction) return true
        if (PROGRESS_BAR_KEYWORDS.any { trimmed.contains(it) } &&
            (line.hasShapeRect || hasBarGlyph || hasFraction)
        ) {
            return true
        }
        return false
    }

    /**
     * 识别 2D 彩色地图行（`DRAW_COLOREDMAP`、`qol_MAP`、ASCII/Unicode 房间框线图）：
     * - 首先无条件排除任何进度条/状态条行；
     * - `HTML_PRINT_ISLAND` 浮岛中的图形/多按钮地图行；
     * - 含非进度条 `<shape type='rect'>` 色块地形段（严格要求多色块或带按钮/框线）；
     * - 含 ≥3 个制表框线字符（`┌─┐│└┘┼┏━┓┃`）或高密度非进度条地图地形色块（`█▓▒░■□田炎`）。
     */
    fun isMapLine(line: ConsoleStyledLine, trimmed: String): Boolean {
        if (isProgressBarLine(line, trimmed)) return false
        if (trimmed.contains("少女祈祷中") || trimmed.startsWith("Loading", ignoreCase = true)) return false
        if (!line.fromIsland && !line.hasShapeRect && isDialogueLine(trimmed)) return false
        if (HudLineParser.parseDateLine(trimmed) != null || HudLineParser.parseExpLine(trimmed) != null) return false

        if (line.fromIsland && !line.hasProgressBarRect &&
            (line.hasShapeRect || line.hasShapeSpace || line.hasButtons)
        ) {
            return true
        }

        var boxStructChars = 0
        var boxVertChars = 0
        var boxHorizChars = 0
        var stairEqChars = 0
        var tileChars = 0
        var waterFloraChars = 0
        if (line.spans.isNotEmpty()) {
            for (span in line.spans) {
                val countTiles = !span.isProgressBarBlock
                for (c in span.text) {
                    when {
                        c in MAP_BOX_CHARS -> boxStructChars++
                        c in MAP_VERT_CHARS -> boxVertChars++
                        c == '─' || c == '━' || c == '═' || c == '―' || c == '—' || c == '￣' || c == '＿' -> boxHorizChars++
                        c == '=' -> stairEqChars++
                        countTiles && c in MAP_TILE_CHARS -> tileChars++
                        c in MAP_WATER_FLORA_CHARS -> waterFloraChars++
                    }
                }
            }
        } else {
            for (c in trimmed) {
                when {
                    c in MAP_BOX_CHARS -> boxStructChars++
                    c in MAP_VERT_CHARS -> boxVertChars++
                    c == '─' || c == '━' || c == '═' || c == '―' || c == '—' || c == '￣' || c == '＿' -> boxHorizChars++
                    c == '=' -> stairEqChars++
                    c in MAP_TILE_CHARS -> tileChars++
                    c in MAP_WATER_FLORA_CHARS -> waterFloraChars++
                }
            }
        }
        val structAndVert = boxStructChars + boxVertChars
        val effectiveHoriz = boxHorizChars + if (structAndVert >= 1) stairEqChars else 0
        val totalBoxChars = if (structAndVert >= 1) structAndVert + effectiveHoriz else 0

        val shapeSpans = line.spans.count { it.isShapeBlock }
        if (line.hasShapeRect && !line.hasProgressBarRect &&
            (shapeSpans >= 3 || (shapeSpans >= 2 && (line.hasButtons || totalBoxChars >= 2)))
        ) {
            return true
        }
        if (totalBoxChars >= 3) return true
        if (structAndVert >= 2 && (line.hasButtons || tileChars >= 1 || waterFloraChars >= 1 || line.spans.size >= 3)) {
            return true
        }
        val coloredSpans = line.spans.count { it.colorRgb != DEFAULT_CONSOLE_RGB }
        if (tileChars >= 3 && (coloredSpans >= 1 || line.hasButtons || line.hasShapeSpace || structAndVert >= 1)) {
            return true
        }
        if ((tileChars + waterFloraChars) >= 3 && coloredSpans >= 2) {
            return true
        }
        // 纯文字地形填充行（森森森 / 林林林 / 竹竹竹 / ▲▲ / 地下 等），彻底杜绝泄漏进剧情对话区
        if (isAsciiTerrainMapLine(trimmed)) {
            return true
        }
        if ((trimmed.startsWith("【") && trimmed.endsWith("】") && trimmed.contains("地图") && trimmed.length <= 24) ||
            trimmed.startsWith("地图图例")
        ) {
            return true
        }
        return false
    }

    /**
     * 识别 EraTW 彩色/字符地图中纯汉字或三角符号构成的地貌填充行与楼层标题行，
     * 防止在关闭原版地图或切换子区域时漏入「剧情 · 对话」。
     */
    internal fun isAsciiTerrainMapLine(trimmed: String): Boolean {
        if (trimmed.isEmpty() || isDialogueLine(trimmed)) return false
        var terrainCount = 0
        var nonSpaceCount = 0
        for (c in trimmed) {
            if (c.isWhitespace()) continue
            nonSpaceCount++
            if (c in ASCII_TERRAIN_CHARS) terrainCount++
        }
        if (nonSpaceCount == 0) return false
        if (trimmed.startsWith('■') && trimmed.endsWith('■') &&
            (trimmed.all { it.isWhitespace() || it == '■' || it == '□' } ||
                (trimmed.length >= 8 && trimmed.any { it in "┌┐└┘├┤┬┴┼─━│┃═║╔╗╚╝" }))
        ) {
            return true
        }
        if (terrainCount >= 6 && terrainCount * 10 >= nonSpaceCount * 6) return true
        // 独立楼层标头行（如 `二阶    一阶`、`地下`、`二階  一階`）
        if (trimmed.length <= 28 && !trimmed.contains('。') && !trimmed.contains('！')) {
            val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (tokens.isNotEmpty() && tokens.all { it in MAP_FLOOR_LABELS }) {
                return true
            }
        }
        return false
    }

    /**
     * 识别属性增加 / 参数增减 / 体力气力消耗 / 经验宝珠获得 / 好感信赖变动行。
     *
     * 覆盖形态：
     * - 单项或多项增减：`好感度 +5`、`欢乐 +120   好意 +300`、`会话经验 +1(灵梦)`、`快Ｃ +500`
     * - 括号消耗行：`(体力-50 气力-80)`、`（体力-100　气力-50）`
     * - 叙述式结算通知：`好感度上升了 10`、`信赖度下降了 2`、`获得了 [恋慕]`、`时间经过了 10分钟`、`技巧上升到了 Lv2`
     */
    fun isDeltaLine(trimmed: String): Boolean {
        if (trimmed.isEmpty() || trimmed.length > 120) return false
        if (isDialogueLine(trimmed)) return false
        // 排除带分母的当前状态进度条（如 `体力 ( 3249/ 3845)`）和标准日期/地点行
        if (HudLineParser.parseDateLine(trimmed) != null || HudLineParser.parsePlaceLine(trimmed) != null) return false
        if (HudLineParser.parseBarLine(trimmed) != null) return false
        val deltaCount = countStatDeltaTokens(trimmed)
        if (deltaCount == 0 && HudLineParser.parseExpLine(trimmed) != null) return false

        // 1. 括号包裹的回合消耗行：`(体力-50 气力-80)` / `（气力+100）`、纯时间推进 `+60分`、
        //    PALAM 结算等式 `好意 0 + 9 = 9`、`优越 0 + 6 = 6`、以及 `会话累计值=75`
        if ((trimmed.startsWith("+") || trimmed.startsWith("＋")) &&
            trimmed.length <= 10 &&
            (trimmed.endsWith("分") || trimmed.endsWith("分钟") || trimmed.endsWith("小时")) &&
            hasAsciiDigit(trimmed)
        ) {
            return true
        }
        if (isPalamEquationDeltaLine(trimmed)) return true
        if (isSourceRatioDeltaLine(trimmed)) return true
        if (trimmed.contains("累计值=") || trimmed.contains("累计值＝")) return true
        if ((trimmed.startsWith("(") && trimmed.endsWith(")")) ||
            (trimmed.startsWith("（") && trimmed.endsWith("）"))
        ) {
            if (countStatDeltaTokens(trimmed) >= 1) return true
        }

        // 2. 明确的上升/下降/获得/时间经过结算短句（≤ 56 字，且不是长段剧情描写）
        if (trimmed.length <= 56) {
            for (kw in DELTA_PHRASE_KEYWORDS) {
                if (trimmed.contains(kw)) return true
            }
            // 等级提升箭头：`技巧 Lv1 -> Lv2` 或 `好感度: 100 → 115`
            if ((trimmed.contains("->") || trimmed.contains("→")) &&
                (trimmed.contains("Lv") || hasStatKeywordPrefix(trimmed))
            ) {
                return true
            }
        }

        // 3. 含 `属性名 +数值` / `属性名 -数值` token：
        //    - 多列数值变动（≥2 处增减 token，如 `欢乐 +120   好意 +240   恭顺 +50`）直接命中；
        //    - 单项短增减（≤ 42 字，如 `好感度 +5`、`会话经验 +1(灵梦)`、`恭顺的珠 +120`）不含分母 `/` 即命中。
        if (deltaCount >= 2 && !trimmed.contains('/')) return true
        if (deltaCount == 1 && trimmed.length <= 42 && !trimmed.contains('/')) {
            // 排除诸如 `命莲寺 - 别馆`（减号后不是数字，countStatDeltaTokens 已要求紧跟数字）
            return true
        }
        return false
    }

    /**
     * 识别引擎启动 / 词典 / 行宽警告 / 数据库加载等非剧情技术诊断行。
     */
    fun isEngineDiagnosticLine(trimmed: String): Boolean {
        for (kw in ENGINE_DIAGNOSTIC_KEYWORDS) {
            if (trimmed.contains(kw)) return true
        }
        return false
    }

    /**
     * 识别角色对白/口上行：
     * - 以 `「` / `『` / `“` / `"` 开头；
     * - 或呈 `说话人「…` / `说话人：「…` / `说话人:「…` 形态（前缀长度 ≤ 12 且不含方括号）。
     */
    fun isDialogueLine(trimmed: String): Boolean {
        if (trimmed.isEmpty()) return false
        val first = trimmed[0]
        if (first == '「' || first == '『' || first == '“' || first == '"') return true

        val quoteIdx = indexOfDialogueQuote(trimmed)
        if (quoteIdx in 1..12) {
            val prefix = trimmed.substring(0, quoteIdx)
            if (prefix.none { it == '[' || it == ']' || it == '【' || it == '】' || it == '<' || it == '>' }) {
                if (!prefix.startsWith("执行中") &&
                    !prefix.startsWith("提示") &&
                    !prefix.startsWith("系统") &&
                    !prefix.startsWith("上回")
                ) {
                    return true
                }
            }
        }
        return false
    }

    /** 从对白行剥离说话人名与对白正文。 */
    fun parseDialogueSpeaker(trimmed: String): Pair<String?, String> {
        if (trimmed.isEmpty()) return null to trimmed
        val first = trimmed[0]
        if (first == '「' || first == '『' || first == '“' || first == '"') {
            return null to trimmed
        }
        val quoteIdx = indexOfDialogueQuote(trimmed)
        if (quoteIdx in 1..12) {
            val rawSpeaker = trimmed.substring(0, quoteIdx)
                .trimEnd(':', '：', ' ', '　', '\t')
                .trim()
            if (rawSpeaker.isNotEmpty()) {
                return rawSpeaker to trimmed.substring(quoteIdx)
            }
        }
        return null to trimmed
    }

    /** 识别居中标题 / 幕间提示行（如 `★★请选择游戏模式★★`、`◆ 序章 ◆`、`■ 标题 ■`）。 */
    fun isHeadingLine(trimmed: String): Boolean {
        if (trimmed.length < 4 || trimmed.length > 48) return false
        if (CharacterStatusParser.parseSectionHeader(trimmed) != null) return false
        return (trimmed.startsWith("★") && trimmed.endsWith("★")) ||
            (trimmed.startsWith("☆") && trimmed.endsWith("☆")) ||
            (trimmed.startsWith("◆") && trimmed.endsWith("◆")) ||
            (trimmed.startsWith("●") && trimmed.endsWith("●"))
    }

    /**
     * 判定某条系统区行是否仅是与选项按钮重复的纯指令回显（或孤立组头）。
     */
    fun isOptionEchoLine(line: ConsoleStyledLine, trimmed: String): Boolean {
        if (line.isErrorLine) return false
        if (HudLineParser.parseExecuting(trimmed) != null) return false
        if (HudLineParser.parseLastCommand(trimmed) != null) return true
        if (isLastCommandLine(trimmed)) return true
        if (isEngineDiagnosticLine(trimmed)) return false
        for (prefix in SYSTEM_PREFIXES) {
            if (trimmed.startsWith(prefix)) return false
        }
        return line.hasButtons ||
            isBracketCommandLine(trimmed) ||
            HudLineParser.parseGroupLabel(trimmed) != null
    }

    /** 纯分隔线（`----`、`====`、`━━━━`、`────`、`****`、`____`、`····` 等，长度 ≥ 3）。 */
    fun isDividerLine(trimmed: String): Boolean {
        if (trimmed.length < 3) return false
        var ruleCount = 0
        for (c in trimmed) {
            if (c == ' ' || c == '　' || c == '\t') continue
            if (c in DIVIDER_CHARS) {
                ruleCount++
            } else {
                return false
            }
        }
        return ruleCount >= 3
    }

    private fun isStatusLine(trimmed: String): Boolean {
        // 地图据点区域切换标签行（如 `[博丽神社] [命莲寺] [人间之里] [雾之湖～红魔馆]`）绝不能当作在场角色状态行
        if (isMapRegionTabRow(trimmed)) return false

        if (HudLineParser.parseDateLine(trimmed) != null) return true
        if (HudLineParser.parsePlaceLine(trimmed) != null) return true
        if (HudLineParser.parseBarLine(trimmed) != null) return true
        if (HudLineParser.parseExpLine(trimmed) != null) return true
        if (HudLineParser.parseWorkLine(trimmed) != null) return true
        if (HudLineParser.parseProtagonistMarker(trimmed) != null) return true
        if (HudLineParser.parseStatRow(trimmed) != null) return true
        if (HudLineParser.parseBuffChips(trimmed) != null) return true
        if (HudLineParser.parseFortune(trimmed) != null) return true
        if (HudLineParser.parsePresentNames(trimmed) != null) return true

        // EraTW 单目标括弧状态行：`清兰(好感度: G 0, 信赖度: G 0 孩子个数:0 受孕: 〇 可吃饭 可吃点心) 愤怒:`
        if ((trimmed.contains("好感度:") || trimmed.contains("好感度：") ||
                trimmed.contains("信赖度:") || trimmed.contains("信赖度：")) &&
            !isDialogueLine(trimmed)
        ) {
            return true
        }

        // 补齐无空格括号进度条 `体力( 2000/ 2000)` 与短标签 `体 3845 气 4545`
        if (CharacterStatusParser.scanGaugeTokens(trimmed, requireLeadingGauge = true).isNotEmpty()) return true
        // 补齐小节头 `□ 素质 □` / `▼--[Status]--`
        if (CharacterStatusParser.parseSectionHeader(trimmed) != null) return true
        // 补齐多列能力/感觉/技能/经验/刻印表 `C感觉: G 0  V感觉: G 0...`
        if (CharacterStatusParser.isAbilityGridLine(trimmed)) return true
        // 补齐服装行 `【上半身】… / 【下半身】…`
        if (CharacterStatusParser.parseClothingLine(trimmed, inClothingSection = false, out = ArrayList())) return true
        // 补齐素质/特征行 `性的特征:…` 或连续 ≥3 枚 `[特质]` 标签行
        if (CharacterStatusParser.parseTraitLine(trimmed, activeSection = null, out = LinkedHashMap())) return true
        // 房间清洁度行 `绀野琳私室  清洁度:中`
        if (trimmed.contains("清洁度:") || trimmed.contains("清洁度：")) {
            if (trimmed.length <= 64) return true
        }
        // 独立天气 / 气温 / 进食提示行（Route A 跳过前置日期后单独落行）：`― 多云 ―☁ 气温10.3℃ <可吃饭 可吃点心>`
        if (isStandaloneWeatherStatusLine(trimmed)) return true

        if (trimmed.startsWith("▼--[") || trimmed.startsWith("▲--[")) return true
        for (prefix in STATUS_PREFIXES) {
            if (trimmed.startsWith(prefix)) return true
        }
        if (trimmed.contains("危险日前") || trimmed.contains("危险日") || trimmed.contains("安全日")) {
            if (trimmed.length <= 48) return true
        }
        if (hasGaugeGlyph(trimmed) && hasAsciiDigit(trimmed)) return true
        return false
    }

    /**
     * 识别独立的天气 / 气温 / 进食状态行（不含前置日期时易被误归入剧情对话区）。
     */
    internal fun isStandaloneWeatherStatusLine(trimmed: String): Boolean {
        if (trimmed.isEmpty() || trimmed.length > 96 || isDialogueLine(trimmed)) return false
        if ((trimmed.contains("气温") || trimmed.contains("気温")) &&
            (hasAsciiDigit(trimmed) || trimmed.contains('℃') || trimmed.contains('°'))
        ) {
            return true
        }
        return trimmed.contains("<可吃饭") ||
            trimmed.contains("<可吃点心") ||
            trimmed.contains("<不可吃饭") ||
            trimmed.contains("<食事可") ||
            trimmed.contains("<空腹")
    }

    /**
     * 识别 EraTW SOURCE 结算比例行（如 `欢乐(40)征服(20)被动(40)`、`情爱(120)性行动(30)`）：
     * 整行由 ≥ 2 个 `短词(数字)` 紧贴/空格串联而成，无任何对话或句末标点。
     */
    private fun isSourceRatioDeltaLine(trimmed: String): Boolean {
        if (trimmed.length < 6 || trimmed.length > 96) return false
        if (trimmed.indexOf('(') < 0 && trimmed.indexOf('（') < 0) return false
        var i = 0
        var pairs = 0
        val n = trimmed.length
        while (i < n) {
            while (i < n && (trimmed[i] == ' ' || trimmed[i] == '\t' || trimmed[i] == '　')) i++
            if (i >= n) break
            val labelStart = i
            while (i < n && trimmed[i] != '(' && trimmed[i] != '（' &&
                trimmed[i] != ' ' && trimmed[i] != '\t' && trimmed[i] != '　'
            ) {
                val c = trimmed[i]
                if (c == '。' || c == '！' || c == '？' || c == '「' || c == '『' || c == '、' || c == '，') {
                    return false
                }
                i++
            }
            val labelLen = i - labelStart
            if (labelLen !in 1..8 || i >= n) return false
            val openChar = trimmed[i]
            if (openChar != '(' && openChar != '（') return false
            i++
            if (i < n && (trimmed[i] == '+' || trimmed[i] == '-')) i++
            val numStart = i
            while (i < n && trimmed[i] in '0'..'9') i++
            if (i == numStart || i >= n) return false
            val closeChar = trimmed[i]
            if (closeChar != ')' && closeChar != '）') return false
            i++
            pairs++
        }
        return pairs >= 2
    }

    /**
     * 将紧贴 `DELTA` 结算行上方的孤立角色名行（如 `你`、`蕾蒂`）吸收进 `DELTA`，不污染剧情对话。
     */
    private fun absorbAdjacentDeltaHeaders(
        lines: List<ConsoleStyledLine>,
        zones: Array<TextZone?>,
    ) {
        for (idx in lines.indices) {
            if (zones[idx] != TextZone.STORY) continue
            val t = lines[idx].plainText.trim()
            if (!isBareShortNameHeader(t)) continue
            var hasNearbyDelta = false
            var seen = 0
            for (k in (idx + 1) until lines.size) {
                val z = zones[k] ?: continue
                seen++
                if (z == TextZone.DELTA) {
                    hasNearbyDelta = true
                    break
                }
                if (seen >= 2) break
            }
            if (!hasNearbyDelta) {
                var upSeen = 0
                for (k in (idx - 1) downTo 0) {
                    val z = zones[k] ?: continue
                    upSeen++
                    if (z == TextZone.DELTA) {
                        hasNearbyDelta = true
                        break
                    }
                    if (upSeen >= 2) break
                }
            }
            if (hasNearbyDelta) {
                zones[idx] = TextZone.DELTA
            }
        }
    }

    private fun isBareShortNameHeader(t: String): Boolean {
        if (t.isEmpty() || t.length > 8) return false
        for (c in t) {
            if (c.isWhitespace() || c in '0'..'9' ||
                c == '。' || c == '！' || c == '？' || c == '，' || c == '、' ||
                c == '「' || c == '」' || c == '『' || c == '』' || c == '.' ||
                c == '…' || c == ':' || c == '：' || c == '[' || c == ']' ||
                c == '(' || c == ')' || c == '（' || c == '）' || c == '!' || c == '?'
            ) {
                return false
            }
        }
        return true
    }

    /** 识别 EraTW 回合末 PALAM 结算等式行，如 `好意     0          + 9          =   9`。 */
    private fun isPalamEquationDeltaLine(trimmed: String): Boolean {
        if (trimmed.length > 64) return false
        val eqIdx = trimmed.indexOf('=')
        if (eqIdx <= 2 || eqIdx >= trimmed.lastIndex) return false
        val afterEq = trimmed.substring(eqIdx + 1).trim()
        if (!isSignedAsciiInt(afterEq)) return false
        val beforeEq = trimmed.substring(0, eqIdx)
        val opIdx = beforeEq.lastIndexOf('+').let { if (it > 0) it else beforeEq.lastIndexOf('-') }
        if (opIdx <= 0) return false
        val deltaPart = beforeEq.substring(opIdx + 1).trim()
        return isSignedAsciiInt(deltaPart)
    }

    private fun isLastCommandLine(trimmed: String): Boolean =
        trimmed.startsWith("<上回指令") || trimmed.startsWith("＜上回指令")

    /**
     * 剥离 EraTW 装饰性长规则标题行（如 `== 三妖精之家 ========...`、`□ 存档管理 □━━━━━━...`）的尾部重复符号，
     * 转为干净短标题交由 Heading 样式渲染，避免满屏换行 `===` / `━━━`。
     */
    private fun stripDecorativeRuleBanner(trimmed: String): String? {
        if (trimmed.length < 12) return null
        var trailingRules = 0
        var i = trimmed.lastIndex
        while (i >= 0 && trimmed[i] in DIVIDER_CHARS) {
            trailingRules++
            i--
        }
        if (trailingRules < 6) return null
        val core = trimmed.substring(0, i + 1)
            .trim()
            .trimStart('=', '━', '─', '-', '□', '■', '◆', ' ')
            .trimEnd('=', '━', '─', '-', '□', '■', '◆', ' ')
            .trim()
        return core.takeIf { it.length in 1..28 }
    }

    private fun isSystemNoticeLine(trimmed: String): Boolean {
        for (prefix in SYSTEM_PREFIXES) {
            if (trimmed.startsWith(prefix)) return true
        }
        return false
    }

    /** 识别无 `hasButtons` 标记回落路径里的指令选项行（如 `[100] 对话  [101] 泡茶` 或 `[0] 返回`）。 */
    private fun isBracketCommandLine(trimmed: String): Boolean {
        var i = 0
        var numericBrackets = 0
        while (i < trimmed.length) {
            if (trimmed[i] == '[') {
                val close = trimmed.indexOf(']', i + 1)
                if (close > i + 1) {
                    val inner = trimmed.substring(i + 1, close).trim()
                    if (isSignedAsciiInt(inner)) {
                        numericBrackets++
                        if (numericBrackets >= 2) return true
                        if (i == 0 && trimmed.length <= 36) return true
                    }
                    i = close + 1
                    continue
                }
            }
            i++
        }
        return false
    }

    private fun indexOfDialogueQuote(s: String): Int {
        for (i in s.indices) {
            val c = s[i]
            if (c == '「' || c == '『') return i
        }
        return -1
    }

    private fun hasGaugeGlyph(s: String): Boolean {
        for (c in s) {
            if (c in GAUGE_CHARS) return true
        }
        return false
    }

    /** 零正则识别括号分数 `( 2000/ 2000)` / `(-50/ 2000)` / `（100/100）`。 */
    private fun hasFractionParen(s: String): Boolean {
        val n = s.length
        var i = 0
        while (i < n) {
            val ch = s[i]
            if (ch == '(' || ch == '（') {
                var j = i + 1
                while (j < n && (s[j] == ' ' || s[j] == '　' || s[j] == '\t')) j++
                if (j < n && (s[j] == '-' || s[j] == '+')) j++
                val numStart = j
                while (j < n && s[j] in '0'..'9') j++
                if (j > numStart) {
                    while (j < n && (s[j] == ' ' || s[j] == '　' || s[j] == '\t')) j++
                    if (j < n && s[j] == '/') {
                        j++
                        while (j < n && (s[j] == ' ' || s[j] == '　' || s[j] == '\t')) j++
                        if (j < n && (s[j] == '-' || s[j] == '+')) j++
                        val denStart = j
                        while (j < n && s[j] in '0'..'9') j++
                        if (j > denStart) {
                            while (j < n && (s[j] == ' ' || s[j] == '　' || s[j] == '\t')) j++
                            if (j < n && (s[j] == ')' || s[j] == '）')) return true
                        }
                    }
                }
            }
            i++
        }
        return false
    }

    private fun hasAsciiDigit(s: String): Boolean {
        for (c in s) {
            if (c in '0'..'9') return true
        }
        return false
    }

    private fun isSignedAsciiInt(s: String): Boolean {
        if (s.isEmpty()) return false
        var start = 0
        if (s[0] == '-' || s[0] == '+') {
            if (s.length == 1) return false
            start = 1
        }
        for (i in start until s.length) {
            if (s[i] !in '0'..'9') return false
        }
        return true
    }

    /** 统计一行中形如 `体力-50`、`好感度 +10`、`EXP+1` 的数值增减 token 个数。 */
    private fun countStatDeltaTokens(s: String): Int {
        var count = 0
        var i = 1
        while (i < s.length - 1) {
            val c = s[i]
            if (c == '+' || c == '＋' || c == '-' || c == '－') {
                // 允许符号与数字之间夹至多 1 个空格（如 `好感度 + 5` 不常见，常见是 `好感度 +5` 或 `体力-50`）
                val digitIdx = if (s[i + 1] in '0'..'9') {
                    i + 1
                } else if (s[i + 1] == ' ' && i + 2 < s.length && s[i + 2] in '0'..'9' && (c == '+' || c == '＋')) {
                    i + 2
                } else {
                    -1
                }
                if (digitIdx > 0) {
                    // 回看符号前一个非空白字符：不能是数字、左括号、方括号或斜杠（排除日期 `2026-12`、`[-1]`、`10/20`）
                    var p = i - 1
                    while (p >= 0 && (s[p] == ' ' || s[p] == '　' || s[p] == '\t')) p--
                    if (p >= 0) {
                        val prev = s[p]
                        if (prev !in '0'..'9' && prev != '(' && prev != '（' && prev != '[' && prev != '/' && prev != '<') {
                            count++
                            i = digitIdx + 1
                            while (i < s.length && s[i] in '0'..'9') i++
                            continue
                        }
                    }
                }
            }
            i++
        }
        return count
    }

    private fun hasStatKeywordPrefix(s: String): Boolean =
        DELTA_STAT_PREFIXES.any { s.startsWith(it) }

    /**
     * 识别幻想乡大地图区域切换标签行（如 `[博丽神社] [命莲寺] [人间之里] [雾之湖～红魔馆]`），
     * 防止被误识别为在场角色名或角色素质芯片。
     */
    fun isMapRegionTabRow(trimmed: String): Boolean {
        val tokens = HudLineParser.parsePresentNames(trimmed) ?: return false
        if (tokens.size < 2) return false
        var regionHits = 0
        for (token in tokens) {
            if (isMapRegionName(token)) regionHits++
        }
        return regionHits >= 2
    }

    fun isMapRegionName(label: String): Boolean {
        val clean = label.trim()
        if (clean.isEmpty()) return false
        if (clean.contains('～') && MAP_REGION_KEYWORDS.any { clean.contains(it) }) return true
        return MAP_REGION_KEYWORDS.any { clean == it || clean.endsWith(it) || clean.startsWith(it) }
    }

    private val DIVIDER_CHARS = setOf(
        '-', '=', '_', '*', '~', '─', '━', '═', '－', '＝', '＿', '￣', '·', '・', '…', '―', '—',
    )

    private val GAUGE_CHARS = setOf(
        '▁', '▂', '▃', '▄', '▅', '▆', '▇', '█', '▉', '▊', '▋', '▌', '▍', '▎', '▏',
    )

    private val MAP_BOX_CHARS = setOf(
        '┌', '┐', '└', '┘', '├', '┤', '┬', '┴', '┼',
        '┏', '┓', '┗', '┛', '┣', '┫', '┳', '┻', '╋',
        '╔', '╗', '╚', '╝', '╠', '╣', '╦', '╩', '╬',
    )

    private val MAP_VERT_CHARS = setOf(
        '│', '┃', '║', '｜', '|',
    )

    private val MAP_TILE_CHARS = setOf(
        '█', '▓', '▒', '░', '■', '□', '▣', '▤', '▥', '▦', '▧', '▨', '▩', '▪', '▫', '⌂', '⛩',
        '田', '炎', '≡',
    )

    private val MAP_WATER_FLORA_CHARS = setOf(
        '∽', '～', '◎', '○', '｡',
    )

    private val ASCII_TERRAIN_CHARS = setOf(
        '森', '林', '木', '竹', '山', '川', '水', '波', '海', '湖',
        '花', '草', '岩', '石', '雲', '云', '桜', '樱', '畑', '砂',
        '▲', '△', '▼', '▽', '／', '＼', '￣', '＿', '┬', '┴', '┌', '┐', '└', '┘',
        '　', '・', '○', '●', '◎', '∴', '∵',
    )

    private val MAP_FLOOR_LABELS = setOf(
        "一阶", "二阶", "三阶", "一階", "二階", "三階", "地下", "地底", "屋顶", "屋上",
        "1F", "2F", "3F", "B1", "B2", "外周", "本殿", "境内", "庭院",
    )

    private val MAP_REGION_KEYWORDS = listOf(
        "博丽神社", "命莲寺", "人间之里", "雾之湖", "红魔馆",
        "迷途竹林", "魔法森林", "魔法之森", "妖怪之山", "山麓", "山顶",
        "地底", "旧地狱", "地灵殿", "冥界", "白玉楼",
        "月之都", "月都", "梦之世界", "天界", "畜生界",
    )

    private val STATUS_PREFIXES = listOf(
        "现在位置", "現在位置", "当前位置", "所在位置",
        "天气:", "天气：", "天気:", "天気：", "天候:", "天候：",
        "所持金", "金钱", "資金", "筹码",
        "服装:", "服装：", "装備:", "装備：",
        "PALAM", "BASE", "SOURCE", "DOWNBASE", "ABL:", "TALENT:", "MARK:", "EXP:", "JUEL:",
        "UP:", "DOWN:", "能力:", "能力：", "素质:", "素质：", "素質:", "素質：",
        "刻印:", "刻印：", "状态:", "状态：", "状態:", "状態：",
        "名字:", "名字：", "姓名:", "姓名：", "称呼:", "称呼：", "种族:", "种族：",
        "职业:", "职业：", "住所:", "住所：", "职场:", "职场：",
        "性的特征", "身体的特征", "精神的特征", "技术的特征",
        "情绪", "理性", "愤怒", "酒气", "勃起", "润滑", "快Ｃ", "快Ｖ", "快Ａ", "快Ｂ", "快Ｍ",
    )

    private val SYSTEM_PREFIXES = listOf(
        "温馨提示", "提示:", "提示：", "系统:", "系统：", "警告:", "警告：", "注意:", "注意：",
        "[系统]", "【系统】", "[提示]", "【提示】", "[警告]", "【警告】",
        "※", "▶", "►", ">>", "SAVE", "LOAD", "Saved", "Loaded",
        "已保存", "已读取", "存档", "读档", "セーブ", "ロード",
    )

    private val PROGRESS_BAR_KEYWORDS = listOf(
        "体力", "气力", "氣力", "法力", "精力", "酒气", "酒氣", "TSP",
        "情绪", "理性", "愤怒", "勃起", "射精", "母乳", "尿意", "欲求",
        "快C", "快V", "快A", "快B", "快M",
        "快Ｃ", "快Ｖ", "快Ａ", "快Ｂ", "快Ｍ",
        "润滑", "恭顺", "欲情", "屈服", "习得", "耻情", "苦痛", "恐怖",
        "好意", "优越", "反感", "不快", "抑郁", "否定", "工作量", "酔い", "ムード",
    )

    private val ENGINE_DIAGNOSTIC_KEYWORDS = listOf(
        "字典加载完毕",
        "词典加载完毕",
        "窗口宽度小于推荐行宽",
        "小于推荐行宽",
        "要解决此问题",
        "数据库加载完毕",
        "少女祈祷中",
        "少女移动中",
        "正在初始化",
        "存档转换完成",
        "房间情报设定完毕",
        "剧本得到了重修",
        "剧本增加了",
        "魔改补丁设置在",
        "筹码行情",
        "补充了收藏隙间",
        "补充了易书",
    )

    private val DELTA_PHRASE_KEYWORDS = listOf(
        "好感度上升", "好感度下降", "好感度增加", "好感度减少",
        "信赖度上升", "信赖度下降", "信赖度增加", "信赖度减少",
        "欲求不满度上升", "欲求不满度下降",
        "经验 +", "经验+", "経験 +", "経験+", "EXP +", "EXP+",
        "的珠 +", "的珠+", "之珠 +", "之珠+",
        "上升到了 Lv", "下降到了 Lv",
        "获得了 [", "获得了【", "失去了 [", "失去了【",
        "获得了 ", "失去了 ", "入手了 ",
        "时间经过了", "经过了 ",
    )

    private val DELTA_STAT_PREFIXES = listOf(
        "好感", "信赖", "体力", "气力", "法力", "精力", "TSP", "亲密", "顺从", "欲望", "技巧", "教养",
    )
}
