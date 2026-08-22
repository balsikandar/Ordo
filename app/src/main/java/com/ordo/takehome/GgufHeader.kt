package com.ordo.takehome

import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/** Reads GGUF KV metadata only (name, arch, quant). Does not load tensors. */
data class GgufInfo(
    val name: String?,
    val basename: String?,
    val sizeLabel: String?,
    val architecture: String?,
    val quant: String?,
    val fileType: Int?,
) {
    fun displayTitle(): String {
        val fromMeta = listOfNotNull(name, sizeLabel?.let { "($it)" }).joinToString(" ").trim()
        return when {
            fromMeta.isNotBlank() && quant != null -> "$fromMeta  $quant"
            fromMeta.isNotBlank() -> fromMeta
            quant != null -> quant
            else -> "unknown GGUF"
        }
    }
}

object GgufHeader {
    private const val MAGIC = 0x46554747 // "GGUF" little-endian as int
    private const val TYPE_UINT8 = 0
    private const val TYPE_INT8 = 1
    private const val TYPE_UINT16 = 2
    private const val TYPE_INT16 = 3
    private const val TYPE_UINT32 = 4
    private const val TYPE_INT32 = 5
    private const val TYPE_FLOAT32 = 6
    private const val TYPE_BOOL = 7
    private const val TYPE_STRING = 8
    private const val TYPE_ARRAY = 9
    private const val TYPE_UINT64 = 10
    private const val TYPE_INT64 = 11
    private const val TYPE_FLOAT64 = 12

    private val FILE_TYPE = mapOf(
        0 to "F32",
        1 to "F16",
        2 to "Q4_0",
        3 to "Q4_1",
        7 to "Q8_0",
        8 to "Q5_0",
        9 to "Q5_1",
        10 to "Q2_K",
        11 to "Q3_K_S",
        12 to "Q3_K_M",
        13 to "Q3_K_L",
        14 to "Q4_K_S",
        15 to "Q4_K_M",
        16 to "Q5_K_S",
        17 to "Q5_K_M",
        18 to "Q6_K",
    )

    fun read(file: File): GgufInfo? {
        return try {
            file.inputStream().use { raw ->
                val s = LeStream(raw)
                if (s.u32() != MAGIC) return null
                s.u32() // version
                s.u64() // tensor count
                val nKv = s.u64()
                if (nKv !in 1L..10_000L) return null
                var name: String? = null
                var basename: String? = null
                var sizeLabel: String? = null
                var architecture: String? = null
                var fileType: Int? = null
                repeat(nKv.toInt()) {
                    val key = s.string()
                    val type = s.u32()
                    when {
                        key == "general.name" && type == TYPE_STRING -> name = s.string()
                        key == "general.basename" && type == TYPE_STRING -> basename = s.string()
                        key == "general.size_label" && type == TYPE_STRING -> sizeLabel = s.string()
                        key == "general.architecture" && type == TYPE_STRING -> architecture = s.string()
                        key == "general.file_type" && type == TYPE_UINT32 -> fileType = s.u32()
                        else -> s.skipValue(type)
                    }
                    if (name != null && fileType != null && architecture != null) {
                        return@use GgufInfo(
                            name = name,
                            basename = basename,
                            sizeLabel = sizeLabel,
                            architecture = architecture,
                            quant = FILE_TYPE[fileType] ?: "ftype=$fileType",
                            fileType = fileType,
                        )
                    }
                }
                GgufInfo(
                    name = name,
                    basename = basename,
                    sizeLabel = sizeLabel,
                    architecture = architecture,
                    quant = fileType?.let { FILE_TYPE[it] ?: "ftype=$it" },
                    fileType = fileType,
                )
            }
        } catch (_: Throwable) {
            null
        }
    }

    private class LeStream(private val input: InputStream) {
        private val buf8 = ByteArray(8)

        fun u32(): Int {
            readFully(buf8, 4)
            return ByteBuffer.wrap(buf8, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
        }

        fun u64(): Long {
            readFully(buf8, 8)
            return ByteBuffer.wrap(buf8, 0, 8).order(ByteOrder.LITTLE_ENDIAN).long
        }

        fun string(): String {
            val n = u64()
            if (n !in 0L..1_000_000L) error("bad string length $n")
            val bytes = ByteArray(n.toInt())
            readFully(bytes, bytes.size)
            return String(bytes, StandardCharsets.UTF_8)
        }

        fun skipValue(type: Int) {
            when (type) {
                TYPE_UINT8, TYPE_INT8, TYPE_BOOL -> skip(1)
                TYPE_UINT16, TYPE_INT16 -> skip(2)
                TYPE_UINT32, TYPE_INT32, TYPE_FLOAT32 -> skip(4)
                TYPE_UINT64, TYPE_INT64, TYPE_FLOAT64 -> skip(8)
                TYPE_STRING -> skip(u64())
                TYPE_ARRAY -> {
                    val elem = u32()
                    val n = u64()
                    if (n !in 0L..5_000_000L) error("bad array length $n")
                    repeat(n.toInt()) { skipValue(elem) }
                }
                else -> error("unknown gguf type $type")
            }
        }

        private fun skip(n: Long) {
            var left = n
            while (left > 0) {
                val skipped = input.skip(left)
                if (skipped <= 0) {
                    if (input.read() < 0) error("eof")
                    left--
                } else {
                    left -= skipped
                }
            }
        }

        private fun readFully(dst: ByteArray, len: Int) {
            var off = 0
            while (off < len) {
                val n = input.read(dst, off, len - off)
                if (n < 0) error("eof")
                off += n
            }
        }
    }
}
