package com.eratw.port.android.textzone

import androidx.compose.ui.graphics.Color
import com.eratw.port.android.GameHost
import com.eratw.port.android.portrait.BarValue
import com.eratw.port.core.host.LineBufferConsoleSink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextZoneClassifierTest {

    private fun plainLine(
        serial: Long,
        text: String,
        hasButtons: Boolean = false,
        isError: Boolean = false,
    ): ConsoleStyledLine = ConsoleStyledLine(
        serial = serial,
        plainText = text,
        spans = if (text.isEmpty()) {
            emptyList()
        } else {
            listOf(ConsoleStyledSpan(text, DEFAULT_CONSOLE_RGB, isButton = hasButtons, isError = isError))
        },
        hasButtons = hasButtons,
        isErrorLine = isError,
    )

    @Test
    fun `dialogue lines stay in STORY even when containing status or system keywords`() {
        val lines = listOf(
            plainLine(1, "「今天体力有点跟不上了，好感度什么的才不管呢」"),
            plainLine(2, "灵梦「获得了新的茶叶，要来一杯吗？」"),
            plainLine(3, "魔理沙:「温馨提示一下，前面有结界哦」"),
            plainLine(4, "博丽神社的庭院里，微风吹落了几片樱花。"),
        )
        val snap = TextZoneClassifier.partition(lines)
        assertEquals(4, snap.storyLines.size)
        assertTrue(snap.statusLines.isEmpty())
        assertTrue(snap.deltaLines.isEmpty())
        assertTrue(snap.systemLines.isEmpty())
        assertTrue(snap.storyLines[0].isDialogue)
        assertTrue(snap.storyLines[1].isDialogue)
        assertTrue(snap.storyLines[2].isDialogue)
        assertFalse(snap.storyLines[3].isDialogue)
    }

    @Test
    fun `EraTW A1 and A3 screen lines partition accurately across zones without polluting STORY`() {
        val lines = listOf(
            plainLine(1, "--------------------------------------------------"),
            plainLine(2, "第47日(五)  所持金: ¥5,177,463,124 （筹码：664CM）"),
            plainLine(3, "体力 ▁▁▁▁ ( 3249/ 3845)  气力 ▁▁▁▁ ( 4245/ 4545)  法力 ▁▁▁ ( 3052/ 3052)"),
            plainLine(4, "[自宅位置]：命莲寺 - 别馆   [起床时间]：9时00分  [日历]"),
            plainLine(5, "好感度: Ex 113791  信赖度: S 3330  欲求不满度: 87%  孩子个数: 0  怀孕: ×"),
            plainLine(6, "工作情报  工作地点: ——  战斗能力: D 1"),
            plainLine(7, "温馨提示:侍丧神的情欲极限上升。"),
            plainLine(8, "执行中:「带着零感的水」"),
            plainLine(9, "<上回指令:任凭摆布>"),
            plainLine(10, "【主菜单】"),
            plainLine(11, "[100] 对话    [101] 泡茶    [102] 移动", hasButtons = true),
            plainLine(12, "「早安，今天天气真不错呢。」"),
            plainLine(13, "好感度 +5"),
        )
        val snap = TextZoneClassifier.partition(lines)

        assertNull(TextZoneClassifier.classifyLine(lines[0]))
        assertEquals(5, snap.statusLines.size)
        assertEquals("第47日(五)", snap.hud.dateText)
        assertEquals(5_177_463_124L, snap.hud.money)
        assertEquals("命莲寺 - 别馆", snap.hud.place)

        // 属性增加进独立的 deltaLines，既不污染剧情，也不混入系统通知流
        assertEquals(1, snap.deltaLines.size)
        assertEquals("好感度 +5", snap.deltaLines[0].plainText)
        assertEquals(5, snap.systemLines.size)

        // 剧情区只留纯净对白
        assertEquals(1, snap.storyLines.size)
        assertEquals("「早安，今天天气真不错呢。」", snap.storyLines[0].plainText)
        assertTrue(snap.storyLines[0].isDialogue)
    }

    @Test
    fun `attribute gains, multi-column PALAM deltas, stamina costs, and startup diagnostics never leak into STORY`() {
        val lines = listOf(
            plainLine(1, "字典加载完毕，用时 12ms"),
            plainLine(2, "窗口宽度小于推荐行宽，可能会导致换行错位"),
            plainLine(3, "要解决此问题，请在设置中调整字体大小"),
            plainLine(4, "你与灵梦在缘侧一边喝茶一边闲聊。"),
            plainLine(5, "灵梦「这茶泡得还挺香的嘛。」"),
            plainLine(6, "欢乐 +180   好意 +320   恭顺 +45"),
            plainLine(7, "(体力-50 气力-80)"),
            plainLine(8, "会话经验 +1(灵梦)"),
            plainLine(9, "好感度上升了 12"),
            plainLine(10, "信赖度上升了 3"),
            plainLine(11, "时间经过了 30分钟"),
            plainLine(12, "恭顺的珠 +120"),
        )
        val snap = TextZoneClassifier.partition(lines)

        // 左栏剧情仅保留第 4、5 两行真正的场景叙述与角色对白
        assertEquals(2, snap.storyLines.size)
        assertEquals("你与灵梦在缘侧一边喝茶一边闲聊。", snap.storyLines[0].plainText)
        assertEquals("灵梦", snap.storyLines[1].speaker)

        // 7 条属性增加/消耗/时间经过全部收进 DELTA
        assertEquals(7, snap.deltaLines.size)
        // 3 条引擎启动诊断全部收进 SYSTEM
        assertEquals(3, snap.systemLines.size)
    }

    @Test
    fun `CharacterStatusParser extracts no-space bars, short gauges, ability grids, traits, and clothing`() {
        val lines = listOf(
            plainLine(1, "夏之月 17日(六)9时15分 (已时一点-小昼) — Ｃ敏感 —○ 气温20.0℃ <可吃饭>"),
            plainLine(2, "博丽神社本殿  清洁度:高"),
            plainLine(3, "[灵梦] [同行中]  [魔理沙]"),
            plainLine(4, "[灵梦] 好感度: S 29201  信赖度: A 2377  欲求不满度: 35%  孩子个数: 0  受孕: ×"),
            plainLine(5, "昂  [体力] 3845  气 4495  法 3052  酒 0  精 2420"),
            plainLine(6, "灵梦  [体力] 2666  气 2370  法 754  酒 0"),
            plainLine(7, "情绪: ❤❤❤  理性: ★★★★"),
            plainLine(8, "体力( 2000/ 2000)  气力( 1800/ 2000)"),
            plainLine(9, "□ 能力 □"),
            plainLine(10, "C感觉: G 0   V感觉: G 0   A感觉: G 0   B感觉: F 1   M感觉: E 2"),
            plainLine(11, "亲密: C 5   技巧: D 3   教养: B 6   话术技能: E 2   料理技能: D 3"),
            plainLine(12, "□ 素质 □"),
            plainLine(13, "[巫女] [乐园的巫女] [无接吻经验] [习得快]"),
            plainLine(14, "【上半身】博丽巫女服 / 【下半身】绯袴"),
        )
        val snap = TextZoneClassifier.partition(lines)

        // 所有能力表、素质、服装全部进入 STATUS，零泄漏进 STORY
        assertTrue(snap.storyLines.isEmpty())
        val cs = snap.characterStatus
        assertEquals("博丽神社本殿", cs.locationText)
        assertEquals("清洁度:高", cs.cleanlinessText)
        assertEquals("9时15分", cs.timeText)

        // 无空格括号进度条被正常解析
        assertEquals(BarValue(2000, 2000), cs.globalGauges["体力"])
        assertEquals(BarValue(1800, 2000), cs.globalGauges["气力"])

        // 目标角色灵梦补齐了短标签 `气`/`法` 以及好感段位字母 S/A、情绪与理性
        val reimu = cs.characters.firstOrNull { it.name == "灵梦" }
        assertNotNull(reimu)
        assertEquals("S", reimu!!.favorRank)
        assertEquals(29_201, reimu.favor)
        assertEquals("A", reimu.trustRank)
        assertEquals(BarValue(2666, null), reimu.gauges["体力"])
        assertEquals(BarValue(2370, null), reimu.gauges["气力"])
        assertEquals(BarValue(754, null), reimu.gauges["法力"])
        assertEquals("❤❤❤", reimu.moodText)
        assertEquals("★★★★", reimu.reasonText)

        // 10 项能力/感觉/技能全部结构化提取
        assertEquals(10, cs.abilities.size)
        val tech = cs.abilities.first { it.name == "技巧" }
        assertEquals("D", tech.rank)
        assertEquals("3", tech.value)

        // 素质与服装完整提取
        assertTrue(cs.traitGroups.any { "乐园的巫女" in it.traits })
        assertEquals(2, cs.clothing.size)
        assertEquals("上半身", cs.clothing[0].part)
        assertEquals("博丽巫女服", cs.clothing[0].item)
    }

    @Test
    fun `ConsoleHtmlStripper preserves shape spaces, merges rect bands, and routes 2D colored maps to MAP zone`() {
        val sink = LineBufferConsoleSink(clientWidth = 136, frameGateEnabled = false)
        sink.printHtml(
            "<shape type='space' param='100'><shape type='rect' param='100' color='#228833'>" +
                "<button value='15' title='本殿'>[15]</button><shape type='rect' param='100' color='#228833'>",
            false,
        )
        sink.printLine("┌───────┬───────┐")
        sink.printLine("│ 庭院  │ 参道  │")
        sink.printLine("└───────┴───────┘")
        sink.addHtmlIsland("<shape type='rect' param='100' color='#3366AA'><button value='21'>21</button>")

        val styled = GameHost.consoleStyledTailOf(sink, limit = 20)
        assertEquals(5, styled.size)

        // 首行：<shape space 100> => 2 空格；<shape rect 100> => 2 格色块；<button value='15'> 保留 buttonValue
        val first = styled[0]
        assertTrue(first.hasShapeSpace)
        assertTrue(first.hasShapeRect)
        assertEquals("  ", first.spans[0].text)
        assertEquals("██", first.spans[1].text)
        assertTrue(first.spans[1].isShapeBlock)
        assertEquals(0x228833, first.spans[1].colorRgb)
        val btnSpan = first.spans.first { it.isButton }
        assertEquals("15", btnSpan.buttonValue)
        assertEquals("本殿", btnSpan.tooltip)

        val snap = TextZoneClassifier.partition(styled)
        assertTrue(snap.storyLines.isEmpty())
        assertEquals(5, snap.mapLines.size)
    }

    @Test
    fun `consecutive blank lines in story collapse to single paragraph break`() {
        val lines = listOf(
            plainLine(1, ""),
            plainLine(2, "第一段正文。"),
            plainLine(3, ""),
            plainLine(4, "   "),
            plainLine(5, "第二段正文。"),
            plainLine(6, ""),
        )
        val snap = TextZoneClassifier.partition(lines)
        assertEquals(3, snap.storyLines.size)
        assertEquals("第一段正文。", snap.storyLines[0].plainText)
        assertEquals("", snap.storyLines[1].plainText)
        assertEquals("第二段正文。", snap.storyLines[2].plainText)
    }

    @Test
    fun `error lines always route to SYSTEM with error flag`() {
        val err = plainLine(1, "「错误：找不到函数 @FOO」", isError = true)
        val snap = TextZoneClassifier.partition(listOf(err))
        assertTrue(snap.storyLines.isEmpty())
        assertEquals(1, snap.systemLines.size)
        assertTrue(snap.systemLines[0].isError)
    }

    @Test
    fun `ConsoleHtmlStripper extracts colored spans and decodes entities`() {
        val html = "<font color='pink'><b>「你好 &amp; 欢迎」</b></font><img src='face_1'><button value='100'>[100] 继续</button>"
        val spans = ConsoleHtmlStripper.extractSpans(html, DEFAULT_CONSOLE_RGB, 0)
        assertEquals(2, spans.size)
        assertEquals("「你好 & 欢迎」", spans[0].text)
        assertEquals(0xFFC0CB, spans[0].colorRgb)
        assertEquals(STYLE_BOLD, spans[0].styleMask)
        assertFalse(spans[0].isButton)

        assertEquals("[100] 继续", spans[1].text)
        assertEquals(DEFAULT_CONSOLE_RGB, spans[1].colorRgb)
        assertTrue(spans[1].isButton)
        assertEquals("100", spans[1].buttonValue)
    }

    @Test
    fun `consoleStyledTailOf reads real LineBufferConsoleSink preserving color and tail limit`() {
        val sink = LineBufferConsoleSink(clientWidth = 120, frameGateEnabled = false)
        sink.setUseUserStyle(true)
        sink.setForeColor(0xFF, 0x88, 0xAA)
        sink.printLine("「你好」")
        sink.resetForeColor()
        sink.printLine("体力 ( 100/ 100)")
        sink.printLine("温馨提示: 测试完成")

        val tail = GameHost.consoleStyledTailOf(sink, limit = 2)
        assertEquals(2, tail.size)
        assertTrue(tail[0].plainText.contains("体力"))
        assertTrue(tail[1].plainText.contains("温馨提示"))

        val all = GameHost.consoleStyledTailOf(sink, limit = 10)
        assertEquals(3, all.size)
        assertEquals(0xFF88AA, all[0].spans.first().colorRgb)

        val snap = TextZoneClassifier.partition(all)
        assertEquals(1, snap.storyLines.size)
        assertEquals(1, snap.statusLines.size)
        assertEquals(1, snap.systemLines.size)
    }

    @Test
    fun `readableColorOnDark boosts very dark colors and keeps bright colors`() {
        val bright = readableColorOnDark(0xFF99CC, fallback = Color.White, isError = false)
        assertEquals(Color(0xFFFF99CC), bright)

        val dark = readableColorOnDark(0x0A0A0A, fallback = Color.White, isError = false)
        assertTrue(dark.red > 0.2f && dark.green > 0.2f && dark.blue > 0.2f)
    }

    @Test
    fun `modern metadata extracts speaker, headings, and filters duplicate option echoes`() {
        val lines = listOf(
            plainLine(1, "★★请选择游戏模式★★"),
            plainLine(2, "博丽灵梦「欢迎来到博丽神社！」"),
            plainLine(3, "魔理沙：「走吧，去红魔馆！」"),
            plainLine(4, "[0] 开始游戏", hasButtons = true),
            plainLine(5, "【主菜单】"),
            plainLine(6, "温馨提示: 新的一天开始了"),
            plainLine(7, "好感度 +5"),
        )
        val snap = TextZoneClassifier.partition(lines)

        assertEquals(3, snap.storyLines.size)
        assertTrue(snap.storyLines[0].isHeading)
        assertEquals("博丽灵梦", snap.storyLines[1].speaker)
        assertEquals("「欢迎来到博丽神社！」", snap.storyLines[1].dialogueBody)
        assertEquals("魔理沙", snap.storyLines[2].speaker)
        assertEquals("「走吧，去红魔馆！」", snap.storyLines[2].dialogueBody)

        assertEquals(1, snap.deltaLines.size)
        assertEquals(3, snap.systemLines.size)
        assertEquals(1, snap.systemNoticeLines.size)
        assertEquals("温馨提示: 新的一天开始了", snap.systemNoticeLines[0].plainText)
    }

    @Test
    fun `typewriter char limits slice only current turn lines progressively`() {
        val lines = listOf(
            ZoneLine(1, TextZone.STORY, "旧回合文本", emptyList()),
            ZoneLine(2, TextZone.STORY, "第一句", emptyList()),
            ZoneLine(3, TextZone.STORY, "第二句话", emptyList()),
        )
        val limits = computeLineCharLimits(lines, newTurnIndex = 1, revealedChars = 5, mode = TextRefreshMode.TYPEWRITER)
        assertEquals(-1, limits[0])
        assertEquals(-1, limits[1])
        assertEquals(2, limits[2])

        val instant = computeLineCharLimits(lines, newTurnIndex = 1, revealedChars = 0, mode = TextRefreshMode.INSTANT)
        assertEquals(-1, instant[1])
        assertEquals(-1, instant[2])
    }

    @Test
    fun `EraTW HTML colorbar shape rects classify as STATUS and never trigger MAP`() {
        val sink = LineBufferConsoleSink(clientWidth = 136, frameGateEnabled = false)
        sink.printHtml(
            "体力<shape type='rect' param='0,37,252px,63' color='#70C070'>" +
                "<shape type='rect' param='0,37,48px,63' color='#204020'> ( 2000/ 2000)",
            false,
        )
        sink.printHtml(
            "气力<shape type='rect' param='0,37,210px,63' color='#50A0E0'>" +
                "<shape type='rect' param='0,37,90px,63' color='#203050'> ( 1800/ 2000)",
            false,
        )
        sink.printHtml(
            "TSP<shape type='rect' param='0,37,180px,63' color='#A080FF'>" +
                "<shape type='rect' param='0,37,20px,63' color='#302050'> (  450/  500)",
            false,
        )
        sink.printHtml(
            "情绪<shape type='rect' param='0,37,120px,63' color='#FF88AA'>",
            false,
        )

        val styled = GameHost.consoleStyledTailOf(sink, limit = 20)
        assertEquals(4, styled.size)
        for (line in styled) {
            assertTrue("expected hasProgressBarRect on ${line.plainText}", line.hasProgressBarRect)
            assertFalse("progress bar must not set hasShapeRect on ${line.plainText}", line.hasShapeRect)
            assertTrue(line.spans.any { it.isProgressBarBlock })
            assertTrue(line.spans.none { it.isShapeBlock })
        }

        val snap = TextZoneClassifier.partition(styled)
        assertEquals(4, snap.statusLines.size)
        assertTrue(snap.mapLines.isEmpty())
        assertFalse(snap.hasActiveMap)
        assertTrue(snap.storyLines.isEmpty())
    }

    @Test
    fun `real 5-row EraTW colored map classifies as MAP with hasActiveMap true`() {
        fun coloredMapRow(serial: Long, text: String): ConsoleStyledLine = ConsoleStyledLine(
            serial = serial,
            plainText = text,
            spans = listOf(
                ConsoleStyledSpan(text, colorRgb = 0x55CC77, isButton = false),
            ),
        )
        val lines = listOf(
            coloredMapRow(1, "  |======|  田田  |======|"),
            coloredMapRow(2, "  ｜  ■  ｜  炎炎  ｜  ■  ｜"),
            coloredMapRow(3, "  ｜ 15  ｜  田田  ｜ 16  ｜"),
            coloredMapRow(4, "  ｜  ■  ｜  炎炎  ｜  ■  ｜"),
            coloredMapRow(5, "  |======|  田田  |======|"),
            plainLine(6, "[400] 移动  [999] 返回", hasButtons = true),
        )

        val snap = TextZoneClassifier.partition(lines)
        assertTrue(snap.hasActiveMap)
        assertEquals(5, snap.mapLines.size)
        assertTrue(snap.storyLines.isEmpty())
    }

    @Test
    fun `stale map followed by 15 lines of new morning dialogue and status is dropped`() {
        fun coloredMapRow(serial: Long, text: String): ConsoleStyledLine = ConsoleStyledLine(
            serial = serial,
            plainText = text,
            spans = listOf(ConsoleStyledSpan(text, colorRgb = 0x55CC77)),
        )
        val lines = listOf(
            coloredMapRow(1, "  |======|  田田  |======|"),
            coloredMapRow(2, "  ｜  ■  ｜  炎炎  ｜  ■  ｜"),
            coloredMapRow(3, "  ｜ 15  ｜  田田  ｜ 16  ｜"),
            coloredMapRow(4, "  ｜  ■  ｜  炎炎  ｜  ■  ｜"),
            coloredMapRow(5, "  |======|  田田  |======|"),
            // 新一天的清晨状态与剧情（15 行非地图内容）
            plainLine(10, "夏之月 18日(日)7时00分 —○ 气温19.5℃"),
            plainLine(11, "博丽神社本殿  清洁度:高"),
            plainLine(12, "体力 ▁▁▁▁ ( 2000/ 2000)  气力 ▁▁▁▁ ( 2000/ 2000)"),
            plainLine(13, "[灵梦] [同行中]  [魔理沙]"),
            plainLine(14, "清晨的阳光洒进了神社的缘侧。"),
            plainLine(15, "灵梦「早安，今天也起得真早呢。」"),
            plainLine(16, "魔理沙「哟，天气这么好，不去森林里转转吗？」"),
            plainLine(17, "庭院里的樱花随风轻轻摇曳。"),
            plainLine(18, "远处的山麓升起了淡淡的晨雾。"),
            plainLine(19, "灵梦「先把早茶泡好再说吧。」"),
            plainLine(20, "你帮着将茶具摆放在走廊的木桌上。"),
            plainLine(21, "茶香很快在安静的本殿前弥漫开来。"),
            plainLine(22, "温馨提示: 新的一天开始了。"),
            plainLine(23, "[300] 对话  [301] 泡茶", hasButtons = true),
            plainLine(24, "[400] 移动  [800] 能力显示", hasButtons = true),
        )

        val snap = TextZoneClassifier.partition(lines)
        assertFalse(snap.hasActiveMap)
        assertTrue(snap.mapLines.isEmpty())
        assertEquals(8, snap.storyLines.size)
        assertTrue(snap.storyLines.none { it.plainText.contains("|======|") })
    }

    @Test
    fun `temporary REUSELASTLINE rows are excluded from storyLines and captured in temporaryStatusText`() {
        val rawDisplayLine = LineBufferConsoleSink.DisplayLine(
            isLineEnd = true,
            segments = listOf(
                LineBufferConsoleSink.Segment(
                    text = "（少女移动中…）",
                    foreColor = DEFAULT_CONSOLE_RGB,
                    styleMask = 0,
                    fontName = "",
                    kind = LineBufferConsoleSink.Kind.PLAIN,
                ),
            ),
            isTemporary = true,
            serial = 42L,
        )
        val tempStyled = TextZoneClassifier.buildStyledLine(rawDisplayLine)
        assertTrue(tempStyled.isTemporary)

        val lines = listOf(
            plainLine(1, "灵梦「稍等一下，我收拾完就来。」"),
            tempStyled,
        )
        val snap = TextZoneClassifier.partition(lines)
        assertEquals("（少女移动中…）", snap.temporaryStatusText)
        assertEquals(1, snap.storyLines.size)
        assertEquals("灵梦「稍等一下，我收拾完就来。」", snap.storyLines[0].plainText)
        assertTrue(snap.statusLines.isEmpty())
        assertTrue(snap.mapLines.isEmpty())
        assertTrue(snap.systemLines.isEmpty())
    }

    @Test
    fun `daily bookkeeping and mod startup notices route to SYSTEM instead of STORY`() {
        val lines = listOf(
            plainLine(1, "剧本增加了 2 条新事件"),
            plainLine(2, "魔改补丁设置在主菜单中可随时调整"),
            plainLine(3, "今日筹码行情：上涨 15%"),
            plainLine(4, "已自动补充了收藏隙间"),
            plainLine(5, "已补充了易书"),
        )
        val snap = TextZoneClassifier.partition(lines)
        assertTrue(snap.storyLines.isEmpty())
        assertEquals(5, snap.systemLines.size)
    }

    @Test
    fun `multi-character SHOW_STATUS matches full name to callname, keeps Look clothes, excludes names from buffChips, and filters PALAM equations`() {
        val lines = listOf(
            plainLine(10, "春之月 1日(一)元旦 10时44分 (巳时三点-中昼) —○ 气温12.0℃"),
            plainLine(11, "TSP ████ ( 100/ 100) [时间停止可] [催眠发动不可]"),
            plainLine(12, "境内 清洁度:高"),
            plainLine(13, "本居 小铃(好感度: G 0, 信赖度: G 0 孩子个数:0 受孕: 〇 可吃饭 可吃点心) 愤怒:"),
            plainLine(14, "▼[－][Status]----------[能力显示]", hasButtons = true),
            plainLine(15, "你      体 ████ ( 1460) 气 ████ ( 1460) 酒 ████ ( 0) 精 ████ ( 1000) 清醒梆硬 1000"),
            plainLine(16, "小铃    体 ████ ( 2400) 气 ████ ( 1385) 酒 ████ ( 0)"),
            plainLine(17, "▼[－][Palam]----------", hasButtons = true),
            plainLine(18, "快C Lv 0  好意Lv 0  优越Lv 0  反感Lv 0"),
            plainLine(19, "不快Lv 0  抑郁Lv 0  眠奸Lv 0  ▼[－][Look]----------[显示立绘][显示设定]", hasButtons = true),
            plainLine(20, "【上半身】和服"),
            plainLine(21, "【下半身】行灯袴"),
            plainLine(22, "   [明罗]       [留琴]       [小铃]", hasButtons = true),
            plainLine(23, "小铃「新年好，今天神社很热闹呢。」"),
            plainLine(24, "好意 0 + 9 = 9"),
            plainLine(25, "优越 0 + 6 = 6"),
            plainLine(26, "会话累计值=75"),
        )
        val snap = TextZoneClassifier.partition(lines)
        val cs = snap.characterStatus

        // 全名「本居 小铃」与简称「小铃」归并为同一角色，且挂上正确的体力/气力/酒气
        val nonProtag = cs.characters.filter { !it.isProtagonist }
        assertEquals(1, nonProtag.size)
        assertEquals("本居 小铃", nonProtag[0].name)
        assertEquals(BarValue(2400, null), nonProtag[0].gauges["体力"])
        assertEquals(BarValue(1385, null), nonProtag[0].gauges["气力"])
        assertEquals(BarValue(0, null), nonProtag[0].gauges["酒气"])

        // 自机「你」独立解析且不混入目标角色
        val protag = cs.characters.firstOrNull { it.isProtagonist }
        assertNotNull(protag)
        assertEquals(BarValue(1460, null), protag!!.gauges["体力"])
        assertEquals(BarValue(1000, null), protag.gauges["精力"])

        // 行尾内联 ▼[－][Look]--- 不污染 PALAM，其后服装正确解析
        assertEquals(2, cs.clothing.size)
        assertEquals("上半身", cs.clothing[0].part)
        assertEquals("和服", cs.clothing[0].item)
        assertTrue(cs.abilities.none { it.name.contains("Look") })

        // 角色名按钮 [明罗] [留琴] [小铃] 绝不混入 buffChips
        assertFalse("明罗" in cs.buffChips)
        assertFalse("留琴" in cs.buffChips)
        assertFalse("小铃" in cs.buffChips)
        assertTrue("时间停止可" in cs.buffChips)

        // PALAM 结算等式与累计值全部进 DELTA，剧情只留小铃对白
        assertEquals(1, snap.storyLines.size)
        assertEquals("小铃", snap.storyLines[0].speaker)
        assertEquals(3, snap.deltaLines.size)
    }

    @Test
    fun `latest turn date header isolates active status frame and drops departed characters while keeping story log`() {
        val lines = listOf(
            // Turn 1: 明罗、留琴、小铃都在场
            plainLine(1, "春之月 1日(一)元旦 10时44分 (巳时三点-中昼) —○ 气温12.0℃"),
            plainLine(2, "境内 清洁度:高"),
            plainLine(3, "本居 小铃(好感度: G 0, 信赖度: G 0 孩子个数:0 受孕: 〇)"),
            plainLine(4, "你      体 ████ ( 1460) 气 ████ ( 1460) 酒 ████ ( 0)"),
            plainLine(5, "小铃    体 ████ ( 2400) 气 ████ ( 1385) 酒 ████ ( 0)"),
            plainLine(6, "【上半身】和服"),
            plainLine(7, "   [明罗]       [留琴]       [小铃]", hasButtons = true),
            plainLine(8, "小铃「我先去书店看看啦。」"),
            // Turn 2: 角色全部离开，进入新回合
            plainLine(20, "春之月 1日(一)元旦 11时00分 (午时一点-中昼) —○ 气温13.0℃"),
            plainLine(21, "TSP ████ ( 100/ 100) [时间停止可]"),
            plainLine(22, "境内 清洁度:高"),
            plainLine(23, "你      体 ████ ( 1440) 气 ████ ( 1420) 酒 ████ ( 0)"),
            plainLine(24, "博丽神社的境内重新安静了下来。"),
        )
        val snap = TextZoneClassifier.partition(lines)

        // 活跃状态帧锚定在 Turn 2（serial = 20）
        assertEquals(20L, snap.activeStatusStartSerial)
        assertEquals("11时00分", snap.characterStatus.timeText)

        // Turn 1 离开的角色（本居 小铃、明罗、留琴）及其服装彻底清空，只剩自机「你」
        assertTrue(snap.characterStatus.characters.none { !it.isProtagonist })
        assertEquals(1, snap.characterStatus.characters.size)
        assertEquals(BarValue(1440, null), snap.characterStatus.characters[0].gauges["体力"])
        assertTrue(snap.characterStatus.clothing.isEmpty())
        assertTrue(snap.statusLines.all { it.serial >= 20L })

        // 剧情日志仍完整保留两回合的对白与旁白
        assertEquals(2, snap.storyLines.size)
        assertEquals("小铃「我先去书店看看啦。」", snap.storyLines[0].plainText)
        assertEquals("博丽神社的境内重新安静了下来。", snap.storyLines[1].plainText)
    }

    @Test
    fun `middle-dot western name matches callname, empty mood does not swallow reason, and SOURCE ratio headers stay out of STORY`() {
        val lines = listOf(
            plainLine(1, "春之月 1日(一)元旦 9时18分 (辰时二点-清晨) —○ 气温3.0℃"),
            plainLine(2, "鸟居 清洁度:最高"),
            plainLine(3, "蕾蒂·霍瓦特洛克(好感度: G 0, 信赖度: G 0 孩子个数:0 受孕: 〇 可吃饭 可吃点心) 愤怒:"),
            plainLine(4, "你      体 ████ ( 1640) 气 ████ ( 1680) 酒 ████ ( 0) 精 ████ ( 1000) 清醒梆硬 1000"),
            plainLine(5, "蕾蒂    体 ████ ( 2100) 气 ████ ( 1385) 酒 ████ ( 0) 清醒"),
            plainLine(6, "情绪:          理性:★★★★★"),
            plainLine(7, "「你很喜欢说话吗」"),
            plainLine(8, "欢乐(40)征服(20)被动(40)"),
            plainLine(9, "你"),
            plainLine(10, "蕾蒂"),
            plainLine(11, "好意 0 + 9 = 9"),
        )
        val snap = TextZoneClassifier.partition(lines)
        val letty = snap.characterStatus.characters.firstOrNull { !it.isProtagonist }
        assertNotNull(letty)
        assertEquals("蕾蒂·霍瓦特洛克", letty!!.name)
        assertEquals(BarValue(2100, null), letty.gauges["体力"])
        assertEquals(BarValue(1385, null), letty.gauges["气力"])
        assertNull(letty.moodText)
        assertEquals("★★★★★", letty.reasonText)

        // 剧情区只保留真正的对白，欢乐(40)征服(20)被动(40) 与紧邻的孤立人名头「你」「蕾蒂」全部收进 DELTA
        assertEquals(1, snap.storyLines.size)
        assertEquals("「你很喜欢说话吗」", snap.storyLines[0].plainText)
        assertEquals(4, snap.deltaLines.size)
    }

    @Test
    fun `selectPortraitsForCharacter maps multi-character portraits 1-to-1 and never borrows another character portrait`() {
        val mimaCard = com.eratw.port.render.canvas.VisibleSpriteCard(
            id = "mima",
            widthPx = 180f,
            heightPx = 180f,
            layers = emptyList(),
            buttonValue = "1004",
            tooltip = "魅魔 ID:4",
            kind = com.eratw.port.render.canvas.SpriteCardKind.STANDING_PORTRAIT,
        )
        val kosuzuCard = com.eratw.port.render.canvas.VisibleSpriteCard(
            id = "kosuzu",
            widthPx = 180f,
            heightPx = 180f,
            layers = emptyList(),
            buttonValue = "1070",
            tooltip = "小铃 ID:70",
            kind = com.eratw.port.render.canvas.SpriteCardKind.STANDING_PORTRAIT,
        )
        val cards = listOf(mimaCard, kosuzuCard)

        // 切到全名「本居 小铃」时，按按钮值或 tooltip 简称精准命中「小铃」，绝不残留「魅魔」
        assertEquals(
            listOf(kosuzuCard),
            selectPortraitsForCharacter(cards, "本居 小铃", activeCharIsProtagonist = false, activeCharButtonValue = "1070"),
        )
        assertEquals(
            listOf(kosuzuCard),
            selectPortraitsForCharacter(cards, "本居 小铃", activeCharIsProtagonist = false, activeCharButtonValue = null),
        )
        // 切到「魅魔」时精准命中「魅魔」
        assertEquals(
            listOf(mimaCard),
            selectPortraitsForCharacter(cards, "魅魔", activeCharIsProtagonist = false, activeCharButtonValue = "1004"),
        )
        // 切到无立绘的「留琴」或自机「你」时返回空，绝不张冠李戴
        assertTrue(
            selectPortraitsForCharacter(cards, "留琴", activeCharIsProtagonist = false, activeCharButtonValue = "1002").isEmpty(),
        )
        assertTrue(
            selectPortraitsForCharacter(cards, "你", activeCharIsProtagonist = true, activeCharButtonValue = null).isEmpty(),
        )
    }
}
