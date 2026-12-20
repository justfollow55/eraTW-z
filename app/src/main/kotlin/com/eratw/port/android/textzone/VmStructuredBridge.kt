package com.eratw.port.android.textzone

import com.eratw.port.android.portrait.BarValue
import com.eratw.port.core.host.SpritePool
import com.eratw.port.core.vars.CharacterTable
import com.eratw.port.core.vars.CsvNameTable
import com.eratw.port.core.vars.VariableStore
import com.eratw.port.platform.image.SpriteBitmapSource

/**
 * 同地图房间内的角色分布摘要（直接读取 VM 内存 `CFLAG:现在位置`，不依赖文本解析）。
 */
data class VmRoomOccupant(
    val charIndex: Int,
    val charaNo: Int,
    val callName: String,
    val isSleeping: Boolean,
    val isCurrentTarget: Boolean,
)

/**
 * 当前所在主地图上有角色驻留的房间条目。
 */
data class VmRoomOccupancy(
    val locationId: Int,
    val roomName: String,
    val isCurrentRoom: Boolean,
    val occupants: List<VmRoomOccupant>,
)

/**
 * GPU 多图层纸娃娃的单个叠层描述（基础表情底图 + 腮红/爱心/愤怒/睡眠等独立特效层）。
 */
data class VmSpriteLayerSpec(
    val resource: String,
    val width: Int,
    val height: Int,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
)

/**
 * VM 内存中单个在场角色的完整权威档案（直接读 `CharacterTable` + `CsvNameTable` + `SpritePool`）。
 */
data class VmCharacterRecord(
    val charIndex: Int,
    val charaNo: Int,
    val name: String,
    val callName: String,
    val isProtagonist: Boolean,
    val isCurrentTarget: Boolean,
    val locationId: Int,
    val isSleeping: Boolean,
    val isUfufu: Boolean,
    val isAngry: Boolean,
    val favor: Int?,
    val favorRank: String?,
    val trust: Int?,
    val trustRank: String?,
    val gauges: Map<String, BarValue>,
    val moodText: String?,
    val moodValue: Int = 0,
    val reasonText: String?,
    val angerText: String?,
    val abilities: List<AbilityMetric>,
    val traitGroups: List<TraitGroup>,
    val statusTags: List<String>,
    val altPortraitSlot: Int = 0,
    val maxAltPortraitSlot: Int = 0,
    val fallbackSpriteResource: String?,
    val fallbackSpriteWidth: Int,
    val fallbackSpriteHeight: Int,
    val fallbackSpriteIsFace: Boolean,
    val fallbackSpriteLayers: List<VmSpriteLayerSpec> = emptyList(),
    val clothing: List<ClothingSlot> = emptyList(),
)

/**
 * 单回合 VM 内存只读结构化快照（于 VM 线程回合边界一次采集，不可变，UI 线程零锁读取）。
 */
data class VmStructuredSnapshot(
    val generation: Long,
    val isInGameplay: Boolean,
    val masterIndex: Int,
    val targetIndex: Int,
    val selectedTargetFlag: Int = 0,
    val dayTotal: Long,
    val season: Int,
    val dayOfMonth: Int,
    val timeMinutes: Int,
    val dateLabel: String?,
    val timeLabel: String?,
    val money: Long,
    val timeStopped: Boolean,
    val locationId: Int,
    val locationName: String?,
    val portraitDisplayOn: Boolean,
    val portraitUseFace: Boolean,
    val presentCharacters: List<VmCharacterRecord>,
    val roomDirectory: List<VmRoomOccupancy>,
) {
    /** 当前焦点目标角色（若在场无目标则回落到自机）。 */
    val activeTarget: VmCharacterRecord?
        get() = presentCharacters.firstOrNull { it.isCurrentTarget }
            ?: presentCharacters.firstOrNull { !it.isProtagonist }
            ?: presentCharacters.firstOrNull()
}

/**
 * VM 内存直读桥接提取器：直接从 Kotera [VariableStore] 与 [SpritePool] 提取结构化世界/角色/房间/立绘状态。
 *
 * 线程纪律：必须在 **VM 线程**（如 `onTurnBoundaryReached` / `onWaitBoundaryReached` 安全点）调用 [capture]；
 * 返回的 [VmStructuredSnapshot] 完全不可变，可经 `@Volatile` 安全交付 UI 线程读取，无需任何锁或文本正则解析。
 */
object VmStateExtractor {

    // CharacterTable.int0 列号（SystemLayout.charaInt0D）
    private const val COL_INT0_NO = 1

    // CharacterTable.str0 列号（SystemLayout.charaStr0D）
    private const val COL_STR0_NAME = 0
    private const val COL_STR0_CALLNAME = 1

    // CharacterTable.int1 列号（SystemLayout.charaInt1D）
    private const val COL_INT1_BASE = 0
    private const val COL_INT1_MAXBASE = 1
    private const val COL_INT1_ABL = 2
    private const val COL_INT1_TALENT = 3
    private const val COL_INT1_EXP = 4
    private const val COL_INT1_MARK = 5
    private const val COL_INT1_PALAM = 6
    private const val COL_INT1_CFLAG = 9
    private const val COL_INT1_EQUIP = 12

    // CsvNameTable 槽号（GameDataLoader.SLOT_FILES）
    private const val CSV_SLOT_ABL = 0
    private const val CSV_SLOT_EXP = 1
    private const val CSV_SLOT_TALENT = 2
    private const val CSV_SLOT_PALAM = 3
    private const val CSV_SLOT_MARK = 5
    private const val CSV_SLOT_BASE = 7
    private const val CSV_SLOT_STR = 10
    private const val CSV_SLOT_EQUIP = 11
    private const val CSV_SLOT_FLAG = 13
    private const val CSV_SLOT_CFLAG = 15

    private val EQUIP_SLOT_LABELS = mapOf(
        1 to "饰品",
        2 to "帽子",
        3 to "鞋",
        4 to "袜子",
        5 to "下身内衣",
        6 to "下身内衣",
        7 to "上身内衣",
        8 to "上身内衣",
        9 to "紧身衣",
        10 to "连体衣",
        11 to "裤子",
        12 to "下身上衣",
        13 to "连衣裙",
        14 to "和服",
        15 to "裙子",
        16 to "上身上衣",
        17 to "上身上衣",
        18 to "外衣",
        19 to "附件1",
        20 to "附件2",
        21 to "附件3",
        22 to "腕部",
    )

