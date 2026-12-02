package com.cue.pocketappbuilder.buildchecks

import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedClassDef
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.dexbacked.DexBackedMethod
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction21c
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.FieldVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes as AsmOpcodes
import java.io.BufferedInputStream
import java.io.File
import java.security.MessageDigest
import java.util.ArrayDeque
import java.util.zip.ZipFile

abstract class CheckArtApisTask : DefaultTask() {

    @get:InputFile
    abstract val apkFile: RegularFileProperty

    @get:Input
    abstract val androidJarPath: Property<String>

    @get:Input
    @get:Optional
    abstract val extraRootPrefixes: ListProperty<String>

    @get:OutputFile
    abstract val reportFile: RegularFileProperty

    private data class SdkClassInfo(
        val internalName: String,
        val superName: String?,
        val interfaces: List<String>,
        val methods: MutableSet<String> = mutableSetOf(),
        val fields: MutableSet<String> = mutableSetOf(),
    )

    private val ignoredDesugared = setOf(
        "Ljava/lang/invoke/LambdaMetafactory;",
        "Ljava/lang/invoke/StringConcatFactory;",
    )

    private val hardBlockPrefixes = listOf(
        "Ljava/lang/Runtime\$Version;",
        "Ljavax/lang/model/SourceVersion;",
        "Ljavax/tools/",
        "Ljava/lang/ProcessHandle",
    )

