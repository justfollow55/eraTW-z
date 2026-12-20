package com.eratw.port.core.async

import com.eratw.port.core.async.resource.*
import com.eratw.port.core.host.NoopConsoleSink
import com.eratw.port.core.host.async.VmApplyContext
import com.eratw.port.core.host.async.VmCommand
import com.eratw.port.core.vars.VariableStore
import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test

class AsyncBurstTest {
    private val context = object : VmApplyContext {
        override val generation = 7L
        override val console = NoopConsoleSink
        override val store = VariableStore()
    }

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

    @Test fun roundTrip() {
        val mailbox = VmMailbox(31)
        val cmd = VmCommand {}
        measure("T10-mail", 200_000, 12) {
            check(mailbox.post(cmd, 7))
            mailbox.drain(0, context).toLong()
        }
        val timers = TimerQueue()
        measure("T10-timer", 200, 8192) {
            repeat(128) { timers.schedule(1000, (it * 17 % 128).toLong(), (it % 3).toLong()) {} }
            timers.cancelGeneration(1)
            timers.drainDue(2000, 128).toLong()
        }
    }

    @Test fun concurrentWrapAndStaleDrops() {
        val threads = 4
        val perWriter = 8192
        val pool = Executors.newFixedThreadPool(threads)
        val times = LongArray(5)
        val tails = LongArray(5)
        try {
            for (round in -2..4) {
                val mailbox = VmMailbox(127)
                val latency = LongArray(threads * perWriter)
                val next = IntArray(threads)
                val ready = CountDownLatch(threads)
                val go = CountDownLatch(1)
                val writers = List(threads) { p ->
                    pool.submit {
                        ready.countDown()
                        go.await()
                        repeat(perWriter) { i ->
                            val stale = i % 8 == 7
                            val start = System.nanoTime()
                            val command = VmCommand {
                                check(!stale && next[p] == i)
                                next[p] = if (i % 8 == 6) i + 2 else i + 1
                            }
                            while (!mailbox.post(command, if (stale) 6 else 7)) {
                                if (Thread.interrupted()) throw InterruptedException()
                                Thread.yield()
                            }
                            latency[p * perWriter + i] = System.nanoTime() - start
                        }
                    }
                }
                check(ready.await(10, TimeUnit.SECONDS))
                val start = System.nanoTime()
                go.countDown()
                var applied = 0
                while (applied + mailbox.droppedStale() < latency.size) {
                    applied += mailbox.drain(10, context)
                    check(System.nanoTime() - start < 30_000_000_000L)
                }
                val elapsed = System.nanoTime() - start
                writers.forEach { it.get(10, TimeUnit.SECONDS) }
                check(next.all { it == perWriter } && mailbox.isEmpty())
                check(mailbox.droppedStale() == latency.size / 8L)
                latency.sort()
                if (round >= 0) {
                    times[round] = elapsed
                    tails[round] = latency[latency.size * 99 / 100]
                }
            }
        } finally { pool.shutdownNow() }
        times.sort()
        tails.sort()
        println("MPSC ${threads * perWriter * 1e9 / times[2]} posts/s p99=${tails[2]} ns (including retries)")
    }

    @Test fun shutdownSettlesAbandonedTasks() {
        val jobs = JobSystem(1)
        val running = CountDownLatch(1)
        val gate = CountDownLatch(1)
        try {
            jobs.submit(JobPriority.NORMAL, 1) {
                running.countDown()
                gate.await()
            }
            check(running.await(5, TimeUnit.SECONDS))
            val queued = List(2048) { jobs.submitInterruptible(JobPriority.NORMAL, 2) { error("sample") } }
            queued.forEachIndexed { i, job -> if (i % 3 == 0) job.cancel() }
            jobs.shutdownNow()
            check(jobs.awaitIdle(2000))
            check(queued.all { it.isDone })
            check(jobs.activeTasks() == 0)
        } finally { gate.countDown(); jobs.close() }
    }

    @Test fun generationCancellationKeepsOtherJobsAndTimerOrder() {
        val timers = TimerQueue()
        val jobs = JobSystem(4)
        val survivors = java.util.concurrent.atomic.AtomicInteger()
        val pool = Executors.newFixedThreadPool(5)
        try {
            val gate = CountDownLatch(1)
            val drained = mutableListOf<Int>()
            val writers = List(4) { writer ->
                pool.submit {
                    gate.await()
                    repeat(1500) { i ->
                        val generation = (writer % 2).toLong()
                        jobs.submitInterruptible(JobPriority.NORMAL, generation) {
                            if (generation == 1L) survivors.incrementAndGet()
                        }
                        timers.schedule(0, i.toLong(), generation) { drained.add(i) }
                    }
                }
            }
            val canceller = pool.submit {
                gate.countDown()
                repeat(1500) {
                    jobs.interruptGeneration(0)
                    timers.cancelGeneration(0)
                }
            }
            (writers + canceller).forEach { it.get(20, TimeUnit.SECONDS) }
            timers.cancelGeneration(0)
            check(timers.drainDue(1500, 6000) == 3000)
            check(drained == List(3000) { it / 2 })
            check(jobs.awaitIdle(10000) && survivors.get() == 3000)
        } finally {
            pool.shutdownNow()
            jobs.close()
        }
    }

    @Test fun competingAssetCompletions() {
        val pool = Executors.newFixedThreadPool(3)
        try {
            val handles = List(5000) { AssetHandle<String>(AssetKey("sample", "VAR_$it"), 1, LoadPriority.NEAR) }
            val go = CountDownLatch(1)
            val jobs = List(3) { id ->
                pool.submit {
                    go.await()
                    for (h in handles) {
                        when (id) {
                            0 -> h.markReady("sample")
                            1 -> h.markFailed("sample")
                            else -> h.markCancelled("sample")
                        }
                        if (h.isReady) check(h.peek() == "sample") else check(h.error != null)
                    }
                }
            }
            go.countDown()
            jobs.forEach { it.get(15, TimeUnit.SECONDS) }
            check(handles.all { it.terminal.isCompleted })
        } finally { pool.shutdownNow() }
    }

    companion object {
        @JvmStatic fun main(args: Array<String>) {
            AsyncBurstTest().apply {
                enforceBudget = "--baseline" !in args
                roundTrip()
                concurrentWrapAndStaleDrops()
            }
        }
    }
}