    // EraTW 标准常量回退值（优先按 CSV 名字表反查，查不到才回退）
    private const val DEFAULT_BASE_STA = 0
    private const val DEFAULT_BASE_ENE = 1
    private const val DEFAULT_BASE_VIGOR = 6
    private const val DEFAULT_BASE_MANA = 7
    private const val DEFAULT_BASE_TSP = 8
    private const val DEFAULT_BASE_MOOD = 10
    private const val DEFAULT_BASE_REASON = 11
    private const val DEFAULT_BASE_ANGER = 12
    private const val DEFAULT_BASE_ALCOHOL = 15

    private const val DEFAULT_CFLAG_FAVOR = 2
    private const val DEFAULT_CFLAG_TRUST = 4
    private const val DEFAULT_CFLAG_LOCATION = 300
    private const val DEFAULT_CFLAG_SLEEP = 313
    private const val DEFAULT_CFLAG_UFUFU = 317
    private const val DEFAULT_CFLAG_ANGRY = 318
    private const val DEFAULT_CFLAG_SAME_ROOM = 319
    private const val DEFAULT_CFLAG_ALT_PORTRAIT = 564

    private const val DEFAULT_FLAG_TIMESTOP = 70
    private const val DEFAULT_FLAG_IMAGE_DISPLAY = 1042
    private const val DEFAULT_FLAG_PORTRAIT_KIND = 1047

    private val SEASON_NAMES = arrayOf("", "春之月", "夏之月", "秋之月", "冬之月")
    private val WEEKDAY_NAMES = arrayOf("日", "一", "二", "三", "四", "五", "六")

    // EraTW 标准主要 PALAM 下标（与原版 Palam 面板展示顺序一致）
    private val STANDARD_PALAM_INDICES = intArrayOf(
        0, 1, 2, 3, 4, 9, 10, 11, 12, 13, 14, 15, 16, 20, 21, 30, 31, 32, 33,
    )

    private val DEFAULT_PALAM_LEVELS = longArrayOf(
        0L, 100L, 500L, 3000L, 10000L, 30000L, 60000L, 100000L, 150000L, 250000L,
        500000L, 1000000L, 5000000L, 10000000L, 50000000L,
    )

    private val SENSATION_ABL_INDICES = setOf(0, 1, 2, 3, 4)