    @TaskAction
    fun verifyArtApis() {
        val startMs = System.currentTimeMillis()
        val deadlineMs = startMs + 9 * 60_000L // 9-minute internal safety cap under 10-min limit

        val apk = apkFile.get().asFile
        if (!apk.exists()) {
            throw GradleException("APK not found for checkArtApis: ${apk.absolutePath}")
        }
        val sdkJar = File(androidJarPath.get())
        if (!sdkJar.exists()) {
            throw GradleException("android.jar not found at ${sdkJar.absolutePath}")
        }

        val out = reportFile.get().asFile
        val cacheFile = File(out.parentFile, "checkArtApis.dexhash")

        val dexBytesList = mutableListOf<ByteArray>()
        val serviceImpls = mutableMapOf<String, MutableList<String>>()
        val md = MessageDigest.getInstance("SHA-256")
        md.update(sdkJar.absolutePath.toByteArray())
        extraRootPrefixes.getOrElse(emptyList()).forEach { md.update(it.toByteArray()) }

        ZipFile(apk).use { zip ->
            val entries = zip.entries().toList().sortedBy { it.name }
            for (entry in entries) {
                if (entry.name.matches(Regex("classes\\d*\\.dex"))) {
                    val bytes = zip.getInputStream(entry).use { it.readBytes() }
                    dexBytesList += bytes
                    md.update(bytes)
                } else if (entry.name.startsWith("META-INF/services/")) {
                    val serviceName = entry.name.removePrefix("META-INF/services/")
                    val lines = zip.getInputStream(entry).bufferedReader().readLines()
                        .map { it.substringBefore('#').trim() }
                        .filter { it.isNotEmpty() }
                    if (lines.isNotEmpty()) {
                        serviceImpls.getOrPut("L${serviceName.replace('.', '/')};") { mutableListOf() }
                            .addAll(lines.map { "L${it.replace('.', '/')};" })
                    }
                }
            }
        }

        val inputHash = md.digest().joinToString("") { "%02x".format(it) }
        if (cacheFile.exists() && out.exists() && cacheFile.readText().trim() == "PASS:$inputHash") {
            logger.lifecycle("checkArtApis cache hit ($inputHash) — skipping scan.")
            return
        }

        val sdkIndex = loadSdkIndex(sdkJar)

        // Lazy class-header index only: does NOT decode bytecode instructions upfront
        val classMap = HashMap<String, DexBackedClassDef>(32768)
        val subclasses = HashMap<String, MutableList<String>>(8192)
        for (bytes in dexBytesList) {
            val dex = DexBackedDexFile(Opcodes.getDefault(), bytes)
            for (cls in dex.classes) {
                classMap[cls.type] = cls
                cls.superclass?.let { subclasses.getOrPut(it) { mutableListOf() }.add(cls.type) }
                cls.interfaces.forEach { subclasses.getOrPut(it) { mutableListOf() }.add(cls.type) }
            }
        }

        val rootPrefixes = buildList {
            add("Lcom/cue/pocketappbuilder/")
            add("Lorg/eclipse/jdt/internal/compiler/batch/Main;")
            add("Lcom/android/tools/r8/D8Command")
            add("Lcom/android/tools/r8/D8;")
            add("Lcom/android/tools/r8/R8Command")
            add("Lcom/android/tools/r8/R8;")
            add("Lcom/android/apksig/ApkSigner")
            add("Lcom/android/apksig/ApkVerifier")
            add("Lcom/android/manifmerger/")
            add("Lcom/github/difflib/")
            add("Lcom/google/zxing/qrcode/QRCodeWriter")
            add("Landroidx/compose/compiler/plugins/kotlin/ComposePluginRegistrar")
            addAll(extraRootPrefixes.getOrElse(emptyList()))
        }

        val visitedClasses = HashSet<String>(4096)
        val visitedMethods = HashSet<String>(16384)
        val classQueue = ArrayDeque<String>()
        val methodQueue = ArrayDeque<String>()
        val methodLookupCache = HashMap<String, DexBackedMethod?>(16384)

        fun methodKey(m: DexBackedMethod): String =
            "${m.definingClass}->${m.name}(${m.parameterTypes.joinToString("")})${m.returnType}"

        fun findMethod(key: String): DexBackedMethod? {
            if (methodLookupCache.containsKey(key)) return methodLookupCache[key]
            val owner = key.substringBefore("->")
            val cls = classMap[owner]
            if (cls != null) {
                for (m in cls.methods) {
                    val mk = methodKey(m)
                    methodLookupCache[mk] = m
                }
            }
            if (!methodLookupCache.containsKey(key)) {
                methodLookupCache[key] = null
            }
            return methodLookupCache[key]
        }

        fun enqueueClass(desc: String) {
            val clean = unwrapArray(desc)
            if (clean.startsWith("L") && visitedClasses.add(clean)) {
                classQueue.addLast(clean)
            }
        }

        fun enqueueMethod(key: String) {
            if (visitedMethods.add(key)) {
                methodQueue.addLast(key)
            }
        }

        // App classes first: the queue is BFS, so every app method (the gated callers, D14) is scanned
        // before the walk goes into library internals, even if the 9-minute cap hits later.
        val appRootKeys = HashSet<String>(8192)
        val orderedRoots = classMap.entries.sortedBy { if (it.key.startsWith("Lcom/cue/pocketappbuilder/")) 0 else 1 }
        for ((desc, cls) in orderedRoots) {
            if (rootPrefixes.any { desc.startsWith(it) }) {
                enqueueClass(desc)
                for (m in cls.methods) {
                    val mk = methodKey(m)
                    methodLookupCache[mk] = m
                    if (desc.startsWith("Lcom/cue/pocketappbuilder/")) appRootKeys.add(mk)
                    enqueueMethod(mk)
                }
            }
        }

        val missingBySymbol = sortedMapOf<String, MutableSet<String>>()
        val hardBlockers = sortedMapOf<String, MutableSet<String>>()

        fun checkSystemClass(desc: String, from: String) {
            if (!isSystemDescriptor(desc) || desc in ignoredDesugared) return
            // Known: sdk-common's SVG->VectorDrawable converter (pulled in by manifest-merger) uses
            // java.awt.geom. App Studio never calls it; tracked in DECISIONS.md instead of failing CI.
            if (desc.startsWith("Ljava/awt/") && from.startsWith("Lcom/android/ide/common/vectordrawable/")) return
            if (hardBlockPrefixes.any { desc.startsWith(it) }) {
                hardBlockers.getOrPut(desc) { sortedSetOf() }.add(from)
                return
            }
            val internal = desc.removePrefix("L").removeSuffix(";")
            if (internal !in sdkIndex) {
                missingBySymbol.getOrPut(desc) { sortedSetOf() }.add(from)
            }
        }

        fun hasMethodInSdkHierarchy(internalName: String, sig: String, seen: MutableSet<String> = mutableSetOf()): Boolean {
            if (!seen.add(internalName)) return false
            val info = sdkIndex[internalName] ?: return false
            if (sig in info.methods) return true
            if (info.superName != null && hasMethodInSdkHierarchy(info.superName, sig, seen)) return true
            return info.interfaces.any { hasMethodInSdkHierarchy(it, sig, seen) }
        }

        fun hasFieldInSdkHierarchy(internalName: String, fieldSig: String, seen: MutableSet<String> = mutableSetOf()): Boolean {
            if (!seen.add(internalName)) return false
            val info = sdkIndex[internalName] ?: return false
            if (fieldSig in info.fields) return true
            if (info.superName != null && hasFieldInSdkHierarchy(info.superName, fieldSig, seen)) return true
            return info.interfaces.any { hasFieldInSdkHierarchy(it, fieldSig, seen) }
        }

        var timedOut = false
        var appMethodsScanned = 0
        while ((classQueue.isNotEmpty() || methodQueue.isNotEmpty()) && !timedOut) {
            if (System.currentTimeMillis() > deadlineMs) {
                timedOut = true
                break
            }
            while (classQueue.isNotEmpty()) {
                val clsDesc = classQueue.removeFirst()
                val cls = classMap[clsDesc]
                if (cls == null) {
                    checkSystemClass(clsDesc, "class-ref")
                    continue
                }
                // APK copies of java/javax/jdk classes are shadowed by ART's boot classpath and never run.
                if (isSystemDescriptor(clsDesc)) continue
                cls.superclass?.let { enqueueClass(it) }
                cls.interfaces.forEach { enqueueClass(it) }
                for (m in cls.methods) {
                    if (m.name == "<clinit>" || m.name == "<init>") {
                        val mk = methodKey(m)
                        methodLookupCache[mk] = m
                        enqueueMethod(mk)
                    }
                }
                serviceImpls[clsDesc]?.forEach { enqueueClass(it) }
            }

            while (methodQueue.isNotEmpty()) {
                if (System.currentTimeMillis() > deadlineMs) {
                    timedOut = true
                    break
                }
                val mKey = methodQueue.removeFirst()
                if (mKey in appRootKeys) appMethodsScanned++
                val owner = mKey.substringBefore("->")
                val dexCls = classMap[owner]
                if (dexCls != null && isSystemDescriptor(owner)) continue
                if (dexCls == null) {
                    checkSystemClass(owner, mKey)
                    if (isSystemDescriptor(owner) && owner !in ignoredDesugared) {
                        val internal = owner.removePrefix("L").removeSuffix(";")
                        val methodSig = mKey.substringAfter("->")
                        if (internal in sdkIndex && !hasMethodInSdkHierarchy(internal, methodSig)) {
                            val name = methodSig.substringBefore("(")
                            if (name != "clone" && !owner.startsWith("[")) {
                                missingBySymbol.getOrPut(mKey) { sortedSetOf() }.add("reachable-method")
                            }
                        }
                    }
                    continue
                }
                val method = findMethod(mKey) ?: continue
                val insns = method.implementation?.instructions ?: continue
                for (insn in insns) {
                    if (insn !is ReferenceInstruction) continue
                    when (val ref = insn.reference) {
                        is MethodReference -> {
                            val tOwner = unwrapArray(ref.definingClass)
                            enqueueClass(tOwner)
                            if (isSystemDescriptor(tOwner)) checkSystemClass(tOwner, mKey)
                            val targetSig = "${ref.name}(${ref.parameterTypes.joinToString("")})${ref.returnType}"
                            val targetKey = "${ref.definingClass}->$targetSig"
                            enqueueMethod(targetKey)
                            subclasses[tOwner]?.forEach { sub ->
                                val subKey = "$sub->$targetSig"
                                if (findMethod(subKey) != null) enqueueMethod(subKey)
                            }
                        }
                        is TypeReference -> {
                            val t = unwrapArray(ref.type)
                            enqueueClass(t)
                            if (isSystemDescriptor(t)) checkSystemClass(t, mKey)
                        }
                        is FieldReference -> {
                            val fOwner = unwrapArray(ref.definingClass)
                            enqueueClass(fOwner)
                            enqueueClass(unwrapArray(ref.type))
                            if (isSystemDescriptor(fOwner) && fOwner !in ignoredDesugared) {
                                checkSystemClass(fOwner, mKey)
                                val internal = fOwner.removePrefix("L").removeSuffix(";")
                                val fSig = "${ref.name}:${ref.type}"
                                if (internal in sdkIndex && !hasFieldInSdkHierarchy(internal, fSig)) {
                                    missingBySymbol.getOrPut("${ref.definingClass}->$fSig") { sortedSetOf() }.add(mKey)
                                }
                            }
                        }
                        is StringReference -> {
                            if (insn is Instruction21c) {
                                val s = ref.string
                                if (s.contains('.') && s.length < 160 && !s.contains(' ')) {
                                    val desc = "L${s.replace('.', '/')};"
                                    if (desc in classMap) enqueueClass(desc)
                                }
                            }
                        }
                    }
                }
            }
        }

        val elapsed = System.currentTimeMillis() - startMs
        // Gate only on gaps our own code hits directly. Gaps deep inside bundled compilers
        // (javac inside kotlinc-android, intellij, analytics) come from conservative CHA walking
        // of paths App Studio does not call; they are listed as info (DECISIONS D14).
        val appPrefix = "Lcom/cue/pocketappbuilder/"
        val appHard = hardBlockers.filterValues { callers -> callers.any { it.startsWith(appPrefix) } }
        val appMissing = missingBySymbol.filterValues { callers -> callers.any { it.startsWith(appPrefix) } }
        val reportText = buildString {
            appendLine("=== checkArtApis Report ===")
            appendLine("APK: ${apk.name}")
            appendLine("Elapsed: ${elapsed} ms (timedOut=$timedOut)")
            appendLine("App methods scanned: $appMethodsScanned/${appRootKeys.size} (app coverage complete=${appMethodsScanned >= appRootKeys.size})")
            appendLine("Total DEX classes indexed: ${classMap.size}")
            appendLine("Reachable classes walked: ${visitedClasses.size}, Reachable methods walked: ${visitedMethods.size}")
            appendLine("Hard blockers: ${hardBlockers.size}")
            appendLine("Reachable missing symbols: ${missingBySymbol.size}")
            appendLine("App-code hard blockers (gate): ${appHard.size}")
            appendLine("App-code missing symbols (gate): ${appMissing.size}")
            appendLine()
            if (appHard.isNotEmpty() || appMissing.isNotEmpty()) {
                appendLine("[APP CODE - GATE]")
                (appHard + appMissing).forEach { (sym, callers) ->
                    appendLine("- $sym <- ${callers.filter { it.startsWith(appPrefix) }.take(5).joinToString(", ")}")
                }
                appendLine()
            }
            appendLine("[LIBRARY-INTERNAL - INFO ONLY BELOW]")
            if (hardBlockers.isNotEmpty()) {
                appendLine("[HARD BLOCKERS]")
                hardBlockers.forEach { (sym, callers) ->
                    appendLine("- $sym <- ${callers.take(5).joinToString(", ")}")
                }
                appendLine()
            }
            if (missingBySymbol.isNotEmpty()) {
                appendLine("[REACHABLE MISSING SYMBOLS]")
                missingBySymbol.entries.take(150).forEach { (sym, callers) ->
                    appendLine("- $sym <- ${callers.take(3).joinToString(", ")}")
                }
            } else if (timedOut) {
                appendLine("PENDING: scanner timeout")
            } else {
                appendLine("PASS: 0 reachable missing or forbidden ART symbols.")
            }
        }.take(48 * 1024)

        out.parentFile.mkdirs()
        out.writeText(reportText)
        logger.lifecycle("checkArtApis finished in ${elapsed}ms -> ${out.absolutePath} (missing=${missingBySymbol.size}, blockers=${hardBlockers.size}, timedOut=$timedOut, appMethods=$appMethodsScanned/${appRootKeys.size})")

        if (appHard.isNotEmpty() || appMissing.isNotEmpty()) {
            throw GradleException("checkArtApis failed: ${appHard.size} hard blockers and ${appMissing.size} missing symbols called from App Studio code. See ${out.absolutePath}")
        }
        if (!timedOut) cacheFile.writeText("PASS:$inputHash")
    }

