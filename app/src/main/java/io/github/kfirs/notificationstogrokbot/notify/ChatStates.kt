package io.github.kfirs.notificationstogrokbot.notify

import kotlinx.coroutines.sync.Mutex
import java.util.concurrent.ConcurrentHashMap

/** What was already sent or skipped for one notification key. Touch it only inside [ChatStates.withState]. */
class ChatState internal constructor() {
    val sent = LinkedHashSet<String>()
    val skipped = LinkedHashSet<String>()

    @Volatile
    internal var touched = 0L

    @Volatile
    internal var evicted = false
    internal val mutex = Mutex()
}

/**
 * Per-key state kept in memory after a notification is removed, because WhatsApp may re-post old
 * unread lines. Each key's sets are only read or changed while that key's own mutex is held, and the
 * mutex lives in the state, so trimming a key and dropping its lock happen together. A key that is
 * busy is never evicted.
 */
class ChatStates(
    private val maxKeys: Int = 200,
    private val maxSigs: Int = 80,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val states = ConcurrentHashMap<String, ChatState>()

    val size: Int get() = states.size

    fun contains(key: String): Boolean = states.containsKey(key)

    suspend fun <T> withState(key: String, block: suspend (ChatState) -> T): T {
        while (true) {
            val state = states.getOrPut(key) { ChatState() }
            state.mutex.lock()
            if (state.evicted) {
                // Lost a race with eviction: this state is no longer in the map, so get a fresh one.
                state.mutex.unlock()
                continue
            }
            try {
                state.touched = clock()
                trim(state.sent)
                trim(state.skipped)
                evictOldest(except = key)
                return block(state)
            } finally {
                state.mutex.unlock()
            }
        }
    }

    private fun trim(set: LinkedHashSet<String>) {
        while (set.size > maxSigs) set.remove(set.first())
    }

    private fun evictOldest(except: String) {
        if (states.size <= maxKeys) return
        val candidates = states.entries.filter { it.key != except }.sortedBy { it.value.touched }
        for ((key, state) in candidates) {
            if (states.size <= maxKeys) return
            if (!state.mutex.tryLock()) continue
            try {
                state.evicted = true
                states.remove(key, state)
            } finally {
                state.mutex.unlock()
            }
        }
    }
}