    /**
     * 在 VM 线程安全点从 [store] 采集一份完整不可变快照。
     */
    fun capture(
        store: VariableStore,
        generation: Long,
        clothNameResolver: ((partIdx: Int, equipId: Int, charIndex: Int) -> String?)? = null,
    ): VmStructuredSnapshot? {
        val chars = store.characters
        val charCount = chars.count
        if (charCount <= 0) return null

        val csv = store.registry.csvTables
        val ablNames = csv.getOrNull(CSV_SLOT_ABL)
        val expNames = csv.getOrNull(CSV_SLOT_EXP)
        val talentNames = csv.getOrNull(CSV_SLOT_TALENT)
        val palamNames = csv.getOrNull(CSV_SLOT_PALAM)
        val markNames = csv.getOrNull(CSV_SLOT_MARK)
        val baseNames = csv.getOrNull(CSV_SLOT_BASE)
        val strNames = csv.getOrNull(CSV_SLOT_STR)
        val equipNames = csv.getOrNull(CSV_SLOT_EQUIP)
        val flagNames = csv.getOrNull(CSV_SLOT_FLAG)
        val cflagNames = csv.getOrNull(CSV_SLOT_CFLAG)

        val masterIdx = readGlobalInt(store, "MASTER", 0L).toInt().coerceIn(0, charCount - 1)
        val rawTargetIdx = readGlobalInt(store, "TARGET", 0L).toInt()
        val targetIdx = if (rawTargetIdx in 1 until charCount) rawTargetIdx else -1
        val selectedTargetFlag = readGlobalInt(store, "TFLAG", 104L).toInt()

        val dayTotal = readGlobalInt(store, "DAY", 0L)
        val season = readGlobalInt(store, "DAY", 2L).toInt()
        val dayOfMonth = readGlobalInt(store, "DAY", 3L).toInt()
        val timeMinutes = readGlobalInt(store, "TIME", 0L).toInt()
        val money = readGlobalInt(store, "MONEY", 0L)

        val flagTimestopIdx = resolveKey(flagNames, DEFAULT_FLAG_TIMESTOP, "时间停止", "時間停止")
        val flagImageDisplayIdx = resolveKey(flagNames, DEFAULT_FLAG_IMAGE_DISPLAY, "画像表示")
        val flagPortraitKindIdx = resolveKey(flagNames, DEFAULT_FLAG_PORTRAIT_KIND, "立绘种类", "立ち絵種類")

        val timeStopped = readGlobalInt(store, "FLAG", flagTimestopIdx.toLong()) != 0L
        val imageDisplayRaw = readGlobalInt(store, "FLAG", flagImageDisplayIdx.toLong())
        val portraitDisplayOn = imageDisplayRaw != 0L
        val portraitUseFace = readGlobalInt(store, "FLAG", flagPortraitKindIdx.toLong()) != 0L

        val baseStaIdx = resolveKey(baseNames, DEFAULT_BASE_STA, "体力")
        val baseEneIdx = resolveKey(baseNames, DEFAULT_BASE_ENE, "气力", "気力")
        val baseVigorIdx = resolveKey(baseNames, DEFAULT_BASE_VIGOR, "精力")
        val baseManaIdx = resolveKey(baseNames, DEFAULT_BASE_MANA, "法力")
        val baseTspIdx = resolveKey(baseNames, DEFAULT_BASE_TSP, "TSP")
        val baseMoodIdx = resolveKey(baseNames, DEFAULT_BASE_MOOD, "情绪", "ムード")
        val baseReasonIdx = resolveKey(baseNames, DEFAULT_BASE_REASON, "理性")
        val baseAngerIdx = resolveKey(baseNames, DEFAULT_BASE_ANGER, "愤怒", "怒り")
        val baseAlcoholIdx = resolveKey(baseNames, DEFAULT_BASE_ALCOHOL, "酒气", "酒気")

        val cflagFavorIdx = resolveKey(cflagNames, DEFAULT_CFLAG_FAVOR, "好感度")
        val cflagTrustIdx = resolveKey(cflagNames, DEFAULT_CFLAG_TRUST, "信赖度", "信頼度")
        val cflagLocationIdx = resolveKey(cflagNames, DEFAULT_CFLAG_LOCATION, "现在位置", "現在位置")
        val cflagSleepIdx = resolveKey(cflagNames, DEFAULT_CFLAG_SLEEP, "睡眠")
        val cflagUfufuIdx = resolveKey(cflagNames, DEFAULT_CFLAG_UFUFU, "诶嘿嘿", "うふふ")
        val cflagAngryIdx = resolveKey(cflagNames, DEFAULT_CFLAG_ANGRY, "勃然大怒", "ブチギレ")
        val cflagSameRoomIdx = resolveKey(cflagNames, DEFAULT_CFLAG_SAME_ROOM, "同室")
        val cflagAltPortraitIdx = resolveKey(cflagNames, DEFAULT_CFLAG_ALT_PORTRAIT, "使用中的替换画像", "差し替え適用")

        val masterLocation = readCharaInt1(chars, COL_INT1_CFLAG, masterIdx, cflagLocationIdx).toInt()
        val masterStaMax = readCharaInt1(chars, COL_INT1_MAXBASE, masterIdx, baseStaIdx)
        val masterName = readCharaName(store, chars, masterIdx, COL_STR0_NAME)
        val isInGameplay = charCount >= 2 && (
            masterLocation > 0 ||
                dayTotal > 0L ||
                timeMinutes > 0 ||
                targetIdx > 0 ||
                (masterStaMax > 0L && masterName.isNotBlank())
            )

        if (!isInGameplay) {
            return VmStructuredSnapshot(
                generation = generation,
                isInGameplay = false,
                masterIndex = masterIdx,
                targetIndex = targetIdx,
                selectedTargetFlag = selectedTargetFlag,
                dayTotal = dayTotal,
                season = season,
                dayOfMonth = dayOfMonth,
                timeMinutes = timeMinutes,
                dateLabel = null,
                timeLabel = null,
                money = money,
                timeStopped = timeStopped,
                locationId = masterLocation,
                locationName = null,
                portraitDisplayOn = portraitDisplayOn,
                portraitUseFace = portraitUseFace,
                presentCharacters = emptyList(),
                roomDirectory = emptyList(),
            )
        }

        val palamLevels = readPalamLevels(store)
        val spritePool = store.aux.peek<SpritePool>(SpriteBitmapSource.SLOT_SPRITE)

        // 1. 收集同室/在场角色（优先 TARGET 队列顺序，其次 CFLAG:同室 / CFLAG:现在位置 精确校验）
        val presentIndices = LinkedHashSet<Int>()
        if (targetIdx in 1 until charCount) {
            val tLoc = readCharaInt1(chars, COL_INT1_CFLAG, targetIdx, cflagLocationIdx).toInt()
            val tSame = readCharaInt1(chars, COL_INT1_CFLAG, targetIdx, cflagSameRoomIdx) != 0L
            if (masterLocation <= 0 || tLoc == masterLocation || tSame) {
                presentIndices += targetIdx
            }
        }
        presentIndices += masterIdx

        // 扫 TARGET:1..N（EraTW 把同室角色顺序写入 TARGET:1..）
        val maxTargetSlots = minOf(charCount, 64)
        for (slot in 1 until maxTargetSlots) {
            val cid = readGlobalInt(store, "TARGET", slot.toLong()).toInt()
            if (cid <= 0) break
            if (cid in 1 until charCount) {
                val cLoc = readCharaInt1(chars, COL_INT1_CFLAG, cid, cflagLocationIdx).toInt()
                val cSame = readCharaInt1(chars, COL_INT1_CFLAG, cid, cflagSameRoomIdx) != 0L
                if (masterLocation <= 0 || cLoc == masterLocation || cSame) {
                    presentIndices += cid
                }
            }
        }
        // 兜底扫全角色表：若同室角色未出现在 TARGET 数组（如睡眠中或刚切入房间），也精准纳入
        if (masterLocation > 0) {
            for (c in 0 until charCount) {
                if (c == masterIdx || c in presentIndices) continue
                val loc = readCharaInt1(chars, COL_INT1_CFLAG, c, cflagLocationIdx).toInt()
                if (loc == masterLocation) {
                    presentIndices += c
                }
            }
        }

        val presentRecords = presentIndices.map { cid ->
            buildCharacterRecord(
                store = store,
                chars = chars,
                cid = cid,
                isProtagonist = cid == masterIdx,
                isCurrentTarget = cid == targetIdx,
                baseStaIdx = baseStaIdx,
                baseEneIdx = baseEneIdx,
                baseVigorIdx = baseVigorIdx,
                baseManaIdx = baseManaIdx,
                baseTspIdx = baseTspIdx,
                baseMoodIdx = baseMoodIdx,
                baseReasonIdx = baseReasonIdx,
                baseAngerIdx = baseAngerIdx,
                baseAlcoholIdx = baseAlcoholIdx,
                cflagFavorIdx = cflagFavorIdx,
                cflagTrustIdx = cflagTrustIdx,
                cflagLocationIdx = cflagLocationIdx,
                cflagSleepIdx = cflagSleepIdx,
                cflagUfufuIdx = cflagUfufuIdx,
                cflagAngryIdx = cflagAngryIdx,
                cflagAltPortraitIdx = cflagAltPortraitIdx,
                ablNames = ablNames,
                expNames = expNames,
                talentNames = talentNames,
                palamNames = palamNames,
                markNames = markNames,
                equipNames = equipNames,
                palamLevels = palamLevels,
                spritePool = spritePool,
                portraitUseFace = portraitUseFace,
                clothNameResolver = clothNameResolver,
            )
        }.sortedWith(
            // 确定性顺序：自机居首，其余同室角色严格按 charIndex 升序排列；
            // 绝不按 isCurrentTarget 动态重排，彻底杜绝切人时标签跳位。
            compareByDescending<VmCharacterRecord> { it.isProtagonist }
                .thenBy { it.charIndex },
        )

        // 2. 构建当前所在主地图的房间人物分布表
        val roomDirectory = buildRoomDirectory(
            store = store,
            chars = chars,
            masterIdx = masterIdx,
            targetIdx = targetIdx,
            masterLocation = masterLocation,
            cflagLocationIdx = cflagLocationIdx,
            cflagSleepIdx = cflagSleepIdx,
            strNames = strNames,
        )

        val locationName = resolveRoomName(store, strNames, masterLocation)
        val dateLabel = formatDateLabel(dayTotal, season, dayOfMonth)
        val timeLabel = formatTimeLabel(timeMinutes)

        return VmStructuredSnapshot(
            generation = generation,
            isInGameplay = true,
            masterIndex = masterIdx,
            targetIndex = targetIdx,
            selectedTargetFlag = selectedTargetFlag,
            dayTotal = dayTotal,
            season = season,
            dayOfMonth = dayOfMonth,
            timeMinutes = timeMinutes,
            dateLabel = dateLabel,
            timeLabel = timeLabel,
            money = money,
            timeStopped = timeStopped,
            locationId = masterLocation,
            locationName = locationName,
            portraitDisplayOn = portraitDisplayOn,
            portraitUseFace = portraitUseFace,
            presentCharacters = presentRecords,
            roomDirectory = roomDirectory,
        )
    }

