package com.eratw.port.android.textzone

import com.eratw.port.android.portrait.HudSnapshot

/**
 * 细腻拆分后的五个独立语义分区。
 *
 * - [STORY]：纯净剧情与对白（口上台词、旁白、场景描写、幕间标题；绝不混入属性增减、能力表、地图或诊断文本）
 * - [STATUS]：人物与目标对象状态（体力/气力/法力/TSP/精力、好感/信赖/欲求、能力感觉表、素质特征、服装外观）
 * - [DELTA]：属性增减与回合结算变动（好感/信赖上升、体力/气力消耗、PALAM/SOURCE/EXP/宝珠获得、时间流逝）
 * - [MAP]：2D 彩色地图与区域平面网格（`COLOREDMAP`、`qol_MAP`、带 `<shape>` 色块与房间按钮的地图行）
 * - [SYSTEM]：纯系统提示与引擎状态（执行中、上回指令、存档/读档通知、警告/报错、初始化诊断）
 */
enum class TextZone {
    STORY,
    STATUS,
    DELTA,
    MAP,
    SYSTEM,
}

/**
 * 左栏主舞台显示模式。
 *
 * - [STORY]：视觉小说 / RPG 纯净剧情与对话舞台
 * - [MAP]：2D 彩色交互式地图与房间快选面板
 * - [CANVAS]：引擎原画等比交互视窗（完整保留 `CBG` 小游戏、`<div>` 复杂图层与 128 列原版画面并映射点击）
 */
enum class StageDisplayMode {
    STORY,
    MAP,
    CANVAS,
}

/**
 * 现代游戏文字刷新节奏档位。
 */
enum class TextRefreshMode(val stored: String) {
    TYPEWRITER("typewriter"),
    FADE("fade"),
    INSTANT("instant"),
    ;

    fun next(): TextRefreshMode = when (this) {
        TYPEWRITER -> FADE
        FADE -> INSTANT
        INSTANT -> TYPEWRITER
    }

    companion object {
        fun fromStored(raw: String?): TextRefreshMode =
            entries.firstOrNull { it.stored == raw } ?: INSTANT
    }
}

/**
 * 宿主屏幕运行期上下文（只读快照，供地图 / CBG 交互画布 / 能力页状态路由判定）。
 */
data class TextZoneScreenContext(
    val functionKey: String? = null,
    val isPrimitiveMouseWait: Boolean = false,
    val frameRevision: Long = 0L,
    val islandsVersion: Long = 0L,
    val redraw: Int = 1,
    val isAwaiting: Boolean = true,
    val spriteDecodeTick: Long = 0L,
    val vmState: VmStructuredSnapshot? = null,
    val inputWaitGeneration: Long = 0L,
    val vmMutationVersion: Long = 0L,
    val stopsSkip: Boolean = false,
)

/**
 * 控制台行内的一个带样式文本或色块片段。
 *
 * @property text 可见文本（`<shape type='space'>` 已展开为等比例半角空格，`<shape type='rect'>` 展开为 `█`）
 * @property colorRgb 前景色 `0xRRGGBB`
 * @property bgColorRgb 可选背景色 `0xRRGGBB`
 * @property styleMask 样式位：1=粗体 2=斜体 4=删除线 8=下划线
 * @property isButton 是否来自可点击按钮段
 * @property buttonValue 绑定的按钮提交值（来自 `<button value='...'>` 或 `PRINTBUTTON` / 自动按钮）
 * @property tooltip 绑定的悬停提示文案（来自 `title='...'`）
 * @property isShapeBlock 是否由 `<shape type='rect'>` 生成的色块段
 * @property isError 是否来自引擎错误行
 */
data class ConsoleStyledSpan(
    val text: String,
    val colorRgb: Int,
    val bgColorRgb: Int? = null,
    val styleMask: Int = 0,
    val isButton: Boolean = false,
    val buttonValue: String? = null,
    val tooltip: String? = null,
    val isShapeBlock: Boolean = false,
    val isProgressBarBlock: Boolean = false,
    val isError: Boolean = false,
)

/**
 * 从 `LineBufferConsoleSink.DisplayLine` 或 `HTML_PRINT_ISLAND` 提取的不可变富文本行快照（纯 JVM，无 Android 依赖）。
 */
data class ConsoleStyledLine(
    val serial: Long,
    val plainText: String,
    val spans: List<ConsoleStyledSpan>,
    val hasButtons: Boolean = false,
    val isErrorLine: Boolean = false,
    val hasShapeRect: Boolean = false,
    val hasShapeSpace: Boolean = false,
    val hasInlineImage: Boolean = false,
    val fromIsland: Boolean = false,
    val isTemporary: Boolean = false,
    val hasProgressBarRect: Boolean = false,
)

