package com.cue.pocketappbuilder.buildtools

import java.io.DataInputStream
import java.io.File
import java.util.zip.ZipFile

data class IndexedSymbol(
    val simpleName: String,
    val qualifiedName: String,
    val publicMethods: List<String> = emptyList(),
)

object JarSymbolIndexer {

    fun indexJars(jars: List<File>): Map<String, List<String>> {
        val bySimple = linkedMapOf<String, LinkedHashSet<String>>()
        jars.filter { it.exists() && it.isFile }.forEach { jar ->
            runCatching {
                ZipFile(jar).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        val name = entry.name
                        if (!name.endsWith(".class") || name.contains('$') || name == "module-info.class" || name == "package-info.class") {
                            continue
                        }
                        val fqcn = name.removeSuffix(".class").replace('/', '.')
                        val simple = fqcn.substringAfterLast('.')
                        if (simple.isNotEmpty()) {
                            bySimple.getOrPut(simple) { linkedSetOf() }.add(fqcn)
                        }
                    }
                }
            }
        }
        return bySimple.mapValues { (_, set) -> set.sorted() }
    }

    fun inspectClassMethods(jar: File, qualifiedClassName: String): List<String> {
        if (!jar.exists()) return emptyList()
        val entryPath = qualifiedClassName.replace('.', '/') + ".class"
        return runCatching {
            ZipFile(jar).use { zip ->
                val entry = zip.getEntry(entryPath) ?: return emptyList()
                zip.getInputStream(entry).use { parsePublicMethodNamesFromClassBytes(it) }
            }
        }.getOrDefault(emptyList())
    }

    fun suggestImports(symbol: String, index: Map<String, List<String>>): List<String> {
        val clean = symbol.trim()
        if (clean.isEmpty()) return emptyList()
        return index[clean].orEmpty()
    }

    fun completePrefix(prefix: String, index: Map<String, List<String>>, limit: Int = 20): List<String> {
        val q = prefix.trim()
        if (q.isEmpty()) return emptyList()
        val results = mutableListOf<String>()
        for ((simple, fqns) in index) {
            if (simple.startsWith(q, ignoreCase = true)) {
                results.addAll(fqns)
                if (results.size >= limit) break
            }
        }
        return results.distinct().take(limit)
    }

    private fun parsePublicMethodNamesFromClassBytes(stream: java.io.InputStream): List<String> {
        val dis = DataInputStream(stream)
        val magic = dis.readInt()
        if (magic != 0xCAFEBABE.toInt()) return emptyList()
        dis.readUnsignedShort() // minor
        dis.readUnsignedShort() // major
        val cpCount = dis.readUnsignedShort()
        val utf8Strings = mutableMapOf<Int, String>()
        var idx = 1
        while (idx < cpCount) {
            when (val tag = dis.readUnsignedByte()) {
                1 -> utf8Strings[idx] = dis.readUTF()
                3, 4 -> dis.readInt()
                5, 6 -> {
                    dis.readLong()
                    idx++
                }
                7, 8, 16, 19, 20 -> dis.readUnsignedShort()
                9, 10, 11, 12, 17, 18 -> {
                    dis.readUnsignedShort()
                    dis.readUnsignedShort()
                }
                15 -> {
                    dis.readUnsignedByte()
                    dis.readUnsignedShort()
                }
                else -> return emptyList()
            }
            idx++
        }
        dis.readUnsignedShort() // access_flags
        dis.readUnsignedShort() // this_class
        dis.readUnsignedShort() // super_class
        val ifaceCount = dis.readUnsignedShort()
        repeat(ifaceCount) { dis.readUnsignedShort() }
        val fieldsCount = dis.readUnsignedShort()
        repeat(fieldsCount) {
            dis.readUnsignedShort()
            dis.readUnsignedShort()
            dis.readUnsignedShort()
            val attrCount = dis.readUnsignedShort()
            repeat(attrCount) {
                dis.readUnsignedShort()
                val len = dis.readInt()
                dis.skipBytes(len)
            }
        }
        val methodsCount = dis.readUnsignedShort()
        val methods = linkedSetOf<String>()
        repeat(methodsCount) {
            val flags = dis.readUnsignedShort()
            val nameIdx = dis.readUnsignedShort()
            dis.readUnsignedShort() // descriptor
            val attrCount = dis.readUnsignedShort()
            repeat(attrCount) {
                dis.readUnsignedShort()
                val len = dis.readInt()
                dis.skipBytes(len)
            }
            if ((flags and 0x0001) != 0) {
                val mName = utf8Strings[nameIdx].orEmpty()
                if (mName.isNotBlank() && !mName.startsWith("<")) {
                    methods += mName
                }
            }
        }
        return methods.sorted()
    }
}