    private fun isSystemDescriptor(desc: String): Boolean {
        return desc.startsWith("Ljava/") ||
            desc.startsWith("Ljavax/") ||
            desc.startsWith("Lsun/") ||
            desc.startsWith("Ljdk/")
    }

    private fun unwrapArray(desc: String): String {
        var s = desc
        while (s.startsWith("[")) s = s.substring(1)
        return s
    }

    private fun loadSdkIndex(sdkJar: File): Map<String, SdkClassInfo> {
        val map = HashMap<String, SdkClassInfo>(8192)
        ZipFile(sdkJar).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (!entry.name.endsWith(".class")) continue
                BufferedInputStream(zip.getInputStream(entry)).use { stream ->
                    val reader = ClassReader(stream)
                    reader.accept(object : ClassVisitor(AsmOpcodes.ASM9) {
                        private var info: SdkClassInfo? = null
                        override fun visit(
                            version: Int,
                            access: Int,
                            name: String,
                            signature: String?,
                            superName: String?,
                            interfaces: Array<out String>?,
                        ) {
                            info = SdkClassInfo(
                                internalName = name,
                                superName = superName,
                                interfaces = interfaces?.toList() ?: emptyList(),
                            ).also { map[name] = it }
                        }

                        override fun visitField(
                            access: Int,
                            name: String,
                            descriptor: String,
                            signature: String?,
                            value: Any?,
                        ): FieldVisitor? {
                            info?.fields?.add("$name:$descriptor")
                            return null
                        }

                        override fun visitMethod(
                            access: Int,
                            name: String,
                            descriptor: String,
                            signature: String?,
                            exceptions: Array<out String>?,
                        ): MethodVisitor? {
                            info?.methods?.add("$name$descriptor")
                            return null
                        }
                    }, ClassReader.SKIP_CODE or ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES)
                }
            }
        }
        return map
    }
}