/**
 * 已分类归入某一分区的一行内容。
 */
data class ZoneLine(
    val serial: Long,
    val zone: TextZone,
    val plainText: String,
    val spans: List<ConsoleStyledSpan>,
    val isDialogue: Boolean = false,
    val isError: Boolean = false,
    val speaker: String? = null,
    val dialogueBody: String? = null,
    val isHeading: Boolean = false,
    val isOptionEcho: Boolean = false,
)

/**
 * 一帧五分区文字与结构化人物状态快照。
 */
data class TextZoneSnapshot(
    val storyLines: List<ZoneLine> = emptyList(),
    val statusLines: List<ZoneLine> = emptyList(),
    val deltaLines: List<ZoneLine> = emptyList(),
    val mapLines: List<ZoneLine> = emptyList(),
    val systemLines: List<ZoneLine> = emptyList(),
    val hud: HudSnapshot = HudSnapshot(),
    val characterStatus: CharacterStatusSnapshot = CharacterStatusSnapshot(),
    val temporaryStatusText: String? = null,
    val hasActiveMap: Boolean = false,
    /** 当前最新状态帧起始行号（供选项路由丢弃早先旧回合的残余角色/状态按钮）。 */
    val activeStatusStartSerial: Long = 0L,
) {
    /** 去除重复 `[N]` 按钮回显与孤立组头后的纯净系统通知流。 */
    val systemNoticeLines: List<ZoneLine>
        get() = systemLines.filterNot { it.isOptionEcho }
}

/** 分区视图轮询周期（毫秒）。 */
internal const val TEXT_ZONE_SCAN_MS = 250L

/** 分区视图每次拉取的控制台尾窗行数。 */
internal const val TEXT_ZONE_TAIL_LINES = 240

/** 引擎默认正文字色（`Config.ForeColor` 出厂值 `0xC0C0C0`）。 */
internal const val DEFAULT_CONSOLE_RGB = 0xC0C0C0

/** 样式位常量（对齐引擎 `Segment.styleMask`）。 */
internal const val STYLE_BOLD = 1
internal const val STYLE_ITALIC = 2
internal const val STYLE_STRIKE = 4
internal const val STYLE_UNDERLINE = 8

/** PC 基准脚本字号（18px，半角格步进 9px），用于无设备度量时将 `<shape>` 像素折算为半角格。 */
private const val REF_HALF_CELL_PX = 9
private const val MAX_SHAPE_CELLS = 160

/**
 * 轻量级、手写扫描的 EraTW HTML 提取器（纯 JVM、禁正则，遵循轮询路径纪律）。
 *
 * 支持：
 * - `<font color='#RRGGBB' | 'yellow' | ...>` 十六进制与常见命名色栈；
 * - `<b>` / `<i>` / `<u>` / `<s>` 样式位；
 * - `<button value='...' title='...' pos='...'>` / `<nonbutton>` / `<clearbutton>` 可点击值与列定位补齐；
 * - `<shape type='space' param='W'>` 等比例半角空格还原（保住 128 列彩色地图的二维列对齐）；
 * - `<shape type='rect' param='...' color='#RRGGBB'>` 连续色块合并与半角格量化（地图地形块与彩条）。
 */
internal object ConsoleHtmlStripper {

    internal data class HtmlParseResult(
        val spans: List<ConsoleStyledSpan>,
        val hasShapeRect: Boolean,
        val hasShapeSpace: Boolean,
        val hasInlineImage: Boolean,
        val hasProgressBarRect: Boolean = false,
    )

    private data class RectShapeInfo(
        val widthPct: Int,
        val isProgressBar: Boolean,
    )

    private data class StyleFrame(
        val colorRgb: Int,
        val styleMask: Int,
        val isButton: Boolean,
        val buttonValue: String?,
        val tooltip: String?,
    )

    fun extractSpans(
        html: String,
        baseColorRgb: Int,
        baseStyleMask: Int,
        isError: Boolean = false,
    ): List<ConsoleStyledSpan> = parseHtml(html, baseColorRgb, baseStyleMask, isError).spans

