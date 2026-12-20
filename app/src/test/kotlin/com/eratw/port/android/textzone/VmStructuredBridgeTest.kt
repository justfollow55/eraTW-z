package com.eratw.port.android.textzone

import com.eratw.port.core.host.GraphicsBuffer
import com.eratw.port.core.host.SpritePool
import com.eratw.port.core.vars.VariableRegistry
import com.eratw.port.core.vars.VariableStore
import com.eratw.port.platform.image.SpriteBitmapSource
import com.eratw.port.render.canvas.SpriteCardKind
import com.eratw.port.render.canvas.VisibleSpriteCard
import com.eratw.port.render.canvas.VisibleSpriteLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VmStructuredBridgeTest {

    private fun buildTestStore(): VariableStore {
        val registry = VariableRegistry()
        // Populate minimal EraTW CSV name tables
        registry.csvTables[0].set(0, "Ｃ感觉")
        registry.csvTables[0].set(9, "亲密")
        registry.csvTables[0].set(42, "战斗能力")
        registry.csvTables[2].set(0, "处女")
        registry.csvTables[2].set(10, "胆怯")
        registry.csvTables[3].set(0, "快Ｃ")
        registry.csvTables[3].set(20, "好意")
        registry.csvTables[5].set(1, "快乐刻印")
        registry.csvTables[7].set(0, "体力")
        registry.csvTables[7].set(1, "气力")
        registry.csvTables[7].set(6, "精力")
        registry.csvTables[7].set(10, "情绪")
        registry.csvTables[7].set(11, "理性")
        registry.csvTables[7].set(15, "酒气")
        registry.csvTables[10].setName(8001, "鸟居")
        registry.csvTables[10].setName(8002, "境内")
        registry.csvTables[13].set(70, "时间停止")
        registry.csvTables[13].set(1042, "画像表示")
        registry.csvTables[13].set(1047, "立绘种类")
        registry.csvTables[15].set(2, "好感度")
        registry.csvTables[15].set(4, "信赖度")
        registry.csvTables[15].set(300, "现在位置")
        registry.csvTables[15].set(313, "睡眠")
        registry.csvTables[15].set(319, "同室")
        registry.csvTables[15].set(564, "使用中的替换画像")

        val store = VariableStore(registry)

        // Add 3 characters: 0=你(MASTER), 1=桑尼米尔克(same room, TARGET), 2=博丽灵梦(another room on same map)
        val master = store.characters.addBare()
        val sunny = store.characters.addBare()
        val reimu = store.characters.addBare()

        store.writeStr("NAME", longArrayOf(master.toLong()), "你")
        store.writeStr("CALLNAME", longArrayOf(master.toLong()), "你")
        store.writeInt("NO", longArrayOf(master.toLong()), 0L)
        store.writeInt("BASE", longArrayOf(master.toLong(), 0L), 1600L)
        store.writeInt("MAXBASE", longArrayOf(master.toLong(), 0L), 2000L)
        store.writeInt("BASE", longArrayOf(master.toLong(), 1L), 1200L)
        store.writeInt("MAXBASE", longArrayOf(master.toLong(), 1L), 2000L)
        store.writeInt("BASE", longArrayOf(master.toLong(), 6L), 908L)
        store.writeInt("MAXBASE", longArrayOf(master.toLong(), 6L), 1000L)
        store.writeInt("CFLAG", longArrayOf(master.toLong(), 300L), 1L)

        store.writeStr("NAME", longArrayOf(sunny.toLong()), "桑尼米尔克")
        store.writeStr("CALLNAME", longArrayOf(sunny.toLong()), "桑尼")
        store.writeInt("NO", longArrayOf(sunny.toLong()), 5L)
        store.writeInt("BASE", longArrayOf(sunny.toLong(), 0L), 1800L)
        store.writeInt("MAXBASE", longArrayOf(sunny.toLong(), 0L), 1800L)
        store.writeInt("BASE", longArrayOf(sunny.toLong(), 1L), 1500L)
        store.writeInt("MAXBASE", longArrayOf(sunny.toLong(), 1L), 1500L)
        store.writeInt("BASE", longArrayOf(sunny.toLong(), 11L), 1000L)
        store.writeInt("MAXBASE", longArrayOf(sunny.toLong(), 11L), 1000L)
        store.writeInt("CFLAG", longArrayOf(sunny.toLong(), 2L), 120L) // 好感度 E
        store.writeInt("CFLAG", longArrayOf(sunny.toLong(), 4L), 55L) // 信赖度 E
        store.writeInt("CFLAG", longArrayOf(sunny.toLong(), 300L), 1L) // 鸟居 (same room!)
        store.writeInt("CFLAG", longArrayOf(sunny.toLong(), 319L), 1L)
        store.writeInt("CFLAG", longArrayOf(sunny.toLong(), 564L), 1L) // 替换立绘 1
        store.writeInt("ABL", longArrayOf(sunny.toLong(), 9L), 3L) // 亲密 C
        store.writeInt("TALENT", longArrayOf(sunny.toLong(), 0L), 1L) // 处女
        store.writeInt("PALAM", longArrayOf(sunny.toLong(), 20L), 600L) // 好意 Lv2

        store.writeStr("NAME", longArrayOf(reimu.toLong()), "博丽 灵梦")
        store.writeStr("CALLNAME", longArrayOf(reimu.toLong()), "灵梦")
        store.writeInt("NO", longArrayOf(reimu.toLong()), 1L)
        store.writeInt("CFLAG", longArrayOf(reimu.toLong(), 300L), 2L) // 境内 (same main map, different room)

        store.writeInt("MASTER", longArrayOf(0L), 0L)
        store.writeInt("TARGET", longArrayOf(0L), sunny.toLong())
        store.writeInt("TARGET", longArrayOf(1L), sunny.toLong())
        store.writeInt("DAY", longArrayOf(0L), 1L)
        store.writeInt("DAY", longArrayOf(2L), 1L) // 春之月
        store.writeInt("DAY", longArrayOf(3L), 1L) // 1日
        store.writeInt("TIME", longArrayOf(0L), 690L) // 11时30分
        store.writeInt("MONEY", longArrayOf(0L), 5000L)
        store.writeInt("FLAG", longArrayOf(1042L), 6L) // 画像表示 ON
        store.writeInt("FLAG", longArrayOf(1047L), 0L) // 立绘模式

        // Register fallback standing sprites in SpritePool
        val pool = store.aux.slot<SpritePool>(SpriteBitmapSource.SLOT_SPRITE) { SpritePool() }
        val dummyCsvBuf = GraphicsBuffer(-1)
        pool.put(SpritePool.Sprite(name = "別立ち_服_通常_5", width = 180, height = 240, buffer = dummyCsvBuf))
        pool.put(SpritePool.Sprite(name = "立絵_服_通常_5", width = 180, height = 180, buffer = dummyCsvBuf))

        return store
    }

    @Test
    fun `VmStateExtractor reads characters gauges room occupancy and sprite IDs directly from VM`() {
        val store = buildTestStore()
        val snap = VmStateExtractor.capture(store, generation = 7L)

        assertNotNull(snap)
        snap!!
        assertTrue(snap.isInGameplay)
        assertEquals(7L, snap.generation)
        assertEquals("鸟居", snap.locationName)
        assertEquals("春之月 1日(一)", snap.dateLabel)
        assertEquals("11时30分", snap.timeLabel)
        assertEquals(5000L, snap.money)
        assertTrue(snap.portraitDisplayOn)
        assertFalse(snap.portraitUseFace)

        // Present characters: deterministic order (protagonist first, then ascending charIndex)
        assertEquals(2, snap.presentCharacters.size)
        val master = snap.presentCharacters[0]
        assertEquals("你", master.name)
        assertEquals(0, master.charIndex)
        assertTrue(master.isProtagonist)
        val sunny = snap.presentCharacters[1]
        assertEquals("桑尼米尔克", sunny.name)
        assertEquals("桑尼", sunny.callName)
        assertEquals(1, sunny.charIndex)
        assertEquals(5, sunny.charaNo)
        assertTrue(sunny.isCurrentTarget)
        assertEquals(120, sunny.favor)
        assertEquals("E", sunny.favorRank)
        assertEquals(55, sunny.trust)
        assertEquals("E", sunny.trustRank)
        assertEquals(1800, sunny.gauges["体力"]?.current)
        assertEquals("★★★★★", sunny.reasonText)
        assertEquals("別立ち_服_通常_5", sunny.fallbackSpriteResource)
        assertTrue(sunny.abilities.any { it.name == "好意Lv" && it.value == "2" })
        assertTrue(sunny.abilities.any { it.name == "亲密" && it.value == "3" && it.rank == "C" })
        assertTrue(sunny.traitGroups.flatMap { it.traits }.contains("处女"))

        // Room occupancy directory covers BOTH current room (鸟居: 桑尼) and other room (境内: 灵梦)
        assertEquals(2, snap.roomDirectory.size)
        assertEquals("鸟居", snap.roomDirectory[0].roomName)
        assertTrue(snap.roomDirectory[0].isCurrentRoom)
        assertEquals(listOf("桑尼"), snap.roomDirectory[0].occupants.map { it.callName })
        assertEquals("境内", snap.roomDirectory[1].roomName)
        assertFalse(snap.roomDirectory[1].isCurrentRoom)
        assertEquals(listOf("灵梦"), snap.roomDirectory[1].occupants.map { it.callName })
    }

    @Test
    fun `VmStatusMerger uses VM characters authoritatively and preserves screen-only hints`() {
        val store = buildTestStore()
        val vm = VmStateExtractor.capture(store, generation = 1L)
        val parsed = CharacterStatusSnapshot(
            weatherText = "气温8.3℃",
            cleanlinessText = "清洁度:高",
            fortune = 631,
            buffChips = listOf("可吃饭", "桑尼"),
            clothing = listOf(ClothingSlot("上半身", "连衣裙")),
        )

        val merged = VmStatusMerger.mergeWithScreenStatus(vm, parsed)
        assertTrue(merged.isVmAuthoritative)
        assertEquals("鸟居", merged.locationText)
        assertEquals("气温8.3℃", merged.weatherText)
        assertEquals("清洁度:高", merged.cleanlinessText)
        assertEquals(631, merged.fortune)
        assertEquals(listOf("可吃饭"), merged.buffChips) // character name filtered out
        assertEquals(1, merged.clothing.size)
        assertEquals(2, merged.characters.size)
        assertEquals("你", merged.characters[0].name)
        assertEquals("桑尼米尔克", merged.characters[1].name)
        assertEquals("桑尼", merged.characters[1].callName)
    }

    @Test
    fun `VmStateExtractor reads TFLAG 104 and per-character EQUIP clothing with resolver and CSV fallback`() {
        val store = buildTestStore()
        store.writeInt("TFLAG", longArrayOf(104L), 1L)
        store.writeInt("EQUIP", longArrayOf(0L, 1L), 5L) // master slot 1 (resolved via clothNameResolver)
        store.writeInt("EQUIP", longArrayOf(1L, 2L), 10L) // sunny slot 2 (falls back to #10)
        store.writeInt("EQUIP", longArrayOf(1L, 6L), 99L) // sunny slot 6 (falls back to #99)

        val snap = VmStateExtractor.capture(
            store = store,
            generation = 9L,
            clothNameResolver = { part, equipId, charIdx ->
                if (charIdx == 0 && part == 1 && equipId == 5) "羽织" else null
            },
        )
        assertNotNull(snap)
        snap!!
        assertEquals(1, snap.selectedTargetFlag)

        val master = snap.presentCharacters[0]
        val sunny = snap.presentCharacters[1]
        assertEquals(listOf(ClothingSlot("饰品", "羽织")), master.clothing)
        assertEquals(
            listOf(
                ClothingSlot("帽子", "#10"),
                ClothingSlot("下身内衣", "#99"),
            ),
            sunny.clothing,
        )

        val merged = VmStatusMerger.mergeWithScreenStatus(snap, CharacterStatusSnapshot())
        assertEquals(listOf(ClothingSlot("饰品", "羽织")), merged.characters[0].clothing)
        assertEquals(sunny.clothing, merged.characters[1].clothing)
        assertEquals(sunny.clothing, merged.clothing)
    }

    @Test
    fun `selectPortraitsForCharacter matches prefix callname exact ID and falls back to VM sprite`() {
        assertTrue(CharacterStatusParser.isSameCharacterName("桑尼米尔克", "桑尼"))
        assertTrue(CharacterStatusParser.isSameCharacterName("露娜切露德", "露娜"))
        assertFalse(CharacterStatusParser.isSameCharacterName("阿吽", "桑尼"))

        val aunnCard = VisibleSpriteCard(
            id = "aunn",
            widthPx = 180f,
            heightPx = 240f,
            layers = listOf(VisibleSpriteLayer("立絵_服_通常_121", widthPx = 180, heightPx = 240)),
            buttonValue = "1012",
            tooltip = "阿吽 ID:121",
            kind = SpriteCardKind.STANDING_PORTRAIT,
        )
        val sunnyCard = VisibleSpriteCard(
            id = "sunny",
            widthPx = 180f,
            heightPx = 240f,
            layers = listOf(VisibleSpriteLayer("別立ち_服_通常_5", widthPx = 180, heightPx = 240)),
            buttonValue = "1001",
            tooltip = "桑尼 ID:5",
            kind = SpriteCardKind.STANDING_PORTRAIT,
        )

        // Exact VM charIndex -> 1001 matches sunnyCard even with full name 桑尼米尔克
        val matched = selectPortraitsForCharacter(
            portraits = listOf(aunnCard, sunnyCard),
            activeCharName = "桑尼米尔克",
            activeCharIsProtagonist = false,
            activeCharButtonValue = null,
            activeCharCallName = "桑尼",
            activeCharIndex = 1,
            activeCharaNo = 5,
        )
        assertEquals(listOf(sunnyCard), matched)

        // Word-bounded ID check: ID:12 must NOT match ID:121!
        val fallback = VisibleSpriteCard(
            id = "vm_fallback",
            widthPx = 180f,
            heightPx = 240f,
            layers = listOf(VisibleSpriteLayer("立絵_服_通常_12", widthPx = 180, heightPx = 240)),
            tooltip = "露米娅 ID:12",
            kind = SpriteCardKind.STANDING_PORTRAIT,
        )
        val byNoFallback = selectPortraitsForCharacter(
            portraits = listOf(aunnCard),
            activeCharName = "露米娅",
            activeCharIsProtagonist = false,
            activeCharButtonValue = null,
            activeCharCallName = "露米娅",
            activeCharIndex = 9,
            activeCharaNo = 12,
            fallbackCard = fallback,
        )
        assertEquals(listOf(fallback), byNoFallback)

        // Respects portraitDisplayOn == false
        val hidden = selectPortraitsForCharacter(
            portraits = listOf(sunnyCard),
            activeCharName = "桑尼米尔克",
            activeCharIsProtagonist = false,
            activeCharButtonValue = "1001",
            fallbackCard = fallback,
            portraitDisplayOn = false,
        )
        assertTrue(hidden.isEmpty())
    }

    @Test
    fun `resolveFallbackSprite respects altSlot and face preference`() {
        val pool = SpritePool()
        val buf = GraphicsBuffer(-1)
        pool.put(SpritePool.Sprite("立絵_服_通常_1", 180, 180, buf))
        pool.put(SpritePool.Sprite("別立ち2_服_通常_1", 200, 260, buf))
        pool.put(SpritePool.Sprite("顔絵_服_通常_1", 180, 180, buf))

        assertEquals("別立ち2_服_通常_1", VmStateExtractor.resolveFallbackSprite(pool, 1, altSlot = 2, preferFace = false)?.name)
        assertEquals("顔絵_服_通常_1", VmStateExtractor.resolveFallbackSprite(pool, 1, altSlot = 0, preferFace = true)?.name)
        assertNull(VmStateExtractor.resolveFallbackSprite(pool, 999, altSlot = 0, preferFace = false))
    }
}
