package com.eratw.port.android.textzone

import com.eratw.port.android.portrait.BarValue
import com.eratw.port.android.portrait.HudSnapshot

/**
 * 角色的一条能力 / 感觉 / 技能 / 参数 / 经验 / 刻印读数。
 *
 * 例：`C感觉: G 0` -> `AbilityMetric("C感觉", "G", "0", AbilityCategory.SENSATION)`；
 * `技巧: E 2` -> `AbilityMetric("技巧", "E", "2", AbilityCategory.ABILITY)`。
 */
enum class AbilityCategory {
    SENSATION,
    ABILITY,
    SKILL,
    TECHNIQUE,
    PALAM,
    EXP,
    MARK,
}

data class AbilityMetric(
    val name: String,
    val rank: String?,
    val value: String,
    val category: AbilityCategory,
)

data class TraitGroup(
    val title: String,
    val traits: List<String>,
)

data class ClothingSlot(
    val part: String,
    val item: String,
)

/**
 * 右上角「人物与目标对象状态」窗口中单个角色（目标对象或主角）的完整结构化档案。
 */
data class InspectedCharacter(
    val name: String,
    val isProtagonist: Boolean,
    val isCurrentTarget: Boolean,
    val gauges: Map<String, BarValue> = emptyMap(),
    val favor: Int? = null,
    val favorRank: String? = null,
    val trust: Int? = null,
    val trustRank: String? = null,
    val frustration: Int? = null,
    val moodText: String? = null,
    val reasonText: String? = null,
    val angerText: String? = null,
    val workPlace: String? = null,
    val battleRank: String? = null,
    val battlePower: Int? = null,
    val statusTags: List<String> = emptyList(),
    val callName: String? = null,
    val charIndex: Int? = null,
    val charaNo: Int? = null,
    val altPortraitSlot: Int = 0,
    val maxAltPortraitSlot: Int = 0,
    val fallbackSpriteResource: String? = null,
    val fallbackSpriteWidth: Int = 0,
    val fallbackSpriteHeight: Int = 0,
    val fallbackSpriteIsFace: Boolean = false,
    val fallbackSpriteLayers: List<VmSpriteLayerSpec> = emptyList(),
    val abilities: List<AbilityMetric> = emptyList(),
    val traitGroups: List<TraitGroup> = emptyList(),
    val clothing: List<ClothingSlot> = emptyList(),
)

/**
 * 整帧结构化角色与场景状态快照（在 [HudSnapshot] 之上补齐无空格括号条、短标签 `体/气/法`、
 * 情绪/理性/愤怒、能力感觉网格、素质特征与服装外观，零正则、纯 JVM 可单测）。
 */
data class CharacterStatusSnapshot(
    val dateText: String? = null,
    val timeText: String? = null,
    val weatherText: String? = null,
    val locationText: String? = null,
    val cleanlinessText: String? = null,
    val money: Long? = null,
    val chips: Long? = null,
    val fortune: Int? = null,
    val characters: List<InspectedCharacter> = emptyList(),
    val globalGauges: Map<String, BarValue> = emptyMap(),
    val buffChips: List<String> = emptyList(),
    val abilities: List<AbilityMetric> = emptyList(),
    val traitGroups: List<TraitGroup> = emptyList(),
    val clothing: List<ClothingSlot> = emptyList(),
    val profileFields: List<Pair<String, String>> = emptyList(),
    val isVmAuthoritative: Boolean = false,
    val portraitDisplayOn: Boolean = true,
    val portraitUseFace: Boolean = false,
    val roomDirectory: List<VmRoomOccupancy> = emptyList(),
) {
    val hasAnyData: Boolean
        get() = dateText != null ||
            locationText != null ||
            money != null ||
            characters.isNotEmpty() ||
            globalGauges.isNotEmpty() ||
            buffChips.isNotEmpty() ||
            abilities.isNotEmpty() ||
            traitGroups.isNotEmpty() ||
            clothing.isNotEmpty() ||
            profileFields.isNotEmpty()
}

/**
 * 细腻的人物与目标状态结构化解析器（纯 JVM、禁正则）。
 */
object CharacterStatusParser {

    private val GAUGE_LABELS = listOf(
        "清醒裾裾" to "清醒",
        "体力" to "体力",
        "氣力" to "气力",
        "气力" to "气力",
        "法力" to "法力",
        "TSP" to "TSP",
        "精力" to "精力",
        "酒气" to "酒气",
        "酒氣" to "酒气",
        "勃起" to "勃起",
        "酒" to "酒气",
        "精" to "精力",
        "体" to "体力",
        "气" to "气力",
        "氣" to "气力",
        "法" to "法力",
    )

    private val SENSATION_NAMES = setOf("C感觉", "V感觉", "A感觉", "B感觉", "M感觉", "Ｃ感觉", "Ｖ感觉", "Ａ感觉", "Ｂ感觉", "Ｍ感觉")
    private val TECHNIQUE_NAMES = setOf("指", "舌", "胸", "腰", "腔", "膣", "肛", "魔")
    private val SKILL_SUFFIXES = listOf("技能", "能力", "素质", "耐性", "知识", "教养")
    private val PALAM_NAMES = setOf(
        "快Ｃ", "快Ｖ", "快Ａ", "快Ｂ", "快Ｍ", "快C", "快V", "快A", "快B", "快M",
        "润滑", "恭顺", "欲情", "屈服", "习得", "耻情", "苦痛", "恐怖",
        "好意", "优越", "反感", "不快", "抑郁", "否定",
    )
    private val PROFILE_KEYS = listOf("名字", "姓名", "称呼", "种族", "职业", "人类", "住所", "职场")

