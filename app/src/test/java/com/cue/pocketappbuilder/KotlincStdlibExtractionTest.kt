package com.cue.pocketappbuilder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.cue.pocketappbuilder.buildtools.ElfInspector
import com.cue.pocketappbuilder.buildtools.KotlincStdlibManager
import com.cue.pocketappbuilder.buildtools.ToolchainPins
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class KotlincStdlibExtractionTest {

    @Test
    fun `ensureExtracted unpacks and verifies generated kotlin-stdlib jar and dex zip assets`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = KotlincStdlibManager(context)
        manager.kotlincRoot.deleteRecursively()

        val artifacts = manager.ensureExtracted()
        assertTrue(artifacts.stdlibJar.exists() && artifacts.stdlibJar.length() > 1_000_000L)
        assertTrue(artifacts.stdlibDexZip.exists() && artifacts.stdlibDexZip.length() > 300_000L)
        assertEquals(ToolchainPins.KOTLIN_STDLIB_240_SHA256, ElfInspector.sha256(artifacts.stdlibJar))
        assertEquals(ToolchainPins.KOTLIN_STDLIB_240_DEX_SHA256, ElfInspector.sha256(artifacts.stdlibDexZip))
    }
}
