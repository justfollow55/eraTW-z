package com.eratw.port.android.textzone

import com.eratw.port.android.portrait.TrayGroup
import com.eratw.port.android.portrait.trayGroupLabelLines
import com.eratw.port.android.portrait.trayGroupsOf
import com.eratw.port.core.host.ConsoleOption

/**
 * 归属「目标对象 / 人物状态」独立窗口的选项类别（不再混入「行动 · 选项」卡片）。
 *
 * - [INSPECT]：状态展开与能力检视（`Status`、`Palam`、`Look`、`能力显示`、`状态显示`、能力页子标签等）
 * - [TARGET]：目标对象切换与在场角色点选（`变更对象`、`[白莲]`、`[灵梦]` 等在场对象选择钮）
 * - [PORTRAIT]：立绘、自机立绘、颜绘与显示设定开关（`显示立绘`、`显示自机立绘`、`显示设定` 等）
 */
enum class StatusOptionKind {
    INSPECT,
    TARGET,
    PORTRAIT,
}

data class StatusControlOption(
    val option: ConsoleOption,
    val kind: StatusOptionKind,
    val displayLabel: String,
)

/**
 * 现代行动选项卡的智能分类页签。
 */
data class ActionCategoryTab(
    val id: String,
    val title: String,
    val options: List<ConsoleOption>,
)

/**
 * 单帧选项分流结果：
 * - [statusOptions]：剥离到右上角「目标与人物状态」窗口的状态/能力/目标/立绘控制项；
 * - [mapOptions]：剥离到左栏「2D 彩色地图」舞台的地图格房间按钮；
 * - [actionOptions]：留在右下「行动 · 选项」窗口的纯粹游戏行动、交互指令与剧情分支；
 * - [actionTabs]：为「行动 · 选项」生成的分类页签（优先使用脚本原生 `【组名】`，无组名且指令众多时按 EraTW 指令域智能归类）。
 */
data class RoutedOptions(
    val statusOptions: List<StatusControlOption> = emptyList(),
    val mapOptions: List<ConsoleOption> = emptyList(),
    val mapToolbarOptions: List<ConsoleOption> = emptyList(),
    val actionOptions: List<ConsoleOption> = emptyList(),
    val actionTabs: List<ActionCategoryTab> = emptyList(),
    val inDedicatedStatusScreen: Boolean = false,
)

/**
 * 细腻的选项路由器（纯 JVM、禁正则、可独立单测）。
 *
 * 严格遵循用户需求：
 * - `Status` / `Palam` / `Look`、`能力显示`、`状态显示`、`变更对象`、在场对象切换、`显示立绘`/`显示自机立绘`/`显示设定`
 *   全部归入目标与人物状态窗口，**绝不混在「行动 · 选项」窗口里**；
 * - 地图网格上的房间号按钮归入交互式地图窗口，避免几十个裸房间号刷屏；
 * - 保证任何屏面（含角色创建页与能力详情页）的返回/确认/流程推进按钮始终在行动区可达，绝不死锁。
 */
object TextZoneOptionRouter {

    private const val AUTO_TAB_THRESHOLD = 8