    fun parse(rawTexts: List<String>, hud: HudSnapshot): CharacterStatusSnapshot {
        if (rawTexts.isEmpty()) return CharacterStatusSnapshot()

        val globalGauges = LinkedHashMap<String, BarValue>()
        hud.bars.forEach { (k, v) ->
            globalGauges[if (k == "清醒裾裾") "清醒" else if (k == "酒") "酒气" else if (k == "精") "精力" else k] = v
        }

        val charGaugesByName = LinkedHashMap<String, LinkedHashMap<String, BarValue>>()
        val charTagsByName = LinkedHashMap<String, LinkedHashSet<String>>()
        val charFavorRank = HashMap<String, String>()
        val charTrustRank = HashMap<String, String>()
        val parenTargetExps = LinkedHashMap<String, ParenthesizedTargetSummary>()
        val presentCharNamesInFrame = LinkedHashSet<String>()
        val inlineBuffChips = LinkedHashSet<String>()
        var defaultFavorRank: String? = null
        var defaultTrustRank: String? = null

        var location = hud.place
        var cleanliness: String? = null
        var standaloneWeather: String? = null
        var mood: String? = null
        var reason: String? = null
        var anger: String? = null
        val abilities = LinkedHashMap<String, AbilityMetric>()
        val traitMap = LinkedHashMap<String, MutableList<String>>()
        val clothingList = ArrayList<ClothingSlot>()
        val profileFields = LinkedHashMap<String, String>()

        var activeSection: String? = null

        for (raw in rawTexts) {
            val line = raw.trim()
            if (line.isEmpty()) {
                activeSection = null
                continue
            }
            if (TextZoneClassifier.isDividerLine(line)) continue

            // 1. 识别状态小节头：□ 素质 □ / □ 能力 □ / □ 经验 □ / □ 服装 □ / ▼--[Look]-- / ▼[－][Status]--
            val section = parseSectionHeader(line)
            if (section != null) {
                activeSection = section
                continue
            }
            // 检测行尾内联折叠头（如 `不快Lv 0  抑郁Lv 0  眠奸Lv 0  ▼[－][Look]----[显示立绘]`）
            val inlineTailSection = parseInlineTailSectionHeader(line)
            val effectiveLine = if (inlineTailSection != null) {
                stripInlineTailFoldout(line)
            } else {
                line
            }

            // 1.5 记录 Look/在场行中出现的人物方括号名（避免后续把 `[明罗] [留琴] [小铃]` 误当成蓝底 Buff 胶囊）
            if (activeSection == "Look" || activeSection == "服装" || effectiveLine.startsWith("[")) {
                com.eratw.port.android.portrait.HudLineParser.parsePresentNames(effectiveLine)?.let { names ->
                    if (names.none { isUiMenuBracketToken(it) || it.contains("时间停止") || it.contains("催眠") || it.contains("魔药") }) {
                        presentCharNamesInFrame.addAll(names)
                    }
                }
            }

            // 2. 房间与清洁度行（如：`绀野琳私室  清洁度:中` 或 `现在位置: 博丽神社`）
            parseRoomCleanliness(line)?.let { (room, clean) ->
                if (room.isNotEmpty()) location = room
                cleanliness = clean
            }
            parsePrefixedLocation(line)?.let { loc ->
                if (loc.isNotEmpty()) location = loc
            }
            if (TextZoneClassifier.isStandaloneWeatherStatusLine(line)) {
                normalizeStandaloneWeather(line)?.let { standaloneWeather = it }
            }

            // 3. 情绪 / 理性 / 愤怒 行
            if (line.startsWith("情绪") || line.contains("  理性:") || line.contains(" 理性：")) {
                extractLabeledSegment(line, "情绪")?.let { mood = it }
                extractLabeledSegment(line, "理性")?.let { reason = it }
                extractLabeledSegment(line, "愤怒")?.let { anger = it }
            }

            // 4. 好感度 / 信赖度 段位字母补充（支持 `[白莲] 好感度: S 29201` 与 `清兰(好感度: G 0, 信赖度: G 0 孩子个数:0 受孕: 〇 可吃饭 可吃点心) 愤怒:`）
            if (line.contains("好感度") || line.contains("信赖度")) {
                val parenSummary = parseParenthesizedTargetLine(line)
                if (parenSummary != null) {
                    parenTargetExps[parenSummary.name] = parenSummary
                    if (parenSummary.favorRank != null) charFavorRank[parenSummary.name] = parenSummary.favorRank
                    if (parenSummary.trustRank != null) charTrustRank[parenSummary.name] = parenSummary.trustRank
                    if (parenSummary.tags.isNotEmpty()) {
                        charTagsByName.getOrPut(parenSummary.name) { LinkedHashSet() }.addAll(parenSummary.tags)
                    }
                    if (parenSummary.angerText != null) anger = parenSummary.angerText
                } else {
                    val owner = leadingBracketName(line)
                    val fRank = extractRankAfterLabel(line, "好感度")
                    val tRank = extractRankAfterLabel(line, "信赖度")
                    if (owner != null) {
                        if (fRank != null) charFavorRank[owner] = fRank
                        if (tRank != null) charTrustRank[owner] = tRank
                    } else {
                        if (fRank != null) defaultFavorRank = fRank
                        if (tRank != null) defaultTrustRank = tRank
                    }
                }
            }

            // 5. 补齐全格式进度条（支持 `体力( 2000/ 2000)` 无空格括号、以及 `体 3845 气 4545 法 3052` 短标签）
            val namedGaugeHit = parseNamedCharacterGaugeRow(line)
            if (namedGaugeHit != null) {
                val (charName, gauges, extraTags) = namedGaugeHit
                val map = charGaugesByName.getOrPut(charName) { LinkedHashMap() }
                map.putAll(gauges)
                if (extraTags.isNotEmpty()) {
                    charTagsByName.getOrPut(charName) { LinkedHashSet() }.addAll(extraTags)
                }
                continue
            }
            val leadingGauges = scanGaugeTokens(line, requireLeadingGauge = true)
            if (leadingGauges.isNotEmpty()) {
                globalGauges.putAll(leadingGauges)
                extractNonNumericBrackets(line).forEach { tok ->
                    if (tok.length in 2..12 &&
                        GAUGE_LABELS.none { (raw, canon) -> tok == raw || tok == canon } &&
                        !isUiMenuBracketToken(tok)
                    ) {
                        inlineBuffChips.add(tok)
                    }
                }
                continue
            }

            // 6. 服装 / Look 行（`【上半身】哥特泰丽塔裙 / 【下半身】…` 或 `□ 服装 □` 下属条目）
            if (parseClothingLine(line, activeSection == "服装" || activeSection == "Look", clothingList)) {
                continue
            }

            // 7. 特征与素质行（`性的特征:[处女][无接吻经验]`、`【素质】…`、或 `□ 素质 □` 下属 `[恋慕] [处女]`）
            if (parseTraitLine(line, activeSection, traitMap)) {
                continue
            }

            // 8. 角色基础资料行（`名字: 灵梦`、`称呼: 灵梦`、`种族: 人类`）
            parseProfileField(line)?.let { (k, v) ->
                profileFields[k] = v
            }

            // 9. 多列能力 / 感觉 / 技能 / 经验 / 刻印 / 参数网格（如 `C感觉: G 0  V感觉: G 0`、`技巧: E 2`）
            scanAbilityMetrics(effectiveLine, activeSection, abilities)
            if (inlineTailSection != null) {
                activeSection = inlineTailSection
            }
        }

        // 拆分日期行中的纯日期、时间与天气温度
        val (cleanDate, parsedTime, weather) = splitDateTimeWeather(hud.dateText, hud.time)

        // 组装主角与在场目标角色档案列表（当前目标对象置首，便于右上角直接检视目标）
        val characters = buildInspectedCharacters(
            hud = hud,
            globalGauges = globalGauges,
            charGaugesByName = charGaugesByName,
            charTagsByName = charTagsByName,
            charFavorRank = charFavorRank,
            charTrustRank = charTrustRank,
            parenTargetExps = parenTargetExps,
            defaultFavorRank = defaultFavorRank,
            defaultTrustRank = defaultTrustRank,
            mood = mood,
            reason = reason,
            anger = anger,
            profileName = profileFields["名字"] ?: profileFields["姓名"],
        )

        val traitGroups = traitMap.entries
            .filter { it.value.isNotEmpty() }
            .map { TraitGroup(it.key, it.value.distinct()) }

        val allKnownCharNames = LinkedHashSet<String>(presentCharNamesInFrame).apply {
            characters.forEach { add(it.name) }
            charGaugesByName.keys.forEach { add(it) }
            parenTargetExps.keys.forEach { add(it) }
        }
        val cleanedBuffChips = (hud.buffChips + inlineBuffChips)
            .distinct()
            .filterNot { chip ->
                isUiMenuBracketToken(chip) ||
                    allKnownCharNames.any { isSameCharacterName(chip, it) }
            }

        return CharacterStatusSnapshot(
            dateText = cleanDate,
            timeText = parsedTime,
            weatherText = weather ?: standaloneWeather,
            locationText = location,
            cleanlinessText = cleanliness,
            money = hud.money,
            chips = hud.chips,
            fortune = hud.fortune,
            characters = characters,
            globalGauges = globalGauges,
            buffChips = cleanedBuffChips,
            abilities = abilities.values.toList(),
            traitGroups = traitGroups,
            clothing = clothingList.distinct(),
            profileFields = profileFields.entries.map { it.key to it.value },
        )
    }