    private fun buildCharacterRecord(
        store: VariableStore,
        chars: CharacterTable,
        cid: Int,
        isProtagonist: Boolean,
        isCurrentTarget: Boolean,
        baseStaIdx: Int,
        baseEneIdx: Int,
        baseVigorIdx: Int,
        baseManaIdx: Int,
        baseTspIdx: Int,
        baseMoodIdx: Int,
        baseReasonIdx: Int,
        baseAngerIdx: Int,
        baseAlcoholIdx: Int,
        cflagFavorIdx: Int,
        cflagTrustIdx: Int,
        cflagLocationIdx: Int,
        cflagSleepIdx: Int,
        cflagUfufuIdx: Int,
        cflagAngryIdx: Int,
        cflagAltPortraitIdx: Int,
        ablNames: CsvNameTable?,
        expNames: CsvNameTable?,
        talentNames: CsvNameTable?,
        palamNames: CsvNameTable?,
        markNames: CsvNameTable?,
        equipNames: CsvNameTable?,
        palamLevels: LongArray,
        spritePool: SpritePool?,
        portraitUseFace: Boolean,
        clothNameResolver: ((partIdx: Int, equipId: Int, charIndex: Int) -> String?)? = null,
    ): VmCharacterRecord {
        val charaNo = readCharaInt0(chars, COL_INT0_NO, cid).toInt()
        val rawName = readCharaName(store, chars, cid, COL_STR0_NAME)
        val rawCall = readCharaName(store, chars, cid, COL_STR0_CALLNAME)
        val displayName = rawName.ifBlank { rawCall.ifBlank { if (isProtagonist) "你" else "角色#$cid" } }
        val callName = rawCall.ifBlank { displayName }

        val loc = readCharaInt1(chars, COL_INT1_CFLAG, cid, cflagLocationIdx).toInt()
        val isSleeping = readCharaInt1(chars, COL_INT1_CFLAG, cid, cflagSleepIdx) != 0L
        val isUfufu = readCharaInt1(chars, COL_INT1_CFLAG, cid, cflagUfufuIdx) != 0L
        val isAngry = readCharaInt1(chars, COL_INT1_CFLAG, cid, cflagAngryIdx) != 0L

        val favorRaw = if (isProtagonist) null else readCharaInt1(chars, COL_INT1_CFLAG, cid, cflagFavorIdx).toInt()
        val trustRaw = if (isProtagonist) null else readCharaInt1(chars, COL_INT1_CFLAG, cid, cflagTrustIdx).toInt()

        val gauges = LinkedHashMap<String, BarValue>()
        addGaugeIfPresent(gauges, "体力", chars, cid, baseStaIdx, alwaysInclude = true)
        addGaugeIfPresent(gauges, "气力", chars, cid, baseEneIdx, alwaysInclude = true)
        addGaugeIfPresent(gauges, "酒气", chars, cid, baseAlcoholIdx, alwaysInclude = true)
        addGaugeIfPresent(gauges, "精力", chars, cid, baseVigorIdx, alwaysInclude = isProtagonist)
        addGaugeIfPresent(gauges, "TSP", chars, cid, baseTspIdx, alwaysInclude = false)
        addGaugeIfPresent(gauges, "法力", chars, cid, baseManaIdx, alwaysInclude = false)

        val moodVal = readCharaInt1(chars, COL_INT1_BASE, cid, baseMoodIdx).toInt()
        val moodMax = readCharaInt1(chars, COL_INT1_MAXBASE, cid, baseMoodIdx).toInt().coerceAtLeast(1000)
        val reasonVal = readCharaInt1(chars, COL_INT1_BASE, cid, baseReasonIdx).toInt()
        val reasonMax = readCharaInt1(chars, COL_INT1_MAXBASE, cid, baseReasonIdx).toInt().coerceAtLeast(1000)
        val angerVal = readCharaInt1(chars, COL_INT1_BASE, cid, baseAngerIdx).toInt()

        val moodText = if (!isProtagonist) formatMoodHearts(moodVal, moodMax) else null
        val reasonText = if (!isProtagonist) formatReasonStars(reasonVal, reasonMax) else null
        val angerText = if (!isProtagonist && (isAngry || angerVal > 0)) {
            if (isAngry) "勃然大怒" else "$angerVal"
        } else {
            null
        }

        val statusTags = ArrayList<String>(4)
        if (isSleeping) statusTags += "睡眠中"
        if (isUfufu) statusTags += "亲热中"
        if (isAngry) statusTags += "愤怒"

        val abilities = ArrayList<AbilityMetric>(40)
        // PALAM（标准 19 项 + 其余非零项）
        val palamCol = chars.int1.getOrNull(COL_INT1_PALAM)
        if (palamCol != null) {
            val seenPalam = HashSet<Int>(24)
            for (idx in STANDARD_PALAM_INDICES) {
                if (idx >= palamCol.blockSize) continue
                val label = csvLabel(palamNames, idx) ?: continue
                seenPalam += idx
                val raw = palamCol.get(cid, idx)
                val lv = palamLevelOf(raw, palamLevels)
                abilities += AbilityMetric(
                    name = "${label}Lv",
                    rank = null,
                    value = lv.toString(),
                    category = AbilityCategory.PALAM,
                )
            }
            val palamLimit = minOf(palamCol.blockSize, palamNames?.size ?: 0, 120)
            for (idx in 0 until palamLimit) {
                if (idx in seenPalam) continue
                val raw = palamCol.get(cid, idx)
                if (raw <= 0L) continue
                val label = csvLabel(palamNames, idx) ?: continue
                val lv = palamLevelOf(raw, palamLevels)
                abilities += AbilityMetric(
                    name = "${label}Lv",
                    rank = null,
                    value = lv.toString(),
                    category = AbilityCategory.PALAM,
                )
            }
        }

        // ABL（所有非零能力/感觉/技能）
        val ablCol = chars.int1.getOrNull(COL_INT1_ABL)
        if (ablCol != null) {
            val limit = minOf(ablCol.blockSize, ablNames?.size ?: 0, 100)
            for (idx in 0 until limit) {
                val v = ablCol.get(cid, idx)
                if (v == 0L) continue
                val label = csvLabel(ablNames, idx) ?: continue
                val category = when {
                    idx in SENSATION_ABL_INDICES -> AbilityCategory.SENSATION
                    idx >= 40 -> AbilityCategory.SKILL
                    else -> AbilityCategory.ABILITY
                }
                abilities += AbilityMetric(
                    name = label,
                    rank = ablRankOf(v),
                    value = v.toString(),
                    category = category,
                )
            }
        }

        // MARK（非零刻印）
        val markCol = chars.int1.getOrNull(COL_INT1_MARK)
        if (markCol != null) {
            val limit = minOf(markCol.blockSize, markNames?.size ?: 0, 32)
            for (idx in 0 until limit) {
                val v = markCol.get(cid, idx)
                if (v == 0L) continue
                val label = csvLabel(markNames, idx) ?: continue
                abilities += AbilityMetric(
                    name = label,
                    rank = null,
                    value = "Lv$v",
                    category = AbilityCategory.MARK,
                )
            }
        }

        // EXP（前 24 个非零经验，避免列表过长）
        val expCol = chars.int1.getOrNull(COL_INT1_EXP)
        if (expCol != null) {
            val limit = minOf(expCol.blockSize, expNames?.size ?: 0, 150)
            var expCount = 0
            for (idx in 0 until limit) {
                if (expCount >= 24) break
                val v = expCol.get(cid, idx)
                if (v <= 0L) continue
                val label = csvLabel(expNames, idx) ?: continue
                abilities += AbilityMetric(
                    name = label,
                    rank = null,
                    value = v.toString(),
                    category = AbilityCategory.EXP,
                )
                expCount++
            }
        }

        // TALENT（素质清单）
        val traitGroups = ArrayList<TraitGroup>(1)
        val talentCol = chars.int1.getOrNull(COL_INT1_TALENT)
        if (talentCol != null) {
            val limit = minOf(talentCol.blockSize, talentNames?.size ?: 0, 350)
            val activeTraits = ArrayList<String>(16)
            for (idx in 0 until limit) {
                val v = talentCol.get(cid, idx)
                if (v == 0L) continue
                val label = csvLabel(talentNames, idx) ?: continue
                activeTraits += if (v == 1L) label else "$label($v)"
            }
            if (activeTraits.isNotEmpty()) {
                traitGroups += TraitGroup(title = "素质", traits = activeTraits)
            }
        }

        // 直接从 SpritePool 解析 GPU 多图层纸娃娃（底图表情 + 腮红/愤怒/睡眠/爱心特效层）
        val altSlot = readCharaInt1(chars, COL_INT1_CFLAG, cid, cflagAltPortraitIdx).toInt()
        val maxAltSlot = if (spritePool != null && !isProtagonist && charaNo > 0) {
            detectMaxAltPortraitSlot(spritePool, charaNo)
        } else {
            0
        }
        val paperDollLayers = if (spritePool != null && !isProtagonist && charaNo > 0) {
            resolveGpuPaperDollLayers(
                spritePool = spritePool,
                charaNo = charaNo,
                altSlot = altSlot,
                preferFace = portraitUseFace,
                isAngry = isAngry || angerVal > 0,
                isSleeping = isSleeping,
                isUfufu = isUfufu,
                moodVal = moodVal,
            )
        } else {
            emptyList()
        }
        val baseLayer = paperDollLayers.firstOrNull()

        // 逐角色从 VM EQUIP(槽位12) 提取独立服装表（0ms 切人时服装即时同步）
        val clothingSlots = ArrayList<ClothingSlot>(8)
        for (part in 1..22) {
            val equipId = readCharaInt1(chars, COL_INT1_EQUIP, cid, part).toInt()
            if (equipId <= 0) continue
            val partLabel = EQUIP_SLOT_LABELS[part] ?: csvLabel(equipNames, part) ?: "部位$part"
            val itemName = clothNameResolver?.invoke(part, equipId, cid)?.takeIf { it.isNotBlank() }
                ?: "#$equipId"
            clothingSlots += ClothingSlot(part = partLabel, item = itemName)
        }

        return VmCharacterRecord(
            charIndex = cid,
            charaNo = charaNo,
            name = displayName,
            callName = callName,
            isProtagonist = isProtagonist,
            isCurrentTarget = isCurrentTarget,
            locationId = loc,
            isSleeping = isSleeping,
            isUfufu = isUfufu,
            isAngry = isAngry,
            favor = favorRaw,
            favorRank = favorRaw?.let { favorRankOf(it) },
            trust = trustRaw,
            trustRank = trustRaw?.let { trustRankOf(it) },
            gauges = gauges,
            moodText = moodText,
            moodValue = moodVal,
            reasonText = reasonText,
            angerText = angerText,
            abilities = abilities,
            traitGroups = traitGroups,
            statusTags = statusTags,
            altPortraitSlot = altSlot,
            maxAltPortraitSlot = maxAltSlot,
            fallbackSpriteResource = baseLayer?.resource,
            fallbackSpriteWidth = baseLayer?.width ?: 0,
            fallbackSpriteHeight = baseLayer?.height ?: 0,
            fallbackSpriteIsFace = portraitUseFace,
            fallbackSpriteLayers = paperDollLayers,
            clothing = clothingSlots,
        )
    }