    fun parseHtml(
        html: String,
        baseColorRgb: Int,
        baseStyleMask: Int,
        isError: Boolean = false,
    ): HtmlParseResult {
        if (html.isEmpty()) {
            return HtmlParseResult(
                spans = emptyList(),
                hasShapeRect = false,
                hasShapeSpace = false,
                hasInlineImage = false,
                hasProgressBarRect = false,
            )
        }
        val out = ArrayList<ConsoleStyledSpan>()
        val stack = ArrayList<StyleFrame>(6)
        stack += StyleFrame(baseColorRgb, baseStyleMask, isButton = false, buttonValue = null, tooltip = null)
        val buf = StringBuilder()

        var cursorCells = 0
        var clearButton = false
        var hasRect = false
        var hasProgressBarRect = false
        var hasSpace = false
        var hasImg = false

        // 连续同色 4 参微窄 <shape type='rect'> 的百分比累加器（防止 100 个 1% 进度块膨胀成 100 格）
        var pendingRectColor: Int? = null
        var pendingRectPct = 0
        var pendingRectIsBar = false

        fun flushPendingRect() {
            val rectColor = pendingRectColor ?: return
            if (pendingRectPct > 0) {
                val cells = ((pendingRectPct + 25) / 50).coerceIn(1, MAX_SHAPE_CELLS)
                val top = stack.last()
                out += ConsoleStyledSpan(
                    text = "█".repeat(cells),
                    colorRgb = rectColor,
                    styleMask = top.styleMask,
                    isButton = top.isButton,
                    buttonValue = top.buttonValue,
                    tooltip = top.tooltip,
                    isShapeBlock = !pendingRectIsBar,
                    isProgressBarBlock = pendingRectIsBar,
                    isError = isError,
                )
                cursorCells += cells
            }
            pendingRectColor = null
            pendingRectPct = 0
            pendingRectIsBar = false
        }

        fun flushText() {
            if (buf.isEmpty()) return
            flushPendingRect()
            val top = stack.last()
            val str = buf.toString()
            out += ConsoleStyledSpan(
                text = str,
                colorRgb = top.colorRgb,
                styleMask = top.styleMask,
                isButton = top.isButton,
                buttonValue = top.buttonValue,
                tooltip = top.tooltip,
                isError = isError,
            )
            cursorCells += displayCellsOf(str)
            buf.setLength(0)
        }

        fun padToColumn(targetCells: Int) {
            val gap = (targetCells - cursorCells).coerceIn(0, MAX_SHAPE_CELLS)
            if (gap > 0) {
                flushText()
                out += ConsoleStyledSpan(
                    text = " ".repeat(gap),
                    colorRgb = stack.last().colorRgb,
                    isError = isError,
                )
                cursorCells += gap
            }
        }

        var i = 0
        val n = html.length
        while (i < n) {
            val c = html[i]
            if (c == '<') {
                val close = findTagClose(html, i + 1)
                if (close < 0) {
                    flushPendingRect()
                    buf.append(c)
                    i++
                    continue
                }
                val rawTag = html.substring(i + 1, close).trim()
                if (rawTag.isNotEmpty()) {
                    val isClosing = rawTag.startsWith("/")
                    val body = rawTag.removePrefix("/").removeSuffix("/").trim()
                    val nameEnd = body.indexOfFirst { it == ' ' || it == '\t' || it == '\n' || it == '\r' }
                    val tagName = (if (nameEnd < 0) body else body.substring(0, nameEnd)).lowercase()

                    if (isClosing) {
                        flushText()
                        flushPendingRect()
                        when (tagName) {
                            "clearbutton" -> clearButton = false
                            in STYLE_TAGS -> if (stack.size > 1) stack.removeAt(stack.lastIndex)
                        }
                    } else {
                        when (tagName) {
                            "img" -> {
                                flushText()
                                flushPendingRect()
                                hasImg = true
                            }
                            "br" -> {
                                flushText()
                                flushPendingRect()
                            }
                            "clearbutton" -> {
                                flushText()
                                flushPendingRect()
                                clearButton = true
                            }
                            "shape" -> {
                                flushText()
                                val shapeType = (parseAttribute(body, "type") ?: "").lowercase()
                                val paramRaw = parseAttribute(body, "param") ?: ""
                                when (shapeType) {
                                    "space" -> {
                                        flushPendingRect()
                                        hasSpace = true
                                        val cells = parseSignedCells(paramRaw.trim())
                                        if (cells > 0) {
                                            val clamped = cells.coerceAtMost(MAX_SHAPE_CELLS)
                                            out += ConsoleStyledSpan(
                                                text = " ".repeat(clamped),
                                                colorRgb = stack.last().colorRgb,
                                                isButton = stack.last().isButton,
                                                buttonValue = stack.last().buttonValue,
                                                tooltip = stack.last().tooltip,
                                                isError = isError,
                                            )
                                            cursorCells += clamped
                                        } else if (cells < 0) {
                                            cursorCells = (cursorCells + cells).coerceAtLeast(0)
                                        }
                                    }
                                    "rect" -> {
                                        val rectInfo = parseRectShapeInfo(paramRaw)
                                        if (rectInfo.isProgressBar) {
                                            hasProgressBarRect = true
                                        } else {
                                            hasRect = true
                                        }
                                        val top = stack.last()
                                        val rectColor = parseAttribute(body, "color")
                                            ?.let(::parseColorValue)
                                            ?: top.colorRgb
                                        if (rectInfo.widthPct > 0) {
                                            if (pendingRectColor != null &&
                                                (pendingRectColor != rectColor || pendingRectIsBar != rectInfo.isProgressBar)
                                            ) {
                                                flushPendingRect()
                                            }
                                            pendingRectColor = rectColor
                                            pendingRectIsBar = rectInfo.isProgressBar
                                            pendingRectPct += rectInfo.widthPct
                                        }
                                    }
                                }
                            }
                            "font" -> {
                                flushText()
                                flushPendingRect()
                                val top = stack.last()
                                val parsedColor = parseAttribute(body, "color")
                                    ?.let(::parseColorValue)
                                    ?: top.colorRgb
                                stack += top.copy(colorRgb = parsedColor)
                            }
                            "b" -> {
                                flushText()
                                flushPendingRect()
                                val top = stack.last()
                                stack += top.copy(styleMask = top.styleMask or STYLE_BOLD)
                            }
                            "i" -> {
                                flushText()
                                flushPendingRect()
                                val top = stack.last()
                                stack += top.copy(styleMask = top.styleMask or STYLE_ITALIC)
                            }
                            "s" -> {
                                flushText()
                                flushPendingRect()
                                val top = stack.last()
                                stack += top.copy(styleMask = top.styleMask or STYLE_STRIKE)
                            }
                            "u" -> {
                                flushText()
                                flushPendingRect()
                                val top = stack.last()
                                stack += top.copy(styleMask = top.styleMask or STYLE_UNDERLINE)
                            }
                            "button" -> {
                                flushText()
                                flushPendingRect()
                                parseAttribute(body, "pos")?.let { posStr ->
                                    val targetCol = parseSignedCells(posStr.trim())
                                    if (targetCol > cursorCells) padToColumn(targetCol)
                                }
                                val top = stack.last()
                                val valAttr = if (clearButton) null else parseAttribute(body, "value")
                                val titleAttr = parseAttribute(body, "title")?.takeIf { it.isNotBlank() }
                                stack += top.copy(
                                    isButton = valAttr != null,
                                    buttonValue = valAttr ?: top.buttonValue,
                                    tooltip = titleAttr ?: top.tooltip,
                                )
                            }
                            "nonbutton" -> {
                                flushText()
                                flushPendingRect()
                                parseAttribute(body, "pos")?.let { posStr ->
                                    val targetCol = parseSignedCells(posStr.trim())
                                    if (targetCol > cursorCells) padToColumn(targetCol)
                                }
                                val top = stack.last()
                                val titleAttr = parseAttribute(body, "title")?.takeIf { it.isNotBlank() }
                                stack += top.copy(tooltip = titleAttr ?: top.tooltip)
                            }
                        }
                    }
                }
                i = close + 1
            } else if (c == '&') {
                val semi = html.indexOf(';', i + 1)
                if (semi > i + 1 && semi - i <= 10) {
                    val decoded = decodeEntity(html.substring(i + 1, semi))
                    if (decoded != null) {
                        flushPendingRect()
                        buf.append(decoded)
                        i = semi + 1
                        continue
                    }
                }
                flushPendingRect()
                buf.append(c)
                i++
            } else {
                flushPendingRect()
                buf.append(c)
                i++
            }
        }
        flushText()
        flushPendingRect()
        return HtmlParseResult(
            spans = out,
            hasShapeRect = hasRect,
            hasShapeSpace = hasSpace,
            hasInlineImage = hasImg,
            hasProgressBarRect = hasProgressBarRect,
        )
    }

