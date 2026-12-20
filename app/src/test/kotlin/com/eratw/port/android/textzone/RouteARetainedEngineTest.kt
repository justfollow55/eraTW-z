package com.eratw.port.android.textzone

import com.eratw.port.android.stmtEntryBudgetFor
import com.eratw.port.core.host.GraphicsBuffer
import com.eratw.port.core.host.SpritePool
import com.eratw.port.core.vars.VariableRegistry
import com.eratw.port.core.vars.VariableStore
import com.eratw.port.modapi.ModCallArg
import com.eratw.port.modapi.ModValue
import com.eratw.port.render.canvas.SpriteCardKind
import com.eratw.port.render.canvas.VisibleSpriteCard
import com.eratw.port.render.canvas.VisibleSpriteLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteARetainedEngineTest {

    private fun makeStoreWithThreeChars(): VariableStore {
        val store = VariableStore(VariableRegistry())
        repeat(3) { store.characters.addBare() }
        store.writeStr("NAME", longArrayOf(0L), "你")
        store.writeStr("NAME", longArrayOf(1L), "博丽 灵梦")
        store.writeStr("NAME", longArrayOf(2L), "雾雨 魔理沙")
        return store
    }

    @Test
    fun `VmMutationQueue coalesces per dimension and drains into VariableStore`() {
        val store = makeStoreWithThreeChars()
        val queue = VmMutationQueue()
        assertTrue(queue.isEmpty())

        val v1 = queue.enqueue(VmMutation.SetTarget(1))
        val v2 = queue.enqueue(VmMutation.SetTarget(2)) // coalesces TARGET:0
        val v3 = queue.enqueue(VmMutation.SetFlag(VmMutationQueue.FLAG_IMAGE_DISPLAY, 0L))
        val v4 = queue.enqueue(VmMutation.SetFlag(VmMutationQueue.FLAG_PORTRAIT_KIND, 1L))
        val v5 = queue.enqueue(VmMutation.SetCharaFlag(2, VmMutationQueue.CFLAG_ALT_PORTRAIT, 1L))

        assertTrue(v5 > v4 && v4 > v3 && v3 > v2 && v2 > v1)
        assertEquals(4, queue.snapshotPending().size)

        val applied = queue.drainInto(store)
        assertEquals(4, applied)
        assertTrue(queue.isEmpty())

        assertEquals(2L, store.readInt("TARGET", longArrayOf(0L)))
        assertEquals(2L, store.readInt("TFLAG", longArrayOf(104L)))
        assertEquals(0L, store.readInt("FLAG", longArrayOf(VmMutationQueue.FLAG_IMAGE_DISPLAY.toLong())))
        assertEquals(1L, store.readInt("FLAG", longArrayOf(VmMutationQueue.FLAG_PORTRAIT_KIND.toLong())))
        assertEquals(1L, store.readInt("CFLAG", longArrayOf(2L, VmMutationQueue.CFLAG_ALT_PORTRAIT.toLong())))
    }

    @Test
    fun `VmMutationQueue applyOptimistic reorders target and resolves GPU paper-doll layers at 0ms`() {
        val buf = GraphicsBuffer(-1)
        val pool = SpritePool().apply {
            put(SpritePool.Sprite("立絵_服_通常_1", 180, 360, buf))
            put(SpritePool.Sprite("顔絵_服_通常_1", 180, 180, buf))
            put(SpritePool.Sprite("顔絵_服_笑顔_2", 180, 180, buf))
            put(SpritePool.Sprite("別顔_服_笑顔_2", 180, 180, buf))
            put(SpritePool.Sprite("別顔_照れ_2", 180, 180, buf))
            put(SpritePool.Sprite("別顔_ハート_2", 180, 180, buf))
        }
        val base = VmStructuredSnapshot(
            generation = 10L,
            isInGameplay = true,
            masterIndex = 0,
            targetIndex = 1,
            dayTotal = 1L,
            season = 1,
            dayOfMonth = 1,
            timeMinutes = 600,
            dateLabel = "春之月 1日",
            timeLabel = "10时00分",
            money = 5000L,
            timeStopped = false,
            locationId = 1,
            locationName = "博丽神社",
            portraitDisplayOn = true,
            portraitUseFace = false,
            presentCharacters = listOf(
                VmCharacterRecord(
                    charIndex = 1,
                    charaNo = 1,
                    name = "博丽 灵梦",
                    callName = "灵梦",
                    isProtagonist = false,
                    isCurrentTarget = true,
                    locationId = 1,
                    isSleeping = false,
                    isUfufu = false,
                    isAngry = false,
                    favor = 100,
                    favorRank = "E",
                    trust = 50,
                    trustRank = "E",
                    gauges = emptyMap(),
                    moodText = null,
                    reasonText = null,
                    angerText = null,
                    abilities = emptyList(),
                    traitGroups = emptyList(),
                    statusTags = emptyList(),
                    fallbackSpriteResource = "立絵_服_通常_1",
                    fallbackSpriteWidth = 180,
                    fallbackSpriteHeight = 360,
                    fallbackSpriteIsFace = false,
                ),
                VmCharacterRecord(
                    charIndex = 2,
                    charaNo = 2,
                    name = "雾雨 魔理沙",
                    callName = "魔理沙",
                    isProtagonist = false,
                    isCurrentTarget = false,
                    locationId = 1,
                    isSleeping = false,
                    isUfufu = false,
                    isAngry = false,
                    favor = 1500,
                    favorRank = "B",
                    trust = 800,
                    trustRank = "C",
                    gauges = emptyMap(),
                    moodText = "♥♥♥♥",
                    moodValue = 850,
                    reasonText = null,
                    angerText = null,
                    abilities = emptyList(),
                    traitGroups = emptyList(),
                    statusTags = listOf("发情"),
                    maxAltPortraitSlot = 1,
                    fallbackSpriteResource = "立絵_服_通常_2",
                    fallbackSpriteWidth = 180,
                    fallbackSpriteHeight = 360,
                    fallbackSpriteIsFace = false,
                ),
            ),
            roomDirectory = emptyList(),
        )

        val queue = VmMutationQueue()
        queue.enqueue(VmMutation.SetTarget(2))
        queue.enqueue(VmMutation.SetFlag(VmMutationQueue.FLAG_PORTRAIT_KIND, 1L))
        queue.enqueue(VmMutation.SetCharaFlag(2, VmMutationQueue.CFLAG_ALT_PORTRAIT, 1L))

        val projected = queue.applyOptimistic(base, pool)
        assertNotNull(projected)
        assertEquals(2, projected!!.targetIndex)
        assertEquals(2, projected.selectedTargetFlag)
        assertTrue(projected.portraitUseFace)

        // Character ordering stays deterministic (no list jump on target switch)
        assertEquals(listOf(1, 2), projected.presentCharacters.map { it.charIndex })
        val target = projected.presentCharacters[1]
        assertEquals(2, target.charIndex)
        assertTrue(target.isCurrentTarget)
        assertFalse(projected.presentCharacters[0].isCurrentTarget)
        assertEquals(1, target.altPortraitSlot)
        assertTrue(target.fallbackSpriteIsFace)
        assertEquals("別顔_服_笑顔_2", target.fallbackSpriteResource)
        assertEquals(
            listOf("別顔_服_笑顔_2", "別顔_照れ_2", "別顔_ハート_2"),
            target.fallbackSpriteLayers.map { it.resource },
        )

        // Verify buildVmFallbackPortraitCard emits multi-layer GPU card
        val inspected = VmStatusMerger.mergeWithScreenStatus(projected, CharacterStatusSnapshot()).characters[1]
        val gpuCard = buildVmFallbackPortraitCard(inspected)
        assertNotNull(gpuCard)
        assertEquals(SpriteCardKind.FACE_PORTRAIT, gpuCard!!.kind)
        assertEquals(3, gpuCard.layers.size)

        // Verify preferFallbackCard overrides stale standing canvas card immediately
        val staleCanvasCard = VisibleSpriteCard(
            id = "old_canvas_card",
            widthPx = 180f,
            heightPx = 360f,
            layers = listOf(VisibleSpriteLayer(resource = "立絵_服_通常_2", widthPx = 180, heightPx = 360)),
            buttonValue = "1002",
            tooltip = "魔理沙 ID:2",
            kind = SpriteCardKind.STANDING_PORTRAIT,
        )
        val picked = selectPortraitsForCharacter(
            portraits = listOf(staleCanvasCard),
            activeCharName = inspected.name,
            activeCharIsProtagonist = false,
            activeCharButtonValue = "1002",
            activeCharCallName = inspected.callName,
            activeCharIndex = 2,
            activeCharaNo = 2,
            fallbackCard = gpuCard,
            portraitDisplayOn = true,
            preferFallbackCard = true,
        )
        assertEquals(1, picked.size)
        assertEquals(gpuCard.id, picked.first().id)
    }

    @Test
    fun `InputTransactionState blocks rapid double taps and unlocks on waitGeneration advance or timeout`() {
        var tx = InputTransactionState.IDLE
        assertTrue(tx.canAccept(currentWaitGen = 5L, isAwaiting = true, nowMs = 1_000L))
        assertFalse(tx.canAccept(currentWaitGen = 5L, isAwaiting = false, nowMs = 1_000L))

        tx = tx.markSubmitted(waitGen = 5L, optionValue = "300", nowMs = 1_000L)
        assertTrue(tx.isStillLocked(currentWaitGen = 5L, isAwaiting = true, nowMs = 1_050L))
        assertFalse(tx.canAccept(currentWaitGen = 5L, isAwaiting = true, nowMs = 1_050L))
        assertEquals("300", tx.inFlightOptionValue)

        // Even while waitGen increments, stay locked if VM is not yet awaiting
        assertTrue(tx.isStillLocked(currentWaitGen = 6L, isAwaiting = false, nowMs = 1_200L))

        // Once next waitGeneration reaches awaiting state, unlock immediately
        assertFalse(tx.isStillLocked(currentWaitGen = 6L, isAwaiting = true, nowMs = 1_250L))
        val reconciled = tx.reconcile(currentWaitGen = 6L, isAwaiting = true, nowMs = 1_250L)
        assertEquals(InputTransactionState.IDLE, reconciled)
        assertTrue(reconciled.canAccept(currentWaitGen = 6L, isAwaiting = true, nowMs = 1_250L))

        // Watchdog unlocks after SAFETY_TIMEOUT_MS if script never advances waitGen
        val stuck = InputTransactionState.IDLE.markSubmitted(waitGen = 10L, optionValue = "999", nowMs = 2_000L)
        assertFalse(stuck.shouldShowBusyIndicator(currentWaitGen = 10L, isAwaiting = true, nowMs = 2_279L))
        assertTrue(stuck.shouldShowBusyIndicator(currentWaitGen = 10L, isAwaiting = true, nowMs = 2_280L))
        assertTrue(stuck.isStillLocked(currentWaitGen = 10L, isAwaiting = true, nowMs = 3_799L))
        assertFalse(stuck.isStillLocked(currentWaitGen = 10L, isAwaiting = true, nowMs = 3_800L))
        assertFalse(stuck.shouldShowBusyIndicator(currentWaitGen = 10L, isAwaiting = true, nowMs = 3_800L))
    }

    @Test
    fun `TurnHotspotProfiler ranks nested functions and clears on flush`() {
        val profiler = TurnHotspotProfiler()
        profiler.onEnter("SHOW_STATUS", nowNs = 0L)
        profiler.onEnter("INFO_CLOCK_IMAGE", nowNs = 1_000_000L)
        profiler.onExit("INFO_CLOCK_IMAGE", nowNs = 4_500_000L) // 3.5ms
        profiler.onExit("SHOW_STATUS", nowNs = 12_000_000L) // 12.0ms
        profiler.onEnter("CHARA_MOVEMENT", nowNs = 13_000_000L)
        profiler.onExit("CHARA_MOVEMENT", nowNs = 20_000_000L) // 7.0ms

        val summary = profiler.flushTurnSummary(topN = 3)
        assertNotNull(summary)
        assertTrue(summary!!.startsWith("SHOW_STATUS=12.0ms(1) | CHARA_MOVEMENT=7.0ms(1) | INFO_CLOCK_IMAGE=3.5ms(1)"))
        assertNull(profiler.flushTurnSummary())
    }

    @Test
    fun `RouteAHookController drains queue on prefix and respects headlessBypassActive switch`() {
        val store = makeStoreWithThreeChars()
        val queue = VmMutationQueue()
        queue.enqueue(VmMutation.SetTarget(2))

        var headless = true
        val controller = RouteAHookController(
            mutationQueue = queue,
            headlessBypassActive = { headless },
            profilingEnabled = { true },
            headlessSkipKeys = setOf("PURE_PRINT_STUB"),
        )
        val pipeline = controller.install(store)

        // 1. Prefix on USERCOM drains pending TARGET mutation into VariableStore
        var usercomOriginalRan = false
        val usercomOutcome = pipeline.dispatch("USERCOM", emptyArray()) {
            usercomOriginalRan = true
            null
        }
        assertTrue(usercomOriginalRan)
        assertTrue(usercomOutcome.originalRan)
        assertEquals(2L, store.readInt("TARGET", longArrayOf(0L)))
        assertTrue(queue.isEmpty())

        // 2. Headless bypass ON -> PURE_PRINT_STUB skips original body cleanly
        var printOriginalRan = false
        val skipOutcome = pipeline.dispatch("PURE_PRINT_STUB", emptyArray()) {
            printOriginalRan = true
            null
        }
        assertFalse(printOriginalRan)
        assertFalse(skipOutcome.originalRan)

        // 3. Switch to raw canvas (headless OFF) -> PURE_PRINT_STUB runs original untouched
        headless = false
        val passthroughOutcome = pipeline.dispatch("PURE_PRINT_STUB", emptyArray()) {
            printOriginalRan = true
            null
        }
        assertTrue(printOriginalRan)
        assertTrue(passthroughOutcome.originalRan)

        controller.uninstall(store)
    }

    @Test
    fun `Phase 2 native replacer for MOVEMENT skip matches ERB semantics across all branches`() {
        val store = makeStoreWithThreeChars()
        store.writeInt("TALENT", longArrayOf(1L, 189L), 1L) // char 1: TALENT:189 -> 1
        store.writeInt("CFLAG", longArrayOf(2L, 360L), 1L) // char 2: CFLAG:360 -> 1
        store.characters.addBare() // char 3: clean -> 0
        store.characters.addBare() // char 4: matches FLAG:998 -> fallback to ERB
        store.writeInt("FLAG", longArrayOf(998L), 4L)

        val controller = RouteAHookController(
            mutationQueue = VmMutationQueue(),
            headlessBypassActive = { true },
        )
        val pipeline = controller.install(store)

        val r1 = pipeline.dispatch("MOVEMENTスキップ判定", arrayOf(ModCallArg(intValue = 1L))) { ModValue.IntValue(99L) }
        assertFalse(r1.originalRan)
        assertEquals(ModValue.IntValue(1L), r1.returnValue)

        val r2 = pipeline.dispatch("MOVEMENTスキップ判定", arrayOf(ModCallArg(intValue = 2L))) { ModValue.IntValue(99L) }
        assertFalse(r2.originalRan)
        assertEquals(ModValue.IntValue(1L), r2.returnValue)

        val r3 = pipeline.dispatch("MOVEMENTスキップ判定", arrayOf(ModCallArg(intValue = 3L))) { ModValue.IntValue(99L) }
        assertFalse(r3.originalRan)
        assertEquals(ModValue.IntValue(0L), r3.returnValue)

        // Rare FLAG:998 == cid case delegates safely to original ERB
        val r4 = pipeline.dispatch("MOVEMENTスキップ判定", arrayOf(ModCallArg(intValue = 4L))) { ModValue.IntValue(1L) }
        assertTrue(r4.originalRan)
        assertEquals(ModValue.IntValue(1L), r4.returnValue)

        // Verify all 7 default headless pure-print keys skip in TextZone and pass through on Canvas
        for (printKey in RouteAHookController.DEFAULT_HEADLESS_PRINT_SKIP_KEYS) {
            val skipped = pipeline.dispatch(printKey, emptyArray()) { ModValue.IntValue(0L) }
            assertFalse("Expected $printKey to skip in headless mode", skipped.originalRan)
        }

        controller.uninstall(store)
    }

    @Test
    fun `CodeCacheReleasePolicy scales up to 1M statement entries on high-RAM devices`() {
        assertEquals(1 shl 17, stmtEntryBudgetFor(256L))
        assertEquals(1 shl 18, stmtEntryBudgetFor(512L))
        assertEquals(1 shl 19, stmtEntryBudgetFor(768L))
        assertEquals(1 shl 20, stmtEntryBudgetFor(1024L))
        assertEquals(1 shl 20, stmtEntryBudgetFor(2048L))
    }

    @Test
    fun `AutoAdvancePolicy computes reading delay and stops on choices or FORCEWAIT`() {
        assertNull(AutoAdvancePolicy.computeDelayMs(false, false, true, true, false, 0, 10))
        assertNull(AutoAdvancePolicy.computeDelayMs(true, true, true, true, false, 0, 10))
        assertNull(AutoAdvancePolicy.computeDelayMs(true, false, false, true, false, 0, 10))
        assertNull(AutoAdvancePolicy.computeDelayMs(true, false, true, false, false, 0, 10))
        assertNull(AutoAdvancePolicy.computeDelayMs(true, false, true, true, true, 0, 10))
        assertNull(AutoAdvancePolicy.computeDelayMs(true, false, true, true, false, 2, 10))

        assertEquals(
            AutoAdvancePolicy.MIN_DELAY_MS,
            AutoAdvancePolicy.computeDelayMs(true, false, true, true, false, 0, 0),
        )
        assertEquals(
            AutoAdvancePolicy.MIN_DELAY_MS + 20 * AutoAdvancePolicy.MS_PER_CHAR,
            AutoAdvancePolicy.computeDelayMs(true, false, true, true, false, 0, 20),
        )
        assertEquals(
            AutoAdvancePolicy.MAX_DELAY_MS,
            AutoAdvancePolicy.computeDelayMs(true, false, true, true, false, 0, 500),
        )
    }
}
