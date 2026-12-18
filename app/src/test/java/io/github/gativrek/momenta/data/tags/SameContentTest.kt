package io.github.gativrek.momenta.data.tags

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class SameContentTest {
    private fun same(
        a: ByteArray,
        b: ByteArray,
    ) = sameContent(ByteArrayInputStream(a), ByteArrayInputStream(b))

    @Test
    fun `equal bytes match`() {
        val bytes = ByteArray(200_000) { (it * 31).toByte() }
        assertTrue(same(bytes, bytes.copyOf()))
        assertTrue(same(ByteArray(0), ByteArray(0)))
    }

    @Test
    fun `same length with one byte different doesn't`() {
        val bytes = ByteArray(200_000) { (it * 31).toByte() }
        val changed = bytes.copyOf().also { it[150_000] = (it[150_000] + 1).toByte() }
        assertFalse(same(bytes, changed))
    }

    @Test
    fun `different length doesn't, even when one starts the other`() {
        val bytes = ByteArray(1_000) { it.toByte() }
        assertFalse(same(bytes, bytes.copyOf(999)))
        assertFalse(same(bytes, bytes + 0))
    }
}