    /** 识别 `□ 素质 □`、`■ 能力 ■`、`▼--[Look]--`、`▼[－][Status]--` 等小节头（排除地图方块墙体如 `■■■■`）。 */
    internal fun parseSectionHeader(line: String): String? {
        if ((line.startsWith("□") && line.endsWith("□")) ||
            (line.startsWith("■") && line.endsWith("■")) ||
            (line.startsWith("◇") && line.endsWith("◇"))
        ) {
            val inner = line.substring(1, line.length - 1).trim()
            if (inner.length in 1..16 &&
                inner.any { it.isLetter() } &&
                inner.none { it == '■' || it == '□' || it == '│' || it == '｜' || it == '|' }
            ) {
                return inner
            }
        }
        if (line.startsWith("▼") || line.startsWith("▲") || line.startsWith("▽") || line.startsWith("△")) {
            return extractFoldoutSectionName(line)
        }
        return null
    }

    /** 识别拼在 PALAM 行尾部的折叠头（如 `不快Lv 0  抑郁Lv 0  ▼[－][Look]-----[显示立绘]` -> `"Look"`）。 */
    internal fun parseInlineTailSectionHeader(line: String): String? {
        val marker = line.indexOfAny(charArrayOf('▼', '▲', '▽', '△'))
        if (marker <= 0) return null
        return extractFoldoutSectionName(line.substring(marker))
    }

    private fun stripInlineTailFoldout(line: String): String {
        val marker = line.indexOfAny(charArrayOf('▼', '▲', '▽', '△'))
        return if (marker > 0) line.substring(0, marker).trimEnd() else line
    }

    private fun extractFoldoutSectionName(foldout: String): String? {
        for (known in listOf("Status", "Palam", "Look")) {
            if (foldout.contains("[$known]", ignoreCase = true) || foldout.contains("][$known", ignoreCase = true)) {
                return known
            }
        }
        if (foldout.startsWith("▼--[") || foldout.startsWith("▲--[")) {
            val close = foldout.indexOf(']', 4)
            if (close > 4) return foldout.substring(4, close).trim()
        }
        return null
    }

    /**
     * 归一化判断两个名字是否指向同一角色：
     * - 和风全名 vs 简称：`本居 小铃` ↔ `小铃`、`博丽 灵梦` ↔ `灵梦`
     * - 音译中点名 vs 简称：`蕾蒂·霍瓦特洛克` ↔ `蕾蒂`、`帕秋莉·诺蕾姬` ↔ `帕秋莉`
     */
    internal fun isSameCharacterName(a: String, b: String): Boolean {
        val ca = a.replace(" ", "").replace("　", "").trim()
        val cb = b.replace(" ", "").replace("　", "").trim()
        if (ca.isEmpty() || cb.isEmpty()) return false
        if (ca == cb) return true
        val minLen = minOf(ca.length, cb.length)
        if (minLen >= 2) {
            if (ca.endsWith(cb) || cb.endsWith(ca)) return true
            if (ca.startsWith(cb) || cb.startsWith(ca)) return true
            val dotChars = charArrayOf('·', '・', '･', '•', '.')
            for (d in dotChars) {
                if (ca.startsWith("$cb$d") || cb.startsWith("$ca$d")) return true
                if (ca.endsWith("$d$cb") || cb.endsWith("$d$ca")) return true
            }
        }
        return false
    }

