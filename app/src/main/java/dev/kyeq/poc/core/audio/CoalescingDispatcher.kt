package dev.kyeq.poc.core.audio

/** One pending slot, no pointer-event queue. Writes are spaced after the previous write completes. */
class CoalescingDispatcher<T : Any>(
    private val schedule: (Long, () -> Unit) -> Unit,
    private val consume: (T) -> Unit,
    private val intervalMs: Long = 40,
) {
    private val lock = Any()
    private var latest: T? = null
    private var scheduled = false
    private var closed = false

    fun offer(value: T) = synchronized(lock) {
        if (!closed) {
            latest = value
            if (!scheduled) {
                scheduled = true
                schedule(intervalMs, ::drain)
            }
        }
    }

    private fun drain() {
        val value = synchronized(lock) {
            if (closed) return
            latest.also { latest = null }
        }
        try { value?.let(consume) }
        finally {
            synchronized(lock) {
                if (!closed && latest != null) schedule(intervalMs, ::drain)
                else scheduled = false
            }
        }
    }

    fun close() = synchronized(lock) { closed = true; latest = null }
}
