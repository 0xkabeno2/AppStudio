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
        forceDom: Boolean = false,
        onLog: (String) -> Unit = {},
    ): File {
        val xml = if (forceDom) null else try {
            mergeWithManifestMerger2(appManifestFile, libraryManifests, applicationId, minSdkVersion, targetSdkVersion, manifestPlaceholders)
        } catch (e: IllegalStateException) {
            if (e.message?.startsWith("Manifest merge failed") == true) throw e
            onLog("ManifestMerger2 unavailable (${e.javaClass.simpleName}); using DOM merger"); null
        } catch (t: Throwable) {
            // On ART, com.android.utils.PositionXmlParser can fail class init (ExceptionInInitializerError/NoClassDefFoundError).
            onLog("ManifestMerger2 unavailable (${t.javaClass.simpleName}); using DOM merger"); null
        }
        val finalXml = xml ?: DomManifestMerger.mergeToString(
            appManifestFile, libraryManifests, applicationId, minSdkVersion, targetSdkVersion, manifestPlaceholders,
        )
        outputFile.parentFile?.mkdirs()
        outputFile.writeText(finalXml, Charsets.UTF_8)
        return outputFile
    }

    private fun mergeWithManifestMerger2(
        appManifestFile: File,
        libraryManifests: List<File>,
        applicationId: String,
        minSdkVersion: Int,
        targetSdkVersion: Int,
        manifestPlaceholders: Map<String, String>,
    ): String {
        val invoker = ManifestMerger2.newMerger(
            appManifestFile,
            silentLogger,
            ManifestMerger2.MergeType.APPLICATION,
        )
            .setOverride(ManifestSystemProperty.Document.PACKAGE, applicationId)
            .setOverride(ManifestSystemProperty.UsesSdk.MIN_SDK_VERSION, minSdkVersion.toString())
            .setOverride(ManifestSystemProperty.UsesSdk.TARGET_SDK_VERSION, targetSdkVersion.toString())
            .withFeatures(ManifestMerger2.Invoker.Feature.REMOVE_TOOLS_DECLARATIONS)

        manifestPlaceholders.forEach { (key, value) ->
            // ManifestMerger2 derives the applicationId placeholder from the PACKAGE override; setting it again throws.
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
        return finalXml
    }
}
