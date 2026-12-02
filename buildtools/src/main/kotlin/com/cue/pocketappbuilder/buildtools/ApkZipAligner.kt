package com.cue.pocketappbuilder.buildtools

import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipInputStream

/**
 * Packages resources.ap_, dex files, assets, and native .so libs into an unsigned APK
 * with 4-byte alignment for STORED entries (e.g. resources.arsc) and 16384-byte alignment for .so files.
 */
object ApkZipAligner {

    data class InputEntry(
        val name: String,
        val data: ByteArray,
        val storeUncompressed: Boolean,
        val alignment: Int,
    )

    private data class CentralRecord(
        val nameBytes: ByteArray,
        val method: Int,
        val crc: Long,
        val compressedSize: Long,
        val uncompressedSize: Long,
        val localHeaderOffset: Long,
    )

    fun packageAndAlign(
        resourcesAp_: File,
        dexFiles: List<File>,
        assetsDirs: List<File>,
        jniDirs: List<File>,
        outUnsignedApk: File,
    ) {
        val entries = linkedMapOf<String, InputEntry>()

        // 1. Pull compiled resources & AndroidManifest.xml from resources.ap_
        ZipInputStream(resourcesAp_.inputStream()).use { zis ->
            var ze = zis.nextEntry
            while (ze != null) {
                if (!ze.isDirectory) {
                    val data = zis.readBytes()
                    val name = ze.name
                    val stored = name == "resources.arsc" || shouldStoreByExtension(name)
                    entries[name] = InputEntry(
                        name = name,
                        data = data,
                        storeUncompressed = stored,
                        alignment = if (stored) 4 else 1,
                    )
                }
                zis.closeEntry()
                ze = zis.nextEntry
            }
        }

        // 2. Dex files
        dexFiles.sortedBy { it.name }.forEach { dex ->
            entries[dex.name] = InputEntry(
                name = dex.name,
                data = dex.readBytes(),
                storeUncompressed = false,
                alignment = 1,
            )
        }

        // 3. Assets
        for (assetsDir in assetsDirs) {
            if (!assetsDir.isDirectory) continue
            assetsDir.walkTopDown().filter { it.isFile }.forEach { f ->
                val rel = f.relativeTo(assetsDir).path.replace('\\', '/')
                val entryName = "assets/$rel"
                entries[entryName] = InputEntry(
                    name = entryName,
                    data = f.readBytes(),
                    storeUncompressed = shouldStoreByExtension(entryName),
                    alignment = if (shouldStoreByExtension(entryName)) 4 else 1,
                )
            }
        }

        // 4. Native libraries (.so) — STORED + 16384-byte aligned
        for (jniDir in jniDirs) {
            if (!jniDir.isDirectory) continue
            jniDir.walkTopDown().filter { it.isFile && it.extension == "so" }.forEach { f ->
                val rel = f.relativeTo(jniDir).path.replace('\\', '/')
                val entryName = "lib/$rel"
                entries[entryName] = InputEntry(
                    name = entryName,
                    data = f.readBytes(),
                    storeUncompressed = true,
                    alignment = 16384,
                )
            }
        }

        writeAlignedZip(entries.values.toList(), outUnsignedApk)
    }

    fun writeAlignedZip(entries: List<InputEntry>, outFile: File) {
        outFile.parentFile?.mkdirs()
        val tmp = File(outFile.parentFile, ".tmp-${outFile.name}")
        val central = mutableListOf<CentralRecord>()
        var offset = 0L

        BufferedOutputStream(FileOutputStream(tmp)).use { out ->
            for (entry in entries) {
                val nameBytes = entry.name.toByteArray(Charsets.UTF_8)
                val crc = CRC32().apply { update(entry.data) }.value
                val (method, payload) = if (entry.storeUncompressed) {
                    0 to entry.data
                } else {
                    8 to deflateRaw(entry.data)
                }

                val extraLen = if (entry.storeUncompressed && entry.alignment > 1) {
                    val baseDataOffset = offset + 30L + nameBytes.size
                    val mod = (baseDataOffset % entry.alignment).toInt()
                    if (mod == 0) 0 else entry.alignment - mod
                } else {
                    0
                }
                val extra = if (extraLen > 0) ByteArray(extraLen) else ByteArray(0)

                val lfh = ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putInt(0x04034b50) // local file header sig
                    putShort(20) // version needed
                    putShort(0x0800.toShort()) // UTF-8 flag
                    putShort(method.toShort())
                    putShort(0) // mod time
                    putShort(0) // mod date
                    putInt(crc.toInt())
                    putInt(payload.size)
                    putInt(entry.data.size)
                    putShort(nameBytes.size.toShort())
                    putShort(extra.size.toShort())
                }.array()

                val localOffset = offset
                out.write(lfh)
                out.write(nameBytes)
                if (extra.isNotEmpty()) out.write(extra)
                out.write(payload)

                offset += 30L + nameBytes.size + extra.size + payload.size
                central += CentralRecord(
                    nameBytes = nameBytes,
                    method = method,
                    crc = crc,
                    compressedSize = payload.size.toLong(),
                    uncompressedSize = entry.data.size.toLong(),
                    localHeaderOffset = localOffset,
                )
            }

            val cdStart = offset
            var cdSize = 0L
            for (rec in central) {
                val cdh = ByteBuffer.allocate(46).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putInt(0x02014b50)
                    putShort(20)
                    putShort(20)
                    putShort(0x0800.toShort())
                    putShort(rec.method.toShort())
                    putShort(0)
                    putShort(0)
                    putInt(rec.crc.toInt())
                    putInt(rec.compressedSize.toInt())
                    putInt(rec.uncompressedSize.toInt())
                    putShort(rec.nameBytes.size.toShort())
                    putShort(0) // extra len
                    putShort(0) // comment len
                    putShort(0) // disk start
                    putShort(0) // internal attr
                    putInt(0) // external attr
                    putInt(rec.localHeaderOffset.toInt())
                }.array()
                out.write(cdh)
                out.write(rec.nameBytes)
                cdSize += 46L + rec.nameBytes.size
            }

            val eocd = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(0x06054b50)
                putShort(0)
                putShort(0)
                putShort(central.size.toShort())
                putShort(central.size.toShort())
                putInt(cdSize.toInt())
                putInt(cdStart.toInt())
                putShort(0)
            }.array()
            out.write(eocd)
        }

        if (outFile.exists()) outFile.delete()
        check(tmp.renameTo(outFile)) { "Failed to finalize aligned APK ${outFile.name}" }
    }

    private fun deflateRaw(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        deflater.setInput(input)
        deflater.finish()
        val out = ByteArrayOutputStream(input.size)
        val buf = ByteArray(8192)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            out.write(buf, 0, n)
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun shouldStoreByExtension(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in setOf("arsc", "png", "webp", "jpg", "jpeg", "ogg", "mp3", "mp4", "wav", "ttf", "otf", "so")
    }
}
