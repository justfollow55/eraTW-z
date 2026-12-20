package com.eratw.port.core.code

import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicInteger

/** One synchronous capture per thread. Take a snapshot after capture, including on failure. */
class VmProfiler {
    data class Cost(val name: String, val count: Long, val selfNs: Long, val inclusiveNs: Long, val bytes: Long)
    data class Report(
        val functions: List<Cost>, val instructions: List<Cost>, val builtins: List<Cost>,
        val pageHits: Long, val pageMisses: Long, val hotMisses: List<Pair<Int, Long>>,
        val hooks: Long, val nestedHooks: Long, val allocationSupported: Boolean,
    ) {
        val hitRate: Double get() = pageHits.toDouble() / (pageHits + pageMisses).coerceAtLeast(1)
    }

    private class Counter(val name: String) {
        var count = 0L
        var self = 0L
        var inclusive = 0L
        var bytes = 0L
        fun cost() = Cost(name, count, self, inclusive, bytes)
    }

    // Resolve com.sun.management.ThreadMXBean via reflection so Android ART never fails class verification.
    // Respect the host's allocation tracking setting. Never change it from production.
    private val allocTracker: Pair<Any, Method>? = resolveAllocTracker()
    private val allocBean: Any? = allocTracker?.first
    private val allocMethod: Method? = allocTracker?.second
    private val functions = HashMap<String, Counter>()
    private val instructions = HashMap<Int, Counter>()
    private val builtins = HashMap<String, Counter>()
    private val misses = HashMap<Int, Long>()
    private var hits = 0L
    private var faults = 0L
    private var hooks = 0L
    private var nested = 0L
    private var session: Session? = null

    @Synchronized fun <T> capture(block: () -> T): T {
        check(local.get() == null) { "Nested profiler captures are not supported" }
        local.set(this)
        enabled.incrementAndGet()
        try {
            return block()
        } finally {
            local.remove()
            enabled.decrementAndGet()
        }
    }

    @Synchronized fun report(): Report {
        fun top(values: Collection<Counter>, weight: (Counter) -> Long) =
            values.sortedByDescending(weight).take(20).map { it.cost() }
        return Report(top(functions.values) { it.inclusive }, top(instructions.values) { it.bytes },
            top(builtins.values) { it.bytes }, hits, faults, misses.toList().sortedByDescending { it.second }.take(20),
            hooks, nested, allocMethod != null)
    }

    internal fun page(index: Int, hit: Boolean) {
        if (hit) hits++ else {
            faults++
            misses[index] = (misses[index] ?: 0L) + 1
        }
    }

    internal fun hook(depth: Int) {
        hooks++
        if (depth > 1) nested++
    }

    internal fun allocated(): Long {
        val bean = allocBean ?: return 0L
        val method = allocMethod ?: return 0L
        return runCatching { (method.invoke(bean, Thread.currentThread().id) as? Long) ?: 0L }.getOrDefault(0L)
    }

    internal fun builtin(name: String, start: Long, before: Long) {
        val elapsed = System.nanoTime() - start
        val bytes = allocated() - before
        val c = builtins.getOrPut(name) { Counter(name) }
        c.count++
        c.inclusive += elapsed
        c.self += elapsed
        c.bytes += bytes
    }

    private class Frame(val fn: Counter) { var total = 0L }

    internal fun begin(): Session {
        session?.settle()
        return Session(session).also { session = it }
    }

    /** Close frames on return, tail transfer, and exception. Charge child time once to the parent. */
    internal inner class Session(private val parent: Session?) {
        private val stack = ArrayList<Frame>()
        private var op: Counter? = null
        private var start = 0L
        private var before = 0L
        private var running = false

        private fun resume() {
            before = allocated()
            start = System.nanoTime()
            running = true
        }

        fun settle() {
            if (!running) return
            val elapsed = System.nanoTime() - start
            val delta = allocated() - before
            val frame = stack.last()
            frame.total += elapsed
            frame.fn.self += elapsed
            frame.fn.bytes += delta
            val c = op!!
            c.self += elapsed
            c.inclusive += elapsed
            c.bytes += delta
            running = false
        }

        private fun pop() {
            val frame = stack.removeAt(stack.lastIndex)
            frame.fn.inclusive += frame.total
            (stack.lastOrNull() ?: parent?.stack?.lastOrNull())?.let { it.total += frame.total }
        }

        fun step(depth: Int, name: String, opcode: Int) {
            settle()
            while (stack.lastIndex > depth) pop()
            if (stack.lastIndex == depth && stack.last().fn.name != name) pop()
            if (stack.size == depth) {
                val fn = functions.getOrPut(name) { Counter(name) }
                fn.count++
                stack.add(Frame(fn))
            }
            op = instructions.getOrPut(opcode) { Counter(Opcode.nameOf(opcode)) }
            op!!.count++
            resume()
        }

        fun finish() {
            settle()
            while (stack.isNotEmpty()) pop()
            session = parent
            if (parent != null && parent.stack.isNotEmpty()) parent.resume()
        }
    }

    companion object {
        private val enabled = AtomicInteger()
        private val local = ThreadLocal<VmProfiler>()
        internal fun current(): VmProfiler? = if (enabled.get() == 0) null else local.get()

        internal inline fun <T> builtinCall(name: String, eval: () -> T): T {
            val profiler = current() ?: return eval()
            val before = profiler.allocated()
            val start = System.nanoTime()
            try { return eval() } finally { profiler.builtin(name, start, before) }
        }

        private fun resolveAllocTracker(): Pair<Any, Method>? = runCatching {
            val factoryClass = Class.forName("java.lang.management.ManagementFactory")
            val mx = factoryClass.getMethod("getThreadMXBean").invoke(null) ?: return null
            val sunBeanClass = Class.forName("com.sun.management.ThreadMXBean")
            if (!sunBeanClass.isInstance(mx)) return null
            val supported = sunBeanClass.getMethod("isThreadAllocatedMemorySupported").invoke(mx) as? Boolean ?: false
            val enabled = sunBeanClass.getMethod("isThreadAllocatedMemoryEnabled").invoke(mx) as? Boolean ?: false
            if (!supported || !enabled) return null
            val getBytes = sunBeanClass.getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
            mx to getBytes
        }.getOrNull()
    }
}