    fun route(
        chips: List<ConsoleOption>,
        rawLines: List<ConsoleStyledLine>,
        snapshot: TextZoneSnapshot,
        screenContext: TextZoneScreenContext = TextZoneScreenContext(),
        copy: TextZoneCopy = TextZoneCopy.ZH,
    ): RoutedOptions {
        if (chips.isEmpty()) return RoutedOptions()

        // 仅保留当前最新状态帧内产生的有效按钮，彻底剔除上一回合遗留在视口滚回里的过期角色名/旧状态开关
        val statusStartSerial = snapshot.activeStatusStartSerial
        val activeChips = if (statusStartSerial > 0L && chips.any { it.lineSerial >= statusStartSerial }) {
            chips.filter { it.lineSerial >= statusStartSerial }
        } else {
            chips
        }
        val activeRawLines = if (statusStartSerial > 0L) {
            rawLines.filter { it.serial >= statusStartSerial }
        } else {
            rawLines
        }

        val mapSerials = snapshot.mapLines.mapTo(HashSet()) { it.serial }
        val inlineImageSerials = activeRawLines.filter { it.hasInlineImage }.mapTo(HashSet()) { it.serial }
        val statusFoldoutSerials = HashSet<Long>()
        val presentCharRowSerials = HashSet<Long>()
        val mapRegionRowSerials = HashSet<Long>()
        for (line in activeRawLines) {
            val t = line.plainText.trim()
            if (t.startsWith("▼--[") || t.startsWith("▲--[") ||
                t.startsWith("▽[") || t.startsWith("△[") ||
                t.contains("][Status") || t.contains("][Palam") || t.contains("][Look")
            ) {
                statusFoldoutSerials += line.serial
            }
            if (TextZoneClassifier.isMapRegionTabRow(t)) {
                mapRegionRowSerials += line.serial
            } else if (com.eratw.port.android.portrait.HudLineParser.parsePlaceLine(t) == null &&
                !t.contains("自宅位置") &&
                !t.contains("起床时间") &&
                !t.contains("][Status") &&
                !t.contains("][Palam") &&
                !t.contains("][Look") &&
                (com.eratw.port.android.portrait.HudLineParser.parsePresentNames(t) != null ||
                    isPureBracketCharacterRow(t))
            ) {
                presentCharRowSerials += line.serial
            }
        }

        val knownCharacterNames = snapshot.characterStatus.characters
            .filterNot { it.isProtagonist }
            .mapTo(HashSet()) { it.name }
        val seenTargetNames = LinkedHashSet<String>()

        val hasMap = snapshot.hasActiveMap || mapSerials.isNotEmpty() || mapRegionRowSerials.isNotEmpty()
        val inCharaMake = screenContext.functionKey?.contains("CHARAMAKE", ignoreCase = true) == true ||
            screenContext.functionKey?.contains("CHARA_MAKE", ignoreCase = true) == true
        val inDedicatedStatusScreen = isDedicatedStatusScreen(screenContext.functionKey, activeChips)

        val statusOut = ArrayList<StatusControlOption>()
        val mapOut = ArrayList<ConsoleOption>()
        val mapToolbarOut = ArrayList<ConsoleOption>()
        val actionOut = ArrayList<ConsoleOption>(activeChips.size)

        for (chip in activeChips) {
            val clean = normalizeOptionLabel(chip.label.ifBlank { chip.submitValue })

            // 0. 跳过纯数字头像图点击热区（EraTW Look 立绘行的 `<button value='1107'><img ...></button>`，角色切换已在「周围」徽章提供）
            val submitInt = chip.submitValue.toIntOrNull()
            if (submitInt != null && submitInt in 1001..1299 &&
                (chip.label.isBlank() || chip.label.trim() == chip.submitValue.trim()) &&
                (chip.lineSerial in inlineImageSerials || snapshot.characterStatus.characters.isNotEmpty())
            ) {
                continue
            }

            // 1. 地图区域切换页签与地图预览切换按钮 → 归入地图顶部工具栏，绝不冒充在场目标角色
            if (chip.lineSerial in mapRegionRowSerials || isMapToolbarOption(clean, hasMap)) {
                mapToolbarOut += chip
                continue
            }

            // 2. 地图行上的内联房间按钮 → 归入地图舞台区域直达栏
            if (chip.lineSerial in mapSerials && !isNavigationOrExitOption(clean, chip)) {
                mapOut += chip
                continue
            }

            // 2. 角色创建页保护：在角色创建流程中保留属性微调与预设/完成流程在同一交互区，不拆散建卡控件
            if (inCharaMake) {
                actionOut += chip
                continue
            }

            // 3. 识别属于目标对象 / 人物状态 / 立绘显示的控制项 → 剥离出「行动 · 选项」
            val statusKind = classifyStatusOption(
                chip = chip,
                cleanLabel = clean,
                statusFoldoutSerials = statusFoldoutSerials,
                presentCharRowSerials = presentCharRowSerials,
                inlineImageSerials = inlineImageSerials,
                knownCharacterNames = knownCharacterNames,
                seenTargetNames = seenTargetNames,
                inDedicatedStatusScreen = inDedicatedStatusScreen,
            )
            if (statusKind != null) {
                val label = clean.ifEmpty { chip.submitValue }
                if (statusKind == StatusOptionKind.TARGET && label !in TARGET_EXACT_LABELS) {
                    // 同一帧内 EraTW 常在 `[名字]` 文本行与下方 `<button title='名字'><img>` 立绘行各打一个同角色切换钮，
                    // 按角色名归一化去重，杜绝「A、B 变 4 个名字」或立绘按钮漏进「行动 · 选项」。
                    val alreadyAdded = seenTargetNames.any { CharacterStatusParser.isSameCharacterName(label, it) }
                    if (!alreadyAdded) {
                        seenTargetNames.add(label)
                        statusOut += StatusControlOption(
                            option = chip,
                            kind = statusKind,
                            displayLabel = label,
                        )
                    }
                } else {
                    statusOut += StatusControlOption(
                        option = chip,
                        kind = statusKind,
                        displayLabel = label,
                    )
                }
                continue
            }

            // 4. 其余归为真正游戏行动 / 对话选项
            actionOut += chip
        }

        // 安全兜底：若某特殊弹窗全部按钮都被识别为状态项且地图项也为空，保留返回/退出类按钮在行动区以防迷路
        if (actionOut.isEmpty() && statusOut.isNotEmpty() && mapOut.isEmpty()) {
            val exitOpts = statusOut.filter { isNavigationOrExitOption(it.displayLabel, it.option) }
            if (exitOpts.isNotEmpty()) {
                exitOpts.forEach { actionOut += it.option }
            }
        }

        val actionTabs = buildActionTabs(actionOut, rawLines, copy)
        return RoutedOptions(
            statusOptions = statusOut,
            mapOptions = mapOut,
            mapToolbarOptions = mapToolbarOut,
            actionOptions = actionOut,
            actionTabs = actionTabs,
            inDedicatedStatusScreen = inDedicatedStatusScreen,
        )
    }

