package com.gregmking.modemade.voice

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class HistoryTest {
    private val vault = Vault { javax.crypto.KeyGenerator.getInstance("AES").generateKey() }
    private val folder: File = Files.createTempDirectory("history").toFile()
    private val sound = Recording(ByteArray(9) { it.toByte() }, 9)

    @After fun clean() {
        folder.deleteRecursively()
    }

    @Test fun `the last ten dictations are still there after a restart`() {
        val history = History(folder, vault)
        for (i in 1L..12L) history.add(Said(i, "Text $i"))
        val again = History(folder, vault).said.value
        assertEquals(history.said.value, again)
        assertEquals((12L downTo 3L).toList(), again.map(Said::at))
        history.clear()
        assertTrue(History(folder, vault).said.value.isEmpty())
    }

    @Test fun `several recordings wait, oldest first, until they are dropped`() {
        val history = History(folder, vault)
        val second = history.save(sound, 2_000)!!
        val first = history.save(sound, 1_000)!!
        val same = history.save(sound, 1_000)!!
        assertEquals(listOf(first, same, second), History(folder, vault).unsent.value)
        assertArrayEquals(sound.slice(0), Recording.read(first, vault)!!.slice(0))
        history.drop(first)
        assertFalse(first.exists())
        assertEquals(listOf(same, second), history.unsent.value)
    }

    @Test fun `nothing is left behind of what was cleared or couldn't be saved`() {
        val history = History(folder, vault)
        history.add(Said(1, "Text"))
        history.clear()
        assertFalse(File(folder, "recent.enc").exists())
        val file = history.save(sound, 1_000)!!
        val half = File(file.path + ".part").apply { writeText("half") }
        assertEquals(listOf(file), History(folder, vault).unsent.value)
        assertFalse(half.exists())
        // A folder with something in it can't be replaced by a file.
        val taken = File(folder, "taken").apply { mkdirs() }
        File(taken, "something").writeText("")
        org.junit.Assert.assertThrows(java.io.IOException::class.java) { sound.save(taken, vault) }
        assertFalse(File(taken.path + ".part").exists())
    }

    @Test fun `a recording is dropped after a week, without a restart`() {
        val history = History(folder, vault)
        val day = 24 * 3_600_000L
        val old = history.save(sound, 10 * day)!!
        old.setLastModified(10 * day)
        val new = history.save(sound, 15 * day)!!
        new.setLastModified(15 * day)
        history.expire(now = 18 * day)
        assertEquals(listOf(new), history.unsent.value)
        assertFalse(old.exists())
    }

    @Test fun `restart recovers only complete checkpoint frames`() {
        val history = History(folder, vault)
        val audio = ByteArray(Checkpoint.INTERVAL * 2 + 17) { it.toByte() }
        val draft = history.checkpoint(123)!!
        assertTrue(draft.append(Recording(audio)))
        assertTrue(history.unsent.value.isEmpty())
        File(folder, "pending/123.draft").appendBytes(byteArrayOf(1, 2))
        val again = History(folder, vault)
        val file = again.unsent.value.single()
        assertEquals("recover", file.extension)
        assertArrayEquals(audio.copyOf(Checkpoint.INTERVAL * 2), again.load(file)!!.slice(0))
    }

    @Test fun `a rescued recording is kept once, and not when its text made it`() {
        val history = History(folder, vault)
        assertTrue(history.rescue(sound, 5))
        assertEquals(5L, history.unsent.value.single().madeAt)
        history.add(Said(6, "Typed"))
        assertTrue(history.rescue(sound, 6))
        assertEquals(listOf(5L), history.unsent.value.map(File::madeAt))
    }

    @Test fun `retired drafts and removed text stay gone`() {
        val history = History(folder, vault)
        val draft = history.checkpoint(1)!!
        val audio = Recording(ByteArray(Checkpoint.INTERVAL))
        draft.append(audio)
        draft.retire()
        draft.discard()
        assertFalse(draft.append(audio))
        history.add(Said(2, "ok"))
        history.remove(2)
        val again = History(folder, vault)
        assertTrue(again.unsent.value.isEmpty())
        assertTrue(again.said.value.isEmpty())
    }

    @Test fun `retirement survives death before asynchronous discard`() {
        val history = History(folder, vault)
        val draft = history.checkpoint(123)!!
        val audio = Recording(ByteArray(Checkpoint.INTERVAL))
        assertTrue(draft.append(audio))
        draft.retire()
        // Simulate process death before discard is called.
        assertTrue(History(folder, vault).unsent.value.isEmpty())
        assertFalse(draft.append(audio))
        assertTrue(File(folder, "pending").list()!!.isEmpty())
    }

    @Test fun `retirement marker prevents promotion even when the original draft remains`() {
        val history = History(folder, vault)
        val draft = history.checkpoint(123)!!
        val audio = Recording(ByteArray(Checkpoint.INTERVAL))
        assertTrue(draft.append(audio))
        val original = File(folder, "pending/123.draft")
        val contents = original.readBytes()
        draft.retire()
        // Simulate an original left behind when only the retirement marker could be written.
        original.writeBytes(contents)
        assertTrue(History(folder, vault).unsent.value.isEmpty())
        assertTrue(File(folder, "pending").list()!!.isEmpty())
    }

    @Test fun `retirement during encryption prevents reopening the draft`() {
        val started = java.util.concurrent.CountDownLatch(1)
        val finish = java.util.concurrent.CountDownLatch(1)
        val delayedVault = Vault {
            started.countDown()
            check(finish.await(5, java.util.concurrent.TimeUnit.SECONDS))
            javax.crypto.KeyGenerator.getInstance("AES").generateKey()
        }
        val history = History(folder, delayedVault)
        val draft = history.checkpoint(123)!!
        val pool = java.util.concurrent.Executors.newSingleThreadExecutor()
        try {
            val append = pool.submit<Boolean> { draft.append(Recording(ByteArray(Checkpoint.INTERVAL))) }
            assertTrue(started.await(5, java.util.concurrent.TimeUnit.SECONDS))
            // Must not wait for encryption/append's long lock.
            draft.retire()
            finish.countDown()
            assertFalse(append.get(5, java.util.concurrent.TimeUnit.SECONDS))
            assertTrue(History(folder, delayedVault).unsent.value.isEmpty())
            assertTrue(File(folder, "pending").list()!!.isEmpty())
        } finally {
            finish.countDown()
            pool.shutdownNow()
        }
    }

    @Test fun `restart with saving disabled discards unfinished drafts but keeps prior items`() {
        val history = History(folder, vault)
        val earlier = history.save(sound, 5)!!
        val draft = history.checkpoint(123)!!
        assertTrue(draft.append(Recording(ByteArray(Checkpoint.INTERVAL))))
        assertEquals(listOf(earlier), History(folder, vault, recoverDrafts = false).unsent.value)
        assertEquals(listOf(earlier), History(folder, vault).unsent.value)
    }

    @Test fun `an unresolved stop cannot be recovered but a public stop restores ordinary recovery`() {
        val audio = Recording(ByteArray(Checkpoint.INTERVAL))
        var history = History(folder, vault)
        val uncertain = history.checkpoint(123)!!
        assertTrue(uncertain.append(audio))
        uncertain.holdRecovery()
        // Process stops before the target is known.
        history = History(folder, vault)
        assertTrue(history.unsent.value.isEmpty())

        val public = history.checkpoint(124)!!
        assertTrue(public.append(audio))
        public.holdRecovery()
        public.releaseRecovery()
        val recovered = History(folder, vault)
        assertArrayEquals(audio.slice(0), recovered.load(recovered.unsent.value.single())!!.slice(0))
    }

    @Test fun `off then on invalidates earlier drafts even if the app stops before notification`() {
        val history = History(folder, vault)
        val prior = history.save(sound, 99)!!
        val old = history.checkpoint(123, historyRevision = 2)!!
        val audio = Recording(ByteArray(Checkpoint.INTERVAL))
        assertTrue(old.append(audio))
        val current = history.checkpoint(124, historyRevision = 3)!!
        assertTrue(current.append(audio))
        val again = History(folder, vault, historyRevision = 3)
        assertEquals(listOf(99L, 124L), again.unsent.value.map(File::madeAt))
        assertEquals(prior, again.unsent.value.first())
        assertArrayEquals(audio.slice(0), again.load(again.unsent.value.last())!!.slice(0))
    }

    @Test fun `local storage failure preserves text for a local retry`() {
        val history = History(folder, vault)
        val file = history.save(sound)!!
        val blocked = File(folder, "recent.enc.part").apply { mkdirs() }
        val obstacle = File(blocked, "occupied").apply { writeText("test") }
        org.junit.Assert.assertThrows(StorageFailure::class.java) { history.complete(file, "Already transcribed") }
        assertTrue(history.said.value.isEmpty())
        assertTrue(obstacle.delete())
        assertTrue(blocked.delete())
        assertTrue(history.complete(file, history.cached(file)!!))
        assertEquals("Already transcribed", History(folder, vault).said.value.single().text)
    }

    @Test fun `full queue refuses new audio without evicting old files`() {
        val history = History(folder, vault)
        repeat(History.MAX_FILES) { history.save(sound, it.toLong())!! }
        assertEquals(null, history.save(sound))
        assertEquals(History.MAX_FILES, history.unsent.value.size)
    }

    @Test fun `without the Keystore nothing is kept, and nothing breaks`() {
        val history = History(folder, Vault { throw java.security.ProviderException("Keystore unavailable") })
        assertFalse(history.add(Said(1, "Text")))
        assertEquals(null, history.save(sound))
        assertFalse(history.checkpoint(2)!!.append(Recording(ByteArray(Checkpoint.INTERVAL))))
        assertTrue(history.unsent.value.isEmpty())
        assertEquals(emptyList<String>(), File(folder, "pending").list()!!.toList())
    }

    @Test fun `a damaged list is no reason to stop`() {
        File(folder, "recent.enc").writeText("[{")
        assertTrue(History(folder, vault).said.value.isEmpty())
    }

    @Test fun `authenticated pending audio rejects corruption and deletion wins over completion`() {
        val history = History(folder, vault)
        val file = history.save(sound)!!
        val bytes = file.readBytes()
        bytes[bytes.lastIndex] = (bytes.last() + 1).toByte()
        file.writeBytes(bytes)
        org.junit.Assert.assertThrows(java.io.IOException::class.java) { history.load(file) }
        history.drop(file)
        assertFalse(history.complete(file, "Recovered"))
        assertTrue(history.said.value.isEmpty())
    }
}
