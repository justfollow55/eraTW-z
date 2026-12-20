package com.eratw.port.bench

import com.eratw.port.core.code.*
import com.eratw.port.core.compile.CompilerWorkload
import com.eratw.port.core.fn.HtmlWorkload
import com.eratw.port.core.fn.TableWorkload
import com.eratw.port.core.image.WebpWorkload
import com.eratw.port.core.save.TextWorkload
import com.eratw.port.core.data.save.SaveData
import com.eratw.port.core.data.save.SaveFormat
import com.eratw.port.core.expr.IntLiteral
import com.eratw.port.core.expr.OperandType
import com.eratw.port.core.expr.OperatorCode
import com.eratw.port.core.expr.VarRef
import com.eratw.port.core.sem.ExecContext
import com.eratw.port.core.sem.StatementExecutor
import com.eratw.port.core.stmt.AssignStmt
import com.eratw.port.core.stmt.SpSetArrayArgument
import com.eratw.port.core.expr.LangCodec
import com.eratw.port.core.expr.Value
import com.eratw.port.core.fn.SaveFileKind
import com.eratw.port.core.fn.sampleContext
import com.eratw.port.core.host.GraphicsBuffer
import com.eratw.port.core.host.LineBufferConsoleSink
import com.eratw.port.core.loader.BootMetadata
import com.eratw.port.core.loader.sampleMetadata
import com.eratw.port.core.mod.FunctionHookWiring
import com.eratw.port.core.mod.HookPipeline
import com.eratw.port.core.patch.DeclaredHook
import com.eratw.port.core.patch.HookDeclaration
import com.eratw.port.core.patch.HookPhase
import com.eratw.port.core.proc.FuncMeta
import com.eratw.port.core.proc.FunctionTable
import com.eratw.port.core.proc.ProcessRuntime
import com.eratw.port.core.vars.DimSpec
import com.eratw.port.core.vars.DynamicIntUserVar
import com.eratw.port.core.vars.VariableStore
import com.eratw.port.modapi.HookResult
import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.nio.ByteBuffer
import kotlin.test.Test

/** 将同一份测试类分别配上基线和当前主类即可对照。异步吞吐见下游 AsyncBurstTest。 */
class EngineMicroBenchTest {
    private var enforceBudget = true
    @Volatile private var checksum = 0L

    // 五轮中位数，只约束当前线程的分配，绝不以墙钟时间作为 CI 门槛。
    private inline fun measure(label: String, count: Int, budget: Int, op: (Int) -> Long) {
        val bean = ManagementFactory.getThreadMXBean() as? ThreadMXBean
        val track = bean != null && bean.isThreadAllocatedMemorySupported
        if (track && !bean!!.isThreadAllocatedMemoryEnabled) bean.isThreadAllocatedMemoryEnabled = true
        val id = Thread.currentThread().id
        val elapsed = LongArray(5)
        val allocated = LongArray(5)
        for (round in -3..4) {
            var sum = 0L
            val bytes = if (track) bean!!.getThreadAllocatedBytes(id) else 0L
            val start = System.nanoTime()
            repeat(count) { sum += op(it) }
            val duration = System.nanoTime() - start
            val delta = if (track) bean!!.getThreadAllocatedBytes(id) - bytes else -1L
            checksum = sum
            if (round >= 0) {
                elapsed[round] = duration
                allocated[round] = delta
            }
        }
        elapsed.sort()
        allocated.sort()
        val perOp = if (track) allocated[2].toDouble() / count else Double.NaN
        println("$label ${elapsed[2].toDouble() / count} ns/op $perOp B/op ${perOp * 1000} B/1000 ops checksum=$checksum")
        if (enforceBudget && track) check(perOp <= budget) { "$label $perOp B/op > $budget" }
    }

    @Test fun dynamicScope() {
        val spec = DimSpec("VAR_A", false, intArrayOf(256), defaultsInt = longArrayOf(7))
        val v = DynamicIntUserVar(spec, spec.toVarDef(0, false, 0))
        measure("T1", 20_000, 64) { i ->
            v.scopeIn()
            v.writeInt(0, 5, i.toLong())
            val result = v.readInt(0, 0) + v.readInt(0, 5)
            v.scopeOut()
            result
        }
    }