    private fun isMapToolbarOption(cleanLabel: String, hasMap: Boolean): Boolean {
        if (cleanLabel.isEmpty()) return false
        if (MAP_TOOLBAR_KEYWORDS.any { cleanLabel.contains(it) }) return true
        if (hasMap && TextZoneClassifier.isMapRegionName(cleanLabel)) return true
        return false
    }

    internal fun classifyStatusOption(
        chip: ConsoleOption,
        cleanLabel: String,
        statusFoldoutSerials: Set<Long>,
        presentCharRowSerials: Set<Long>,
        inlineImageSerials: Set<Long> = emptySet(),
        knownCharacterNames: Set<String>,
        seenTargetNames: Set<String> = emptySet(),
        inDedicatedStatusScreen: Boolean,
    ): StatusOptionKind? {
        if (cleanLabel.isEmpty()) return null
        // 返回 / 确定 / 完成 等通用导航出口永不从行动区夺走
        if (isNavigationOrExitOption(cleanLabel, chip)) return null

        val lower = cleanLabel.lowercase()

        // A. 立绘 / 颜绘 / 显示设定类开关
        if (cleanLabel in PORTRAIT_EXACT_LABELS ||
            PORTRAIT_SUBSTRINGS.any { cleanLabel.contains(it) }
        ) {
            return StatusOptionKind.PORTRAIT
        }

        // B. 状态栏折叠头行（`▼--[Status]--`、`▼--[Palam]--`、`▼--[Look]--`）上的所有开关按钮
        if (chip.lineSerial in statusFoldoutSerials) {
            return if (lower.contains("绘") || lower.contains("设定") || lower.contains("画像")) {
                StatusOptionKind.PORTRAIT
            } else {
                StatusOptionKind.INSPECT
            }
        }

        // C. 明确的状态面板切换与能力检视按钮（Status / Palam / Look / 能力显示 / 状态显示 / 污垢显示 / 服装确认等）
        if (lower in INSPECT_LOWER_LABELS ||
            cleanLabel in INSPECT_EXACT_LABELS ||
            INSPECT_PREFIXES.any { cleanLabel.startsWith(it) }
        ) {
            return StatusOptionKind.INSPECT
        }

        // D. 专职能力详情页（PRINT_STATE）内的子页签切换（素质 / 能力 / 经验 / 宝珠 / 服装 / 前一位 / 后一位）
        if (inDedicatedStatusScreen && cleanLabel in DEDICATED_STATUS_PAGE_TABS) {
            return StatusOptionKind.INSPECT
        }

        // E. 目标对象切换按钮（`变更对象` / `切换对象` / 在场角色状态行上的 `[白莲]` `[灵梦]` 点选钮 / 下方立绘点击钮）
        if (cleanLabel in TARGET_EXACT_LABELS) {
            return StatusOptionKind.TARGET
        }
        if (chip.ordinal == null && isPlausibleCharacterName(cleanLabel)) {
            if (chip.lineSerial in presentCharRowSerials || chip.lineSerial in inlineImageSerials) {
                return StatusOptionKind.TARGET
            }
            if (knownCharacterNames.any { CharacterStatusParser.isSameCharacterName(cleanLabel, it) } ||
                seenTargetNames.any { CharacterStatusParser.isSameCharacterName(cleanLabel, it) }
            ) {
                return StatusOptionKind.TARGET
            }
        }

        return null
    }