    /** 将含 `<br>` 或裸换行的浮岛 HTML 切为独立行串。 */
    fun splitHtmlLinesSimple(html: String): List<String> {
        if (html.isEmpty()) return emptyList()
        val lines = ArrayList<String>()
        val sb = StringBuilder()
        var i = 0
        while (i < html.length) {
            val c = html[i]
            if (c == '\n') {
                lines += sb.toString()
                sb.setLength(0)
                i++
                continue
            }
            if (c == '\r') {
                i++
                continue
            }
            if (c == '<') {
                val close = findTagClose(html, i + 1)
                if (close > i) {
                    val inner = html.substring(i + 1, close).trim().removeSuffix("/").trim().lowercase()
                    if (inner == "br") {
                        lines += sb.toString()
                        sb.setLength(0)
                        i = close + 1
                        continue
                    }
                }
            }
            sb.append(c)
            i++
        }
        if (sb.isNotEmpty()) lines += sb.toString()
        return lines
    }

    private val STYLE_TAGS = setOf("font", "b", "i", "s", "u", "button", "nonbutton")

    /** 引号感知的 `>` 查找，防止 `title="a>b"` 截断标签。 */
    private fun findTagClose(s: String, from: Int): Int {
        var quote = '\u0000'
        var i = from
        while (i < s.length) {
            val ch = s[i]
            if (quote != '\u0000') {
                if (ch == quote) quote = '\u0000'
            } else if (ch == '\'' || ch == '"') {
                quote = ch
            } else if (ch == '>') {
                return i
            }
            i++
        }
        return -1
    }

