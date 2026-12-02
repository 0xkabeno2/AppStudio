plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.cue.pocketappbuilder.kotlinc"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(project(":buildtools"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinc.android)
    implementation(libs.kotlin.compose.compiler.plugin) {
        isTransitive = false
    }
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    testImplementation(libs.androidx.core)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
}

// KotlincCompilerTest needs the stdlib jar + pre-dexed zip that :app generates.
tasks.withType<Test>().configureEach {
    dependsOn(":app:prepareBundledKotlincStdlib")
}

// Real Compose runtime jar for the enableCompose test (the compiler plugin rejects stubs).
val composeRuntimeForTest by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}
dependencies {
    composeRuntimeForTest("androidx.compose.runtime:runtime-desktop:1.13.0@jar")
}
tasks.withType<Test>().configureEach {
    val runtimeJars: FileCollection = composeRuntimeForTest
    inputs.files(runtimeJars)
    jvmArgumentProviders.add(CommandLineArgumentProvider {
        listOf("-Dpab.composeRuntimeJar=" + runtimeJars.singleFile.absolutePath)
    })
}