    /** 识别由 1 个或多个 `[人名]` 组成的纯在场人物点选行（如 `    [蕾蒂]` 或 `[明罗]  [留琴]`）。 */
    private fun isPureBracketCharacterRow(trimmed: String): Boolean {
        if (!trimmed.startsWith('[') || !trimmed.endsWith(']')) return false
        var i = 0
        var tokens = 0
        val n = trimmed.length
        while (i < n) {
            while (i < n && (trimmed[i] == ' ' || trimmed[i] == '\t' || trimmed[i] == '　')) i++
            if (i >= n) break
            if (trimmed[i] != '[') return false
            val close = trimmed.indexOf(']', i + 1)
            if (close <= i + 1) return false
            val inner = trimmed.substring(i + 1, close).trim()
            if (!isPlausibleCharacterName(inner)) return false
            tokens++
            i = close + 1
        }
        return tokens >= 1
    }

    private fun isPlausibleCharacterName(cleanLabel: String): Boolean {
        if (cleanLabel.isEmpty() || cleanLabel.length > 10) return false
        if (cleanLabel in NON_CHARACTER_BRACKET_LABELS) return false
        if (cleanLabel.all { !it.isLetter() && it.code < 0x4E00 }) return false
        if (cleanLabel.any {
                it == '★' || it == '☆' || it == '[' || it == ']' ||
                    it == ':' || it == '：' || it == '_' || it == '=' ||
                    it == '<' || it == '>' || it == '＜' || it == '＞' ||
                    it == '+' || it == '＋' || it == '-' || it == '－'
            }
        ) {
            return false
        }
        return true
    }

    private fun isDedicatedStatusScreen(functionKey: String?, chips: List<ConsoleOption>): Boolean {
        val fn = functionKey?.uppercase() ?: ""
        if (fn.contains("PRINT_STATE") || fn.contains("CHARADATA") || fn.contains("SHOW_ABILITY")) {
            return true
        }
        var hitTabs = 0
        for (c in chips) {
            val clean = normalizeOptionLabel(c.label)
            if (clean in DEDICATED_STATUS_CORE_TABS) hitTabs++
        }
        return hitTabs >= 3
    }

    private fun isNavigationOrExitOption(cleanLabel: String, chip: ConsoleOption): Boolean {
        if (cleanLabel in NAVIGATION_EXIT_LABELS) return true
        if (chip.ordinal == 999 && (cleanLabel.contains("返回") || cleanLabel.contains("结束") || cleanLabel.contains("戻る"))) {
            return true
        }
        return false
    }

