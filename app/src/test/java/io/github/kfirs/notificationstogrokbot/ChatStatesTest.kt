package io.github.kfirs.notificationstogrokbot

import io.github.kfirs.notificationstogrokbot.notify.ChatStates
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicLong

class ChatStatesTest {
    private fun states(maxKeys: Int = 200, maxSigs: Int = 80): ChatStates {
        val tick = AtomicLong()
        return ChatStates(maxKeys, maxSigs) { tick.incrementAndGet() }
    }

    @Test
    fun signaturesAreTrimmedToTheLimitOldestFirst() = runBlocking {
        val s = states(maxSigs = 3)
        s.withState("a") { st -> (1..6).forEach { st.sent += "sig$it" } }
        s.withState("a") { st ->
            assertEquals(listOf("sig4", "sig5", "sig6"), st.sent.toList())
        }
    }

    @Test
    fun oldestKeysAreDroppedTogetherWithTheirLocks() = runBlocking {
        val s = states(maxKeys = 3)
        listOf("k1", "k2", "k3", "k4", "k5").forEach { key -> s.withState(key) { it.sent += "x" } }
        assertEquals(3, s.size)
        assertFalse(s.contains("k1"))
        assertFalse(s.contains("k2"))
        assertTrue(s.contains("k5"))
        // A dropped key starts again with a fresh state.
        s.withState("k1") { assertTrue(it.sent.isEmpty()) }
    }

    @Test
    fun aBusyKeyIsNeverEvicted() = runBlocking {
        val s = states(maxKeys = 2)
        val inside = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val busy = async(Dispatchers.Default) {
            s.withState("busy") {
                it.sent += "keep"
                inside.complete(Unit)
                release.await()
            }
        }
        inside.await()
        listOf("a", "b", "c", "d").forEach { key -> s.withState(key) { } }
        assertTrue(s.contains("busy"))
        release.complete(Unit)
        busy.await()
        s.withState("busy") { assertEquals(setOf("keep"), it.sent.toSet()) }
    }

    @Test
    fun concurrentUseOfManyKeysDoesNotFail() = runBlocking {
        val s = states(maxKeys = 10, maxSigs = 5)
        (0 until 8).map { worker ->
            async(Dispatchers.Default) {
                repeat(2_000) { i ->
                    s.withState("key${(i + worker) % 40}") { st ->
                        st.sent += "s$i"
                        st.skipped += "k$i"
                        st.sent.size + st.skipped.size
                    }
                }
            }
        }.awaitAll()
        assertTrue(s.size <= 10 + 16)
    }

    @Test
    fun sameKeyIsSerialised() = runBlocking {
        val s = states()
        var counter = 0
        (0 until 8).map {
            async(Dispatchers.Default) {
                repeat(500) { s.withState("one") { counter += 1 } }
            }
        }.awaitAll()
        assertEquals(4_000, counter)
    }
}
