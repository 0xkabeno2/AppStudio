package com.cue.pocketappbuilder.deps

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DepsSuiteTest {

    @Test
    fun `version comparator sorts numeric and qualifier segments accurately`() {
        assertTrue(VersionComparator.compare("1.10.0", "1.2.0") > 0)
        assertTrue(VersionComparator.compare("1.0.0", "1.0.0-rc1") > 0)
        assertTrue(VersionComparator.compare("1.0.0-rc1", "1.0.0-beta02") > 0)
        assertTrue(VersionComparator.compare("1.0.0-beta02", "1.0.0-alpha09") > 0)
    }

    @Test
    fun `pom parser extracts parent management properties and module metadata`() {
        val pomXml = """
            <project>
              <parent>
                <groupId>com.example.bom</groupId>
                <artifactId>parent-bom</artifactId>
                <version>2.0.0</version>
              </parent>
              <artifactId>lib-a</artifactId>
              <packaging>aar</packaging>
              <properties>
                <helper.ver>1.4.2</helper.ver>
              </properties>
              <dependencies>
                <dependency>
                  <groupId>com.example</groupId>
                  <artifactId>helper</artifactId>
                  <version>${'$'}{helper.ver}</version>
                  <exclusions>
                    <exclusion>
                      <groupId>com.legacy</groupId>
                      <artifactId>old-junk</artifactId>
                    </exclusion>
                  </exclusions>
                </dependency>
              </dependencies>
            </project>
        """.trimIndent()
        val parsed = PomParser.parsePom(pomXml)
        assertEquals("com.example.bom", parsed.groupId)
        assertEquals("2.0.0", parsed.version)
        assertEquals("aar", parsed.packaging)
        assertEquals("1.4.2", PomParser.substituteProperties(parsed.dependencies.first().version, parsed.properties))
        assertEquals("old-junk", parsed.dependencies.first().exclusions.first().artifactId)

        val moduleJson = """
            {
              "variants": [
                {
                  "name": "runtimeElements",
                  "dependencies": [
                    { "group": "com.example", "module": "core", "version": { "requires": "1.5.0" } }
                  ]
                }
              ]
            }
        """.trimIndent()
        val modDeps = PomParser.parseGradleModuleDependencies(moduleJson)
        assertEquals(1, modDeps.size)
        assertEquals("1.5.0", modDeps.first().version)
    }

    @Test
    fun `unsupported dependency guard blocks kapt ksp databinding and allows compose when enabled`() {
        listOf(
            "com.google.dagger:hilt-compiler-kapt:2.50",
            "com.google.devtools.ksp:symbol-processing:2.0",
            "androidx.databinding:viewbinding:8.5.0",
        ).forEach { coord ->
            val err = runCatching { UnsupportedDependencyGuard.validateCoordinate(coord) }.exceptionOrNull()
            assertTrue("Expected guard failure for $coord", err is UnsupportedBuildFeatureException)
        }
        // Compose allowed by default, blocked when allowCompose = false
        UnsupportedDependencyGuard.validateCoordinate("androidx.compose.ui:ui:1.7.6", allowCompose = true)
        val composeBlocked = runCatching {
            UnsupportedDependencyGuard.validateCoordinate("androidx.compose.ui:ui:1.7.6", allowCompose = false)
        }.exceptionOrNull()
        assertTrue("Expected compose blocked when disabled", composeBlocked is UnsupportedBuildFeatureException)

        val gradleErr = runCatching {
            UnsupportedDependencyGuard.validateGradleScript("plugins { id(\"kotlin-kapt\") }\ndependencies { kapt(\"...\") }")
        }.exceptionOrNull()
        assertTrue(gradleErr is UnsupportedBuildFeatureException)
    }

    @Test
    fun `maven resolver resolves highest version across graph and extracts AAR`() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val server = MockWebServer()
        val sampleAarBytes = createSampleAarBytes()
        val sampleJarBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
                zos.write("Manifest-Version: 1.0\n".toByteArray())
                zos.closeEntry()
            }
        }.toByteArray()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (request.path) {
                    "/com/demo/ui/1.0.0/ui-1.0.0.pom" -> MockResponse().setBody(
                        """
                        <project>
                          <groupId>com.demo</groupId><artifactId>ui</artifactId><version>1.0.0</version>
                          <packaging>aar</packaging>
                          <dependencies>
                            <dependency><groupId>com.demo</groupId><artifactId>util</artifactId><version>1.1.0</version></dependency>
                          </dependencies>
                        </project>
                        """.trimIndent(),
                    )
                    "/com/demo/util/1.1.0/util-1.1.0.pom" -> MockResponse().setBody(
                        "<project><groupId>com.demo</groupId><artifactId>util</artifactId><version>1.1.0</version></project>",
                    )
                    "/com/demo/util/1.3.0/util-1.3.0.pom" -> MockResponse().setBody(
                        "<project><groupId>com.demo</groupId><artifactId>util</artifactId><version>1.3.0</version></project>",
                    )
                    "/com/demo/ui/1.0.0/ui-1.0.0.aar" -> MockResponse().setBody(Buffer().write(sampleAarBytes))
                    "/com/demo/util/1.3.0/util-1.3.0.jar" -> MockResponse().setBody(Buffer().write(sampleJarBytes))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val resolver = MavenResolver(ctx, OkHttpClient(), listOf(server.url("/").toString()))
            resolver.clearCache()
            // 1.3.0 must win conflict over transitive 1.1.0
            val result = resolver.resolve(listOf("com.demo:ui:1.0.0", "com.demo:util:1.3.0"))
            assertEquals(2, result.artifacts.size)
            assertEquals("1.3.0", result.artifacts.first { it.coordinate.artifactId == "util" }.coordinate.version)
            assertTrue("Expected AAR manifest", result.aarManifests.isNotEmpty())
            assertTrue("Expected AAR resDir", result.resDirs.isNotEmpty())
            assertEquals(listOf("com.demo.ui"), result.extraPackages)
            assertTrue("Expected AAR proguard.txt extracted", result.proguardFiles.any { it.name == "proguard.txt" })
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `simple manifest merger deduplicates permissions adds activities and replaces applicationId`() {
        val tmpDir = java.nio.file.Files.createTempDirectory("manifest_merge").toFile()
        val appManifest = File(tmpDir, "AndroidManifest.xml").apply {
            writeText(
                """
                <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.app.test">
                    <uses-permission android:name="android.permission.INTERNET" />
                    <application android:label="App">
                        <activity android:name=".MainActivity" />
                    </application>
                </manifest>
                """.trimIndent(),
            )
        }
        val libManifest = File(tmpDir, "LibManifest.xml").apply {
            writeText(
                """
                <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.lib.extra">
                    <uses-permission android:name="android.permission.INTERNET" />
                    <uses-permission android:name="android.permission.VIBRATE" />
                    <application>
                        <provider android:name="com.lib.extra.InitProvider" android:authorities="${'$'}{applicationId}.init" />
                    </application>
                </manifest>
                """.trimIndent(),
            )
        }
        val outFile = File(tmpDir, "Merged.xml")
        SimpleManifestMerger.merge(appManifest, listOf(libManifest), "com.app.test", outFile)
        val merged = outFile.readText()
        assertEquals(1, Regex("android\\.permission\\.INTERNET").findAll(merged).count())
        assertTrue(merged.contains("android.permission.VIBRATE"))
        assertTrue(merged.contains("com.app.test.init"))

        val toolsAppManifest = File(tmpDir, "ToolsAppManifest.xml").apply {
            writeText(
                """
                <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                    xmlns:tools="http://schemas.android.com/tools"
                    package="com.app.tools">
                    <uses-permission android:name="android.permission.CAMERA" tools:node="remove" />
                    <application android:label="ToolsApp">
                        <activity android:name=".MainActivity" />
                        <provider android:name="com.lib.extra.InitProvider"
                            android:authorities="${'$'}{applicationId}.custom"
                            tools:node="replace" />
                    </application>
                </manifest>
                """.trimIndent(),
            )
        }
        val toolsLibManifest = File(tmpDir, "ToolsLibManifest.xml").apply {
            writeText(
                """
                <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.lib.extra">
                    <uses-sdk android:minSdkVersion="21" />
                    <uses-permission android:name="android.permission.CAMERA" />
                    <uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />
                    <uses-feature android:name="android.hardware.location.gps" android:required="false" />
                    <application>
                        <provider android:name="com.lib.extra.InitProvider"
                            android:authorities="${'$'}{applicationId}.default">
                            <meta-data android:name="androidx.startup.Init" android:value="androidx.startup" />
                        </provider>
                    </application>
                </manifest>
                """.trimIndent(),
            )
        }
        val toolsOut = File(tmpDir, "ToolsMerged.xml")
        SimpleManifestMerger.merge(
            appManifestFile = toolsAppManifest,
            libraryManifests = listOf(toolsLibManifest),
            applicationId = "com.app.tools",
            outputFile = toolsOut,
            manifestPlaceholders = mapOf("authScheme" to "pocketdemo"),
        )
        val toolsMerged = toolsOut.readText()
        assertTrue("Expected FINE_LOCATION permission", toolsMerged.contains("android.permission.ACCESS_FINE_LOCATION"))
        assertTrue("Expected CAMERA removed by tools:node=remove", !toolsMerged.contains("android.permission.CAMERA"))
        assertTrue("Expected uses-feature merged", toolsMerged.contains("android.hardware.location.gps"))
        assertTrue("Expected replaced authority", toolsMerged.contains("com.app.tools.custom"))
        tmpDir.deleteRecursively()
    }

    @Test
    fun `manifest merger substitutes custom manifestPlaceholders`() {
        val tmpDir = java.nio.file.Files.createTempDirectory("manifest_ph").toFile()
        val appManifest = File(tmpDir, "AndroidManifest.xml").apply {
            writeText(
                """
                <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.app.ph">
                    <application android:label="${'$'}{customLabel}">
                        <activity android:name=".MainActivity" android:exported="true">
                            <intent-filter>
                                <data android:scheme="${'$'}{authScheme}" />
                            </intent-filter>
                        </activity>
                    </application>
                </manifest>
                """.trimIndent(),
            )
        }
        val outFile = File(tmpDir, "Merged.xml")
        SimpleManifestMerger.merge(
            appManifestFile = appManifest,
            libraryManifests = emptyList(),
            applicationId = "com.app.ph",
            outputFile = outFile,
            manifestPlaceholders = mapOf("customLabel" to "Demo App", "authScheme" to "myappauth"),
        )
        val merged = outFile.readText()
        assertTrue(merged.contains("Demo App"))
        assertTrue(merged.contains("myappauth"))
        tmpDir.deleteRecursively()
    }

    @Test
    fun `maven resolver searches maven central solr API cleanly`() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "response": {
                    "docs": [
                      { "g": "com.squareup.okhttp3", "a": "okhttp", "latestVersion": "4.12.0", "p": "jar" }
                    ]
                  }
                }
                """.trimIndent(),
            ),
        )
        server.start()
        try {
            val resolver = MavenResolver(ctx, OkHttpClient())
            val hits = resolver.searchMavenCentral("okhttp", 10, server.url("/solrsearch/select").toString())
            assertEquals(1, hits.size)
            assertEquals("com.squareup.okhttp3:okhttp:4.12.0", hits.first().coordinate)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `maven resolver handles KMP available-at redirect, attribute ranking, BOM import, and platform`() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val server = MockWebServer()
        val emptyJar = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
                zos.write("Manifest-Version: 1.0\n".toByteArray())
                zos.closeEntry()
            }
        }.toByteArray()
        val androidAar = createSampleAarBytes()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (request.path) {
                    "/com/example/kmp-lib/1.2.0/kmp-lib-1.2.0.pom" -> MockResponse().setBody(
                        """
                        <project>
                          <groupId>com.example</groupId><artifactId>kmp-lib</artifactId><version>1.2.0</version>
                        </project>
                        """.trimIndent(),
                    )
                    "/com/example/kmp-lib/1.2.0/kmp-lib-1.2.0.module" -> MockResponse().setBody(
                        """
                        {
                          "variants": [
                            {
                              "name": "metadataApiElements",
                              "attributes": { "org.gradle.usage": "kotlin-metadata" }
                            },
                            {
                              "name": "iosArm64ApiElements",
                              "attributes": { "org.jetbrains.kotlin.platform.type": "native" }
                            },
                            {
                              "name": "jvmRuntimeElements-published",
                              "attributes": {
                                "org.gradle.usage": "java-runtime",
                                "org.jetbrains.kotlin.platform.type": "jvm"
                              },
                              "available-at": {
                                "group": "com.example",
                                "module": "kmp-lib-jvm",
                                "version": "1.2.0"
                              }
                            },
                            {
                              "name": "androidRuntimeElements-published",
                              "attributes": {
                                "org.gradle.category": "library",
                                "org.gradle.usage": "java-runtime",
                                "org.jetbrains.kotlin.platform.type": "androidJvm",
                                "org.gradle.jvm.environment": "android",
                                "com.android.build.api.attributes.BuildTypeAttr": "release"
                              },
                              "available-at": {
                                "group": "com.example",
                                "module": "kmp-lib-android",
                                "version": "1.2.0"
                              }
                            }
                          ]
                        }
                        """.trimIndent(),
                    )
                    "/com/example/kmp-lib-android/1.2.0/kmp-lib-android-1.2.0.pom" -> MockResponse().setBody(
                        """
                        <project>
                          <groupId>com.example</groupId><artifactId>kmp-lib-android</artifactId><version>1.2.0</version>
                          <packaging>aar</packaging>
                          <dependencyManagement>
                            <dependencies>
                              <dependency>
                                <groupId>com.example</groupId><artifactId>root-bom</artifactId><version>3.0.0</version>
                                <type>pom</type><scope>import</scope>
                              </dependency>
                            </dependencies>
                          </dependencyManagement>
                          <dependencies>
                            <dependency><groupId>com.example</groupId><artifactId>leaf-util</artifactId></dependency>
                          </dependencies>
                        </project>
                        """.trimIndent(),
                    )
                    "/com/example/kmp-lib-android/1.2.0/kmp-lib-android-1.2.0.module" -> MockResponse().setBody(
                        """
                        {
                          "variants": [
                            {
                              "name": "releaseRuntimePublication",
                              "attributes": {
                                "org.gradle.usage": "java-runtime",
                                "org.jetbrains.kotlin.platform.type": "androidJvm"
                              },
                              "dependencies": [
                                {
                                  "group": "com.example",
                                  "module": "extra-bom",
                                  "version": { "requires": "4.0.0" },
                                  "attributes": { "org.gradle.category": "platform" }
                                },
                                { "group": "com.example", "module": "leaf-util" },
                                { "group": "com.example", "module": "platform-leaf" }
                              ],
                              "files": [ { "name": "kmp-lib-android-1.2.0.aar" } ]
                            }
                          ]
                        }
                        """.trimIndent(),
                    )
                    "/com/example/root-bom/3.0.0/root-bom-3.0.0.pom" -> MockResponse().setBody(
                        """
                        <project>
                          <groupId>com.example</groupId><artifactId>root-bom</artifactId><version>3.0.0</version>
                          <packaging>pom</packaging>
                          <dependencyManagement>
                            <dependencies>
                              <dependency><groupId>com.example</groupId><artifactId>leaf-util</artifactId><version>3.1.0</version></dependency>
                            </dependencies>
                          </dependencyManagement>
                        </project>
                        """.trimIndent(),
                    )
                    "/com/example/extra-bom/4.0.0/extra-bom-4.0.0.pom" -> MockResponse().setBody(
                        """
                        <project>
                          <groupId>com.example</groupId><artifactId>extra-bom</artifactId><version>4.0.0</version>
                          <packaging>pom</packaging>
                          <dependencyManagement>
                            <dependencies>
                              <dependency><groupId>com.example</groupId><artifactId>platform-leaf</artifactId><version>4.2.0</version></dependency>
                            </dependencies>
                          </dependencyManagement>
                        </project>
                        """.trimIndent(),
                    )
                    "/com/example/leaf-util/3.1.0/leaf-util-3.1.0.pom" -> MockResponse().setBody(
                        "<project><groupId>com.example</groupId><artifactId>leaf-util</artifactId><version>3.1.0</version></project>",
                    )
                    "/com/example/platform-leaf/4.2.0/platform-leaf-4.2.0.pom" -> MockResponse().setBody(
                        "<project><groupId>com.example</groupId><artifactId>platform-leaf</artifactId><version>4.2.0</version></project>",
                    )
                    "/com/example/kmp-lib-android/1.2.0/kmp-lib-android-1.2.0.aar" -> MockResponse().setBody(Buffer().write(androidAar))
                    "/com/example/leaf-util/3.1.0/leaf-util-3.1.0.jar" -> MockResponse().setBody(Buffer().write(emptyJar))
                    "/com/example/platform-leaf/4.2.0/platform-leaf-4.2.0.jar" -> MockResponse().setBody(Buffer().write(emptyJar))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val resolver = MavenResolver(ctx, OkHttpClient(), listOf(server.url("/").toString()))
            resolver.clearCache()
            val res = resolver.resolve(listOf("com.example:kmp-lib:1.2.0"))
            val gavs = res.artifacts.map { it.coordinate.gav }.toSet()
            assertTrue("Expected androidJvm available-at target, got $gavs", "com.example:kmp-lib-android:1.2.0" in gavs)
            assertTrue("Expected BOM-imported leaf-util:3.1.0, got $gavs", "com.example:leaf-util:3.1.0" in gavs)
            assertTrue("Expected platform BOM platform-leaf:4.2.0, got $gavs", "com.example:platform-leaf:4.2.0" in gavs)
            assertTrue("Should skip metadata kmp-lib root jar, got $gavs", gavs.none { it.startsWith("com.example:kmp-lib:") })
        } finally {
            server.shutdown()
        }
    }

    private fun createSampleAarBytes(): ByteArray = ByteArrayOutputStream().apply {
        ZipOutputStream(this).use { zos ->
            zos.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zos.write("<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\" package=\"com.demo.ui\"><uses-permission android:name=\"android.permission.VIBRATE\"/></manifest>".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("classes.jar"))
            zos.write(
                ByteArrayOutputStream().apply {
                    ZipOutputStream(this).use { inner ->
                        inner.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
                        inner.write("Manifest-Version: 1.0\n".toByteArray())
                        inner.closeEntry()
                    }
                }.toByteArray(),
            )
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("res/values/values.xml"))
            zos.write("<resources><string name=\"lib_hi\">Hi</string></resources>".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("proguard.txt"))
            zos.write("-keep class com.demo.ui.** { *; }\n".toByteArray())
            zos.closeEntry()
        }
    }.toByteArray()
}
