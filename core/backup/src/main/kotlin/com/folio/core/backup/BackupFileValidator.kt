package com.folio.core.backup

import com.hippo.unifile.UniFile
import java.io.IOException
import okio.BufferedSource
import okio.GzipSource
import okio.buffer
import okio.source

data class BackupValidationResult(val valid: Boolean, val rootMessageCount: Int, val error: String? = null)

object BackupFileValidator {
    fun validate(file: UniFile): BackupValidationResult = try {
        require(file.isFile) { "Backup path is not a file" }
        file.openInputStream().source().use { compressed ->
            GzipSource(compressed).buffer().use { source ->
                var messages = 0
                while (!source.exhausted()) {
                    val tag = source.readVarint()
                    val field = tag ushr 3
                    val wire = (tag and 7).toInt()
                    require(field in 1..MAX_FIELD_NUMBER) { "Invalid Protobuf field number" }
                    when (wire) {
                        VARINT -> source.readVarint()
                        FIXED_64 -> source.skip(FIXED_64_BYTES)
                        LENGTH_DELIMITED -> {
                            val length = source.readVarint()
                            require(length >= 0) { "Invalid Protobuf message length" }
                            source.skip(length)
                        }
                        START_GROUP -> source.skipGroup(field)
                        FIXED_32 -> source.skip(FIXED_32_BYTES)
                        else -> throw IOException("Unsupported Protobuf wire type: $wire")
                    }
                    messages++
                }
                BackupValidationResult(valid = true, rootMessageCount = messages)
            }
        }
    } catch (error: Exception) {
        BackupValidationResult(valid = false, rootMessageCount = 0, error = error.message ?: "Invalid .tachibk file")
    }

    fun requireValid(file: UniFile) {
        val result = validate(file)
        if (!result.valid) throw IOException(result.error)
    }

    private fun BufferedSource.skipGroup(parentField: Long, depth: Int = 1) {
        require(depth <= MAX_GROUP_DEPTH) { "Protobuf group nesting limit exceeded" }
        while (true) {
            val tag = readVarint()
            val field = tag ushr 3
            when ((tag and 7).toInt()) {
                VARINT -> readVarint()
                FIXED_64 -> skip(FIXED_64_BYTES)
                LENGTH_DELIMITED -> {
                    val length = readVarint()
                    require(length >= 0) { "Invalid Protobuf group field length" }
                    skip(length)
                }
                START_GROUP -> skipGroup(field, depth + 1)
                END_GROUP -> {
                    require(field == parentField) { "Mismatched Protobuf end-group tag" }
                    return
                }
                FIXED_32 -> skip(FIXED_32_BYTES)
                else -> throw IOException("Unsupported Protobuf wire type")
            }
        }
    }

    private fun BufferedSource.readVarint(): Long {
        var result = 0L
        var shift = 0
        repeat(MAX_VARINT_BYTES) {
            val byte = readByte().toInt() and 0xff
            if (shift == 63 && byte > 1) throw IOException("Protobuf varint overflow")
            result = result or ((byte and 0x7f).toLong() shl shift)
            if (byte and 0x80 == 0) return result
            shift += 7
        }
        throw IOException("Malformed Protobuf varint")
    }

    private const val VARINT = 0
    private const val FIXED_64 = 1
    private const val LENGTH_DELIMITED = 2
    private const val START_GROUP = 3
    private const val END_GROUP = 4
    private const val FIXED_32 = 5
    private const val MAX_GROUP_DEPTH = 64
    private const val FIXED_64_BYTES = 8L
    private const val FIXED_32_BYTES = 4L
    private const val MAX_VARINT_BYTES = 10
    private const val MAX_FIELD_NUMBER = 0x1fffffffL
}