    private fun buildRoomDirectory(
        store: VariableStore,
        chars: CharacterTable,
        masterIdx: Int,
        targetIdx: Int,
        masterLocation: Int,
        cflagLocationIdx: Int,
        cflagSleepIdx: Int,
        strNames: CsvNameTable?,
    ): List<VmRoomOccupancy> {
        if (masterLocation <= 0) return emptyList()
        val mainMapId = masterLocation / 100
        val byRoom = LinkedHashMap<Int, MutableList<VmRoomOccupant>>()
        val charCount = chars.count
        for (c in 0 until charCount) {
            if (c == masterIdx) continue
            val loc = readCharaInt1(chars, COL_INT1_CFLAG, c, cflagLocationIdx).toInt()
            if (loc <= 0 || loc / 100 != mainMapId) continue
            val charaNo = readCharaInt0(chars, COL_INT0_NO, c).toInt()
            val call = readCharaName(store, chars, c, COL_STR0_CALLNAME)
                .ifBlank { readCharaName(store, chars, c, COL_STR0_NAME) }
            if (call.isBlank()) continue
            val sleeping = readCharaInt1(chars, COL_INT1_CFLAG, c, cflagSleepIdx) != 0L
            byRoom.getOrPut(loc) { ArrayList() } += VmRoomOccupant(
                charIndex = c,
                charaNo = charaNo,
                callName = call,
                isSleeping = sleeping,
                isCurrentTarget = c == targetIdx,
            )
        }
        if (byRoom.isEmpty()) return emptyList()
        return byRoom.entries
            .sortedWith(compareByDescending<Map.Entry<Int, MutableList<VmRoomOccupant>>> { it.key == masterLocation }.thenBy { it.key })
            .map { (locId, occupants) ->
                VmRoomOccupancy(
                    locationId = locId,
                    roomName = resolveRoomName(store, strNames, locId) ?: "房间 $locId",
                    isCurrentRoom = locId == masterLocation,
                    occupants = occupants,
                )
            }
    }

