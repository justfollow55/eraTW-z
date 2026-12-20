package com.eratw.port.android.textzone

import com.eratw.port.core.host.ConsoleOption
import com.eratw.port.core.host.OptionOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextZoneOptionRouterTest {

    private fun opt(
        value: Any,
        label: String,
        ordinal: Int? = null,
        lineSerial: Long = 100L,
    ): ConsoleOption = ConsoleOption(
        value = value,
        label = label,
        origin = OptionOrigin.HTML,
        ordinal = ordinal,
        lineSerial = lineSerial,
    )

    private fun line(serial: Long, text: String, hasButtons: Boolean = false): ConsoleStyledLine =
        ConsoleStyledLine(
            serial = serial,
            plainText = text,
            spans = listOf(ConsoleStyledSpan(text, DEFAULT_CONSOLE_RGB, isButton = hasButtons)),
            hasButtons = hasButtons,
        )

    @Test
    fun `Status, Palam, Look, 能力显示, 变更对象, and 立绘 toggles route to statusOptions and NOT actionOptions`() {
        val rawLines = listOf(
            line(10, "夏之月 17日(六)9时15分 — ○ 气温20.0℃"),
            line(11, "[白莲] [同行中]  [一轮]", hasButtons = true),
            line(12, "[白莲] 好感度: S 29201  信赖度: A 2377  欲求不满度: 100%  孩子个数: 0  受孕: ○"),
            line(13, "白莲  [体力] 2666  气 2370  法 754  酒 0"),
            line(14, "▼--[Status]----", hasButtons = true),
            line(15, "▼--[Palam]-----", hasButtons = true),
            line(16, "▼--[Look] ----- [显示立绘][显示设定][显示自机立绘]", hasButtons = true),
            line(20, "[300]会话  [301]泡茶  [400]移动  [800]能力显示  [802]变更对象", hasButtons = true),
        )
        val snap = TextZoneClassifier.partition(rawLines)
        val chips = listOf(
            opt("1", "白莲", ordinal = null, lineSerial = 11),
            opt("2", "一轮", ordinal = null, lineSerial = 11),
            opt("status_fold", "Status", ordinal = null, lineSerial = 14),
            opt("palam_fold", "Palam", ordinal = null, lineSerial = 15),
            opt("look_fold", "Look", ordinal = null, lineSerial = 16),
            opt("img_on", "显示立绘", ordinal = null, lineSerial = 16),
            opt("img_cfg", "显示设定", ordinal = null, lineSerial = 16),
            opt("self_img", "显示自机立绘", ordinal = null, lineSerial = 16),
            opt(300L, "会话", ordinal = 300, lineSerial = 20),
            opt(301L, "泡茶", ordinal = 301, lineSerial = 20),
            opt(400L, "移动", ordinal = 400, lineSerial = 20),
            opt(800L, "能力显示", ordinal = 800, lineSerial = 20),
            opt(802L, "变更对象", ordinal = 802, lineSerial = 20),
        )

        val routed = TextZoneOptionRouter.route(chips, rawLines, snap)

        // 行动·选项卡中仅保留真正的行动指令（会话、泡茶、移动），Status 与能力显示彻底移出
        assertEquals(listOf("会话", "泡茶", "移动"), routed.actionOptions.map { it.label })

        // 目标状态窗口完整收纳 10 项状态检视 / 对象切换 / 立绘显示控制
        assertEquals(10, routed.statusOptions.size)
        val byKind = routed.statusOptions.groupBy { it.kind }
        assertEquals(
            setOf("Status", "Palam", "Look", "能力显示"),
            byKind[StatusOptionKind.INSPECT]?.map { it.displayLabel }?.toSet(),
        )
        assertEquals(
            setOf("白莲", "一轮", "变更对象"),
            byKind[StatusOptionKind.TARGET]?.map { it.displayLabel }?.toSet(),
        )
        assertEquals(
            setOf("显示立绘", "显示设定", "显示自机立绘"),
            byKind[StatusOptionKind.PORTRAIT]?.map { it.displayLabel }?.toSet(),
        )
    }

    @Test
    fun `map room buttons route to mapOptions while movement and exit actions stay in actionOptions`() {
        val mapTop = line(49L, "┌────────────────────┐")
        val mapRow1 = ConsoleStyledLine(
            serial = 50L,
            plainText = "│  [15]本殿  [16]参道  │",
            spans = listOf(ConsoleStyledSpan("│  [15]本殿  [16]参道  │", DEFAULT_CONSOLE_RGB, isButton = true)),
            hasButtons = true,
        )
        val mapRow2 = line(51L, "│     庭院      鸟居   │")
        val mapBottom = line(52L, "└────────────────────┘")
        val cmdRow = line(60L, "[400] 移动  [999] 返回", hasButtons = true)
        val rawLines = listOf(mapTop, mapRow1, mapRow2, mapBottom, cmdRow)
        val snap = TextZoneClassifier.partition(rawLines)
        assertTrue(snap.hasActiveMap)

        val chips = listOf(
            opt(15L, "15", ordinal = 15, lineSerial = 50L),
            opt(16L, "16", ordinal = 16, lineSerial = 50L),
            opt(400L, "移动", ordinal = 400, lineSerial = 60L),
            opt(999L, "返回", ordinal = 999, lineSerial = 60L),
        )
        val routed = TextZoneOptionRouter.route(chips, rawLines, snap)

        assertEquals(listOf("15", "16"), routed.mapOptions.map { it.label })
        assertEquals(listOf("移动", "返回"), routed.actionOptions.map { it.label })
    }

    @Test
    fun `USERCOM commands auto-categorize into interact, explore, and system tabs when no explicit groups exist`() {
        val rawLines = listOf(line(10L, "日常指令面板", hasButtons = true))
        val snap = TextZoneClassifier.partition(rawLines)
        val chips = listOf(
            opt(300L, "会话", ordinal = 300),
            opt(301L, "泡茶", ordinal = 301),
            opt(302L, "身体接触", ordinal = 302),
            opt(350L, "推倒", ordinal = 350),
            opt(400L, "移动", ordinal = 400),
            opt(410L, "扫除", ordinal = 410),
            opt(411L, "战斗训练", ordinal = 411),
            opt(800L, "能力显示", ordinal = 800),
            opt(809L, "CONFIG", ordinal = 809),
            opt(990L, "过滤器", ordinal = 990),
        )

        val routed = TextZoneOptionRouter.route(chips, rawLines, snap)
        // 能力显示被剥离，剩余 9 项自动归入 3 个分类页签
        assertEquals(9, routed.actionOptions.size)
        assertEquals(3, routed.actionTabs.size)
        assertEquals(listOf("互动", "行动", "系统"), routed.actionTabs.map { it.title })
    }

    @Test
    fun `dedicated PRINT_STATE status screen routes sub-page tabs to statusOptions and keeps 返回 in actionOptions`() {
        val rawLines = listOf(
            line(1L, "□ 能力 □"),
            line(2L, "C感觉: G 0   V感觉: G 0   技巧: E 2"),
        )
        val snap = TextZoneClassifier.partition(rawLines)
        val chips = listOf(
            opt(1L, "能力", ordinal = 1, lineSerial = 10L),
            opt(2L, "素质", ordinal = 2, lineSerial = 10L),
            opt(3L, "经验", ordinal = 3, lineSerial = 10L),
            opt(4L, "服装", ordinal = 4, lineSerial = 10L),
            opt(8L, "前一位", ordinal = 8, lineSerial = 11L),
            opt(9L, "后一位", ordinal = 9, lineSerial = 11L),
            opt(999L, "返回", ordinal = 999, lineSerial = 12L),
        )
        val ctx = TextZoneScreenContext(functionKey = "PRINT_STATE")
        val routed = TextZoneOptionRouter.route(chips, rawLines, snap, ctx)

        assertEquals(listOf("返回"), routed.actionOptions.map { it.label })
        assertTrue(routed.statusOptions.map { it.displayLabel }.containsAll(listOf("能力", "素质", "经验", "服装", "前一位", "后一位")))
    }

    @Test
    fun `map region tabs and preview toggle route to mapToolbarOptions and NOT statusOptions`() {
        val rawLines = listOf(
            line(10L, "[博丽神社] [命莲寺] [人间之里] [雾之湖～红魔馆]", hasButtons = true),
            line(20L, "┌────────────────────┐"),
            line(21L, "│  [15]本殿  [16]参道  │", hasButtons = true),
            line(22L, "│     庭院      鸟居   │"),
            line(23L, "└────────────────────┘"),
            line(30L, "[预览图切换(2)]  [999] 返回", hasButtons = true),
        )
        val snap = TextZoneClassifier.partition(rawLines)
        assertTrue(snap.hasActiveMap)

        val chips = listOf(
            opt(0L, "博丽神社", ordinal = null, lineSerial = 10L),
            opt(1L, "命莲寺", ordinal = null, lineSerial = 10L),
            opt(2L, "人间之里", ordinal = null, lineSerial = 10L),
            opt(3L, "雾之湖～红魔馆", ordinal = null, lineSerial = 10L),
            opt(900L, "预览图切换(2)", ordinal = null, lineSerial = 30L),
            opt(999L, "返回", ordinal = 999, lineSerial = 30L),
        )
        val routed = TextZoneOptionRouter.route(chips, rawLines, snap)

        assertEquals(
            listOf("博丽神社", "命莲寺", "人间之里", "雾之湖～红魔馆", "预览图切换(2)"),
            routed.mapToolbarOptions.map { it.label },
        )
        assertTrue(routed.statusOptions.isEmpty())
        assertEquals(listOf("返回"), routed.actionOptions.map { it.label })
    }

    @Test
    fun `stale character buttons from prior turn before activeStatusStartSerial are dropped when characters leave`() {
        val rawLines = listOf(
            // Turn 1: 明罗 & 留琴 在场
            line(10, "春之月 1日(一)元旦 10时44分 (巳时三点-中昼) —○ 气温12.0℃"),
            line(11, "境内 清洁度:高"),
            line(12, "   [明罗]       [留琴]", hasButtons = true),
            // Turn 2: 两人离开，仅剩当前回合命令
            line(30, "春之月 1日(一)元旦 11时00分 (午时一点-中昼) —○ 气温13.0℃"),
            line(31, "境内 清洁度:高"),
            line(32, "你      体 ████ ( 1440) 气 ████ ( 1420)"),
            line(33, "[400]移动  [410]扫除  [800]能力显示", hasButtons = true),
        )
        val snap = TextZoneClassifier.partition(rawLines)
        assertEquals(30L, snap.activeStatusStartSerial)

        // 视口回滚区仍残留 Turn 1 的 [明罗] [留琴] 按钮（lineSerial = 12 < 30）
        val chips = listOf(
            opt("1001", "明罗", ordinal = null, lineSerial = 12),
            opt("1002", "留琴", ordinal = null, lineSerial = 12),
            opt(400L, "移动", ordinal = 400, lineSerial = 33),
            opt(410L, "扫除", ordinal = 410, lineSerial = 33),
            opt(800L, "能力显示", ordinal = 800, lineSerial = 33),
        )

        val routed = TextZoneOptionRouter.route(chips, rawLines, snap)

        // 旧回合残留的明罗、留琴按钮彻底丢弃，绝不作为周围角色或行动项出现
        assertTrue(routed.statusOptions.none { it.kind == StatusOptionKind.TARGET })
        assertEquals(listOf("能力显示"), routed.statusOptions.map { it.displayLabel })
        assertEquals(listOf("移动", "扫除"), routed.actionOptions.map { it.label })
    }

    @Test
    fun `duplicate text and portrait target buttons for A and B deduplicate to unique targets without leaking into actionOptions`() {
        val rawLines = listOf(
            line(10, "春之月 1日(一)元旦 9时18分 —○ 气温3.0℃"),
            line(11, "鸟居 清洁度:最高"),
            line(12, "蕾蒂·霍瓦特洛克(好感度: G 0, 信赖度: G 0)"),
            line(13, "   [蕾蒂]       [明罗]", hasButtons = true),
            ConsoleStyledLine(
                serial = 14,
                plainText = "   ",
                spans = listOf(ConsoleStyledSpan(" ", DEFAULT_CONSOLE_RGB, isButton = true)),
                hasButtons = true,
                hasInlineImage = true,
            ),
            line(15, "[300]会话  [400]移动", hasButtons = true),
        )
        val snap = TextZoneClassifier.partition(rawLines)
        val chips = listOf(
            opt("1074", "蕾蒂", ordinal = null, lineSerial = 13),
            opt("1010", "明罗", ordinal = null, lineSerial = 13),
            // 下一行立绘按钮重复带有「蕾蒂」「明罗」
            opt("1074", "蕾蒂", ordinal = null, lineSerial = 14),
            opt("1010", "明罗", ordinal = null, lineSerial = 14),
            opt(300L, "会话", ordinal = 300, lineSerial = 15),
            opt(400L, "移动", ordinal = 400, lineSerial = 15),
        )
        val routed = TextZoneOptionRouter.route(chips, rawLines, snap)

        // A、B 严格去重为 2 个目标，绝不变成 4 个，也不泄漏进「行动 · 选项」
        assertEquals(listOf("蕾蒂", "明罗"), routed.statusOptions.filter { it.kind == StatusOptionKind.TARGET }.map { it.displayLabel })
        assertEquals(listOf("会话", "移动"), routed.actionOptions.map { it.label })
    }
}
