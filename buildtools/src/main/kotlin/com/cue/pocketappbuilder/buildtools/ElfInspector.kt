package com.cue.pocketappbuilder.buildtools

import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

data class ElfInspectionResult(
    val osPageSizeBytes: Long,
    val aapt2Exists: Boolean,
    val aapt2Sha256: String?,
    val loadAlignments: List<Long>,
    val minLoadAlignment: Long,
    val is16KbPageDevice: Boolean,
    val isCompatible: Boolean,
    val diagnosticMessage: String,
)

object ElfInspector {

    fun inspectAapt2(aapt2File: File): ElfInspectionResult {
        val pageSize = runCatching { Os.sysconf(OsConstants._SC_PAGESIZE) }.getOrDefault(4096L)
        val is16Kb = pageSize >= 16384L
        if (!aapt2File.exists()) {
            return ElfInspectionResult(
                osPageSizeBytes = pageSize,
                aapt2Exists = false,
                aapt2Sha256 = null,
                loadAlignments = emptyList(),
                minLoadAlignment = 0L,
                is16KbPageDevice = is16Kb,
                isCompatible = false,
                diagnosticMessage = "libaapt2.so missing at ${aapt2File.absolutePath}",
            )
        }
        val sha = sha256(aapt2File)
        val aligns = parsePtLoadAlignments(aapt2File)
        val minAlign = aligns.minOrNull() ?: 0L
        val compatible = !is16Kb || minAlign >= 16384L
        val msg = if (!compatible) {
            "Device uses ${pageSize / 1024} KB memory pages, but bundled libaapt2.so has min PT_LOAD alignment " +
                "0x${minAlign.toString(16)} (${minAlign} B < 16384 B). Stopped before executing aapt2."
        } else {
            "OS page size ${pageSize} B; PT_LOAD alignments=${aligns.joinToString { "0x${it.toString(16)}" }}"
        }
        return ElfInspectionResult(
            osPageSizeBytes = pageSize,
            aapt2Exists = true,
            aapt2Sha256 = sha,
            loadAlignments = aligns,
            minLoadAlignment = minAlign,
            is16KbPageDevice = is16Kb,
            isCompatible = compatible,
            diagnosticMessage = msg,
        )
    }

    fun parsePtLoadAlignments(file: File): List<Long> = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val ehdr = ByteArray(64)
            raf.readFully(ehdr)
            if (ehdr[0] != 0x7f.toByte() || ehdr[1] != 'E'.code.toByte() ||
                ehdr[2] != 'L'.code.toByte() || ehdr[3] != 'F'.code.toByte()
            ) {
                return emptyList()
            }
            val is64 = ehdr[4].toInt() == 2
            if (!is64) return emptyList()
            val phoff = leLong(ehdr, 32)
            val phentsize = leShort(ehdr, 54)
            val phnum = leShort(ehdr, 56)
            val result = mutableListOf<Long>()
            for (i in 0 until phnum) {
                raf.seek(phoff + i.toLong() * phentsize)
                val ph = ByteArray(phentsize)
                raf.readFully(ph)
                val pType = leInt(ph, 0)
                if (pType == 1) { // PT_LOAD
                    result += leLong(ph, 48)
                }
            }
            result
        }
    }.getOrDefault(emptyList())

    fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { ins ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = ins.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun leShort(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8)

    private fun leInt(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xff) or
            ((b[o + 1].toInt() and 0xff) shl 8) or
            ((b[o + 2].toInt() and 0xff) shl 16) or
            ((b[o + 3].toInt() and 0xff) shl 24)

    private fun leLong(b: ByteArray, o: Int): Long {
        var v = 0L
        for (i in 0 until 8) {
            v = v or ((b[o + i].toLong() and 0xff) shl (i * 8))
        }
        return v
    }
}
