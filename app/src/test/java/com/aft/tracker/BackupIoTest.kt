package com.aft.tracker

import java.io.InputStream
import org.junit.Assert.*
import org.junit.Test

class BackupIoTest {
    private fun history(count: Int) = AppData(body = List(count) {
        BodyRecord(id = "backup-$it", date = "2026-12-12", heightInches = 70.0, waistInches = 34.0, notes = "x".repeat(2000))
    })

    @Test fun `valid exports larger than old five MB limit can be restored`() {
        val original = history(2500)
        val output = java.io.ByteArrayOutputStream()
        BackupIo.write(original) { output }
        val encoded = output.toByteArray()
        assertTrue(encoded.size > 5_000_000)
        assertEquals(original, BackupIo.decode(encoded.inputStream()))
    }

    @Test fun `oversized export fails rather than producing an unrestorable backup`() {
        var opened = false
        try { BackupIo.write(history(16000)) { opened = true; java.io.ByteArrayOutputStream() }; fail("Oversized export accepted") }
        catch (_: BackupTooLarge) { }
        assertFalse("Oversized exports must not open or truncate the destination", opened)
    }

    @Test fun `oversized import stops reading and closes its source`() {
        var read = 0
        var closed = false
        val input = object : InputStream() {
            override fun read(): Int { read++; return ' '.code }
            override fun read(buffer: ByteArray, off: Int, len: Int): Int {
                java.util.Arrays.fill(buffer, off, off + len, ' '.code.toByte()); read += len; return len
            }
            override fun close() { closed = true }
        }
        try { BackupIo.decode(input); fail("Oversized import accepted") } catch (_: BackupTooLarge) { }
        assertTrue(closed)
        assertTrue(read <= BackupIo.MAX_BYTES + 8192)
    }

    @Test fun `UTF8 notes round trip and malformed UTF8 is rejected`() {
        val original = AppData(manual = ManualPreferences(notes = "🦍 Training — 力量"))
        assertEquals(original, BackupIo.decode(BackupIo.encode(original).inputStream()))
        try { BackupIo.decode(byteArrayOf(0xc3.toByte(), 0x28).inputStream()); fail("Malformed UTF8 accepted") }
        catch (_: java.nio.charset.CharacterCodingException) { }
    }
}