    /**
     * 按 EraTW 标准命名规则直接向 [SpritePool] 查证角色当前应显示的立绘 / 颜绘 Sprite。
     * 优先遵循 `CFLAG:564`（使用中的替换画像）与 `FLAG:1047`（立绘/颜绘），未命中则按序降级。
     */
    internal fun resolveFallbackSprite(
        spritePool: SpritePool,
        charaNo: Int,
        altSlot: Int,
        preferFace: Boolean,
    ): SpritePool.Sprite? {
        val prefixes = ArrayList<String>(12)
        val primaryKind = if (preferFace) "顔絵" else "立絵"
        val secondaryKind = if (preferFace) "立絵" else "顔絵"
        val primaryAlt = if (preferFace) "別顔" else "別立ち"
        val secondaryAlt = if (preferFace) "別立ち" else "別顔"

        fun addForKind(base: String, alt: String) {
            if (altSlot == 1) {
                prefixes += "${alt}_服_通常_$charaNo"
            } else if (altSlot >= 2) {
                prefixes += "${alt}${altSlot}_服_通常_$charaNo"
            }
            prefixes += "${base}_服_通常_$charaNo"
            if (altSlot != 1) prefixes += "${alt}_服_通常_$charaNo"
            for (k in 2..4) {
                if (k != altSlot) prefixes += "${alt}${k}_服_通常_$charaNo"
            }
        }

        addForKind(primaryKind, primaryAlt)
        addForKind(secondaryKind, secondaryAlt)

        for (candidate in prefixes) {
            val sprite = spritePool.find(candidate)
            if (sprite != null && sprite.isCreated && sprite.width > 0 && sprite.height > 0) {
                return sprite
            }
        }
        return null
    }

    /** 探测角色在 SpritePool 中拥有的最大替换差分编号（0=仅默认，1..4=存在別立ち/別顔差分）。 */
    internal fun detectMaxAltPortraitSlot(spritePool: SpritePool, charaNo: Int): Int {
        var maxSlot = 0
        for (slot in 1..4) {
            val suffix = if (slot == 1) "" else slot.toString()
            val hasStanding = spritePool.find("別立ち${suffix}_服_通常_$charaNo")?.isCreated == true
            val hasFace = spritePool.find("別顔${suffix}_服_通常_$charaNo")?.isCreated == true
            if (hasStanding || hasFace) maxSlot = slot
        }
        return maxSlot
    }

    /**
     * 路线 A 阶段 3 GPU 多图层纸娃娃解析器：
     * 直接依据 VM 内存中的情绪、愤怒、睡眠、亲热、替换槽位与立绘/颜绘设置，
     * 拼出 `[表情底图, ...特效叠层]` 供 Compose GPU Canvas 硬件叠绘（零软件 GCREATE 拷贝）。
     */
    internal fun resolveGpuPaperDollLayers(
        spritePool: SpritePool,
        charaNo: Int,
        altSlot: Int,
        preferFace: Boolean,
        isAngry: Boolean = false,
        isSleeping: Boolean = false,
        isUfufu: Boolean = false,
        moodVal: Int = 0,
    ): List<VmSpriteLayerSpec> {
        val exprCandidates = buildList {
            if (isAngry) add("憤怒")
            if (isUfufu || moodVal >= 800) add("発情")
            if (moodVal >= 200) add("笑顔")
            add("通常")
        }
        val kindPrefixes = buildList {
            val primaryBase = if (preferFace) "顔絵" else "立絵"
            val primaryAlt = if (preferFace) "別顔" else "別立ち"
            val secondaryBase = if (preferFace) "立絵" else "顔絵"
            val secondaryAlt = if (preferFace) "別立ち" else "別顔"
            if (altSlot == 1) add(primaryAlt) else if (altSlot >= 2) add("$primaryAlt$altSlot")
            add(primaryBase)
            if (altSlot != 1) add(primaryAlt)
            for (k in 2..4) if (k != altSlot) add("$primaryAlt$k")
            if (altSlot == 1) add(secondaryAlt) else if (altSlot >= 2) add("$secondaryAlt$altSlot")
            add(secondaryBase)
            if (altSlot != 1) add(secondaryAlt)
            for (k in 2..4) if (k != altSlot) add("$secondaryAlt$k")
        }

        var chosenPrefix: String? = null
        var baseSprite: SpritePool.Sprite? = null
        outer@ for (prefix in kindPrefixes) {
            for (expr in exprCandidates) {
                val sp = spritePool.find("${prefix}_服_${expr}_$charaNo")
                if (sp != null && sp.isCreated && sp.width > 0 && sp.height > 0) {
                    chosenPrefix = prefix
                    baseSprite = sp
                    break@outer
                }
            }
        }
        val base = baseSprite ?: resolveFallbackSprite(spritePool, charaNo, altSlot, preferFace) ?: return emptyList()
        val layers = ArrayList<VmSpriteLayerSpec>(4)
        layers += VmSpriteLayerSpec(
            resource = base.name,
            width = base.width,
            height = base.height,
        )

        // 叠层特效（腮红 / 爱心 / 愤怒 / 睡眠，仅在 SpritePool 存在对应独立图层时叠加）
        val effectPrefix = chosenPrefix ?: base.name.substringBefore('_')
        val effectTags = buildList {
            if (moodVal >= 400 || isUfufu) add("照れ")
            if (moodVal >= 800) add("ハート")
            if (isAngry) add("憤怒")
            if (isSleeping) add("睡眠")
        }
        for (tag in effectTags) {
            val eff = spritePool.find("${effectPrefix}_${tag}_$charaNo")
            if (eff != null && eff.isCreated && eff.width > 0 && eff.height > 0) {
                layers += VmSpriteLayerSpec(
                    resource = eff.name,
                    width = eff.width,
                    height = eff.height,
                )
            }
        }
        return layers
    }