    private fun buildActionTabs(
        actionOptions: List<ConsoleOption>,
        rawLines: List<ConsoleStyledLine>,
        copy: TextZoneCopy,
    ): List<ActionCategoryTab> {
        if (actionOptions.isEmpty()) return emptyList()
        val tailPairs = rawLines.map { it.serial to it.plainText }
        val groupLabelLines = trayGroupLabelLines(tailPairs, actionOptions)
        val trayGroups: List<TrayGroup> = trayGroupsOf(actionOptions, groupLabelLines)
        val explicitNames = trayGroups.mapNotNull { it.label }.distinct()

        // 1. 脚本自身打印了 `【主菜单】` / `【系统菜单】` 等显式组头：原样采用脚本分组
        if (explicitNames.size >= 2) {
            return explicitNames.map { name ->
                ActionCategoryTab(
                    id = "grp:$name",
                    title = name,
                    options = trayGroups.filter { it.label == name }.flatMap { it.rows.flatten() },
                )
            }
        }

        // 2. 日常探索/交互屏（USERCOM）无 `【…】` 组头但选项较多时，按 EraTW 标准指令域智能分栏
        if (actionOptions.size < AUTO_TAB_THRESHOLD) return emptyList()

        val social = ArrayList<ConsoleOption>()
        val moveExplore = ArrayList<ConsoleOption>()
        val system = ArrayList<ConsoleOption>()

        for (opt in actionOptions) {
            val code = opt.ordinal ?: opt.submitValue.toIntOrNull()
            val clean = normalizeOptionLabel(opt.label)
            when {
                isSystemAction(code, clean) -> system += opt
                isMoveOrWorkAction(code, clean) -> moveExplore += opt
                else -> social += opt
            }
        }

        val nonEmptyCount = listOf(social, moveExplore, system).count { it.isNotEmpty() }
        if (nonEmptyCount < 2) return emptyList()

        return buildList {
            if (social.isNotEmpty()) add(ActionCategoryTab("auto:social", copy.tabInteract, social))
            if (moveExplore.isNotEmpty()) add(ActionCategoryTab("auto:explore", copy.tabMoveExplore, moveExplore))
            if (system.isNotEmpty()) add(ActionCategoryTab("auto:system", copy.tabSystemCmd, system))
        }
    }

    private fun isSystemAction(code: Int?, clean: String): Boolean {
        if (SYSTEM_ACTION_KEYWORDS.any { clean.contains(it, ignoreCase = true) }) return true
        return code != null && code >= 800
    }

    private fun isMoveOrWorkAction(code: Int?, clean: String): Boolean {
        if (MOVE_EXPLORE_KEYWORDS.any { clean.contains(it) }) return true
        return code != null && (code in 400..599 || code in 700..799)
    }

    /** 剥除首尾方括号、折叠箭头（含全角 `▽[＋][Status`、`－][Look`）与序号前缀，如 `[800] 能力显示` / `采伐[442]` → `能力显示` / `采伐`。 */
    internal fun normalizeOptionLabel(raw: String): String {
        var s = raw.trim()
        // 处理 EraTW 折叠栏按钮前缀：`▽[＋][Status` / `－][Palam` / `－][Look`
        val splitIdx = s.lastIndexOf("][")
        if (splitIdx >= 0 && splitIdx + 2 < s.length) {
            val tail = s.substring(splitIdx + 2).trim()
            if (tail.isNotEmpty()) s = tail
        }
        s = s.trimStart('▼', '▲', '▽', '△', '-', '－', '─', '━', '+', '＋', ']', ' ')
        // 剥离行首 `[800]` 数字序号
        if (s.startsWith("[")) {
            val close = s.indexOf(']')
            if (close > 1) {
                val inside = s.substring(1, close).trim()
                if (inside.all { it in '0'..'9' || it == '-' || it == '+' }) {
                    s = s.substring(close + 1).trim()
                } else if (close == s.length - 1) {
                    s = inside
                }
            }
        }
        // 剥离行尾 `[800]` 数字序号（如 `能力显示[800]`、`采伐[442]`）
        if (s.endsWith("]")) {
            val open = s.lastIndexOf('[')
            if (open > 0) {
                val inside = s.substring(open + 1, s.length - 1).trim()
                if (inside.all { it in '0'..'9' }) {
                    s = s.substring(0, open).trim()
                }
            }
        }
        return s.trim('-', '－', '─', '━', ' ', '　', '[', ']')
    }

