package com.cue.pocketappbuilder.buildtools

import com.cue.pocketappbuilder.core.model.PabConfig
import java.io.File

object BuildConfigGenerator {

    private val validFieldName = Regex("^[A-Za-z_][A-Za-z0-9_]*$")
    private val validFieldType = Regex("^[A-Za-z_][A-Za-z0-9_.\\[\\]]*$")

    fun generate(
        genDir: File,
        pab: PabConfig,
        variant: String,
    ): File {
        val resolved = pab.resolveVariant(variant)
        val pkgDir = File(genDir, pab.packageName.replace('.', '/')).apply { mkdirs() }
        val outFile = File(pkgDir, "BuildConfig.java")
        val isDebug = variant.equals("debug", ignoreCase = true) || variant.equals("preview", ignoreCase = true)

        val sb = StringBuilder()
        sb.appendLine("/**")
        sb.appendLine(" * Automatically generated file. DO NOT MODIFY")
        sb.appendLine(" */")
        sb.appendLine("package ${pab.packageName};")
        sb.appendLine()
        sb.appendLine("public final class BuildConfig {")
        sb.appendLine("  public static final boolean DEBUG = Boolean.parseBoolean(\"${if (isDebug) "true" else "false"}\");")
        sb.appendLine("  public static final String APPLICATION_ID = \"${escapeJavaString(resolved.effectiveApplicationId)}\";")
        sb.appendLine("  public static final String BUILD_TYPE = \"${escapeJavaString(variant)}\";")
        sb.appendLine("  public static final int VERSION_CODE = ${pab.versionCode};")
        sb.appendLine("  public static final String VERSION_NAME = \"${escapeJavaString(resolved.effectiveVersionName)}\";")

        val emittedNames = mutableSetOf("DEBUG", "APPLICATION_ID", "BUILD_TYPE", "VERSION_CODE", "VERSION_NAME")
        for (field in resolved.buildConfigFields) {
            val cleanName = field.name.trim()
            val cleanType = field.type.trim().ifBlank { "String" }
            if (!validFieldName.matches(cleanName)) {
                throw IllegalArgumentException("Invalid BuildConfig field name '$cleanName'")
            }
            if (!validFieldType.matches(cleanType)) {
                throw IllegalArgumentException("Invalid BuildConfig field type '$cleanType'")
            }
            if (!emittedNames.add(cleanName)) continue
            val formattedValue = formatFieldValue(cleanType, field.value)
            sb.appendLine("  public static final $cleanType $cleanName = $formattedValue;")
        }

        sb.appendLine("}")
        outFile.writeText(sb.toString(), Charsets.UTF_8)
        return outFile
    }

    private fun formatFieldValue(type: String, rawValue: String): String {
        val trimmed = rawValue.trim()
        return if (type == "String" || type == "java.lang.String") {
            if (trimmed.length >= 2 && trimmed.startsWith('"') && trimmed.endsWith('"')) {
                trimmed
            } else {
                "\"${escapeJavaString(trimmed)}\""
            }
        } else {
            trimmed
        }
    }

    private fun escapeJavaString(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }
}
