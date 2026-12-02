package com.cue.pocketappbuilder.deps

import com.android.manifmerger.ManifestMerger2
import com.android.manifmerger.ManifestSystemProperty
import com.android.manifmerger.MergingReport
import com.android.utils.ILogger
import java.io.File

object SimpleManifestMerger {

    private val silentLogger = object : ILogger {
        override fun error(t: Throwable?, msgFormat: String?, vararg args: Any?) {}
        override fun warning(msgFormat: String?, vararg args: Any?) {}
        override fun info(msgFormat: String?, vararg args: Any?) {}
        override fun verbose(msgFormat: String?, vararg args: Any?) {}
    }

    fun merge(
        appManifestFile: File,
        libraryManifests: List<File>,
        applicationId: String,
        outputFile: File,
        minSdkVersion: Int = 26,
        targetSdkVersion: Int = 35,
        manifestPlaceholders: Map<String, String> = emptyMap(),
    ): File {
        val invoker = ManifestMerger2.newMerger(
            appManifestFile,
            silentLogger,
            ManifestMerger2.MergeType.APPLICATION,
        )
            .setOverride(ManifestSystemProperty.Document.PACKAGE, applicationId)
            .setOverride(ManifestSystemProperty.UsesSdk.MIN_SDK_VERSION, minSdkVersion.toString())
            .setOverride(ManifestSystemProperty.UsesSdk.TARGET_SDK_VERSION, targetSdkVersion.toString())
            .setPlaceHolderValue("applicationId", applicationId)
            .withFeatures(ManifestMerger2.Invoker.Feature.REMOVE_TOOLS_DECLARATIONS)

        manifestPlaceholders.forEach { (key, value) ->
            // applicationId is already set above; setting it twice makes ManifestMerger2 throw.
            if (key.isNotBlank() && key != "applicationId") {
                invoker.setPlaceHolderValue(key, value)
            }
        }

        libraryManifests.filter { it.exists() }.forEach { libManifest ->
            invoker.addLibraryManifest(libManifest)
        }

        val report = invoker.merge()
        if (report.result.isError) {
            val details = report.loggingRecords.joinToString("\n") { it.toString() }
                .ifBlank { report.reportString }
            throw IllegalStateException("Manifest merge failed for $applicationId:\n$details")
        }

        val mergedXml = report.getMergedDocument(MergingReport.MergedManifestKind.MERGED)
            ?: error("ManifestMerger2 produced null merged document for $applicationId")
        var finalXml = mergedXml.replace("\${applicationId}", applicationId)
        manifestPlaceholders.forEach { (key, value) ->
            if (key.isNotBlank()) {
                finalXml = finalXml.replace("\${$key}", value)
            }
        }

        outputFile.parentFile?.mkdirs()
        outputFile.writeText(finalXml, Charsets.UTF_8)
        return outputFile
    }
}