    private val INSPECT_LOWER_LABELS = setOf(
        "status",
        "palam",
        "look",
        "ability",
        "talent",
        "state",
        "clothes",
        "equip",
    )

    private val INSPECT_EXACT_LABELS = setOf(
        "能力显示", "能力表示", "查看能力", "能力确认",
        "状态显示", "状态表示", "状態表示", "角色状态", "对象状态", "自机状态", "查看状态",
        "污垢显示", "不洁显示", "汚れ表示",
        "服装显示", "服装确认", "衣装表示", "胖次确认", "随身物品", "所持物确认",
        "身体情报", "性的情报", "角色情报", "个人情报",
    )

    private val INSPECT_PREFIXES = listOf(
        "能力显示", "能力表示", "状态显示", "状態表示", "角色状态",
    )

    private val TARGET_EXACT_LABELS = setOf(
        "变更对象", "切换对象", "対象変更", "选择对象", "更换对象",
    )

    private val PORTRAIT_EXACT_LABELS = setOf(
        "显示立绘", "隐藏立绘", "关闭立绘",
        "显示自机立绘", "隐藏自机立绘", "自机立绘",
        "显示设定", "表示設定", "画像表示", "图像显示",
        "立绘", "颜绘", "顔絵", "立ち絵", "立绘切换", "表情切换",
        "差分",
    )

    private val PORTRAIT_SUBSTRINGS = listOf(
        "显示立绘", "隐藏立绘", "自机立绘", "立绘切换", "立绘尺寸", "立绘种类",
        "表示位置", "边框显示", "巨乳差分", "通用拟声词", "画像尺寸", "显示人数",
        "颜绘", "画像表示",
    )

    private val DEDICATED_STATUS_CORE_TABS = setOf(
        "能力", "素质", "素質", "经验", "経験", "宝珠", "刻印", "服装",
    )

    private val DEDICATED_STATUS_PAGE_TABS = DEDICATED_STATUS_CORE_TABS + setOf(
        "个人情报", "关系", "技能", "战绩", "身体情报", "性的情报", "胖次", "陷落",
        "上一页", "下一页", "前页", "次页", "前一页", "后一页",
        "前一位", "后一位", "上一角色", "下一角色", "前キャラ", "次キャラ",
    )

    private val NAVIGATION_EXIT_LABELS = setOf(
        "返回", "戻る", "结束", "終了", "完成", "决定", "确定", "取消", "关闭",
    )

    private val MAP_TOOLBAR_KEYWORDS = listOf(
        "预览图切换", "预览切换", "地图切换", "切换地图", "地图模式", "着色地图",
    )

    private val MOVE_EXPLORE_KEYWORDS = listOf(
        "移动", "外出", "散步", "扫除", "清扫", "训练", "学习", "采集", "钓鱼", "伐木",
        "料理", "调合", "读书", "工作", "睡眠", "就寝", "起床", "休息", "时间停止", "地图",
    )

    private val SYSTEM_ACTION_KEYWORDS = listOf(
        "config", "filter", "save", "load", "存档", "读档", "保存", "读取",
        "设置", "设定", "过滤", "帮助", "字典", "实绩", "收集", "日记", "日历",
    )

    private val NON_CHARACTER_BRACKET_LABELS = setOf(
        "自宅位置", "起床时间", "日历", "同行中", "存档", "读档", "删档", "注释存档",
        "返回", "上一页", "下一页", "EXIT", "【★】", "★", "A", "B", "C",
        "查看相册", "差分", "＜＜", "＞＞", "<<", ">>", "+", "＋", "-", "－",
        "显示人数", "画像尺寸", "XRAY",
    )
}