    private fun addGaugeIfPresent(
        out: MutableMap<String, BarValue>,
        label: String,
        chars: CharacterTable,
        cid: Int,
        baseIdx: Int,
        alwaysInclude: Boolean,
    ) {
        val cur = readCharaInt1(chars, COL_INT1_BASE, cid, baseIdx).toInt()
        val max = readCharaInt1(chars, COL_INT1_MAXBASE, cid, baseIdx).toInt()
        if (alwaysInclude || max > 0 || cur > 0) {
            out[label] = BarValue(cur, if (max > 0) max else null)
        }
    }

    private fun resolveRoomName(store: VariableStore, strNames: CsvNameTable?, locationId: Int): String? {
        if (locationId <= 0) return null
        val candidates = intArrayOf(8000 + locationId, locationId)
        for (idx in candidates) {
            val runtimeStr = readGlobalStr(store, "STR", idx.toLong())
            if (runtimeStr.isNotBlank()) return runtimeStr.trim()
            val csvStr = csvLabel(strNames, idx)
            if (!csvStr.isNullOrBlank()) return csvStr
        }
        return null
    }

    private fun readPalamLevels(store: VariableStore): LongArray {
        val out = LongArray(DEFAULT_PALAM_LEVELS.size) { DEFAULT_PALAM_LEVELS[it] }
        for (i in out.indices) {
            val v = readGlobalInt(store, "PALAMLV", i.toLong())
            if (i == 0 || v > out[i - 1]) out[i] = v
        }
        return out
    }

    internal fun palamLevelOf(rawValue: Long, thresholds: LongArray): Int {
        if (rawValue <= 0L) return 0
        var lv = 0
        for (i in 1 until thresholds.size) {
            if (rawValue >= thresholds[i]) lv = i else break
        }
        return lv
    }

    internal fun favorRankOf(v: Int): String = when {
        v >= 10000 -> "S"
        v >= 5000 -> "A"
        v >= 3000 -> "B"
        v >= 1500 -> "C"
        v >= 500 -> "D"
        v >= 100 -> "E"
        v >= 10 -> "F"
        else -> "G"
    }

    internal fun trustRankOf(v: Int): String = when {
        v >= 5000 -> "S"
        v >= 2000 -> "A"
        v >= 1000 -> "B"
        v >= 500 -> "C"
        v >= 150 -> "D"
        v >= 50 -> "E"
        v >= 10 -> "F"
        else -> "G"
    }

    internal fun ablRankOf(v: Long): String = when {
        v >= 10L -> "S"
        v >= 7L -> "A"
        v >= 5L -> "B"
        v >= 3L -> "C"
        v >= 2L -> "D"
        v >= 1L -> "E"
        else -> "G"
    }

    internal fun formatMoodHearts(mood: Int, maxMood: Int): String? {
        if (mood <= 0) return null
        val step = (maxMood / 5).coerceAtLeast(200)
        val count = ((mood + step - 1) / step).coerceIn(1, 5)
        return "♥".repeat(count)
    }

    internal fun formatReasonStars(reason: Int, maxReason: Int): String {
        if (reason <= 0) return "☆☆☆☆☆"
        val step = (maxReason / 5).coerceAtLeast(200)
        val full = ((reason + step - 1) / step).coerceIn(0, 5)
        return "★".repeat(full) + "☆".repeat(5 - full)
    }

    internal fun formatDateLabel(dayTotal: Long, season: Int, dayOfMonth: Int): String? {
        if (season in 1..4 && dayOfMonth > 0) {
            val wd = if (dayTotal > 0L) "(${WEEKDAY_NAMES[(dayTotal % 7L).toInt()]})" else ""
            return "${SEASON_NAMES[season]} ${dayOfMonth}日$wd"
        }
        if (dayTotal > 0L) return "第${dayTotal}日"
        return null
    }

    internal fun formatTimeLabel(timeMinutes: Int): String? {
        if (timeMinutes < 0) return null
        val norm = timeMinutes % 1440
        val h = norm / 60
        val m = norm % 60
        return "${h}时${m.toString().padStart(2, '0')}分"
    }

    private fun resolveKey(table: CsvNameTable?, fallback: Int, vararg keywords: String): Int {
        if (table != null) {
            for (kw in keywords) {
                table.keywordIndex(kw)?.let { return it }
            }
        }
        return fallback
    }

    private fun csvLabel(table: CsvNameTable?, index: Int): String? {
        if (table == null || index < 0 || index >= table.size) return null
        val s = table[index].trim()
        return s.ifEmpty { null }
    }

    private fun readCharaInt0(chars: CharacterTable, colIdx: Int, charIdx: Int): Long {
        val col = chars.int0.getOrNull(colIdx) ?: return 0L
        if (charIdx < 0 || charIdx >= chars.count) return 0L
        return col.get(charIdx, 0)
    }

    private fun readCharaInt1(chars: CharacterTable, colIdx: Int, charIdx: Int, elem: Int): Long {
        val col = chars.int1.getOrNull(colIdx) ?: return 0L
        if (charIdx < 0 || charIdx >= chars.count || elem < 0 || elem >= col.blockSize) return 0L
        return col.get(charIdx, elem)
    }

    private fun readCharaName(store: VariableStore, chars: CharacterTable, charIdx: Int, colIdx: Int): String {
        val col = chars.str0.getOrNull(colIdx) ?: return ""
        if (charIdx < 0 || charIdx >= chars.count) return ""
        val strId = col.get(charIdx, 0)
        return store.pool.lookupOrNull(strId)?.trim().orEmpty()
    }