    internal fun parseAttribute(tagBody: String, attrName: String): String? {
        val lower = tagBody.lowercase()
        val target = attrName.lowercase()
        var searchFrom = 0
        while (searchFrom < lower.length) {
            val idx = lower.indexOf(target, searchFrom)
            if (idx < 0) return null
            if (idx > 0 && (lower[idx - 1].isLetterOrDigit() || lower[idx - 1] == '_' || lower[idx - 1] == '-')) {
                searchFrom = idx + target.length
                continue
            }
            var q = idx + target.length
            while (q < tagBody.length && (tagBody[q] == ' ' || tagBody[q] == '\t')) q++
            if (q >= tagBody.length || tagBody[q] != '=') {
                searchFrom = q
                continue
            }
            q++
            while (q < tagBody.length && (tagBody[q] == ' ' || tagBody[q] == '\t')) q++
            if (q >= tagBody.length) return ""
            val quote = tagBody[q]
            return if (quote == '\'' || quote == '"') {
                val end = tagBody.indexOf(quote, q + 1)
                if (end < 0) null else tagBody.substring(q + 1, end)
            } else {
                var end = q
                while (end < tagBody.length && tagBody[end] != ' ' && tagBody[end] != '\t') end++
                tagBody.substring(q, end)
            }
        }
        return null
    }

    /** 将 `100`（字号百分比）或 `18px` 折算为带符号半角格数（100% 字号 = 2 半角格）。 */
    private fun parseSignedCells(raw: String): Int {
        if (raw.isEmpty()) return 0
        val isPx = raw.endsWith("px", ignoreCase = true)
        val numStr = if (isPx) raw.substring(0, raw.length - 2).trim() else raw
        val num = numStr.toIntOrNull() ?: return 0
        if (num == 0) return 0
        return if (isPx) {
            if (num > 0) maxOf(1, (num + REF_HALF_CELL_PX / 2) / REF_HALF_CELL_PX)
            else minOf(-1, (num - REF_HALF_CELL_PX / 2) / REF_HALF_CELL_PX)
        } else {
            if (num > 0) maxOf(1, (num + 25) / 50)
            else minOf(-1, (num - 25) / 50)
        }
    }

    /**
     * 解析 `<shape type='rect' param='W'>` 或 `param='x,y,W,h'`：
     * - 4 参形态若满足 `y > 0 || h in 1..89`（EraTW `HTML_COLORBAR` 特征，如 `param='0,37,252px,63'`），
     *   标记 `isProgressBar = true`，严禁地图检测器把彩色进度条误判为地图块；
     * - 其余矩形保留为普通地形/色块。
     */
    private fun parseRectShapeInfo(paramRaw: String): RectShapeInfo {
        if (paramRaw.isEmpty()) return RectShapeInfo(widthPct = 0, isProgressBar = false)
        val parts = paramRaw.split(',')
        return when (parts.size) {
            1 -> RectShapeInfo(
                widthPct = parseDimensionPercent(parts[0]),
                isProgressBar = false,
            )
            4 -> {
                val yVal = parseDimensionNumber(parts[1]) ?: 0
                val hVal = parseDimensionNumber(parts[3]) ?: 0
                val isBar = yVal > 0 || hVal in 1..89
                RectShapeInfo(
                    widthPct = parseDimensionPercent(parts[2]),
                    isProgressBar = isBar,
                )
            }
            else -> RectShapeInfo(widthPct = 0, isProgressBar = false)
        }
    }

