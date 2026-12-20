package com.eratw.port.core.code

import com.eratw.port.bench.PhaseBench
import com.eratw.port.core.expr.Value
import com.eratw.port.core.fn.*
import com.eratw.port.core.save.TextWorkload
import com.eratw.port.core.vars.*
import kotlin.random.Random
import kotlin.test.*

class DifferentialTest {
    @Test fun recursiveAndExceptionalFrames() {
        val rng = Random(23)
        repeat(120) { case ->
            val depth = rng.nextInt(1, 22)
            val increment = rng.nextLong(-10000, 10000)
            val image = recursive(depth, increment)
            val limit = if (case % 2 == 0) rng.nextLong(2, depth * 6L + 2) else 1000L
            fun evaluate(on: Boolean): List<Any?> {
                val vm = VirtualMachine(image, config = VmConfig(maxStepsPerRun = limit))
                vm.fusionEnabled = on
                val call = runCatching { vm.run() }
                if (limit == 1000L) assertEquals(depth * increment, call.getOrThrow())
                else assertIs<StepLimitExceeded>(call.exceptionOrNull())
                return listOf(call.getOrNull(), call.exceptionOrNull()?.message, vm.executedSteps,
                    vm.lastPc, vm.funcStackAtThrow()?.toList())
            }
            assertEquals(evaluate(false), evaluate(true), "seed=23 case=$case")
        }
    }

    @Test fun escapedAliasesAndRollback() {
        val rng = Random(2301)
        val spec = DimSpec("VAR_A", false, intArrayOf(8))
        val local = DynamicIntUserVar(spec, spec.toVarDef(0, false, 0))
        val pool = StringTable()
        val escaped = ArrayList<Pair<RefUserVar, LongArray>>()
        fun enter(depth: Int) {
            local.scopeIn()
            val expected = LongArray(8)
            try {
                val ref = RefUserVar(spec, local.def, pool)
                ref.bindInt(local.rawArray() as LongArray)
                repeat(16) {
                    val i = rng.nextInt(8)
                    expected[i] = rng.nextLong()
                    if (rng.nextBoolean()) ref.writeInt(0, i, expected[i]) else local.writeInt(0, i, expected[i])
                }
                escaped.add(ref to expected)
                if (depth > 0) enter(depth - 1) else error("sample")
            } finally {
                for (i in expected.indices) assertEquals(expected[i], local.readInt(0, i))
                local.scopeOut()
            }
        }
        repeat(60) {
            assertFailsWith<IllegalStateException> { enter(rng.nextInt(1, 16)) }
            assertNull(local.rawArray())
        }
        for ((ref, model) in escaped) for (i in model.indices) assertEquals(model[i], ref.readInt(0, i))
    }

    @Test fun markupTablesAndSave() {
        val random = Random(2302)
        val work = TableWorkload()
        val ctx = work.ctx
        val characters = "sampleΩ&<>'\"\n"
        val tag = Regex("<[^<]*>")
        val map = linkedMapOf<String, String>()
        fun invoke(name: String, vararg args: String) =
            ctx.callFunction(name, listOf(Value.StrV("VAR_A")) + args.map { Value.StrV(it) })
        invoke("MAP_CREATE")
        repeat(160) {
            val s = buildString { repeat(random.nextInt(80)) { append(characters.random(random)) } }
            fun plain(raw: String) = (ctx.callFunction("HTML_TOPLAINTEXT", listOf(Value.StrV(raw))) as Value.StrV).v
            assertEquals(s, plain(htmlEscape(s)))
            val raw = s.replace('&', ' ')
            assertEquals(tag.replace(raw, ""), plain(raw))
            val key = "VAR_${random.nextInt(40)}"
            val value = "sample${random.nextInt(5)}"
            map[key] = value
            invoke("MAP_SET", key, value)
            assertEquals(map.filterValues { it == value }.keys.joinToString(","),
                (invoke("MAP_FINDKEY", value, "val_eq") as Value.StrV).v)
            val threshold = random.nextInt(-10, 2060)
            val n = work.call("DT_SELECT", work.table, Value.StrV("COL_A >= $threshold"),
                Value.StrV(if (it % 2 == 0) "COL_A ASC" else "COL_A DESC"))
            assertEquals(Value.IntV((2048 - threshold.coerceIn(0, 2048)).toLong()), n)
        }
        with(TextWorkload()) {
            val decoded = decode(encode())
            repeat(3) {
                val rows = decoded.characters.shuffled(random).take(random.nextInt(150, 201))
                val data = com.eratw.port.core.data.save.SaveData(decoded.fileType, random.nextLong(), 2, "sample", rows)
                val newline = if (random.nextBoolean()) "\r\n" else "\n"
                val bytes = encode(data, newline)
                assertContentEquals(bytes, encode(decode(bytes), newline))
            }
        }
    }

    companion object {
        private fun recursive(depth: Int, increment: Long) = CodeBuilder().apply {
            declareFunction("FUNC_1", 0, 0, 2)
            emit(Opcode._SET_INT, 0, constant(depth.toLong()))
            emit(Opcode._CALL, 1, 1, 1)
            emit(Opcode._RET, 1)
            declareFunction("FUNC_2", here(), 1, 4)
            emit(Opcode._SET_INT, 1, constant(1))
            emit(Opcode._LT, 2, 0, 1)
            emit(Opcode._JUMP_IF_TRUE, 2, 5)
            emit(Opcode._SUB, 0, 0, 1)
            emit(Opcode._CALL, 1, 1, 3)
            emit(Opcode._SET_INT, 1, constant(increment))
            emit(Opcode._ADD, 3, 3, 1)
            emit(Opcode._RET, 3)
            emit(Opcode._RET, 0)
        }.build(0)

        @JvmStatic fun main(args: Array<String>) {
            val vm = VirtualMachine(recursive(16, -17))
            if ("--default" in args) {
                PhaseBench.measure("T26.default", 12000) { vm.run() }
                return
            }
            for (on in listOf(false, true)) {
                vm.fusionEnabled = on
                PhaseBench.measure("T23.$on", 6000) { vm.run() }
            }
        }
    }
}
