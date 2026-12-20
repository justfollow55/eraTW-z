package com.eratw.port.android.textzone

import com.eratw.port.core.host.ConsoleOption
import com.eratw.port.core.host.OptionOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IllustratedGameMapTest {

    private fun opt(value: String, label: String, ordinal: Int? = value.toIntOrNull()) = ConsoleOption(
        value = value.toLongOrNull() ?: value,
        label = label,
        origin = OptionOrigin.EXPLICIT,
        ordinal = ordinal,
        lineSerial = 1L,
        startCol = 0,
        endCol = label.length,
    )

    private fun line(text: String) = ZoneLine(
        serial = 1L,
        zone = TextZone.MAP,
        plainText = text,
        spans = emptyList(),
        isHeading = true,
    )

    @Test
    fun `resolves hakurei surroundings from outer room ids and heading`() {
        val options = listOf(
            opt("1", "鸟居"),
            opt("2", "境内"),
            opt("9", "起居室"),
            opt("22", "参道"),
            opt("23", "温泉・更衣间"),
            opt("24", "温泉"),
            opt("25", "镇守之森"),
            opt("27", "三妖精之家·大厅"),
            opt("36", "梦幻遗迹前"),
            opt("49", "梦幻遗迹·研究室"),
            opt("68", "大广场"),
        )
        val roomDir = listOf(
            VmRoomOccupancy(
                locationId = 9,
                roomName = "起居室",
                isCurrentRoom = true,
                occupants = listOf(
                    VmRoomOccupant(
                        charIndex = 56,
                        charaNo = 56,
                        callName = "阿吽",
                        isSleeping = false,
                        isCurrentTarget = true,
                    ),
                ),
            ),
            VmRoomOccupancy(
                locationId = 25,
                roomName = "镇守之森",
                isCurrentRoom = false,
                occupants = listOf(
                    VmRoomOccupant(
                        charIndex = 1,
                        charaNo = 1,
                        callName = "灵梦",
                        isSleeping = false,
                        isCurrentTarget = false,
                    ),
                ),
            ),
        )
        val resolved = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 神社周边 ——")),
            mapOptions = options,
            actionOptions = emptyList(),
            currentLocationId = 9,
            roomDirectory = roomDir,
        )
        assertNotNull(resolved)
        assertEquals("hakurei_surroundings", resolved!!.def.id)
        assertEquals(11, resolved.matchedReachableCount)

        val mainPin = resolved.pins.first { it.spec.id == "hs_main" }
        assertTrue(mainPin.isCurrentRoom)
        assertEquals("9", mainPin.option?.submitValue)
        assertEquals(listOf("阿吽"), mainPin.occupants.map { it.callName })

        val forestPin = resolved.pins.first { it.spec.id == "hs_forest" }
        assertEquals("25", forestPin.option?.submitValue)
        assertEquals(listOf("灵梦"), forestPin.occupants.map { it.callName })
    }

    @Test
    fun `disambiguates hakurei shrine interior when no outer room options exist`() {
        val options = listOf(
            opt("1", "鸟居"),
            opt("2", "境内"),
            opt("3", "赛钱箱"),
            opt("4", "本堂"),
            opt("5", "手水舍"),
            opt("15", "灵梦私室"),
        )
        val resolved = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 博丽神社 ——")),
            mapOptions = options,
            actionOptions = emptyList(),
            currentLocationId = 2,
            roomDirectory = emptyList(),
        )
        assertNotNull(resolved)
        assertEquals("hakurei_shrine", resolved!!.def.id)
        assertTrue(resolved.pins.first { it.spec.id == "hk_grounds" }.isCurrentRoom)
        assertEquals("3", resolved.pins.first { it.spec.id == "hk_box" }.option?.submitValue)
    }

    @Test
    fun `resolves myouren temple, human village, and scarlet mansion`() {
        val myouren = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 命莲寺 ——")),
            mapOptions = listOf(opt("101", "山门"), opt("102", "境内"), opt("121", "墓地")),
            actionOptions = emptyList(),
            currentLocationId = 102,
            roomDirectory = emptyList(),
        )
        assertEquals("myouren_temple", myouren?.def?.id)

        val village = IllustratedMapCatalog.resolve(
            mapLines = emptyList(),
            mapOptions = listOf(opt("201", "人里之门"), opt("202", "中央广场"), opt("213", "铃奈庵")),
            actionOptions = emptyList(),
            currentLocationId = 202,
            roomDirectory = emptyList(),
        )
        assertEquals("human_village", village?.def?.id)

        val scarlet = IllustratedMapCatalog.resolve(
            mapLines = emptyList(),
            mapOptions = listOf(opt("301", "正门"), opt("309", "大厅"), opt("310", "图书馆")),
            actionOptions = emptyList(),
            currentLocationId = 309,
            roomDirectory = emptyList(),
        )
        assertEquals("scarlet_mansion", scarlet?.def?.id)
    }

    @Test
    fun `resolves gensokyo world outing map from region options`() {
        val outingOptions = listOf(
            opt("0", "博丽神社"),
            opt("1", "命莲寺"),
            opt("2", "人里"),
            opt("3", "红魔馆"),
            opt("4", "迷途竹林"),
            opt("5", "魔法之森"),
        )
        val resolved = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 外出 ——")),
            mapOptions = outingOptions,
            actionOptions = emptyList(),
            currentLocationId = 1,
            roomDirectory = emptyList(),
        )
        assertNotNull(resolved)
        assertEquals("gensokyo_world", resolved!!.def.id)
        assertTrue(resolved.matchedReachableCount >= 6)
    }

    @Test
    fun `resolves bamboo forest, magic forest, netherworld, hakugyokurou, mountain, and makai`() {
        val bamboo = IllustratedMapCatalog.resolve(
            mapLines = emptyList(),
            mapOptions = listOf(opt("401", "永远亭"), opt("447", "竹林入口"), opt("438", "太阳花田")),
            actionOptions = emptyList(),
            currentLocationId = 447,
            roomDirectory = emptyList(),
        )
        assertEquals("bamboo_forest", bamboo?.def?.id)

        val magic = IllustratedMapCatalog.resolve(
            mapLines = emptyList(),
            mapOptions = listOf(opt("501", "森林入口"), opt("502", "香霖堂"), opt("510", "雾雨魔法店")),
            actionOptions = emptyList(),
            currentLocationId = 502,
            roomDirectory = emptyList(),
        )
        assertEquals("magic_forest", magic?.def?.id)

        val nether = IllustratedMapCatalog.resolve(
            mapLines = emptyList(),
            mapOptions = listOf(opt("601", "中有之道"), opt("602", "赛之河原"), opt("620", "冥界之门")),
            actionOptions = emptyList(),
            currentLocationId = 602,
            roomDirectory = emptyList(),
        )
        assertEquals("netherworld", nether?.def?.id)

        val hakuSub = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 白玉楼 ——")),
            mapOptions = listOf(opt("620", "冥界之门"), opt("623", "幽幽子私室"), opt("629", "西行妖")),
            actionOptions = emptyList(),
            currentLocationId = 623,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_hakugyokurou_interior", hakuSub?.def?.id)

        val foot = IllustratedMapCatalog.resolve(
            mapLines = emptyList(),
            mapOptions = listOf(opt("701", "树海道入口"), opt("703", "玄武之泽"), opt("712", "间歇泉中心")),
            actionOptions = emptyList(),
            currentLocationId = 703,
            roomDirectory = emptyList(),
        )
        assertEquals("youkai_mountain_foot", foot?.def?.id)

        val summit = IllustratedMapCatalog.resolve(
            mapLines = emptyList(),
            mapOptions = listOf(opt("801", "山顶入口"), opt("804", "守矢神社鸟居"), opt("814", "湖畔")),
            actionOptions = emptyList(),
            currentLocationId = 814,
            roomDirectory = emptyList(),
        )
        assertEquals("youkai_mountain_summit", summit?.def?.id)

        val makai = IllustratedMapCatalog.resolve(
            mapLines = emptyList(),
            mapOptions = listOf(opt("1101", "传送点"), opt("1104", "万魔殿"), opt("1105", "黄昏街")),
            actionOptions = emptyList(),
            currentLocationId = 1105,
            roomDirectory = emptyList(),
        )
        assertEquals("makai", makai?.def?.id)
    }

    @Test
    fun `filters pure cjk ascii terrain and floor header lines from story`() {
        assertTrue(TextZoneClassifier.isAsciiTerrainMapLine("▲▲▲▲森森森森森森森森森森森森森森"))
        assertTrue(TextZoneClassifier.isAsciiTerrainMapLine("森森森森森森森森森森森三林森森／＼森森"))
        assertTrue(TextZoneClassifier.isAsciiTerrainMapLine("■■■■■■■■■■■■■■■■■"))
        assertTrue(TextZoneClassifier.isAsciiTerrainMapLine("■■              ■■"))
        assertTrue(TextZoneClassifier.isAsciiTerrainMapLine("二阶        一阶"))
        assertTrue(TextZoneClassifier.isAsciiTerrainMapLine("地下"))
        assertEquals(false, TextZoneClassifier.isAsciiTerrainMapLine("「您好！您是来森林里散步的吗？」"))
    }

    @Test
    fun `resolves sub_three_fairies, sub_dream_ruins, sub_scarlet_interior, sub_eientei_interior, underworld, and lunar_capital`() {
        assertEquals(34, IllustratedMapCatalog.ALL_MAPS.size)

        val fairies = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 三妖精之家 ——")),
            mapOptions = listOf(opt("22", "参道"), opt("25", "镇守之森"), opt("27", "三妖精之家·大厅"), opt("29", "厨房"), opt("35", "地下室")),
            actionOptions = emptyList(),
            currentLocationId = 35,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_three_fairies", fairies?.def?.id)
        assertTrue(fairies!!.pins.first { it.spec.id == "tf_basement" }.isCurrentRoom)

        val ruins = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 梦幻遗迹 ——")),
            mapOptions = listOf(opt("36", "遗迹前"), opt("47", "舰桥"), opt("49", "研究室")),
            actionOptions = emptyList(),
            currentLocationId = 49,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_dream_ruins", ruins?.def?.id)

        val scarletInt = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 红魔馆 ——")),
            mapOptions = listOf(opt("309", "大厅"), opt("310", "图书馆"), opt("326", "蕾米莉亚私室"), opt("333", "大浴场")),
            actionOptions = emptyList(),
            currentLocationId = 310,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_scarlet_interior", scarletInt?.def?.id)

        val eienteiInt = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 永远亭 ——")),
            mapOptions = listOf(opt("401", "永远亭入口"), opt("404", "诊察室"), opt("414", "辉夜私室")),
            actionOptions = emptyList(),
            currentLocationId = 404,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_eientei_interior", eienteiInt?.def?.id)

        val underworld = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 地底 ——")),
            mapOptions = listOf(opt("901", "地灵殿前"), opt("926", "中庭"), opt("928", "灼热地狱迹")),
            actionOptions = emptyList(),
            currentLocationId = 901,
            roomDirectory = emptyList(),
        )
        assertEquals("underworld", underworld?.def?.id)

        val lunar = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 月之都 ——")),
            mapOptions = listOf(opt("1001", "槐安通路"), opt("1002", "月之都"), opt("1020", "绵月亭・门")),
            actionOptions = emptyList(),
            currentLocationId = 1002,
            roomDirectory = emptyList(),
        )
        assertEquals("lunar_capital", lunar?.def?.id)
    }

    @Test
    fun `resolves sub_grand_villa and switches map immediately on newer heading or page options`() {
        val villa = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 大别墅 ——")),
            mapOptions = listOf(opt("57", "大温泉"), opt("58", "大主卧"), opt("60", "大客厅"), opt("67", "宴会厅")),
            actionOptions = emptyList(),
            currentLocationId = 60,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_grand_villa", villa?.def?.id)
        assertTrue(villa!!.pins.first { it.spec.id == "gv_living" }.isCurrentRoom)

        // Newer heading in recentStoryLines overrides older mapLines heading when switching map pages
        val switchedByHeading = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 三妖精之家 ——").copy(serial = 10L)),
            mapOptions = listOf(opt("57", "大温泉"), opt("60", "大客厅")),
            actionOptions = emptyList(),
            currentLocationId = 35,
            roomDirectory = emptyList(),
            recentStoryLines = listOf(line("—— 大别墅 ——").copy(serial = 25L)),
        )
        assertEquals("sub_grand_villa", switchedByHeading?.def?.id)

        // Switching mapOptions to Hakurei Shrine interior while actionOptions holds outer room 22 still switches cleanly
        val switchedByPageOptions = IllustratedMapCatalog.resolve(
            mapLines = emptyList(),
            mapOptions = listOf(opt("1", "鸟居"), opt("2", "境内"), opt("3", "赛钱箱"), opt("4", "本堂")),
            actionOptions = listOf(opt("22", "参道"), opt("25", "镇守之森")),
            currentLocationId = 22,
            roomDirectory = emptyList(),
        )
        assertEquals("hakurei_shrine", switchedByPageOptions?.def?.id)
    }

    @Test
    fun `resolves sub_chireiden_interior, sub_watatsuki_interior, sub_mugenkan_interior, and sub_yakumo_manor`() {
        val chireiden = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 地灵殿 ——")),
            mapOptions = listOf(opt("904", "大广间"), opt("920", "书斋"), opt("926", "中庭")),
            actionOptions = emptyList(),
            currentLocationId = 904,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_chireiden_interior", chireiden?.def?.id)
        assertTrue(chireiden!!.pins.first { it.spec.id == "cd_hall" }.isCurrentRoom)

        val watatsuki = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 绵月亭 ——")),
            mapOptions = listOf(opt("1020", "绵月亭门"), opt("1035", "中庭"), opt("1042", "依姬私室")),
            actionOptions = emptyList(),
            currentLocationId = 1042,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_watatsuki_interior", watatsuki?.def?.id)
        assertTrue(watatsuki!!.pins.first { it.spec.id == "wt_yorihime" }.isCurrentRoom)

        val mugenkan = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 梦幻馆 ——")),
            mapOptions = listOf(opt("450", "玄关"), opt("461", "客厅"), opt("463", "幽香私室")),
            actionOptions = emptyList(),
            currentLocationId = 463,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_mugenkan_interior", mugenkan?.def?.id)
        assertTrue(mugenkan!!.pins.first { it.spec.id == "mg_yuuka" }.isCurrentRoom)

        val yakumo = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 八云邸 ——")),
            mapOptions = listOf(opt("630", "八云邸玄关"), opt("633", "紫私室"), opt("639", "居间")),
            actionOptions = emptyList(),
            currentLocationId = 633,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_yakumo_manor", yakumo?.def?.id)
        assertTrue(yakumo!!.pins.first { it.spec.id == "yk_yukari" }.isCurrentRoom)
    }

    @Test
    fun `detects outing world map from square border lines and prompt cue without leaking borders`() {
        val rawLines = listOf(
            ConsoleStyledLine(1L, "先代同样点点头致意就走过去了。", emptyList()),
            ConsoleStyledLine(2L, "■■■■■■■■■■■■■■■■■", emptyList()),
            ConsoleStyledLine(3L, "■ ┌獄一彼 月一槐 ■", emptyList()),
            ConsoleStyledLine(4L, "■■              ■■", emptyList()),
            ConsoleStyledLine(5L, "■ 太一寺━━里━━博 ■", emptyList()),
            ConsoleStyledLine(6L, "■■■■■■■■■■■■■■■■■", emptyList()),
            ConsoleStyledLine(7L, "要去哪里呢？", emptyList()),
        )
        val snapshot = TextZoneClassifier.partition(rawLines)
        assertTrue(snapshot.hasActiveMap)
        assertEquals(false, snapshot.storyLines.any { it.plainText.contains('■') })

        val outingOptions = listOf(
            opt("0", "博丽神社"),
            opt("1", "命莲寺"),
            opt("2", "人里"),
            opt("3", "红魔馆"),
            opt("4", "迷途竹林"),
            opt("5", "魔法之森"),
        )
        val resolved = IllustratedMapCatalog.resolve(
            mapLines = snapshot.mapLines,
            mapOptions = outingOptions,
            actionOptions = emptyList(),
            currentLocationId = 22,
            roomDirectory = emptyList(),
            recentStoryLines = snapshot.storyLines,
        )
        assertEquals("gensokyo_world", resolved?.def?.id)
    }

    @Test
    fun `exits active map state when normal status bars follow a move screen`() {
        val rawLines = listOf(
            ConsoleStyledLine(1L, "当前位置→[35]地下室", emptyList()),
            ConsoleStyledLine(2L, "[C] - 切换目的地显示", emptyList()),
            ConsoleStyledLine(3L, "体力 ( 1950/ 2000) [##########]", emptyList()),
            ConsoleStyledLine(4L, "气力 ( 1900/ 2000) [##########]", emptyList()),
            ConsoleStyledLine(5L, "移动完毕。", emptyList()),
        )
        val snapshot = TextZoneClassifier.partition(rawLines)
        assertEquals(false, snapshot.hasActiveMap)
    }

    @Test
    fun `resolves sub_doll_house and highlights alice room`() {
        val dollHouse = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 人偶之馆 ——")),
            mapOptions = listOf(opt("520", "人偶之馆前"), opt("521", "爱丽丝私室"), opt("524", "研究室"), opt("525", "客厅")),
            actionOptions = emptyList(),
            currentLocationId = 521,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_doll_house", dollHouse?.def?.id)
        assertTrue(dollHouse!!.pins.first { it.spec.id == "dh_alice" }.isCurrentRoom)
    }

    @Test
    fun `routes standalone weather temperature meal lines into status instead of story`() {
        val rawLines = listOf(
            ConsoleStyledLine(1L, "― 少云 ―☀　气温15.0℃　<可吃饭 可吃点心>", emptyList()),
            ConsoleStyledLine(2L, "― 多云 ―☁　气温10.3℃　<可吃饭 可吃点心>", emptyList()),
            ConsoleStyledLine(3L, "「今天气温10.3℃，好冷啊」", emptyList()),
        )
        val snapshot = TextZoneClassifier.partition(rawLines)
        assertEquals(listOf("「今天气温10.3℃，好冷啊」"), snapshot.storyLines.map { it.plainText })
        assertEquals(2, snapshot.statusLines.size)
        val weather = snapshot.characterStatus.weatherText.orEmpty()
        assertTrue("weather should contain 多云: $weather", weather.contains("多云"))
        assertTrue("weather should contain 气温10.3℃: $weather", weather.contains("气温10.3℃"))
        assertEquals(false, weather.contains('☁') || weather.contains('☀'))
    }

    @Test
    fun `switches cleanly to inner maps when browsing from outer rooms`() {
        // 1. 站在三妖精之家(35)切看「博丽神社前院」
        val shrineFront = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 博丽神社前院 ——")),
            mapOptions = listOf(
                opt("35", "当前位置→[35]三妖精之家·地下室"),
                opt("22", "参道"),
                opt("1", "鸟居"),
                opt("2", "境内"),
                opt("3", "赛钱箱"),
                opt("4", "本堂"),
                opt("21", "守矢分社"),
                opt("56", "阿吽栖处"),
            ),
            actionOptions = emptyList(),
            currentLocationId = 35,
            roomDirectory = emptyList(),
        )
        assertEquals("hakurei_shrine", shrineFront?.def?.id)

        // 2. 站在三妖精之家(35)切看「博丽神社-内部\后院」
        val shrineInner = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 博丽神社-内部\\后院 ——")),
            mapOptions = listOf(
                opt("35", "当前位置→[35]三妖精之家·地下室"),
                opt("22", "参道"),
                opt("7", "土间"),
                opt("9", "起居室"),
                opt("11", "庭院"),
                opt("15", "灵梦私室"),
                opt("52", "离间"),
                opt("55", "和室"),
            ),
            actionOptions = emptyList(),
            currentLocationId = 35,
            roomDirectory = emptyList(),
        )
        assertEquals("hakurei_shrine", shrineInner?.def?.id)

        // 3. 「神社周边」仍准确保持外景图
        val surroundings = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 神社周边 ——")),
            mapOptions = listOf(
                opt("1", "鸟居"), opt("2", "境内"), opt("9", "起居室"),
                opt("22", "参道"), opt("23", "温泉・更衣"), opt("24", "温泉"),
                opt("25", "镇守之森"), opt("27", "三妖精之家"), opt("36", "梦幻遗迹前"),
                opt("49", "梦幻遗迹"), opt("68", "大广场"),
            ),
            actionOptions = emptyList(),
            currentLocationId = 9,
            roomDirectory = emptyList(),
        )
        assertEquals("hakurei_surroundings", surroundings?.def?.id)

        // 4. 红魔馆：站在雾之湖(347)浏览馆内页
        val scarletInt = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 红魔馆 ——")),
            mapOptions = listOf(
                opt("347", "当前位置→[347]雾之湖"),
                opt("301", "正门"),
                opt("309", "大厅"),
                opt("310", "图书馆"),
                opt("313", "厨房"),
                opt("326", "蕾米莉亚私室"),
            ),
            actionOptions = emptyList(),
            currentLocationId = 347,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_scarlet_interior", scarletInt?.def?.id)

        // 5. 永远亭：站在竹林入口(447)浏览馆内页
        val eienteiInt = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 永远亭 ——")),
            mapOptions = listOf(
                opt("447", "当前位置→[447]竹林入口"),
                opt("401", "永远亭入口"),
                opt("404", "诊察室"),
                opt("414", "辉夜私室"),
            ),
            actionOptions = emptyList(),
            currentLocationId = 447,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_eientei_interior", eienteiInt?.def?.id)

        // 6. 白玉楼：站在中有之道(601)浏览白玉楼页
        val hakugyokurou = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 白玉楼 ——")),
            mapOptions = listOf(
                opt("601", "当前位置→[601]中有之道"),
                opt("620", "冥界之门"),
                opt("623", "幽幽子私室"),
                opt("629", "西行妖"),
            ),
            actionOptions = emptyList(),
            currentLocationId = 601,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_hakugyokurou_interior", hakugyokurou?.def?.id)

        // 7. 地灵殿：站在旧地狱街道(931)浏览馆内页
        val chireiden = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 地灵殿 ——")),
            mapOptions = listOf(
                opt("931", "当前位置→[931]大通り"),
                opt("904", "大广间"),
                opt("920", "书斋"),
                opt("926", "中庭"),
            ),
            actionOptions = emptyList(),
            currentLocationId = 931,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_chireiden_interior", chireiden?.def?.id)

        // 8. 绵月亭：站在月之都(1002)浏览亭内页
        val watatsuki = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 绵月亭 ——")),
            mapOptions = listOf(
                opt("1002", "当前位置→[1002]月之都"),
                opt("1020", "绵月亭门"),
                opt("1035", "中庭"),
                opt("1042", "依姬私室"),
            ),
            actionOptions = emptyList(),
            currentLocationId = 1002,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_watatsuki_interior", watatsuki?.def?.id)
    }

    @Test
    fun `registers all 34 unique maps and resolves all 9 new sub-maps accurately`() {
        assertEquals(34, IllustratedMapCatalog.ALL_MAPS.size)
        assertEquals(34, IllustratedMapCatalog.ALL_MAPS.map { it.id }.toSet().size)
        assertEquals(34, IllustratedMapCatalog.ALL_MAPS.map { it.assetPath }.toSet().size)

        val assetsRoot = java.io.File("src/main/assets")
        for (def in IllustratedMapCatalog.ALL_MAPS) {
            val file = java.io.File(assetsRoot, def.assetPath)
            assertTrue("Missing map asset: ${file.absolutePath}", file.isFile && file.length() > 10_000L)
        }

        // 1. 神灵庙（从命莲寺境内102浏览）
        val mausoleum = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 神灵庙 ——")),
            mapOptions = listOf(
                opt("102", "当前位置→[102]境内"),
                opt("123", "灵庙大门"), opt("126", "道场"), opt("128", "神子私室"), opt("131", "枯山水"),
            ),
            actionOptions = emptyList(),
            currentLocationId = 102,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_mausoleum_interior", mausoleum?.def?.id)

        // 2. 雾雨魔法店（从森林入口501浏览）
        val marisa = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 雾雨魔法店 ——")),
            mapOptions = listOf(
                opt("501", "当前位置→[501]森林入口"),
                opt("510", "雾雨魔法店"), opt("511", "居间"), opt("513", "研究部屋"),
            ),
            actionOptions = emptyList(),
            currentLocationId = 501,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_marisa_shop", marisa?.def?.id)

        // 3. 是非曲直厅（从中有之道601浏览）
        val ministry = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 是非曲直厅 ——")),
            mapOptions = listOf(
                opt("601", "当前位置→[601]中有之道"),
                opt("610", "正厅"), opt("612", "法庭"), opt("615", "映姬私室"),
            ),
            actionOptions = emptyList(),
            currentLocationId = 601,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_ministry_higan", ministry?.def?.id)

        // 4. 畜生界（从彼岸604浏览）
        val animal = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 畜生界 ——")),
            mapOptions = listOf(
                opt("604", "当前位置→[604]彼岸"),
                opt("640", "异界关所"), opt("641", "畜生大都会"), opt("642", "灵长园"),
            ),
            actionOptions = emptyList(),
            currentLocationId = 604,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_animal_realm", animal?.def?.id)

        // 5. 仙人屋敷（从玄武之泽703浏览）
        val kasen = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 仙人屋敷 ——")),
            mapOptions = listOf(
                opt("703", "当前位置→[703]玄武之泽"),
                opt("722", "道场"), opt("726", "居间"), opt("727", "华扇私室"), opt("729", "玄关"),
            ),
            actionOptions = emptyList(),
            currentLocationId = 703,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_kasen_manor", kasen?.def?.id)

        // 6. 妖怪之山·圣域（从山道701浏览）
        val sanctuary = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 圣域 ——")),
            mapOptions = listOf(
                opt("701", "当前位置→[701]树海道入口"),
                opt("736", "圣域入口"), opt("739", "秘天崖"), opt("759", "磐永神社本殿"),
            ),
            actionOptions = emptyList(),
            currentLocationId = 701,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_sanctuary_mt_foot", sanctuary?.def?.id)

        // 7. 天界·比那名居邸（从守矢神社811浏览）
        val heaven = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 天界 ——")),
            mapOptions = listOf(
                opt("811", "当前位置→[811]守矢神社境内"),
                opt("830", "玄云海"), opt("831", "比那名居邸前"), opt("840", "天子私室"),
            ),
            actionOptions = emptyList(),
            currentLocationId = 811,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_heaven_hinanawi", heaven?.def?.id)

        // 8. 虹龙洞（从山顶入口801浏览，含870..874）
        val rainbow = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 虹龙洞 ——")),
            mapOptions = listOf(
                opt("801", "当前位置→[801]山顶入口"),
                opt("855", "虹龙洞"), opt("861", "龙宅客厅"), opt("874", "大露台"),
            ),
            actionOptions = emptyList(),
            currentLocationId = 874,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_rainbow_dragon_cave", rainbow?.def?.id)
        assertTrue(rainbow!!.pins.first { it.spec.id == "rd_terrace" }.isCurrentRoom)

        // 9. 静寂海·纯狐邸与哆来咪宅（从月之都1002浏览）
        val junko = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 静寂海 ——")),
            mapOptions = listOf(
                opt("1002", "当前位置→[1002]月之都"),
                opt("1050", "哆来咪宅居间"), opt("1060", "纯狐邸玄关"), opt("1071", "纯狐私室"),
            ),
            actionOptions = emptyList(),
            currentLocationId = 1071,
            roomDirectory = emptyList(),
        )
        assertEquals("sub_junko_doremy", junko?.def?.id)
        assertTrue(junko!!.pins.first { it.spec.id == "jd_junko" }.isCurrentRoom)
    }

    @Test
    fun `resolveRoomName strips current location prefix and prefers concise pin name`() {
        val clean = IllustratedMapCatalog.resolveRoomName(
            roomId = 35,
            roomDirectory = emptyList(),
            allOptions = listOf(opt("35", "当前位置→[35]三妖精之家·地下室")),
            preferredMap = null,
        )
        assertEquals("地下室", clean)
    }

    @Test
    fun `returns null for unknown unillustrated region so placeholder activates`() {
        val unknown = IllustratedMapCatalog.resolve(
            mapLines = listOf(line("—— 未知异界 ——")),
            mapOptions = listOf(opt("9901", "虚空门"), opt("9902", "尽头")),
            actionOptions = emptyList(),
            currentLocationId = 9901,
            roomDirectory = emptyList(),
        )
        assertNull(unknown)
    }
}