    private fun parseDimensionNumber(rawToken: String): Int? {
        val token = rawToken.trim()
        if (token.isEmpty()) return null
        val isPx = token.endsWith("px", ignoreCase = true)
        val numStr = if (isPx) token.substring(0, token.length - 2).trim() else token
        return numStr.toIntOrNull()
    }

    private fun parseDimensionPercent(rawToken: String): Int {
        val token = rawToken.trim()
        if (token.isEmpty()) return 0
        val isPx = token.endsWith("px", ignoreCase = true)
        val numStr = if (isPx) token.substring(0, token.length - 2).trim() else token
        val num = numStr.toIntOrNull() ?: return 0
        if (num <= 0) return 0
        return if (isPx) (num * 100) / (REF_HALF_CELL_PX * 2) else num
    }

    private fun displayCellsOf(s: String): Int {
        var cells = 0
        for (ch in s) {
            cells += if (ch.code <= 0x7F) 1 else 2
        }
        return cells
    }

    internal fun parseColorValue(rawInput: String): Int? {
        val raw = rawInput.trim()
        if (raw.isEmpty()) return null
        if (raw.startsWith("#")) {
            val hex = raw.removePrefix("#").removePrefix("0x").removePrefix("0X")
            return when (hex.length) {
                6 -> hex.toIntOrNull(16)
                3 -> {
                    val r = hex[0].digitToIntOrNull(16) ?: return null
                    val g = hex[1].digitToIntOrNull(16) ?: return null
                    val b = hex[2].digitToIntOrNull(16) ?: return null
                    ((r * 17) shl 16) or ((g * 17) shl 8) or (b * 17)
                }
                8 -> hex.substring(2).toIntOrNull(16)
                else -> null
            }
        }
        return NAMED_COLORS[raw.lowercase()]
    }

    private val NAMED_COLORS = mapOf(
        "white" to 0xFFFFFF,
        "silver" to 0xC0C0C0,
        "gray" to 0x808080,
        "grey" to 0x808080,
        "darkgray" to 0xA9A9A9,
        "dimgray" to 0x696969,
        "red" to 0xFF4D4D,
        "crimson" to 0xDC143C,
        "pink" to 0xFFC0CB,
        "hotpink" to 0xFF69B4,
        "deeppink" to 0xFF1493,
        "lightpink" to 0xFFB6C1,
        "orange" to 0xFFA500,
        "darkorange" to 0xFF8C00,
        "gold" to 0xFFD700,
        "yellow" to 0xFFFF00,
        "lightyellow" to 0xFFFFE0,
        "lime" to 0x00FF00,
        "limegreen" to 0x32CD32,
        "lightgreen" to 0x90EE90,
        "palegreen" to 0x98FB98,
        "green" to 0x00AA00,
        "aqua" to 0x00FFFF,
        "cyan" to 0x00FFFF,
        "lightcyan" to 0xE0FFFF,
        "skyblue" to 0x87CEEB,
        "deepskyblue" to 0x00BFFF,
        "dodgerblue" to 0x1E90FF,
        "lightblue" to 0xADD8E6,
        "royalblue" to 0x4169E1,
        "blue" to 0x4D88FF,
        "violet" to 0xEE82EE,
        "plum" to 0xDDA0DD,
        "orchid" to 0xDA70D6,
        "magenta" to 0xFF00FF,
        "purple" to 0xBA55D3,
        "wheat" to 0xF5DEB3,
        "peachpuff" to 0xFFDAB9,
        "salmon" to 0xFA8072,
    )

    private fun decodeEntity(entity: String): String? = when (entity.lowercase()) {
        "lt" -> "<"
        "gt" -> ">"
        "amp" -> "&"
        "quot" -> "\""
        "apos" -> "'"
        "nbsp" -> " "
        else -> {
            if (entity.startsWith("#x") || entity.startsWith("#X")) {
                entity.substring(2).toIntOrNull(16)?.takeIf { it in 0..0xFFFF }?.let { Char(it).toString() }
            } else if (entity.startsWith("#")) {
                entity.substring(1).toIntOrNull()?.takeIf { it in 0..0xFFFF }?.let { Char(it).toString() }
            } else {
                null
            }
        }
    }
}
