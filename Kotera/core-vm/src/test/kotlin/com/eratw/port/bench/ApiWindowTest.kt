package com.eratw.port.bench

import com.eratw.port.core.mod.HookPipeline
import com.eratw.port.core.patch.DeclaredHook
import com.eratw.port.core.patch.HookDeclaration
import com.eratw.port.core.patch.HookPhase
import com.eratw.port.modapi.HookResult
import com.eratw.port.modapi.ModManifest
import com.eratw.port.modapi.WriteGrantDecl
import com.eratw.port.render.api.*
import kotlin.test.*

class ApiWindowTest {
    @Test fun orderDuplicatesAndUnregister() {
        val text = ScreenManifestCodec.encode(sample())
        assertEquals(text, ScreenManifestCodec.encode(ScreenManifestCodec.decode(text)))
        assertEquals(2, assertFailsWith<ScreenManifestFormatException> {
            ScreenManifestCodec.decode(text.replaceFirst("\n", "\n\n"))
        }.lineNumber)
        val grants = listOf(WriteGrantDecl("VAR_A"), WriteGrantDecl("VAR_A"))
        assertFailsWith<IllegalArgumentException> { ModManifest("sample", writeGrants = grants) }
        val pipeline = hooks()
        val order = mutableListOf<Int>()
        var unbind: () -> Unit = {}
        pipeline.bind("FUNC_1", com.eratw.port.modapi.HookPhase.PREFIX, "sample") {
            order.add(1)
            unbind()
            HookResult.Continue
        }
        val registration = pipeline.bind("FUNC_1", com.eratw.port.modapi.HookPhase.POSTFIX, "sample") {
            order.add(3)
            HookResult.Continue
        }
        unbind = { registration.unregister() }
        repeat(2) { pipeline.dispatch("FUNC_1", emptyArray()) { order.add(2); null } }
        assertEquals(listOf(1, 2, 3, 1, 2), order)
    }

    companion object {
        private fun hooks() = HookPipeline.of(listOf(
            DeclaredHook("sample", HookDeclaration("FUNC_1", HookPhase.PREFIX)),
            DeclaredHook("sample", HookDeclaration("FUNC_1", HookPhase.POSTFIX)),
        ))

        private fun sample() = PackageScreenManifest("sample", List(16) {
            RenderDecl("sample$it", ScreenMatch("FUNC_$it"), List(4) { index ->
                FragmentClaimDecl(FragmentRole.STATUS, instance = index)
            })
        })

        @JvmStatic fun main(args: Array<String>) {
            val manifest = sample()
            PhaseBench.measure("T22.render", 400) {
                ScreenManifestCodec.decode(ScreenManifestCodec.encode(manifest)).screens.size.toLong()
            }
            val grants = List(100) { WriteGrantDecl("VAR_$it") }
            PhaseBench.measure("T22.declare", 3000) { ModManifest("sample", writeGrants = grants).writeGrants.size.toLong() }
            val pipeline = hooks()
            for (phase in com.eratw.port.modapi.HookPhase.entries)
                pipeline.bind("FUNC_1", phase, "sample") { HookResult.Continue }
            PhaseBench.measure("T22.hook", 30000) {
                if (pipeline.dispatch("FUNC_1", emptyArray()) { null }.originalRan) 1L else 0L
            }
        }
    }
}