    private fun readGlobalInt(store: VariableStore, name: String, index: Long): Long =
        runCatching { store.readInt(name, longArrayOf(index)) }.getOrDefault(0L)

    private fun readGlobalStr(store: VariableStore, name: String, index: Long): String =
        runCatching { store.readStr(name, longArrayOf(index)) }.getOrDefault("")
}

/**
 * 将 VM 内存权威快照（[VmStructuredSnapshot]）与屏幕文本解析快照（[CharacterStatusSnapshot]）合流：
 * - 标题页/非局内态（`vm == null || !vm.isInGameplay`）原样返回屏幕解析结果；
 * - 局内常规探索态：以 VM 内存为唯一权威源（角色名单、精确 `charIndex`/`charaNo`/`NAME`/`CALLNAME`、
 *   数值条、好感信赖、能力/参数/素质、房间分布、立绘 Sprite ID），同时无缝保留仅存于屏文的瞬态提示
 *   （气温、清洁度、运势、可吃饭/可吃点心胶囊、外观服装文本、专职能力页离室角色资料）。
 */
object VmStatusMerger {

    fun mergeWithScreenStatus(
        vm: VmStructuredSnapshot?,
        parsed: CharacterStatusSnapshot,
        inDedicatedStatusScreen: Boolean = false,
    ): CharacterStatusSnapshot {
        if (vm == null || !vm.isInGameplay || vm.presentCharacters.isEmpty()) return parsed

        // 若玩家在专职能力详情页（PRINT_STATE）查看某个不在当前房间的角色，保留该角色屏面解析数据
        val inspectingOffRoomCharacter = inDedicatedStatusScreen &&
            parsed.characters.size == 1 &&
            vm.presentCharacters.none { rec ->
                CharacterStatusParser.isSameCharacterName(rec.name, parsed.characters[0].name) ||
                    CharacterStatusParser.isSameCharacterName(rec.callName, parsed.characters[0].name)
            }
        if (inspectingOffRoomCharacter) {
            return parsed.copy(
                roomDirectory = vm.roomDirectory,
                portraitDisplayOn = vm.portraitDisplayOn,
            )
        }

        val mergedCharacters = vm.presentCharacters.map { rec ->
            val matchedParsed = parsed.characters.firstOrNull { ch ->
                (rec.isProtagonist && ch.isProtagonist) ||
                    (!rec.isProtagonist && !ch.isProtagonist && (
                        CharacterStatusParser.isSameCharacterName(ch.name, rec.name) ||
                            CharacterStatusParser.isSameCharacterName(ch.name, rec.callName)
                        ))
            }
            val mergedTags = buildList {
                addAll(rec.statusTags)
                if (vm.timeStopped && rec.isProtagonist) add("时间停止中")
                matchedParsed?.statusTags?.forEach { t ->
                    if (t !in this) add(t)
                }
            }
            InspectedCharacter(
                name = rec.name,
                isProtagonist = rec.isProtagonist,
                isCurrentTarget = rec.isCurrentTarget,
                gauges = rec.gauges,
                favor = rec.favor,
                favorRank = rec.favorRank,
                trust = rec.trust,
                trustRank = rec.trustRank,
                frustration = matchedParsed?.frustration,
                moodText = rec.moodText ?: matchedParsed?.moodText,
                reasonText = rec.reasonText ?: matchedParsed?.reasonText,
                angerText = rec.angerText ?: matchedParsed?.angerText,
                workPlace = matchedParsed?.workPlace,
                battleRank = matchedParsed?.battleRank,
                battlePower = matchedParsed?.battlePower,
                statusTags = mergedTags,
                callName = rec.callName,
                charIndex = rec.charIndex,
                charaNo = rec.charaNo,
                altPortraitSlot = rec.altPortraitSlot,
                maxAltPortraitSlot = rec.maxAltPortraitSlot,
                fallbackSpriteResource = rec.fallbackSpriteResource,
                fallbackSpriteWidth = rec.fallbackSpriteWidth,
                fallbackSpriteHeight = rec.fallbackSpriteHeight,
                fallbackSpriteIsFace = rec.fallbackSpriteIsFace,
                fallbackSpriteLayers = rec.fallbackSpriteLayers,
                abilities = rec.abilities,
                traitGroups = rec.traitGroups,
                clothing = rec.clothing.ifEmpty { if (rec.isCurrentTarget) parsed.clothing else emptyList() },
            )
        }

        val activeVm = vm.activeTarget
        val topAbilities = when {
            inDedicatedStatusScreen && parsed.abilities.size >= 4 -> parsed.abilities
            activeVm != null && activeVm.abilities.isNotEmpty() -> activeVm.abilities
            else -> parsed.abilities
        }
        val topTraits = when {
            inDedicatedStatusScreen && parsed.traitGroups.isNotEmpty() -> parsed.traitGroups
            activeVm != null && activeVm.traitGroups.isNotEmpty() -> activeVm.traitGroups
            else -> parsed.traitGroups
        }
        val cleanBuffChips = parsed.buffChips.filterNot { chip ->
            mergedCharacters.any { ch ->
                CharacterStatusParser.isSameCharacterName(chip, ch.name) ||
                    (!ch.callName.isNullOrBlank() && CharacterStatusParser.isSameCharacterName(chip, ch.callName))
            }
        }

        return CharacterStatusSnapshot(
            dateText = parsed.dateText ?: vm.dateLabel,
            timeText = vm.timeLabel ?: parsed.timeText,
            weatherText = parsed.weatherText,
            locationText = vm.locationName ?: parsed.locationText,
            cleanlinessText = parsed.cleanlinessText,
            money = if (vm.money != 0L) vm.money else parsed.money,
            chips = parsed.chips,
            fortune = parsed.fortune,
            characters = mergedCharacters,
            globalGauges = vm.presentCharacters.firstOrNull { it.isProtagonist }?.gauges ?: parsed.globalGauges,
            buffChips = cleanBuffChips,
            abilities = topAbilities,
            traitGroups = topTraits,
            clothing = activeVm?.clothing?.ifEmpty { parsed.clothing } ?: parsed.clothing,
            profileFields = parsed.profileFields,
            isVmAuthoritative = true,
            portraitDisplayOn = vm.portraitDisplayOn,
            portraitUseFace = vm.portraitUseFace,
            roomDirectory = vm.roomDirectory,
        )
    }
}
