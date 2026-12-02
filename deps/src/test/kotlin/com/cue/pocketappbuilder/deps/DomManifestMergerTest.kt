package com.cue.pocketappbuilder.deps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DomManifestMergerTest {

    @Test
    fun `dom merger merges permissions components placeholders and tools remove`() {
        val dir = java.nio.file.Files.createTempDirectory("dom_merge").toFile()
        val app = File(dir, "AndroidManifest.xml").apply {
            writeText(
                """
                <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                    xmlns:tools="http://schemas.android.com/tools" package="com.app.dom">
                    <uses-permission android:name="android.permission.INTERNET" />
                    <uses-permission android:name="android.permission.CAMERA" tools:node="remove" />
                    <application android:label="${'$'}{customLabel}">
                        <activity android:name=".MainActivity" android:exported="true" />
                        <provider android:name="com.lib.extra.InitProvider"
                            android:authorities="${'$'}{applicationId}.custom" tools:node="replace" />
                    </application>
                </manifest>
                """.trimIndent(),
            )
        }
        val lib = File(dir, "Lib.xml").apply {
            writeText(
                """
                <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.lib.extra">
                    <uses-sdk android:minSdkVersion="21" />
                    <uses-permission android:name="android.permission.INTERNET" />
                    <uses-permission android:name="android.permission.CAMERA" />
                    <uses-permission android:name="android.permission.VIBRATE" />
                    <queries><package android:name="com.other" /></queries>
                    <application>
                        <provider android:name="com.lib.extra.InitProvider" android:authorities="${'$'}{applicationId}.default" />
                        <service android:name=".LibService" />
                    </application>
                </manifest>
                """.trimIndent(),
            )
        }
        val out = File(dir, "Merged.xml")
        SimpleManifestMerger.merge(
            appManifestFile = app,
            libraryManifests = listOf(lib),
            applicationId = "com.app.dom",
            outputFile = out,
            minSdkVersion = 26,
            targetSdkVersion = 35,
            manifestPlaceholders = mapOf("customLabel" to "Dom App"),
            forceDom = true,
        )
        val merged = out.readText()
        assertEquals(1, Regex("android\\.permission\\.INTERNET").findAll(merged).count())
        assertTrue(merged.contains("android.permission.VIBRATE"))
        assertFalse(merged.contains("android.permission.CAMERA"))
        assertTrue(merged.contains("com.app.dom.custom"))
        assertFalse(merged.contains("com.app.dom.default"))
        assertTrue(merged.contains("com.lib.extra.LibService"))
        assertTrue(merged.contains("Dom App"))
        assertTrue(merged.contains("com.other"))
        assertTrue(merged.contains("android:minSdkVersion=\"26\""))
        assertFalse(merged.contains("tools:"))
        assertFalse(merged.contains("\${"))
        // Output must parse back as XML.
        javax.xml.parsers.DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(out)
        dir.deleteRecursively()
    }
}
