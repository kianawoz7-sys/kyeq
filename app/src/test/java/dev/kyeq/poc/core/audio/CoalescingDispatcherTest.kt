package dev.kyeq.poc.core.audio

import org.junit.Assert.*
import org.junit.Test

class CoalescingDispatcherTest {
    @Test fun fastPointerEventsHaveOnePendingSlotAndLatestReleaseValueIsNotDropped() {
        val queue = ArrayDeque<() -> Unit>()
        val delays = mutableListOf<Long>()
        val writes = mutableListOf<Int>()
        val dispatcher = CoalescingDispatcher<Int>({ delay, block -> delays += delay; queue.addLast(block) }, writes::add)
        repeat(300) { dispatcher.offer(it) }
        assertEquals(1, queue.size)
        assertTrue(writes.isEmpty())
        queue.removeFirst().invoke()
        assertEquals(listOf(299), writes)
        dispatcher.offer(300)
        queue.removeFirst().invoke()
        assertEquals(listOf(299, 300), writes)
        assertTrue(delays.all { it == 40L })
    }
    @Test fun slowDspWriteCannotBuildABacklogAndCloseDiscardsPendingEdits() {
        val queue = ArrayDeque<() -> Unit>()
        val writes = mutableListOf<Int>()
        lateinit var dispatcher: CoalescingDispatcher<Int>
        dispatcher = CoalescingDispatcher({ _, block -> queue.addLast(block) }, { value ->
            writes += value
            if (value == 1) repeat(100) { dispatcher.offer(it + 2) }
        })
        dispatcher.offer(1)
        queue.removeFirst().invoke()
        assertEquals(1, queue.size)
        queue.removeFirst().invoke()
        assertEquals(listOf(1, 101), writes)
        dispatcher.offer(200)
        dispatcher.close()
        queue.removeFirst().invoke()
        dispatcher.offer(300)
        assertTrue(queue.isEmpty())
        assertEquals(listOf(1, 101), writes)
    }
}