    /** 扫描一行中的数值条（兼容 `体力( 2000/ 2000)`、`体力: 2000/2000`、`体 3845 气 4545`）。 */
    internal fun scanGaugeTokens(line: String, requireLeadingGauge: Boolean): Map<String, BarValue> {
        if (line.isEmpty()) return emptyMap()
        // 避免把 `(体力-50 气力-80)` 这类消耗变动行误判成当前状态条
        if (TextZoneClassifier.isDeltaLine(line)) return emptyMap()
        if (requireLeadingGauge && matchGaugeAt(line, 0) == null) return emptyMap()

        val hits = ArrayList<Triple<String, Int, Int>>()
        var i = 0
        while (i < line.length) {
            val atBoundary = i == 0 || isWs(line[i - 1]) || line[i - 1] == ']' || line[i - 1] == ')'
            if (atBoundary) {
                val m = matchGaugeAt(line, i)
                if (m != null) {
                    hits += Triple(m.second, i, i + m.first.length)
                    i += m.first.length
                    continue
                }
            }
            i++
        }
        if (hits.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, BarValue>()
        for (idx in hits.indices) {
            val (canonical, _, labelEnd) = hits[idx]
            val windowEnd = hits.getOrNull(idx + 1)?.second ?: line.length
            parseBarValueInWindow(line, labelEnd, windowEnd)?.let { bar ->
                out[canonical] = bar
            }
        }
        return out
    }

    private fun matchGaugeAt(line: String, at: Int): Pair<String, String>? {
        val actualAt = if (line[at] == '[') at + 1 else at
        for ((raw, canonical) in GAUGE_LABELS) {
            if (!line.startsWith(raw, actualAt)) continue
            var end = actualAt + raw.length
            if (line[at] == '[') {
                if (end >= line.length || line[end] != ']') continue
                end++
            }
            if (end < line.length) {
                val next = line[end]
                if (!isWs(next) && next != '(' && next != '（' && next != ':' && next != '：' && next !in GAUGE_BAR_GLYPHS) {
                    continue
                }
            }
            val tokenLen = end - at
            return line.substring(at, at + tokenLen) to canonical
        }
        return null
    }

    private fun parseBarValueInWindow(s: String, from: Int, until: Int): BarValue? {
        var i = from
        while (i < until && s[i] !in '0'..'9') {
            // 若在遇到数字前撞见 `+/-` 号，是增减变动而非状态读数
            if ((s[i] == '+' || s[i] == '-') && i + 1 < until && s[i + 1] in '0'..'9') return null
            i++
        }
        if (i >= until) return null
        var j = i
        while (j < until && s[j] in '0'..'9') j++
        val cur = s.substring(i, j).toIntOrNull() ?: return null
        var k = j
        while (k < until && isWs(s[k])) k++
        var maxVal: Int? = null
        if (k < until && s[k] == '/') {
            k++
            while (k < until && isWs(s[k])) k++
            var m = k
            while (m < until && s[m] in '0'..'9') m++
            if (m > k) maxVal = s.substring(k, m).toIntOrNull()
        }
        return BarValue(cur, maxVal)
    }

    /** 解析角色前缀数值行，如 `白莲  [体力] 2666  气 2370  法 754  酒 0` 或 `(=主人公)清  Erection!!  体 1818 气 1224`。 */
    private fun parseNamedCharacterGaugeRow(line: String): Triple<String, Map<String, BarValue>, List<String>>? {
        var rest = line
        if (rest.startsWith("(=主人公)")) {
            rest = rest.removePrefix("(=主人公)").trim()
        } else if (rest.startsWith("(主角)")) {
            rest = rest.removePrefix("(主角)").trim()
        }
        val firstWs = rest.indexOfFirst { isWs(it) }
        if (firstWs !in 1..14) return null
        val name = rest.substring(0, firstWs).trim()
        if (name.any { it == ':' || it == '：' || it == '[' || it == ']' || it == '(' || it == ')' || it in '0'..'9' }) {
            return null
        }
        // 避免首词自身就是「体力」「法力」
        if (GAUGE_LABELS.any { it.first == name }) return null
        val tail = rest.substring(firstWs).trim()
        if (!tail.contains("[体力]") && !tail.contains("体 ")) return null
        val gauges = scanGaugeTokens(tail, requireLeadingGauge = false)
        if (gauges.isEmpty()) return null
        val tags = ArrayList<String>()
        if (tail.contains("Erection!!")) tags += "Erection!!"
        if (tail.contains("危险日")) tags += "危险日"
        return Triple(name, gauges, tags)
    }

    private fun parseRoomCleanliness(line: String): Pair<String, String>? {
        val idx = line.indexOf("清洁度")
        if (idx < 0 || line.length > 64) return null
        val room = line.substring(0, idx).trim()
        val clean = line.substring(idx).trim()
        return room to clean
    }

    private fun parsePrefixedLocation(line: String): String? {
        for (p in LOCATION_PREFIXES) {
            if (line.startsWith(p)) {
                return line.substring(p.length).trim().trimStart(':', '：').trim()
            }
        }
        return null
    }

    internal fun parseClothingLine(
        line: String,
        inClothingSection: Boolean,
        out: MutableList<ClothingSlot>,
    ): Boolean {
        // 形态 1：`【上半身】哥特泰丽塔裙 / 【下半身】哥特洛丽塔裙`
        if (line.startsWith("【") && line.contains("】") && !line.endsWith("】")) {
            val segments = line.split('/')
            var added = false
            for (seg in segments) {
                val s = seg.trim()
                if (s.startsWith("【")) {
                    val close = s.indexOf('】')
                    if (close > 1 && close < s.length - 1) {
                        val part = s.substring(1, close).trim()
                        val item = s.substring(close + 1).trim()
                        if (part.isNotEmpty() && item.isNotEmpty()) {
                            out += ClothingSlot(part, item)
                            added = true
                        }
                    }
                }
            }
            if (added) return true
        }
        // 形态 2：处在 `□ 服装 □` 或 `Look` 区块下的 `[帽子] 大蝴蝶结` 或 `上半身: 巫女服`
        if (inClothingSection) {
            if (line.startsWith("[")) {
                var i = 0
                var added = false
                while (i < line.length) {
                    val open = line.indexOf('[', i)
                    if (open < 0) break
                    val close = line.indexOf(']', open + 1)
                    if (close < 0) break
                    val part = line.substring(open + 1, close).trim()
                    val nextOpen = line.indexOf('[', close + 1).let { if (it < 0) line.length else it }
                    val item = line.substring(close + 1, nextOpen).trim().trimStart(':', '：').trim()
                    if (part.isNotEmpty() && item.isNotEmpty()) {
                        out += ClothingSlot(part, item)
                        added = true
                    }
                    i = nextOpen
                }
                if (added) return true
            }
            val colon = indexOfColon(line)
            if (colon in 1..12) {
                val part = line.substring(0, colon).trim()
                val item = line.substring(colon + 1).trim()
                if (part.isNotEmpty() && item.isNotEmpty()) {
                    out += ClothingSlot(part, item)
                    return true
                }
            }
        }
        return false
    }

    internal fun parseTraitLine(
        line: String,
        activeSection: String?,
        out: MutableMap<String, MutableList<String>>,
    ): Boolean {
        // 形态 1：`性的特征:[处女][无接吻经验]`、`身体的特征:…`、`【素质】[恋慕] [处女]`
        for (prefix in TRAIT_LINE_PREFIXES) {
            if (line.startsWith(prefix)) {
                val title = prefix.trim('【', '】', ':', '：').ifEmpty { "素质" }
                val rest = line.substring(prefix.length).trim().trimStart(':', '：').trim()
                val brackets = extractNonNumericBrackets(rest)
                val items = if (brackets.isNotEmpty()) {
                    brackets
                } else {
                    rest.split(' ', '　', '、', '/').map { it.trim() }.filter { it.isNotEmpty() }
                }
                if (items.isNotEmpty()) {
                    out.getOrPut(title) { ArrayList() }.addAll(items)
                    return true
                }
            }
        }
        // 形态 2：在素质/陷落/特征小节内，或整行完全由非数字 `[特质]` 标签组成（且 ≥2 枚，排除在场单人按钮）
        val inTraitSec = activeSection != null &&
            (activeSection.contains("素质") || activeSection.contains("素質") || activeSection.contains("特征"))
        if (isPureNonNumericBracketRow(line)) {
            val tokens = extractNonNumericBrackets(line)
            if (inTraitSec && tokens.isNotEmpty()) {
                out.getOrPut(activeSection ?: "素质") { ArrayList() }.addAll(tokens)
                return true
            }
            if (tokens.size >= 3 &&
                tokens.none { it in HudLineParser_STATUS_SKIP || isUiMenuBracketToken(it) } &&
                !TextZoneClassifier.isMapRegionTabRow(line)
            ) {
                out.getOrPut("素质") { ArrayList() }.addAll(tokens)
                return true
            }
        }
        return false
    }

    private fun parseProfileField(line: String): Pair<String, String>? {
        val colon = indexOfColon(line)
        if (colon !in 1..8) return null
        val key = line.substring(0, colon).trim()
        if (key !in PROFILE_KEYS) return null
        var value = line.substring(colon + 1).trim()
        // 剥掉行尾附带的 `[变更]` 等内联编辑按钮文案
        val editIdx = value.indexOf("[变更]")
        if (editIdx >= 0) value = value.substring(0, editIdx).trim()
        // 仅取连续双空白之前的首个字段值
        val twoSpaces = findDoubleSpace(value)
        if (twoSpaces > 0) value = value.substring(0, twoSpaces).trim()
        return if (value.isNotEmpty()) key to value else null
    }

    /**
     * 扫描多列能力 / 感觉 / 技能 / 经验 / 刻印行：
     * 例：`C感觉: G 0   V感觉: G 0   A感觉: G 0`
     * 例：`亲密: E 2   技巧: D 3   话术技能: E 2`
     * 例：`会话经验: 120   清扫经验: 45` 或 `苦痛刻印: Lv1`
     */
    internal fun scanAbilityMetrics(
        line: String,
        activeSection: String?,
        out: MutableMap<String, AbilityMetric>,
    ) {
        if (line.startsWith("第") && line.contains("所持金")) return
        if (line.contains("好感度") || line.contains("信赖度") || line.contains("欲求不满度")) return
        if (line.contains("今日运势") || line.contains("起床时间") || line.contains("自宅位置")) return
        if (line.startsWith("工作情报")) return

        val chunks = splitMultiColumnChunks(line)
        if (chunks.isEmpty()) return

        val parsedInLine = ArrayList<AbilityMetric>(chunks.size)
        for (chunk in chunks) {
            val metric = parseSingleAbilityChunk(chunk, activeSection) ?: continue
            parsedInLine += metric
        }
        // 单行至少命中 2 项、或处在明确的能力/经验/刻印/参数小节内、或名称以明确能力词结尾才采纳，绝不误伤叙述句
        val inMetricSection = activeSection != null && (
            activeSection.contains("能力") ||
                activeSection.contains("经验") ||
                activeSection.contains("經驗") ||
                activeSection.contains("刻印") ||
                activeSection.contains("宝珠") ||
                activeSection.contains("Palam", ignoreCase = true) ||
                activeSection.contains("感觉")
            )
        if (parsedInLine.size >= 2 || (parsedInLine.size == 1 && (inMetricSection || isStrongMetricName(parsedInLine[0].name)))) {
            for (m in parsedInLine) {
                out[m.name] = m
            }
        }
    }

    internal fun isAbilityGridLine(line: String): Boolean {
        val sink = LinkedHashMap<String, AbilityMetric>()
        scanAbilityMetrics(line, activeSection = null, out = sink)
        return sink.isNotEmpty()
    }

    private fun parseSingleAbilityChunk(chunk: String, activeSection: String?): AbilityMetric? {
        val s = chunk.trim()
        if (s.length < 3 || s.length > 32) return null
        val colon = indexOfColon(s)
        val name: String
        val rhs: String
        if (colon in 1..12) {
            name = s.substring(0, colon).trim()
            rhs = s.substring(colon + 1).trim()
        } else {
            // 无冒号形态（如 `快Ｃ 120 Lv1` 或 `会话经验 120`）
            val ws = s.indexOfFirst { isWs(it) || it == '[' }
            if (ws !in 1..12) return null
            name = s.substring(0, ws).trim()
            rhs = s.substring(ws).trim()
        }
        if (name.isEmpty() || rhs.isEmpty()) return null
        if (name in PROFILE_KEYS || GAUGE_LABELS.any { it.first == name }) return null
        if (name.any {
                it == '[' || it == ']' || it == '(' || it == ')' ||
                    it == '（' || it == '）' || it == '/' ||
                    it == '「' || it == '」' || it == '【' || it == '】' || it in '0'..'9'
            }
        ) {
            return null
        }

        // 解析右侧：`G 0` / `Ex 12` / `Lv3` / `120` / `[ 120/ 1000]`
        val cleanRhs = stripGaugeBars(rhs)
        if (cleanRhs.isEmpty()) return null
        var rank: String? = null
        var valueStr: String? = null

        val tokens = cleanRhs.split(' ', '　').filter { it.isNotEmpty() }
        if (tokens.size >= 2 && isRankToken(tokens[0]) && hasAsciiDigits(tokens[1])) {
            rank = tokens[0]
            valueStr = tokens[1]
        } else if (tokens.isNotEmpty() && tokens[0].startsWith("Lv", ignoreCase = true) && tokens[0].length <= 6) {
            rank = tokens[0]
            valueStr = tokens.getOrNull(1)?.takeIf(::hasAsciiDigits) ?: tokens[0]
        } else if (tokens.isNotEmpty() && isPureNumberOrFraction(tokens[0])) {
            valueStr = tokens[0]
            if (tokens.size >= 2 && tokens[1].startsWith("Lv", ignoreCase = true)) {
                rank = tokens[1]
            }
        }
        if (valueStr == null) return null

        val category = classifyAbilityCategory(name, activeSection)
        return AbilityMetric(name = name, rank = rank, value = valueStr, category = category)
    }

    private fun classifyAbilityCategory(name: String, activeSection: String?): AbilityCategory {
        if (name in SENSATION_NAMES || name.endsWith("感觉") || name.endsWith("感覚")) return AbilityCategory.SENSATION
        if (name in TECHNIQUE_NAMES) return AbilityCategory.TECHNIQUE
        if (name.endsWith("经验") || name.endsWith("経験") || activeSection?.contains("经验") == true) return AbilityCategory.EXP
        if (name.endsWith("刻印") || activeSection?.contains("刻印") == true) return AbilityCategory.MARK
        if (name in PALAM_NAMES || name.endsWith("的珠") || name.endsWith("之珠") ||
            activeSection?.equals("Palam", ignoreCase = true) == true || activeSection?.contains("宝珠") == true
        ) {
            return AbilityCategory.PALAM
        }
        if (SKILL_SUFFIXES.any { name.endsWith(it) }) return AbilityCategory.SKILL
        return AbilityCategory.ABILITY
    }

    private fun isStrongMetricName(name: String): Boolean =
        name in SENSATION_NAMES ||
            name in PALAM_NAMES ||
            name.endsWith("感觉") ||
            name.endsWith("感覚") ||
            name.endsWith("经验") ||
            name.endsWith("経験") ||
            name.endsWith("刻印") ||
            name.endsWith("技能") ||
            name.endsWith("精神") ||
            name.endsWith("癖") ||
            name.endsWith("中毒")

    private fun buildInspectedCharacters(
        hud: HudSnapshot,
        globalGauges: Map<String, BarValue>,
        charGaugesByName: Map<String, Map<String, BarValue>>,
        charTagsByName: Map<String, Set<String>>,
        charFavorRank: Map<String, String>,
        charTrustRank: Map<String, String>,
        parenTargetExps: Map<String, ParenthesizedTargetSummary>,
        defaultFavorRank: String?,
        defaultTrustRank: String?,
        mood: String?,
        reason: String?,
        anger: String?,
        profileName: String?,
    ): List<InspectedCharacter> {
        val list = ArrayList<InspectedCharacter>()
        val usedNames = HashSet<String>()

        // 1. 多人场景中的在场目标对象块（首个块即当前目标）
        fun isAlreadyUsed(name: String): Boolean = usedNames.any { isSameCharacterName(it, name) }
        fun matchingGaugesFor(name: String): Map<String, BarValue>? =
            charGaugesByName[name] ?: charGaugesByName.entries.firstOrNull { isSameCharacterName(it.key, name) }?.value
        fun matchingTagsFor(name: String): Set<String>? =
            charTagsByName[name] ?: charTagsByName.entries.firstOrNull { isSameCharacterName(it.key, name) }?.value

        hud.blocks.forEachIndexed { idx, block ->
            if (isAlreadyUsed(block.name)) return@forEachIndexed
            val mergedGauges = LinkedHashMap<String, BarValue>()
            block.stats.forEach { (k, v) -> mergedGauges[if (k == "酒") "酒气" else if (k == "精") "精力" else k] = v }
            matchingGaugesFor(block.name)?.let { mergedGauges.putAll(it) }
            val tags = ArrayList<String>()
            if (block.dangerDay) tags += "危险日前"
            block.exps.pregnancy?.takeIf { it == "○" }?.let { tags += "怀孕" }
            block.exps.conception?.takeIf { it == "○" }?.let { tags += "受孕" }
            matchingTagsFor(block.name)?.let { tags.addAll(it) }

            list += InspectedCharacter(
                name = block.name,
                isProtagonist = false,
                isCurrentTarget = idx == 0,
                gauges = mergedGauges,
                favor = block.exps.favor,
                favorRank = charFavorRank[block.name] ?: if (idx == 0) defaultFavorRank else null,
                trust = block.exps.trust,
                trustRank = charTrustRank[block.name] ?: if (idx == 0) defaultTrustRank else null,
                frustration = block.exps.frustration,
                moodText = if (idx == 0) mood else null,
                reasonText = if (idx == 0) reason else null,
                angerText = if (idx == 0) anger else null,
                workPlace = if (idx == 0) hud.work?.place else null,
                battleRank = if (idx == 0) hud.work?.battleRank else null,
                battlePower = if (idx == 0) hud.work?.battlePower else null,
                statusTags = tags.distinct(),
            )
            usedNames += block.name
        }

        // 1.5 EraTW 单目标括弧形态：`本居 小铃(好感度: G 0, 信赖度: G 0 孩子个数:0 受孕: 〇 可吃饭 可吃点心)`
        if (parenTargetExps.isNotEmpty()) {
            val latestTargets = parenTargetExps.values.toList().asReversed()
            latestTargets.forEachIndexed { idx, summary ->
                if (!isAlreadyUsed(summary.name)) {
                    val mergedGauges = LinkedHashMap<String, BarValue>()
                    // 优先按全名/简称（如 `本居 小铃` -> `小铃`）精确匹配该角色专属数值条
                    matchingGaugesFor(summary.name)?.let { mergedGauges.putAll(it) }
                    if (mergedGauges.isEmpty() && idx == 0 && hud.blocks.isEmpty()) {
                        mergedGauges.putAll(globalGauges)
                    }
                    val tags = ArrayList<String>(summary.tags)
                    matchingTagsFor(summary.name)?.let { tags.addAll(it) }
                    list += InspectedCharacter(
                        name = summary.name,
                        isProtagonist = false,
                        isCurrentTarget = list.isEmpty(),
                        gauges = mergedGauges,
                        favor = summary.favor,
                        favorRank = summary.favorRank,
                        trust = summary.trust,
                        trustRank = summary.trustRank,
                        moodText = if (idx == 0) mood else null,
                        reasonText = if (idx == 0) reason else null,
                        angerText = summary.angerText ?: if (idx == 0) anger else null,
                        statusTags = tags.distinct(),
                    )
                    usedNames += summary.name
                }
            }
        }

        // 2. 单目标交互页（A3 形态：`hud.blocks` 为空但存在单人 `hud.exps` 好感度行）
        if (hud.blocks.isEmpty() && list.isEmpty() && hud.exps != null) {
            val targetName = profileName?.takeIf { it != hud.protagonist?.name } ?: "当前对象"
            val tags = ArrayList<String>()
            hud.exps.pregnancy?.takeIf { it == "○" }?.let { tags += "怀孕" }
            hud.exps.conception?.takeIf { it == "○" }?.let { tags += "受孕" }
            list += InspectedCharacter(
                name = targetName,
                isProtagonist = false,
                isCurrentTarget = true,
                gauges = globalGauges,
                favor = hud.exps.favor,
                favorRank = defaultFavorRank,
                trust = hud.exps.trust,
                trustRank = defaultTrustRank,
                frustration = hud.exps.frustration,
                moodText = mood,
                reasonText = reason,
                angerText = anger,
                workPlace = hud.work?.place,
                battleRank = hud.work?.battleRank,
                battlePower = hud.work?.battlePower,
                statusTags = tags,
            )
            usedNames += targetName
        }

        // 3. 主角档案（优先识别 `你  体 1460 气 1460 酒 0 精 1000` 与 `TSP` 全局条）
        val proto = hud.protagonist
        val detectedProtoName = proto?.name
            ?: charGaugesByName.keys.firstOrNull { !isAlreadyUsed(it) && (it == "你" || it == "主角" || it == "あなた") }
            ?: profileName?.takeIf { !isAlreadyUsed(it) }
            ?: if (globalGauges.isNotEmpty() && list.isEmpty()) "主角" else null
        if (detectedProtoName != null && !isAlreadyUsed(detectedProtoName)) {
            val protoGauges = LinkedHashMap<String, BarValue>()
            proto?.stats?.forEach { (k, v) -> protoGauges[if (k == "酒") "酒气" else if (k == "精") "精力" else k] = v }
            matchingGaugesFor(detectedProtoName)?.let { protoGauges.putAll(it) }
            // 主角永远吸收全局 TSP / 精力（若尚未有）；独自一人时吸收全部全局数值条
            if (protoGauges.isEmpty() && list.isEmpty()) {
                protoGauges.putAll(globalGauges)
            } else {
                globalGauges["TSP"]?.let { protoGauges.putIfAbsent("TSP", it) }
                globalGauges["精力"]?.let { protoGauges.putIfAbsent("精力", it) }
            }
            val tags = ArrayList<String>()
            proto?.markerLabel?.takeIf { it != detectedProtoName }?.let {
                tags += if (it == "清醒裾裾" || it == "清醒梆硬") "清醒" else it
            }
            matchingTagsFor(detectedProtoName)?.let { tags.addAll(it) }
            list += InspectedCharacter(
                name = detectedProtoName,
                isProtagonist = true,
                isCurrentTarget = list.isEmpty(),
                gauges = protoGauges,
                statusTags = tags.distinct(),
            )
        }
        return list
    }

    private fun normalizeStandaloneWeather(raw: String): String? {
        val sb = StringBuilder(raw.length)
        var prevSpace = true
        for (ch in raw) {
            if (ch == '☀' || ch == '☁' || ch == '☂' || ch == '☃' || ch == '⚡' ||
                ch == '―' || ch == '—' || ch == '<' || ch == '>' ||
                ch == '\uFE0F' || ch == '\uFE0E' || Character.isSurrogate(ch)
            ) {
                if (!prevSpace) {
                    sb.append(' ')
                    prevSpace = true
                }
                continue
            }
            if (ch.isWhitespace() || ch == '　') {
                if (!prevSpace) {
                    sb.append(' ')
                    prevSpace = true
                }
            } else {
                sb.append(ch)
                prevSpace = false
            }
        }
        return sb.toString().trim().ifEmpty { null }
    }

    private fun splitDateTimeWeather(rawDate: String?, explicitTime: String?): Triple<String?, String?, String?> {
        if (rawDate == null) return Triple(null, explicitTime, null)
        // 例：`夏之月 17日 (六)9时00分 (已时一点-小昼) — Ｃ敏感 —○ 气温20.0℃ <可吃饭>`
        val dashIdx = rawDate.indexOf('—').let { if (it >= 0) it else rawDate.indexOf("气温") }
        val head = if (dashIdx > 0) rawDate.substring(0, dashIdx).trim() else rawDate.trim()
        val weatherTail = if (dashIdx > 0) rawDate.substring(dashIdx).trim('—', ' ', '　') else null

        var time = explicitTime
        var dateOnly = head
        // 提取 `9时00分`
        var i = 0
        while (i < head.length - 2) {
            if (head[i] in '0'..'9') {
                var hEnd = i
                while (hEnd < head.length && head[hEnd] in '0'..'9') hEnd++
                if (hEnd < head.length && head[hEnd] == '时') {
                    var mEnd = hEnd + 1
                    while (mEnd < head.length && head[mEnd] in '0'..'9') mEnd++
                    if (mEnd > hEnd + 1 && mEnd < head.length && head[mEnd] == '分') {
                        time = head.substring(i, mEnd + 1)
                        dateOnly = head.substring(0, i).trim()
                        break
                    }
                }
            }
            i++
        }
        return Triple(dateOnly.ifEmpty { head }, time, weatherTail?.ifEmpty { null })
    }

    private fun splitMultiColumnChunks(line: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var wsRun = 0
        for (c in line) {
            if (isWs(c)) {
                wsRun++
                if (wsRun >= 2) {
                    if (sb.isNotEmpty()) {
                        out += sb.toString().trim()
                        sb.setLength(0)
                    }
                } else {
                    sb.append(' ')
                }
            } else {
                wsRun = 0
                sb.append(c)
            }
        }
        if (sb.isNotEmpty()) out += sb.toString().trim()
        return out.filter { it.isNotEmpty() }
    }

    private fun extractLabeledSegment(line: String, label: String): String? {
        val idx = line.indexOf(label)
        if (idx < 0) return null
        var p = idx + label.length
        while (p < line.length && (isWs(line[p]) || line[p] == ':' || line[p] == '：')) p++
        // 若标签值为空并直接紧接下一字段（例如 `情绪:          理性:★★★★★`），则本字段为空
        if (startsWithSiblingStatusLabel(line, p)) return null
        val sb = StringBuilder()
        var wsRun = 0
        while (p < line.length) {
            if (startsWithSiblingStatusLabel(line, p)) break
            val c = line[p]
            if (isWs(c)) {
                wsRun++
                if (wsRun >= 2) break
                sb.append(' ')
            } else {
                wsRun = 0
                sb.append(c)
            }
            p++
        }
        return sb.toString().trim().ifEmpty { null }
    }

    private fun startsWithSiblingStatusLabel(line: String, pos: Int): Boolean {
        if (pos >= line.length) return false
        for (lbl in SIBLING_STATUS_LABELS) {
            if (line.startsWith(lbl, pos)) {
                val after = pos + lbl.length
                if (after < line.length && (line[after] == ':' || line[after] == '：' || isWs(line[after]))) {
                    return true
                }
            }
        }
        return false
    }

    private fun leadingBracketName(line: String): String? {
        if (!line.startsWith("[")) return null
        val close = line.indexOf(']')
        if (close !in 2..16) return null
        return line.substring(1, close).trim().ifEmpty { null }
    }

    private fun extractRankAfterLabel(line: String, label: String): String? {
        val at = line.indexOf(label)
        if (at < 0) return null
        var p = at + label.length
        while (p < line.length && (isWs(line[p]) || line[p] == ':' || line[p] == '：')) p++
        val start = p
        while (p < line.length && line[p].isLetter()) p++
        if (p == start) return null
        val token = line.substring(start, p)
        return token.takeIf(::isRankToken)
    }

    private fun isRankToken(s: String): Boolean =
        s == "Ex" || s == "EX" || s == "SS" || s == "Ph" ||
            (s.length == 1 && s[0] in "SABCDEFG")

    private fun stripGaugeBars(rhs: String): String {
        val sb = StringBuilder(rhs.length)
        for (c in rhs) {
            if (c !in GAUGE_BAR_GLYPHS && c != '[' && c != ']' && c != '(' && c != ')') {
                sb.append(c)
            } else {
                sb.append(' ')
            }
        }
        return sb.toString().trim()
    }

    private fun isPureNumberOrFraction(s: String): Boolean {
        var sawDigit = false
        for (c in s) {
            when {
                c in '0'..'9' -> sawDigit = true
                c == '/' || c == '%' || c == ',' -> Unit
                else -> return false
            }
        }
        return sawDigit
    }

    private fun hasAsciiDigits(s: String): Boolean = s.any { it in '0'..'9' }

    private fun extractNonNumericBrackets(s: String): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < s.length) {
            val open = s.indexOf('[', i)
            if (open < 0) break
            val close = s.indexOf(']', open + 1)
            if (close < 0) break
            val inner = s.substring(open + 1, close).trim()
            if (inner.isNotEmpty() && !inner.all { it in '0'..'9' || it == '-' || it == '+' }) {
                out += inner
            }
            i = close + 1
        }
        return out
    }

    internal fun isPureNonNumericBracketRow(line: String): Boolean {
        var i = 0
        var count = 0
        while (i < line.length) {
            while (i < line.length && isWs(line[i])) i++
            if (i >= line.length) break
            if (line[i] != '[') return false
            val close = line.indexOf(']', i + 1)
            if (close <= i + 1) return false
            val inner = line.substring(i + 1, close).trim()
            if (inner.isEmpty() || inner.all { it in '0'..'9' || it == '-' || it == '+' }) return false
            count++
            i = close + 1
        }
        return count >= 1
    }

    private fun indexOfColon(s: String): Int {
        for (i in s.indices) {
            if (s[i] == ':' || s[i] == '：') return i
        }
        return -1
    }

    private fun findDoubleSpace(s: String): Int {
        var run = 0
        for (i in s.indices) {
            if (isWs(s[i])) {
                run++
                if (run >= 2) return i - 1
            } else {
                run = 0
            }
        }
        return -1
    }

    private fun isWs(c: Char): Boolean = c == ' ' || c == '　' || c == '\t'

    private val GAUGE_BAR_GLYPHS = setOf(
        '▁', '▂', '▃', '▄', '▅', '▆', '▇', '█', '▉', '▊', '▋', '▌', '▍', '▎', '▏', '■', '□', '*',
    )

    private data class ParenthesizedTargetSummary(
        val name: String,
        val favorRank: String?,
        val favor: Int?,
        val trustRank: String?,
        val trust: Int?,
        val angerText: String?,
        val tags: List<String>,
    )

    /** 解析 `清兰(好感度: G 0, 信赖度: G 0 孩子个数:0 受孕: 〇 可吃饭 可吃点心) 愤怒:` 形态的当前目标状态行。 */
    private fun parseParenthesizedTargetLine(line: String): ParenthesizedTargetSummary? {
        val open = line.indexOf('(').let { if (it > 0) it else line.indexOf('（') }
        if (open !in 1..20) return null
        val name = line.substring(0, open).trim()
        if (name.isEmpty() || name.any { it == '[' || it == ']' || it == ':' || it == '：' || it == '「' }) return null
        val afterOpen = line.substring(open + 1)
        if (!afterOpen.startsWith("好感度") && !afterOpen.contains("好感度:") && !afterOpen.contains("好感度：")) {
            return null
        }
        val favorRank = extractRankAfterLabel(line, "好感度")
        val favor = extractIntAfterLabel(line, "好感度")
        val trustRank = extractRankAfterLabel(line, "信赖度")
        val trust = extractIntAfterLabel(line, "信赖度")
        val angerText = extractLabeledSegment(line, "愤怒")?.takeIf { it.isNotBlank() }
        val tags = ArrayList<String>()
        if (line.contains("可吃饭")) tags += "可吃饭"
        if (line.contains("可吃点心")) tags += "可吃点心"
        if (line.contains("受孕: ○") || line.contains("受孕:○") || line.contains("受孕: 〇") || line.contains("受孕:〇")) {
            tags += "可受孕"
        }
        if (line.contains("危险日")) tags += "危险日"
        return ParenthesizedTargetSummary(
            name = name,
            favorRank = favorRank,
            favor = favor,
            trustRank = trustRank,
            trust = trust,
            angerText = angerText,
            tags = tags,
        )
    }

    private fun extractIntAfterLabel(line: String, label: String): Int? {
        val idx = line.indexOf(label)
        if (idx < 0) return null
        var i = idx + label.length
        while (i < line.length && (isWs(line[i]) || line[i] == ':' || line[i] == '：')) i++
        // 跳过段位字母（如 G / S / Ex）
        val start = i
        var j = i
        while (j < line.length && (line[j] in 'A'..'Z' || line[j] in 'a'..'z')) j++
        if (j > start && j < line.length && isWs(line[j])) {
            i = j
            while (i < line.length && isWs(line[i])) i++
        }
        var sign = 1
        if (i < line.length && line[i] == '-') {
            sign = -1
            i++
        }
        val numStart = i
        while (i < line.length && line[i] in '0'..'9') i++
        return if (i > numStart) line.substring(numStart, i).toIntOrNull()?.times(sign) else null
    }

    private fun isUiMenuBracketToken(token: String): Boolean {
        val compact = token.replace(" ", "").replace("　", "")
        return compact in UI_MENU_BRACKET_TOKENS
    }

    private val UI_MENU_BRACKET_TOKENS = setOf(
        "存档", "读档", "删档", "注释存档", "返回", "上一页", "下一页", "退出", "EXIT",
        "起床时间", "自宅位置", "日历", "主菜单", "系统菜单", "Status", "Palam", "Look",
    )

    private val LOCATION_PREFIXES = listOf("现在位置", "現在位置", "当前位置", "所在位置")
    private val SIBLING_STATUS_LABELS = listOf("情绪", "理性", "愤怒", "好感度", "信赖度", "欲求不满度", "孩子个数", "受孕")

    private val TRAIT_LINE_PREFIXES = listOf(
        "【素质】", "【素質】", "素质:", "素质：", "素質:", "素質：",
        "性的特征", "身体的特征", "精神的特征", "技术的特征", "陷落素质", "外貌特征",
    )

    private val HudLineParser_STATUS_SKIP = setOf(
        "显示立绘", "隐藏立绘", "显示设定", "显示自机立绘", "隐藏自机立绘", "变更",
    )
}
