package com.gregmking.modemade.voice

import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class OutboxTest {
    private val vault = Vault { javax.crypto.KeyGenerator.getInstance("AES").generateKey() }
    private val folder: File = Files.createTempDirectory("outbox").toFile()
    private val history = History(folder, vault)
    private val sound = Recording(ByteArray(9), 9)
    /** When each recording that was tried was made. */
    private val tried = mutableListOf<Long>()
    private var ready = true

    @After fun clean() {
        folder.deleteRecursively()
    }

    /** Returns once it has gone through, or given up. [answer] throws the Gemini error. */
    private suspend fun go(answer: (File) -> Unit = {}) = coroutineScope { outbox(this, answer).restart() }

    private fun outbox(scope: CoroutineScope, answer: (File) -> Unit) = Outbox(scope, history, { ready }) { file, _ ->
        tried += file.madeAt
        answer(file)
        history.drop(file)
    }

    /** In real time, as storage takes some. */
    private suspend fun until(count: Int) = withContext(Dispatchers.Default) { withTimeout(5_000) { while (tried.size < count) delay(5) } }

    private fun refusal(code: Int) = GeminiError(code)

    @Test fun `what is saved while another is being sent goes along`() = runTest {
        history.save(sound, 1)
        go { if (it.madeAt == 1L) history.save(sound, 2) }
        assertEquals(listOf(1L, 2L), tried)
        assertTrue(history.unsent.value.isEmpty())
        assertEquals(0L, currentTime)
    }

    @Test fun `a crash checkpoint requires an explicit request`() = runTest {
        history.checkpoint(12)!!.append(Recording(ByteArray(Checkpoint.INTERVAL)))
        val restarted = History(folder, vault)
        val file = restarted.unsent.value.single()
        coroutineScope {
            val queue = Outbox(this, restarted, { true }) { item, _ ->
                tried += item.madeAt
                restarted.drop(item)
            }
            queue.restart()
        }
        assertTrue(tried.isEmpty())
        assertTrue(file.exists())
    }

    @Test fun `retry affects only the requested file`() = runTest {
        history.save(sound, 1)
        val second = history.save(sound, 2)!!
        coroutineScope { outbox(this) {}.retry(second) }
        assertEquals(listOf(2L), tried)
    }

    @Test fun `a request leaves the schedule of the others alone`() = runTest {
        history.save(sound, 1)
        val sending = Job()
        val outbox = outbox(this + sending) { if (it.madeAt == 1L && tried.size == 1) throw refusal(503) }
        /** Without letting the clock go on to the next try. */
        fun now(count: Int) {
            val end = System.nanoTime() + 5_000_000_000
            while (tried.size < count && System.nanoTime() < end) { runCurrent(); Thread.sleep(5) }
        }
        outbox.restart()
        now(1)
        outbox.retry(history.save(sound, 2)!!)
        now(2)
        assertEquals("one is still waiting for its turn", listOf(1L), history.unsent.value.map(File::madeAt))
        sending.children.forEach { it.join() }
        assertEquals(listOf(1L, 2L, 1L), tried)
        assertEquals(60_000L, currentTime)
        sending.cancel()
    }

    @Test fun `deleting the one that is being sent goes on with the others`() = runTest {
        val first = history.save(sound, 1)!!
        val second = history.save(sound, 2)!!
        val sending = Job()
        val active = MutableStateFlow<File?>(null)
        val outbox = Outbox(this + sending, history, { true }, active = active) { file, _ ->
            tried += file.madeAt
            if (file == first) CompletableDeferred<Unit>().await()
            history.drop(file)
        }
        outbox.retry(first)
        outbox.retry(second)
        until(1)
        assertEquals(first, active.value)
        outbox.cancel(first)
        history.drop(first)
        until(2)
        assertEquals(listOf(1L, 2L), tried)
        sending.children.forEach { it.join() }
        assertEquals(null, active.value)
        sending.cancel()
    }

    @Test fun `one that is under way isn't stopped by a take, but no other starts`() = runTest {
        history.save(sound, 1)
        history.save(sound, 2)
        go { ready = false }
        assertEquals(listOf(1L), tried)
    }

    @Test fun `tells why a requested one failed`() = runTest {
        val file = history.save(sound, 1)!!
        val told = mutableListOf<Trouble>()
        coroutineScope {
            Outbox(this, history, { true }, onFailure = { told += Trouble.of(it) }) { _, _ -> throw refusal(403) }.retry(file)
        }
        assertEquals(listOf(Trouble.Key), told)
        assertTrue(file.exists())
    }

    @Test fun `without a connection it tries a few times`() = runTest {
        history.save(sound, 1)
        go { if (tried.size < 3) throw IOException("No connection") }
        assertEquals(listOf(1L, 1L, 1L), tried)
        assertEquals(360_000L, currentTime)
    }

    @Test fun `denied access stops automatic retries`() = runTest {
        history.save(sound, 1)
        go { throw refusal(403) }
        assertEquals(1, tried.size)
    }

    @Test fun `one that is turned down waits until the user asks`() = runTest {
        history.save(sound, 1)
        history.save(sound, 2)
        val sending = Job()
        val outbox = outbox(this + sending) { if (it.madeAt == 1L) throw refusal(422) }
        suspend fun done() = sending.children.forEach { it.join() }
        outbox.restart()
        done()
        outbox.restart()
        done()
        assertEquals(listOf(1L, 2L), tried)
        outbox.retry(history.unsent.value.single())
        done()
        assertEquals(listOf(1L, 2L, 1L), tried)
        sending.cancel()
    }

    /** Wait for storage without advancing the retry clock. */
    private fun TestScope.attempts(count: Int) {
        val end = System.nanoTime() + 5_000_000_000
        while (tried.size < count && System.nanoTime() < end) { runCurrent(); Thread.sleep(5) }
        assertEquals(count, tried.size)
    }

    @Test fun `finishing dictations does not shorten automatic backoff`() = runTest {
        history.save(sound, 1)
        val sending = Job()
        val outbox = outbox(this + sending) { if (tried.size < 3) throw refusal(503) }
        try {
            outbox.restart()
            attempts(1)
            advanceTimeBy(30_000)
            outbox.wake()
            runCurrent()
            assertEquals(listOf(1L), tried)

            advanceTimeBy(30_000)
            attempts(2)
            assertEquals(60_000L, currentTime)
            outbox.wake()
            advanceTimeBy(299_999)
            runCurrent()
            assertEquals(listOf(1L, 1L), tried)

            advanceTimeBy(1)
            attempts(3)
            assertEquals(360_000L, currentTime)
            sending.children.forEach { it.join() }
            assertTrue(history.unsent.value.isEmpty())
        } finally {
            sending.cancel()
        }
    }

    @Test fun `a wait that expires during a take resumes only when idle`() = runTest {
        history.save(sound, 1)
        val sending = Job()
        val outbox = outbox(this + sending) { if (tried.size == 1) throw refusal(503) }
        try {
            outbox.restart()
            attempts(1)
            ready = false
            advanceTimeBy(60_000)
            runCurrent()
            assertEquals(listOf(1L), tried)
            ready = true
            outbox.wake()
            attempts(2)
            sending.children.forEach { it.join() }
            assertEquals(60_000L, currentTime)
            assertTrue(history.unsent.value.isEmpty())
        } finally {
            sending.cancel()
        }
    }

    @Test fun `refused uploads stay stopped through ordinary wakes and network changes`() = runTest {
        history.save(sound, 1)
        val sending = Job()
        val outbox = outbox(this + sending) { if (tried.size == 1) throw refusal(403) }
        suspend fun done() = sending.children.forEach { it.join() }
        try {
            outbox.restart()
            done()
            val second = history.save(sound, 2)!!
            outbox.wake()
            outbox.connected()
            done()
            assertEquals(listOf(1L), tried)

            // An explicit retry is still allowed, but must not start the rest.
            outbox.retry(second)
            done()
            outbox.wake()
            done()
            assertEquals(listOf(1L, 2L), tried)

            outbox.restart() // The key changed.
            done()
            assertEquals(listOf(1L, 2L, 1L), tried)
            assertTrue(history.unsent.value.isEmpty())
        } finally {
            sending.cancel()
        }
    }

    @Test fun `a refused manual request cancels an outstanding automatic timer`() = runTest {
        history.save(sound, 1)
        val second = history.save(sound, 2)!!
        val sending = Job()
        val outbox = outbox(this + sending) {
            if (it.madeAt == 1L) throw refusal(503) else throw refusal(403)
        }
        try {
            outbox.restart()
            attempts(1)
            outbox.retry(second)
            attempts(2)
            advanceTimeBy(60_000)
            outbox.wake()
            runCurrent()
            assertEquals(listOf(1L, 2L), tried)
        } finally {
            sending.cancel()
        }
    }

    @Test fun `an in-flight refusal cannot stop a replacement key`() = runTest {
        val first = history.save(sound, 1)!!
        history.save(sound, 2)
        val sending = Job()
        val oldKey = CompletableDeferred<Unit>()
        val told = mutableListOf<Trouble>()
        val outbox = Outbox(this + sending, history, { true }, onFailure = { told += Trouble.of(it) }) { file, _ ->
            tried += file.madeAt
            if (tried.size == 1) {
                oldKey.await()
                throw refusal(403)
            }
            history.drop(file)
        }
        try {
            outbox.retry(first)
            attempts(1)
            outbox.restart() // The key changed while the original request was suspended.
            oldKey.complete(Unit)
            attempts(3)
            sending.children.forEach { it.join() }
            assertEquals(listOf(1L, 1L, 2L), tried)
            assertTrue(told.isEmpty())
            assertTrue(history.unsent.value.isEmpty())
            assertEquals(0L, currentTime)
        } finally {
            sending.cancel()
        }
    }

    @Test fun `a refused queue still expires old recordings without uploading`() = runTest {
        val file = history.save(sound, 1)!!
        val sending = Job()
        val outbox = outbox(this + sending) { throw refusal(403) }
        suspend fun done() = sending.children.forEach { it.join() }
        try {
            outbox.restart()
            done()
            assertEquals(listOf(1L), tried)
            assertTrue(file.setLastModified(System.currentTimeMillis() - 8 * 24 * 60 * 60 * 1000L))
            outbox.wake()
            done()
            assertEquals(listOf(1L), tried)
            assertTrue(history.unsent.value.isEmpty())
            assertTrue(!file.exists())
        } finally {
            sending.cancel()
        }
    }

    @Test fun `a new saved take can wake an otherwise empty outbox`() = runTest {
        coroutineScope {
            val outbox = outbox(this) {}
            outbox.restart()
            history.save(sound, 1)
            outbox.wake()
        }
        assertEquals(listOf(1L), tried)
        assertTrue(history.unsent.value.isEmpty())
    }

    @Test fun `ordinary wakes cannot start another retry cycle after the budget runs out`() = runTest {
        history.save(sound, 1)
        val sending = Job()
        val outbox = outbox(this + sending) { if (tried.size <= 4) throw refusal(503) }
        try {
            outbox.restart()
            attempts(1)
            advanceTimeBy(60_000)
            attempts(2)
            advanceTimeBy(300_000)
            attempts(3)
            advanceTimeBy(1_800_000)
            attempts(4)
            outbox.wake()
            runCurrent()
            assertEquals(listOf(1L, 1L, 1L, 1L), tried)

            // Actually regaining a network starts a fresh round.
            outbox.connected()
            attempts(5)
            sending.children.forEach { it.join() }
            assertTrue(history.unsent.value.isEmpty())
        } finally {
            sending.cancel()
        }
    }

    @Test fun `ordinary wakes do not repeat a requested recording during its cooldown`() = runTest {
        val file = history.save(sound, 1)!!
        val sending = Job()
        val outbox = outbox(this + sending) { if (tried.size == 1) throw refusal(503) }
        try {
            outbox.retry(file)
            attempts(1)
            outbox.wake()
            advanceTimeBy(59_999)
            runCurrent()
            assertEquals(listOf(1L), tried)
            advanceTimeBy(1)
            attempts(2)
            sending.children.forEach { it.join() }
            assertEquals(60_000L, currentTime)
        } finally {
            sending.cancel()
        }
    }

    @Test fun `one that can't be read stops nothing`() = runTest {
        File(folder, "pending/1.take").mkdirs() // Reading that fails.
        history.save(sound, 2)
        go()
        assertEquals(listOf(2L), tried)
    }

    @Test fun `a try that ends late doesn't open the way for two at once`() = runTest {
        history.save(sound, 1)
        val slow = CompletableDeferred<Unit>()
        val sending = Job()
        val outbox = Outbox(this + sending, history, { true }) { file, _ ->
            tried += file.madeAt
            // As a socket that has to be closed first.
            withContext(NonCancellable) { slow.await() }
        }
        outbox.restart()
        until(1)
        outbox.pause() // Saving is turned off, and on again at once.
        outbox.restart()
        until(2)
        slow.complete(Unit)
        repeat(3) { outbox.restart() }
        withContext(Dispatchers.Default) { delay(100) }
        assertEquals(listOf(1L, 1L), tried)
        sending.cancel()
    }

    @Test fun `nothing is sent while the user decides`() = runTest {
        history.save(sound, 1)
        ready = false
        go()
        assertTrue(tried.isEmpty())
    }
}
