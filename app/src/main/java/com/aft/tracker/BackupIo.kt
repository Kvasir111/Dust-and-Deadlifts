package com.aft.tracker

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** One UTF-8 byte budget for both directions; all existing JSON schemas remain readable. */
internal object BackupIo {
    const val MAX_BYTES = 32 * 1024 * 1024

    fun encode(data: AppData): ByteArray = DataCodec.encode(data).toByteArray(Charsets.UTF_8).also {
        if (it.size > MAX_BYTES) throw BackupTooLarge()
    }

    fun write(data: AppData, destination: () -> OutputStream) {
        val bytes = encode(data)
        destination().use { it.write(bytes) }
    }

    fun decode(input: InputStream): AppData = input.use { stream ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = stream.read(buffer)
            if (count < 0) break
            if (output.size() + count > MAX_BYTES) throw BackupTooLarge()
            output.write(buffer, 0, count)
        }
        val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        DataCodec.decode(decoder.decode(ByteBuffer.wrap(output.toByteArray())).toString())
    }
}

internal class BackupTooLarge : IOException("JSON backups must be 32 MiB or smaller.")