    @Test fun pageJumps() {
        val size = 1800 * 2048
        val data = ByteBuffer.allocate(size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        repeat(1800) { data.putInt(it * 8192, it) }
        val src = MappedCodeSource(data, size)
        measure("T2", 5400, 128) { i -> src.page(i % 1800)[0].toLong() }
    }

    @Test fun dispatch() {
        val vm = arithmeticVm()
        measure("T3", 12_000, 256) { vm.run() }
    }

    @Test fun assignment() {
        val eval = sampleContext()
        val ctx = ExecContext(eval.store, eval)
        val executor = StatementExecutor()
        val dest = VarRef("RESULT", listOf(IntLiteral(0L)), operandType = OperandType.INT)
        val values = SpSetArrayArgument(dest, List(8) { IntLiteral(1000L + it) })
        val stmt = AssignStmt(dest, OperatorCode.ASSIGNMENT, values, 1, "sample")
        val last = longArrayOf(7)
        measure("T3-set", 10_000, 380) {
            executor.execute(stmt, ctx)
            ctx.variables.readInt("RESULT", last)
        }
        check(eval.store.readInt("RESULT", last) == 1007L)
    }

    @Test fun frameWrites() {
        val store = VariableStore()
        store.declareUserVar(DimSpec("VAR_A", false, intArrayOf(32), isPrivate = true), "FUNC_1")
        val idx = longArrayOf(0)
        val values = LongArray(32) { it + 1L }
        measure("T4", 5000, 128) {
            store.enterFunction("func_1")
            store.setValues("var_a", idx, values)
            val result = store.readInt("VAR_A", idx)
            store.leaveFunction()
            result
        }
    }

    @Test fun widths() {
        val s = "sample\uFF76\u3042\u4E00\uFF01".repeat(8)
        val codec = LangCodec.JAPANESE
        measure("T5", 10000, 32) { codec.strlen(s).toLong() }
    }

    @Test fun tailWindow() {
        val sink = LineBufferConsoleSink(maxLines = 256)
        repeat(256) { sink.printLine("sample") }
        measure("T6", 2000, 64) { sink.tailText(64).size.toLong() }
    }

    @Test fun pureMethods() {
        val ctx = sampleContext()
        val args = List(6) { Value.IntV(512L + it) }
        measure("T7", 20_000, 64) { (ctx.callFunction("NOSAMES", args) as Value.IntV).v }
    }

    @Test fun metadata() {
        val text = sampleMetadata()
        measure("T8", 300, 200_000) { BootMetadata.parse(text).labels.size.toLong() }
    }

    @Test fun saveAndBlit() {
        val data = SaveData(SaveFileKind.NORMAL, 1, 2, "sample".repeat(32))
        measure("T9-save", 300, 24000) { SaveFormat.read(SaveFormat.write(data)).scriptVersion }
        val dst = GraphicsBuffer(1)
        dst.createFrom(64, 64, IntArray(4096) { -1 })
        measure("T9-blit", 1000, 128) {
            dst.blitFrom(dst, 1, 1, 63, 63, 0, 0, 63, 63)
            dst.pixels.last().toLong()
        }
    }

    @Test fun nestedHook() {
        val program = Program(
            code = intArrayOf(Opcode._CALL, 1, 0, 0, Opcode._RET, 0, 0, 0, Opcode._RET, 0, 0, 0),
            lines = intArrayOf(1, 2, 3), pool = ConstantPool(),
            functions = listOf(FunctionInfo("FUNC_1", 0, 0, 1), FunctionInfo("FUNC_2", 2, 0, 1)),
            entryFunction = 0, globalSlots = 0,
        )
        val store = VariableStore()
        val pipeline = HookPipeline.of(listOf(DeclaredHook("sample", HookDeclaration("FUNC_2", HookPhase.PREFIX))))
        var hits = 0L
        pipeline.bind("FUNC_2", com.eratw.port.modapi.HookPhase.PREFIX, "sample") {
            hits++
            HookResult.Continue
        }
        FunctionHookWiring.install(store, pipeline)
        val metas = program.functions.mapIndexed { i, fn -> FuncMeta(i, fn.name, defIndex = i) }
        val runtime = ProcessRuntime(program, store, FunctionTable(metas), VmConfig())
        measure("T10-hook", 10000, 4096) { runtime.execute() + hits }
        check(hits > 0 && store.callDepth() == 0)
    }

    @Test fun stackAccess() {
        val work = StackWorkload()
        measure("T11", 12000, 192) { work.run() }
    }

    @Test fun tableSelect() {
        val table = TableWorkload()
        measure("T12", 200, 24000) { table.select() }
    }

    @Test fun htmlScan() {
        val work = HtmlWorkload()
        measure("T13", 3000, 11264) { work.run() }
    }

    @Test fun textRoundTrip() {
        val work = TextWorkload()
        measure("T14", 4, 32000000) { work.run() }
    }

    @Test fun webpBits() {
        val work = WebpWorkload()
        measure("T15.L", 500, 28000) { work.decode() }
        measure("T15.VP8", 3000, 4096) { work.reject() }
    }

    @Test fun programImage() {
        val image = ImageWorkload()
        measure("T16.load", 64, 1600000) { image.load().callArgs.size.toLong() }
        measure("T16.lookup", 150000, 64) { image.lookup(it) }
    }

    @Test fun compilePatch() {
        val work = CompilerWorkload()
        measure("T17", 32, 2300000) { work.compile().instructionCount.toLong() }
    }

    // Isolated CLI only. Sum of heap pool high-water deltas, not live retained bytes.
    private fun coldImage() {
        val image = ImageWorkload()
        val heaps = ManagementFactory.getMemoryPoolMXBeans().filter {
            it.type == java.lang.management.MemoryType.HEAP
        }
        System.gc()
        heaps.forEach { it.resetPeakUsage() }
        val before = heaps.sumOf { it.usage.used }
        val loaded = image.load()
        val peak = heaps.sumOf { it.peakUsage.used }
        println("T16 peakDelta=" + (peak - before) + " instructions=" + loaded.instructionCount)
    }

    companion object {
        @JvmStatic fun main(args: Array<String>) {
            EngineMicroBenchTest().apply {
                enforceBudget = "--baseline" !in args
                if ("--cold" in args) return coldImage()
                if ("--steady" in args) {
                    repeat(6) { compilePatch() }
                    repeat(3) { tableSelect() }
                    repeat(3) { programImage() }
                    return
                }
                stackAccess()
                tableSelect()
                htmlScan()
                textRoundTrip()
                webpBits()
                programImage()
                compilePatch()
                if ("--phase56" in args) return
                dynamicScope()
                pageJumps()
                dispatch()
                assignment()
                frameWrites()
                widths()
                tailWindow()
                pureMethods()
                metadata()
                saveAndBlit()
                nestedHook()
            }
        }
    }
}
