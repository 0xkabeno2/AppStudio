import java.net.URI
import java.security.MessageDigest
import java.util.zip.ZipFile
import com.cue.pocketappbuilder.buildchecks.CheckArtApisTask
import com.cue.pocketappbuilder.buildchecks.PrepareKotlincStdlibTask
import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

val appVersionName: String = project.findProperty("APP_VERSION_NAME")?.toString() ?: "0.5.0"
val appVersionCode: Int = project.findProperty("APP_VERSION_CODE")?.toString()?.toIntOrNull() ?: 10

android {
  namespace = "com.cue.pocketappbuilder"
  compileSdk { version = release(37) }

  defaultConfig {
    applicationId = "pocket.app.studio"
    minSdk = 26
    targetSdk = 36
    versionCode = appVersionCode
    versionName = appVersionName
    multiDexEnabled = true

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      ndk {
        abiFilters += listOf("arm64-v8a")
      }
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      ndk {
        abiFilters += listOf("arm64-v8a", "x86_64")
      }
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }

  packaging {
    jniLibs {
      useLegacyPackaging = true
    }
    resources {
      excludes += setOf(
        "META-INF/LICENSE*",
        "META-INF/NOTICE*",
        "META-INF/AL2.0",
        "META-INF/LGPL2.1",
        "META-INF/*.kotlin_module",
        "META-INF/INDEX.LIST",
        "META-INF/DEPENDENCIES",
        "META-INF/io.netty.versions.properties",
      )
      pickFirsts += setOf(
        "META-INF/services/*",
        "about.html",
        "jdtCompilerAdapter.jar",
      )
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
    isCoreLibraryDesugaringEnabled = true
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

val bundledKotlinStdlib by configurations.creating { isTransitive = false }
val bundledD8Tool by configurations.creating { isTransitive = false }

val prepareBundledKotlincStdlib = tasks.register<PrepareKotlincStdlibTask>("prepareBundledKotlincStdlib") {
  val sdkRoot = System.getenv("ANDROID_SDK_ROOT")
    ?: System.getenv("ANDROID_HOME")
    ?: "/opt/android/sdk"
  stdlibJar.fileProvider(bundledKotlinStdlib.elements.map { it.single().asFile })
  d8Classpath.from(bundledD8Tool)
  expectedJarSha256.set("ccb14ff83fabcb11458b798dbc9824748ccdffeec79c9aba789e6ed1cda86b1c")
  androidJarPath.set("$sdkRoot/platforms/android-36/android.jar")
  outputDir.set(layout.buildDirectory.dir("generated/assets/kotlinc"))
}

androidComponents {
  onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(
      prepareBundledKotlincStdlib,
      PrepareKotlincStdlibTask::outputDir,
    )
  }
}

tasks.named("preBuild").configure {
  dependsOn(prepareBundledKotlincStdlib)
}

dependencies {
    implementation(libs.sora.editor)
    implementation(libs.sora.language.java)
  bundledKotlinStdlib("org.jetbrains.kotlin:kotlin-stdlib:${libs.versions.kotlinStdlib240.get()}")
  bundledD8Tool(libs.r8)
  implementation(project(":core"))
  implementation(project(":buildtools"))
  implementation(project(":deps"))
  implementation(project(":ai"))
  implementation(project(":kotlinc"))
  coreLibraryDesugaring(libs.desugar.jdk.libs)

  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material3.window.size)
  implementation(libs.miuix.ui)
  // implementation(libs.miuix.icons)
  // implementation(libs.miuix.preference)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation("androidx.webkit:webkit:1.12.1")
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.okhttp)
  implementation(libs.logging.interceptor)
  implementation(libs.ecj)
  implementation(libs.r8)
  implementation(libs.apksig)
  implementation(libs.zxing.core)

  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  testImplementation(libs.mockwebserver)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
}

tasks.register<CheckArtApisTask>("checkArtApis") {
  dependsOn("assembleDebug")
  val sdkRoot = System.getenv("ANDROID_SDK_ROOT")
    ?: System.getenv("ANDROID_HOME")
    ?: "/opt/android/sdk"
  androidJarPath.set("$sdkRoot/platforms/android-36/android.jar")
  apkFile.set(layout.buildDirectory.file("outputs/apk/debug/app-debug.apk"))
  reportFile.set(layout.buildDirectory.file("reports/checkArtApis.txt"))
}

// kotlinc-android (PranavPurwar) is a fat jar that already contains JNA and javax.inject.
// Drop the separate copies so checkDuplicateClasses / mergeJavaResource pass.
configurations.configureEach {
  exclude(group = "net.java.dev.jna")
  exclude(group = "javax.inject", module = "javax.inject")
}

// Robolectric runtime jar fetched by Gradle (cached, retried) instead of at test time; tests run offline (CI flake fix).
val robolectricRuntime by configurations.creating { isTransitive = false }
dependencies { robolectricRuntime("org.robolectric:android-all-instrumented:15-robolectric-13954326-i7") }
val prepareRobolectricRuntime = tasks.register<Copy>("prepareRobolectricRuntime") {
  from(robolectricRuntime)
  into(layout.buildDirectory.dir("robolectric-runtime"))
}
tasks.withType<Test>().configureEach {
  dependsOn(prepareRobolectricRuntime)
  systemProperty("robolectric.offline", "true")
  systemProperty("robolectric.dependency.dir", layout.buildDirectory.dir("robolectric-runtime").get().asFile.absolutePath)
}

// PocketBase (MIT) for the Free tools local database (requirement L): the official linux_arm64 binary, checked by
// SHA-256, shipped as jniLibs/arm64-v8a/libpocketbase.so so Android extracts it executable (useLegacyPackaging).
abstract class PreparePocketBaseTask : DefaultTask() {
  @get:Input abstract val url: Property<String>
  @get:Input abstract val sha256: Property<String>
  @get:OutputDirectory abstract val outputDir: DirectoryProperty

  @TaskAction
  fun run() {
    val out = outputDir.get().asFile.apply { deleteRecursively(); mkdirs() }
    val zip = File(temporaryDir, "pocketbase.zip")
    URI(url.get()).toURL().openStream().use { input -> zip.outputStream().use { input.copyTo(it) } }
    val digest = MessageDigest.getInstance("SHA-256").digest(zip.readBytes()).joinToString("") { "%02x".format(it) }
    check(digest == sha256.get()) { "PocketBase checksum mismatch: $digest" }
    val abiDir = File(out, "arm64-v8a").apply { mkdirs() }
    ZipFile(zip).use { z ->
      val entry = z.getEntry("pocketbase") ?: error("pocketbase binary missing in zip")
      z.getInputStream(entry).use { input -> File(abiDir, "libpocketbase.so").outputStream().use { input.copyTo(it) } }
    }
  }
}

val preparePocketBase = tasks.register<PreparePocketBaseTask>("preparePocketBase") {
  url.set("https://github.com/pocketbase/pocketbase/releases/download/v0.40.6/pocketbase_0.40.6_linux_arm64.zip")
  sha256.set("d22c66ceb67ca92b7d767f36d826e848a276bcfa3c197ead20bf87c42208984f")
  outputDir.set(layout.buildDirectory.dir("generated/jniLibs/pocketbase"))
}

androidComponents {
  onVariants { variant ->
    variant.sources.jniLibs?.addGeneratedSourceDirectory(preparePocketBase, PreparePocketBaseTask::outputDir)
  }
}
