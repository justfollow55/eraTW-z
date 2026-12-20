package com.eratw.port.core.async

/**
 * 多生产者串行检查容量并发布，唯一消费者不争抢生产者锁。每个位置的值和代际
 * 都在 published 的 volatile 写之前填好，读完清槽才通过 consumed 允许覆盖。
 * 序号只做差（不超过容量），数组游标独立回绕，非二次幂容量也安全。
 */
internal class MpscRing<T : Any>(capacity: Int) {
    init { require(capacity > 0) { "capacity 必须为正：$capacity" } }

    private val items = arrayOfNulls<Any>(capacity)
    private val generations = LongArray(capacity)
    private val producerLock = Any()
    private var tail = 0
    private var head = 0
    @Volatile private var published = 0L
    @Volatile private var consumed = 0L
    var polledGeneration = 0L
        private set

    fun offer(value: T, generation: Long = 0L): Boolean = synchronized(producerLock) {
        if (published - consumed == items.size.toLong()) return false
        items[tail] = value
        generations[tail] = generation
        tail = if (tail + 1 == items.size) 0 else tail + 1
        published++
        true
    }

    fun poll(): T? {
        if (consumed == published) return null
        @Suppress("UNCHECKED_CAST")
        val value = items[head] as T
        polledGeneration = generations[head]
        items[head] = null
        head = if (head + 1 == items.size) 0 else head + 1
        consumed++
        return value
    }

    fun size(): Int {
        while (true) {
            val start = consumed
            val end = published
            if (start == consumed) return (end - start).toInt()
        }
    }
}
