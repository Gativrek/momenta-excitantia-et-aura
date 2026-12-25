package io.github.gativrek.momenta.pc

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

class DoorTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun everyKnockIsHeardAndAnEmptyHouseSaysSo() {
        val path = File(temp.root, "door")
        assertFalse(Door(path).knock())
        // What a crash leaves behind.
        path.writeText("")
        assertFalse(Door(path).knock())

        val knocks = Semaphore(0)
        Door(path).answer { knocks.release() }
        repeat(2) {
            assertTrue(Door(path).knock())
            assertTrue(knocks.tryAcquire(5, TimeUnit.SECONDS))
        }
    }
}
